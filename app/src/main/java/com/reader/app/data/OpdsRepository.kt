package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
        val normalized = catalog.copy(
            id = catalog.id.ifBlank { UUID.randomUUID().toString() },
            name = catalog.name.trim().ifBlank { hostOf(normalizeUrl(catalog.url)) },
            url = normalizeUrl(catalog.url),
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
        withContext(Dispatchers.IO) { runCatching { client.fetchBytes(url, catalog) }.getOrNull() }

    /**
     * Скачивает книгу и добавляет её в библиотеку.
     * Возвращает null, если такая книга уже есть (или файл не подошёл).
     */
    suspend fun download(catalog: OpdsCatalog, entry: OpdsEntry, acquisition: OpdsAcquisition): Book? =
        withContext(Dispatchers.IO) {
            val format = acquisition.bookFormat()
                ?: throw IllegalArgumentException("Формат не поддерживается")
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
                val book = library.importBook(downloaded.fileName, downloaded.file.inputStream()) ?: return@withContext null
                // Обложка из каталога лучше, чем ничего: библиотека покажет её сразу.
                entry.coverUrl?.let { coverUrl ->
                    runCatching { client.fetchBytes(coverUrl, catalog) }
                        .getOrNull()
                        ?.let { bytes -> runCatching { library.saveCover(book, bytes) }.getOrNull() }
                }
                book
            } finally {
                downloaded.file.delete()
            }
        }

    private fun decodeCatalogs(raw: String?): List<OpdsCatalog> =
        raw?.let { runCatching { json.decodeFromString<List<OpdsCatalog>>(it) }.getOrDefault(emptyList()) }
            ?: emptyList()

    /** Без схемы адрес бесполезен: по умолчанию считаем, что это https. */
    private fun normalizeUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: url

    companion object {
        /** Ключ DataStore со списком каталогов в JSON. */
        val KEY_CATALOGS = stringPreferencesKey("opds_catalogs")
    }
}
