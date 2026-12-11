package org.vaachak.supernote.leisure.ui.comics

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.platform.testTag
import org.vaachak.supernote.core.ui.EinkToolbarButton
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.vaachak.supernote.core.common.AppCoroutineConfig
import org.vaachak.supernote.core.eink.FlashController
import org.vaachak.supernote.core.eink.FullRefreshFlash
import org.vaachak.supernote.core.eink.RefreshPolicy
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vaachak.supernote.core.model.ComicPageFit
import org.vaachak.supernote.core.model.ComicPreferences
import org.vaachak.supernote.core.model.ComicReadingDirection
import org.vaachak.supernote.core.model.ComicReadingMode

/**
 * Comics shelf mirrors Books' navigation vocabulary: Schedule for reading,
 * Folder for the entire collection, and Search / Sort only for the folder view.
 * The EPUB Books screen and its behaviors are not modified.
 */
@Composable
fun ComicShelfScreen(
    vaultId: String,
    isEink: Boolean,
    onOpenComic: (String) -> Unit,
    modifier: Modifier = Modifier,
    startWithAll: Boolean = false
) = androidx.compose.runtime.key(vaultId) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { ComicShelfStore(context) }
    val scope = rememberCoroutineScope()
    var comics by remember(vaultId) { mutableStateOf(store.list(vaultId)) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val coverLoader: suspend (ComicShelfStore.Comic) -> Bitmap? = remember(store) {
        { comic ->
            withContext(AppCoroutineConfig.io) {
                val first = store.pageNames(comic).firstOrNull()
                if (first != null) decodeBoundedBitmap(store.readPage(comic, first), 420) else null
            }
        }
    }

    var relinkId by rememberSaveable { mutableStateOf<String?>(null) }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val target = relinkId
        relinkId = null
        if (uri != null && !busy) scope.launch {
            busy = true; message = null
            try {
                withContext(AppCoroutineConfig.io) { store.importImageFolder(vaultId, uri, target) }
                comics = store.list(vaultId)
                message = if (target == null) "Comic folder imported." else "Comic restored; reading progress retained."
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Exception) { message = "Image folder could not be imported or verified. Existing shelf retained." }
            finally { busy = false }
        }
    }

    // SAF filters by provider MIME, not by filename extension; the importer
    // additionally validates .cbz/.cbr and the archive's real signature.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) relinkId = null
        else if (!busy) scope.launch {
            busy = true
            message = null
            val target = relinkId
            relinkId = null
            try {
                val result = withContext(AppCoroutineConfig.io) {
                    if (target == null) store.importComic(vaultId, uri) else store.relinkArchive(vaultId, target, uri)
                }
                comics = store.list(vaultId)
                message = if (target == null) "Imported ${result.title} (${result.format}, ${result.pageCount} pages)" else "Comic restored; reading progress retained."
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Exception) { message = "Comic could not be opened or verified. Existing shelf retained." }
            finally { busy = false }
        }
    }

    ComicShelfContent(
        comics = comics, isEink = isEink, busy = busy, message = message, startWithAll = startWithAll,
        onImport = { relinkId = null; launcher.launch(ComicDocumentTypes.pickerMimeTypes.copyOf()) },
        onFolder = { relinkId = null; folderLauncher.launch(null) },
        onRelink = { comic ->
            if (!busy) {
                relinkId = comic.id
                if (comic.format == "FOLDER") folderLauncher.launch(null)
                else launcher.launch(ComicDocumentTypes.pickerMimeTypes.copyOf())
            }
        },
        onOpen = { if (!busy) onOpenComic(it) },
        onRemove = { id ->
            if (!busy) scope.launch {
                try {
                    withContext(AppCoroutineConfig.io) { store.remove(vaultId, id) }
                    comics = store.list(vaultId)
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (_: Exception) { message = "Comic removal could not be completed."; comics = store.list(vaultId) }
            }
        },
        loadCover = coverLoader,
        modifier = modifier
    )
}

/** Distinct navigation destination: the app's main tab bar is not part of this screen. */
@Composable
fun ComicReaderScreen(
    vaultId: String,
    comicId: String,
    preferences: ComicPreferences,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    refreshInterval: Int = 0
) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { ComicShelfStore(context) }
    val refreshPolicy = remember(refreshInterval) { RefreshPolicy(refreshInterval) }
    val flash = remember { FlashController() }
    val scope = rememberCoroutineScope()
    var latestWrite by remember(vaultId, comicId) { mutableStateOf<java.util.concurrent.Future<*>?>(null) }
    var leaving by remember(vaultId, comicId) { mutableStateOf(false) }
    fun reportWriteFailure() {
        android.widget.Toast.makeText(context, "Comic reading state could not be saved.", android.widget.Toast.LENGTH_SHORT).show()
    }
    fun finishReading() {
        if (leaving) return
        leaving = true
        val pending = latestWrite
        scope.launch {
            try { withContext(AppCoroutineConfig.io) { pending?.get() } }
            catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: java.util.concurrent.ExecutionException) { /* The worker already reported the failed write. */ }
            onBack()
        }
    }
    val comic = remember(vaultId, comicId) {
        store.list(vaultId).firstOrNull { it.id == comicId }
    }
    LaunchedEffect(vaultId, comicId) {
        if (comic != null) {
            withContext(AppCoroutineConfig.io) { store.markOpened(vaultId, comicId) }
        }
    }
    if (comic == null) {
        BackHandler(onBack = onBack)
        Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Text("This comic is no longer on your shelf")
            TextButton(onClick = onBack) { Text("Back to Comics") }
        }
        return
    }
    Box(modifier.fillMaxSize()) {
    ComicReader(
        comic = comic,
        pageNames = { store.pageNames(comic) },
        pageBytes = { page -> store.readPage(comic, page) },
        preferences = preferences,
        onViewOverride = { value ->
            if (!leaving) latestWrite = store.queueViewOverride(vaultId, comic.id, value, ::reportWriteFailure)
        },
        onBack = ::finishReading,
        onPageChange = { page ->
            if (!leaving) latestWrite = store.queuePage(vaultId, comic.id, page, ::reportWriteFailure)
            // Supernote: clear e-ink ghosting every few page turns with one black frame.
            if (refreshPolicy.onPageTurn()) flash.flash()
        },
        modifier = Modifier.fillMaxSize(),
        onRefresh = flash::flash
    )
    FullRefreshFlash(flash)
    }
}

/** Render-only view enables Compose tests without SAF, RAR decoder, or Hilt. */
@Composable
internal fun ComicShelfContent(
    comics: List<ComicShelfStore.Comic>,
    isEink: Boolean,
    busy: Boolean,
    message: String?,
    onImport: () -> Unit,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
    loadCover: (suspend (ComicShelfStore.Comic) -> Bitmap?)? = null,
    onFolder: (() -> Unit)? = null,
    onRelink: ((ComicShelfStore.Comic) -> Unit)? = null,
    startWithAll: Boolean = false
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(1) } // Books opens Folder by default.
    // Home's "All comics" always lands on the full shelf (tab 1), whatever tab was last used.
    LaunchedEffect(startWithAll) { if (startWithAll) selectedTab = 1 }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("Recent") }
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }

    BackHandler(enabled = isSearchActive) {
        isSearchActive = false
        query = ""
    }

    val readingComics = ComicShelfFiltering.recent(comics)
    val visible = ComicShelfFiltering.visible(comics, selectedTab, query, sort)
    val contentColor = if (isEink) Color.Black else MaterialTheme.colorScheme.onBackground

    Column(modifier.fillMaxSize()) {
        ComicShelfToolbar(
            selectedTab = selectedTab,
            query = query,
            isSearchActive = isSearchActive,
            sortMenu = sortMenu,
            contentColor = contentColor,
            onSelectTab = { tab ->
                selectedTab = tab
                if (tab == 0) { isSearchActive = false; query = "" }
            },
            onSearchChange = { isSearchActive = it; if (!it) query = "" },
            onQueryChange = { query = it },
            onSortMenuChange = { sortMenu = it },
            onSortChange = { sort = it; sortMenu = false }
        )
        HorizontalDivider(color = contentColor.copy(alpha = 0.1f))
        if (onFolder != null && selectedTab == 1) TextButton(onClick = onFolder, enabled = !busy) { Text("Import image folder") }
        if (message != null) {
            Text(message, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (visible.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (selectedTab == 0) "No recently read comics." else if (query.isNotBlank())
                        "No comics match your search." else "No comics yet. Tap + to add a comic.")
                }
            } else {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Three large covers a row on the A5X.
                    val minWidth = if (isEink) 170f else 105f
                    val columns = (maxWidth.value / minWidth).toInt().coerceIn(1, 8)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(visible, key = { it.id }) { comic ->
                            ComicCoverCard(comic, loadCover, onOpen, onRemove, onRelink)
                        }
                    }
                }
            }
            if (selectedTab == 1) {
                Button(
                    onClick = onImport, enabled = !busy,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .then(if (busy) Modifier.width(108.dp).height(56.dp) else Modifier.size(56.dp))
                        .semantics { contentDescription = "Import CBZ or CBR comic" }
                ) {
                    if (busy) Text("Importing…", style = MaterialTheme.typography.labelSmall)
                    else Icon(Icons.Default.Add, contentDescription = null)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (selectedTab == 0) "Recent Reading: ${readingComics.size}"
                 else "Total Comics: ${comics.size}",
                style = MaterialTheme.typography.labelSmall, color = contentColor.copy(alpha = 0.65f))
            Text("${visible.size}/${if (selectedTab == 0) readingComics.size else comics.size}",
                style = MaterialTheme.typography.labelSmall, color = contentColor.copy(alpha = 0.65f))
        }
    }
}

/** Books-style shelf actions are intentionally separate from the library grid's state machine. */
@Composable
private fun ComicShelfToolbar(
    selectedTab: Int,
    query: String,
    isSearchActive: Boolean,
    sortMenu: Boolean,
    contentColor: Color,
    onSelectTab: (Int) -> Unit,
    onSearchChange: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onSortMenuChange: (Boolean) -> Unit,
    onSortChange: (String) -> Unit
) {
    Row(
            modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { onSelectTab(0) },
                modifier = Modifier.semantics { contentDescription = "Recently read comics" }
            ) {
                Icon(if (selectedTab == 0) Icons.Filled.Schedule else Icons.Outlined.Schedule,
                    contentDescription = null, tint = contentColor)
            }
            IconButton(
                onClick = { onSelectTab(1) },
                modifier = Modifier.semantics { contentDescription = "All comics" }
            ) {
                Icon(if (selectedTab == 1) Icons.Filled.Folder else Icons.Outlined.Folder,
                    contentDescription = null, tint = contentColor)
            }
            Spacer(Modifier.weight(1f))
            if (selectedTab == 1) {
                if (isSearchActive) {
                    TextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text("Search comics") },
                        modifier = Modifier.weight(1f).height(50.dp),
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { onSearchChange(false) }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear comic search")
                            }
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent
                        )
                    )
                } else {
                    IconButton(
                        onClick = { onSearchChange(true) },
                        modifier = Modifier.semantics { contentDescription = "Search comics" }
                    ) { Icon(Icons.Default.Search, contentDescription = null, tint = contentColor) }
                    Box {
                        IconButton(
                            onClick = { onSortMenuChange(true) },
                            modifier = Modifier.semantics { contentDescription = "Sort comics" }
                        ) { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, tint = contentColor) }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { onSortMenuChange(false) }) {
                            listOf(
                                "Progress" to "Sort by Progress",
                                "Recent" to "Sort by Recent",
                                "Title" to "Sort by Title"
                            ).forEach { (key, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    onSortChange(key)
                                })
                            }
                        }
                    }
                }
            }
        }
}

@Composable
private fun ComicCoverCard(
    comic: ComicShelfStore.Comic,
    loadCover: (suspend (ComicShelfStore.Comic) -> Bitmap?)?,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRelink: ((ComicShelfStore.Comic) -> Unit)? = null
) {
    var bitmap by remember(comic.id) { mutableStateOf<Bitmap?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(comic.id, comic.uri, comic.format, loadCover) {
        if (loadCover != null) {
            bitmap = runCatching { loadCover(comic) }.getOrNull()
        }
    }
    val percent = if (comic.lastPage == 0) 0 else
        (100 * (comic.lastPage + 1) / comic.pageCount.coerceAtLeast(1)).coerceIn(0, 100)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.69f)
                .clip(RoundedCornerShape(9.dp)).clickable { onOpen(comic.id) }
                .semantics { contentDescription = "Open comic ${comic.title}" },
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(bitmap = bitmap!!.asImageBitmap(), contentDescription = "Cover for ${comic.title}",
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center) {
                    Text(comic.title.take(1).uppercase(), style = MaterialTheme.typography.headlineLarge)
                }
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
            ) {
                Text(comic.format, Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelMedium)
            }
            if (comic.lastPage > 0) {
                Surface(modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f)) {
                    Text("▶ Continue", Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
        Text(comic.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("$percent% · ${comic.lastPage + 1}/${comic.pageCount}",
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(32.dp)
                    .semantics { contentDescription = "More options for ${comic.title}" }) {
                    Icon(Icons.Default.MoreVert, contentDescription = null)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(text = { Text("Read / Continue") }, onClick = {
                        menuExpanded = false
                        onOpen(comic.id)
                    })
                    if (onRelink != null) DropdownMenuItem(text = { Text("Relink original media") }, onClick = {
                        menuExpanded = false
                        onRelink(comic)
                    })
                    DropdownMenuItem(text = { Text("Remove") }, onClick = {
                        menuExpanded = false
                        onRemove(comic.id)
                    })
                }
            }
        }
        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth().height(3.dp))
    }
}

/** The reader is an independent navigation destination, not another panel within the Comics tab. */
@Composable
private fun ComicImmersiveSystemBars() {
    val context = LocalContext.current
    val view = LocalView.current
    DisposableEffect(context, view) {
        val activity = context.findComicActivity()
        if (activity == null) {
            onDispose { }
        } else {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            val previousBehavior = controller.systemBarsBehavior
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = previousBehavior
            }
        }
    }
}

private tailrec fun Context.findComicActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findComicActivity()
    else -> null
}

/**
 * Comic pages occupy the whole navigation destination. The phone's status/navigation bars
 * are temporarily hidden; center tap toggles compact overlay controls and Android Back always exits.
 * Fit Page retains the entire artwork; Fill Screen is optional because it necessarily crops.
 */
@Composable
internal fun ComicReader(
    comic: ComicShelfStore.Comic,
    pageNames: () -> List<String>,
    pageBytes: (String) -> ByteArray,
    preferences: ComicPreferences,
    onBack: () -> Unit,
    onPageChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onViewOverride: ((ComicViewOverride?) -> Unit)? = null,
    onRefresh: () -> Unit = {}
) {
    var pages by remember(comic.id) { mutableStateOf<List<String>>(emptyList()) }
    var index by rememberSaveable(comic.id) { mutableIntStateOf(comic.lastPage) }
    var bitmap by remember(comic.id) { mutableStateOf<Bitmap?>(null) }
    var message by remember(comic.id) { mutableStateOf<String?>(null) }
    var chromeVisible by rememberSaveable(comic.id) { mutableStateOf(false) }
    val defaults = ComicViewOverride.from(preferences)
    val initial = comic.viewOverride ?: defaults
    var viewMode by rememberSaveable(comic.id) { mutableStateOf(initial.mode.name) }
    var fitMode by rememberSaveable(comic.id) { mutableStateOf(initial.fit.name) }
    val mode = ComicViewMode.valueOf(viewMode)
    val rtl = mode == ComicViewMode.PAGED_RTL
    val vertical = mode == ComicViewMode.CONTINUOUS_VERTICAL || mode == ComicViewMode.WEBTOON
    fun selectView(next: ComicViewMode, nextFit: ComicZoomFit) {
        viewMode = next.name
        fitMode = nextFit.name
        onViewOverride?.invoke(ComicViewOverride(next, nextFit))
    }
    val fit = ComicZoomFit.valueOf(fitMode)
    ComicImmersiveSystemBars()
    BackHandler(onBack = onBack)

    LaunchedEffect(comic.id) {
        val result = runCatching { withContext(AppCoroutineConfig.io) { pageNames() } }
        result.onSuccess { loaded ->
            if (loaded.isEmpty()) {
                message = "No supported comic images were found"
            } else {
                index = index.coerceIn(0, loaded.lastIndex)
                pages = loaded.toList()
            }
        }.onFailure { message = it.message ?: "Comic cannot be opened; please import again" }
    }
    LaunchedEffect(comic.id, index, pages, vertical) {
        if (pages.isNotEmpty() && !vertical) {
            bitmap = null
            message = null
            val page = pages[index.coerceIn(0, pages.lastIndex)]
            val result = runCatching {
                withContext(AppCoroutineConfig.io) { decodeBoundedBitmap(pageBytes(page), 2048) }
            }
            result.onSuccess { bitmap = it }
                .onFailure { message = it.message ?: "Comic page could not be decoded" }
        }
    }

    fun jump(target: Int) {
        if (pages.isEmpty()) return
        val next = target.coerceIn(0, pages.lastIndex)
        if (next != index) {
            index = next
            chromeVisible = false
            onPageChange(next)
        }
    }
    fun advance(delta: Int) = jump(index + delta)

    // Capture the page list in composition, rather than reading mutable
    // state later from the lazy item provider during measurement.
    val loadedPages = pages

    Box(modifier.fillMaxSize().background(Color.White)) {
        if (loadedPages.isEmpty()) {
            Box(
                Modifier.fillMaxSize().clickable {
                    chromeVisible = !chromeVisible
                },
                contentAlignment = Alignment.Center
            ) {
                Text(message ?: "Opening page…", color = Color.Black)
            }
        } else if (vertical) {
            key(comic.id, loadedPages) {
                val scroll = rememberLazyListState(
                    initialFirstVisibleItemIndex =
                        index.coerceIn(loadedPages.indices)
                )

                // The initial list position is supplied at creation.
                // Do not force a scroll while the provider is being mounted.
                LaunchedEffect(scroll, loadedPages) {
                    snapshotFlow {
                        if (scroll.layoutInfo.visibleItemsInfo.isEmpty()) {
                            null
                        } else {
                            scroll.firstVisibleItemIndex
                        }
                    }.distinctUntilChanged().collect { page ->
                        if (page != null &&
                            page in loadedPages.indices &&
                            page != index
                        ) {
                            index = page
                            onPageChange(page)
                        }
                    }
                }

                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val viewportHeight = maxHeight

                    LazyColumn(
                        state = scroll,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(loadedPages) { pageIndex, name ->
                            // Keep the last page independently reachable.
                            // The container grows for tall images but never
                            // stretches a short image to fill the viewport.
                            val pageModifier =
                                if (pageIndex == loadedPages.lastIndex) {
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = viewportHeight)
                                } else {
                                    Modifier.fillMaxWidth()
                                }

                            Box(
                                modifier = pageModifier,
                                contentAlignment = Alignment.TopCenter
                            ) {
                                VerticalComicPage(
                                    comic.id, pageBytes, name, pageIndex,
                                    onToggleChrome = {
                                        chromeVisible = !chromeVisible
                                    },
                                    loadingHeight = viewportHeight,
                                    webtoon = mode == ComicViewMode.WEBTOON
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val image = bitmap
            if (image != null) {
                ZoomableComicPage(
                    bitmap = image,
                    pageId = "${comic.id}:$index",
                    fit = fit,
                    tapToTurn = preferences.tapToTurn,
                    rtl = rtl,
                    verticalPager = mode == ComicViewMode.VERTICAL_PAGER,
                    onPrevious = { advance(-1) },
                    onNext = { advance(1) },
                    onToggleChrome = { chromeVisible = !chromeVisible },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize().clickable { chromeVisible = !chromeVisible },
                    contentAlignment = Alignment.Center) {
                    Text(message ?: "Opening page…", color = Color.Black)
                }
            }
        }

        if (chromeVisible) {
            ComicReaderChrome(
                comic = comic,
                index = index,
                pageCount = pages.size,
                mode = mode,
                fit = fit,
                actions = ComicChromeActions(
                    onBack = onBack,
                    onSelect = ::selectView,
                    onReset = { viewMode = defaults.mode.name; fitMode = defaults.fit.name; onViewOverride?.invoke(null) },
                    onJump = { jump(it) },
                    onRefresh = onRefresh
                ),
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Layout choices in the comic reader, in menu order. */
internal val COMIC_LAYOUTS = listOf(
    ComicViewMode.PAGED_LTR to "Single page",
    ComicViewMode.VERTICAL_PAGER to "Vertical pager",
    ComicViewMode.CONTINUOUS_VERTICAL to "Continuous scroll",
    ComicViewMode.WEBTOON to "Webtoon"
)

internal val COMIC_FITS = listOf(
    ComicZoomFit.PAGE to "Fit page",
    ComicZoomFit.WIDTH to "Fit width",
    ComicZoomFit.FILL to "Fill screen"
)

/** Both paged directions are the "Single page" layout; direction is chosen separately. */
internal fun sameLayout(choice: ComicViewMode, mode: ComicViewMode): Boolean =
    choice == mode || (mode == ComicViewMode.PAGED_RTL && choice == ComicViewMode.PAGED_LTR)

internal fun comicLayoutLabel(mode: ComicViewMode): String? = COMIC_LAYOUTS.firstOrNull { sameLayout(it.first, mode) }?.second

/** What the comic reader controls can change. */
internal class ComicChromeActions(
    val onBack: () -> Unit,
    val onSelect: (ComicViewMode, ComicZoomFit) -> Unit,
    val onReset: () -> Unit,
    val onJump: (Int) -> Unit,
    val onRefresh: () -> Unit
)

/** Immersive overlay chrome; pages and gestures stay in the separate reader canvas. */
@Composable
internal fun ComicReaderChrome(
    comic: ComicShelfStore.Comic,
    index: Int,
    pageCount: Int,
    mode: ComicViewMode,
    fit: ComicZoomFit,
    actions: ComicChromeActions,
    modifier: Modifier = Modifier
) {
    val vertical = mode == ComicViewMode.CONTINUOUS_VERTICAL || mode == ComicViewMode.WEBTOON
    Box(modifier) {
        Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = Color.White) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = actions.onBack, modifier = Modifier.semantics { contentDescription = "Back to comics" }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = Color.Black)
                        Text("Comics", color = Color.Black, fontWeight = FontWeight.SemiBold)
                    }
                    Text(comic.title, Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Text(if (pageCount == 0) "Loading…" else "Page ${index + 1} of $pageCount",
                        Modifier.padding(end = 12.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(thickness = 2.dp, color = Color.Black)
            }
        }
        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), color = Color.White) {
            Column {
                HorizontalDivider(thickness = 2.dp, color = Color.Black)
                if (!vertical && pageCount > 0) ComicPageStrip(index, pageCount, actions.onJump)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    ComicChoiceButton(Icons.Outlined.ViewAgenda, "Layout", comicLayoutLabel(mode), Modifier.weight(1f)) { close ->
                        COMIC_LAYOUTS.forEach { (value, label) ->
                            ChoiceItem(label, sameLayout(value, mode)) { close(); actions.onSelect(value, fit) }
                        }
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Reset to my defaults") }, onClick = { close(); actions.onReset() })
                    }
                    ComicChoiceButton(Icons.Outlined.SwapHoriz, "Direction",
                        if (mode == ComicViewMode.PAGED_RTL) "Right to left" else "Left to right", Modifier.weight(1f)) { close ->
                        ChoiceItem("Left to right", mode == ComicViewMode.PAGED_LTR) {
                            close(); actions.onSelect(ComicViewMode.PAGED_LTR, fit)
                        }
                        ChoiceItem("Right to left (manga)", mode == ComicViewMode.PAGED_RTL) {
                            close(); actions.onSelect(ComicViewMode.PAGED_RTL, fit)
                        }
                    }
                    val fitLabel = COMIC_FITS.firstOrNull { it.first == fit }?.second
                    ComicChoiceButton(Icons.Outlined.FitScreen, "Fit", fitLabel, Modifier.weight(1f)) { close ->
                        COMIC_FITS.forEach { (value, label) -> ChoiceItem(label, value == fit) { close(); actions.onSelect(mode, value) } }
                    }
                    EinkToolbarButton(Icons.Outlined.Refresh, "Refresh", actions.onRefresh, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ChoiceItem(label: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
        onClick = onClick,
        leadingIcon = { if (selected) Icon(Icons.Filled.Check, contentDescription = "Selected") },
        modifier = Modifier.testTag("choice:$label")
    )
}

@Composable
private fun ComicChoiceButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    detail: String?,
    modifier: Modifier,
    items: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        EinkToolbarButton(icon, label, { open = true }, Modifier.fillMaxWidth(), detail)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { items { open = false } }
    }
}

/** Numbered pages; the current one is black. Tapping a number jumps there. */
@Composable
private fun ComicPageStrip(index: Int, pageCount: Int, onJump: (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (index - 3).coerceAtLeast(0))
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(pageCount) { page ->
            val current = page == index
            Surface(
                onClick = { onJump(page) },
                shape = RoundedCornerShape(6.dp),
                color = if (current) Color.Black else Color.White,
                contentColor = if (current) Color.White else Color.Black,
                border = BorderStroke(1.5.dp, Color.Black),
                modifier = Modifier.size(width = 48.dp, height = 64.dp).semantics {
                    contentDescription = "Go to page ${page + 1}"
                    selected = current
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("${page + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Shared pinch/drag/double-tap behavior for paged and vertical comic images.
 * Fits do not distort pixel aspect ratio. Panning is clamped so the page never drifts away.
 * While zoomed, taps reveal controls instead of unexpectedly advancing pages.
 */
@Composable
internal fun ZoomableComicPage(
    bitmap: Bitmap,
    pageId: String,
    fit: ComicZoomFit,
    tapToTurn: Boolean,
    rtl: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleChrome: () -> Unit,
    modifier: Modifier = Modifier,
    verticalPager: Boolean = false
) {
    var zoom by remember(pageId, fit) { mutableFloatStateOf(1f) }
    var pan by remember(pageId, fit) { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(modifier.clipToBounds()) {
        val viewportWidth = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewportHeight = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val geometry = ComicZoomMath.geometry(bitmap.width, bitmap.height,
            viewportWidth, viewportHeight, fit, zoom)
        val gestureState = rememberTransformableState { zoomChange, panChange, _ ->
            val nextZoom = (zoom * zoomChange).coerceIn(1f, ComicZoomMath.MAX_ZOOM)
            val bounds = ComicZoomMath.geometry(bitmap.width, bitmap.height,
                viewportWidth, viewportHeight, fit, nextZoom)
            zoom = nextZoom
            pan = Offset(
                (pan.x + panChange.x).coerceIn(-bounds.maxPanX, bounds.maxPanX),
                (pan.y + panChange.y).coerceIn(-bounds.maxPanY, bounds.maxPanY)
            )
        }
        Box(
            modifier = Modifier.fillMaxSize()
                .transformable(state = gestureState,
                    canPan = { zoom > 1.001f || geometry.maxPanX > 0f || geometry.maxPanY > 0f })
                .then(if (verticalPager && zoom <= 1.001f && geometry.maxPanY == 0f) {
                    Modifier.pointerInput(pageId) {
                        var distance = 0f
                        detectVerticalDragGestures(onDragStart = { distance = 0f }, onDragEnd = {
                            if (distance < -48.dp.toPx()) onNext()
                            else if (distance > 48.dp.toPx()) onPrevious()
                        }) { change, amount -> change.consume(); distance += amount }
                    }
                } else Modifier)

                .pointerInput(pageId, tapToTurn, rtl, fit, verticalPager) {
                    detectTapGestures(
                        onDoubleTap = { point ->
                            if (zoom > 1.01f) {
                                zoom = 1f
                                pan = Offset.Zero
                            } else {
                                val target = 2.5f
                                val bounds = ComicZoomMath.geometry(bitmap.width, bitmap.height,
                                    viewportWidth, viewportHeight, fit, target)
                                zoom = target
                                pan = Offset(
                                    ((viewportWidth / 2f - point.x) * (target - 1f))
                                        .coerceIn(-bounds.maxPanX, bounds.maxPanX),
                                    ((viewportHeight / 2f - point.y) * (target - 1f))
                                        .coerceIn(-bounds.maxPanY, bounds.maxPanY)
                                )
                            }
                        },
                        onTap = { point ->
                            if (zoom > 1.01f || !tapToTurn) {
                                onToggleChrome()
                            } else {
                                val third = (if (verticalPager) viewportHeight else viewportWidth) / 3f
                                val coordinate = if (verticalPager) point.y else point.x
                                when {
                                    coordinate < third -> if (rtl) onNext() else onPrevious()
                                    coordinate > third * 2 -> if (rtl) onPrevious() else onNext()
                                    else -> onToggleChrome()
                                }
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Comic page image; pinch to zoom, double tap to magnify",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = geometry.scale
                    scaleY = geometry.scale
                    translationX = pan.x
                    translationY = pan.y
                }
            )
        }
    }
}

@Composable
private fun VerticalComicPage(
    comicId: String,
    pageBytes: (String) -> ByteArray,
    name: String,
    index: Int,
    onToggleChrome: () -> Unit,
    loadingHeight: Dp,
    webtoon: Boolean = false
) {
    var bitmap by remember(comicId, name) { mutableStateOf<Bitmap?>(null) }
    var error by remember(comicId, name) { mutableStateOf<String?>(null) }
    LaunchedEffect(comicId, name) {
        runCatching {
            withContext(AppCoroutineConfig.io) { decodeBoundedBitmap(pageBytes(name), 2048) }
        }.onSuccess { bitmap = it }
            .onFailure { error = it.message ?: "Page unavailable" }
    }
    val image = bitmap
    if (image != null && webtoon) {
        Image(bitmap = image.asImageBitmap(), contentDescription = "Webtoon page ${index + 1}",
            contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth()
                .aspectRatio(image.width.toFloat() / image.height.coerceAtLeast(1)).clickable(onClick = onToggleChrome))
    } else if (image != null) {
        ZoomableComicPage(
            bitmap = image, pageId = "${comicId}:$index", fit = ComicZoomFit.PAGE,
            tapToTurn = false, rtl = false, onPrevious = {}, onNext = {},
            onToggleChrome = onToggleChrome,
            modifier = Modifier.fillMaxWidth().aspectRatio(
                image.width.toFloat() / image.height.coerceAtLeast(1))
        )
    } else {
        Box(
            Modifier.fillMaxWidth()
                .height(loadingHeight.coerceAtLeast(300.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(error ?: "Loading page ${index + 1}…", color = Color.Black)
        }
    }
}

/** Validate image dimensions before allocating a sampled bitmap. */
internal fun decodeBoundedBitmap(data: ByteArray, maxDimension: Int): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0 || width > 20_000 || height > 20_000) {
        throw SafeCbzArchive.UnsafeArchive("Comic image dimensions are invalid")
    }
    var sample = 1
    while (width / sample > maxDimension || height / sample > maxDimension ||
        width.toLong() * height / (sample.toLong() * sample) > 5_000_000L
    ) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    return BitmapFactory.decodeByteArray(data, 0, data.size, opts)
        ?: throw SafeCbzArchive.UnsafeArchive("Comic image cannot be decoded")
}
