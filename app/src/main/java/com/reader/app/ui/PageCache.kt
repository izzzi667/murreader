package com.reader.app.ui

import androidx.compose.ui.text.AnnotatedString
import com.reader.app.data.AtomicFiles
import com.reader.app.data.ReaderSettings
import com.reader.app.data.runCatchingLogged
import com.reader.app.parser.ChapterImage
import com.reader.app.parser.ParsedBook
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * Версия формата кэша: увеличивать при изменении алгоритма разбивки
 * и при изменениях парсеров, меняющих структуру текста.
 */
private const val PAGE_CACHE_VERSION = 15

/** Сколько вариантов разбивки хранить на диск для одной книги. */
private const val PAGE_CACHE_VARIANTS = 3

/**
 * Страница в кэше: только границы (глава и смещения в её тексте) и ссылка на картинку.
 * Сам текст не дублируется — он берётся из уже разобранной книги.
 */
@Serializable
internal data class CachedPage(
    val chapter: Int,
    val offset: Int,
    val end: Int,
    val imageRef: String? = null,
    val hyphenatedEnd: Boolean = false,
    val headerImageRefs: List<String> = emptyList(),
    val footerImageRefs: List<String> = emptyList(),
)

@Serializable
internal data class CachedPagination(
    val version: Int = PAGE_CACHE_VERSION,
    val fingerprint: String,
    val pages: List<CachedPage>,
)

/**
 * Отпечаток условий разбивки: книга, её файл и все настройки, влияющие на вёрстку.
 * Меняется что-то из этого — кэш не используется.
 */
internal fun pageFingerprint(
    bookId: String,
    fileSize: Long,
    fileModified: Long,
    settings: ReaderSettings,
    width: Int,
    height: Int,
): String {
    val raw = listOf(
        PAGE_CACHE_VERSION, bookId, fileSize, fileModified,
        settings.fontSizeSp, settings.lineHeight, settings.font.name,
        settings.fontWeight.name, settings.align.name, settings.hyphenation, width, height,
        settings.paragraphGap, settings.firstLineIndent, settings.noteDisplay.name,
        settings.twoColumnLandscape,
    ).joinToString("|")
    return MessageDigest.getInstance("MD5")
        .digest(raw.toByteArray())
        .joinToString("") { "%02x".format(it) }
}

/**
 * Дисковый кэш разбивки на страницы: повторное открытие книги не требует новой вёрстки.
 * Хранит несколько вариантов на книгу (например, с видимой и скрытой строкой состояния).
 */
internal class PageCache(private val dir: File) {

    private val json = Json { ignoreUnknownKeys = true }

    fun read(bookId: String, fingerprint: String): List<CachedPage>? = runCatchingLogged(
        "PageCache",
        "Не удалось прочитать кэш страниц $bookId",
    ) {
        val file = fileFor(bookId, fingerprint)
        if (!file.exists()) return@runCatchingLogged null
        val cached = json.decodeFromString<CachedPagination>(file.readText())
        if (cached.version != PAGE_CACHE_VERSION || cached.fingerprint != fingerprint) return@runCatchingLogged null
        file.setLastModified(System.currentTimeMillis())
        cached.pages
    }.getOrNull()

    fun write(bookId: String, fingerprint: String, pages: List<CachedPage>) {
        runCatchingLogged("PageCache", "Не удалось записать кэш страниц $bookId") {
            dir.mkdirs()
            AtomicFiles.writeText(
                fileFor(bookId, fingerprint),
                json.encodeToString(CachedPagination(PAGE_CACHE_VERSION, fingerprint, pages)),
            )
            prune(bookId)
        }
    }

    /** Удаляет все варианты разбивки книги (книгу убрали из библиотеки). */
    fun delete(bookId: String) {
        val prefix = "pages_${bookId}_"
        dir.listFiles { file -> file.name.startsWith(prefix) }?.forEach { it.delete() }
    }

    private fun fileFor(bookId: String, fingerprint: String) =
        File(dir, "pages_${bookId}_$fingerprint.json")

    /** Оставляет только свежие варианты разбивки для книги. */
    private fun prune(bookId: String) {
        val prefix = "pages_${bookId}_"
        val files = dir.listFiles { file -> file.name.startsWith(prefix) }?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(PAGE_CACHE_VARIANTS).forEach { it.delete() }
    }
}

/** Разбивка в памяти на время сессии: переключение полноэкранного режима не пересчитывает её заново. */
internal object PageMemoryCache {
    private val cache = object : LinkedHashMap<String, List<ReaderPage>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ReaderPage>>?): Boolean =
            size > 6
    }

    fun get(key: String): List<ReaderPage>? = synchronized(cache) { cache[key] }

    fun put(key: String, pages: List<ReaderPage>) {
        synchronized(cache) { cache[key] = pages }
    }
}

// ---------- Преобразование страниц ----------

internal fun ReaderPage.toCachedPage(): CachedPage =
    CachedPage(
        chapter = chapterIndex,
        offset = chapterOffset,
        end = chapterOffset + content.length,
        imageRef = image?.sourceRef,
        hyphenatedEnd = hyphenatedEnd,
        headerImageRefs = headerImages.map { it.sourceRef },
        footerImageRefs = footerImages.map { it.sourceRef },
    )

internal fun CachedPage.toReaderPage(parsed: ParsedBook, chapterTexts: List<AnnotatedString>): ReaderPage {
    val chapterText = chapterTexts.getOrNull(chapter)
    val content = if (chapterText == null) {
        AnnotatedString("")
    } else {
        val start = offset.coerceIn(0, chapterText.length)
        val stop = end.coerceIn(start, chapterText.length)
        chapterText.subSequence(start, stop)
    }
    val chapterImages = parsed.chapters.getOrNull(chapter)?.images.orEmpty()
    fun imagesByRefs(refs: List<String>): List<ChapterImage> =
        refs.mapNotNull { ref -> chapterImages.firstOrNull { it.sourceRef == ref } }
    val image = imageRef?.let { ref ->
        chapterImages.firstOrNull { it.sourceRef == ref }
    }
    return ReaderPage(
        chapterIndex = chapter,
        chapterOffset = offset,
        content = content,
        image = image,
        hyphenatedEnd = hyphenatedEnd,
        headerImages = imagesByRefs(headerImageRefs),
        footerImages = imagesByRefs(footerImageRefs),
    )
}
