package org.vaachak.supernote.leisure.ui.books

import org.junit.Assert.assertEquals
import org.junit.Test
import org.vaachak.supernote.core.model.ShelfSort

class BookShelfFilterTest {
    private val fresh = BookShelfStore.Book("1", "Zebra Tales", "Anne Author", "1.epub")
    private val reading = BookShelfStore.Book("2", "apple Days", null, "2.epub", progression = 0.3, lastOpenedAt = 20)
    private val done = BookShelfStore.Book("3", "Middle Book", "Bob Writer", "3.epub", progression = 1.0, lastOpenedAt = 10)
    private val all = listOf(fresh, reading, done)

    @Test fun statusFollowsProgress() {
        assertEquals(BookFilter.NOT_STARTED, BookShelfFilter.status(fresh))
        assertEquals(BookFilter.READING, BookShelfFilter.status(reading))
        assertEquals(BookFilter.FINISHED, BookShelfFilter.status(done))
        assertEquals("New", BookShelfFilter.statusLabel(fresh))
        assertEquals("30%", BookShelfFilter.statusLabel(reading))
        assertEquals("Finished", BookShelfFilter.statusLabel(done))
    }

    @Test fun shelfOpensOnReadingOnlyWhenSomethingIsBeingRead() {
        assertEquals(BookFilter.READING, BookShelfFilter.defaultFilter(all))
        assertEquals(BookFilter.ALL, BookShelfFilter.defaultFilter(listOf(fresh, done)))
    }

    @Test fun filtersSearchAndSort() {
        assertEquals(listOf(reading), BookShelfFilter.apply(all, BookFilter.READING, "", ShelfSort.RECENT))
        assertEquals(listOf(fresh), BookShelfFilter.apply(all, BookFilter.NOT_STARTED, "", ShelfSort.RECENT))
        assertEquals(listOf(done), BookShelfFilter.apply(all, BookFilter.FINISHED, "", ShelfSort.RECENT))
        assertEquals(listOf(reading, done, fresh), BookShelfFilter.apply(all, BookFilter.ALL, "", ShelfSort.RECENT))
        assertEquals(listOf(reading, done, fresh), BookShelfFilter.apply(all, BookFilter.ALL, " ", ShelfSort.TITLE))
        assertEquals(listOf(fresh, done, reading), BookShelfFilter.apply(all, BookFilter.ALL, "", ShelfSort.AUTHOR))
        assertEquals(listOf(done), BookShelfFilter.apply(all, BookFilter.ALL, "WRITER", ShelfSort.RECENT))
        assertEquals(listOf(reading), BookShelfFilter.apply(all, BookFilter.ALL, "Apple", ShelfSort.RECENT))
        assertEquals(emptyList<BookShelfStore.Book>(), BookShelfFilter.apply(all, BookFilter.ALL, "nothing", ShelfSort.RECENT))
    }
}
