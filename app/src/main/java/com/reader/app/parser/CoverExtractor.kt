package com.reader.app.parser

import com.reader.app.data.BookFormat
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.Base64
import java.util.zip.ZipFile

/** Достаёт обложку книги для полки библиотеки. */
object CoverExtractor {

    fun extract(file: File, format: BookFormat): ByteArray? = when (format) {
        BookFormat.EPUB -> epubCover(file)
        BookFormat.FB2 -> file.inputStream().use { fb2Cover(it) }
        BookFormat.FB2_ZIP -> ZipFile(file).use { zip ->
            val (entry, inner) = Fb2ZipParser.findBookEntry(zip) ?: return@use null
            zip.getInputStream(entry).use { input ->
                when (inner) {
                    BookFormat.FB2 -> fb2Cover(input)
                    BookFormat.MOBI, BookFormat.AZW3 -> MobiParser.cover(input.readBytes())
                    else -> null
                }
            }
        }
        BookFormat.MOBI, BookFormat.AZW3 -> MobiParser.cover(file.readBytes())
        BookFormat.HTML, BookFormat.TXT -> null
    }

    private fun epubCover(file: File): ByteArray? = ZipFile(file).use { zip ->
        val opfPath = EpubParser.findOpfPath(zip) ?: return@use null
        val opfDir = opfPath.substringBeforeLast('/', "")
        val opf = zip.getEntry(opfPath)?.let { entry ->
            zip.getInputStream(entry).use { Jsoup.parse(it, "UTF-8", "", Parser.xmlParser()) }
        } ?: return@use null

        val items = opf.getElementsByTag("item")
        val metaCover = opf.selectFirst("meta[name=cover]")?.attr("content")?.ifBlank { null }
        val href = (
            if (metaCover != null) {
                items.firstOrNull { it.attr("id") == metaCover }?.attr("href")
                    ?: items.firstOrNull { it.attr("href") == metaCover }?.attr("href")
            } else {
                null
            }
            ) ?: items.firstOrNull {
            it.attr("properties").split(' ').contains("cover-image")
        }?.attr("href")
            ?: items.firstOrNull {
                it.attr("media-type").startsWith("image/") && it.attr("id").contains("cover", true)
            }?.attr("href")
            ?: items.firstOrNull {
                it.attr("media-type").startsWith("image/") && it.attr("href").contains("cover", true)
            }?.attr("href")

        val path = href?.let { EpubParser.resolve(opfDir, it) } ?: return@use null
        val entry = zip.getEntry(path) ?: return@use null
        zip.getInputStream(entry).use { it.readBytes() }
    }

    /** Обложка FB2: `<coverpage><image l:href="#id"/></coverpage>` и `<binary id="id">`. */
    fun fb2Cover(stream: InputStream): ByteArray? {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)

        var coverId: String? = null
        var coverpageDepth = 0
        var inBinary = false
        var binaryId: String? = null
        val buffer = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "coverpage" -> coverpageDepth++
                    "image" -> if (coverpageDepth > 0 && coverId == null) {
                        val href = parser.getAttributeValue(null, "l:href")
                            ?: parser.getAttributeValue(null, "href")
                        coverId = href?.removePrefix("#")
                    }
                    "binary" -> {
                        inBinary = true
                        binaryId = parser.getAttributeValue(null, "id")
                        buffer.setLength(0)
                    }
                }

                XmlPullParser.TEXT -> if (inBinary) buffer.append(parser.text)

                XmlPullParser.END_TAG -> when (parser.name) {
                    "coverpage" -> if (coverpageDepth > 0) coverpageDepth--
                    "binary" -> {
                        if (inBinary && binaryId != null && binaryId == coverId) {
                            return runCatching { Base64.getMimeDecoder().decode(buffer.toString()) }.getOrNull()
                        }
                        inBinary = false
                        buffer.setLength(0)
                    }
                }
            }
            event = parser.next()
        }
        return null
    }
}
