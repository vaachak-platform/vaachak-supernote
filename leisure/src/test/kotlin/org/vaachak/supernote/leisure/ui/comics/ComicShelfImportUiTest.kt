package org.vaachak.supernote.leisure.ui.comics

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.android.controller.ContentProviderController
import org.vaachak.supernote.leisure.testing.FakePicker
import org.vaachak.supernote.leisure.testing.FixtureDocumentProvider
import org.vaachak.supernote.leisure.testing.TestComic
import java.io.File
import java.util.UUID

/** The comic import button through the (fake) system picker into the real CBZ import path. */
@RunWith(AndroidJUnit4::class)
class ComicShelfImportUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val vault = "import-vault-" + UUID.randomUUID()
    private lateinit var source: File
    private lateinit var provider: ContentProviderController<FixtureDocumentProvider>
    private val picker = FakePicker(FixtureDocumentProvider.uri)
    private val opened = mutableListOf<String>()

    @Before fun setUp() {
        source = File.createTempFile("pick", ".cbz", compose.activity.cacheDir).apply { writeBytes(TestComic.cbz()) }
        provider = FixtureDocumentProvider.register(compose.activity, source, "Picked Comic.cbz")
        compose.setContent {
            picker.Provide {
                MaterialTheme { ComicShelfScreen(vaultId = vault, isEink = true, onOpenComic = { opened += it }) }
            }
        }
    }

    @After fun tearDown() {
        val store = ComicShelfStore(compose.activity)
        store.list(vault).forEach { store.remove(vault, it.id) }
        provider.shutdown()
        source.delete()
    }

    private fun waitForText(text: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun pickedComicIsImportedOpenedAndRemoved() {
        compose.onNodeWithContentDescription("Import CBZ or CBR comic").performClick()
        waitForText("Imported Picked Comic (CBZ, 2 pages)")
        val comic = ComicShelfStore(compose.activity).list(vault).single()
        compose.onNodeWithContentDescription("All comics").performClick()
        compose.onNodeWithContentDescription("Open comic Picked Comic").performClick()
        compose.runOnIdle { assertEquals(listOf(comic.id), opened) }

        compose.onNodeWithContentDescription("Import CBZ or CBR comic").performClick()
        waitForText("Comic could not be opened or verified. Existing shelf retained.")
        assertEquals(1, ComicShelfStore(compose.activity).list(vault).size)
    }

    @Test fun relinkKeepsTheComicAndRemoveTakesItOff() {
        compose.onNodeWithContentDescription("Import CBZ or CBR comic").performClick()
        waitForText("Imported Picked Comic (CBZ, 2 pages)")
        compose.onNodeWithContentDescription("All comics").performClick()
        compose.onNodeWithContentDescription("More options for Picked Comic").performClick()
        compose.onNodeWithText("Relink original media").performClick()
        waitForText("Comic restored; reading progress retained.")
        assertEquals(1, ComicShelfStore(compose.activity).list(vault).size)
        compose.onNodeWithContentDescription("More options for Picked Comic").performClick()
        compose.onNodeWithText("Remove").performClick()
        compose.waitUntil(TIMEOUT) { ComicShelfStore(compose.activity).list(vault).isEmpty() }
    }

    @Test fun aFileIsNotAnImageFolder() {
        compose.onNodeWithContentDescription("All comics").performClick()
        compose.onNodeWithText("Import image folder").performClick()
        waitForText("Image folder could not be imported or verified. Existing shelf retained.")
        assertTrue(ComicShelfStore(compose.activity).list(vault).isEmpty())
    }

    @Test fun nonComicFileIsRejected() {
        provider.get().displayName = "notes.txt"
        compose.onNodeWithContentDescription("Import CBZ or CBR comic").performClick()
        waitForText("Comic could not be opened or verified. Existing shelf retained.")
        assertTrue(ComicShelfStore(compose.activity).list(vault).isEmpty())
    }

    @Test fun cancelledPickerLeavesTheShelfEmpty() {
        picker.result = null
        compose.onNodeWithContentDescription("Import CBZ or CBR comic").performClick()
        compose.onNodeWithText("No comics yet. Tap + to add a comic.").assertExists()
        assertEquals(1, picker.launches)
    }

    private companion object {
        const val TIMEOUT = 20_000L
    }
}
