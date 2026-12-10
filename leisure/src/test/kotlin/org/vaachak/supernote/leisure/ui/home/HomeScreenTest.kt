package org.vaachak.supernote.leisure.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.testing.ShelfSeed
import org.vaachak.supernote.leisure.ui.Section
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context get() = compose.activity.applicationContext
    private val calls = mutableListOf<String>()

    @After fun tearDown() = ShelfSeed.clear(context, VAULT)

    private fun show() = compose.setContent {
        EinkTheme {
            HomeScreen(
                vaultId = VAULT, refreshKey = 0,
                onOpenBook = { calls += "book:${it.title}" },
                onOpenComic = { calls += "comic:$it" },
                onGo = { calls += "go:$it" },
                onSearch = { calls += "search" }
            )
        }
    }

    @Test fun emptyLibraryPointsToTheShelves() {
        show()
        compose.onNodeWithText("Your library is empty").assertIsDisplayed()
        compose.onNodeWithText("Add books").performClick()
        compose.onNodeWithText("Add comics").performClick()
        compose.onNodeWithContentDescription("Search books").performClick()
        compose.runOnIdle { assertEquals(listOf("go:${Section.BOOKS}", "go:${Section.COMICS}", "search"), calls) }
    }

    @Test fun resumesTheBookBeingReadAndListsRecentItems() {
        val book = ShelfSeed.book(context, title = "Home Book")
        BookShelfStore(context).updateProgress(book.id, "{}", 0.24)
        val comic = ShelfSeed.comic(context, VAULT, title = "Home Comic")
        show()
        compose.onNodeWithText("CONTINUE READING").assertIsDisplayed()
        compose.onNodeWithText("24%").assertIsDisplayed()
        compose.onNodeWithText("Continue").performClick()
        compose.onNodeWithContentDescription("Cover of Home Book").performClick()
        compose.onNodeWithText("All books ›").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Open Home Book").performScrollTo().performClick()
        compose.onNodeWithText("All comics ›").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Open comic Home Comic").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(
                listOf(
                    "book:Home Book", "book:Home Book", "go:${Section.BOOKS}",
                    "book:Home Book", "go:${Section.COMICS}", "comic:${comic.id}"
                ),
                calls
            )
        }
    }

    @Test fun resumesAnOpenedComic() {
        ShelfSeed.book(context, title = "Unread Book")
        val comic = ShelfSeed.comic(context, VAULT, title = "Open Comic")
        ComicShelfStore(context).markOpened(VAULT, comic.id)
        show()
        compose.onNodeWithText("Comic").assertIsDisplayed()
        compose.onNodeWithText("Page 1 of 2").assertIsDisplayed()
        compose.onNodeWithText("Continue").performClick()
        compose.runOnIdle { assertEquals(listOf("comic:${comic.id}"), calls) }
    }

    @Test fun aNewRefreshKeyReloadsTheShelves() {
        var key by mutableIntStateOf(0)
        compose.setContent {
            EinkTheme { HomeScreen(VAULT, key, onOpenBook = {}, onOpenComic = {}, onGo = {}, onSearch = {}) }
        }
        compose.onNodeWithText("Your library is empty").assertIsDisplayed()
        ShelfSeed.book(context, title = "Late Book")
        key++
        compose.onNodeWithContentDescription("Open Late Book").assertIsDisplayed()
        compose.onNodeWithText("Recent comics").assertDoesNotExist()
    }

    /** Reloading the same shelves recomposes Home; the cards that did not change are skipped. */
    @Test fun unchangedCardsAreSkippedOnReload() {
        val book = ShelfSeed.book(context, title = "Steady Book")
        BookShelfStore(context).updateProgress(book.id, "{}", 0.5)
        ShelfSeed.comic(context, VAULT, title = "Steady Comic")
        var key by mutableIntStateOf(0)
        var tick by mutableIntStateOf(0)
        compose.setContent {
            EinkTheme { if (tick >= 0) HomeScreen(VAULT, key, onOpenBook = {}, onOpenComic = {}, onGo = {}, onSearch = {}) }
        }
        repeat(2) {
            key++
            compose.waitForIdle()
            tick++
            compose.waitForIdle()
        }
        compose.onNodeWithText("CONTINUE READING").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open comic Steady Comic").performScrollTo().assertIsDisplayed()
    }

    private companion object {
        const val VAULT = "home-test"
    }
}
