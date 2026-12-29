package com.reader.app.data

import kotlinx.serialization.Serializable

/**
 * Позиция в книге: глава и абзац внутри неё (не зависит от шрифта и вёрстки).
 * Для TXT-книг, разбитых на главы начиная с версии с `TxtParser.CHAPTER_TARGET_CHARS`,
 * старые позиции мигрируются через `ParsedBook.migrateLegacyReadPosition`.
 */
@Serializable
data class BookPosition(
    val chapterIndex: Int,
    val paragraphIndex: Int,
    /** Смещение в тексте главы: для прогресса страниц, у закладок и цитат 0. */
    val offset: Int = 0,
)
