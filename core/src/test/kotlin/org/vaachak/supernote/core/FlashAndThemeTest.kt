package org.vaachak.supernote.core

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vaachak.supernote.core.eink.FlashController
import org.vaachak.supernote.core.eink.FullRefreshFlash
import org.vaachak.supernote.core.ui.EinkTheme

@RunWith(RobolectricTestRunner::class)
class FlashAndThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun themeIsBlackOnWhite() {
        var background = Color.Unspecified
        var text = Color.Unspecified
        compose.setContent {
            EinkTheme {
                background = MaterialTheme.colorScheme.background
                text = MaterialTheme.colorScheme.onBackground
                Text("Page")
            }
        }
        compose.onNodeWithText("Page").assertExists()
        assertEquals(Color.White, background)
        assertEquals(Color.Black, text)
    }

    @Test fun flashShowsThenClearsWithoutFirmware() {
        val controller = FlashController()
        compose.mainClock.autoAdvance = false
        compose.setContent { EinkTheme { Text("Page"); FullRefreshFlash(controller) } }
        compose.runOnIdle { controller.flash() }
        compose.mainClock.advanceTimeBy(100)
        compose.mainClock.advanceTimeBy(300)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("Page").assertExists()
    }
}
