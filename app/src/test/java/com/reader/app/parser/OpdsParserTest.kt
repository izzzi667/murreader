package com.reader.app.parser

import com.reader.app.data.BookFormat
import com.reader.app.data.bookFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class OpdsParserTest {

    private fun parse(xml: String, base: String = "https://example.org/api/v1/opds") =
        OpdsParser.parse(ByteArrayInputStream(xml.toByteArray()), base)

    @Test
    fun `parses navigation feed with relative links`() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom" xmlns:opds="http://opds-spec.org/2010/catalog">
  <id>urn:root</id>
  <title>Мой каталог</title>
  <link rel="self" href="/api/v1/opds" type="application/atom+xml;profile=opds-catalog;kind=navigation"/>
  <link rel="next" href="/api/v1/opds?page=2" type="application/atom+xml;profile=opds-catalog;kind=navigation"/>
  <link rel="search" href="/api/v1/opds/search.opds" type="application/opensearchdescription+xml"/>
  <entry>
    <title>Все книги</title>
    <id>urn:all</id>
    <link rel="subsection" href="/api/v1/opds/catalog?page=1&amp;size=50" type="application/atom+xml;profile=opds-catalog;kind=acquisition"/>
    <content type="text">Просмотреть все книги</content>
  </entry>
  <entry>
    <title>Авторы</title>
    <id>urn:authors</id>
    <link href="/api/v1/opds/authors" type="application/atom+xml;profile=opds-catalog;kind=navigation"/>
  </entry>
</feed>"""
        val feed = parse(xml)
        assertEquals("Мой каталог", feed.title)
        assertEquals("https://example.org/api/v1/opds?page=2", feed.nextUrl)
        assertEquals("https://example.org/api/v1/opds/search.opds", feed.searchUrl)
        assertEquals(2, feed.entries.size)
        assertEquals("Все книги", feed.entries[0].title)
        assertEquals("https://example.org/api/v1/opds/catalog?page=1&size=50", feed.entries[0].navigationUrl)
        assertEquals("Просмотреть все книги", feed.entries[0].summary)
        // Ссылка с type=atom+xml без rel=subsection тоже считается разделом.
        assertEquals("https://example.org/api/v1/opds/authors", feed.entries[1].navigationUrl)
    }

    @Test
    fun `parses acquisition entry with author cover and formats`() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom" xmlns:dc="http://purl.org/dc/terms/">
  <title>Каталог</title>
  <entry>
    <title>Тёмные времена</title>
    <id>urn:book:2866</id>
    <author><name>Дем Михайлов</name></author>
    <summary>Описание &lt;b&gt;книги&lt;/b&gt;</summary>
    <link href="/api/v1/opds/2866/download?fileId=3262" rel="http://opds-spec.org/acquisition" type="application/epub+zip" title="EPUB"/>
    <link href="/api/v1/opds/2866/fb2" rel="http://opds-spec.org/acquisition/open-access" type="application/fb2"/>
    <link rel="http://opds-spec.org/image/thumbnail" href="/api/v1/opds/2866/cover" type="image/jpeg"/>
  </entry>
</feed>"""
        val feed = parse(xml)
        val entry = feed.entries.single()
        assertEquals("urn:book:2866", entry.id)
        assertEquals("Дем Михайлов", entry.author)
        assertEquals("Описание книги", entry.summary)
        assertEquals("https://example.org/api/v1/opds/2866/cover", entry.coverUrl)
        assertNull(entry.navigationUrl)
        assertEquals(2, entry.acquisitions.size)
        assertEquals(BookFormat.EPUB, entry.acquisitions[0].bookFormat())
        assertEquals("https://example.org/api/v1/opds/2866/fb2", entry.acquisitions[1].url)
        assertEquals(BookFormat.FB2, entry.acquisitions[1].bookFormat())
    }

    @Test
    fun `absolute links stay untouched`() {
        val xml = """<feed><title>T</title><entry><title>E</title>
            <link rel="subsection" href="http://other.example/opds/"/>
        </entry></feed>"""
        assertEquals("http://other.example/opds/", parse(xml).entries.single().navigationUrl)
    }

    @Test
    fun `multi token rel ignores alternate atom links and keeps acquisitions`() {
        val xml = """<feed>
            <title>Каталог</title>
            <link rel="next alternate" href="/p2" type="application/atom+xml"/>
            <entry>
                <title>Книга</title>
                <id>urn:book:1</id>
                <link rel="alternate" href="/alt" type="application/atom+xml"/>
                <link rel="http://opds-spec.org/acquisition alternate" href="/book.epub" type="application/epub+zip"/>
            </entry>
        </feed>"""
        val feed = parse(xml)
        assertEquals("https://example.org/p2", feed.nextUrl)
        val entry = feed.entries.single()
        assertNull(entry.navigationUrl)
        assertEquals("https://example.org/book.epub", entry.acquisitions.single().url)
        assertEquals(BookFormat.EPUB, entry.acquisitions.single().bookFormat())
    }

    @Test
    fun `accepts html named entities in opds xml`() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <title>Библиотека &mdash; каталог</title>
  <entry>
    <title>Сказка &nbsp; о царе Салтане</title>
    <id>urn:book:1</id>
    <link href="/book.epub" rel="http://opds-spec.org/acquisition" type="application/epub+zip"/>
  </entry>
</feed>"""
        val feed = parse(xml)
        assertEquals("Библиотека — каталог", feed.title)
        assertEquals("Сказка о царе Салтане", feed.entries.single().title)
        assertEquals(1, feed.entries.single().acquisitions.size)
    }

    @Test
    fun `parses open search template preferring atom`() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
  <ShortName>Grimmory</ShortName>
  <Url type="text/html" template="/search?q={searchTerms}"/>
  <Url type="application/atom+xml;profile=opds-catalog;kind=acquisition" template="/api/v1/opds/catalog?q={searchTerms}"/>
</OpenSearchDescription>"""
        assertEquals(
            "/api/v1/opds/catalog?q={searchTerms}",
            OpdsParser.parseSearchTemplate(ByteArrayInputStream(xml.toByteArray())),
        )
    }
}
