package org.vaachak.supernote.leisure.catalog

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.ConscryptMode
import org.vaachak.supernote.leisure.testing.CatalogServer
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.ATOM
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.feed
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.navEntry

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class CatalogBrowserTest {
    private val server = CatalogServer()
    private val browser = CatalogBrowser(server.client())

    @After fun tearDown() = server.close()

    private fun mine(path: String = "/opds") = Catalog("mine-1", "Mine", server.url(path))

    @Test fun builtInMenusOpenWithoutTheNetwork() = runBlocking {
        val gutenberg = BuiltInCatalogs.all.first()
        browser.start(gutenberg)
        assertEquals("Project Gutenberg", browser.page?.feed?.title)
        assertNull(browser.page?.url)
        assertTrue(browser.canSearch)
        assertEquals(0, server.server.requestCount)
    }

    @Test fun sectionsPagesAndBackMoveThroughHistory() = runBlocking {
        val paging = """<link rel="next" href="/p2" type="$ATOM"/>"""
        server.atom("/opds", feed("Home", navEntry("Fiction", "/fiction")))
        server.atom("/fiction", feed("Fiction p1", links = paging))
        server.atom("/p2", feed("Fiction p2", links = """<link rel="previous" href="/fiction" type="$ATOM"/>"""))
        browser.start(mine())
        assertEquals("Home", browser.page?.feed?.title)
        assertFalse(browser.canSearch)
        browser.open(browser.page!!.feed.entries.single())
        assertEquals(2, browser.history.size)
        browser.next()
        assertEquals("Fiction p2", browser.page?.feed?.title)
        assertEquals(2, browser.history.size)
        browser.previous()
        assertEquals("Fiction p1", browser.page?.feed?.title)
        browser.open(CatalogEntry("Nothing"))
        browser.previous()
        assertEquals(2, browser.history.size)
        assertTrue(browser.back())
        assertEquals("Home", browser.page?.feed?.title)
        assertFalse(browser.back())
        assertNull(browser.catalog)
    }

    @Test fun failuresShowAMessageAndKeepThePage() = runBlocking {
        server.atom("/opds", feed("Home", navEntry("Broken", "/broken")))
        browser.start(mine())
        browser.open(browser.page!!.feed.entries.single())
        assertTrue(browser.error!!.contains("404"))
        assertEquals("Home", browser.page?.feed?.title)
        assertFalse(browser.loading)
        browser.start(Catalog("mine-2", "Bad", "http://plain.example.org"))
        assertTrue(browser.error!!.contains("https://"))
        assertTrue(browser.history.isEmpty())
    }

    @Test fun searchUsesThePageTemplate() = runBlocking {
        server.atom("/opds", feed("Home", links = """<link rel="search" href="/search?q={searchTerms}" type="$ATOM"/>"""))
        server.atom("/search?q=dune", feed("Results for dune"))
        browser.start(mine())
        assertTrue(browser.canSearch)
        browser.search("  ")
        assertEquals(1, browser.history.size)
        browser.search("dune")
        assertEquals("Results for dune", browser.page?.feed?.title)
    }

    @Test fun searchReadsAnOpenSearchDescription() = runBlocking {
        server.atom("/opds", feed("Home", links = """<link rel="search" href="/os.xml" type="application/opensearchdescription+xml"/>"""))
        val description = """<OpenSearchDescription><Url type="$ATOM" template="/find/{searchTerms}"/></OpenSearchDescription>"""
        server.respond("/os.xml", MockResponse().setBody(description))
        server.atom("/find/tolstoy", feed("Tolstoy"))
        browser.start(mine())
        browser.search("tolstoy")
        assertEquals("Tolstoy", browser.page?.feed?.title)
    }

    @Test fun catalogsWithoutSearchSaySo() = runBlocking {
        server.atom("/opds", feed("Home"))
        browser.start(mine())
        browser.search("anything")
        assertEquals("This catalog cannot be searched.", browser.error)
        browser.close()
        browser.search("anything")
        assertNull(browser.catalog)
        assertNull(browser.error)
    }
}
