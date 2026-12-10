package org.vaachak.supernote.leisure.catalog

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.vaachak.supernote.core.ui.EinkCard
import org.vaachak.supernote.core.ui.EinkIconButton
import org.vaachak.supernote.core.ui.EinkOutlinedButton
import org.vaachak.supernote.core.ui.EinkPrimaryButton
import org.vaachak.supernote.core.ui.EinkSectionTitle
import org.vaachak.supernote.leisure.reader.EpubOpener

/**
 * The Catalog section: free built-in libraries and the reader's own OPDS catalogs. Rows are text
 * only (no cover images) to keep e-ink refreshes and network use small.
 */
@Composable
fun CatalogScreen(
    vaultId: String,
    modifier: Modifier = Modifier,
    store: CatalogStore? = null,
    client: CatalogClient? = null,
    onShelfChanged: () -> Unit = {}
) {
    val context = LocalContext.current.applicationContext
    val catalogs = remember(context) { store ?: CatalogStore(context) }
    val http = remember(context) { client ?: CatalogClient(login = catalogs::login) }
    val browser = remember(http) { CatalogBrowser(http) }
    val downloads = remember(http) {
        val opener = EpubOpener(context)
        CatalogDownloads(context, vaultId, http) { epub, cover -> opener.metadata(epub, cover) }
    }
    var list by remember { mutableStateOf(catalogs.list()) }
    var editing by remember { mutableStateOf<CatalogEditing?>(null) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = browser.catalog != null || editing != null) {
        if (editing != null) editing = null else browser.back()
    }

    val form = editing
    when {
        form != null -> CatalogForm(
            editing = form,
            onSave = { title, url, user, password ->
                catalogs.save(form.catalog, title, url, user, password)
                list = catalogs.list()
                editing = null
            },
            onCancel = { editing = null },
            modifier = modifier
        )
        browser.catalog != null -> CatalogBrowserView(browser, downloads, onShelfChanged, modifier)
        else -> CatalogList(
            catalogs = list,
            onOpen = { scope.launch { browser.start(it) } },
            onAdd = { editing = CatalogEditing(null) },
            onEdit = { editing = CatalogEditing(it) },
            onRemove = { catalogs.remove(it); list = catalogs.list() },
            modifier = modifier
        )
    }
}

/** The form is open for a new catalog ([catalog] null) or to change one. */
data class CatalogEditing(val catalog: Catalog?)

@Composable
private fun CatalogList(
    catalogs: List<Catalog>,
    onOpen: (Catalog) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Catalog) -> Unit,
    onRemove: (Catalog) -> Unit,
    modifier: Modifier
) {
    val builtIn = catalogs.filter { it.builtIn }
    val mine = catalogs.filterNot { it.builtIn }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 28.dp),
            contentPadding = PaddingValues(top = 24.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Catalog", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Text("Download free books over Wi-Fi. They go straight to Books or Comics.", style = MaterialTheme.typography.bodyMedium)
            }
            item { EinkSectionTitle("Free libraries", Modifier.padding(top = 8.dp)) }
            items(builtIn, key = { it.id }) { CatalogRow(it, onOpen, null, null) }
            item { EinkSectionTitle("My catalogs", Modifier.padding(top = 8.dp)) }
            if (mine.isEmpty()) {
                item {
                    Text(
                        "Add an OPDS catalog, such as your Calibre library, with Add catalog. Only https:// addresses are allowed.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            items(mine, key = { it.id }) { CatalogRow(it, onOpen, onEdit, onRemove) }
        }
        EinkPrimaryButton(
            label = "Add catalog",
            icon = Icons.Filled.Add,
            onClick = onAdd,
            modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp)
        )
    }
}

@Composable
private fun CatalogRow(catalog: Catalog, onOpen: (Catalog) -> Unit, onEdit: ((Catalog) -> Unit)?, onRemove: ((Catalog) -> Unit)?) {
    EinkCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable { onOpen(catalog) }.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(catalog.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(catalog.note ?: catalog.url, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                if (catalog.username != null) Text("Signs in as ${catalog.username}", style = MaterialTheme.typography.bodySmall)
            }
            if (onEdit != null) {
                EinkOutlinedButton("Edit", { onEdit(catalog) }, Modifier.semantics { contentDescription = "Edit ${catalog.title}" })
            }
            if (onRemove != null) {
                EinkOutlinedButton("Remove", { onRemove(catalog) }, Modifier.semantics { contentDescription = "Remove ${catalog.title}" })
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun CatalogBrowserView(
    browser: CatalogBrowser,
    downloads: CatalogDownloads,
    onShelfChanged: () -> Unit,
    modifier: Modifier
) {
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var shelf by remember { mutableStateOf(downloads.shelfTitles()) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val catalog = browser.catalog ?: return
    val page = browser.page
    val feed = page?.feed
    // A built-in search page opens with the search box ready.
    LaunchedEffect(page) { if (page?.url == null && feed?.entries?.isEmpty() == true && browser.canSearch) searching = true }

    val download: (CatalogEntry) -> Unit = { entry ->
        if (downloading == null) {
            downloading = entry.downloadHref
            message = null
            scope.launch {
                message = try {
                    val title = downloads.fetch(catalog, entry)
                    shelf = shelf + CatalogDownloads.titleKey(entry.title)
                    "Added $title to your shelf."
                } catch (e: java.io.IOException) {
                    e.message ?: "The download failed."
                } catch (e: IllegalArgumentException) {
                    e.message ?: "The download failed."
                } finally {
                    downloading = null
                }
                shelf = shelf + downloads.shelfTitles()
                onShelfChanged()
            }
        }
    }

    Column(
        modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EinkIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", { browser.back() })
            Column(Modifier.weight(1f)) {
                Text(feed?.title ?: catalog.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(catalog.title, style = MaterialTheme.typography.bodySmall)
            }
            if (browser.canSearch) EinkIconButton(Icons.Outlined.Search, "Search catalog", { searching = !searching })
        }
        if (searching) {
            CatalogSearchField(query, { query = it }) { scope.launch { browser.search(query) } }
        }
        val status = when {
            browser.loading -> "Loading…"
            browser.error != null -> browser.error
            else -> message
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (feed != null && feed.entries.isEmpty()) {
                Text(feed.hint ?: "Nothing here.", Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                    style = MaterialTheme.typography.bodyLarge)
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(feed?.entries.orEmpty()) { entry ->
                    EntryRow(entry, entryState(entry, downloading, shelf), { scope.launch { browser.open(entry) } }, download)
                    HorizontalDivider(color = Color.Black)
                }
                if (feed != null) item { PageButtons(feed, browser, scope) }
            }
        }
    }
}

@Composable
private fun CatalogSearchField(query: String, onQuery: (String) -> Unit, onSearch: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query, onValueChange = onQuery, singleLine = true,
            label = { Text("Title or author") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.weight(1f).semantics { contentDescription = "Search terms" },
            colors = einkFieldColors()
        )
        EinkPrimaryButton("Search", onSearch)
    }
}

@Composable
private fun PageButtons(feed: CatalogFeed, browser: CatalogBrowser, scope: kotlinx.coroutines.CoroutineScope) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (feed.truncated) Text("Showing the first $MAX_ENTRIES rows of this page.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (feed.previousHref != null) EinkOutlinedButton("Previous page", { scope.launch { browser.previous() } })
            if (feed.nextHref != null) EinkOutlinedButton("Next page", { scope.launch { browser.next() } })
        }
    }
}

/** What a book row's button shows. */
enum class EntryState { SECTION, READY, DOWNLOADING, BUSY, ON_SHELF, UNSUPPORTED }

internal fun entryState(entry: CatalogEntry, downloading: String?, shelf: Set<String>): EntryState = when {
    !entry.isBook && (entry.navHref != null || entry.page != null) -> EntryState.SECTION
    !entry.isBook -> EntryState.UNSUPPORTED
    downloading != null && downloading == entry.downloadHref -> EntryState.DOWNLOADING
    CatalogDownloads.titleKey(entry.title) in shelf -> EntryState.ON_SHELF
    downloading != null -> EntryState.BUSY
    else -> EntryState.READY
}

/** "EPUB · 1.2 MB", or just the format when the size is unknown. */
internal fun formatLabel(entry: CatalogEntry): String {
    val format = entry.format?.label ?: return ""
    val size = entry.size?.takeIf { it > 0 } ?: return format
    val mb = size / BYTES_PER_MB
    return if (mb >= 1) "$format · ${"%.1f".format(java.util.Locale.ROOT, mb)} MB"
    else "$format · ${(size / BYTES_PER_KB).toLong().coerceAtLeast(1)} KB"
}

private const val BYTES_PER_KB = 1024.0
private const val BYTES_PER_MB = 1024.0 * 1024.0

@Composable
private fun EntryRow(entry: CatalogEntry, state: EntryState, onOpen: () -> Unit, onDownload: (CatalogEntry) -> Unit) {
    val rowModifier = if (state == EntryState.SECTION) Modifier.clickable(onClick = onOpen) else Modifier
    Row(
        rowModifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (entry.author.isNotBlank()) Text(entry.author, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            if (entry.isBook) Text(formatLabel(entry), style = MaterialTheme.typography.bodySmall)
        }
        when (state) {
            EntryState.SECTION -> Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Open ${entry.title}")
            EntryState.READY -> EinkOutlinedButton("Download", { onDownload(entry) },
                Modifier.semantics { contentDescription = "Download ${entry.title}" })
            EntryState.DOWNLOADING -> Text("Downloading…", fontWeight = FontWeight.SemiBold)
            EntryState.ON_SHELF -> Text("On shelf", fontWeight = FontWeight.SemiBold)
            EntryState.BUSY, EntryState.UNSUPPORTED -> Unit
        }
    }
}

@Composable
internal fun einkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Color.Black, unfocusedBorderColor = Color.Black, cursorColor = Color.Black,
    focusedLabelColor = Color.Black
)
