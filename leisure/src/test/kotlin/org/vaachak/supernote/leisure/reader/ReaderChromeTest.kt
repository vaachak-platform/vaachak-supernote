package org.vaachak.supernote.leisure.reader

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType
import org.vaachak.supernote.core.model.LineSpacing
import org.vaachak.supernote.core.model.PageMargins
import org.vaachak.supernote.core.model.ReadingTypeface
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.testing.TestEpub
import java.io.File

/** Records every call from the reader controls. */
private class RecordingActions(private val onPanel: (ReaderPanel) -> Unit = {}) : ReaderChromeActions, TextActions {
    val calls = mutableListOf<String>()
    override fun back() { calls += "back" }
    override fun dismiss() { calls += "dismiss" }
    override fun openPanel(panel: ReaderPanel) { calls += "panel:$panel"; onPanel(panel) }
    override fun seek(fraction: Float) { calls += "seek" }
    override fun goTo(link: Link) { calls += "go:${link.title}" }
    override fun goTo(locator: Locator) { calls += "locator:${locator.title}" }
    override fun toggleBookmark() { calls += "bookmark" }
    override fun removeBookmark(bookmark: BookmarkStore.Bookmark) { calls += "remove:${bookmark.label}" }
    override fun refreshNow() { calls += "refresh" }
    override fun search(query: String) { calls += "search:$query" }
    override fun fontStep(delta: Int) { calls += if (delta < 0) "smaller" else "bigger" }
    override fun typeface(value: ReadingTypeface) { calls += "font:$value" }
    override fun lineSpacing(value: LineSpacing) { calls += "spacing:$value" }
    override fun margins(value: PageMargins) { calls += "margins:$value" }
    override fun publisherStyles(value: Boolean) { calls += "style:$value" }
    override fun refreshInterval(value: Int) { calls += "interval:$value" }
}

private fun locator(title: String, progression: Double, before: String = "", match: String = "", after: String = "") = Locator(
    href = checkNotNull(Url("chapter1.xhtml")),
    mediaType = MediaType.XHTML,
    title = title,
    locations = Locator.Locations(totalProgression = progression, position = 3),
    text = Locator.Text(before = before, highlight = match, after = after)
)

private val TEXT = TextSettingsState(1.4, ReadingTypeface.SERIF, LineSpacing.NORMAL, PageMargins.MEDIUM, false, 6)

private fun state(panel: ReaderPanel, contents: List<Pair<Link, Int>> = emptyList()) = ReaderChromeState(
    title = "Test Book", chapter = "Chapter One", position = 12, positionCount = 140, progression = 0.42,
    bookmarked = false, panel = panel, contents = contents, bookmarks = emptyList(), text = TEXT
)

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

    @Test fun chapterTitleFollowsTheContentsEntryForThePage() {
        val publication = publication()
        val contents = tocEntries(publication)
        val second = Locator(publication.readingOrder[1].url(), MediaType.XHTML)
        assertEquals("Chapter Two", chapterTitle(contents, second))
        val elsewhere = Locator(checkNotNull(Url("OEBPS/other.xhtml")), MediaType.XHTML, title = "Own title")
        assertEquals("Own title", chapterTitle(contents, elsewhere))
        assertNull(chapterTitle(emptyList(), Locator(checkNotNull(Url("x.xhtml")), MediaType.XHTML)))
        publication.close()
    }

    @Test fun timeLeftAndSeekMath() {
        assertNull(timeLeftLabel(null, 10))
        assertNull(timeLeftLabel(3, 0))
        assertEquals("End of book", timeLeftLabel(10, 10))
        assertEquals("about 5 min left", timeLeftLabel(5, 10))
        assertEquals("about 2 h left", timeLeftLabel(1, 100))
        assertEquals(0, positionIndex(0.5f, 0))
        assertEquals(0, positionIndex(-1f, 10))
        assertEquals(9, positionIndex(1f, 10))
        assertEquals(4, positionIndex(0.5f, 10))
        assertEquals("Page 3 of 9", pageLabel(3, 9))
        assertEquals("Counting pages…", pageLabel(null, 9))
        assertEquals("Counting pages…", pageLabel(3, 0))
        assertEquals("50% · about 5 min left", progressLabel(0.5, 5, 10))
        assertEquals("50%", progressLabel(0.5, null, 0))
        assertEquals("1 match", matchCountLabel(1))
        assertEquals("7 matches", matchCountLabel(7))
        assertEquals("First 50 matches", matchCountLabel(50))
    }

    @Test fun controlsFollowEveryStateChange() {
        var current by mutableStateOf(state(ReaderPanel.NONE))
        val actions = RecordingActions()
        compose.setContent { EinkTheme { ReaderChrome(current, actions, actions) } }
        for (panel in ReaderPanel.entries) {
            current = current.copy(panel = panel)
            compose.waitForIdle()
            current = current.copy(position = 13, progression = 0.43, bookmarked = !current.bookmarked)
            compose.waitForIdle()
            current = current.copy(text = current.text.copy(fontScale = current.text.fontScale + 0.1))
            compose.waitForIdle()
        }
        compose.onNodeWithText("Page 13 of 140").assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<String>(), actions.calls) }
    }

    @Test fun topAndBottomBarsReportTheirActions() {
        val publication = publication()
        val contents = tocEntries(publication)
        var panel by mutableStateOf(ReaderPanel.NONE)
        val actions = RecordingActions { panel = it }
        compose.setContent { EinkTheme { ReaderChrome(state(panel, contents), actions, actions) } }
        compose.onNodeWithText("Test Book").assertIsDisplayed()
        compose.onNodeWithText("Chapter One").assertIsDisplayed()
        compose.onNodeWithText("Page 12 of 140").assertIsDisplayed()
        compose.onNodeWithText("42% · about 2 h left").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add bookmark").performClick()
        compose.onNodeWithText("Refresh").performClick()
        compose.onNodeWithText("Contents").performClick()
        compose.onNodeWithText("Part A").performClick()
        compose.onNodeWithText("Contents").performClick()
        compose.onNodeWithContentDescription("Back to books").performClick()
        compose.runOnIdle {
            assertEquals(
                listOf("bookmark", "refresh", "panel:CONTENTS", "go:Part A", "panel:NONE", "back"),
                actions.calls
            )
        }
        publication.close()
    }

    @Test fun textPanelChangesEverySetting() {
        val actions = RecordingActions()
        compose.setContent { EinkTheme { ReaderChrome(state(ReaderPanel.TEXT), actions, actions) } }
        compose.onNodeWithText("140%").assertIsDisplayed()
        compose.onNodeWithContentDescription("Smaller text").performClick()
        compose.onNodeWithContentDescription("Larger text").performClick()
        compose.onNodeWithText("Sans").performClick()
        compose.onNodeWithText("Relaxed").performClick()
        compose.onNodeWithText("Wide").performClick()
        compose.onNodeWithText("Book style").performClick()
        compose.onNodeWithText("Every 3").performClick()
        compose.onNodeWithText("Refresh now").performClick()
        compose.runOnIdle {
            assertEquals(
                listOf("smaller", "bigger", "font:SANS", "spacing:RELAXED", "margins:WIDE", "style:true", "interval:3", "refresh"),
                actions.calls
            )
        }
    }

    @Test fun bookmarksPanelOpensAndRemovesBookmarks() {
        val saved = BookmarkStore.Bookmark(locator("Chapter One", 0.25).toJSON().toString(), "Chapter One", 0.25, 1L)
        val actions = RecordingActions()
        compose.setContent {
            EinkTheme { ReaderChrome(state(ReaderPanel.BOOKMARKS).copy(bookmarks = listOf(saved), bookmarked = true), actions, actions) }
        }
        compose.onNodeWithContentDescription("Remove bookmark").assertIsDisplayed()
        compose.onNodeWithText("25%").performClick()
        compose.onNodeWithText("Remove").performClick()
        compose.runOnIdle { assertEquals(listOf("locator:Chapter One", "remove:Chapter One"), actions.calls) }
    }

    @Test fun emptyPanelsExplainThemselves() {
        var panel by mutableStateOf(ReaderPanel.BOOKMARKS)
        val actions = RecordingActions()
        compose.setContent { EinkTheme { ReaderChrome(state(panel).copy(positionCount = 0), actions, actions) } }
        compose.onNodeWithText("No bookmarks yet. Tap the bookmark icon at the top to mark this page.").assertIsDisplayed()
        compose.onNodeWithText("Counting pages…").assertIsDisplayed()
        panel = ReaderPanel.CONTENTS
        compose.onNodeWithText("This book has no contents list.").assertIsDisplayed()
    }

    @Test fun searchPanelRunsSearchesAndShowsMatches() {
        var search by mutableStateOf(SearchState())
        val actions = RecordingActions()
        compose.setContent { EinkTheme { ReaderChrome(state(ReaderPanel.SEARCH).copy(search = search), actions, actions) } }
        compose.onNodeWithText("Find in this book").performTextInput("whale")
        compose.onNodeWithContentDescription("Run search").performClick()
        search = SearchState("whale", running = true)
        compose.onNodeWithText("Searching…").assertIsDisplayed()
        search = SearchState("whale", searched = true)
        compose.onNodeWithText("No matches for “whale”.").assertIsDisplayed()
        search = SearchState("whale", results = listOf(locator("Chapter One", 0.1, "Call me ", "whale", " hunter")), searched = true)
        compose.onNodeWithText("1 match").assertIsDisplayed()
        compose.onNodeWithText("Call me whale hunter").performClick()
        search = SearchState("whale", results = List(BookSearch.MAX_RESULTS) { locator("C", 0.1, "a", "whale", "b") }, searched = true)
        compose.onNodeWithText("First 50 matches").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf("search:whale", "locator:Chapter One"), actions.calls) }
    }

    @Test fun backClosesThePanelThenTheControls() {
        var panel by mutableStateOf(ReaderPanel.TEXT)
        val actions = RecordingActions { panel = it }
        compose.setContent { EinkTheme { ReaderChrome(state(panel), actions, actions) } }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle { assertEquals(listOf("panel:NONE", "dismiss"), actions.calls) }
    }

    @Test fun tappingThePageDismissesAndTheSliderSeeks() {
        val actions = RecordingActions()
        compose.setContent { EinkTheme { ReaderChrome(state(ReaderPanel.NONE), actions, actions) } }
        compose.onRoot().performTouchInput { click(center) }
        compose.onNodeWithContentDescription("Position in book")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.75f) }
        compose.runOnIdle { assertEquals(listOf("dismiss", "seek"), actions.calls) }
    }

    @Test fun keyboardSearchActionRunsTheSearch() {
        val actions = RecordingActions()
        compose.setContent { EinkTheme { ReaderChrome(state(ReaderPanel.SEARCH), actions, actions) } }
        compose.onNodeWithText("Find in this book").performTextInput("ink")
        compose.onNodeWithText("Find in this book").performImeAction()
        compose.runOnIdle { assertEquals(listOf("search:ink"), actions.calls) }
    }

    /** Recomposes with some inputs unchanged, so the parts of the controls that did not change are skipped. */
    @Test fun unchangedPartsAreSkippedOnRecomposition() {
        val publication = publication()
        val contents = tocEntries(publication)
        var tick by mutableIntStateOf(0)
        val saved = BookmarkStore.Bookmark(locator("Chapter One", 0.25).toJSON().toString(), "Chapter One", 0.25, 1L)
        val results = listOf(locator("Chapter One", 0.1, "a ", "match", " b"))
        var current by mutableStateOf(
            state(ReaderPanel.TEXT, contents)
                .copy(bookmarks = listOf(saved), search = SearchState("match", results = results, searched = true))
        )
        val actions = RecordingActions()
        compose.setContent {
            EinkTheme { if (tick >= 0) ReaderChrome(current, actions, actions) }
        }
        for (panel in ReaderPanel.entries) {
            current = current.copy(panel = panel)
            compose.waitForIdle()
            tick++
            compose.waitForIdle()
            current = current.copy(progression = current.progression + 0.01, chapter = "Chapter ${panel.ordinal}")
            compose.waitForIdle()
        }
        compose.runOnIdle { assertEquals(emptyList<String>(), actions.calls) }
        publication.close()
    }
}
