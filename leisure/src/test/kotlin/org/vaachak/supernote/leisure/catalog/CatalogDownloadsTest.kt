package org.vaachak.supernote.leisure.catalog

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.ConscryptMode
import org.vaachak.supernote.leisure.testing.CatalogServer
import org.vaachak.supernote.leisure.testing.ShelfSeed
import org.vaachak.supernote.leisure.testing.TestComic
import org.vaachak.supernote.leisure.testing.TestEpub
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class CatalogDownloadsTest {
    private val vault = "supernote-local"
    private lateinit var context: Context
    private lateinit var server: CatalogServer
    private lateinit var downloads: CatalogDownloads
    private val catalog get() = Catalog("mine-1", "Mine", server.url("/opds"))

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        server = CatalogServer()
        downloads = CatalogDownloads(context, vault, server.client()) { _, _ -> "Downloaded Title" to "Some Author" }
    }

    @After fun tearDown() {
        server.close()
        ShelfSeed.clear(context, vault)
    }

    private fun cacheFiles() = File(context.cacheDir, "catalog-downloads").listFiles().orEmpty().toList()

    @Test fun epubsGoToBooks() = runBlocking {
        server.file("/b.epub", TestEpub.bytes())
        val entry = CatalogEntry("Catalog Title", downloadHref = server.url("/b.epub"), format = DownloadFormat.EPUB)
        val title = downloads.fetch(catalog, entry)
        assertEquals("Downloaded Title", title)
        assertEquals("Some Author", BookShelfStore(context).list().single().author)
        assertTrue("downloaded title" in downloads.shelfTitles())
        assertTrue(cacheFiles().isEmpty())
        val again = runCatching { downloads.fetch(catalog, entry) }.exceptionOrNull()
        assertTrue(again is IOException && again.message!!.contains("already on your shelf"))
    }

    @Test fun comicsGoToComicsAndOpen() = runBlocking {
        server.file("/c.cbz", TestComic.cbz(), "application/vnd.comicbook+zip")
        val entry = CatalogEntry(" Space Comic ", downloadHref = server.url("/c.cbz"), format = DownloadFormat.CBZ)
        val title = downloads.fetch(catalog, entry)
        assertEquals("Space Comic", title)
        val store = ComicShelfStore(context)
        val comic = store.list(vault).single()
        assertEquals(2, comic.pageCount)
        assertEquals("CBZ", comic.format)
        assertEquals(2, store.pageNames(comic).size)
        assertTrue(store.readPage(comic, store.pageNames(comic).first()).isNotEmpty())
        assertTrue("space comic" in downloads.shelfTitles())
        store.remove(vault, comic.id)
        assertTrue(store.list(vault).isEmpty())
    }

    @Test fun badFilesAreRefusedAndCleanedUp() = runBlocking {
        server.file("/fake.cbz", "not a zip".toByteArray(), "application/x-cbz")
        server.file("/fake.epub", "not a zip".toByteArray())
        val comic = runCatching {
            downloads.fetch(catalog, CatalogEntry("Fake", downloadHref = server.url("/fake.cbz"), format = DownloadFormat.CBZ))
        }.exceptionOrNull()
        assertTrue(comic is IOException)
        val book = runCatching {
            downloads.fetch(catalog, CatalogEntry("Fake", downloadHref = server.url("/fake.epub"), format = DownloadFormat.EPUB))
        }.exceptionOrNull()
        assertTrue(book is IOException && book.message!!.contains("not an EPUB"))
        val nothing = runCatching { downloads.fetch(catalog, CatalogEntry("Section", navHref = "/x")) }.exceptionOrNull()
        assertTrue(nothing is IOException)
        assertTrue(cacheFiles().isEmpty())
        assertTrue(downloads.shelfTitles().isEmpty())
    }
}
