package com.reader.app.ui

import java.io.Closeable
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.concurrent.thread

/**
 * Публикует только текущий фрагмент и обложку книги, без доступа к каталогу
 * книг и кэшу.
 *
 * Сервер не проверяет адрес клиента: Chromecast может запросить файл с другого
 * адреса того же устройства (например, по IPv4 вместо IPv6) или с другого
 * интерфейса. Случайный UUID в пути и выдача только текущих ресурсов
 * ограничивают доступ и без этой проверки.
 */
internal class CastAudioServer(private val address: InetAddress) : Closeable {
    private val server = ServerSocket().apply { bind(InetSocketAddress(address, 0)) }

    // Приёмник может держать несколько соединений одновременно: одно для
    // заголовка/пробы диапазона, другое для самого аудио. Если обслуживать их
    // последовательно, запись большого файла может заблокировать приём
    // следующего запроса и воспроизведение не начнётся.
    private val connections: MutableSet<Socket> =
        Collections.newSetFromMap(ConcurrentHashMap<Socket, Boolean>())
    private val workers = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "MurReader Cast Conn").apply { isDaemon = true }
    }

    private class Resource(val path: String, val bytes: ByteArray, val type: String)

    val port: Int get() = server.localPort

    /** Диагностика для логов приложения; в unit-тестах не задаётся. */
    @Volatile var onRequest: ((String) -> Unit)? = null

    @Volatile private var audio: Resource? = null
    @Volatile private var artwork: Resource? = null

    init {
        thread(name = "MurReader Cast", isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                connections.add(socket)
                try {
                    workers.execute {
                        try {
                            serve(socket)
                        } catch (_: Exception) {
                            // Приёмник мог закрыть соединение раньше нас.
                        } finally {
                            connections.remove(socket)
                            runCatching { socket.close() }
                        }
                    }
                } catch (_: RejectedExecutionException) {
                    connections.remove(socket)
                    runCatching { socket.close() }
                }
            }
        }
    }

    fun publish(bytes: ByteArray, type: String): String {
        val path = "/${UUID.randomUUID()}"
        audio = Resource(path, bytes, type)
        return urlFor(path)
    }

    /** Обложка остаётся доступной между фрагментами, пока сессия Cast не закрыта. */
    fun publishArtwork(bytes: ByteArray, type: String): String {
        val path = "/${UUID.randomUUID()}"
        artwork = Resource(path, bytes, type)
        return urlFor(path)
    }

    private fun urlFor(path: String): String {
        val host = address.hostAddress.orEmpty().substringBefore('%')
        val authority = if (':' in host) "[$host]" else host
        return "http://$authority:${server.localPort}$path"
    }

    fun clear() {
        audio = null
        // Закрываем активные соединения, чтобы приёмник не дочитывал старый
        // фрагмент после перехода к следующему.
        connections.toList().forEach { runCatching { it.close() } }
    }

    override fun close() {
        server.close()
        artwork = null
        clear()
        workers.shutdownNow()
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
        runCatching {
            onRequest?.invoke(
                "request ${socket.inetAddress?.hostAddress.orEmpty()}: ${lines.first()}",
            )
        }
        val output = socket.getOutputStream()
        fun respond(status: String, extra: String = "") {
            val response = "HTTP/1.1 $status\r\nConnection: close\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
                "Access-Control-Allow-Headers: Range, Content-Type\r\n" +
                "Access-Control-Allow-Private-Network: true\r\n" +
                "Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n" +
                "Cache-Control: no-store\r\n$extra\r\n"
            output.write(response.toByteArray(Charsets.US_ASCII))
        }

        if (request.size != 3) {
            respond("400 Bad Request", "Content-Length: 0\r\n")
            return
        }
        val method = request.first()
        if (method !in listOf("GET", "HEAD", "OPTIONS")) {
            respond("405 Method Not Allowed", "Allow: GET, HEAD, OPTIONS\r\nContent-Length: 0\r\n")
            return
        }
        val path = requestPath(request[1])
        val data = audio?.takeIf { it.path == path }
            ?: artwork?.takeIf { it.path == path }
        if (data == null) {
            respond("404 Not Found", "Content-Length: 0\r\n")
            return
        }
        if (method == "OPTIONS") {
            respond("204 No Content")
            return
        }

        val size = data.bytes.size
        val rangeHeader = lines.firstOrNull { it.startsWith("Range:", ignoreCase = true) }
        val range = rangeHeader?.let { parseRange(it.substringAfter(':').trim(), size) }
        if (range is ByteRange.Unsatisfiable) {
            respond(
                "416 Range Not Satisfiable",
                "Content-Range: bytes */$size\r\nContent-Length: 0\r\n",
            )
            return
        }
        val start = (range as? ByteRange.Satisfiable)?.start ?: 0
        val end = (range as? ByteRange.Satisfiable)?.end ?: (size - 1)
        if (start !in 0..end || end >= size) {
            respond(
                "416 Range Not Satisfiable",
                "Content-Range: bytes */$size\r\nContent-Length: 0\r\n",
            )
            return
        }
        val length = end - start + 1
        val contentRange =
            if (range is ByteRange.Satisfiable) "Content-Range: bytes $start-$end/$size\r\n" else ""
        respond(
            if (range is ByteRange.Satisfiable) "206 Partial Content" else "200 OK",
            "Content-Type: ${data.type}\r\nAccept-Ranges: bytes\r\n" +
                "Content-Length: $length\r\n$contentRange",
        )
        if (method == "GET") output.write(data.bytes, start, length)
    }

    private fun requestPath(target: String): String {
        val noQuery = target.substringBefore('?').substringBefore('#')
        if (noQuery.startsWith('/')) return noQuery
        val schemeEnd = noQuery.indexOf("://")
        if (schemeEnd < 0) return noQuery
        val pathStart = noQuery.indexOf('/', schemeEnd + 3)
        return if (pathStart >= 0) noQuery.substring(pathStart) else "/"
    }

    private fun parseRange(header: String, size: Int): ByteRange? {
        if (!header.startsWith("bytes=", ignoreCase = true)) return null
        val spec = header.substringAfter('=').trim()
        // Несколько диапазонов одновременно приёмнику не нужны; отдаём файл
        // целиком обычным ответом, чтобы не присылать некорректный multipart.
        if (spec.contains(',')) return null
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val startText = spec.substring(0, dash).trim()
        val endText = spec.substring(dash + 1).trim()

        if (startText.isEmpty()) {
            val suffix = endText.toLongOrNull() ?: return null
            if (suffix <= 0 || size == 0) return ByteRange.Unsatisfiable
            val start = (size - suffix).coerceAtLeast(0L).toInt()
            return ByteRange.Satisfiable(start, size - 1)
        }
        val start = startText.toLongOrNull() ?: return null
        if (start < 0 || start >= size) return ByteRange.Unsatisfiable
        val end = if (endText.isEmpty()) {
            size - 1L
        } else {
            endText.toLongOrNull() ?: return null
        }
        if (end < start) return ByteRange.Unsatisfiable
        return ByteRange.Satisfiable(start.toInt(), end.coerceAtMost((size - 1).toLong()).toInt())
    }

    private sealed interface ByteRange {
        data class Satisfiable(val start: Int, val end: Int) : ByteRange
        data object Unsatisfiable : ByteRange
    }
}
