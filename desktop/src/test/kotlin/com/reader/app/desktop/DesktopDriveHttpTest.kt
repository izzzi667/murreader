package com.reader.app.desktop

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetSocketAddress

class DesktopDriveHttpTest {

    @Test
    fun patchSendsMethodHeadersBodyAndReadsResponse() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var method: String? = null
        var authorization: String? = null
        var contentType: String? = null
        var requestBody = ByteArray(0)
        server.createContext("/drive") { exchange ->
            method = exchange.requestMethod
            authorization = exchange.requestHeaders.getFirst("Authorization")
            contentType = exchange.requestHeaders.getFirst("Content-Type")
            requestBody = exchange.requestBody.readBytes()
            val response = "{\"ok\":true}".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val payload = byteArrayOf(1, 2, 3, 4)
            val response = DesktopDriveHttp.patch(
                "http://127.0.0.1:${server.address.port}/drive",
                mapOf(
                    "Authorization" to "Bearer test-token",
                    "Content-Type" to "application/json",
                ),
                payload,
            )

            assertEquals("PATCH", method)
            assertEquals("Bearer test-token", authorization)
            assertEquals("application/json", contentType)
            assertArrayEquals(payload, requestBody)
            assertEquals(200, response.code)
            assertEquals("{\"ok\":true}", response.body)
        } finally {
            server.stop(0)
        }
    }
}
