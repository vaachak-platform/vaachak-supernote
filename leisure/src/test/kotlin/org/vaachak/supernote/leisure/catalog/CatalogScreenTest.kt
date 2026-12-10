package org.vaachak.supernote.leisure.catalog

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vaachak.supernote.core.common.AppCoroutineConfig
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.testing.CatalogServer
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.ATOM
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.bookEntry
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.feed
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.navEntry
import org.vaachak.supernote.leisure.testing.FakeSecretBox
import org.vaachak.supernote.leisure.testing.ShelfSeed
import org.vaachak.supernote.leisure.testing.TestComic
import org.vaachak.supernote.leisure.testing.TestEpub
import org.vaachak.supernote.leisure.ui.books.BookShelfStore

@RunWith(RobolectricTestRunner::class)
class CatalogScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val vault = "supernote-local"
    private lateinit var server: CatalogServer
    private lateinit var store: CatalogStore
    private var shelfChanges = 0

    @Before fun setUp() {
        // The compose test runs effects on a test dispatcher that does not move back to the main
        // thread after withContext, so loads on Dispatchers.IO could resume the Recomposer there.
        // On a device the screen's scope is the UI dispatcher. Running loads inline keeps every
        // state change on the test's main thread.
        AppCoroutineConfig.ioOverride = Dispatchers.Unconfined
        server = CatalogServer()
        store = CatalogStore(compose.activity, FakeSecretBox())
    }

    @After fun tearDown() {
        AppCoroutineConfig.ioOverride = null
        server.close()
        ShelfSeed.clear(compose.activity, vault)
    }

    private fun show() {
        var tick by mutableIntStateOf(0)
        compose.setContent {
            EinkTheme {
                if (tick >= 0) {
                    CatalogScreen(vault, store = store, client = server.client(store::login), onShelfChanged = { shelfChanges++ })
                }
            }
        }
        tick++
        compose.waitForIdle()
    }

    private fun waitFor(text: String) = compose.waitUntil(TIMEOUT) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun listShowsFreeLibrariesAndHowToAddYourOwn() {
        show()
        compose.onNodeWithText("Catalog").assertIsDisplayed()
        listOf("Project Gutenberg", "Standard Ebooks", "ManyBooks", "Wikisource").forEach {
            compose.onNodeWithText(it).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Add an OPDS catalog", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun catalogsCanBeAddedEditedAndRemoved() {
        show()
        compose.onNodeWithText("Add catalog").performClick()
        compose.onNodeWithText("Edit catalog").assertDoesNotExist()
        compose.onNodeWithContentDescription("Address").performTextClearance()
        compose.onNodeWithContentDescription("Address").performTextInput("http://plain.example.org")
        compose.onNodeWithText("Save").performClick()
        waitFor("Use an https:// address")
        compose.onNodeWithContentDescription("Address").performTextClearance()
        compose.onNodeWithContentDescription("Address").performTextInput("calibre.example.org/opds")
        compose.onNodeWithContentDescription("Name").performTextInput("Home Calibre")
        compose.onNodeWithContentDescription("User name (optional)").performTextInput("reader")
        compose.onNodeWithText("Save").performClick()
        waitFor("Enter the password")
        compose.onNodeWithContentDescription("Password").performTextInput("secret")
        compose.onNodeWithText("Save").performClick()
        waitFor("Home Calibre")
        compose.onNodeWithText("Signs in as reader").performScrollTo().assertIsDisplayed()
        assertEquals(CatalogLogin("reader", "secret"), store.login(store.mine().single()))

        compose.onNodeWithContentDescription("Edit Home Calibre").performScrollTo().performClick()
        compose.onNodeWithText("Edit catalog").assertIsDisplayed()
        compose.onNodeWithText("Password (leave empty to keep)").assertIsDisplayed()
        compose.onNodeWithText("Save").performClick()
        waitFor("Home Calibre")
        assertEquals("secret", store.login(store.mine().single())?.password)

        compose.onNodeWithContentDescription("Edit Home Calibre").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Remove Home Calibre").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(store.mine().isEmpty())
        compose.onNodeWithText("Add an OPDS catalog", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun browsingSearchingPagingAndDownloading() {
        val links = """<link rel="search" href="/search?q={searchTerms}" type="$ATOM"/>"""
        server.atom("/opds", feed("Home Shelf", navEntry("Fiction", "/fiction"), links))
        server.atom("/fiction", feed("Fiction",
            bookEntry("Test Book", "Test Author", "/book.epub", length = 2_500_000) +
                bookEntry("Comic One", "Artist", "/one.cbz", "application/vnd.comicbook+zip", 900) +
                bookEntry("Comic Two", "Artist", "/two.cbz", "application/vnd.comicbook+zip"),
            """<link rel="next" href="/fiction2" type="$ATOM"/>"""))
        server.atom("/fiction2", feed("Fiction 2", links = """<link rel="previous" href="/fiction" type="$ATOM"/>"""))
        server.atom("/search?q=tolstoy", feed("Search results"))
        server.file("/book.epub", TestEpub.bytes())
        server.file("/one.cbz", TestComic.cbz(), "application/vnd.comicbook+zip")
        store.save(null, "My Server", server.url("/opds"), "", null)
        show()

        compose.onNodeWithText("My Server").performScrollTo().performClick()
        waitFor("Home Shelf")
        compose.onNodeWithContentDescription("Search catalog").performClick()
        compose.onNodeWithContentDescription("Search terms").performTextInput("tolstoy")
        compose.onNodeWithText("Search").performClick()
        waitFor("Search results")
        compose.onNodeWithText("Nothing here.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("Home Shelf")

        compose.onNodeWithText("Fiction").performClick()
        waitFor("Comic Two")
        compose.onNodeWithText("EPUB · 2.4 MB").assertIsDisplayed()
        compose.onNodeWithText("CBZ · 1 KB").assertIsDisplayed()
        compose.onNodeWithContentDescription("Download Test Book").performClick()
        waitFor("Added Test Book to your shelf.")
        assertEquals("Test Book", BookShelfStore(compose.activity).list().single().title)
        compose.onAllNodesWithText("On shelf").fetchSemanticsNodes().let { assertEquals(1, it.size) }
        compose.onNodeWithContentDescription("Download Comic One").performClick()
        waitFor("Added Comic One to your shelf.")
        assertEquals(2, shelfChanges)
        compose.onNodeWithContentDescription("Download Comic Two").performClick()
        waitFor("404")

        compose.onNodeWithText("Next page").performScrollTo().performClick()
        waitFor("Fiction 2")
        compose.onNodeWithText("Previous page").performScrollTo().performClick()
        waitFor("Comic Two")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("Project Gutenberg")
    }

    @Test fun builtInMenusOpenWithoutLoading() {
        show()
        compose.onNodeWithText("Project Gutenberg").performClick()
        waitFor("Most popular")
        compose.onNodeWithText("Newest").assertIsDisplayed()
        compose.onNodeWithContentDescription("Search catalog").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("Project Gutenberg")
    }

    @Test fun wikisourceListsEveryBookInALanguageAndSearchesIt() {
        val asked = mutableListOf<String>()
        val wikisource = CatalogClient.defaultClient().newBuilder().addInterceptor { chain ->
            val url = chain.request().url
            asked += url.toString()
            val body = when {
                url.queryParameter("srsearch") != null -> """{"query":{"search":[{"ns":0,"title":"रंगभूमि/भाग 2"}]}}"""
                url.queryParameter("apfrom") != null -> WikisourceTest.allPages(listOf("सेवासदन"), null)
                else -> WikisourceTest.allPages(listOf("गोदान", "गोदान/अध्याय 1"), "गोदान/अध्याय 2")
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json; charset=utf-8".toMediaType())).build()
        }.build()
        compose.setContent { EinkTheme { CatalogScreen(vault, store = store, client = CatalogClient(wikisource)) } }

        compose.onNodeWithText("Wikisource").performScrollTo().performClick()
        waitFor("English: ready to read")
        compose.onNodeWithText("Hindi · हिन्दी: all books").performScrollTo().performClick()
        waitFor("Hindi Wikisource: all books")
        compose.onNodeWithContentDescription("Download गोदान").assertIsDisplayed()
        assertTrue(asked.single().startsWith("https://hi.wikisource.org/w/api.php"))

        compose.onNodeWithText("Next page").performScrollTo().performClick()
        waitFor("सेवासदन")

        compose.onNodeWithContentDescription("Search catalog").performClick()
        compose.onNodeWithContentDescription("Search terms").performTextInput("रंगभूमि")
        compose.onNodeWithText("Search").performClick()
        waitFor("Hindi Wikisource: रंगभूमि")
        compose.onNodeWithContentDescription("Download रंगभूमि").assertIsDisplayed()
        assertEquals(3, asked.size)
    }

    @Test fun rowStatesAndSizes() {
        val book = CatalogEntry("Book", downloadHref = "/b", format = DownloadFormat.EPUB)
        assertEquals(EntryState.SECTION, entryState(CatalogEntry("S", navHref = "/s"), null, emptySet()))
        assertEquals(EntryState.UNSUPPORTED, entryState(CatalogEntry("X"), null, emptySet()))
        assertEquals(EntryState.READY, entryState(book, null, emptySet()))
        assertEquals(EntryState.DOWNLOADING, entryState(book, "/b", emptySet()))
        assertEquals(EntryState.BUSY, entryState(book, "/other", emptySet()))
        assertEquals(EntryState.ON_SHELF, entryState(book, null, setOf("book")))
        assertEquals("", formatLabel(CatalogEntry("S")))
        assertEquals("EPUB", formatLabel(book.copy(size = 0)))
        assertEquals("EPUB · 1 KB", formatLabel(book.copy(size = 10)))
        assertEquals("CBR · 3.0 MB", formatLabel(book.copy(format = DownloadFormat.CBR, size = 3L * 1024 * 1024)))
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
