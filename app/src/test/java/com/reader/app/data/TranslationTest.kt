package com.reader.app.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList

class TranslationTest {

    internal data class CapturedRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String,
    )

    private lateinit var server: TestHttpServer
    private val requests = CopyOnWriteArrayList<CapturedRequest>()

    @Before
    fun setUp() {
        server = TestHttpServer()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun serve(path: String, handler: (CapturedRequest) -> Pair<Int, String>) {
        server.routes[path] = { request ->
            requests += request
            handler(request)
        }
    }

    private fun client() = TranslationClient(
        connectTimeoutMs = 5_000,
        readTimeoutMs = 5_000,
        googleUrl = "http://127.0.0.1:${server.port}/google",
        deeplFreeUrl = "http://127.0.0.1:${server.port}/deepl-free",
        deeplProUrl = "http://127.0.0.1:${server.port}/deepl-pro",
        yandexUrl = "http://127.0.0.1:${server.port}/yandex",
    )

    private fun formField(body: String, name: String): String? =
        body.split("&")
            .map { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            .firstOrNull { it.first == name }
            ?.second

    @Test
    fun `google translates without key and detects source language`() = runBlocking {
        serve("/google") {
            Pair(
                200,
                """[[["Привет, мир! ","Hello, world! ",null,null,10],["Это тест.","This is a test.",null,null,3]],null,"en"]""",
            )
        }
        val result = client().translate(
            "Hello, world! This is a test.",
            TranslationConfig(TranslationEngine.Google, TranslationLanguage.Russian),
        )
        assertEquals("Привет, мир! Это тест.", result.text)
        assertEquals("en", result.detectedSource)
        val request = requests.single()
        assertEquals("POST", request.method)
        assertEquals("gtx", formField(request.body, "client"))
        assertEquals("auto", formField(request.body, "sl"))
        assertEquals("ru", formField(request.body, "tl"))
        assertEquals("Hello, world! This is a test.", formField(request.body, "q"))
    }

    @Test
    fun `google rate limit is reported as rate limit error`() = runBlocking {
        serve("/google") { Pair(429, """{"error":"too many requests"}""") }
        val error = assertThrows(TranslationException::class.java) {
            runBlocking {
                client().translate(
                    "Hello",
                    TranslationConfig(TranslationEngine.Google, TranslationLanguage.Russian),
                )
            }
        }
        assertEquals(TranslationFailure.RateLimited, error.failure)
        assertEquals(429, error.httpCode)
    }

    @Test
    fun `deepl free key uses free endpoint and auth header`() = runBlocking {
        serve("/deepl-free") {
            Pair(200, """{"translations":[{"detected_source_language":"EN","text":"Привет"}]}""")
        }
        val result = client().translate(
            "Hello",
            TranslationConfig(
                engine = TranslationEngine.DeepL,
                target = TranslationLanguage.Russian,
                apiKey = "secret:fx",
            ),
        )
        assertEquals("Привет", result.text)
        assertEquals("en", result.detectedSource)
        val request = requests.single()
        assertEquals("/deepl-free", request.path)
        assertEquals("DeepL-Auth-Key secret:fx", request.headers["authorization"])
        assertEquals("Hello", formField(request.body, "text"))
        assertEquals("RU", formField(request.body, "target_lang"))
    }

    @Test
    fun `deepl pro key uses pro endpoint`() = runBlocking {
        serve("/deepl-pro") {
            Pair(200, """{"translations":[{"detected_source_language":"EN","text":"Привет"}]}""")
        }
        client().translate(
            "Hello",
            TranslationConfig(
                engine = TranslationEngine.DeepL,
                target = TranslationLanguage.English,
                apiKey = "pro-key",
            ),
        )
        assertEquals("/deepl-pro", requests.single().path)
        assertEquals("EN-US", formField(requests.single().body, "target_lang"))
    }

    @Test
    fun `yandex sends folder id and api key`() = runBlocking {
        serve("/yandex") {
            Pair(200, """{"translations":[{"detectedLanguageCode":"en","text":"Привет"}]}""")
        }
        val result = client().translate(
            "Hello",
            TranslationConfig(
                engine = TranslationEngine.Yandex,
                target = TranslationLanguage.Russian,
                apiKey = "yandex-key",
                folderId = "folder-1",
            ),
        )
        assertEquals("Привет", result.text)
        assertEquals("en", result.detectedSource)
        val request = requests.single()
        assertEquals("Api-Key yandex-key", request.headers["authorization"])
        assertTrue(request.body.contains("\"folderId\":\"folder-1\""))
        assertTrue(request.body.contains("\"targetLanguageCode\":\"ru\""))
        assertTrue(request.body.contains("\"texts\":[\"Hello\"]"))
    }

    @Test
    fun `libre translate uses configured server and optional key`() = runBlocking {
        serve("/translate") {
            Pair(200, """{"translatedText":"Привет","detectedLanguage":{"language":"en"}}""")
        }
        val result = client().translate(
            "Hello",
            TranslationConfig(
                engine = TranslationEngine.LibreTranslate,
                target = TranslationLanguage.Russian,
                apiKey = "libre-key",
                serverUrl = "http://127.0.0.1:${server.port}",
                allowInsecureHttp = true,
            ),
        )
        assertEquals("Привет", result.text)
        assertEquals("en", result.detectedSource)
        val request = requests.single()
        assertEquals("/translate", request.path)
        assertTrue(request.body.contains("\"target\":\"ru\""))
        assertTrue(request.body.contains("\"api_key\":\"libre-key\""))
    }

    @Test
    fun `missing engine settings fail before network`() {
        val configs = listOf(
            TranslationConfig(TranslationEngine.DeepL, TranslationLanguage.Russian),
            TranslationConfig(TranslationEngine.Yandex, TranslationLanguage.Russian, apiKey = "k"),
            TranslationConfig(TranslationEngine.LibreTranslate, TranslationLanguage.Russian),
        )
        configs.forEach { config ->
            val error = assertThrows(TranslationException::class.java) {
                runBlocking { client().translate("Hello", config) }
            }
            assertEquals(TranslationFailure.MissingConfig, error.failure)
        }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `long text splits on boundaries and keeps all words`() {
        val text = List(1200) { "слово$it" }.joinToString(" ")
        val chunks = translationChunks(text, limit = 200)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 200 })
        assertEquals(text, chunks.joinToString(" "))
    }
}


/** Минимальный HTTP-сервер на сокете для проверки TranslationClient без Android. */
private class TestHttpServer : AutoCloseable {

    val routes = mutableMapOf<String, (TranslationTest.CapturedRequest) -> Pair<Int, String>>()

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
                        val bodyBytes = ByteArray(length)
                        var read = 0
                        while (read < length) {
                            val n = input.read(bodyBytes, read, length - read)
                            if (n <= 0) break
                            read += n
                        }
                        val request = TranslationTest.CapturedRequest(
                            method = method,
                            path = path,
                            headers = headers,
                            body = String(bodyBytes, 0, read, Charsets.UTF_8),
                        )
                        val route = routes[path]
                        val (status, body) = if (route != null) {
                            route(request)
                        } else {
                            Pair(404, """{"message":"not found"}""")
                        }
                        val encoded = body.toByteArray(Charsets.UTF_8)
                        val head = buildString {
                            append("HTTP/1.1 $status ${if (status == 200) "OK" else "Error"}\r\n")
                            append("Content-Type: application/json; charset=utf-8\r\n")
                            append("Content-Length: ${encoded.size}\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        connection.getOutputStream().apply {
                            write(head.toByteArray(Charsets.UTF_8))
                            write(encoded)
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
