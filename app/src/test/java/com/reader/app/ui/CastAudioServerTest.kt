package com.reader.app.ui

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CastAudioServerTest {
    @Test
    fun `приёмник получает только текущий фрагмент и может запросить часть файла`() {
        CastAudioServer(InetAddress.getByName("127.0.0.1")).use { server ->
            val bytes = byteArrayOf(1, 2, 3, 4)
            val url = URL(server.publish(bytes, "audio/mpeg"))
            assertArrayEquals(bytes, url.readBytes())
            val range = url.openConnection() as HttpURLConnection
            range.setRequestProperty("Range", "bytes=1-2")
            assertEquals(206, range.responseCode)
            assertEquals("bytes 1-2/4", range.getHeaderField("Content-Range"))
            assertArrayEquals(byteArrayOf(2, 3), range.inputStream.use { it.readBytes() })
            val next = URL(server.publish(bytes, "audio/wav"))
            assertThrows(java.io.IOException::class.java) { url.readBytes() }
            assertArrayEquals(bytes, next.readBytes())
            server.clear()
            assertThrows(java.io.IOException::class.java) { next.readBytes() }
        }
    }
}
