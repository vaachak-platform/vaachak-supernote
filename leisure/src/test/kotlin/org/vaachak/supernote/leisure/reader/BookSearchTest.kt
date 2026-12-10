package org.vaachak.supernote.leisure.reader

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType
import org.robolectric.RobolectricTestRunner
import org.vaachak.supernote.leisure.testing.TestEpub
import java.io.File

@RunWith(RobolectricTestRunner::class)
class BookSearchTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun queriesAreCleanedAndBounded() {
        assertEquals("whale", BookSearch.sanitize("  wh\u0000ale\n "))
        assertNull(BookSearch.sanitize("   "))
        assertNull(BookSearch.sanitize("x".repeat(BookSearch.MAX_QUERY + 1)))
    }

    @Test fun searchFindsTextInEveryChapter() = runBlocking {
        val file = File.createTempFile("search", ".epub", context.cacheDir).apply { writeBytes(TestEpub.bytes()) }
        val publication = checkNotNull(EpubOpener(context).open(file))
        try {
            val found = BookSearch.run(publication, "Synthetic")
            assertEquals(2, found.size)
            assertEquals("Synthetic", found.first().text.highlight)
            assertTrue(BookSearch.run(publication, "nowhere to be found").isEmpty())
            assertTrue(BookSearch.run(publication, " ").isEmpty())
        } finally {
            publication.close()
        }
    }

    @Test fun snippetTrimsContextAroundTheMatch() {
        val locator = Locator(
            checkNotNull(Url("c1.xhtml")), MediaType.XHTML,
            text = Locator.Text(before = " ".repeat(5) + "b".repeat(100), highlight = "match", after = "a".repeat(100) + "  ")
        )
        val (before, match, after) = BookSearch.snippet(locator)
        assertEquals(60, before.length)
        assertEquals("match", match)
        assertEquals(60, after.length)
        val empty = BookSearch.snippet(Locator(checkNotNull(Url("c1.xhtml")), MediaType.XHTML))
        assertEquals(Triple("", "", ""), empty)
    }
}
