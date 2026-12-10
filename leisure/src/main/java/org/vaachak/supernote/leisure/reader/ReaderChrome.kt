package org.vaachak.supernote.leisure.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication

/** What the reader controls show. [contents] is the flattened table of contents with nesting depth. */
data class ReaderChromeState(
    val title: String,
    val contents: List<Pair<Link, Int>>,
    val showToc: Boolean,
    val fontScale: Double,
    val publisherStyles: Boolean,
    val progression: Double
)

/** What the reader controls can do. */
class ReaderChromeActions(
    val onBack: () -> Unit,
    val onDismiss: () -> Unit,
    val onToggleContents: () -> Unit,
    /** -1 for smaller type, +1 for larger. */
    val onFontStep: (Int) -> Unit,
    val onToggleStyle: () -> Unit,
    val onGo: (Link) -> Unit
)

/** The table of contents, or the reading order when a book has none, flattened with depth. */
fun tocEntries(publication: Publication): List<Pair<Link, Int>> =
    flatten(publication.tableOfContents.ifEmpty { publication.readingOrder }, 0)

private fun flatten(links: List<Link>, depth: Int): List<Pair<Link, Int>> =
    links.flatMap { listOf(it to depth) + flatten(it.children, depth + 1) }

/** Reader controls drawn over the page: title bar with contents, and a bottom bar for type size and style. */
@Composable
fun ReaderChrome(state: ReaderChromeState, actions: ReaderChromeActions) {
    BackHandler(onBack = actions.onDismiss)
    Box(Modifier.fillMaxSize().clickable(onClick = actions.onDismiss)) {
        Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(), shadowElevation = 0.dp) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to books")
                    }
                    Text(
                        state.title, Modifier.weight(1f), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium
                    )
                    IconButton(onClick = actions.onToggleContents) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Contents")
                    }
                }
                HorizontalDivider(color = Color.Black)
                if (state.showToc) TocList(state.contents, actions.onGo)
            }
        }
        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Column {
                HorizontalDivider(color = Color.Black)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { actions.onFontStep(-1) }) { Text("A−", style = MaterialTheme.typography.titleMedium) }
                    Text("${(state.fontScale * 100).toInt()}%")
                    TextButton(onClick = { actions.onFontStep(1) }) { Text("A+", style = MaterialTheme.typography.titleLarge) }
                    TextButton(onClick = actions.onToggleStyle) {
                        Text(if (state.publisherStyles) "Book style" else "Vaachak style")
                    }
                    Box(Modifier.weight(1f))
                    Text("${(state.progression * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun TocList(entries: List<Pair<Link, Int>>, onGo: (Link) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
        items(entries) { (link, depth) ->
            Text(
                link.title ?: link.href.toString(),
                Modifier.fillMaxWidth().clickable { onGo(link) }
                    .padding(start = (16 + depth * 16).dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
