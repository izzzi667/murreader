package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergeTest {

    @Test
    fun settingsThreeWayMerge() {
        val base = mapOf("a" to "1", "b" to "2")
        val local = mapOf("a" to "1", "b" to "20", "c" to "x")
        val remote = mapOf("a" to "10", "b" to "2")
        val merged = SyncMerge.mergeSettings(base, local, remote)
        assertEquals(mapOf("a" to "10", "b" to "20", "c" to "x"), merged)
    }

    @Test
    fun settingsDeletionAndConflict() {
        // Удалено на сервере, локально не менялось — удаляем.
        assertEquals(
            emptyMap<String, String>(),
            SyncMerge.mergeSettings(mapOf("k" to "1"), emptyMap(), mapOf("k" to "1")),
        )
        // Обе стороны изменили по-разному — остаётся локальное значение.
        assertEquals(
            mapOf("k" to "local"),
            SyncMerge.mergeSettings(mapOf("k" to "base"), mapOf("k" to "local"), mapOf("k" to "remote")),
        )
        // Локально удалено, в базе было — удаляем, если сервер не менял.
        assertEquals(
            emptyMap<String, String>(),
            SyncMerge.mergeSettings(mapOf("k" to "base"), emptyMap(), mapOf("k" to "base")),
        )
        // Локально удалено, на сервере новое значение — конфликт, побеждает локальное удаление.
        assertEquals(
            emptyMap<String, String>(),
            SyncMerge.mergeSettings(mapOf("k" to "base"), emptyMap(), mapOf("k" to "remote")),
        )
    }

    @Test
    fun settingsValuesRoundTripWithTypes() {
        val values = listOf(
            true,
            42,
            1234567890123L,
            1.5f,
            2.25,
            "строка: с двоеточием",
            setOf("a", "b"),
        )
        values.forEach { value ->
            val encoded = SyncSettingsCodec.encode(value)
            assertEquals(value, SyncSettingsCodec.decode(encoded))
        }
        assertEquals(null, SyncSettingsCodec.decode("i:не число"))
        assertEquals(null, SyncSettingsCodec.decode("без разделителя"))
    }

    @Test
    fun settingsKeysExcludeProgressAndNotes() {
        assertTrue(SyncKeys.isSyncableSettingKey("font_size"))
        assertTrue(SyncKeys.isSyncableSettingKey("app_orientation"))
        assertTrue(SyncKeys.isSyncableSettingKey("page_turn"))
        assertTrue(!SyncKeys.isSyncableSettingKey("progress_123e4567-e89b-12d3-a456-426614174000"))
        assertTrue(!SyncKeys.isSyncableSettingKey("page_123e4567-e89b-12d3-a456-426614174000"))
        assertTrue(!SyncKeys.isSyncableSettingKey("position_books"))
        assertTrue(!SyncKeys.isSyncableSettingKey("bookmarks_x"))
        assertTrue(!SyncKeys.isSyncableSettingKey("quotes_x"))
        assertTrue(!SyncKeys.isSyncableSettingKey("quote_cards"))
        assertTrue(!SyncKeys.isSyncableSettingKey("drive_sync_settings"))
        assertTrue(SyncKeys.isCredentialKey("deepl_api_key"))
        assertTrue(!SyncKeys.isCredentialKey("font_size"))
    }

    @Test
    fun booksMergeLastWriteWinsAndTombstones() {
        val local = listOf(
            Book(id = "b1", title = "Локальная", fileName = "b1_a.txt", format = BookFormat.TXT, addedAt = 10, updatedAt = 100),
            Book(id = "b2", title = "Удалённая", fileName = "b2_b.txt", format = BookFormat.TXT, addedAt = 10, updatedAt = 100),
            Book(id = "b3", title = "Воскресшая", fileName = "b3_c.txt", format = BookFormat.TXT, addedAt = 10, updatedAt = 500),
        )
        val remote = listOf(
            Book(id = "b1", title = "Серверная", fileName = "b1_a.txt", format = BookFormat.TXT, addedAt = 10, updatedAt = 200),
            Book(id = "b4", title = "Новая", fileName = "b4_d.txt", format = BookFormat.TXT, addedAt = 300, updatedAt = 300),
        )
        val tombstones = listOf(
            SyncTombstone(SyncTombstoneType.BOOK, "b2", deletedAt = 300),
            SyncTombstone(SyncTombstoneType.BOOK, "b3", deletedAt = 400),
        )
        val merged = SyncMerge.mergeBooks(local, listOf(remote), tombstones)
        assertEquals(listOf("b4", "b1", "b3"), merged.map { it.id })
        assertEquals("Серверная", merged.first { it.id == "b1" }.title)
        // b3 обновлена позже удаления (500 > 400) — запись остаётся.
        assertTrue(merged.any { it.id == "b3" })
        assertTrue(merged.none { it.id == "b2" })
    }

    @Test
    fun bookmarksAndQuotesMergeWithTombstones() {
        val localBookmarks = mapOf(
            "b1" to listOf(
                Bookmark(id = "m1", position = BookPosition(0, 1), preview = "старое", createdAt = 10, updatedAt = 50),
                Bookmark(id = "m2", position = BookPosition(0, 2), preview = "удалённое", createdAt = 10, updatedAt = 50),
            ),
        )
        val remoteBookmarks = mapOf(
            "b1" to listOf(
                Bookmark(id = "m1", position = BookPosition(0, 1), preview = "новое", createdAt = 10, updatedAt = 100),
                Bookmark(id = "m3", position = BookPosition(0, 3), preview = "серверное", createdAt = 20, updatedAt = 20),
            ),
        )
        val tombstones = listOf(SyncTombstone(SyncTombstoneType.BOOKMARK, "m2", deletedAt = 80))
        val mergedBookmarks = SyncMerge.mergeBookmarks(localBookmarks, listOf(remoteBookmarks), tombstones)
        val list = mergedBookmarks["b1"].orEmpty()
        assertEquals(listOf("m1", "m3"), list.map { it.id }.sorted())
        assertEquals("новое", list.first { it.id == "m1" }.preview)
        assertEquals("серверное", list.first { it.id == "m3" }.preview)

        val localQuotes = mapOf(
            "b1" to listOf(
                Quote(id = "q1", position = BookPosition(0, 1), text = "цитата", createdAt = 10, updatedAt = 10),
                Quote(id = "q2", position = BookPosition(0, 2), text = "удалить", createdAt = 10, updatedAt = 10),
            ),
        )
        val remoteQuotes = mapOf(
            "b2" to listOf(
                Quote(id = "q1", position = BookPosition(0, 1), text = "обновлённая", createdAt = 10, updatedAt = 200),
                Quote(id = "q3", position = BookPosition(0, 3), text = "новая", createdAt = 30, updatedAt = 30),
            ),
        )
        val quoteTombstones = listOf(SyncTombstone(SyncTombstoneType.QUOTE, "q2", deletedAt = 20))
        val mergedQuotes = SyncMerge.mergeQuotes(localQuotes, listOf(remoteQuotes), quoteTombstones)
        val quotes = mergedQuotes.values.flatten()
        assertEquals(listOf("q1", "q3"), quotes.map { it.id }.sorted())
        assertEquals("обновлённая", quotes.first { it.id == "q1" }.text)
        assertEquals("b2", mergedQuotes.entries.first { "q1" in it.value.map { q -> q.id } }.key)
    }

    @Test
    fun quoteCardsMergeWithTombstones() {
        val local = listOf(
            QuoteCard(id = "c1", text = "старая", createdAt = 10, updatedAt = 50),
            QuoteCard(id = "c2", text = "удалённая", createdAt = 10, updatedAt = 50),
        )
        val remote = listOf(
            QuoteCard(id = "c1", text = "новая", createdAt = 10, updatedAt = 100),
            QuoteCard(id = "c3", text = "серверная", createdAt = 20, updatedAt = 20),
        )
        val tombstones = listOf(SyncTombstone(SyncTombstoneType.QUOTE_CARD, "c2", deletedAt = 80))
        val merged = SyncMerge.mergeQuoteCards(local, listOf(remote), tombstones)
        assertEquals(listOf("c1", "c3"), merged.map { it.id })
        assertEquals("новая", merged.first { it.id == "c1" }.text)
    }

    @Test
    fun progressMatchesByBookIdOrDocumentHash() {
        val local = SyncProgressRecord(
            bookId = "local-id",
            documents = listOf("md5-a", "md5-b"),
            updatedAt = 100,
            scrollPosition = BookPosition(1, 2),
            percent = 0.2f,
        )
        val sameBook = SyncProgressRecord(bookId = "local-id", documents = emptyList(), updatedAt = 200, percent = 0.3f)
        val sameDoc = SyncProgressRecord(bookId = "other-id", documents = listOf("md5-b"), updatedAt = 300, percent = 0.4f)
        val unrelated = SyncProgressRecord(bookId = "x", documents = listOf("md5-z"), updatedAt = 999, percent = 0.9f)
        assertTrue(SyncMerge.progressMatches(local, sameBook))
        assertTrue(SyncMerge.progressMatches(local, sameDoc))
        assertTrue(!SyncMerge.progressMatches(local, unrelated))

        val newest = SyncMerge.newestProgress(
            listOf(local, sameBook, sameDoc, unrelated),
            setOf("md5-b"),
            "local-id",
        )
        assertEquals(300L, newest?.updatedAt)
        assertEquals("other-id", newest?.bookId)
    }

    @Test
    fun tombstonesMergeKeepsLatestDeletion() {
        val merged = SyncMerge.mergeTombstones(
            listOf(SyncTombstone(SyncTombstoneType.BOOK, "b1", 100)),
            listOf(
                SyncTombstone(SyncTombstoneType.BOOK, "b1", 200),
                SyncTombstone(SyncTombstoneType.QUOTE, "q1", 50),
            ),
        )
        assertEquals(2, merged.size)
        assertEquals(200L, merged.first { it.id == "b1" }.deletedAt)
        assertEquals(SyncTombstoneType.QUOTE, merged.first { it.id == "q1" }.type)
    }
}
