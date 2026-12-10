package org.vaachak.supernote.leisure.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.ATOM
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.bookEntry
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.feed
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.navEntry
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class CatalogPageReaderTest {
    private val base = "https://books.example.org/opds/root.xml"

    private fun atom(xml: String) = CatalogPageReader.read(xml.toByteArray(), ATOM, base)

    @Test fun navigationRowsResolveAgainstThePage() {
        val page = atom(feed("Root", navEntry("Popular", "popular.xml") + navEntry("By author", "/opds/authors")))
        assertEquals("Root", page.title)
        assertEquals(listOf("Popular", "By author"), page.entries.map { it.title })
        assertEquals("https://books.example.org/opds/popular.xml", page.entries[0].navHref)
        assertEquals("https://books.example.org/opds/authors", page.entries[1].navHref)
        assertFalse(page.entries[0].isBook)
    }

    @Test fun booksKeepTheBestFreeDownload() {
        val entry = """<entry><title>  Pride   and
            Prejudice </title><author><name>Jane Austen</name></author><author><name>Editor</name></author><id> urn:1342 </id>
            <link rel="http://opds-spec.org/acquisition/buy" href="/buy.epub" type="application/epub+zip"/>
            <link rel="http://opds-spec.org/acquisition" href="/1342.epub3.images" type="application/epub+zip" length="900"/>
            <link rel="http://opds-spec.org/acquisition" href="/1342.epub.noimages" type="application/epub+zip" length="300"/>
            <link rel="http://opds-spec.org/acquisition" href="/1342.kepub.epub" type="application/epub+zip"/>
            <link rel="http://opds-spec.org/acquisition/open-access" href="/1342.pdf" type="application/pdf"/>
            <link rel="http://opds-spec.org/image/thumbnail" href="/1342.jpg" type="image/jpeg"/>
            <link rel="related" href="/related.xml" type="$ATOM"/>
            </entry>"""
        val book = atom(feed("Results", entry)).entries.single()
        assertEquals("Pride and Prejudice", book.title)
        assertEquals("Jane Austen, Editor", book.author)
        assertEquals("urn:1342", book.id)
        assertEquals("https://books.example.org/1342.epub.noimages", book.downloadHref)
        assertEquals(DownloadFormat.EPUB, book.format)
        assertEquals(300L, book.size)
        assertEquals("https://books.example.org/related.xml", book.navHref)
        assertTrue(book.isBook)
    }

    @Test fun standardEbooksPrefersTheCompatibleEpub() {
        val entry = """<entry><title>Book</title>
            <link rel="enclosure" href="/book_advanced.epub" type="application/epub+zip" title="Advanced EPUB"/>
            <link rel="enclosure" href="/book.epub" type="application/epub+zip" title="Compatible EPUB"/></entry>"""
        assertEquals("https://books.example.org/book.epub", atom(feed("New releases", entry)).entries.single().downloadHref)
    }

    @Test fun comicsAreDownloadsToo() {
        val page = atom(feed("Comics",
            bookEntry("Zip", "A", "/a.cbz", "application/vnd.comicbook+zip") +
                bookEntry("Rar", "B", "/b.cbr", "application/x-cbr; charset=binary")))
        assertEquals(listOf(DownloadFormat.CBZ, DownloadFormat.CBR), page.entries.map { it.format })
        assertTrue(page.entries.all { it.format!!.comic })
    }

    @Test fun rowsWithNothingToOpenOrUntitledAreDropped() {
        val entries = """<entry><title>PDF only</title>
            <link rel="http://opds-spec.org/acquisition" href="/a.pdf" type="application/pdf"/></entry>
            <entry><title> </title><link rel="subsection" href="/x" type="$ATOM"/></entry>
            <entry><title>Paid</title>
            <link rel="http://opds-spec.org/acquisition/buy" href="/p.epub" type="application/epub+zip"/></entry>"""
        assertTrue(atom(feed("Mixed", entries)).entries.isEmpty())
    }

    @Test fun pagingAndSearchLinksAreRead() {
        val links = """<link rel="next" href="?page=2" type="$ATOM"/>
            <link rel="prev" href="?page=0" type="$ATOM"/>
            <link rel="search" href="/search?q={searchTerms}" type="$ATOM"/>
            <link rel="search" href="/opensearch.xml" type="application/opensearchdescription+xml"/>"""
        val page = atom(feed("Paged", links = links))
        assertEquals("https://books.example.org/opds/root.xml?page=2", page.nextHref)
        assertEquals("https://books.example.org/opds/root.xml?page=0", page.previousHref)
        assertEquals("https://books.example.org/search?q={searchTerms}", page.searchTemplate)
        assertEquals("https://books.example.org/opensearch.xml", page.searchDescription)
        assertEquals("Catalog", atom(feed("")).title)
    }

    @Test fun xhtmlTitlesAndBomAndLoneEntriesRead() {
        val xml = "\uFEFF<?xml version=\"1.0\"?><entry xmlns=\"http://www.w3.org/2005/Atom\"><title type=\"xhtml\">" +
            "<div xmlns=\"http://www.w3.org/1999/xhtml\">The <b>Bold</b> Book</div></title>" +
            "<link rel=\"http://opds-spec.org/acquisition\" href=\"/b.epub\" type=\"application/epub+zip\"/></entry>"
        val page = atom(xml)
        assertEquals("The Bold Book", page.entries.single().title)
        assertEquals("Catalog", page.title)
    }

    @Test fun longPagesAreTruncated() {
        val page = atom(feed("Big", (1..MAX_ENTRIES + 5).joinToString("") { navEntry("Row $it", "/r$it") }))
        assertEquals(MAX_ENTRIES, page.entries.size)
        assertTrue(page.truncated)
    }

    @Test fun webPagesBrokenXmlAndDoctypesAreRefused() {
        val html = assertThrows(IOException::class.java) {
            CatalogPageReader.read("<!DOCTYPE html><html></html>".toByteArray(), "text/html", base)
        }
        assertTrue(html.message!!.contains("web page"))
        assertThrows(IOException::class.java) { CatalogPageReader.read("<html/>".toByteArray(), "", base) }
        assertThrows(IOException::class.java) { atom("<feed><title>x</wrong></feed>") }
        assertThrows(IOException::class.java) {
            atom("<?xml version=\"1.0\"?><!DOCTYPE feed [<!ENTITY a \"aaaa\">]><feed><title>&a;</title></feed>")
        }
        assertThrows(IOException::class.java) { CatalogPageReader.read("{ not json".toByteArray(), "application/json", base) }
    }

    @Test fun deeplyNestedPagesAreRefused() {
        val deep = "<feed>" + "<x>".repeat(80) + "</x>".repeat(80) + "</feed>"
        assertThrows(IOException::class.java) { atom(deep) }
    }

    @Test fun opds2PagesReadNavigationPublicationsAndGroups() {
        val json = """{
          "metadata": {"title": "OPDS 2"},
          "links": [
            {"rel": "next", "href": "page2.json", "type": "application/opds+json"},
            {"rel": "search", "href": "/s{?query}", "type": "application/opds+json", "templated": true}
          ],
          "navigation": [{"href": "new.json", "title": "New"}, {"href": "", "title": "Broken"}],
          "publications": [
            {"metadata": {"title": "One", "identifier": "urn:1", "author": "Ann"},
             "links": [{"rel": ["self", "http://opds-spec.org/acquisition/open-access"], "href": "/one.epub",
                        "type": "application/epub+zip", "properties": {"length": 2048}}]},
            {"metadata": {"title": "Two", "author": [{"name": "Bo"}, "Cy"]},
             "links": [{"rel": "http://opds-spec.org/acquisition", "href": "/two.cbz", "type": "application/vnd.comicbook+zip"}]},
            {"metadata": {"title": "Three", "author": {"name": "Di"}},
             "links": [{"href": "/three.epub", "type": "application/epub+zip"}]},
            "not an object"
          ],
          "groups": [{"metadata": {"title": "G"}, "publications": [
            {"metadata": {"title": "Grouped"}, "links": [{"rel": "http://opds-spec.org/acquisition", "href": "/g.epub",
              "type": "application/epub+zip"}]}]}]
        }"""
        val page = CatalogPageReader.read(json.toByteArray(), "application/opds+json", base)
        assertEquals("OPDS 2", page.title)
        assertEquals(listOf("New", "One", "Two", "Grouped"), page.entries.map { it.title })
        assertEquals("https://books.example.org/opds/new.json", page.entries[0].navHref)
        assertEquals("Ann", page.entries[1].author)
        assertEquals(2048L, page.entries[1].size)
        assertEquals("Bo, Cy", page.entries[2].author)
        assertEquals(DownloadFormat.CBZ, page.entries[2].format)
        assertEquals("https://books.example.org/opds/page2.json", page.nextHref)
        assertEquals("https://books.example.org/s{?query}", page.searchTemplate)
    }

    @Test fun openSearchDescriptionsGiveTheCatalogTemplate() {
        val xml = """<?xml version="1.0"?><OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
            <Url type="text/html" template="/web?q={searchTerms}"/>
            <Url type="$ATOM" template="/opds/search?q={searchTerms}&amp;page={startPage?}"/>
            </OpenSearchDescription>"""
        assertEquals("https://books.example.org/opds/search?q={searchTerms}&page={startPage?}",
            CatalogPageReader.searchTemplate(xml.toByteArray(), base))
        assertNull(CatalogPageReader.searchTemplate("<OpenSearchDescription/>".toByteArray(), base))
    }

    @Test fun searchUrlsEncodeTheQueryAndDropOptionalParameters() {
        assertEquals("https://x.org/s?q=war+%26+peace&page=",
            CatalogPageReader.searchUrl("https://x.org/s?q={searchTerms}&page={startPage?}", "  war & peace "))
        assertEquals("https://x.org/s?query=dune", CatalogPageReader.searchUrl("https://x.org/s{?query}", "dune"))
        assertEquals("https://x.org/s?a=1&query=dune", CatalogPageReader.searchUrl("https://x.org/s?a=1{&query,page}", "dune"))
        assertEquals("https://x.org/s/dune", CatalogPageReader.searchUrl("https://x.org/s/{query}", "dune"))
    }

    @Test fun formatsComeFromMediaTypes() {
        assertEquals(DownloadFormat.EPUB, DownloadFormat.of(" Application/EPUB+zip ; x=1"))
        assertEquals(DownloadFormat.CBZ, DownloadFormat.of("application/x-cbz"))
        assertEquals(DownloadFormat.CBR, DownloadFormat.of("application/vnd.comicbook-rar"))
        assertNull(DownloadFormat.of("application/pdf"))
        assertFalse(CatalogEntry("x", downloadHref = "/a").isBook)
    }

    @Test fun metaRefreshPagesGiveTheRealDownload() {
        val page = """<html><head><meta charset="utf-8"/>
            <META HTTP-EQUIV="Refresh" CONTENT="0; URL=/ebooks/a/b/downloads/a_b.epub?download-token=x1&amp;y=2" />
            </head><body>Your Download Has Started!</body></html>"""
        assertEquals("/ebooks/a/b/downloads/a_b.epub?download-token=x1&y=2", CatalogPageReader.metaRefreshUrl(page))
        val quoted = "<meta http-equiv='refresh' content='5;url=https://x.org/f.epub'>"
        assertEquals("https://x.org/f.epub", CatalogPageReader.metaRefreshUrl(quoted))
        assertNull(CatalogPageReader.metaRefreshUrl("<meta http-equiv=\"content-type\" content=\"text/html\">"))
        assertNull(CatalogPageReader.metaRefreshUrl("<meta http-equiv=\"refresh\" content=\"30\">"))
        assertNull(CatalogPageReader.metaRefreshUrl("<p>No meta here</p>"))
    }
}
