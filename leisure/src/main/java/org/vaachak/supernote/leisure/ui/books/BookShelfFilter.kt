package org.vaachak.supernote.leisure.ui.books

import org.vaachak.supernote.core.model.percentOf
import org.vaachak.supernote.core.model.ShelfSort
import org.vaachak.supernote.leisure.ui.home.ContinueReading
import java.util.Locale

enum class BookFilter(val label: String) {
    READING("Reading"), ALL("All"), NOT_STARTED("Not started"), FINISHED("Finished")
}

/** Filtering, search and ordering for the book shelf. Pure, so it is tested without a UI. */
object BookShelfFilter {
    fun status(book: BookShelfStore.Book): BookFilter = when {
        book.progression >= ContinueReading.FINISHED -> BookFilter.FINISHED
        book.lastOpenedAt > 0 || book.progression > 0 -> BookFilter.READING
        else -> BookFilter.NOT_STARTED
    }

    /** Opens on Reading when something is being read, otherwise on All. */
    fun defaultFilter(books: List<BookShelfStore.Book>): BookFilter =
        if (books.any { status(it) == BookFilter.READING }) BookFilter.READING else BookFilter.ALL

    fun apply(books: List<BookShelfStore.Book>, filter: BookFilter, query: String, sort: ShelfSort): List<BookShelfStore.Book> {
        val needle = query.trim().lowercase(Locale.ROOT)
        val matching = books.filter { filter == BookFilter.ALL || status(it) == filter }
            .filter {
                needle.isEmpty() || it.title.lowercase(Locale.ROOT).contains(needle) ||
                    it.author.orEmpty().lowercase(Locale.ROOT).contains(needle)
            }
        return when (sort) {
            ShelfSort.RECENT -> BookShelfStore.ordered(matching)
            ShelfSort.TITLE -> matching.sortedBy { it.title.lowercase(Locale.ROOT) }
            ShelfSort.AUTHOR -> matching.sortedWith(
                compareBy<BookShelfStore.Book> { it.author.isNullOrBlank() }
                    .thenBy { it.author.orEmpty().lowercase(Locale.ROOT) }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
        }
    }

    fun statusLabel(book: BookShelfStore.Book): String = when (status(book)) {
        BookFilter.FINISHED -> "Finished"
        BookFilter.NOT_STARTED -> "New"
        else -> "${percentOf(book.progression)}%"
    }
}
