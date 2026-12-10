package org.vaachak.supernote.leisure.reader

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Link
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.testing.TestEpub
import java.io.File

@RunWith(AndroidJUnit4::class)
class ReaderChromeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun publication() = runBlocking {
        val file = File.createTempFile("chrome", ".epub", compose.activity.cacheDir).apply { writeBytes(TestEpub.bytes()) }
        checkNotNull(EpubOpener(compose.activity).open(file))
    }

    @Test fun tableOfContentsIsFlattenedWithDepth() {
        val publication = publication()
        val entries = tocEntries(publication).map { it.first.title to it.second }
        assertEquals(listOf("Chapter One" to 0, "Part A" to 1, "Chapter Two" to 0), entries)
        publication.close()
    }

    @Test fun controlsReportEveryAction() {
        val publication = publication()
        val contents = tocEntries(publication)
        val calls = mutableListOf<String>()
        var showToc by mutableStateOf(false)
        compose.setContent {
            EinkTheme {
                ReaderChrome(
                    state = ReaderChromeState(
                        title = "Test Book", contents = if (showToc) contents else emptyList(), showToc = showToc,
                        fontScale = 1.4, publisherStyles = false, progression = 0.42
                    ),
                    actions = ReaderChromeActions(
                        onBack = { calls += "back" },
                        onDismiss = { calls += "dismiss" },
                        onToggleContents = { calls += "toc"; showToc = !showToc },
                        onFontStep = { calls += if (it < 0) "smaller" else "bigger" },
                        onToggleStyle = { calls += "style" },
                        onGo = { link: Link -> calls += "go:${link.title}" }
                    )
                )
            }
        }
        compose.onNodeWithText("Test Book").assertIsDisplayed()
        compose.onNodeWithText("140%").assertIsDisplayed()
        compose.onNodeWithText("42%").assertIsDisplayed()
        compose.onNodeWithText("A−").performClick()
        compose.onNodeWithText("A+").performClick()
        compose.onNodeWithText("Vaachak style").performClick()
        compose.onNodeWithContentDescription("Contents").performClick()
        compose.onNodeWithText("Part A").performClick()
        compose.onNodeWithContentDescription("Back to books").performClick()
        compose.runOnIdle {
            assertEquals(listOf("smaller", "bigger", "style", "toc", "go:Part A", "back"), calls)
        }
        publication.close()
    }

    @Test fun bookStyleLabelShowsWhenPublisherStylesAreOn() {
        compose.setContent {
            EinkTheme {
                ReaderChrome(
                    ReaderChromeState("T", emptyList(), false, 1.0, publisherStyles = true, progression = 0.0),
                    ReaderChromeActions({}, {}, {}, {}, {}, {})
                )
            }
        }
        compose.onNodeWithText("Book style").assertIsDisplayed()
    }
}
