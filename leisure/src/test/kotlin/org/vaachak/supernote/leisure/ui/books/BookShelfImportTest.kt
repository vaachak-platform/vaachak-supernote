package org.vaachak.supernote.leisure.ui.books

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ContentProviderController
import org.vaachak.supernote.leisure.reader.EpubOpener
import org.vaachak.supernote.leisure.testing.FixtureDocumentProvider
import org.vaachak.supernote.leisure.testing.TestEpub
import java.io.File

/** Real import path: provider stream -> private copy -> Readium metadata and cover. */
@RunWith(RobolectricTestRunner::class)
class BookShelfImportTest {
    private lateinit var context: Context
    private lateinit var store: BookShelfStore
    private lateinit var opener: EpubOpener
    private lateinit var source: File
    private lateinit var provider: ContentProviderController<FixtureDocumentProvider>

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        store = BookShelfStore(context)
        opener = EpubOpener(context)
        source = File.createTempFile("book", ".epub", context.cacheDir).apply { writeBytes(TestEpub.bytes()) }
        provider = FixtureDocumentProvider.register(context, source, "Some File.epub")
    }

    @After fun tearDown() {
        provider.shutdown()
        source.delete()
        store.list().forEach { store.remove(it.id) }
    }

    private fun import() = store.importBook(FixtureDocumentProvider.uri) { epub, cover ->
        runBlocking { opener.metadata(epub, cover) }
    }

    @Test fun importCopiesTheBookAndReadsTitleAuthorAndCover() {
        val book = import()
        assertEquals("Test Book", book.title)
        assertEquals("Test Author", book.author)
        assertTrue(store.file(book).isFile)
        assertTrue(store.coverFile(book).isFile)
        assertEquals(listOf(book), store.list())
        assertNotNull(runBlocking { opener.open(store.file(book)) }?.also { it.close() })
    }

    @Test fun theSameBookCannotBeAddedTwice() {
        import()
        val error = assertThrows(IllegalStateException::class.java) { import() }
        assertTrue(error.message!!.contains("already on your shelf"))
        assertEquals(1, store.list().size)
    }

    @Test fun nonEpubNamesAreRejected() {
        provider.get().displayName = "notes.pdf"
        assertThrows(IllegalStateException::class.java) { import() }
        assertTrue(store.list().isEmpty())
    }

    @Test fun nonZipContentIsRejectedAndLeavesNoFiles() {
        source.writeText("not a zip")
        assertThrows(IllegalStateException::class.java) { import() }
        assertTrue(store.list().isEmpty())
        val dir = File(context.noBackupFilesDir, "books")
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    @Test fun unreadableMetadataFallsBackToTheFileName() {
        val book = store.importBook(FixtureDocumentProvider.uri) { _, _ -> error("broken") }
        assertEquals("Some File", book.title)
        assertEquals(null, book.author)
    }

    @Test fun bookWithoutCoverStillImports() {
        source.writeBytes(TestEpub.bytes(title = "No Cover", withCover = false))
        val book = import()
        assertEquals("No Cover", book.title)
        assertFalse(store.coverFile(book).exists())
    }

    @Test fun progressIsSavedClampedAndRemovalDeletesFiles() {
        val book = import()
        store.updateProgress(book.id, "{\"href\":\"chapter1.xhtml\"}", 1.7)
        val saved = store.list().single()
        assertEquals(1.0, saved.progression, 0.0)
        assertEquals("{\"href\":\"chapter1.xhtml\"}", saved.locatorJson)
        assertTrue(saved.lastOpenedAt > 0)
        store.remove(book.id)
        assertTrue(store.list().isEmpty())
        assertFalse(store.file(book).exists())
        store.remove("missing")
    }
}
