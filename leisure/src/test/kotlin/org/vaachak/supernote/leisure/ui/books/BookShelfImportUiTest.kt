package org.vaachak.supernote.leisure.ui.books

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.android.controller.ContentProviderController
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.testing.FakePicker
import org.vaachak.supernote.leisure.testing.FixtureDocumentProvider
import org.vaachak.supernote.leisure.testing.ShelfSeed
import org.vaachak.supernote.leisure.testing.TestEpub
import java.io.File

/** The + button through the (fake) system picker into the real import path. */
@RunWith(AndroidJUnit4::class)
class BookShelfImportUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var source: File
    private lateinit var provider: ContentProviderController<FixtureDocumentProvider>
    private val picker = FakePicker(FixtureDocumentProvider.uri)

    @Before fun setUp() {
        source = File.createTempFile("pick", ".epub", compose.activity.cacheDir).apply { writeBytes(TestEpub.bytes(title = "Picked")) }
        provider = FixtureDocumentProvider.register(compose.activity, source, "Picked.epub")
        compose.setContent { picker.Provide { EinkTheme { BookShelfScreen(onOpen = {}, refreshKey = 0) } } }
    }

    @After fun tearDown() {
        provider.shutdown()
        source.delete()
        ShelfSeed.clear(compose.activity)
    }

    private fun addAndWaitFor(text: String) {
        compose.onNodeWithContentDescription("Add EPUB book").performClick()
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun pickedBookIsImportedAndADuplicateIsExplained() {
        addAndWaitFor("Added Picked")
        assertEquals(1, BookShelfStore(compose.activity).list().size)
        addAndWaitFor("'Picked' is already on your shelf")
        assertEquals(2, picker.launches)
    }

    @Test fun wrongFileTypeIsExplained() {
        provider.get().displayName = "notes.pdf"
        addAndWaitFor("Choose an .epub file")
    }

    @Test fun unreadableFileIsExplained() {
        source.writeText("not a zip")
        addAndWaitFor("File is not an EPUB")
    }

    @Test fun cancelledPickerChangesNothing() {
        picker.result = null
        compose.onNodeWithContentDescription("Add EPUB book").performClick()
        compose.waitForIdle()
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText("0 books on this Supernote").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, picker.launches)
    }

    private companion object {
        const val TIMEOUT = 20_000L
    }
}
