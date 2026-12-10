package org.vaachak.supernote.leisure.catalog

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WikisourceTest {
    private val hindi = Wikisource.searchTemplate("hi")

    @Test fun theMenuOffersEnglishFeedAndSearchInEachLanguage() {
        val menu = Wikisource.menu()
        assertEquals(Wikisource.READY_FOR_EXPORT, menu.first().navHref)
        assertEquals(9, menu.size)
        val search = menu.first { it.title.startsWith("Search Hindi") }
        assertEquals("Hindi Wikisource", search.page?.title)
        assertEquals(hindi, search.page?.searchTemplate)
        assertTrue(menu.drop(1).all { it.page != null && it.navHref == null && !it.isBook })
    }

    @Test fun searchPagesOpenWithoutTheNetworkAndSearchThatLanguage() = runBlocking {
        val browser = CatalogBrowser(CatalogClient())
        browser.start(BuiltInCatalogs.all.first { it.id == "builtin-wikisource" })
        assertFalse(browser.canSearch)
        browser.open(browser.page!!.feed.entries.first { it.title.startsWith("Search Tamil") })
        assertEquals("Tamil Wikisource", browser.page?.feed?.title)
        assertTrue(browser.canSearch)
        assertEquals(2, browser.history.size)
    }

    @Test fun onlyWikisourceSearchAddressesAreReadAsSearchResults() {
        assertTrue(Wikisource.isApi(CatalogPageReader.searchUrl(hindi, "x")))
        assertFalse(Wikisource.isApi("https://hi.wikisource.org/wiki/Main_Page"))
        assertFalse(Wikisource.isApi("https://example.org/w/api.php"))
        assertFalse(Wikisource.isApi("not a url"))
    }

    @Test fun resultsBecomeWholeWorksWithEpubDownloads() {
        val url = CatalogPageReader.searchUrl(hindi, "गोदान")
        val json = """{"batchcomplete":true,"continue":{"sroffset":100,"continue":"-||"},"query":{"search":[
            {"ns":0,"title":"गोदान"},{"ns":0,"title":"गोदान/अध्याय 1"},{"ns":0,"title":"रंगभूमि/भाग 2"},{"ns":0,"title":" "}]}}"""
        val page = CatalogPageReader.read(json.toByteArray(), "application/json; charset=utf-8", url)
        assertEquals("Hindi Wikisource: गोदान", page.title)
        assertEquals(listOf("गोदान", "रंगभूमि"), page.entries.map { it.title })
        assertTrue(page.entries.all { it.isBook && it.format == DownloadFormat.EPUB })
        assertEquals(Wikisource.exportUrl("hi", "रंगभूमि"), page.entries[1].downloadHref)
        assertTrue(page.nextHref!!.endsWith("sroffset=100"))
        assertEquals(hindi, page.searchTemplate)
    }

    @Test fun theLastPageHasNoNextAndEmptyResultsExplainThemselves() {
        val url = CatalogPageReader.searchUrl(Wikisource.searchTemplate("xx"), "none")
        val page = CatalogPageReader.read("""{"query":{"search":[]}}""".toByteArray(), "application/json", url)
        assertNull(page.nextHref)
        assertTrue(page.entries.isEmpty())
        assertTrue(page.hint!!.contains("No books found"))
        assertTrue(page.title.startsWith("xx Wikisource"))
    }

    @Test fun exportAddressesUseUnderscoresAndEncoding() {
        assertEquals("https://ws-export.wmcloud.org/?format=epub&lang=en&page=The_Time_Machine%3F",
            Wikisource.exportUrl("en", "The Time Machine?"))
    }
}
