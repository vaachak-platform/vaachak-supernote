package org.vaachak.supernote.leisure.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vaachak.supernote.core.model.ComicPageFit
import org.vaachak.supernote.core.model.ComicReadingDirection
import org.vaachak.supernote.core.model.ComicReadingMode
import org.vaachak.supernote.core.settings.AppSettings
import org.vaachak.supernote.core.ui.EinkTheme

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun choicesAreSavedToAppSettings() {
        val settings = AppSettings(compose.activity)
        compose.setContent { EinkTheme { SettingsScreen(settings, versionName = "9.9.9") } }

        compose.onNodeWithText("Every 3").performClick()
        compose.onNodeWithText("Every 3").assertIsSelected()
        compose.onNodeWithText("Manga (right to left)").performClick()
        compose.onNodeWithText("Webtoon").performScrollTo().performClick()
        compose.onNodeWithText("Fit width").performScrollTo().performClick()
        compose.onNodeWithText("Vaachak for Supernote 9.9.9").performScrollTo().assertIsDisplayed()

        compose.runOnIdle {
            val stored = AppSettings(compose.activity)
            assertEquals(3, stored.refreshInterval)
            assertEquals(ComicReadingDirection.RIGHT_TO_LEFT, stored.comicPreferences.readingDirection)
            assertEquals(ComicReadingMode.WEBTOON, stored.comicPreferences.readingMode)
            assertEquals(ComicPageFit.FIT_WIDTH, stored.comicPreferences.pageFit)
        }

        compose.onNodeWithText("Off").performScrollTo().performClick()
        compose.onNodeWithText("Left to right").performScrollTo().performClick()
        compose.onNodeWithText("Single page").performScrollTo().performClick()
        compose.onNodeWithText("Whole page").performScrollTo().performClick()
        compose.runOnIdle {
            val stored = AppSettings(compose.activity)
            assertEquals(0, stored.refreshInterval)
            assertEquals(ComicReadingMode.SINGLE_PAGE, stored.comicPreferences.readingMode)
        }
    }
}
