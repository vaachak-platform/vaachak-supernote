package org.vaachak.supernote.leisure.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.vaachak.supernote.core.eink.EinkDevice
import org.vaachak.supernote.core.model.ComicPageFit
import org.vaachak.supernote.core.model.ComicPreferences
import org.vaachak.supernote.core.model.ComicReadingDirection
import org.vaachak.supernote.core.model.ComicReadingMode
import org.vaachak.supernote.core.model.LineSpacing
import org.vaachak.supernote.core.model.PageMargins
import org.vaachak.supernote.core.model.ReadingLanguages
import org.vaachak.supernote.core.model.ReadingTypeface
import org.vaachak.supernote.core.settings.AppSettings
import org.vaachak.supernote.core.ui.EinkCard
import org.vaachak.supernote.core.ui.EinkChip
import org.vaachak.supernote.core.ui.EinkSectionTitle
import org.vaachak.supernote.leisure.reader.REFRESH_CHOICES
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore

internal val COMIC_DIRECTIONS = listOf(
    ComicReadingDirection.LEFT_TO_RIGHT to "Left to right",
    ComicReadingDirection.RIGHT_TO_LEFT to "Right to left (manga)"
)
internal val COMIC_MODES = listOf(
    ComicReadingMode.SINGLE_PAGE to "Single page",
    ComicReadingMode.VERTICAL_PAGER to "Vertical pager",
    ComicReadingMode.VERTICAL_SCROLL to "Continuous scroll",
    ComicReadingMode.WEBTOON to "Webtoon"
)
internal val COMIC_DEFAULT_FITS = listOf(ComicPageFit.FIT_PAGE to "Fit page", ComicPageFit.FIT_WIDTH to "Fit width")

/** Settings, grouped as in the approved design: Reading, Language, Library and About. */
@Composable
fun SettingsScreen(settings: AppSettings, versionName: String, modifier: Modifier = Modifier, vaultId: String = "supernote-local") {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    fun toggle(key: String) { open = if (open == key) null else key }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        EinkSectionTitle("Reading")
        EinkCard(Modifier.fillMaxWidth()) {
            Column {
                RefreshRow(settings, open == "refresh") { toggle("refresh") }
                Divider()
                BookDefaultsRow(settings, open == "books") { toggle("books") }
                Divider()
                ComicDefaultsRow(settings, open == "comics") { toggle("comics") }
            }
        }
        EinkSectionTitle("Language")
        EinkCard(Modifier.fillMaxWidth()) { LanguageList() }
        EinkSectionTitle("Library")
        EinkCard(Modifier.fillMaxWidth()) {
            Column {
                SettingRow("Sync", "Keep progress in step with Vaachak on your phone", "Next")
                Divider()
                SettingRow("Catalogs", "Gutenberg, Standard Ebooks, ManyBooks, Wikisource and your own. Open Catalog on the rail.", null)
                Divider()
                StorageRow(vaultId)
            }
        }
        EinkSectionTitle("About")
        EinkCard(Modifier.fillMaxWidth()) {
            Column {
                SettingRow("Vaachak for Supernote $versionName", "Everything stays on this device.", null)
                Divider()
                val vendor = EinkDevice.vendor().name.lowercase().replaceFirstChar { it.uppercase() }
                SettingRow("Device", "$vendor · Android ${android.os.Build.VERSION.RELEASE}", null)
            }
        }
    }
}

@Composable
private fun RefreshRow(settings: AppSettings, expanded: Boolean, onToggle: () -> Unit) {
    var refresh by remember { mutableIntStateOf(settings.refreshInterval) }
    ExpandableRow(
        "Full screen refresh", "Clears e-ink ghosting every few page turns",
        refreshLabel(refresh), expanded, onToggle
    ) {
        Choices(REFRESH_CHOICES, refresh) { refresh = it; settings.refreshInterval = it }
    }
}

@Composable
private fun BookDefaultsRow(settings: AppSettings, expanded: Boolean, onToggle: () -> Unit) {
    var typeface by remember { mutableStateOf(settings.epubTypeface) }
    var spacing by remember { mutableStateOf(settings.epubLineSpacing) }
    var margins by remember { mutableStateOf(settings.epubMargins) }
    var bookStyle by remember { mutableStateOf(settings.epubPublisherStyles) }
    ExpandableRow(
        "Books", "Font, spacing and margins for every book",
        "${typeface.label} · ${(settings.epubFontScale * 100).toInt()}%", expanded, onToggle
    ) {
        Labeled("Font") { Choices(ReadingTypeface.entries.map { it to it.label }, typeface) { typeface = it; settings.epubTypeface = it } }
        Labeled("Line spacing") {
            Choices(LineSpacing.entries.map { it to it.label }, spacing) { spacing = it; settings.epubLineSpacing = it }
        }
        Labeled("Margins") { Choices(PageMargins.entries.map { it to it.label }, margins) { margins = it; settings.epubMargins = it } }
        Labeled("Style") {
            Choices(listOf(false to "Vaachak style", true to "Book style"), bookStyle) { bookStyle = it; settings.epubPublisherStyles = it }
        }
    }
}

@Composable
private fun ComicDefaultsRow(settings: AppSettings, expanded: Boolean, onToggle: () -> Unit) {
    var comic by remember { mutableStateOf(settings.comicPreferences) }
    fun update(value: ComicPreferences) { comic = value; settings.comicPreferences = value }
    val summary = comicSummary(comic)
    ExpandableRow("Comics", "Starting layout for comics. Each comic can change it in the reader.", summary, expanded, onToggle) {
        Labeled("Layout") { Choices(COMIC_MODES, comic.readingMode) { update(comic.copy(readingMode = it)) } }
        Labeled("Direction") { Choices(COMIC_DIRECTIONS, comic.readingDirection) { update(comic.copy(readingDirection = it)) } }
        Labeled("Fit") { Choices(COMIC_DEFAULT_FITS, comic.pageFit) { update(comic.copy(pageFit = it)) } }
    }
}

@Composable
private fun LanguageList() {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Book languages", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Books in these languages will get matching fonts in the language update. The app itself stays in English.",
            style = MaterialTheme.typography.bodyMedium
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReadingLanguages.supported.forEach { Tag(it.label) }
        }
    }
}

@Composable
private fun StorageRow(vaultId: String) {
    val context = LocalContext.current
    val counts = remember(vaultId) {
        runCatching { BookShelfStore(context).list().size to ComicShelfStore(context).list(vaultId).size }.getOrDefault(0 to 0)
    }
    SettingRow("Storage", "${plural(counts.first, "book")} · ${plural(counts.second, "comic")} on this Supernote", null)
}

internal fun refreshLabel(interval: Int): String =
    REFRESH_CHOICES.firstOrNull { it.first == interval }?.second ?: "Every $interval"

/** "Webtoon · Right to left": the comic defaults in one line. */
internal fun comicSummary(comic: ComicPreferences): String = listOfNotNull(
    COMIC_MODES.firstOrNull { it.first == comic.readingMode }?.second,
    COMIC_DIRECTIONS.firstOrNull { it.first == comic.readingDirection }?.second?.substringBefore(" (")
).joinToString(" · ")

internal fun plural(count: Int, noun: String) = if (count == 1) "1 $noun" else "$count ${noun}s"

@Composable
private fun ExpandableRow(
    title: String,
    detail: String,
    value: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = if (expanded) "Open" else "Closed" }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
            Text("$value  ${if (expanded) "▴" else "▾"}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        if (expanded) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, detail: String, tag: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
        tag?.let { Tag(it) }
    }
}

@Composable
private fun Tag(text: String) {
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50),
        color = Color.White,
        border = androidx.compose.foundation.BorderStroke(1.5.dp, Color.Black),
        modifier = Modifier.widthIn(min = 40.dp)
    ) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Labeled(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun Divider() = HorizontalDivider(thickness = 1.5.dp, color = Color.Black)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) -> EinkChip(label, value == selected, { onSelect(value) }) }
    }
}
