package org.vaachak.supernote.leisure.ui.books

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import org.vaachak.supernote.leisure.reader.EpubOpener

private const val IMPORT_FAILED = "The book could not be imported."

/** EPUB shelf: import from the Supernote's storage, open, remove. */
@Composable
fun BookShelfScreen(onOpen: (BookShelfStore.Book) -> Unit, refreshKey: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { BookShelfStore(context) }
    val opener = remember(context) { EpubOpener(context) }
    val scope = rememberCoroutineScope()
    var books by remember { mutableStateOf(BookShelfStore.ordered(store.list())) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refreshKey) { books = BookShelfStore.ordered(store.list()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; message = null
            try {
                val book = withContext(AppCoroutineConfig.io) {
                    store.importBook(uri) { epub, cover -> runBlocking { opener.metadata(epub, cover) } }
                }
                books = BookShelfStore.ordered(store.list())
                message = "Added ${book.title}"
            } catch (e: IOException) {
                message = e.message ?: IMPORT_FAILED
            } catch (e: IllegalStateException) {
                message = e.message ?: IMPORT_FAILED
            } catch (_: SecurityException) {
                message = "Vaachak was not allowed to read that file."
            }
            finally { busy = false }
        }
    }

    Column(modifier.fillMaxSize()) {
        message?.let {
            Text(it, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (books.isEmpty()) {
                Text("No books yet. Tap + to add an EPUB.", Modifier.align(Alignment.Center))
            } else {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val columns = (maxWidth.value / 150f).toInt().coerceIn(2, 6)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(books, key = { it.id }) { book ->
                            BookCard(book, store, onOpen = { if (!busy) onOpen(book) }, onRemove = {
                                scope.launch {
                                    withContext(AppCoroutineConfig.io) { store.remove(book.id) }
                                    books = BookShelfStore.ordered(store.list())
                                }
                            })
                        }
                    }
                }
            }
            Button(
                onClick = { picker.launch(arrayOf("application/epub+zip", "application/octet-stream")) },
                enabled = !busy,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).size(64.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                if (busy) Text("…") else Icon(Icons.Default.Add, contentDescription = "Add EPUB book")
            }
        }
        Text("Books: ${books.size}", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun BookCard(book: BookShelfStore.Book, store: BookShelfStore, onOpen: () -> Unit, onRemove: () -> Unit) {
    var cover by remember(book.id) { mutableStateOf<Bitmap?>(null) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(book.id) {
        cover = withContext(AppCoroutineConfig.io) {
            runCatching { store.coverFile(book).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.68f).border(1.dp, Color.Black).clickable(onClick = onOpen)
                .semantics { contentDescription = "Open ${book.title}" },
            contentAlignment = Alignment.Center
        ) {
            val image = cover
            if (image != null) {
                Image(image.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(book.title, Modifier.padding(10.dp), maxLines = 5, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(book.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelLarge)
                book.author?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall) }
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More options for ${book.title}")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Read") }, onClick = { menu = false; onOpen() })
                    DropdownMenuItem(text = { Text("Remove from shelf") }, onClick = { menu = false; onRemove() })
                }
            }
        }
        LinearProgressIndicator(
            progress = { book.progression.toFloat() },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = Color.Black, trackColor = Color(0xFFE0E0E0), drawStopIndicator = {}
        )
    }
}
