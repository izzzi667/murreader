package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun unchangedRemoteSettingsSnapshotsDoNotRevertLocalChanges() {
        val base = mapOf("theme" to SyncSettingsCodec.encode("Sepia"))
        val local = mapOf("theme" to SyncSettingsCodec.encode("Dark"))
        val seen = mapOf("desktop" to 100L)
        // Снапшот давно не синхронизировавшегося десктопа не менялся — его старую
        // тему нельзя принимать за новое изменение и откатывать тёмную тему телефона.
        val stale = RemoteSettingsSnapshot(
            deviceId = "desktop",
            updatedAt = 100L,
            values = mapOf("theme" to SyncSettingsCodec.encode("Sepia")),
        )
        val (merged, sameSeen) = SyncMerge.mergeSettingsSnapshots(base, local, seen, listOf(stale))
        assertEquals(local, merged)
        assertEquals(seen, sameSeen)

        // На десктопе действительно сменили тему и загрузили новый снапшот — она применяется,
        // если локально тему не меняли.
        val fresh = RemoteSettingsSnapshot(
            deviceId = "desktop",
            updatedAt = 200L,
            values = mapOf("theme" to SyncSettingsCodec.encode("Cocoa")),
        )
        val (mergedFresh, freshSeen) = SyncMerge.mergeSettingsSnapshots(base, base, seen, listOf(fresh))
        assertEquals(mapOf("theme" to SyncSettingsCodec.encode("Cocoa")), mergedFresh)
        assertEquals(mapOf("desktop" to 200L), freshSeen)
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
    fun quoteCardEditedDuringSyncWinsInMerge() {
        val remote = listOf(QuoteCard(id = "c1", text = "снимок", createdAt = 10, updatedAt = 100))
        val editedLocal = listOf(QuoteCard(id = "c1", text = "правка", createdAt = 10, updatedAt = 200))
        val merged = SyncMerge.mergeQuoteCards(editedLocal, listOf(remote), emptyList())
        assertEquals("правка", merged.single().text)
    }

    @Test
    fun assetSelectionKeepsEditsMadeDuringSynchronization() {
        // Локальная версия новее — её PNG не заменяется удалённой.
        assertEquals("local", SyncMerge.selectSyncedAssetHash(true, "local", "remote", "local"))
        // Файл изменили после снимка — текущие байты важнее любой версии из снапшотов.
        assertEquals("edited", SyncMerge.selectSyncedAssetHash(false, "snapshot", "remote", "edited"))
        // Локальный файл не менялся, удалённый новее.
        assertEquals("remote", SyncMerge.selectSyncedAssetHash(false, "local", "remote", "local"))
        // Удалённого файла нет — остаётся локальный.
        assertEquals("local", SyncMerge.selectSyncedAssetHash(true, "local", null, "local"))
        assertNull(SyncMerge.selectSyncedAssetHash(false, null, null, null))
    }

    @Test
    fun changedLocalAssetIsNeverReplacedByDownload() {
        assertTrue(SyncMerge.canReplaceSyncedAsset("hash", "hash"))
        assertTrue(SyncMerge.canReplaceSyncedAsset(null, null))
        assertFalse(SyncMerge.canReplaceSyncedAsset("hash", "new"))
        assertFalse(SyncMerge.canReplaceSyncedAsset(null, "new"))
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
    fun progressDataMergeTakesMaximumsAndEarliestUnlocks() {
        val local = ProgressData(
            days = mapOf(
                "2026-12-21" to DayStats(
                    readSeconds = 120,
                    listenSeconds = 0,
                    appSeconds = 300,
                    books = setOf("b1"),
                    night = true,
                ),
            ),
            unlocked = mapOf("streak_3" to 200L),
            counters = ProgressCounters(features = setOf("bookmark"), finishedBooks = setOf("b1")),
        )
        val remote = ProgressData(
            days = mapOf(
                "2026-12-21" to DayStats(
                    readSeconds = 60,
                    listenSeconds = 90,
                    appSeconds = 100,
                    books = setOf("b2"),
                    morning = true,
                ),
                "2026-12-22" to DayStats(readSeconds = 30),
            ),
            unlocked = mapOf("streak_3" to 100L, "read_1h" to 50L),
            counters = ProgressCounters(
                features = setOf("quote"),
                finishedBooks = setOf("b2"),
                authors = setOf("пушкин"),
            ),
        )
        val merged = SyncMerge.mergeProgressData(local, listOf(remote))
        val day = merged.days.getValue("2026-12-21")
        assertEquals(120L, day.readSeconds)
        assertEquals(90L, day.listenSeconds)
        assertEquals(300L, day.appSeconds)
        assertEquals(setOf("b1", "b2"), day.books)
        assertTrue(day.night)
        assertTrue(day.morning)
        assertEquals(30L, merged.days.getValue("2026-12-22").readSeconds)
        assertEquals(100L, merged.unlocked.getValue("streak_3"))
        assertEquals(50L, merged.unlocked.getValue("read_1h"))
        assertEquals(setOf("bookmark", "quote"), merged.counters.features)
        assertEquals(setOf("b1", "b2"), merged.counters.finishedBooks)
        assertEquals(setOf("пушкин"), merged.counters.authors)
    }

    @Test
    fun progressDataMergeIsIdempotent() {
        val a = ProgressData(
            days = mapOf("2026-12-21" to DayStats(readSeconds = 10, books = setOf("b1"))),
            unlocked = mapOf("x" to 5L),
        )
        val b = ProgressData(
            days = mapOf("2026-12-21" to DayStats(readSeconds = 20, books = setOf("b2"))),
            unlocked = mapOf("x" to 3L),
        )
        val once = SyncMerge.mergeProgressData(a, listOf(b))
        val twice = SyncMerge.mergeProgressData(once, listOf(b, a))
        assertEquals(once, twice)
    }

    @Test
    fun progressDataMergeDropsDataOlderThanLastReset() {
        val old = ProgressData(
            days = mapOf("2026-12-20" to DayStats(readSeconds = 500)),
            unlocked = mapOf("streak_3" to 10L),
        )
        val reset = ProgressData(resetAt = 1000L)
        val afterReset = ProgressData(
            resetAt = 1000L,
            days = mapOf("2026-12-21" to DayStats(readSeconds = 40)),
            unlocked = mapOf("read_1h" to 1100L),
        )
        val merged = SyncMerge.mergeProgressData(old, listOf(reset, afterReset))
        assertEquals(1000L, merged.resetAt)
        assertEquals(setOf("2026-12-21"), merged.days.keys)
        assertEquals(setOf("read_1h"), merged.unlocked.keys)
        // Сброс не отменяется старой копией даже при повторном слиянии.
        assertEquals(merged, SyncMerge.mergeProgressData(merged, listOf(old)))
    }

    @Test
    fun syncFileNamesCannotEscapeTheirDirectory() {
        assertEquals("book.epub", safeSyncFileName("book.epub", "fallback"))
        assertEquals("fallback", safeSyncFileName("../../secret", "fallback"))
        assertEquals("fallback", safeSyncFileName("..\\secret", "fallback"))
        assertEquals("fallback", safeSyncFileName("..", "fallback"))
        assertEquals("fallback", safeSyncFileName("", "fallback"))
        assertEquals("fallback", safeSyncFileName(null, "fallback"))
        assertTrue(isSafeSyncFileName("photo.jpg"))
        assertTrue(!isSafeSyncFileName("."))
        assertTrue(!isSafeSyncFileName(".."))
        assertTrue(!isSafeSyncFileName("a/b"))
        assertTrue(!isSafeSyncFileName("a\\b"))
        assertTrue(!isSafeSyncFileName("a\u0000b"))
        assertTrue(isSafeSyncId("123e4567-e89b-12d3-a456-426614174000"))
        assertTrue(!isSafeSyncId("../x"))
        assertTrue(!isSafeSyncId("a/b"))
        assertTrue(!isSafeSyncId(".."))
        assertTrue(!isSafeSyncId(""))
    }

    @Test
    fun equalTimestampMergeIsOrderIndependent() {
        val a = Book(
            id = "b1", title = "A", fileName = "a.txt", format = BookFormat.TXT,
            addedAt = 10, updatedAt = 100,
        )
        val b = a.copy(title = "B", fileName = "b.txt")
        val merged1 = SyncMerge.mergeBooks(listOf(a), listOf(listOf(b)), emptyList())
        val merged2 = SyncMerge.mergeBooks(listOf(b), listOf(listOf(a)), emptyList())
        assertEquals(merged1, merged2)
        assertEquals(1, merged1.size)

        val bm1 = Bookmark(id = "x", position = BookPosition(0, 0), preview = "first", createdAt = 1, updatedAt = 50)
        val bm2 = bm1.copy(preview = "second")
        val m1 = SyncMerge.mergeBookmarks(
            mapOf("b1" to listOf(bm1)),
            listOf(mapOf("b1" to listOf(bm2))),
            emptyList(),
        )
        val m2 = SyncMerge.mergeBookmarks(
            mapOf("b1" to listOf(bm2)),
            listOf(mapOf("b1" to listOf(bm1))),
            emptyList(),
        )
        assertEquals(m1, m2)
    }

    @Test
    fun settingsRemoteOrderIsDeterministic() {
        val base = mapOf("k" to "0")
        val local = mapOf("k" to "0")
        val remotes = listOf(
            RemoteSettingsSnapshot(deviceId = "b", updatedAt = 10, values = mapOf("k" to "b")),
            RemoteSettingsSnapshot(deviceId = "a", updatedAt = 10, values = mapOf("k" to "a")),
        )
        val (m1, s1) = SyncMerge.mergeSettingsSnapshots(base, local, emptyMap(), remotes)
        val (m2, s2) = SyncMerge.mergeSettingsSnapshots(base, local, emptyMap(), remotes.reversed())
        assertEquals(m1, m2)
        assertEquals(s1, s2)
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
