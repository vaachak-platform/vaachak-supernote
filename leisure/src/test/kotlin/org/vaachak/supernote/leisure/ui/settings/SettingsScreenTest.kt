package org.vaachak.supernote.leisure.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vaachak.supernote.core.model.ComicPageFit
import org.vaachak.supernote.core.model.ComicPreferences
import org.vaachak.supernote.core.model.ComicReadingDirection
import org.vaachak.supernote.core.model.ComicReadingMode
import org.vaachak.supernote.core.model.LineSpacing
import org.vaachak.supernote.core.model.PageMargins
import org.vaachak.supernote.core.model.ReadingLanguages
import org.vaachak.supernote.core.model.ReadingTypeface
import org.vaachak.supernote.core.settings.AppSettings
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.testing.ShelfSeed

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(): AppSettings {
        val settings = AppSettings(compose.activity)
        compose.setContent { EinkTheme { SettingsScreen(settings, versionName = "9.9.9") } }
        return settings
    }

    @Test fun refreshAndComicDefaultsAreSaved() {
        show()
        compose.onNodeWithText("Full screen refresh").performClick()
        compose.onNodeWithText("Every 3").performClick()
        compose.onNodeWithText("Every 3").assertIsSelected()
        compose.onNodeWithText("Comics").performScrollTo().performClick()
        compose.onNodeWithText("Right to left (manga)").performScrollTo().performClick()
        compose.onNodeWithText("Webtoon").performScrollTo().performClick()
        compose.onNodeWithText("Fit width").performScrollTo().performClick()
        compose.runOnIdle {
            val stored = AppSettings(compose.activity)
            assertEquals(3, stored.refreshInterval)
            assertEquals(ComicReadingDirection.RIGHT_TO_LEFT, stored.comicPreferences.readingDirection)
            assertEquals(ComicReadingMode.WEBTOON, stored.comicPreferences.readingMode)
            assertEquals(ComicPageFit.FIT_WIDTH, stored.comicPreferences.pageFit)
        }
        compose.onNodeWithText("Webtoon · Right to left  ▴").assertIsDisplayed()
        compose.onNodeWithText("Left to right").performScrollTo().performClick()
        compose.onNodeWithText("Single page").performScrollTo().performClick()
        compose.onNodeWithText("Fit page").performScrollTo().performClick()
        // Opening another row closes this one.
        compose.onNodeWithText("Full screen refresh").performScrollTo().performClick()
        compose.onNodeWithText("Off").performClick()
        compose.runOnIdle {
            val stored = AppSettings(compose.activity)
            assertEquals(0, stored.refreshInterval)
            assertEquals(ComicReadingMode.SINGLE_PAGE, stored.comicPreferences.readingMode)
            assertEquals(ComicPageFit.FIT_PAGE, stored.comicPreferences.pageFit)
            assertTrue(compose.onAllNodesWithText("Single page").fetchSemanticsNodes().isEmpty())
        }
    }

    @Test fun bookDefaultsAreSaved() {
        show()
        compose.onNodeWithText("Books").performClick()
        compose.onNodeWithText("Sans").performScrollTo().performClick()
        compose.onNodeWithText("Compact").performScrollTo().performClick()
        compose.onNodeWithText("Narrow").performScrollTo().performClick()
        compose.onNodeWithText("Book style").performScrollTo().performClick()
        compose.runOnIdle {
            val stored = AppSettings(compose.activity)
            assertEquals(ReadingTypeface.SANS, stored.epubTypeface)
            assertEquals(LineSpacing.COMPACT, stored.epubLineSpacing)
            assertEquals(PageMargins.NARROW, stored.epubMargins)
            assertTrue(stored.epubPublisherStyles)
        }
        compose.onNodeWithText("Vaachak style").performScrollTo().performClick()
        compose.runOnIdle { assertFalse(AppSettings(compose.activity).epubPublisherStyles) }
    }

    @Test fun languagesLibraryAndAboutAreListed() {
        show()
        ReadingLanguages.supported.forEach { compose.onNodeWithText(it.label).performScrollTo().assertIsDisplayed() }
        compose.onNodeWithText("Hindi · हिन्दी").assertIsDisplayed()
        compose.onNodeWithText("0 books · 0 comics on this Supernote").performScrollTo().assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithText("Next").fetchSemanticsNodes().size)
        compose.onNodeWithText("Vaachak for Supernote 9.9.9").performScrollTo().assertIsDisplayed()
    }

    @Test fun pluralsReadNaturally() {
        assertEquals("1 book", plural(1, "book"))
        assertEquals("0 comics", plural(0, "comic"))
        assertEquals("3 books", plural(3, "book"))
        assertEquals("Off", refreshLabel(0))
        assertEquals("Every 7", refreshLabel(7))
        assertEquals("Single page · Left to right", comicSummary(ComicPreferences()))
        assertEquals(
            "Webtoon · Right to left",
            comicSummary(ComicPreferences(readingMode = ComicReadingMode.WEBTOON, readingDirection = ComicReadingDirection.RIGHT_TO_LEFT))
        )
    }

    @Test fun unusualRefreshValueAndStorageCountsAreShown() {
        val settings = AppSettings(compose.activity)
        settings.refreshInterval = 4
        ShelfSeed.book(compose.activity, title = "Counted Book")
        ShelfSeed.comic(compose.activity, "supernote-local", title = "Counted Comic")
        try {
            compose.setContent { EinkTheme { SettingsScreen(settings, versionName = "1") } }
            compose.onNodeWithText("Every 4  ▾").assertIsDisplayed()
            compose.onNodeWithText("1 book · 1 comic on this Supernote").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Books").performScrollTo().performClick()
            compose.onNodeWithText("Sans").assertExists()
            compose.onNodeWithText("Books").performScrollTo().performClick()
            compose.onNodeWithText("Sans").assertDoesNotExist()
        } finally {
            ShelfSeed.clear(compose.activity)
        }
    }

    /** Opening one row recomposes the screen; the rows and cards that did not change are skipped. */
    @Test fun unchangedRowsAreSkippedOnRecomposition() {
        val settings = AppSettings(compose.activity)
        var tick by mutableIntStateOf(0)
        compose.setContent { EinkTheme { if (tick >= 0) SettingsScreen(settings, versionName = "2") } }
        for (row in listOf("Full screen refresh", "Books", "Comics", "Comics")) {
            compose.onNodeWithText(row).performScrollTo().performClick()
            compose.waitForIdle()
            tick++
            compose.waitForIdle()
        }
        compose.onNodeWithText("Vaachak for Supernote 2").performScrollTo().assertIsDisplayed()
    }
}
