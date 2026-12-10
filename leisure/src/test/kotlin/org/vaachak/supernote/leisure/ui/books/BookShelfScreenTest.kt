package org.vaachak.supernote.leisure.ui.books

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.testing.ShelfSeed

@RunWith(AndroidJUnit4::class)
class BookShelfScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context get() = compose.activity.applicationContext

    @After fun tearDown() = ShelfSeed.clear(context)

    @Test fun emptyShelfExplainsHowToAddABook() {
        compose.setContent { EinkTheme { BookShelfScreen(onOpen = {}, refreshKey = 0) } }
        compose.onNodeWithText("No books yet. Tap + to add an EPUB.").assertIsDisplayed()
        compose.onNodeWithText("Books: 0").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add EPUB book").assertIsDisplayed()
    }

    @Test fun shelfShowsTheBookAndOpensItFromTheCoverAndTheMenu() {
        val book = ShelfSeed.book(context, title = "Shelf Book")
        val opened = mutableListOf<String>()
        compose.setContent { EinkTheme { BookShelfScreen(onOpen = { opened += it.id }, refreshKey = 0) } }
        compose.onNodeWithText("Books: 1").assertIsDisplayed()
        compose.onNodeWithText("Test Author").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open Shelf Book").performClick()
        compose.onNodeWithContentDescription("More options for Shelf Book").performClick()
        compose.onNodeWithText("Read").performClick()
        compose.runOnIdle { assertEquals(listOf(book.id, book.id), opened) }
    }

    @Test fun bookWithoutCoverShowsItsTitleOnTheCard() {
        ShelfSeed.book(context, title = "Plain Book", withCover = false)
        compose.setContent { EinkTheme { BookShelfScreen(onOpen = {}, refreshKey = 0) } }
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText("Plain Book").fetchSemanticsNodes().size == 2 }
    }

    @Test fun removingABookEmptiesTheShelf() {
        ShelfSeed.book(context, title = "Gone Book")
        compose.setContent { EinkTheme { BookShelfScreen(onOpen = {}, refreshKey = 0) } }
        compose.onNodeWithContentDescription("More options for Gone Book").performClick()
        compose.onNodeWithText("Remove from shelf").performClick()
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithText("No books yet. Tap + to add an EPUB.").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(BookShelfStore(context).list().isEmpty())
    }

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
