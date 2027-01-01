package com.reader.app.ui

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.HttpURLConnection.HTTP_OK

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

    @Test
    fun `обложка остаётся доступной при смене фрагмента и очистке звука`() {
        CastAudioServer(InetAddress.getByName("127.0.0.1")).use { server ->
            val cover = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
            val coverUrl = URL(server.publishArtwork(cover, "image/png"))
            val audio = URL(server.publish(byteArrayOf(1, 2, 3), "audio/mpeg"))
            server.publish(byteArrayOf(4, 5, 6), "audio/mpeg")
            server.clear()

            val connection = coverUrl.openConnection() as HttpURLConnection
            assertEquals(HTTP_OK, connection.responseCode)
            assertEquals("image/png", connection.getHeaderField("Content-Type"))
            assertArrayEquals(cover, connection.inputStream.use { it.readBytes() })
            assertThrows(java.io.IOException::class.java) { audio.readBytes() }
        }
    }

    @Test
    fun `суффиксный диапазон, несколько диапазонов и неверный диапазон`() {
        CastAudioServer(InetAddress.getByName("127.0.0.1")).use { server ->
            val bytes = byteArrayOf(1, 2, 3, 4)
            val url = URL(server.publish(bytes, "audio/mpeg"))

            val suffix = url.openConnection() as HttpURLConnection
            suffix.setRequestProperty("Range", "bytes=-2")
            assertEquals(206, suffix.responseCode)
            assertEquals("bytes 2-3/4", suffix.getHeaderField("Content-Range"))
            assertArrayEquals(byteArrayOf(3, 4), suffix.inputStream.use { it.readBytes() })

            // Несколько диапазонов сразу сервер не разбивает на multipart:
            // отдаёт файл целиком обычным ответом.
            val multiple = url.openConnection() as HttpURLConnection
            multiple.setRequestProperty("Range", "bytes=0-1,2-3")
            assertEquals(200, multiple.responseCode)
            assertArrayEquals(bytes, multiple.inputStream.use { it.readBytes() })

            val unsatisfiable = url.openConnection() as HttpURLConnection
            unsatisfiable.setRequestProperty("Range", "bytes=10-20")
            assertEquals(416, unsatisfiable.responseCode)
        }
    }

    @Test
    fun `второе соединение обслуживается, пока первое ещё пишет ответ`() {
        CastAudioServer(InetAddress.getByName("127.0.0.1")).use { server ->
            // Большой ответ не успевает уйти в сокет, пока клиент его не читает.
            val bytes = ByteArray(32 * 1024 * 1024)
            val url = URL(server.publish(bytes, "audio/mpeg"))

            val stuck = Socket()
            stuck.use { first ->
                first.connect(InetSocketAddress(url.host, url.port))
                first.soTimeout = 2000
                first.getOutputStream().write(
                    "GET ${url.path} HTTP/1.1\r\nHost: ${url.host}\r\n\r\n".toByteArray(),
                )
                first.getOutputStream().flush()

                // Читаем только заголовки: тело намеренно не вычитываем.
                val input = first.getInputStream()
                val header = StringBuilder()
                while (!header.endsWith("\r\n\r\n")) {
                    val byte = input.read()
                    if (byte < 0) break
                    header.append(byte.toChar())
                }
                Thread.sleep(200)

                val second = url.openConnection() as HttpURLConnection
                second.connectTimeout = 2000
                second.readTimeout = 2000
                second.setRequestProperty("Range", "bytes=0-1")
                assertEquals(206, second.responseCode)
                assertEquals(2, second.inputStream.use { it.readBytes() }.size)
            }
        }
    }

    @Test
    fun `для loopback-приёмника выбирается loopback-адрес`() {
        val loopback = InetAddress.getByName("127.0.0.1")
        assertEquals(loopback, castLocalAddress(loopback))
    }
}
