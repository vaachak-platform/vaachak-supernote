package org.vaachak.supernote.leisure.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.vaachak.supernote.core.model.LineSpacing
import org.vaachak.supernote.core.model.PageMargins
import org.vaachak.supernote.core.model.ReadingTypeface
import org.vaachak.supernote.core.model.percentOf
import org.vaachak.supernote.core.ui.EinkChip
import org.vaachak.supernote.core.ui.EinkOutlinedButton
import org.vaachak.supernote.core.ui.EinkToolbarButton

/** Which overlay is open on top of the page. */
enum class ReaderPanel { NONE, CONTENTS, TEXT, BOOKMARKS, SEARCH }

data class TextSettingsState(
    val fontScale: Double,
    val typeface: ReadingTypeface,
    val spacing: LineSpacing,
    val margins: PageMargins,
    val publisherStyles: Boolean,
    val refreshInterval: Int
)

data class SearchState(
    val query: String = "",
    val running: Boolean = false,
    val results: List<Locator> = emptyList(),
    val searched: Boolean = false
)

/** What the reader controls show. [position] is 1-based; [positionCount] is 0 until Readium has counted pages. */
data class ReaderChromeState(
    val title: String,
    val chapter: String?,
    val position: Int?,
    val positionCount: Int,
    val progression: Double,
    val bookmarked: Boolean,
    val panel: ReaderPanel,
    val contents: List<Pair<Link, Int>>,
    val bookmarks: List<BookmarkStore.Bookmark>,
    val text: TextSettingsState,
    val search: SearchState = SearchState()
)

/** What the reader controls can do. */
interface ReaderChromeActions {
    fun back()
    fun dismiss()
    fun openPanel(panel: ReaderPanel)
    fun seek(fraction: Float)
    fun goTo(link: Link)
    fun goTo(locator: Locator)
    fun toggleBookmark()
    fun removeBookmark(bookmark: BookmarkStore.Bookmark)
    fun refreshNow()
    fun search(query: String)
}

/** What the Text panel can change. */
interface TextActions {
    fun fontStep(delta: Int)
    fun typeface(value: ReadingTypeface)
    fun lineSpacing(value: LineSpacing)
    fun margins(value: PageMargins)
    fun publisherStyles(value: Boolean)
    fun refreshInterval(value: Int)
}

/** The table of contents, or the reading order when a book has none, flattened with depth. */
fun tocEntries(publication: Publication): List<Pair<Link, Int>> =
    flatten(publication.tableOfContents.ifEmpty { publication.readingOrder }, 0)

private fun flatten(links: List<Link>, depth: Int): List<Pair<Link, Int>> =
    links.flatMap { listOf(it to depth) + flatten(it.children, depth + 1) }

/** Roughly one minute per Readium position (about 1,000 characters). */
fun timeLeftLabel(position: Int?, positionCount: Int): String? {
    if (position == null || positionCount <= 0) return null
    val minutes = (positionCount - position).coerceAtLeast(0)
    return when {
        minutes == 0 -> "End of book"
        minutes < MINUTES_PER_HOUR -> "about $minutes min left"
        else -> "about ${(minutes + MINUTES_PER_HOUR / 2) / MINUTES_PER_HOUR} h left"
    }
}

private const val MINUTES_PER_HOUR = 60
private const val PANEL_MAX_HEIGHT = 520

/** Reader controls drawn over the page: a title bar, an optional panel, and a bottom bar. */
@Composable
fun ReaderChrome(state: ReaderChromeState, actions: ReaderChromeActions, textActions: TextActions) {
    BackHandler { if (state.panel != ReaderPanel.NONE) actions.openPanel(ReaderPanel.NONE) else actions.dismiss() }
    Box(Modifier.fillMaxSize().clickable(onClick = actions::dismiss)) {
        Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = Color.White) {
            Column {
                TopBar(state, actions)
                HorizontalDivider(thickness = 2.dp, color = Color.Black)
                when (state.panel) {
                    ReaderPanel.CONTENTS -> PanelList(state.contents, "This book has no contents list.") { (link, depth) ->
                        ListRow(link.title ?: link.href.toString(), null, depth) { actions.goTo(link) }
                    }
                    ReaderPanel.BOOKMARKS -> BookmarksPanel(state.bookmarks, actions)
                    ReaderPanel.SEARCH -> SearchPanel(state.search, actions)
                    else -> Unit
                }
            }
        }
        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), color = Color.White) {
            Column {
                HorizontalDivider(thickness = 2.dp, color = Color.Black)
                if (state.panel == ReaderPanel.TEXT) TextPanel(state.text, textActions, actions::refreshNow)
                BottomBar(state, actions)
            }
        }
    }
}

@Composable
private fun TopBar(state: ReaderChromeState, actions: ReaderChromeActions) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = actions::back, modifier = Modifier.semantics { contentDescription = "Back to books" }) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = Color.Black)
            Text("Library", color = Color.Black, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            state.chapter?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium) }
        }
        IconButton(onClick = { actions.openPanel(toggle(state.panel, ReaderPanel.SEARCH)) }) {
            Icon(Icons.Outlined.Search, contentDescription = "Search in book")
        }
        IconButton(onClick = actions::toggleBookmark) {
            Icon(
                if (state.bookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                contentDescription = if (state.bookmarked) "Remove bookmark" else "Add bookmark"
            )
        }
    }
}

private fun toggle(current: ReaderPanel, target: ReaderPanel) = if (current == target) ReaderPanel.NONE else target

@Composable
private fun BottomBar(state: ReaderChromeState, actions: ReaderChromeActions) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                pageLabel(state.position, state.positionCount),
                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
            )
            Text(progressLabel(state.progression, state.position, state.positionCount),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
        var dragging by remember { mutableStateOf(false) }
        var value by remember { mutableFloatStateOf(0f) }
        Slider(
            value = if (dragging) value else state.progression.toFloat(),
            onValueChange = { dragging = true; value = it },
            onValueChangeFinished = { dragging = false; actions.seek(value) },
            colors = SliderDefaults.colors(
                thumbColor = Color.Black, activeTrackColor = Color.Black, inactiveTrackColor = Color(0xFFE0E0E0)
            ),
            modifier = Modifier.semantics { contentDescription = "Position in book" }
        )
        HorizontalDivider(color = Color.Black)
        Row(Modifier.fillMaxWidth()) {
            val panelButton: @Composable (ImageVector, String, ReaderPanel) -> Unit = { icon, label, target ->
                EinkToolbarButton(icon, label, { actions.openPanel(toggle(state.panel, target)) }, Modifier.weight(1f))
            }
            panelButton(Icons.AutoMirrored.Outlined.List, "Contents", ReaderPanel.CONTENTS)
            panelButton(Icons.Outlined.FormatSize, "Text", ReaderPanel.TEXT)
            panelButton(Icons.Outlined.Bookmarks, "Bookmarks", ReaderPanel.BOOKMARKS)
            EinkToolbarButton(Icons.Outlined.Refresh, "Refresh", actions::refreshNow, Modifier.weight(1f))
        }
    }
}

@Composable
private fun <T> PanelList(items: List<T>, empty: String, row: @Composable (T) -> Unit) {
    if (items.isEmpty()) {
        Text(empty, Modifier.padding(20.dp), style = MaterialTheme.typography.bodyLarge)
        return
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = PANEL_MAX_HEIGHT.dp)) { items(items) { row(it) } }
}

@Composable
private fun ListRow(title: String, detail: String?, depth: Int = 0, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(start = (20 + depth * 18).dp, end = 20.dp, top = 12.dp, bottom = 12.dp)
    ) {
        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        detail?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
private fun BookmarksPanel(bookmarks: List<BookmarkStore.Bookmark>, actions: ReaderChromeActions) {
    PanelList(bookmarks, "No bookmarks yet. Tap the bookmark icon at the top to mark this page.") { bookmark ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                ListRow(bookmark.label, "${percentOf(bookmark.progression)}%") {
                    runCatching { Locator.fromJSON(org.json.JSONObject(bookmark.locatorJson)) }.getOrNull()?.let(actions::goTo)
                }
            }
            TextButton(onClick = { actions.removeBookmark(bookmark) }) { Text("Remove", color = Color.Black) }
        }
    }
}

@Composable
private fun SearchPanel(search: SearchState, actions: ReaderChromeActions) {
    var query by remember { mutableStateOf(search.query) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            label = { Text("Find in this book") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { actions.search(query) }),
            trailingIcon = {
                IconButton(onClick = { actions.search(query) }) { Icon(Icons.Outlined.Search, contentDescription = "Run search") }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Black, unfocusedBorderColor = Color.Black,
                cursorColor = Color.Black, focusedLabelColor = Color.Black
            )
        )
        when {
            search.running -> Text("Searching…", style = MaterialTheme.typography.bodyMedium)
            search.searched && search.results.isEmpty() ->
                Text("No matches for “${search.query}”.", style = MaterialTheme.typography.bodyMedium)
            search.results.isNotEmpty() -> Text(
                matchCountLabel(search.results.size),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
            )
        }
    }
    if (search.results.isNotEmpty()) {
        PanelList(search.results, "") { locator -> SearchResultRow(locator) { actions.goTo(locator) } }
    }
}

@Composable
private fun SearchResultRow(locator: Locator, onClick: () -> Unit) {
    val (before, match, after) = BookSearch.snippet(locator)
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp)) {
        locator.title?.let { Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
        Text(
            buildAnnotatedString {
                append(before)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, background = Color(0xFFE0E0E0))) { append(match) }
                append(after)
            },
            maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TextPanel(text: TextSettingsState, actions: TextActions, refreshNow: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Text", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EinkOutlinedButton("A−", { actions.fontStep(-1) }, Modifier.semantics { contentDescription = "Smaller text" })
            Text("${percentOf(text.fontScale)}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            EinkOutlinedButton("A+", { actions.fontStep(1) }, Modifier.semantics { contentDescription = "Larger text" })
        }
        Choices("Font", ReadingTypeface.entries, text.typeface, { it.label }, actions::typeface)
        Choices("Line spacing", LineSpacing.entries, text.spacing, { it.label }, actions::lineSpacing)
        Choices("Margins", PageMargins.entries, text.margins, { it.label }, actions::margins)
        Choices("Style", listOf(false, true), text.publisherStyles, { if (it) "Book style" else "Vaachak style" }, actions::publisherStyles)
        HorizontalDivider(color = Color.Black)
        Text("Full screen refresh", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text("Clears e-ink ghosting. Uses the Supernote’s own refresh when available.", style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            REFRESH_CHOICES.forEach { (value, label) ->
                EinkChip(label, value == text.refreshInterval, { actions.refreshInterval(value) })
            }
            EinkChip("Refresh now", false, refreshNow)
        }
    }
}

val REFRESH_CHOICES = listOf(0 to "Off", 3 to "Every 3", 6 to "Every 6", 10 to "Every 10")

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option -> EinkChip(label(option), option == selected, { onSelect(option) }) }
        }
    }
}

/** The contents entry the page is in: the last one for the same resource, or the locator's own title. */
fun chapterTitle(contents: List<Pair<Link, Int>>, locator: Locator): String? {
    val href = locator.href.removeFragment()
    return contents.lastOrNull { (link, _) -> link.url().removeFragment() == href }?.first?.title ?: locator.title
}

/** The position to jump to for a slider value from 0 to 1. */
fun positionIndex(fraction: Float, count: Int): Int =
    if (count <= 0) 0 else (fraction.coerceIn(0f, 1f) * (count - 1)).toInt()

/** "Page 12 of 140", or a note while Readium is still counting pages. */
fun pageLabel(position: Int?, positionCount: Int): String =
    if (position != null && positionCount > 0) "Page $position of $positionCount" else "Counting pages…"

/** "24% · about 2 h left", or just the percent when the time left is unknown. */
fun progressLabel(progression: Double, position: Int?, positionCount: Int): String =
    listOfNotNull("${percentOf(progression)}%", timeLeftLabel(position, positionCount)).joinToString(" · ")

fun matchCountLabel(count: Int): String = when {
    count >= BookSearch.MAX_RESULTS -> "First $count matches"
    count == 1 -> "1 match"
    else -> "$count matches"
}
