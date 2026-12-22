package com.reader.app.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest

class UpdatesTest {

    private lateinit var server: UpdateTestServer
    private lateinit var base: String
    private lateinit var tempDir: File
    private val client = UpdateClient(
        apiBase = "http://127.0.0.1:1",
        connectTimeoutMs = 5_000,
        readTimeoutMs = 5_000,
    )

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("updates-test").toFile()
        server = UpdateTestServer { path -> UpdateTestResponse(404) }
        base = "http://127.0.0.1:${server.port}"
    }

    @After
    fun tearDown() {
        server.close()
        tempDir.deleteRecursively()
    }

    private fun clientForServer() = UpdateClient(
        apiBase = base,
        connectTimeoutMs = 5_000,
        readTimeoutMs = 5_000,
    )

    @Test
    fun `version comparison follows numeric parts`() {
        assertTrue(UpdateClient.isNewerVersion("0.6.0", "0.5.2"))
        assertTrue(UpdateClient.isNewerVersion("0.10.0", "0.9.9"))
        assertTrue(UpdateClient.isNewerVersion("v1.0", "0.9.9"))
        assertTrue(UpdateClient.isNewerVersion("0.6.0", "0.6.0-beta"))
        assertFalse(UpdateClient.isNewerVersion("0.5.2", "0.5.2"))
        assertFalse(UpdateClient.isNewerVersion("0.5.1", "0.5.2"))
        assertFalse(UpdateClient.isNewerVersion("0.6.0-beta", "0.6.0"))
        assertFalse(UpdateClient.isNewerVersion("abc", "0.5.2"))
        assertFalse(UpdateClient.isNewerVersion("0.6.0", "abc"))
    }

    @Test
    fun `versionFromTag strips prefix and validates digits`() {
        assertEquals("0.5.2", UpdateClient.versionFromTag("v0.5.2"))
        assertEquals("1.0.0", UpdateClient.versionFromTag(" 1.0.0 "))
        assertEquals(null, UpdateClient.versionFromTag("nightly"))
    }

    @Test
    fun `fetchLatestRelease parses release with apk and digest`() {
        val digest = "a".repeat(64)
        var baseUrl = ""
        server.handler = { path ->
            baseUrl = base
            assertEquals("/repos/izzzi667/murreader/releases/latest", path)
            UpdateTestResponse(
                code = 200,
                body = """
                    {
                      "tag_name": "v0.6.0",
                      "html_url": "https://github.com/izzzi667/murreader/releases/tag/v0.6.0",
                      "body": "  - Новое обновление  \n",
                      "assets": [
                        {"name": "notes.txt", "browser_download_url": "$baseUrl/notes"},
                        {
                          "name": "MurReader-v0.6.0.apk",
                          "browser_download_url": "$baseUrl/MurReader-v0.6.0.apk",
                          "digest": "sha256:$digest"
                        }
                      ]
                    }
                """.trimIndent().toByteArray(),
                headers = mapOf("Content-Type" to "application/json"),
            )
        }
        val release = clientForServer().fetchLatestRelease()
        assertEquals("v0.6.0", release.tag)
        assertEquals("0.6.0", release.version)
        assertEquals("- Новое обновление", release.notes)
        assertEquals("$base/MurReader-v0.6.0.apk", release.apkUrl)
        assertEquals("MurReader-v0.6.0.apk", release.apkName)
        assertEquals(digest, release.sha256)
        assertTrue(release.pageUrl.endsWith("/v0.6.0"))
    }

    @Test
    fun `fetchLatestRelease accepts null release body`() {
        server.handler = {
            UpdateTestResponse(
                code = 200,
                body = """
                    {
                      "tag_name": "v0.5.7",
                      "html_url": "https://github.com/izzzi667/murreader/releases/tag/v0.5.7",
                      "body": null,
                      "assets": [
                        {
                          "name": "MurReader-v0.5.7.apk",
                          "browser_download_url": "$base/MurReader-v0.5.7.apk"
                        }
                      ]
                    }
                """.trimIndent().toByteArray(),
            )
        }
        val release = clientForServer().fetchLatestRelease()
        assertEquals("0.5.7", release.version)
        assertEquals("", release.notes)
        assertEquals(null, release.sha256)
    }

    @Test
    fun `fetchLatestRelease reports missing apk and bad response`() {
        server.handler = {
            UpdateTestResponse(
                code = 200,
                body = """{"tag_name":"v0.6.0","assets":[]}""".toByteArray(),
            )
        }
        val noApk = assertThrows(UpdateException::class.java) {
            clientForServer().fetchLatestRelease()
        }
        assertEquals(UpdateErrorKind.NoApk, noApk.kind)

        server.handler = { UpdateTestResponse(code = 200, body = "not json".toByteArray()) }
        val bad = assertThrows(UpdateException::class.java) {
            clientForServer().fetchLatestRelease()
        }
        assertEquals(UpdateErrorKind.BadResponse, bad.kind)

        server.handler = { UpdateTestResponse(code = 500, body = ByteArray(0)) }
        val network = assertThrows(UpdateException::class.java) {
            clientForServer().fetchLatestRelease()
        }
        assertEquals(UpdateErrorKind.Network, network.kind)
    }

    @Test
    fun `downloadApk verifies digest and reports progress`() = runBlocking {
        val payload = ByteArray(256 * 1024) { index -> (index % 251).toByte() }
        val expected = sha256(payload)
        server.handler = { path ->
            if (path == "/apk") {
                UpdateTestResponse(
                    code = 200,
                    body = payload,
                    headers = mapOf("Content-Type" to "application/vnd.android.package-archive"),
                )
            } else {
                UpdateTestResponse(404)
            }
        }
        val progress = mutableListOf<Pair<Long, Long>>()
        val target = File(tempDir, "update.apk")
        val file = clientForServer().downloadApk("$base/apk", target, expected) { downloaded, total ->
            progress += downloaded to total
        }
        assertEquals(target, file)
        assertArrayEquals(payload, file.readBytes())
        assertTrue(progress.isNotEmpty())
        assertEquals(payload.size.toLong(), progress.last().first)
        assertEquals(payload.size.toLong(), progress.last().second)
        assertFalse(File(tempDir, "update.apk.part").exists())
    }

    @Test
    fun `downloadApk rejects checksum mismatch and cleans temp file`() = runBlocking {
        val payload = "wrong content".toByteArray()
        server.handler = { UpdateTestResponse(code = 200, body = payload) }
        val target = File(tempDir, "bad.apk")
        val error = assertThrows(UpdateException::class.java) {
            runBlocking {
                clientForServer().downloadApk("$base/bad", target, "0".repeat(64)) { _, _ -> }
            }
        }
        assertEquals(UpdateErrorKind.Checksum, error.kind)
        assertFalse(target.exists())
        assertFalse(File(tempDir, "bad.apk.part").exists())
    }

    @Test
    fun `downloadApk follows redirects`() = runBlocking {
        val payload = "apk bytes".toByteArray()
        server.handler = { path ->
            when (path) {
                "/redirect" -> UpdateTestResponse(
                    code = 302,
                    headers = mapOf("Location" to "$base/apk"),
                )
                "/apk" -> UpdateTestResponse(code = 200, body = payload)
                else -> UpdateTestResponse(404)
            }
        }
        val target = File(tempDir, "redirect.apk")
        val file = clientForServer().downloadApk("$base/redirect", target, sha256(payload)) { _, _ -> }
        assertNotNull(file)
        assertArrayEquals(payload, file.readBytes())
    }

    @Test
    fun `sha256Hex matches known digest`() {
        val file = File(tempDir, "abc.bin")
        file.writeText("abc")
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            UpdateClient.sha256Hex(file),
        )
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}

private data class UpdateTestResponse(
    val code: Int,
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
)

/** Минимальный HTTP-сервер на сокете для JVM-тестов обновлений. */
private class UpdateTestServer(var handler: (path: String) -> UpdateTestResponse) : AutoCloseable {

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
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val response = handler(path)
                    val reason = when (response.code) {
                        200 -> "OK"
                        302 -> "Found"
                        404 -> "Not Found"
                        else -> "Error"
                    }
                    val head = buildString {
                        append("HTTP/1.1 ${response.code} $reason\r\n")
                        response.headers.forEach { (name, value) -> append("$name: $value\r\n") }
                        append("Content-Length: ${response.body.size}\r\n")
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
