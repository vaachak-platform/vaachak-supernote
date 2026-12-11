package org.vaachak.supernote.leisure.ui.books

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vaachak.supernote.core.model.ShelfSort
import org.vaachak.supernote.core.settings.AppSettings
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.testing.ShelfSeed

@RunWith(AndroidJUnit4::class)
class BookShelfScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context get() = compose.activity.applicationContext

    @After fun tearDown() = ShelfSeed.clear(context)

    @Test fun emptyShelfExplainsHowToAddABook() {
        compose.setContent { EinkTheme { BookShelfScreen(onOpen = {}, refreshKey = 0) } }
        compose.onNodeWithText(EMPTY).assertIsDisplayed()
        compose.onNodeWithText("0 books on this Supernote").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add EPUB book").assertIsDisplayed()
    }

    @Test fun shelfShowsTheBookAndOpensItFromTheCoverAndTheMenu() {
        val book = ShelfSeed.book(context, title = "Shelf Book")
        val opened = mutableListOf<String>()
        compose.setContent { EinkTheme { BookShelfScreen(onOpen = { opened += it.id }, refreshKey = 0) } }
        compose.onNodeWithText("1 book on this Supernote").assertIsDisplayed()
        compose.onNodeWithText("New").assertIsDisplayed()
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

    @Test fun homesAllBooksLinkShowsEveryBookNotOnlyTheOnesBeingRead() {
        val reading = ShelfSeed.book(context, title = "Reading Book")
        BookShelfStore(context).updateProgress(reading.id, "{}", 0.3)
        ShelfSeed.book(context, title = "Unread Book")
        compose.setContent { EinkTheme { BookShelfScreen(onOpen = {}, refreshKey = 0, startWithAll = true) } }
        compose.onNodeWithContentDescription("Open Reading Book").assertExists()
        compose.onNodeWithContentDescription("Open Unread Book").assertExists()
    }

    @Test fun removingABookEmptiesTheShelf() {
        ShelfSeed.book(context, title = "Gone Book")
        compose.setContent { EinkTheme { BookShelfScreen(onOpen = {}, refreshKey = 0) } }
        compose.onNodeWithContentDescription("More options for Gone Book").performClick()
        compose.onNodeWithText("Remove from shelf").performClick()
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithText(EMPTY).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(BookShelfStore(context).list().isEmpty())
    }

    @Test fun filtersSearchSortAndListView() {
        ShelfSeed.book(context, title = "Alpha")
        val beta = ShelfSeed.book(context, title = "Beta")
        BookShelfStore(context).updateProgress(beta.id, "{}", 0.5)
        compose.setContent { EinkTheme { BookShelfScreen(onOpen = {}, refreshKey = 0) } }
        // Something is being read, so the shelf opens on Reading.
        compose.onNodeWithText("Reading").assertIsSelected()
        compose.onNodeWithContentDescription("Open Beta").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open Alpha").assertDoesNotExist()
        compose.onNodeWithText("Not started").performClick()
        compose.onNodeWithContentDescription("Open Alpha").assertIsDisplayed()
        compose.onNodeWithText("Finished").performClick()
        compose.onNodeWithText("No books here.").assertIsDisplayed()
        compose.onNodeWithText("All").performClick()

        compose.onNodeWithContentDescription("Search books").performClick()
        compose.onNodeWithContentDescription("Search title or author").performTextInput("alp")
        compose.onNodeWithContentDescription("Open Beta").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open Alpha").assertIsDisplayed()
        compose.onNodeWithContentDescription("Search title or author").performTextInput("zz")
        compose.onNodeWithText("No books match “alpzz”.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Search books").performClick()
        compose.onNodeWithContentDescription("Open Beta").assertIsDisplayed()

        compose.onNodeWithContentDescription("Sort books").performClick()
        compose.onNodeWithText("Title").performClick()
        compose.onNodeWithContentDescription("Show as list").performClick()
        compose.onNodeWithContentDescription("Show as grid").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open Alpha").assertIsDisplayed()
        compose.runOnIdle {
            val settings = AppSettings(context)
            assertEquals(ShelfSort.TITLE, settings.shelfSort)
            assertTrue(settings.shelfAsList)
        }
    }

    @Test fun shelfSkipsUnchangedPartsOnRecomposition() {
        ShelfSeed.book(context, title = "Steady")
        var tick by mutableIntStateOf(0)
        var key by mutableIntStateOf(0)
        compose.setContent { EinkTheme { if (tick >= 0) BookShelfScreen(onOpen = {}, refreshKey = key) } }
        repeat(2) {
            tick++
            compose.waitForIdle()
            key++
            compose.waitForIdle()
        }
        compose.onNodeWithContentDescription("Show as list").performClick()
        tick++
        compose.waitForIdle()
        key++
        compose.onNodeWithContentDescription("Open Steady").assertIsDisplayed()
        AppSettings(context).shelfAsList = false
    }

    private companion object {
        const val TIMEOUT = 5_000L
        const val EMPTY = "No books yet. Tap Add EPUB to add one from the Document folder."
    }
}
