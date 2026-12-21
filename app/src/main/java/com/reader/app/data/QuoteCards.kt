package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Шрифт надписи на фотоцитате. */
@Serializable
enum class QuoteCardFont { Serif, Sans, Handwritten, Mono }

/**
 * Сохранённая фотоцитата: квадратная картинка 1:1 с настройками оформления.
 * Сама PNG-картинка лежит в files/quote_cards/<id>.png, а здесь хранится только описание.
 *
 * Положение цитаты и автора — центр текстового блока в долях стороны карточки (0..1):
 * пользователь перетягивает блоки пальцем прямо на предпросмотре.
 */
@Serializable
data class QuoteCard(
    val id: String,
    val text: String,
    val author: String = "",
    val book: String = "",
    val backgroundId: String = DEFAULT_BACKGROUND_ID,
    val quoteFont: QuoteCardFont = QuoteCardFont.Serif,
    val quoteX: Float = 0.5f,
    val quoteY: Float = 0.5f,
    val quoteSize: Float = 1f,
    val quoteColor: Int = WHITE_COLOR,
    val authorFont: QuoteCardFont = QuoteCardFont.Sans,
    val authorX: Float = 0.5f,
    val authorY: Float = 0.88f,
    val authorSize: Float = 1f,
    val authorColor: Int = WHITE_COLOR,
    /** Размытие фона: 0 — без размытия, 1 — максимальное. */
    val backgroundBlur: Float = 0f,
    /** Положение центра квадратной области обрезки выбранного фона (доли 0..1). */
    val backgroundCropX: Float = 0.5f,
    val backgroundCropY: Float = 0.5f,
    /** Масштаб обрезки выбранного фона: 1 — вписать меньшую сторону, больше — ближе. */
    val backgroundZoom: Float = 1f,
    val createdAt: Long = 0L,
) {
    val imageFileName: String get() = "$id.png"

    companion object {
        const val DEFAULT_BACKGROUND_ID = "sunset_sea"
        const val WHITE_COLOR = 0xFFFFFFFF.toInt()
        const val USER_BACKGROUND_PREFIX = "user:"
    }
}

/**
 * Хранилище избранных фотоцитат: метаданные — в общем DataStore, PNG — отдельными файлами.
 * Файлы пишутся атомарно (временный файл + переименование), чтобы не оставить битую картинку.
 */
class QuoteCardsStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    private val cardsDir: File
        get() = File(appContext.filesDir, DIR_NAME)

    private val backgroundsDir: File
        get() = File(cardsDir, BACKGROUNDS_DIR)

    fun cards(): Flow<List<QuoteCard>> = appContext.readerDataStore.data.map { prefs ->
        prefs[cardsKey()].decodeCards().sortedByDescending { it.createdAt }
    }

    fun imageFile(card: QuoteCard): File = File(cardsDir, card.imageFileName)

    /** Файл пользовательского фона по id вида `user:<имя файла>`. */
    fun backgroundFile(backgroundId: String): File? {
        if (!backgroundId.startsWith(QuoteCard.USER_BACKGROUND_PREFIX)) return null
        val name = backgroundId.removePrefix(QuoteCard.USER_BACKGROUND_PREFIX)
        if (name.isBlank() || name.contains('/') || name.contains('\\')) return null
        return File(backgroundsDir, name)
    }

    /** Сохраняет выбранное пользователем фото (оригинал для повторной обрезки) и возвращает id фона. */
    suspend fun saveUserBackground(bytes: ByteArray, extension: String = "jpg"): String {
        val fileName = "${UUID.randomUUID()}.$extension"
        withContext(Dispatchers.IO) {
            val dir = backgroundsDir
            dir.mkdirs()
            val target = File(dir, fileName)
            val tmp = File(dir, "$fileName.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    error("Не удалось сохранить фон")
                }
            }
        }
        return QuoteCard.USER_BACKGROUND_PREFIX + fileName
    }

    /** Сохраняет PNG и обновляет (или добавляет) запись с тем же id. */
    suspend fun save(card: QuoteCard, png: ByteArray) {
        withContext(Dispatchers.IO) {
            val dir = cardsDir
            dir.mkdirs()
            val target = imageFile(card)
            val tmp = File(dir, "${card.id}.tmp")
            tmp.writeBytes(png)
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    error("Не удалось сохранить картинку")
                }
            }
        }
        appContext.readerDataStore.edit { prefs ->
            val current = prefs[cardsKey()].decodeCards()
            val updated = if (current.any { it.id == card.id }) {
                current.map { if (it.id == card.id) card else it }
            } else {
                current + card
            }
            prefs[cardsKey()] = json.encodeToString(updated)
        }
    }

    suspend fun remove(cardId: String) {
        var removedBackground: String? = null
        appContext.readerDataStore.edit { prefs ->
            val current = prefs[cardsKey()].decodeCards()
            val removed = current.firstOrNull { it.id == cardId }
            val updated = current.filterNot { it.id == cardId }
            prefs[cardsKey()] = json.encodeToString(updated)
            val bg = removed?.backgroundId
            if (bg != null && bg.startsWith(QuoteCard.USER_BACKGROUND_PREFIX) &&
                updated.none { it.backgroundId == bg }
            ) {
                removedBackground = bg
            }
        }
        withContext(Dispatchers.IO) {
            File(cardsDir, "$cardId.png").delete()
            removedBackground?.let { backgroundFile(it)?.delete() }
        }
    }

    private fun String?.decodeCards(): List<QuoteCard> =
        this?.let { runCatching { json.decodeFromString<List<QuoteCard>>(it) }.getOrDefault(emptyList()) }
            ?: emptyList()

    private fun cardsKey() = stringPreferencesKey(KEY_CARDS)

    companion object {
        const val DIR_NAME = "quote_cards"
        const val BACKGROUNDS_DIR = "backgrounds"
        const val KEY_CARDS = "quote_cards"
    }
}
