package org.vaachak.supernote.leisure

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast
import org.vaachak.supernote.leisure.reader.EpubReaderActivity
import org.vaachak.supernote.leisure.reader.ReaderSession
import org.vaachak.supernote.leisure.testing.ShelfSeed

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() {
        ReaderSession.close()
        ShelfSeed.clear(compose.activity)
    }

    @Test fun railSwitchesBetweenHomeShelvesAndSettings() {
        compose.onNodeWithTag("rail:HOME").assertIsSelected()
        compose.onNodeWithText("Your library is empty").assertIsDisplayed()
        compose.onNodeWithText("Add books").performClick()
        compose.onNodeWithTag("rail:BOOKS").assertIsSelected()
        compose.onNodeWithContentDescription("Add EPUB book").assertIsDisplayed()
        compose.onNodeWithTag("rail:COMICS").performClick()
        compose.onNodeWithText("No comics yet. Tap + to add a comic.").assertIsDisplayed()
        compose.onNodeWithTag("rail:SETTINGS").performClick()
        compose.onNodeWithText("Full screen refresh").assertIsDisplayed()
        compose.onNodeWithTag("rail:CATALOG").performClick()
        compose.onNodeWithText("Project Gutenberg").assertIsDisplayed()
        compose.onNodeWithTag("rail:SYNC").assertIsNotEnabled()
        compose.onNodeWithTag("rail:HOME").performClick()
        compose.onNodeWithContentDescription("Search books").performClick()
        compose.onNodeWithTag("rail:BOOKS").assertIsSelected()
        compose.onNodeWithContentDescription("Search title or author").assertIsDisplayed()
    }

    @Test fun openingAComicFromTheShelfShowsTheReaderAndBackReturns() {
        ShelfSeed.comic(compose.activity, "supernote-local", title = "Rail Comic")
        compose.onNodeWithTag("rail:COMICS").performClick()
        compose.onNodeWithContentDescription("Open comic Rail Comic").performClick()
        compose.waitUntil(TIMEOUT) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("rail:HOME").fetchSemanticsNodes().isEmpty()
        }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(TIMEOUT) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("rail:COMICS").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("rail:COMICS").assertIsSelected()
    }

    @Test fun openingABookStartsTheReaderWithAnOpenSession() {
        val book = ShelfSeed.book(compose.activity, title = "Open Me")
        // Leaving and re-entering the Books section reloads the shelf from storage.
        compose.onNodeWithTag("rail:COMICS").performClick()
        compose.onNodeWithTag("rail:BOOKS").performClick()
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithContentDescription("Open Open Me").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Open Open Me").performClick()
        // openBook resumes on Dispatchers.Main (lifecycleScope), which Robolectric runs only when the looper is idled.
        compose.waitUntil(TIMEOUT) {
            shadowOf(Looper.getMainLooper()).idle()
            ReaderSession.bookId != null || ShadowToast.getTextOfLatestToast() != null
        }
        assertNull(ShadowToast.getTextOfLatestToast())
        assertEquals(book.id, ReaderSession.bookId)
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(EpubReaderActivity::class.java.name, started.component?.className)
    }

    private companion object {
        const val TIMEOUT = 20_000L
    }
}
