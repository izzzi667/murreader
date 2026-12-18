package com.reader.app.parser

data class ParsedBook(
    val title: String,
    val author: String?,
    val chapters: List<Chapter>,
) {
    data class Chapter(
        val title: String?,
        val paragraphs: List<String>,
    )
}
