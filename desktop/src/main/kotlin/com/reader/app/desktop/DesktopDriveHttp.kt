package com.reader.app.desktop

import com.reader.app.data.DriveHttpResponse
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Выполняет PATCH-запросы через java.net.http.HttpClient: встроенный в JDK
 * HttpURLConnection не поддерживает метод PATCH и бросает «Invalid HTTP method: PATCH».
 */
internal object DesktopDriveHttp {
    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    fun patch(url: String, headers: Map<String, String>, body: ByteArray): DriveHttpResponse {
        val builder = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(60))
            .method("PATCH", HttpRequest.BodyPublishers.ofByteArray(body))
        headers.forEach { (name, value) -> builder.header(name, value) }
        val response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
        return DriveHttpResponse(
            code = response.statusCode(),
            headers = response.headers().map(),
            body = response.body(),
        )
    }
}
