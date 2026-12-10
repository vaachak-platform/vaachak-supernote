package org.vaachak.supernote.leisure.ui.home

import org.vaachak.supernote.core.model.percentOf
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore

/** What Home offers to resume: the most recently opened unfinished book or comic. */
sealed interface ContinueItem {
    val openedAt: Long

    data class Book(val book: BookShelfStore.Book) : ContinueItem {
        override val openedAt get() = book.lastOpenedAt
    }

    data class Comic(val comic: ComicShelfStore.Comic) : ContinueItem {
        override val openedAt get() = comic.lastOpenedAt
    }
}

object ContinueReading {
    /** A book at or past this point counts as finished. */
    const val FINISHED = 0.995

    fun pick(books: List<BookShelfStore.Book>, comics: List<ComicShelfStore.Comic>): ContinueItem? {
        val book = books.filter { it.lastOpenedAt > 0 && it.progression < FINISHED }
            .maxByOrNull { it.lastOpenedAt }?.let { ContinueItem.Book(it) }
        val comic = comics.filter { it.lastOpenedAt > 0 && it.lastPage < it.pageCount - 1 }
            .maxByOrNull { it.lastOpenedAt }?.let { ContinueItem.Comic(it) }
        return listOfNotNull(book, comic).maxByOrNull { it.openedAt }
    }

    /** "Page 12 of 27" for comics, "24%" for books. */
    fun progressLabel(item: ContinueItem): String = when (item) {
        is ContinueItem.Book -> "${percentOf(item.book.progression)}%"
        is ContinueItem.Comic -> "Page ${item.comic.lastPage + 1} of ${item.comic.pageCount}"
    }

    fun progressFraction(item: ContinueItem): Float = when (item) {
        is ContinueItem.Book -> item.book.progression.toFloat()
        is ContinueItem.Comic -> (item.comic.lastPage + 1f) / item.comic.pageCount.coerceAtLeast(1)
    }
}
