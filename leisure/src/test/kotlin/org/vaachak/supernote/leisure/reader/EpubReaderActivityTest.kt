package org.vaachak.supernote.leisure.reader

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.vaachak.supernote.leisure.testing.ShelfSeed
import org.vaachak.supernote.leisure.ui.books.BookShelfStore

@RunWith(RobolectricTestRunner::class)
class EpubReaderActivityTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    @After fun tearDown() {
        ReaderSession.close()
        ShelfSeed.clear(context)
    }

    @Test fun withoutAnOpenBookTheReaderReturnsToTheShelf() {
        val activity = Robolectric.buildActivity(EpubReaderActivity::class.java, EpubReaderActivity.intent(context, "nope"))
            .setup().get()
        assertTrue(activity.isFinishing)
    }

    @Test fun missingBookIdFinishesToo() {
        val activity = Robolectric.buildActivity(EpubReaderActivity::class.java, Intent(context, EpubReaderActivity::class.java))
            .setup().get()
        assertTrue(activity.isFinishing)
    }

    @Test fun openBookShowsTheReaderAndClosesTheSessionWhenFinished() {
        val book = ShelfSeed.book(context)
        val publication = checkNotNull(runBlocking { EpubOpener(context).open(BookShelfStore(context).file(book)) })
        ReaderSession.start(book.id, publication)
        val controller = Robolectric.buildActivity(EpubReaderActivity::class.java, EpubReaderActivity.intent(context, book.id))
            .setup()
        assertFalse(controller.get().isFinishing)
        controller.get().finish()
        controller.pause().stop().destroy()
        assertNull(ReaderSession.publication)
    }
}
