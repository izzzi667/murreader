package com.reader.app.data

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.Base64

class OpdsClientTest {

    private lateinit var server: TestServer
    private lateinit var base: String
    private lateinit var tempDir: File
    private val client = OpdsClient(connectTimeoutMs = 5_000, readTimeoutMs = 5_000)

    private val authToken = Base64.getEncoder().encodeToString("test:123456".toByteArray())

    private val feedXml = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <title>Тестовый каталог</title>
  <entry>
    <title>Книга</title>
    <id>urn:book:1</id>
    <link rel="http://opds-spec.org/acquisition" href="/download" type="application/epub+zip" title="EPUB"/>
  </entry>
</feed>"""

    private fun catalog(credentials: Boolean = true) = OpdsCatalog(
        id = "catalog-1",
        name = "Тест",
        url = base,
        username = if (credentials) "test" else "",
        password = if (credentials) "123456" else "",
        allowInsecureHttp = true,
    )

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("opds-test").toFile()
        server = TestServer { path, authorization ->
            when (path.substringBefore('?')) {
                "/feed" -> if (authorization == "Basic $authToken") {
                    TestResponse(200, feedXml.toByteArray(), mapOf("Content-Type" to "application/atom+xml"))
                } else {
                    TestResponse(401, "unauthorized".toByteArray())
                }

                "/redirect" -> TestResponse(302, headers = mapOf("Location" to "/feed"))

                "/big" -> TestResponse(
                    200,
                    ByteArray(200) { 1 },
                    mapOf("Content-Type" to "image/jpeg"),
                    omitContentLength = true,
                )

                "/download" -> TestResponse(
                    200,
                    byteArrayOf(1, 2, 3, 4),
                    mapOf(
                        "Content-Type" to "application/octet-stream",
                        "Content-Disposition" to
                            "attachment; filename=\"fallback.epub\"; filename*=UTF-8''%D0%A2%D0%B5%D0%BC%D0%BD%D1%8B%D0%B5%20%D0%B2%D1%80%D0%B5%D0%BC%D0%B5%D0%BD%D0%B0.epub",
                    ),
                )

                else -> TestResponse(404)
            }
        }
        base = "http://127.0.0.1:${server.port}"
    }

    @After
    fun tearDown() {
        server.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun `fetchPage sends basic auth across redirects`() {
        val page = client.fetchPage("$base/redirect", catalog())
        assertEquals("Тестовый каталог", page.feed.title)
        assertEquals("$base/feed", page.url)
        assertEquals("$base/download", page.feed.entries.single().acquisitions.single().url)
    }

    @Test
    fun `unconfirmed http catalog fails with clear error`() {
        val insecure = catalog().copy(allowInsecureHttp = false)
        val error = assertThrows(InsecureHttpException::class.java) {
            client.fetchPage("$base/feed", insecure)
        }
        assertTrue(error.message.orEmpty().contains("HTTP"))
    }

    @Test
    fun `fetchPage without credentials reports 401`() {
        val error = assertThrows(OpdsHttpException::class.java) {
            client.fetchPage("$base/feed", catalog(credentials = false))
        }
        assertEquals(401, error.code)
    }

    @Test
    fun `redirect to another origin does not receive authorization`() {
        var foreignAuthorization: String? = null
        val foreign = TestServer { _, authorization ->
            foreignAuthorization = authorization
            TestResponse(200, feedXml.toByteArray(), mapOf("Content-Type" to "application/atom+xml"))
        }
        val original = server.handler
        server.handler = { path, authorization ->
            if (path == "/redirect-foreign") {
                TestResponse(302, headers = mapOf("Location" to "http://127.0.0.1:${foreign.port}/feed"))
            } else {
                original(path, authorization)
            }
        }
        try {
            val page = client.fetchPage("$base/redirect-foreign", catalog())
            assertEquals("Тестовый каталог", page.feed.title)
            assertNull(foreignAuthorization)
        } finally {
            foreign.close()
        }
    }

    @Test
    fun `fetchBytes enforces limit without content length`() {
        assertThrows(IOException::class.java) {
            client.fetchBytes("$base/big", catalog(), maxBytes = 100)
        }
    }

    @Test
    fun `download prefers utf8 file name from content disposition`() {
        val result = client.download(
            url = "$base/download",
            catalog = catalog(),
            directory = tempDir,
            suggestedName = "fallback.epub",
            mimeType = "application/epub+zip",
        )
        assertEquals("Темные времена.epub", result.fileName)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), result.file.readBytes())
        result.file.delete()
    }

    @Test
    fun `downloadFileName falls back to suggested name and mime extension`() {
        assertEquals("Книга.epub", OpdsClient.downloadFileName(null, "Книга", "application/epub+zip", null))
        assertEquals(
            "plain.fb2.zip",
            OpdsClient.downloadFileName("attachment; filename=\"plain\"", "Книга", "application/fb2+zip", null),
        )
        assertEquals(
            "book.epub",
            OpdsClient.downloadFileName(null, "book", "application/octet-stream", "https://x/y/book.epub?token=1"),
        )
        assertEquals(
            "book.zip",
            OpdsClient.downloadFileName(null, "book.zip", "application/zip", null),
        )
    }

    @Test
    fun `sanitizeFileName removes path and reserved characters`() {
        assertEquals("a_b_c_.epub", OpdsClient.sanitizeFileName("a/b:c?.epub"))
        assertEquals("book", OpdsClient.sanitizeFileName("   "))
    }

    @Test
    fun `acquisition format comes from mime or url`() {
        assertEquals(BookFormat.EPUB, OpdsAcquisition("https://x/book", "application/epub+zip").bookFormat())
        assertEquals(BookFormat.FB2_ZIP, OpdsAcquisition("https://x/book.fb2.zip", "application/octet-stream").bookFormat())
        assertEquals(BookFormat.FB2_ZIP, OpdsAcquisition("https://x/book.zip", "application/zip").bookFormat())
        assertEquals(BookFormat.MOBI, OpdsAcquisition("https://x/book", "application/x-mobipocket-ebook").bookFormat())
        assertNull(OpdsAcquisition("https://x/book.pdf", "application/pdf").bookFormat())
        assertEquals("EPUB", OpdsAcquisition("https://x/book", "application/epub+zip", "EPUB").formatLabel())
    }

    @Test
    fun `resolveUrl keeps host and handles query links`() {
        assertEquals(
            "https://example.org/api/v1/opds/catalog?page=2",
            resolveUrl("https://example.org/api/v1/opds", "/api/v1/opds/catalog?page=2"),
        )
        assertEquals(
            "https://example.org/api/v1/opds?page=3",
            resolveUrl("https://example.org/api/v1/opds?page=2", "?page=3"),
        )
        assertEquals("https://other.example/feed", resolveUrl("https://example.org/opds", "https://other.example/feed"))
    }

    @Test
    fun `buildSearchUrl encodes query and resolves template`() {
        assertEquals(
            "https://example.org/api/v1/opds/catalog?q=%D0%B2%D0%BE%D0%B9%D0%BD%D0%B0%20%D0%B8%20%D0%BC%D0%B8%D1%80",
            buildSearchUrl(
                "/api/v1/opds/catalog?q={searchTerms}",
                "https://example.org/api/v1/opds/search.opds",
                "война и мир",
            ),
        )
        assertNull(buildSearchUrl("/search", "https://example.org/opds", "x"))
    }
}

private data class TestResponse(
    val code: Int,
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
    val omitContentLength: Boolean = false,
)

/** Минимальный HTTP-сервер на сокете: unit-тестам Android-модуля не доступен com.sun.net.httpserver. */
private class TestServer(var handler: (path: String, authorization: String?) -> TestResponse) : AutoCloseable {

    private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = socket.localPort

    private val thread = Thread {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: Exception) {
                break
            }
            client.use { connection ->
                runCatching {
                    val reader = connection.getInputStream().bufferedReader()
                    val requestLine = reader.readLine() ?: return@use
                    val path = requestLine.split(' ').getOrNull(1) ?: "/"
                    var authorization: String? = null
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Authorization:", ignoreCase = true)) {
                            authorization = line.substringAfter(':').trim()
                        }
                    }
                    val response = handler(path, authorization)
                    val reason = when (response.code) {
                        200 -> "OK"
                        302 -> "Found"
                        401 -> "Unauthorized"
                        404 -> "Not Found"
                        else -> "Error"
                    }
                    val head = buildString {
                        append("HTTP/1.1 ${response.code} $reason\r\n")
                        response.headers.forEach { (name, value) -> append("$name: $value\r\n") }
                        if (!response.omitContentLength) {
                            append("Content-Length: ${response.body.size}\r\n")
                        }
                        append("Connection: close\r\n\r\n")
                    }
                    connection.getOutputStream().apply {
                        write(head.toByteArray())
                        write(response.body)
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
}
