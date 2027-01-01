package com.reader.app.ui

import java.io.Closeable
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.concurrent.thread

/** Публикует только текущий фрагмент, без доступа к каталогу книг и кэшу. */
internal class CastAudioServer(private val receiver: InetAddress) : Closeable {
    private val address = DatagramSocket().use { socket ->
        socket.connect(receiver, 8009)
        socket.localAddress
    }
    private val server = ServerSocket().apply { bind(InetSocketAddress(address, 0)) }
    private class Audio(val path: String, val bytes: ByteArray, val type: String)
    @Volatile private var audio: Audio? = null
    @Volatile private var connection: Socket? = null

    init {
        thread(name = "MurReader Cast", isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                connection = socket
                socket.use {
                    if (it.inetAddress == receiver && !server.isClosed) {
                        runCatching { serve(it) }
                    }
                }
                connection = null
            }
        }
    }

    fun publish(bytes: ByteArray, type: String): String {
        val path = "/${UUID.randomUUID()}"
        audio = Audio(path, bytes, type)
        val host = address.hostAddress.orEmpty().substringBefore('%')
        val authority = if (':' in host) "[$host]" else host
        return "http://$authority:${server.localPort}$path"
    }

    fun clear() {
        audio = null
        connection?.close()
    }

    override fun close() {
        server.close()
        clear()
    }

    private fun serve(socket: Socket) {
        socket.soTimeout = 4000
        val input = socket.getInputStream().buffered()
        val headers = StringBuilder()
        while (headers.length < 8192) {
            val byte = input.read()
            if (byte < 0) return
            headers.append(byte.toChar())
            if (headers.endsWith("\r\n\r\n")) break
        }
        if (!headers.endsWith("\r\n\r\n")) return
        val lines = headers.lines()
        val request = lines.first().split(' ')
        val data = audio ?: return
        if (request.size != 3 || request[1] != data.path) return
        val method = request.first()
        if (method !in listOf("GET", "HEAD", "OPTIONS")) return
        val output = socket.getOutputStream()
        fun respond(status: String, extra: String = "") {
            val response = "HTTP/1.1 $status\r\nConnection: close\r\n" +
                "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
                "Access-Control-Allow-Headers: Range, Content-Type\r\n" +
                "Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n" +
                "Cache-Control: no-store\r\n$extra\r\n"
            output.write(response.toByteArray(Charsets.US_ASCII))
        }
        if (method == "OPTIONS") {
            respond("204 No Content")
            return
        }
        val size = data.bytes.size
        val range = lines.firstOrNull { it.startsWith("Range:", ignoreCase = true) }
        val bounds = range?.substringAfter(':')?.trim()?.removePrefix("bytes=")?.split('-')
        val start = bounds?.firstOrNull()?.toIntOrNull() ?: 0
        val end = (bounds?.getOrNull(1)?.toIntOrNull() ?: (size - 1)).coerceAtMost(size - 1)
        if (start !in 0..end || end >= size) {
            respond("416 Range Not Satisfiable", "Content-Range: bytes */$size\r\n")
            return
        }
        val length = end - start + 1
        val contentRange = if (range == null) "" else "Content-Range: bytes $start-$end/$size\r\n"
        respond(
            if (range == null) "200 OK" else "206 Partial Content",
            "Content-Type: ${data.type}\r\nAccept-Ranges: bytes\r\nContent-Length: $length\r\n$contentRange",
        )
        if (method == "GET") output.write(data.bytes, start, length)
    }
}
