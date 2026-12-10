package org.vaachak.supernote.leisure.catalog

import okhttp3.HttpUrl.Companion.toHttpUrl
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
    private val hindiBooks = Wikisource.browseUrl("hi")

    @Test fun theMenuOffersEnglishFeedAndEveryBookInEachLanguage() {
        val menu = Wikisource.menu()
        assertEquals(Wikisource.READY_FOR_EXPORT, menu.first().navHref)
        assertEquals(9, menu.size)
        assertEquals(hindiBooks, menu.first { it.title.startsWith("Hindi") }.navHref)
        assertTrue(menu.all { it.navHref != null && !it.isBook })
        assertTrue(menu.drop(1).all { Wikisource.isApi(it.navHref!!) })
    }

    @Test fun onlyWikisourceApiAddressesAreReadAsWikisource() {
        assertTrue(Wikisource.isApi(CatalogPageReader.searchUrl(hindi, "x")))
        assertTrue(Wikisource.isApi(hindiBooks))
        assertFalse(Wikisource.isApi("https://hi.wikisource.org/wiki/Main_Page"))
        assertFalse(Wikisource.isApi("https://example.org/w/api.php"))
        assertFalse(Wikisource.isApi("not a url"))
    }

    @Test fun allBooksListWholeWorksAndCanBeSearched() {
        val json = allPages(listOf("अ", "गोदान", "गोदान/अध्याय 1", "गोदान/अध्याय 2", "रंगभूमि"), "रंगभूमि/भाग 1")
        val page = read(json, hindiBooks)
        assertEquals("Hindi Wikisource: all books", page.title)
        assertEquals(listOf("अ", "गोदान", "रंगभूमि"), page.entries.map { it.title })
        assertTrue(page.entries.all { it.isBook && it.format == DownloadFormat.EPUB })
        assertEquals(hindi, page.searchTemplate)
        val next = page.nextHref!!.toHttpUrl()
        assertEquals("रंगभूमि/भाग 1", next.queryParameter("apfrom"))
        assertNull(next.queryParameter("apcontinue"))
    }

    @Test fun aCallEndingInsideAWorkSkipsItsRemainingChapters() {
        val page = read(allPages(listOf("गोदान", "गोदान/अध्याय 1"), "गोदान/अध्याय 2"), hindiBooks + "&apcontinue=x")
        assertEquals(listOf("गोदान"), page.entries.map { it.title })
        val next = page.nextHref!!.toHttpUrl()
        assertEquals("गोदान0", next.queryParameter("apfrom"))
        assertNull(next.queryParameter("apcontinue"))
    }

    @Test fun aLongCallIsCutAtOnePageAndContinuesAtTheFirstWorkLeft() {
        val titles = (1..MAX_ENTRIES + 20).flatMap { listOf("Work %03d".format(it), "Work %03d/1".format(it)) }
        val page = read(allPages(titles, "Zzz"), hindiBooks)
        assertEquals(MAX_ENTRIES, page.entries.size)
        assertEquals("Work %03d".format(MAX_ENTRIES + 1), page.nextHref!!.toHttpUrl().queryParameter("apfrom"))
    }

    @Test fun theLastAlphabeticalPageHasNoNext() {
        val page = read(allPages(listOf("Zebra"), null), hindiBooks)
        assertNull(page.nextHref)
        assertEquals(listOf("Zebra"), page.entries.map { it.title })
        val empty = read(allPages(emptyList(), null), hindiBooks)
        assertEquals("No more books.", empty.hint)
    }

    @Test fun searchResultsBecomeWholeWorksWithEpubDownloads() {
        val url = CatalogPageReader.searchUrl(hindi, "गोदान")
        val json = """{"batchcomplete":true,"continue":{"sroffset":100,"continue":"-||"},"query":{"search":[
            {"ns":0,"title":"गोदान"},{"ns":0,"title":"गोदान/अध्याय 1"},{"ns":0,"title":"रंगभूमि/भाग 2"},{"ns":0,"title":" "}]}}"""
        val page = read(json, url)
        assertEquals("Hindi Wikisource: गोदान", page.title)
        assertEquals(listOf("गोदान", "रंगभूमि"), page.entries.map { it.title })
        assertEquals(Wikisource.exportUrl("hi", "रंगभूमि"), page.entries[1].downloadHref)
        assertTrue(page.nextHref!!.endsWith("sroffset=100"))
        assertEquals(hindi, page.searchTemplate)
    }

    @Test fun theLastSearchPageHasNoNextAndEmptyResultsExplainThemselves() {
        val url = CatalogPageReader.searchUrl(Wikisource.searchTemplate("xx"), "none")
        val page = read("""{"query":{"search":[]}}""", url)
        assertNull(page.nextHref)
        assertTrue(page.entries.isEmpty())
        assertTrue(page.hint!!.contains("No books found"))
        assertTrue(page.title.startsWith("xx Wikisource"))
    }

    @Test fun exportAddressesUseUnderscoresAndEncoding() {
        assertEquals("https://ws-export.wmcloud.org/?format=epub&lang=en&page=The_Time_Machine%3F",
            Wikisource.exportUrl("en", "The Time Machine?"))
    }

    private fun read(json: String, url: String) =
        CatalogPageReader.read(json.toByteArray(), "application/json; charset=utf-8", url)

    companion object {
        /** An A to Z API answer, as Wikisource sends it. */
        fun allPages(titles: List<String>, next: String?): String {
            val pages = titles.joinToString(",") { """{"pageid":1,"ns":0,"title":"$it"}""" }
            val more = next?.let { """"continue":{"apcontinue":"${it.replace(' ', '_')}","continue":"-||"},""" }.orEmpty()
            return """{"batchcomplete":true,$more"query":{"allpages":[$pages]}}"""
        }
    }
}
