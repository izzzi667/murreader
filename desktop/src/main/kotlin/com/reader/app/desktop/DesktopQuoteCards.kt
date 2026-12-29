package com.reader.app.desktop

import com.reader.app.data.QuoteCard
import com.reader.app.data.SyncMerge
import com.reader.app.data.SyncTombstone
import com.reader.app.data.SyncTombstoneType
import com.reader.app.data.isSafeSyncFileName
import com.reader.app.data.safeSyncFileName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Сохранённые фотоцитаты и надгробия удалённых карточек. */
@Serializable
data class QuoteCardsData(
    val cards: List<QuoteCard> = emptyList(),
    val tombstones: List<SyncTombstone> = emptyList(),
)

/**
 * Хранилище фотоцитат: метаданные в `quote_cards.json`, PNG в `quote_cards/<id>.png`,
 * пользовательские фоны в `quote_cards/backgrounds/`. Запись файлов атомарная.
 * Формат карточек совместим с Android-версией и синхронизацией через Google Drive.
 */
class DesktopQuoteCardsStore(
    private val dir: File = AppDirs.quoteCards,
    private val metaFile: File = AppDirs.quoteCardsMeta,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val backgroundsDir: File get() = File(dir, BACKGROUNDS_DIR)

    private val _data = MutableStateFlow(load())
    val data: StateFlow<QuoteCardsData> = _data.asStateFlow()
    val cards: List<QuoteCard> get() = _data.value.cards.sortedByDescending { it.createdAt }

    fun cardsSnapshot(): List<QuoteCard> = cards

    fun imageFile(card: QuoteCard): File =
        File(dir, safeSyncFileName(card.imageFileName, "card_${card.id.hashCode()}.png"))

    fun imageFileById(cardId: String): File =
        File(dir, safeSyncFileName("$cardId.png", "card_${cardId.hashCode()}.png"))

    fun deleteCardImage(cardId: String) {
        runCatching { imageFileById(cardId).delete() }
    }

    fun backgroundFile(backgroundId: String): File? {
        if (!backgroundId.startsWith(QuoteCard.USER_BACKGROUND_PREFIX)) return null
        val name = backgroundId.removePrefix(QuoteCard.USER_BACKGROUND_PREFIX)
        if (!isSafeSyncFileName(name)) return null
        return File(backgroundsDir, name)
    }

    fun backgroundFileByName(name: String): File? {
        if (!isSafeSyncFileName(name)) return null
        return File(backgroundsDir, name)
    }

    /** Сохраняет выбранное пользователем изображение как фон и возвращает id фона. */
    fun saveUserBackground(bytes: ByteArray, extension: String = "jpg"): String {
        val safeExt = extension.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "jpg" }
        val fileName = "${UUID.randomUUID()}.$safeExt"
        writeAtomically(File(backgroundsDir, fileName), bytes)
        return QuoteCard.USER_BACKGROUND_PREFIX + fileName
    }

    fun writeBackground(name: String, bytes: ByteArray) {
        if (!isSafeSyncFileName(name)) return
        writeAtomically(File(backgroundsDir, name), bytes)
    }

    /** Удаляет пользовательский фон, если он больше не используется карточками. */
    fun deleteUserBackground(backgroundId: String): Boolean {
        if (!backgroundId.startsWith(QuoteCard.USER_BACKGROUND_PREFIX)) return false
        if (_data.value.cards.any { it.backgroundId == backgroundId }) return false
        val file = backgroundFile(backgroundId) ?: return false
        return runCatching { file.delete() }.getOrDefault(false)
    }

    /** Сохраняет PNG и добавляет или обновляет запись с тем же id. */
    @Synchronized
    fun save(card: QuoteCard, png: ByteArray): QuoteCard {
        val stored = card.copy(updatedAt = System.currentTimeMillis())
        writeAtomically(imageFile(stored), png)
        val current = _data.value
        val cards = if (current.cards.any { it.id == stored.id }) {
            current.cards.map { if (it.id == stored.id) stored else it }
        } else {
            current.cards + stored
        }
        _data.value = current.copy(cards = cards)
        persist()
        return stored
    }

    fun writeCardImage(card: QuoteCard, png: ByteArray) {
        writeAtomically(imageFile(card), png)
    }

    fun deleteCardImage(card: QuoteCard) {
        runCatching { imageFile(card).delete() }
    }

    @Synchronized
    fun remove(cardId: String) {
        val current = _data.value
        val removed = current.cards.firstOrNull { it.id == cardId } ?: return
        val cards = current.cards.filterNot { it.id == cardId }
        _data.value = current.copy(
            cards = cards,
            tombstones = SyncMerge.mergeTombstones(
                current.tombstones,
                listOf(SyncTombstone(SyncTombstoneType.QUOTE_CARD, cardId, System.currentTimeMillis())),
            ),
        )
        persist()
        runCatching { imageFile(removed).delete() }
        val background = removed.backgroundId
        if (background.startsWith(QuoteCard.USER_BACKGROUND_PREFIX) &&
            cards.none { it.backgroundId == background }
        ) {
            runCatching { backgroundFile(background)?.delete() }
        }
    }

    @Synchronized
    fun replaceAll(cards: List<QuoteCard>, tombstones: List<SyncTombstone> = _data.value.tombstones) {
        _data.value = QuoteCardsData(cards = cards, tombstones = tombstones)
        persist()
    }

    @Synchronized
    fun setTombstones(tombstones: List<SyncTombstone>) {
        _data.value = _data.value.copy(tombstones = tombstones)
        persist()
    }

    private fun load(): QuoteCardsData {
        if (!metaFile.isFile) return QuoteCardsData()
        return runCatching { json.decodeFromString<QuoteCardsData>(metaFile.readText()) }
            .getOrDefault(QuoteCardsData())
    }

    @Synchronized
    private fun persist() {
        runCatching {
            writeAtomically(metaFile, json.encodeToString(_data.value).toByteArray())
        }
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
        restrictToOwner(target)
    }

    companion object {
        const val BACKGROUNDS_DIR = "backgrounds"
    }
}
