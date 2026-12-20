package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.reader.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URI
import java.util.UUID

/**
 * OPDS-каталоги пользователя и загрузка книг из них.
 * Список каталогов хранится в общем DataStore, книги попадают в библиотеку.
 */
class OpdsRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val library = LibraryRepository.get(context)
    private val client = OpdsClient()

    /** Шаблоны поиска по адресу OpenSearch-описания: не запрашиваем их каждый раз. */
    private val searchTemplates = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun catalogs(): Flow<List<OpdsCatalog>> = context.readerDataStore.data.map { prefs ->
        decodeCatalogs(prefs[KEY_CATALOGS])
    }

    /** Добавляет или обновляет каталог (id пустой — значит новый). */
    suspend fun saveCatalog(catalog: OpdsCatalog): OpdsCatalog {
        val normalizedUrl = normalizeUrl(catalog.url)
        val normalized = catalog.copy(
            id = catalog.id.ifBlank { UUID.randomUUID().toString() },
            name = catalog.name.trim().ifBlank { hostOf(normalizedUrl) },
            url = normalizedUrl,
            username = catalog.username.trim(),
        )
        context.readerDataStore.edit { prefs ->
            val existing = decodeCatalogs(prefs[KEY_CATALOGS])
            val updated = if (existing.any { it.id == normalized.id }) {
                existing.map { if (it.id == normalized.id) normalized else it }
            } else {
                existing + normalized
            }
            prefs[KEY_CATALOGS] = json.encodeToString(updated)
        }
        return normalized
    }

    suspend fun deleteCatalog(id: String) {
        context.readerDataStore.edit { prefs ->
            prefs[KEY_CATALOGS] = json.encodeToString(decodeCatalogs(prefs[KEY_CATALOGS]).filterNot { it.id == id })
        }
    }

    /** Открывает адрес каталога (или вложенный раздел) и разбирает фид. */
    suspend fun fetch(catalog: OpdsCatalog, url: String? = null): OpdsClient.Page =
        withContext(Dispatchers.IO) { client.fetchPage(url ?: catalog.url, catalog) }

    /**
     * Поиск по каталогу: берёт OpenSearch-шаблон из [searchUrl] и открывает
     * страницу результатов. null — каталог не умеет искать или шаблон пуст.
     */
    suspend fun search(catalog: OpdsCatalog, searchUrl: String, query: String): OpdsClient.Page? =
        withContext(Dispatchers.IO) {
            val template = searchTemplates[searchUrl]
                ?: client.fetchSearchTemplate(searchUrl, catalog)?.also { searchTemplates[searchUrl] = it }
            val url = template?.let { buildSearchUrl(it, searchUrl, query) } ?: return@withContext null
            client.fetchPage(url, catalog)
        }

    /** Обложка записи каталога; ошибки не должны ломать список. */
    suspend fun loadCover(catalog: OpdsCatalog, url: String): ByteArray? =
        withContext(Dispatchers.IO) {
            try {
                client.fetchBytes(url, catalog)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

    /**
     * Скачивает книгу и добавляет её в библиотеку.
     * Возвращает null, если такая книга уже есть; остальные ошибки пробрасываются.
     */
    suspend fun download(catalog: OpdsCatalog, entry: OpdsEntry, acquisition: OpdsAcquisition): Book? =
        withContext(Dispatchers.IO) {
            val format = acquisition.bookFormat()
                ?: throw IllegalArgumentException(context.getString(R.string.opds_error_format_unsupported))
            val directory = File(context.cacheDir, "opds").apply { mkdirs() }
            val suggested = "${OpdsClient.sanitizeFileName(entry.title.ifBlank { "book" })}.${format.fileExtension}"
            val downloaded = client.download(
                url = acquisition.url,
                catalog = catalog,
                directory = directory,
                suggestedName = suggested,
                mimeType = acquisition.mimeType,
            )
            try {
                when (val result = library.importBook(downloaded.fileName, downloaded.file.inputStream())) {
                    is LibraryRepository.ImportBookResult.Imported -> result.book
                    LibraryRepository.ImportBookResult.Duplicate -> null
                    is LibraryRepository.ImportBookResult.Failed -> throw result.error
                }
            } finally {
                downloaded.file.delete()
            }
        }

    /** Догружает обложку из каталога после того, как книга уже добавлена в библиотеку. */
    suspend fun saveCatalogCover(catalog: OpdsCatalog, entry: OpdsEntry, book: Book): Book? =
        withContext(Dispatchers.IO) {
            val coverUrl = entry.coverUrl ?: return@withContext null
            val bytes = try {
                client.fetchBytes(coverUrl, catalog)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@withContext null
            }
            try {
                library.saveCover(book, bytes)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

    private fun decodeCatalogs(raw: String?): List<OpdsCatalog> =
        if (raw == null) {
            // Пока пользователь ничего не менял, в списке есть каталог по умолчанию.
            listOf(DEFAULT_CATALOG)
        } else {
            runCatching { json.decodeFromString<List<OpdsCatalog>>(raw) }.getOrDefault(emptyList())
        }

    /** Без схемы адрес бесполезен: по умолчанию считаем, что это https. */
    private fun normalizeUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException(context.getString(R.string.opds_error_url_required))
        val lower = trimmed.lowercase()
        val hasScheme = trimmed.contains("://")
        val scheme = when {
            lower.startsWith("http://") -> "http://"
            lower.startsWith("https://") -> "https://"
            hasScheme -> throw IllegalArgumentException(context.getString(R.string.opds_error_url_scheme))
            else -> "https://"
        }
        val rest = (if (hasScheme) trimmed.substringAfter("://") else trimmed).trim()
        if (rest.isBlank()) throw IllegalArgumentException(context.getString(R.string.opds_error_url_required))
        return scheme + rest
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: url

    companion object {
        /** Ключ DataStore со списком каталогов в JSON. */
        val KEY_CATALOGS = stringPreferencesKey("opds_catalogs")

        /** Каталог OPDS по умолчанию — Библиотека Максима Мошкова. */
        val DEFAULT_CATALOG = OpdsCatalog(
            id = "lib-ru-moshkov",
            name = "Библиотека Максима Мошкова",
            url = "http://lib.ru/opds/",
        )
    }
}
