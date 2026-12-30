package com.reader.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryTitleTest {

    @Test
    fun `titles shorter than 512 characters are not truncated`() {
        assertEquals(Int.MAX_VALUE, libraryTitleMaxLines(""))
        assertEquals(Int.MAX_VALUE, libraryTitleMaxLines("Короткое название"))
        assertEquals(Int.MAX_VALUE, libraryTitleMaxLines("а".repeat(511)))
    }

    @Test
    fun `titles of 512 characters and longer collapse to two lines`() {
        assertEquals(2, libraryTitleMaxLines("а".repeat(512)))
        assertEquals(2, libraryTitleMaxLines("а".repeat(2000)))
    }
}
