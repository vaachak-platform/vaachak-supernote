package org.vaachak.supernote.leisure.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.vaachak.supernote.core.eink.EinkDevice
import org.vaachak.supernote.core.model.ComicPageFit
import org.vaachak.supernote.core.model.ComicReadingDirection
import org.vaachak.supernote.core.model.ComicReadingMode
import org.vaachak.supernote.core.settings.AppSettings

@Composable
fun SettingsScreen(settings: AppSettings, versionName: String, modifier: Modifier = Modifier) {
    var comic by remember { mutableStateOf(settings.comicPreferences) }
    var refresh by remember { mutableIntStateOf(settings.refreshInterval) }

    fun updateComic(value: org.vaachak.supernote.core.model.ComicPreferences) {
        comic = value; settings.comicPreferences = value
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Section("Screen refresh")
        Text("Fully refresh the screen every few page turns to clear e-ink ghosting.", style = MaterialTheme.typography.bodySmall)
        Choices(listOf(0 to "Off", 3 to "Every 3", 6 to "Every 6", 10 to "Every 10"), refresh) {
            refresh = it; settings.refreshInterval = it
        }
        HorizontalDivider()
        Section("Comics: default reading direction")
        Choices(
            listOf(
                ComicReadingDirection.LEFT_TO_RIGHT to "Left to right",
                ComicReadingDirection.RIGHT_TO_LEFT to "Manga (right to left)"
            ),
            comic.readingDirection
        ) { updateComic(comic.copy(readingDirection = it)) }
        Section("Comics: default layout")
        Choices(listOf(ComicReadingMode.SINGLE_PAGE to "Single page", ComicReadingMode.VERTICAL_PAGER to "Vertical pager",
            ComicReadingMode.VERTICAL_SCROLL to "Continuous", ComicReadingMode.WEBTOON to "Webtoon"),
            comic.readingMode) { updateComic(comic.copy(readingMode = it)) }
        Section("Comics: default fit")
        Choices(listOf(ComicPageFit.FIT_PAGE to "Whole page", ComicPageFit.FIT_WIDTH to "Fit width"),
            comic.pageFit) { updateComic(comic.copy(pageFit = it)) }
        Text("Each comic can still override these from its reader menu.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Section("About")
        Text("Vaachak for Supernote $versionName", style = MaterialTheme.typography.bodyMedium)
        val vendor = EinkDevice.vendor().name.lowercase().replaceFirstChar { it.uppercase() }
        Text("Device: $vendor · Android ${android.os.Build.VERSION.RELEASE}", style = MaterialTheme.typography.bodySmall)
        Text("Everything stays on this device. Sync and catalogs are planned for a later version.",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Section(title: String) = Text(title, style = MaterialTheme.typography.titleMedium)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}
