package com.reader.app.data

import com.reader.app.parser.ParsedBook
import kotlin.math.roundToLong
import kotlin.math.roundToInt

/**
 * Чистая логика RSVP-чтения (показ по одному слову с точкой оптимального
 * распознавания ORP). Не зависит от Android: её используют и тесты, и UI.
 */

/** Знак препинания в конце слова, задающий дополнительную паузу. */
enum class RsvpPauseKind { None, Comma, Semicolon, Colon, Period, Question, Exclamation }

/** Один токен RSVP: слово вместе с примыкающей пунктуацией. */
data class RsvpWord(
    /** Текст для показа: слово и относящаяся к нему пунктуация. */
    val text: String,
    /** Индекс буквы/цифры в [text], на которой находится ORP. */
    val orpIndex: Int,
    /** Позиция начала слова в книге (смещение в абзаце). */
    val position: BookPosition,
    /** Знак в конце токена, задающий дополнительную паузу. */
    val pause: RsvpPauseKind,
    /** Последнее слово абзаца: после него добавляется пауза между абзацами. */
    val paragraphEnd: Boolean,
)

/** Стратегия выбора ORP; можно заменить для другого языка или правил. */
interface OrpStrategy {
    fun orpIndex(text: String): Int
}

/**
 * Классическая таблица Spritz: 1–2 буквы — первая, 3–5 — вторая,
 * 6–9 — третья, 10–13 — четвёртая, 14+ — пятая.
 */
object DefaultOrpStrategy : OrpStrategy {
    override fun orpIndex(text: String): Int {
        val letters = text.indices.filter { text[it].isLetterOrDigit() }
        if (letters.isEmpty()) {
            val firstVisible = text.indexOfFirst { !it.isWhitespace() }
            return if (firstVisible >= 0) firstVisible else 0
        }
        val position = when (letters.size) {
            in 1..2 -> 0
            in 3..5 -> 1
            in 6..9 -> 2
            in 10..13 -> 3
            else -> 4
        }
        return letters[position.coerceAtMost(letters.lastIndex)]
    }
}

/** Токен абзаца с сохранённым смещением в исходном тексте. */
data class RsvpToken(
    val text: String,
    val offset: Int,
)

private val TRAILING_CLOSERS = setOf('"', '\'', '»', '”', '’', ')', ']', '}')

/**
 * Разбивает абзац на токены, сохраняя пунктуацию:
 * знаки при словах остаются при них, отдельные тире/кавычки/многоточия
 * приклеиваются к соседнему слову. Пробельные токены не теряются как слова.
 */
fun tokenizeRsvpParagraph(paragraph: String): List<RsvpToken> {
    if (paragraph.isBlank()) return emptyList()
    val raw = mutableListOf<RsvpToken>()
    var i = 0
    while (i < paragraph.length) {
        while (i < paragraph.length && paragraph[i].isWhitespace()) i++
        if (i >= paragraph.length) break
        val start = i
        while (i < paragraph.length && !paragraph[i].isWhitespace()) i++
        raw += RsvpToken(paragraph.substring(start, i), start)
    }

    val result = mutableListOf<RsvpToken>()
    var pending: RsvpToken? = null
    for (token in raw) {
        val hasWord = token.text.any { it.isLetterOrDigit() }
        if (hasWord) {
            val prefix = pending
            val text = if (prefix != null) "${prefix.text} ${token.text}" else token.text
            // Позиция — начало самого слова, а не приклеенного тире.
            result += RsvpToken(text, token.offset)
            pending = null
        } else {
            pending = if (pending == null) {
                token
            } else {
                RsvpToken("${pending.text} ${token.text}", pending.offset)
            }
        }
    }
    pending?.let { tail ->
        if (result.isEmpty()) {
            result += tail
        } else {
            val last = result.removeAt(result.lastIndex)
            result += RsvpToken("${last.text} ${tail.text}", last.offset)
        }
    }
    return result
}

/** Знак в конце токена (сквозь закрывающие кавычки и скобки). */
fun rsvpPauseKind(text: String): RsvpPauseKind {
    var i = text.lastIndex
    while (i >= 0) {
        val ch = text[i]
        if (ch.isWhitespace() || ch in TRAILING_CLOSERS) {
            i--
            continue
        }
        return when (ch) {
            ',' -> RsvpPauseKind.Comma
            ';' -> RsvpPauseKind.Semicolon
            ':' -> RsvpPauseKind.Colon
            '.', '…' -> RsvpPauseKind.Period
            '?' -> RsvpPauseKind.Question
            '!' -> RsvpPauseKind.Exclamation
            else -> RsvpPauseKind.None
        }
    }
    return RsvpPauseKind.None
}

/** Сборка последовательности слов RSVP из разобранной книги. */
object RsvpText {
    fun words(
        book: ParsedBook,
        orp: OrpStrategy = DefaultOrpStrategy,
    ): List<RsvpWord> {
        val words = ArrayList<RsvpWord>()
        book.chapters.forEachIndexed { chapterIndex, chapter ->
            chapter.paragraphs.forEachIndexed { paragraphIndex, paragraph ->
                val tokens = tokenizeRsvpParagraph(paragraph)
                tokens.forEachIndexed { tokenIndex, token ->
                    words += RsvpWord(
                        text = token.text,
                        orpIndex = orp.orpIndex(token.text).coerceIn(0, token.text.lastIndex.coerceAtLeast(0)),
                        position = BookPosition(chapterIndex, paragraphIndex, token.offset),
                        pause = rsvpPauseKind(token.text),
                        paragraphEnd = tokenIndex == tokens.lastIndex,
                    )
                }
            }
        }
        return words
    }
}

/** Дополнительная пауза после слова по настройкам, мс. */
fun rsvpPauseExtraMs(word: RsvpWord, settings: ReaderSettings): Int {
    val punctuation = when (word.pause) {
        RsvpPauseKind.None -> 0
        RsvpPauseKind.Comma -> settings.rsvpCommaPauseMs
        RsvpPauseKind.Semicolon -> settings.rsvpSemicolonPauseMs
        RsvpPauseKind.Colon -> settings.rsvpColonPauseMs
        RsvpPauseKind.Period -> settings.rsvpPeriodPauseMs
        RsvpPauseKind.Question -> settings.rsvpQuestionPauseMs
        RsvpPauseKind.Exclamation -> settings.rsvpExclamationPauseMs
    }
    val paragraph = if (word.paragraphEnd) settings.rsvpParagraphPauseMs else 0
    return (punctuation + paragraph).coerceAtLeast(0)
}

/** Полное время показа слова: базовый такт по WPM плюс паузы. */
fun rsvpWordDurationMs(word: RsvpWord, settings: ReaderSettings): Long {
    val wpm = settings.rsvpWpm.coerceIn(100, 1000)
    val base = 60_000.0 / wpm
    return (base + rsvpPauseExtraMs(word, settings)).roundToLong().coerceAtLeast(16L)
}

/** Индекс слова, ближайшего к позиции книги (для восстановления прогресса). */
fun rsvpWordIndexForPosition(
    words: List<RsvpWord>,
    position: BookPosition,
    paragraphStarts: List<IntArray>? = null,
): Int {
    if (words.isEmpty()) return 0
    // Позиция постраничного/прокруточного режима хранит offset в тексте главы,
    // а слова RSVP — offset внутри абзаца. Переводим в координаты абзаца.
    val paragraphStart = paragraphStarts
        ?.getOrNull(position.chapterIndex)
        ?.getOrNull(position.paragraphIndex)
    val paragraphOffset = if (paragraphStart == null) {
        position.offset
    } else {
        (position.offset - paragraphStart).coerceAtLeast(0)
    }
    var lastAtOrBefore: Int? = null
    var firstInParagraph: Int? = null
    var firstInChapter: Int? = null
    var firstAfterChapter: Int? = null
    for (index in words.indices) {
        val p = words[index].position
        if (p.chapterIndex == position.chapterIndex) {
            if (firstInChapter == null) firstInChapter = index
            if (p.paragraphIndex == position.paragraphIndex) {
                if (firstInParagraph == null) firstInParagraph = index
                if (p.offset <= paragraphOffset) lastAtOrBefore = index
            }
        } else if (p.chapterIndex > position.chapterIndex && firstAfterChapter == null) {
            firstAfterChapter = index
        }
    }
    return lastAtOrBefore ?: firstInParagraph ?: firstInChapter ?: firstAfterChapter ?: 0
}

/**
 * Позиция слова в координатах [BookPosition.offset] постраничного режима:
 * смещение от начала текста главы (с учётом заголовка, отступов и разделителей).
 */
fun RsvpWord.chapterPosition(paragraphStarts: List<IntArray>): BookPosition {
    val start = paragraphStarts.getOrNull(position.chapterIndex)?.getOrNull(position.paragraphIndex) ?: 0
    return BookPosition(position.chapterIndex, position.paragraphIndex, start + position.offset)
}

/** Доля прогресса по индексу слова: 0 у первого слова, 1 у последнего. */
fun rsvpFraction(index: Int, total: Int): Float =
    if (total <= 1) 0f else index.coerceIn(0, total - 1).toFloat() / (total - 1)

/** Индекс слова по доле прогресса (перемотка полосой). */
fun rsvpIndexForFraction(fraction: Float, total: Int): Int =
    if (total <= 1) 0 else (fraction.coerceIn(0f, 1f) * (total - 1)).roundToInt().coerceIn(0, total - 1)
