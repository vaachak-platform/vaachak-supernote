package org.vaachak.supernote.leisure.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore

class ContinueReadingTest {
    private val book = BookShelfStore.Book("b", "Book", null, "b.epub", progression = 0.24, lastOpenedAt = 100)
    private val comic = ComicShelfStore.Comic("c", "Comic", "content://c", pageCount = 27, lastPage = 11, lastOpenedAt = 200)

    @Test fun picksTheMostRecentUnfinishedItem() {
        assertEquals(ContinueItem.Comic(comic), ContinueReading.pick(listOf(book), listOf(comic)))
        assertEquals(ContinueItem.Book(book), ContinueReading.pick(listOf(book), listOf(comic.copy(lastOpenedAt = 50))))
        assertEquals(ContinueItem.Book(book), ContinueReading.pick(listOf(book), listOf(comic.copy(lastPage = 26))))
        assertNull(ContinueReading.pick(listOf(book.copy(progression = 1.0)), listOf(comic.copy(lastOpenedAt = 0))))
        assertNull(ContinueReading.pick(listOf(book.copy(lastOpenedAt = 0)), emptyList()))
    }

    @Test fun progressIsShownAsPercentOrPage() {
        assertEquals("24%", ContinueReading.progressLabel(ContinueItem.Book(book)))
        assertEquals("Page 12 of 27", ContinueReading.progressLabel(ContinueItem.Comic(comic)))
        assertEquals(0.24f, ContinueReading.progressFraction(ContinueItem.Book(book)), 0.001f)
        assertEquals(12f / 27, ContinueReading.progressFraction(ContinueItem.Comic(comic)), 0.001f)
        assertEquals(1f, ContinueReading.progressFraction(ContinueItem.Comic(comic.copy(pageCount = 0, lastPage = 0))), 0.001f)
        assertEquals(200L, ContinueItem.Comic(comic).openedAt)
    }
}
