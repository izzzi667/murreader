package com.reader.app.data

import kotlinx.serialization.Serializable

/** Позиция в книге: глава и абзац внутри неё (не зависит от шрифта и вёрстки). */
@Serializable
data class BookPosition(
    val chapterIndex: Int,
    val paragraphIndex: Int,
    /** Смещение в тексте главы: для прогресса страниц, у закладок и цитат 0. */
    val offset: Int = 0,
)
