package org.vaachak.supernote.leisure.reader

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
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
import org.vaachak.supernote.core.model.LineSpacing
import org.vaachak.supernote.core.model.PageMargins
import org.vaachak.supernote.core.model.ReadingTypeface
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

    @Test fun readerControlsChangeTextBookmarkSearchAndGoBack() {
        val book = ShelfSeed.book(context)
        val publication = checkNotNull(runBlocking { EpubOpener(context).open(BookShelfStore(context).file(book)) })
        ReaderSession.start(book.id, publication)
        val settings = AppSettings(context)
        val before = settings.epubFontScale
        ActivityScenario.launch<EpubReaderActivity>(EpubReaderActivity.intent(context, book.id)).use { scenario ->
            scenario.onActivity { it.setChrome(true) }
            compose.onNodeWithText("Test Book").assertIsDisplayed()
            compose.onNodeWithText("Text").performClick()
            compose.onNodeWithContentDescription("Larger text").performClick()
            compose.onNodeWithContentDescription("Smaller text").performClick()
            compose.onNodeWithContentDescription("Larger text").performClick()
            compose.onNodeWithText("Book’s own").performClick()
            compose.onNodeWithText("Sans").performClick()
            compose.onNodeWithText("Relaxed").performClick()
            compose.onNodeWithText("Wide").performClick()
            compose.onNodeWithText("Book style").performClick()
            compose.onNodeWithText("Every 3").performClick()
            compose.runOnIdle {
                assertEquals(before + 0.1, settings.epubFontScale, 0.001)
                assertEquals(ReadingTypeface.SANS, settings.epubTypeface)
                assertEquals(LineSpacing.RELAXED, settings.epubLineSpacing)
                assertEquals(PageMargins.WIDE, settings.epubMargins)
                assertEquals(3, settings.refreshInterval)
                assertTrue(settings.epubPublisherStyles)
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

            compose.onNodeWithContentDescription("Add bookmark").performClick()
            compose.onNodeWithContentDescription("Remove bookmark").assertIsDisplayed()
            assertEquals(1, BookmarkStore(context).list(book.id).size)
            compose.onNodeWithText("Bookmarks").performClick()
            compose.onNodeWithText("Remove").performClick()
            compose.runOnIdle { assertTrue(BookmarkStore(context).list(book.id).isEmpty()) }

            compose.onNodeWithContentDescription("Search in book").performClick()
            compose.onNodeWithContentDescription("Run search").performClick() // Blank: nothing to search.
            compose.onNodeWithText("Searching…").assertDoesNotExist()
            compose.onNodeWithText("Find in this book").performTextInput("Synthetic")
            compose.onNodeWithContentDescription("Run search").performClick()
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idle()
                compose.onAllNodesWithText("2 matches").fetchSemanticsNodes().isNotEmpty()
            }

            compose.onNodeWithContentDescription("Position in book").performSemanticsAction(SemanticsActions.SetProgress) { it(0.9f) }
            scenario.onActivity { it.setChrome(true) }
            compose.onNodeWithText("Refresh").performClick()
            compose.onNodeWithText("Contents").performClick()
            compose.onNodeWithText("Chapter Two").performClick()
            var reader: EpubReaderActivity? = null
            scenario.onActivity { it.setChrome(true); reader = it }
            compose.onNodeWithContentDescription("Back to books").performClick()
            compose.runOnIdle { assertTrue(checkNotNull(reader).isFinishing) }
        }
        assertNull(ReaderSession.publication)
        BookmarkStore(context).removeAll(book.id)
    }
}
