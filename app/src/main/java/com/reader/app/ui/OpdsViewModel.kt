package com.reader.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reader.app.R
import com.reader.app.data.OpdsAcquisition
import com.reader.app.data.OpdsCatalog
import com.reader.app.data.OpdsClient
import com.reader.app.data.OpdsEntry
import com.reader.app.data.OpdsFeed
import com.reader.app.data.OpdsHttpException
import com.reader.app.data.OpdsRepository
import com.reader.app.data.ProgressFeature
import com.reader.app.data.ReadingStatsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Звено истории переходов внутри каталога. */
data class OpdsCrumb(val title: String, val url: String)

data class OpdsUiState(
    val catalogs: List<OpdsCatalog> = emptyList(),
    /** Открытый каталог; null — показываем список каталогов. */
    val catalog: OpdsCatalog? = null,
    val trail: List<OpdsCrumb> = emptyList(),
    val feed: OpdsFeed? = null,
    val feedUrl: String? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    /** Ссылки, которые сейчас скачиваются (по адресу acquisition). */
    val downloading: Set<String> = emptySet(),
    /** Уже скачанные в этой сессии ссылки: адрес acquisition → id книги для открытия. */
    val downloaded: Map<String, String> = emptyMap(),
    val message: String? = null,
    /** Если сообщение про добавленную книгу — её id для действия «Открыть». */
    val messageBookId: String? = null,
)

class OpdsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = OpdsRepository(application)
    private val statsRepository = ReadingStatsRepository.get(application)
    private val _state = MutableStateFlow(OpdsUiState())
    val state: StateFlow<OpdsUiState> = _state.asStateFlow()
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null

    init {
        viewModelScope.launch {
            repository.catalogs().collect { catalogs ->
                _state.update { it.copy(catalogs = catalogs) }
            }
        }
    }

    fun openCatalog(catalog: OpdsCatalog) {
        _state.update {
            it.copy(catalog = catalog, trail = emptyList(), feed = null, feedUrl = null, error = null)
        }
        load(catalog.url)
    }

    /** Переход во вложенный раздел каталога. */
    fun openEntry(entry: OpdsEntry) {
        val url = entry.navigationUrl ?: return
        val current = _state.value
        val catalog = current.catalog ?: return
        val crumb = OpdsCrumb(current.feed?.title?.ifBlank { null } ?: catalog.name, current.feedUrl ?: catalog.url)
        _state.update { it.copy(trail = it.trail + crumb) }
        load(url)
    }

    /** Назад: на уровень выше внутри каталога или к списку каталогов. */
    fun back() {
        val current = _state.value
        if (current.trail.isNotEmpty()) {
            val target = current.trail.last()
            _state.update { it.copy(trail = it.trail.dropLast(1)) }
            load(target.url)
        } else {
            loadJob?.cancel()
            loadMoreJob?.cancel()
            loadMoreJob = null
            _state.update {
                it.copy(catalog = null, feed = null, feedUrl = null, error = null, loading = false, loadingMore = false)
            }
        }
    }

    fun refresh() {
        val current = _state.value
        if (current.catalog != null) load(current.feedUrl ?: current.catalog.url, keepFeed = true)
    }

    private fun load(url: String, keepFeed: Boolean = false) {
        val catalog = _state.value.catalog ?: return
        loadPage(keepFeed) { repository.fetch(catalog, url) }
    }

    /** Поиск по текущему каталогу через его OpenSearch-шаблон. */
    fun search(query: String) {
        val queryText = query.trim()
        if (queryText.isEmpty()) return
        val current = _state.value
        val catalog = current.catalog ?: return
        val searchUrl = current.feed?.searchUrl
        if (searchUrl == null) {
            _state.update { it.copy(message = text(R.string.opds_search_unsupported), messageBookId = null) }
            return
        }
        val crumb = OpdsCrumb(current.feed?.title?.ifBlank { null } ?: catalog.name, current.feedUrl ?: catalog.url)
        // Крошку истории добавляем только после успешного поиска, а не до него.
        loadPage(keepFeed = false, crumbOnSuccess = crumb) {
            repository.search(catalog, searchUrl, queryText)
        }
    }

    private fun loadPage(
        keepFeed: Boolean,
        crumbOnSuccess: OpdsCrumb? = null,
        block: suspend () -> OpdsClient.Page?,
    ) {
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        loadJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    loading = true,
                    loadingMore = false,
                    error = null,
                    feed = if (keepFeed) it.feed else null,
                )
            }
            try {
                val page = block()
                if (page == null) {
                    _state.update { it.copy(loading = false, error = text(R.string.opds_search_unsupported)) }
                } else {
                    _state.update {
                        it.copy(
                            loading = false,
                            feed = page.feed,
                            feedUrl = page.url,
                            error = null,
                            trail = if (crumbOnSuccess != null) it.trail + crumbOnSuccess else it.trail,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.userMessage()) }
            }
        }
    }

    /** Догружает следующую страницу каталога и дописывает записи к текущим. */
    fun loadMore() {
        val current = _state.value
        val catalog = current.catalog ?: return
        val next = current.feed?.nextUrl ?: return
        val feedUrl = current.feedUrl
        if (current.loadingMore || current.loading) return
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true, message = null, messageBookId = null) }
            try {
                val page = repository.fetch(catalog, next)
                _state.update { state ->
                    val feed = state.feed
                    // Пока грузилась страница, пользователь мог уйти в другой раздел.
                    if (state.feedUrl != feedUrl || feed == null) {
                        state.copy(loadingMore = false)
                    } else {
                        state.copy(
                            loadingMore = false,
                            feed = OpdsFeed(
                                title = feed.title,
                                entries = feed.entries + page.feed.entries,
                                nextUrl = page.feed.nextUrl,
                                searchUrl = feed.searchUrl ?: page.feed.searchUrl,
                            ),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { state ->
                    if (state.feedUrl != feedUrl) {
                        state.copy(loadingMore = false)
                    } else {
                        state.copy(
                            loadingMore = false,
                            message = text(R.string.opds_load_more_failed, e.userMessage()),
                            messageBookId = null,
                        )
                    }
                }
            }
        }
    }

    fun download(entry: OpdsEntry, acquisition: OpdsAcquisition) {
        val catalog = _state.value.catalog ?: return
        val key = acquisition.url
        if (key in _state.value.downloading) return
        viewModelScope.launch {
            _state.update {
                it.copy(downloading = it.downloading + key, message = null, messageBookId = null)
            }
            val result = try {
                Result.success(repository.download(catalog, entry, acquisition))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            val book = result.getOrNull()
            _state.update { state ->
                state.copy(
                    downloading = state.downloading - key,
                    downloaded = if (book != null) state.downloaded + (key to book.id) else state.downloaded,
                    message = result.fold(
                        onSuccess = {
                            if (it != null) text(R.string.opds_downloaded, it.title)
                            else text(R.string.opds_duplicate)
                        },
                        onFailure = { text(R.string.opds_download_failed, it.userMessage()) },
                    ),
                    messageBookId = book?.id,
                )
            }
            // Обложка догружается отдельно и не задерживает сообщение об успешном импорте.
            if (book != null) {
                statsRepository.recordFeature(ProgressFeature.Opds)
                launch { repository.saveCatalogCover(catalog, entry, book) }
            }
        }
    }

    /** Обложка записи каталога; вызывается из LaunchedEffect в списке. */
    suspend fun loadCover(url: String): ByteArray? {
        val catalog = _state.value.catalog ?: return null
        return repository.loadCover(catalog, url)
    }

    /** Добавляет каталог из списка OPDS (или обновляет существующий). */
    fun saveCatalog(catalog: OpdsCatalog) {
        viewModelScope.launch {
            try {
                val saved = repository.saveCatalog(catalog)
                _state.update { it.copy(message = text(R.string.opds_catalog_saved, saved.name), messageBookId = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(message = text(R.string.opds_catalog_save_failed, e.userMessage()), messageBookId = null) }
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null, messageBookId = null) }
    }

    private fun text(id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    private fun Throwable.userMessage(): String = when (this) {
        is OpdsHttpException -> when (code) {
            401, 403 -> text(R.string.opds_error_auth, code)
            404 -> text(R.string.opds_error_not_found)
            in 500..599 -> text(R.string.opds_error_server, code)
            else -> text(R.string.opds_error_http, code)
        }

        is SSLException -> text(R.string.opds_error_certificate)
        is XmlPullParserException -> text(R.string.opds_error_parse)
        is ConnectException, is SocketTimeoutException, is UnknownHostException ->
            text(R.string.opds_error_network)

        is IOException -> {
            // Собственные понятные сообщения клиента на русском показываем как есть,
            // системные исключения вида «Connection reset» — заменяем общим текстом.
            val own = message?.takeIf { text ->
                text.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' }
            }
            own ?: text(R.string.opds_error_network)
        }

        else -> text(R.string.opds_error_unknown)
    }
}
