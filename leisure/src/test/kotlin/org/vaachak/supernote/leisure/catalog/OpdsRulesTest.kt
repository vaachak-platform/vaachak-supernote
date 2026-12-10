package org.vaachak.supernote.leisure.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpdsRulesTest {
    private val opds = "http" + "://opds-spec.org/"

    @Test fun sectionsBeatGroupsAndPageLinksAreNotRows() {
        assertEquals(navScore(""), navScore("subsection"))
        assertEquals(navScore("subsection"), navScore("${opds}subsection"))
        assertTrue(navScore("subsection") > navScore("${opds}group"))
        assertEquals(navScore("collection"), navScore("${opds}sort/new"))
        assertEquals(navScore("${opds}featured"), navScore("${opds}crawlable"))
        assertTrue(navScore("${opds}recommended") > navScore("related"))
        assertEquals(navScore("related"), navScore("alternate"))
        assertEquals(1, navScore("start"))
        assertEquals(1, navScore("something-else"))
        listOf("self", "up", "search", "next", "previous", "prev", "first", "last", "${opds}image/thumbnail", "cover")
            .forEach { assertEquals(it, -1, navScore(it)) }
    }

    @Test fun onlyFreeDownloadsCount() {
        assertTrue(isFreeAcquisition("enclosure"))
        assertTrue(isFreeAcquisition("${opds}acquisition/open-access"))
        listOf("buy", "borrow", "subscribe", "sample", "preview").forEach { assertFalse(isFreeAcquisition("${opds}acquisition/$it")) }
        assertFalse(isFreeAcquisition("alternate"))
    }

    @Test fun lighterEpubsScoreHigher() {
        val plain = OpdsLink(href = "/a.epub")
        assertTrue(bookScore(plain.copy(title = "EPUB (no images)"), DownloadFormat.EPUB) > bookScore(plain, DownloadFormat.EPUB))
        assertTrue(bookScore(plain.copy(href = "/a_advanced.epub"), DownloadFormat.EPUB) < bookScore(plain, DownloadFormat.EPUB))
        assertTrue(bookScore(plain.copy(href = "/a.kepub.epub"), DownloadFormat.EPUB) < bookScore(plain, DownloadFormat.CBZ))
        assertTrue(isFeedType("application/opds+json") && isFeedType("text/xml;profile=opds-catalog") && !isFeedType("text/html"))
    }

    @Test fun hrefsResolveAndKeepTemplates() {
        assertEquals("https://x.org/opds/root.xml?page=2", resolveHref("https://x.org/opds/root.xml", "?page=2"))
        assertEquals("https://x.org/s?q={searchTerms}", resolveHref("https://x.org/opds/", "/s?q={searchTerms}"))
        assertEquals("https://x.org/opds/a%20b.epub", resolveHref("https://x.org/opds/", "a b.epub"))
        assertNull(resolveHref("https://x.org/", "  "))
        assertNull(resolveHref("not a url", "/a"))
    }

    @Test fun entriesAndFeedsIgnoreEmptyLinks() {
        val entry = EntryBuilder().apply { title = "T"; consider(OpdsLink(rel = "subsection", type = "application/atom+xml")) }
        assertNull(entry.build())
        val feed = FeedBuilder().apply {
            consider(OpdsLink(rel = "next"))
            consider(OpdsLink(rel = "search", href = "https://x.org/s?q={searchTerms}", type = "text/html"))
            consider(OpdsLink(rel = "search", href = "https://x.org/os.xml", type = "application/opensearchdescription+xml"))
        }.build()
        assertNull(feed.nextHref)
        assertNull(feed.searchTemplate)
        assertEquals("https://x.org/os.xml", feed.searchDescription)
    }
}
