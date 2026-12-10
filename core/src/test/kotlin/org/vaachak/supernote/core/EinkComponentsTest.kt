package org.vaachak.supernote.core

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vaachak.supernote.core.ui.EinkCard
import org.vaachak.supernote.core.ui.EinkChip
import org.vaachak.supernote.core.ui.EinkIconButton
import org.vaachak.supernote.core.ui.EinkOutlinedButton
import org.vaachak.supernote.core.ui.EinkPrimaryButton
import org.vaachak.supernote.core.ui.EinkProgress
import org.vaachak.supernote.core.ui.EinkSectionTitle
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.core.ui.EinkToolbarButton

private val dot = ImageVector.Builder("dot", 24.dp, 24.dp, 24f, 24f).build()

@RunWith(RobolectricTestRunner::class)
class EinkComponentsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun componentsShowTheirLabelsAndReportClicks() {
        val clicks = mutableListOf<String>()
        compose.setContent {
            EinkTheme {
                Column {
                    EinkSectionTitle("Reading")
                    EinkChip("On", selected = true, onClick = { clicks += "on" })
                    EinkChip("Off", selected = false, onClick = { clicks += "off" })
                    EinkIconButton(dot, "Add thing", { clicks += "icon" })
                    EinkIconButton(dot, "Filled thing", { clicks += "filled" }, outlined = false)
                    EinkIconButton(dot, "Disabled thing", { clicks += "never" }, enabled = false)
                    EinkPrimaryButton("Continue", { clicks += "primary" }, icon = dot)
                    EinkPrimaryButton("Busy", { clicks += "never" }, enabled = false)
                    EinkOutlinedButton("Cancel", { clicks += "outlined" })
                    EinkToolbarButton(dot, "Layout", { clicks += "toolbar" }, detail = "Single page")
                    EinkProgress(1.5f)
                    EinkCard { Text("Inside a card") }
                }
            }
        }
        compose.onNodeWithText("READING").assertIsDisplayed()
        compose.onNodeWithText("On").assertIsSelected().performClick()
        compose.onNodeWithText("Off").assertIsNotSelected().performClick()
        compose.onNodeWithContentDescription("Add thing").performClick()
        compose.onNodeWithContentDescription("Filled thing").performClick()
        compose.onNodeWithContentDescription("Disabled thing").assertIsNotEnabled()
        compose.onNodeWithText("Continue").performClick()
        compose.onNodeWithText("Busy").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Single page").assertIsDisplayed()
        compose.onNodeWithText("Layout").performClick()
        compose.onNodeWithText("Inside a card").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf("on", "off", "icon", "filled", "primary", "outlined", "toolbar"), clicks)
        }
    }
}
