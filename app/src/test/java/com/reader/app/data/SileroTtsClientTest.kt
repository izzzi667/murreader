package com.reader.app.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList

class SileroTtsClientTest {

    internal data class Captured(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String,
    )

    private lateinit var server: SileroTestServer
    private val requests = CopyOnWriteArrayList<Captured>()
    private val client = SileroTtsClient()

    private fun baseUrl() = "http://127.0.0.1:${server.port}"

    @Before
    fun setUp() {
        server = SileroTestServer { request ->
            requests += request
            when (request.path) {
                "/v1/audio/speech" -> 200 to ByteArray(4) { 7 }
                "/v1/audio/voices" -> 200 to """{"voices":["aidar","baya"]}""".toByteArray()
                else -> 404 to "{}".toByteArray()
            }
        }
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `synthesize sends bearer token and json request`() = runBlocking {
        val audio = client.synthesize(
            baseUrl = baseUrl(),
            text = "Привет",
            voice = "baya",
            speed = 1.25f,
            apiKey = "secret-key",
            allowInsecureHttp = true,
        )
        assertEquals(4, audio.size)
        val request = requests.single()
        assertEquals("POST", request.method)
        assertEquals("/v1/audio/speech", request.path)
        assertEquals("Bearer secret-key", request.headers["authorization"])
        assertTrue(request.body.contains("\"voice\":\"baya\""))
        assertTrue(request.body.contains("\"speed\":1.25"))
    }

    @Test
    fun `http server requires explicit confirmation`() = runBlocking {
        val error = runCatching { client.voices(baseUrl()) }.exceptionOrNull()
        assertTrue("Ожидалась ошибка HTTP-политики, получено: $error", error is InsecureHttpException)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `voices reads list and sends bearer token`() = runBlocking {
        val voices = client.voices(baseUrl(), apiKey = "secret-key", allowInsecureHttp = true)
        assertEquals(listOf("aidar", "baya"), voices)
        val request = requests.single()
        assertEquals("GET", request.method)
        assertEquals("/v1/audio/voices", request.path)
        assertEquals("Bearer secret-key", request.headers["authorization"])
    }

    @Test
    fun `blank api key does not send authorization header`() = runBlocking {
        client.voices(baseUrl(), allowInsecureHttp = true)
        assertNull(requests.single().headers["authorization"])
    }

    @Test
    fun `synthesize times out when server does not respond`() = runBlocking {
        val slow = SileroTestServer {
            Thread.sleep(800)
            200 to ByteArray(4)
        }
        try {
            val started = System.currentTimeMillis()
            val error = runCatching {
                client.synthesize(
                    baseUrl = "http://127.0.0.1:${slow.port}",
                    text = "Привет",
                    voice = "baya",
                    speed = 1f,
                    connectTimeoutMs = 200,
                    readTimeoutMs = 150,
                    allowInsecureHttp = true,
                )
            }.exceptionOrNull()
            assertTrue("Ожидался таймаут, получено: $error", error is java.net.SocketTimeoutException)
            assertTrue(System.currentTimeMillis() - started < 700)
        } finally {
            slow.close()
        }
    }
}

/** Минимальный HTTP-сервер на сокете для проверки Silero-клиента без Android. */
private class SileroTestServer(
    private val handler: (SileroTtsClientTest.Captured) -> Pair<Int, ByteArray>,
) : AutoCloseable {

    private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = socket.localPort

    init {
        Thread {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                client.use { connection ->
                    runCatching {
                        val input = connection.getInputStream()
                        val requestLine = readLine(input) ?: return@use
                        val parts = requestLine.split(' ')
                        val method = parts.getOrNull(0) ?: "GET"
                        val path = parts.getOrNull(1) ?: "/"
                        val headers = mutableMapOf<String, String>()
                        while (true) {
                            val line = readLine(input) ?: break
                            if (line.isEmpty()) break
                            headers[line.substringBefore(':').trim().lowercase()] =
                                line.substringAfter(':').trim()
                        }
                        val length = headers["content-length"]?.toIntOrNull() ?: 0
                        val body = ByteArray(length)
                        var read = 0
                        while (read < length) {
                            val n = input.read(body, read, length - read)
                            if (n <= 0) break
                            read += n
                        }
                        val request = SileroTtsClientTest.Captured(
                            method = method,
                            path = path,
                            headers = headers,
                            body = String(body, 0, read, Charsets.UTF_8),
                        )
                        val (status, bytes) = handler(request)
                        val head = buildString {
                            append("HTTP/1.1 $status ${if (status == 200) "OK" else "Error"}\r\n")
                            append("Content-Type: application/json\r\n")
                            append("Content-Length: ${bytes.size}\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        connection.getOutputStream().apply {
                            write(head.toByteArray(Charsets.UTF_8))
                            write(bytes)
                            flush()
                        }
                    }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    override fun close() {
        socket.close()
    }

    private fun readLine(input: java.io.InputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buffer.size() == 0) null else buffer.toString("ISO-8859-1")
            if (b == '\n'.code) break
            if (b != '\r'.code) buffer.write(b)
        }
        return buffer.toString("ISO-8859-1")
    }
}
