package com.reader.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList

class KosyncClientTest {

    private lateinit var server: SyncTestServer
    private lateinit var base: String
    private val client = KosyncClient(connectTimeoutMs = 5_000, readTimeoutMs = 5_000)
    private val userKey = KosyncDocument.md5("999000!")

    @Before
    fun setUp() {
        server = SyncTestServer()
        base = "http://127.0.0.1:${server.port}/api/koreader"
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `authorize sends auth headers and returns username`() {
        server.handler = { request ->
            assertEquals("/api/koreader/users/auth", request.path)
            assertEquals("GET", request.method)
            assertEquals("aleksey", request.headers["x-auth-user"])
            assertEquals(userKey, request.headers["x-auth-key"])
            assertEquals("application/vnd.koreader.v1+json", request.headers["accept"])
            SyncReply(200, """{"username":"aleksey"}""")
        }
        assertEquals("aleksey", client.authorize(base, "aleksey", userKey, allowInsecureHttp = true))
    }

    @Test
    fun `authorize reports rejected credentials`() {
        server.handler = { SyncReply(401, """{"message":"Unauthorized"}""") }
        val error = assertThrows(KosyncHttpException::class.java) {
            client.authorize(base, "aleksey", "wrong", allowInsecureHttp = true)
        }
        assertEquals(401, error.code)
        assertEquals("Unauthorized", kosyncServerMessage(error.detail))
    }

    @Test
    fun `get progress parses server response with string percentage`() {
        server.handler = { request ->
            assertEquals("/api/koreader/syncs/progress/abc", request.path)
            SyncReply(
                200,
                """{"document":"abc","progress":"mr1:2:3:4","percentage":"0.25","device":"KOReader","device_id":"dev-1","timestamp":1700000000}""",
            )
        }
        val progress = client.getProgress(base, "aleksey", userKey, "abc", allowInsecureHttp = true)!!
        assertEquals("abc", progress.document)
        assertEquals("mr1:2:3:4", progress.progress)
        assertEquals(0.25f, progress.percentage, 0.0001f)
        assertEquals("KOReader", progress.device)
        assertEquals("dev-1", progress.deviceId)
        assertEquals(1700000000L, progress.timestamp)
    }

    @Test
    fun `missing progress is not an error`() {
        server.handler = { SyncReply(404, """{"message":"Book not found"}""") }
        assertNull(client.getProgress(base, "aleksey", userKey, "abc", allowInsecureHttp = true))
    }

    @Test
    fun `update progress sends document position and device`() {
        server.handler = { request ->
            assertEquals("PUT", request.method)
            assertEquals("/api/koreader/syncs/progress", request.path)
            assertEquals("application/json; charset=utf-8", request.headers["content-type"])
            val body = Json.parseToJsonElement(request.body) as JsonObject
            fun field(name: String) = (body[name] as JsonPrimitive).content
            assertEquals("abc", field("document"))
            assertEquals("mr1:2:3:4", field("progress"))
            assertEquals("MurReader", field("device"))
            assertEquals("dev-1", field("device_id"))
            SyncReply(200, """{"document":"abc","timestamp":1700000001}""")
        }
        val saved = client.updateProgress(
            serverUrl = base,
            username = "aleksey",
            userKey = userKey,
            document = "abc",
            progress = "mr1:2:3:4",
            percentage = 0.25f,
            device = "MurReader",
            deviceId = "dev-1",
            allowInsecureHttp = true,
        )
        assertEquals("mr1:2:3:4", saved.progress)
        assertEquals(0.25f, saved.percentage, 0.0001f)
        assertEquals(1700000001L, saved.timestamp)
        assertEquals("PUT", server.requests.single().method)
        assertEquals(userKey, server.requests.single().headers["x-auth-key"])
    }

    @Test
    fun `http server requires explicit confirmation`() {
        val error = assertThrows(InsecureHttpException::class.java) {
            client.authorize(base, "aleksey", userKey)
        }
        assertTrue(error.message.orEmpty().contains("незашифрованный", ignoreCase = true))
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `redirect does not forward credentials to another origin`() {
        server.handler = { SyncReply(302, headers = mapOf("Location" to "http://elsewhere.example/collect")) }
        val error = assertThrows(java.io.IOException::class.java) {
            client.authorize(base, "aleksey", userKey, allowInsecureHttp = true)
        }
        assertTrue(error.message.orEmpty().contains("редирект", ignoreCase = true))
        assertEquals(1, server.requests.size)
    }

    @Test
    fun `oversized response is rejected`() {
        server.handler = { SyncReply(200, "x".repeat(1024 * 1024 + 1)) }
        val error = assertThrows(java.io.IOException::class.java) {
            client.authorize(base, "aleksey", userKey, allowInsecureHttp = true)
        }
        assertTrue(error.message.orEmpty().contains("большой", ignoreCase = true))
    }

    @Test
    fun `server url without scheme gets https and no trailing slash`() {
        assertEquals("https://books.example/api/koreader", normalizeServerUrl("books.example/api/koreader/"))
    }
}

private data class SyncRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: String,
)

private data class SyncReply(
    val code: Int,
    val body: String = "",
    val headers: Map<String, String> = mapOf("Content-Type" to "application/vnd.koreader.v1+json"),
)

/** Минимальный HTTP-сервер на сокете для проверки клиента без Android. */
private class SyncTestServer : AutoCloseable {

    @Volatile
    var handler: (SyncRequest) -> SyncReply = { SyncReply(404) }

    private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = socket.localPort

    val requests = CopyOnWriteArrayList<SyncRequest>()

    private val thread = Thread {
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
                        headers[line.substringBefore(':').trim().lowercase()] = line.substringAfter(':').trim()
                    }
                    val length = headers["content-length"]?.toIntOrNull() ?: 0
                    val bodyBytes = ByteArray(length)
                    var read = 0
                    while (read < length) {
                        val n = input.read(bodyBytes, read, length - read)
                        if (n <= 0) break
                        read += n
                    }
                    val request = SyncRequest(method, path, headers, String(bodyBytes, 0, read, Charsets.UTF_8))
                    requests += request
                    val reply = handler(request)
                    val head = buildString {
                        append("HTTP/1.1 ${reply.code} ${if (reply.code == 200) "OK" else "Error"}\r\n")
                        reply.headers.forEach { (name, value) -> append("$name: $value\r\n") }
                        append("Content-Length: ${reply.body.toByteArray().size}\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    connection.getOutputStream().apply {
                        write(head.toByteArray())
                        write(reply.body.toByteArray())
                        flush()
                    }
                }
            }
        }
    }.apply {
        isDaemon = true
        start()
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
