package com.reader.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reader.app.data.OpdsAcquisition
import com.reader.app.data.OpdsCatalog
import com.reader.app.data.OpdsClient
import com.reader.app.data.OpdsEntry
import com.reader.app.data.OpdsFeed
import com.reader.app.data.OpdsHttpException
import com.reader.app.data.OpdsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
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
    /** Уже скачанные в этой сессии ссылки: показываем галочку. */
    val downloaded: Set<String> = emptySet(),
    val message: String? = null,
)

class OpdsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = OpdsRepository(application)
    private val _state = MutableStateFlow(OpdsUiState())
    val state: StateFlow<OpdsUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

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
        val text = query.trim()
        if (text.isEmpty()) return
        val current = _state.value
        val catalog = current.catalog ?: return
        val searchUrl = current.feed?.searchUrl
        if (searchUrl == null) {
            _state.update { it.copy(message = "Каталог не поддерживает поиск") }
            return
        }
        val crumb = OpdsCrumb(current.feed?.title?.ifBlank { null } ?: catalog.name, current.feedUrl ?: catalog.url)
        _state.update { it.copy(trail = it.trail + crumb) }
        loadPage(keepFeed = false) { repository.search(catalog, searchUrl, text) }
    }

    private fun loadPage(keepFeed: Boolean, block: suspend () -> OpdsClient.Page?) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update {
                it.copy(loading = true, error = null, feed = if (keepFeed) it.feed else null)
            }
            try {
                val page = block()
                if (page == null) {
                    _state.update { it.copy(loading = false, error = "Каталог не поддерживает поиск") }
                } else {
                    _state.update {
                        it.copy(loading = false, feed = page.feed, feedUrl = page.url, error = null)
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
        viewModelScope.launch {
            _state.update { it.copy(loadingMore = true, message = null) }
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
                _state.update { it.copy(loadingMore = false, message = "Не удалось загрузить ещё: ${e.userMessage()}") }
            }
        }
    }

    fun download(entry: OpdsEntry, acquisition: OpdsAcquisition) {
        val catalog = _state.value.catalog ?: return
        val key = acquisition.url
        if (key in _state.value.downloading) return
        viewModelScope.launch {
            _state.update { it.copy(downloading = it.downloading + key, message = null) }
            val result = runCatching { repository.download(catalog, entry, acquisition) }
            _state.update { state ->
                val book = result.getOrNull()
                state.copy(
                    downloading = state.downloading - key,
                    downloaded = if (book != null) state.downloaded + key else state.downloaded,
                    message = result.fold(
                        onSuccess = {
                            if (it != null) "Добавлено в библиотеку: ${it.title}" else "Такая книга уже есть в библиотеке"
                        },
                        onFailure = { "Не удалось скачать: ${it.userMessage()}" },
                    ),
                )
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
            runCatching { repository.saveCatalog(catalog) }
                .onSuccess { saved ->
                    _state.update { it.copy(message = "Каталог сохранён: ${saved.name}") }
                }
                .onFailure { e ->
                    _state.update { it.copy(message = "Не удалось сохранить каталог: ${e.userMessage()}") }
                }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun Throwable.userMessage(): String = when (this) {
        is OpdsHttpException -> when (code) {
            401, 403 -> "нужны логин и пароль (HTTP $code)"
            404 -> "адрес не найден (HTTP 404)"
            else -> "сервер ответил HTTP $code"
        }

        is SSLException -> "сертификат сервера не принят: включите «Самоподписанный сертификат» в настройках каталога"
        is IOException -> message?.takeIf { it.isNotBlank() } ?: "ошибка сети"
        else -> message?.takeIf { it.isNotBlank() } ?: "неизвестная ошибка"
    }
}
