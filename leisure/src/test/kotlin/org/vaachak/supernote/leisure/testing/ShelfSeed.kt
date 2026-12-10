package org.vaachak.supernote.leisure.testing

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.vaachak.supernote.leisure.reader.EpubOpener
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore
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

    /** Imports a two-page CBZ into [vaultId], as the comic picker would. */
    fun comic(context: Context, vaultId: String, title: String = "Test Comic"): ComicShelfStore.Comic {
        val source = File.createTempFile("seed", ".cbz", context.cacheDir)
        source.writeBytes(TestComic.cbz())
        val provider = FixtureDocumentProvider.register(context, source, "$title.cbz")
        try {
            return ComicShelfStore(context).importComic(vaultId, FixtureDocumentProvider.uri)
        } finally {
            provider.shutdown()
            source.delete()
        }
    }

    fun clear(context: Context, vaultId: String = "supernote-local") {
        val store = BookShelfStore(context)
        store.list().forEach { store.remove(it.id) }
        val comics = ComicShelfStore(context)
        comics.list(vaultId).forEach { comics.remove(vaultId, it.id) }
    }
}
