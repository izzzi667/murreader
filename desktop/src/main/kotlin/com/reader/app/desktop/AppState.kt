package com.reader.app.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.reader.app.data.Book
import com.reader.app.data.BookFormat
import com.reader.app.data.BookPosition
import com.reader.app.data.BookTextCache
import com.reader.app.data.QuoteCard
import com.reader.app.data.DriveAuthManager
import com.reader.app.data.KosyncConflict
import com.reader.app.data.ReaderSettings
import com.reader.app.data.textCacheFingerprint
import com.reader.app.parser.BookParser
import com.reader.app.parser.ParsedBook
import com.reader.app.ui.migrateLegacyReadPosition
import com.reader.app.desktop.ui.DesktopTtsPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Разделы главного экрана приложения. */
enum class AppSection { Library, Authors, Quotes, Bookmarks, Stats, Settings, Opds }

/** Ожидающий решения конфликт прогресса с сервером синхронизации. */
data class ProgressConflict(val book: Book, val remote: KosyncPull.Remote)

/**
 * Состояние десктопного приложения: хранилища, текущий экран и открытая книга.
 * Один экземпляр создаётся в Main и передаётся во все экраны.
 */
class AppState(val scope: CoroutineScope) {
    val settingsStore = DesktopSettingsStore()
    val library = DesktopLibrary()
    val progressStore = DesktopProgressStore()
    val notesStore = DesktopNotesStore()
    val quoteCardsStore = DesktopQuoteCardsStore()
    val statsStore = DesktopStatsStore(scope)
    val tts = DesktopTtsPlayer(scope)
    val kosync = KosyncService(settingsStore, library, progressStore)
    val driveAuth = DriveAuth(settingsStore)
    val driveSync = DriveSync(settingsStore, library, progressStore, notesStore, statsStore, quoteCardsStore, driveAuth)
    val backupManager = DesktopBackupManager(this)
    private val textCache = BookTextCache(AppDirs.cacheText)

    /** Настройки как Compose-состояние: смена темы и акцента сразу перерисовывает интерфейс. */
    var settings by mutableStateOf(settingsStore.current)
        private set

    init {
        // DriveClient общий с Android, а авторизация на десктопе своя.
        DriveAuthManager.tokenProvider = { driveAuth.peekToken() }
        DriveAuthManager.tokenClearer = {
            settingsStore.update { it.copy(drive = it.drive.copy(accessToken = "", accessTokenExpiresAt = 0L)) }
        }
        // Изменения из фоновых сервисов (Drive, KOSync, синхронизация) тоже доходят до UI.
        scope.launch { settingsStore.settings.collect { settings = it } }
    }
    val books get() = library.books.value
    val notes get() = notesStore.data.value

    var section by mutableStateOf(AppSection.Library)
        private set
    var readingBookId by mutableStateOf<String?>(null)
        private set
    var conflict by mutableStateOf<ProgressConflict?>(null)
        private set
    var syncRunning by mutableStateOf(false)
        private set
    var openingBook by mutableStateOf<Book?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    var messageActionLabel by mutableStateOf<String?>(null)
    var messageAction by mutableStateOf<(() -> Unit)?>(null)

    /** Позиция, с которой нужно открыть следующую книгу (переход из заметки или поиска). */
    var pendingPosition by mutableStateOf<BookPosition?>(null)
        private set

    /** Позиция с сервера, на которую нужно перевести уже открытую читалку. */
    var pendingReaderJump by mutableStateOf<BookPosition?>(null)
        private set

    /** Черновик поиска/фильтров, общий для библиотеки и авторов. */
    var libraryQuery by mutableStateOf("")
    var selectedAuthor by mutableStateOf<String?>(null)

    private var pushJob: Job? = null
    private var openBookJob: Job? = null
    private var openingJob: Job? = null
    private var openingToken = 0
    /** Растёт при каждом сохранении позиции читалкой: фоновый sync не должен перебивать чтение. */
    private var progressSaveVersion = 0L
    private var lastDriveProgressSyncAt = 0L
    private var autoSyncJob: Job? = null
    private var lastFullSyncAttemptAt = 0L
    private var fullSyncRunning = false

    val readingBook: Book? get() = readingBookId?.let { id -> books.firstOrNull { it.id == id } }

    fun navigate(section: AppSection) {
        if (readingBookId != null) closeBook()
        if (section == AppSection.Authors) selectedAuthor = null
        this.section = section
    }

    fun updateSettings(transform: (DesktopSettings) -> DesktopSettings) {
        val oldPassword = settingsStore.current.drive.encryptionPassword
        settingsStore.update(transform)
        val updated = settingsStore.current
        if (updated.drive.encryptionPassword != oldPassword && !updated.drive.reencryptPending) {
            // Пароль шифрования изменился: старые ассеты на Диске зашифрованы
            // прежним ключом — их нужно перезаписать при следующей синхронизации.
            settingsStore.update { it.copy(drive = it.drive.copy(reencryptPending = true)) }
        }
        settings = settingsStore.current
    }

    fun updateReader(transform: (ReaderSettings) -> ReaderSettings) {
        settingsStore.update { it.copy(reader = transform(it.reader)) }
        settings = settingsStore.current
    }

    /** Переключает режим чтения на десктопе, включая книжный разворот. */
    fun setReaderMode(mode: DesktopReaderMode) {
        settingsStore.update { it.withReaderMode(mode) }
        settings = settingsStore.current
    }

    /** Настроена ли фоновая синхронизация прогресса через Google Drive. */
    fun driveProgressConfigured(): Boolean {
        val drive = settings.drive
        return drive.enabled && drive.syncProgress && drive.refreshToken.isNotBlank()
    }

    /**
     * Автоматическая полная синхронизация Google Drive: при запуске приложения и
     * далее раз в [DRIVE_AUTO_SYNC_INTERVAL_MS]. Ошибки фоновой синхронизации молчат.
     */
    fun startDriveAutoSync() {
        if (autoSyncJob?.isActive == true) return
        autoSyncJob = scope.launch {
            while (isActive) {
                requestDriveFullSync(force = true)
                delay(DRIVE_AUTO_SYNC_INTERVAL_MS)
            }
        }
    }

    /** Полная синхронизация при возврате фокуса в окно, не чаще раза в минуту. */
    fun requestDriveSyncOnFocus() {
        scope.launch { requestDriveFullSync(force = false) }
    }

    private suspend fun requestDriveFullSync(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastFullSyncAttemptAt < DRIVE_FOCUS_SYNC_COOLDOWN_MS) return
        val drive = settingsStore.current.drive
        val hasKinds = drive.syncLibrary || drive.syncSettings || drive.syncProgress ||
            drive.syncStats || drive.syncNotes
        if (!drive.enabled || drive.refreshToken.isBlank() || !hasKinds) return
        if (drive.syncSettings && drive.syncCredentials && drive.encryptionPassword.isBlank()) return
        if (fullSyncRunning) return
        fullSyncRunning = true
        lastFullSyncAttemptAt = now
        try {
            withContext(Dispatchers.IO) { driveSync.sync() }
        } finally {
            fullSyncRunning = false
        }
    }

    fun showMessage(
        text: String?,
        actionLabel: String? = null,
        action: (() -> Unit)? = null,
    ) {
        message = text
        messageActionLabel = actionLabel
        messageAction = action
    }

    /** Открытие книги из библиотеки с короткой анимацией раскрытия обложки. */
    fun openBookAnimated(book: Book, at: BookPosition? = null) {
        if (!settings.reader.libraryOpenAnimation || at != null) {
            openingJob?.cancel()
            openingJob = null
            openingToken++
            openingBook = null
            openBook(book, at)
            return
        }
        // Быстрый клик по другой книге во время анимации переключает выбор,
        // а не открывает первую нажатую книгу после завершения анимации.
        openingJob?.cancel()
        openingToken++
        val token = openingToken
        openingBook = book
        openingJob = scope.launch {
            delay(650)
            if (token == openingToken) {
                openingBook = null
                openBook(book)
            }
        }
    }

    /** Разбирает TXT, чтобы мигрировать старые позиции с глобальным номером абзаца. */
    private suspend fun parsedForPositionMigration(book: Book): ParsedBook? =
        if (book.format == BookFormat.TXT) runCatching { parsedBook(book) }.getOrNull() else null

    private fun normalizedPosition(
        position: BookPosition?,
        book: Book,
        parsed: ParsedBook?,
    ): BookPosition? {
        if (position == null || parsed == null) return position
        return parsed.migrateLegacyReadPosition(position, book.format, settings.reader)
    }

    /** Мигрирует сохранённый прогресс TXT; возвращает актуальные позиции. */
    private fun migrateStoredProgress(book: Book, parsed: ParsedBook?): Pair<BookPosition?, BookPosition?>? {
        val current = progressStore.get(book.id) ?: return null
        val scroll = normalizedPosition(current.scroll, book, parsed)
        val page = normalizedPosition(current.page, book, parsed)
        if (scroll != current.scroll || page != current.page) {
            progressStore.migratePositions(book.id, scroll, page)
        }
        if (parsed != null && parsed.chapters.size > 1) {
            notesStore.migrateLegacyPositions(book.id) { position ->
                parsed.migrateLegacyReadPosition(position, book.format, settings.reader)
            }
        }
        return scroll to page
    }

    private suspend fun pullKosyncNormalized(book: Book, parsed: ParsedBook?): KosyncPull {
        val raw = withContext(Dispatchers.IO) { kosync.pull(book) }
        return if (raw is KosyncPull.Remote) {
            raw.copy(position = normalizedPosition(raw.position, book, parsed))
        } else {
            raw
        }
    }

    fun openBook(book: Book, at: BookPosition? = null) {
        // Отложенная отправка предыдущей позиции не должна перезаписать прогресс,
        // который сейчас будет получен с другого устройства.
        pushJob?.cancel()
        pushJob = null
        // Новый клик по книге отменяет прошлое открытие и его фоновую синхронизацию.
        openBookJob?.cancel()
        openBookJob = null
        pendingReaderJump = null
        if (tts.active && tts.bookId != null && tts.bookId != book.id) {
            tts.stop()
        }
        if (at != null) {
            pendingPosition = at
        }
        openBookJob = scope.launch {
            val parsedForMigration = parsedForPositionMigration(book)
            migrateStoredProgress(book, parsedForMigration)
            if (at != null) {
                pendingPosition = normalizedPosition(at, book, parsedForMigration)
            }
            // Открываем книгу сразу по локальному прогрессу. Сеть (KOSync/Drive)
            // не должна задерживать чтение: раньше клик по книге показывал
            // анимацию, а книга не открывалась, пока не завершится синхронизация.
            openBookNow(book)
            if (at == null) syncProgressAfterOpen(book, parsedForMigration)
        }
    }

    /**
     * Импортирует и открывает книги, переданные приложению при запуске
     * (двойной щелчок по файлу или «Открыть с помощью»). Уже добавленная книга
     * открывается без повторного импорта.
     */
    suspend fun openExternalFiles(args: List<String>) {
        val files = externalBookFiles(args)
        if (files.isEmpty()) return
        val results = withContext(Dispatchers.IO) { library.importFiles(files) }
        val opened = mutableListOf<Book>()
        val duplicates = mutableListOf<Book>()
        val errors = mutableListOf<String>()
        results.forEachIndexed { index, result ->
            val file = files[index]
            when (result) {
                is DesktopLibrary.ImportResult.Imported -> opened += result.book
                DesktopLibrary.ImportResult.Duplicate -> {
                    val existing = library.books.value.firstOrNull {
                        it.sourceFileName == file.name && it.sizeBytes == file.length()
                    } ?: library.books.value.firstOrNull { it.sourceFileName == file.name }
                    if (existing != null) {
                        opened += existing
                        duplicates += existing
                    } else {
                        errors += "${file.name}: уже в библиотеке"
                    }
                }
                is DesktopLibrary.ImportResult.Failed -> errors += "${file.name}: ${result.message}"
            }
        }
        val first = opened.firstOrNull()
        if (first != null) {
            openBook(first)
            when {
                opened.size > 1 -> {
                    showMessage("Открыта книга «${first.title}», добавлено ещё: ${opened.size - 1}")
                }
                first in duplicates -> showMessage("Книга уже есть в библиотеке — открываю «${first.title}»")
            }
        } else if (errors.isNotEmpty()) {
            showMessage("Не удалось открыть книгу: ${errors.first()}")
        }
    }

    /** Фоновая подтяжка свежего прогресса; открытие книги её не ждёт. */
    private suspend fun syncProgressAfterOpen(book: Book, parsedForMigration: ParsedBook?) {
        val before = progressStore.get(book.id)
        val saveVersion = progressSaveVersion
        if (kosync.configured) {
            val remote = pullKosyncNormalized(book, parsedForMigration)
            // Открытие другой книги могло отменить этот фоновый запрос.
            currentCoroutineContext().ensureActive()
            when (remote) {
                is KosyncPull.Remote -> {
                    if (kosync.remoteIsNewer(book, remote)) {
                        if (settings.kosync.conflict == KosyncConflict.Newest) {
                            kosync.applyRemote(book, remote)
                        } else {
                            conflict = ProgressConflict(book, remote)
                        }
                    }
                }
                is KosyncPull.Failed -> showMessage(remote.message)
                else -> Unit
            }
        }
        if (driveProgressConfigured()) {
            runCatching { withContext(Dispatchers.IO) { driveSync.syncProgressNow() } }
            currentCoroutineContext().ensureActive()
            migrateStoredProgress(book, parsedForMigration)
        }
        val after = progressStore.get(book.id)
        // Если пользователь уже сам читал, пока шла сеть, позицию не откатываем.
        if (readingBookId == book.id && saveVersion == progressSaveVersion &&
            after != null && after != before
        ) {
            (after.page ?: after.scroll)?.let { pendingReaderJump = it }
        }
    }

    fun consumePendingReaderJump() {
        pendingReaderJump = null
    }

    private fun openBookNow(book: Book) {
        settingsStore.update { it.copy(lastBookId = book.id) }
        readingBookId = book.id
    }

    /** Забирает и сбрасывает позицию явного перехода при открытии книги. */
    fun consumePendingPosition(): BookPosition? {
        val value = pendingPosition
        pendingPosition = null
        return value
    }

    fun closeBook() {
        val book = readingBook
        readingBookId = null
        pendingReaderJump = null
        openBookJob?.cancel()
        openBookJob = null
        pushJob?.cancel()
        pushJob = null
        if (book != null) {
            val progress = progressStore.get(book.id)
            val position = progress?.page ?: progress?.scroll
            if (progress != null && position != null) {
                // При закрытии отправляем прогресс сразу, не дожидаясь таймера.
                val pushKosync = kosync.configured
                val pushDrive = driveProgressConfigured()
                if (pushKosync || pushDrive) {
                    val actionTime = progress.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                    scope.launch {
                        if (pushKosync) {
                            withContext(Dispatchers.IO) { kosync.push(book, position, progress.percent, actionTime) }
                        }
                        if (pushDrive) {
                            runCatching { driveSync.syncProgressNow() }
                        }
                    }
                }
            }
        }
    }

    /** Принудительная синхронизация всех настроенных источников из главного меню. */
    fun syncAllNow() {
        if (syncRunning) return
        val drive = settings.drive
        val driveReady = drive.refreshToken.isNotBlank() &&
            (drive.syncLibrary || drive.syncSettings || drive.syncProgress || drive.syncStats || drive.syncNotes)
        val kosyncReady = settings.kosync.configured && settings.kosync.enabled
        if (!driveReady && !kosyncReady) {
            showMessage("Синхронизация не настроена")
            return
        }
        syncRunning = true
        scope.launch {
            val messages = mutableListOf<String>()
            try {
                if (kosyncReady) {
                    var received = 0
                    var sent = 0
                    var failed: String? = null
                    var conflictFound = false
                    for (book in books.toList()) {
                        val parsed = parsedForPositionMigration(book)
                        migrateStoredProgress(book, parsed)
                        when (val remote = pullKosyncNormalized(book, parsed)) {
                            is KosyncPull.Remote -> {
                                if (kosync.remoteIsNewer(book, remote)) {
                                    if (settings.kosync.conflict == KosyncConflict.Newest) {
                                        kosync.applyRemote(book, remote)
                                        received++
                                    } else {
                                        conflict = ProgressConflict(book, remote)
                                        conflictFound = true
                                        break
                                    }
                                } else {
                                    val local = progressStore.get(book.id)
                                    val position = local?.page ?: local?.scroll
                                    if (position != null) {
                                        val localTime = local?.updatedAt?.takeIf { it > 0L }
                                            ?: System.currentTimeMillis()
                                        val result = withContext(Dispatchers.IO) {
                                            kosync.push(book, position, local?.percent ?: 0f, localTime)
                                        }
                                        if (result.isSuccess) sent++ else failed = result.exceptionOrNull()?.message
                                    }
                                }
                            }
                            is KosyncPull.Failed -> failed = remote.message
                            else -> Unit
                        }
                    }
                    when {
                        conflictFound -> messages += "KOSync: выберите версию прогресса"
                        failed != null -> messages += "KOSync: $failed"
                        else -> messages += "KOSync: получено $received, отправлено $sent"
                    }
                }
                if (driveReady) {
                    val result = withContext(Dispatchers.IO) { driveSync.sync() }
                    result.onSuccess { messages += it }
                        .onFailure { messages += "Google Drive: ${it.message}" }
                }
                showMessage(messages.joinToString("; ").ifBlank { "Синхронизация не настроена" })
            } finally {
                syncRunning = false
            }
        }
    }

    /** Ручная синхронизация прогресса книги: KOSync и Google Drive. */
    fun syncNow(book: Book) {
        scope.launch {
            val messages = mutableListOf<String>()
            val parsed = parsedForPositionMigration(book)
            migrateStoredProgress(book, parsed)
            if (kosync.configured) {
                when (val remote = pullKosyncNormalized(book, parsed)) {
                    is KosyncPull.Remote -> {
                        if (kosync.remoteIsNewer(book, remote)) {
                            if (settings.kosync.conflict == KosyncConflict.Newest) {
                                kosync.applyRemote(book, remote)
                                if (readingBookId == book.id) {
                                    remote.position?.let { pendingReaderJump = it }
                                }
                                messages += "KOSync: позиция с сервера"
                            } else {
                                conflict = ProgressConflict(book, remote)
                                return@launch
                            }
                        } else {
                            val local = progressStore.get(book.id)
                            val position = local?.page ?: local?.scroll
                            if (position != null) {
                                val localTime = local?.updatedAt?.takeIf { it > 0L }
                                    ?: System.currentTimeMillis()
                                withContext(Dispatchers.IO) {
                                    kosync.push(book, position, local?.percent ?: 0f, localTime)
                                }
                                messages += "KOSync: отправлена моя позиция"
                            } else {
                                messages += "KOSync: сервер не новее"
                            }
                        }
                    }
                    is KosyncPull.Failed -> messages += "KOSync: ${remote.message}"
                    else -> Unit
                }
            }
            if (driveProgressConfigured()) {
                val result = withContext(Dispatchers.IO) { driveSync.syncProgressNow() }
                messages += "Drive: ${result.getOrElse { it.message ?: "ошибка" }}"
            }
            showMessage(messages.joinToString("; ").ifBlank { "Синхронизация не настроена" })
        }
    }

    fun resolveConflict(takeRemote: Boolean) {
        val pending = conflict ?: return
        pushJob?.cancel()
        pushJob = null
        val alreadyOpen = readingBookId == pending.book.id
        if (takeRemote) {
            kosync.applyRemote(pending.book, pending.remote)
            if (alreadyOpen) pending.remote.position?.let { pendingReaderJump = it }
        }
        conflict = null
        if (!alreadyOpen) openBookNow(pending.book)
    }

    /** Загружает книгу из кэша разобранного текста или разбирает файл заново. */
    suspend fun parsedBook(book: Book): ParsedBook = withContext(Dispatchers.IO) {
        val file = library.booksFile(book)
        check(file.exists()) { "Файл книги не найден" }
        val fingerprint = textCacheFingerprint(book.id, file.length(), file.lastModified())
        textCache.read(book.id, fingerprint)?.let { return@withContext it }
        val parsed = BookParser.parse(file, book.format, book.defaultTitle)
        runCatching { textCache.write(book.id, fingerprint, parsed) }
        // Автор и оценка страниц попадают в библиотеку после первого разбора.
        val author = parsed.author?.takeIf { it.isNotBlank() } ?: book.author
        val pages = parsed.estimatedPageCount()
        if (author != book.author || book.pageCount != pages) {
            withContext(Dispatchers.Main) {
                library.updateParsedMetadata(
                    bookId = book.id,
                    expectedTitle = book.title,
                    expectedAuthor = book.author,
                    expectedPageCount = book.pageCount,
                    title = book.title,
                    author = author,
                    pageCount = pages,
                )
            }
        }
        parsed
    }

    /** Сохраняет позицию и (не чаще таймера) отправляет её на сервер синхронизации. */
    fun saveProgress(book: Book, position: BookPosition, pageMode: Boolean, percent: Float) {
        progressSaveVersion += 1
        progressStore.save(book.id, position, pageMode, percent)
        statsStore.recordProgress(book, percent)
        val pushKosync = kosync.configured
        val pushDrive = driveProgressConfigured()
        if (!pushKosync && !pushDrive) return
        val actionTime = System.currentTimeMillis()
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(if (settings.reader.fastSyncEnabled) 1_000L else PUSH_DELAY_MS)
            if (pushKosync) {
                withContext(Dispatchers.IO) { kosync.push(book, position, percent, actionTime) }
            }
            if (pushDrive) {
                val now = System.currentTimeMillis()
                if (now - lastDriveProgressSyncAt >= DRIVE_PROGRESS_INTERVAL_MS) {
                    val result = runCatching { driveSync.syncProgressNow() }
                    // Отмечаем время только после фактической попытки: иначе
                    // отменённая/упавшая отправка блокировала бы следующую на 10 с.
                    lastDriveProgressSyncAt = System.currentTimeMillis()
                    result
                }
            }
        }
    }

    fun recordFeature(key: String) = statsStore.recordFeature(key)

    /** Сохраняет фотоцитату (PNG + метаданные) и отмечает достижение. */
    fun saveQuoteCard(card: QuoteCard): QuoteCard {
        val png = DesktopQuoteCardRenderer.renderPng(card, backgroundFile = { id -> quoteCardsStore.backgroundFile(id) })
        val saved = quoteCardsStore.save(card, png)
        statsStore.recordFeature("photo_quote")
        return saved
    }

    private companion object {
        const val PUSH_DELAY_MS = 4_000L
        const val DRIVE_PROGRESS_INTERVAL_MS = 10_000L
        /** Как в Android: полная синхронизация в фоне не чаще раза в 15 минут. */
        const val DRIVE_AUTO_SYNC_INTERVAL_MS = 15 * 60_000L
        const val DRIVE_FOCUS_SYNC_COOLDOWN_MS = 60_000L
    }
}

/** Доля прочитанного по позиции: символы до главы/абзаца от общего объёма. */
fun ParsedBook.percentAt(position: BookPosition): Float {
    val total = chapters.sumOf { chapter ->
        chapter.paragraphs.sumOf { it.length.toLong() }.coerceAtLeast(1L)
    }.coerceAtLeast(1L)
    var before = 0L
    for (index in 0 until position.chapterIndex.coerceAtMost(chapters.size)) {
        before += chapters[index].paragraphs.sumOf { it.length.toLong() }.coerceAtLeast(1L)
    }
    val chapter = chapters.getOrNull(position.chapterIndex)
    if (chapter != null) {
        for (index in 0 until position.paragraphIndex.coerceAtMost(chapter.paragraphs.size)) {
            before += chapter.paragraphs[index].length
        }
        before += position.offset.coerceAtLeast(0).coerceAtMost(
            chapter.paragraphs.getOrNull(position.paragraphIndex)?.length ?: 0,
        )
    }
    return (before.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}
