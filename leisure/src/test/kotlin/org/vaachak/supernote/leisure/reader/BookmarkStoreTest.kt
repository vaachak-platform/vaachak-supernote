package org.vaachak.supernote.leisure.reader

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookmarkStoreTest {
    private val store = BookmarkStore(ApplicationProvider.getApplicationContext())

    private fun at(href: String, progression: Double) =
        Locator(checkNotNull(Url(href)), MediaType.XHTML, locations = Locator.Locations(totalProgression = progression))

    @Test fun toggleAddsThenRemovesTheBookmarkOnTheSamePage() {
        assertTrue(store.toggle("book", at("c1.xhtml", 0.5), "Chapter One", now = 1))
        assertTrue(store.isBookmarked("book", at("c1.xhtml", 0.505)))
        assertFalse(store.isBookmarked("book", at("c2.xhtml", 0.5)))
        assertFalse(store.isBookmarked("book", at("c1.xhtml", 0.6)))
        assertFalse(store.isBookmarked("book", null))
        assertFalse(store.toggle("book", at("c1.xhtml", 0.504), "Again"))
        assertTrue(store.list("book").isEmpty())
    }

    @Test fun bookmarksAreKeptPerBookInReadingOrder() {
        store.toggle("book", at("c2.xhtml", 0.8), "Later", now = 1)
        store.toggle("book", at("c1.xhtml", 0.2), "x".repeat(200), now = 2)
        store.toggle("other", at("c1.xhtml", 0.2), "Other", now = 3)
        val marks = store.list("book")
        assertEquals(listOf(0.2, 0.8), marks.map { it.progression })
        assertEquals(120, marks.first().label.length)
        store.remove("book", marks.first())
        assertEquals(listOf("Later"), store.list("book").map { it.label })
        store.removeAll("book")
        assertTrue(store.list("book").isEmpty())
        assertEquals(1, store.list("other").size)
    }

    @Test fun damagedDataReadsAsNoBookmarks() {
        assertTrue(BookmarkStore.decode(null).isEmpty())
        assertTrue(BookmarkStore.decode("not json").isEmpty())
        assertEquals(1, BookmarkStore.decode("""[{"label":"a"}, 4]""").size)
        val broken = BookmarkStore.Bookmark("{", "x", 0.1, 0)
        assertFalse(BookmarkStore.samePage(broken, at("c1.xhtml", 0.1)))
        val noProgress = Locator(checkNotNull(Url("c1.xhtml")), MediaType.XHTML)
        val saved = BookmarkStore.Bookmark(noProgress.toJSON().toString(), "x", 0.0, 0)
        assertTrue(BookmarkStore.samePage(saved, noProgress))
    }
}
