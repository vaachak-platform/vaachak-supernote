package org.vaachak.supernote.leisure.ui.books

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.vaachak.supernote.core.common.AppCoroutineConfig
import org.vaachak.supernote.core.model.ShelfSort
import org.vaachak.supernote.core.settings.AppSettings
import org.vaachak.supernote.core.ui.EinkChip
import org.vaachak.supernote.core.ui.EinkIconButton
import org.vaachak.supernote.core.ui.EinkPrimaryButton
import org.vaachak.supernote.core.ui.EinkProgress
import org.vaachak.supernote.leisure.reader.EpubOpener
import org.vaachak.supernote.leisure.ui.CoverTile
import org.vaachak.supernote.leisure.ui.loadBookCover

private const val IMPORT_FAILED = "The book could not be imported."
// Two large covers a row on the A5X (about 550 dp of shelf), three on wider screens.
private const val CARD_MIN_WIDTH = 240f

/** EPUB shelf: filter, search, sort, grid or list, import and remove. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BookShelfScreen(
    onOpen: (BookShelfStore.Book) -> Unit,
    refreshKey: Int,
    modifier: Modifier = Modifier,
    startWithSearch: Boolean = false,
    startWithAll: Boolean = false
) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { BookShelfStore(context) }
    val settings = remember(context) { AppSettings(context) }
    val opener = remember(context) { EpubOpener(context) }
    val scope = rememberCoroutineScope()
    var books by remember { mutableStateOf(store.list()) }
    var filter by remember { mutableStateOf(if (startWithAll) BookFilter.ALL else BookShelfFilter.defaultFilter(books)) }
    var searching by remember { mutableStateOf(startWithSearch) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(settings.shelfSort) }
    var asList by remember { mutableStateOf(settings.shelfAsList) }
    var sortMenu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refreshKey) { books = store.list() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; message = null
            try {
                val book = withContext(AppCoroutineConfig.io) {
                    store.importBook(uri) { epub, cover -> runBlocking { opener.metadata(epub, cover) } }
                }
                books = store.list()
                filter = BookFilter.ALL
                message = "Added ${book.title}"
            } catch (e: IOException) {
                message = e.message ?: IMPORT_FAILED
            } catch (e: IllegalStateException) {
                message = e.message ?: IMPORT_FAILED
            } catch (_: SecurityException) {
                message = "Vaachak was not allowed to read that file."
            } finally {
                busy = false
            }
        }
    }
    val remove: (BookShelfStore.Book) -> Unit = { book ->
        scope.launch {
            withContext(AppCoroutineConfig.io) { store.remove(book.id) }
            books = store.list()
        }
    }
    val visible = BookShelfFilter.apply(books, filter, query, sort)

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Books", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Text(
                        if (books.size == 1) "1 book on this Supernote" else "${books.size} books on this Supernote",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                EinkIconButton(Icons.Outlined.Search, "Search books", { searching = !searching; if (!searching) query = "" })
                Box {
                    EinkIconButton(Icons.AutoMirrored.Outlined.Sort, "Sort books", { sortMenu = true })
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        ShelfSort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text((if (option == sort) "✓ " else "") + option.label) },
                                onClick = { sort = option; settings.shelfSort = option; sortMenu = false }
                            )
                        }
                    }
                }
                EinkIconButton(
                    if (asList) Icons.Outlined.GridView else Icons.AutoMirrored.Outlined.List,
                    if (asList) "Show as grid" else "Show as list",
                    { asList = !asList; settings.shelfAsList = asList }
                )
            }
            if (searching) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text("Title or author") },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search title or author" },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Black, unfocusedBorderColor = Color.Black, cursorColor = Color.Black,
                        focusedLabelColor = Color.Black
                    )
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BookFilter.entries.forEach { option -> EinkChip(option.label, option == filter, { filter = option }) }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    books.isEmpty() -> EmptyText("No books yet. Tap Add EPUB to add one from the Document folder.")
                    visible.isEmpty() -> EmptyText(if (query.isBlank()) "No books here." else "No books match “$query”.")
                    asList -> BookList(visible, store, onOpen, remove)
                    else -> BookGrid(visible, store, onOpen, remove)
                }
            }
        }
        EinkPrimaryButton(
            label = if (busy) "Adding…" else "Add EPUB",
            icon = Icons.Filled.Add,
            enabled = !busy,
            onClick = { picker.launch(arrayOf("application/epub+zip", "application/octet-stream")) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp).semantics { contentDescription = "Add EPUB book" }
        )
    }
}

@Composable
private fun EmptyText(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun BookGrid(
    books: List<BookShelfStore.Book>,
    store: BookShelfStore,
    onOpen: (BookShelfStore.Book) -> Unit,
    onRemove: (BookShelfStore.Book) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = (maxWidth.value / CARD_MIN_WIDTH).toInt().coerceIn(2, 6)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            items(books, key = { it.id }) { book ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CoverTile(book.id, book.title, "Open ${book.title}", { loadBookCover(store, book) }, { onOpen(book) },
                        Modifier.fillMaxWidth())
                    BookCaption(book, onOpen, onRemove)
                }
            }
        }
    }
}

@Composable
private fun BookList(
    books: List<BookShelfStore.Book>,
    store: BookShelfStore,
    onOpen: (BookShelfStore.Book) -> Unit,
    onRemove: (BookShelfStore.Book) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
        items(books, key = { it.id }) { book ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(book) }.padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                CoverTile(book.id, book.title, "Open ${book.title}", { loadBookCover(store, book) }, { onOpen(book) },
                    Modifier.width(110.dp))
                Column(Modifier.weight(1f)) { BookCaption(book, onOpen, onRemove) }
            }
            HorizontalDivider(color = Color.Black)
        }
    }
}

@Composable
private fun BookCaption(book: BookShelfStore.Book, onOpen: (BookShelfStore.Book) -> Unit, onRemove: (BookShelfStore.Book) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(book.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleLarge)
                book.author?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge) }
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More options for ${book.title}")
                }
                DropdownMenu(
                    expanded = menu, onDismissRequest = { menu = false },
                    shape = RoundedCornerShape(12.dp), border = BorderStroke(2.dp, Color.Black)
                ) {
                    DropdownMenuItem(text = { Text("Read") }, onClick = { menu = false; onOpen(book) })
                    DropdownMenuItem(text = { Text("Remove from shelf") }, onClick = { menu = false; onRemove(book) })
                }
            }
        }
        EinkProgress(book.progression.toFloat())
        Text(BookShelfFilter.statusLabel(book), style = MaterialTheme.typography.bodyMedium)
    }
}
