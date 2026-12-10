package org.vaachak.supernote.leisure.reader

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.vaachak.supernote.core.settings.AppSettings
import java.time.Duration
import org.vaachak.supernote.leisure.testing.ShelfSeed
import org.vaachak.supernote.leisure.ui.books.BookShelfStore

@RunWith(RobolectricTestRunner::class)
class EpubReaderActivityTest {
    @get:Rule val compose = createEmptyComposeRule()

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

    @Test fun readerControlsChangeTypeStyleAndChapterAndGoBack() {
        val book = ShelfSeed.book(context)
        val publication = checkNotNull(runBlocking { EpubOpener(context).open(BookShelfStore(context).file(book)) })
        ReaderSession.start(book.id, publication)
        val settings = AppSettings(context)
        val before = settings.epubFontScale
        ActivityScenario.launch<EpubReaderActivity>(EpubReaderActivity.intent(context, book.id)).use { scenario ->
            scenario.onActivity { it.setChrome(true) }
            compose.onNodeWithText("Test Book").assertIsDisplayed()
            compose.onNodeWithText("A+").performClick()
            compose.onNodeWithText("A−").performClick()
            compose.onNodeWithText("A+").performClick()
            compose.onNodeWithText("Vaachak style").performClick()
            compose.onNodeWithText("Book style").assertIsDisplayed()
            compose.runOnIdle {
                assertEquals(before + 0.1, settings.epubFontScale, 0.001)
                assertTrue(settings.epubPublisherStyles)
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            compose.onNodeWithContentDescription("Contents").performClick()
            compose.onNodeWithText("Chapter Two").performClick()
            scenario.onActivity { it.setChrome(true) }
            compose.onNodeWithContentDescription("Back to books").performClick()
            compose.waitUntil(TIMEOUT) { scenario.state == Lifecycle.State.DESTROYED }
        }
        assertNull(ReaderSession.publication)
    }

    private companion object {
        const val TIMEOUT = 20_000L
    }
}
