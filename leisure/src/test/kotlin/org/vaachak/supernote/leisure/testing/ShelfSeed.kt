package org.vaachak.supernote.leisure.testing

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.vaachak.supernote.leisure.reader.EpubOpener
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import java.io.File

/** Puts a synthetic EPUB on the real book shelf through the same import path the app uses. */
object ShelfSeed {
    fun book(context: Context, title: String = "Test Book", withCover: Boolean = true): BookShelfStore.Book {
        val source = File.createTempFile("seed", ".epub", context.cacheDir)
        source.writeBytes(TestEpub.bytes(title = title, withCover = withCover))
        val provider = FixtureDocumentProvider.register(context, source, "$title.epub")
        try {
            val opener = EpubOpener(context)
            return BookShelfStore(context).importBook(FixtureDocumentProvider.uri) { epub, cover ->
                runBlocking { opener.metadata(epub, cover) }
            }
        } finally {
            provider.shutdown()
            source.delete()
        }
    }

    fun clear(context: Context) {
        val store = BookShelfStore(context)
        store.list().forEach { store.remove(it.id) }
    }
}
