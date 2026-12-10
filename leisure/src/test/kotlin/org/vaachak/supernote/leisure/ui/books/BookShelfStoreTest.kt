package org.vaachak.supernote.leisure.ui.books

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27])
class BookShelfStoreTest {
    private val book = BookShelfStore.Book("abc", "Title", "Author", "abc.epub", "{\"href\":\"ch1.xhtml\"}", 0.5, 42L)

    @Test fun roundTripKeepsEveryField() {
        assertEquals(listOf(book), BookShelfStore.decode(BookShelfStore.encode(listOf(book))))
    }

    @Test fun missingOptionalFieldsDecodeAsNull() {
        val plain = book.copy(author = null, locatorJson = null, progression = 0.0, lastOpenedAt = 0L)
        assertEquals(listOf(plain), BookShelfStore.decode(BookShelfStore.encode(listOf(plain))))
    }

    @Test fun emptyShelf() = assertEquals(emptyList<BookShelfStore.Book>(), BookShelfStore.decode(null))

    @Test fun recentlyReadComeFirst() {
        val a = book.copy(id = "a", lastOpenedAt = 0L)
        val b = book.copy(id = "b", lastOpenedAt = 10L)
        val c = book.copy(id = "c", lastOpenedAt = 20L)
        assertEquals(listOf("c", "b", "a"), BookShelfStore.ordered(listOf(a, b, c)).map { it.id })
    }
}
