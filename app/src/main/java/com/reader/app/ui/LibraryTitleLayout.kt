package com.reader.app.ui

/** Названия короче этого предела в списке и сетке показываются целиком. */
internal const val LIBRARY_TITLE_FULL_LIMIT = 512

/** Число строк названия книги: до 512 символов — без обрезки, длиннее — две строки. */
internal fun libraryTitleMaxLines(title: String, collapsedLines: Int = 2): Int =
    if (title.length < LIBRARY_TITLE_FULL_LIMIT) Int.MAX_VALUE else collapsedLines
