package org.vaachak.supernote.leisure

import androidx.compose.ui.test.assertIsDisplayed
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

    @Test fun tabsSwitchBetweenBooksComicsAndSettings() {
        compose.onNodeWithText("No books yet. Tap + to add an EPUB.").assertIsDisplayed()
        compose.onNodeWithText("Comics").performClick()
        compose.onNodeWithText("No comics yet. Tap + to add a comic.").assertIsDisplayed()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Screen refresh").assertIsDisplayed()
        compose.onNodeWithText("Books").performClick()
        compose.onNodeWithContentDescription("Add EPUB book").assertIsDisplayed()
    }

    @Test fun openingABookStartsTheReaderWithAnOpenSession() {
        val book = ShelfSeed.book(compose.activity, title = "Open Me")
        // Leaving and re-entering the Books tab reloads the shelf from storage.
        compose.onNodeWithText("Comics").performClick()
        compose.onNodeWithText("Books").performClick()
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithContentDescription("Open Open Me").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Open Open Me").performClick()
        val opened = runCatching {
            compose.waitUntil(TIMEOUT) { ReaderSession.bookId != null || ShadowToast.getTextOfLatestToast() != null }
        }
        check(opened.isSuccess) { "Reader never opened. Worker threads:\n" + workerStacks() }
        assertNull(ShadowToast.getTextOfLatestToast())
        assertEquals(book.id, ReaderSession.bookId)
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(EpubReaderActivity::class.java.name, started.component?.className)
    }

    private fun workerStacks(): String = Thread.getAllStackTraces()
        .filterKeys { it.name.startsWith("DefaultDispatcher") || it.name == "main" || it.name.contains("Test worker") }
        .entries.joinToString("\n\n") { (thread, stack) ->
            "${thread.name} ${thread.state}\n" + stack.take(STACK_DEPTH).joinToString("\n") { "  at $it" }
        }

    private companion object {
        const val STACK_DEPTH = 40
        const val TIMEOUT = 20_000L
    }
}
