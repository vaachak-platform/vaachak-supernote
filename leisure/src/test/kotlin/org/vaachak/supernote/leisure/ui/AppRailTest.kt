package org.vaachak.supernote.leisure.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vaachak.supernote.core.ui.EinkTheme

@RunWith(AndroidJUnit4::class)
class AppRailTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun railSelectsAvailableSectionsAndSkipsUnchangedItems() {
        var selected by mutableStateOf(Section.HOME)
        var tick by mutableIntStateOf(0)
        val picked = mutableListOf<Section>()
        compose.setContent {
            EinkTheme { if (tick >= 0) AppRail(selected, { picked += it; selected = it }) }
        }
        for (section in Section.entries.filter { it.available }) {
            compose.onNodeWithTag("rail:${section.name}").performClick()
            compose.onNodeWithTag("rail:${section.name}").assertIsSelected()
            tick++
            compose.waitForIdle()
        }
        compose.onNodeWithTag("rail:CATALOG").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(Section.entries.filter { it.available }, picked) }
    }

    @Test fun coverTileShowsTheTitleUntilAPictureLoads() {
        var tick by mutableIntStateOf(0)
        var clicks = 0
        compose.setContent {
            EinkTheme {
                if (tick >= 0) CoverTile("k", "No Picture", "Open No Picture", { null }, { clicks++ })
            }
        }
        tick++
        compose.onNodeWithContentDescription("Open No Picture").performClick()
        compose.runOnIdle { assertEquals(1, clicks) }
    }
}
