package com.reader.app.desktop

import com.reader.app.data.QuoteCard
import com.reader.app.data.SyncTombstoneType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopQuoteCardsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `save stores png and metadata and remove leaves tombstone`() {
        val dir = tmp.newFolder("quote_cards")
        val meta = tmp.newFile("quote_cards.json")
        val store = DesktopQuoteCardsStore(dir, meta)
        val card = QuoteCard(id = "card-1", text = "Текст", author = "Автор", book = "Книга")
        val png = byteArrayOf(1, 2, 3, 4)
        val saved = store.save(card, png)
        assertTrue(saved.updatedAt > 0)
        assertEquals(png.toList(), store.imageFile(saved).readBytes().toList())
        assertEquals(1, store.cards.size)

        val reloaded = DesktopQuoteCardsStore(dir, meta)
        assertEquals("Текст", reloaded.cards.single().text)

        reloaded.remove("card-1")
        assertFalse(reloaded.imageFileById("card-1").exists())
        assertEquals(SyncTombstoneType.QUOTE_CARD, reloaded.data.value.tombstones.single().type)
        assertTrue(reloaded.cards.isEmpty())
    }

    @Test
    fun `user background saved and resolved safely`() {
        val dir = tmp.newFolder("quote_cards2")
        val meta = tmp.newFile("quote_cards2.json")
        val store = DesktopQuoteCardsStore(dir, meta)
        val id = store.saveUserBackground(byteArrayOf(9, 8, 7), "png")
        assertTrue(id.startsWith(QuoteCard.USER_BACKGROUND_PREFIX))
        val file = store.backgroundFile(id)
        assertTrue(file != null && file.isFile)
        assertEquals(listOf(9, 8, 7), file!!.readBytes().map { it.toInt() })
        assertEquals(null, store.backgroundFile(QuoteCard.USER_BACKGROUND_PREFIX + "../escape.png"))
    }

    @Test
    fun `renderer produces png for procedural background`() {
        val card = QuoteCard(
            id = "render",
            text = "Книга — лучший подарок",
            author = "Тест",
            book = "Книга",
            backgroundId = "sunset_sea",
        )
        val png = DesktopQuoteCardRenderer.renderPng(card, sizePx = 256)
        assertTrue(png.size > 100)
        assertEquals(0x89.toByte(), png[0])
        assertEquals(0x50.toByte(), png[1])
        assertEquals("— Тест, «Книга»", DesktopQuoteCardRenderer.signatureText("— Тест", "«Книга»"))
        assertTrue(DesktopQuoteCardRenderer.textBoxes(card).isNotEmpty())
    }

    @Test
    fun `backup codec strips secrets and round trips`() {
        val settings = DesktopSettings(
            reader = com.reader.app.data.ReaderSettings(
                ttsApiKey = "secret-tts",
                deeplApiKey = "secret-deepl",
                translationEngine = com.reader.app.data.TranslationEngine.DeepL,
                fontSizeSp = 22f,
            ),
            opdsCatalogs = listOf(com.reader.app.data.OpdsCatalog(id = "c", name = "Каталог", url = "http://example", password = "secret-opds")),
            kosync = com.reader.app.data.KosyncSettings(enabled = true, username = "u", password = "p"),
        )
        val progress = mapOf(
            "book" to LocalProgress(
                scroll = com.reader.app.data.BookPosition(2, 3, 4),
                page = com.reader.app.data.BookPosition(2, 3),
                percent = 0.5f,
            ),
        )
        val notes = NotesData()
        val stats = com.reader.app.data.ProgressData(unlocked = mapOf("x" to 1L))
        val text = DesktopBackupCodec.encode(settings, progress, notes, stats, now = 42L)
        assertFalse(text.contains("secret-tts"))
        assertFalse(text.contains("secret-deepl"))
        assertFalse(text.contains("secret-opds"))
        val decoded = DesktopBackupCodec.decode(text)
        assertEquals(42L, decoded.createdAt)
        assertEquals(22f, decoded.reader!!.fontSizeSp)
        assertEquals(com.reader.app.data.BookPosition(2, 3, 4), decoded.progress.getValue("book").scroll)
        assertEquals(mapOf("x" to 1L), decoded.stats!!.unlocked)
    }
}
