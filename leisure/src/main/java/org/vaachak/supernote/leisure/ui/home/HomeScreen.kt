package org.vaachak.supernote.leisure.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.vaachak.supernote.core.ui.EinkCard
import org.vaachak.supernote.core.ui.EinkIconButton
import org.vaachak.supernote.core.ui.EinkOutlinedButton
import org.vaachak.supernote.core.ui.EinkPrimaryButton
import org.vaachak.supernote.core.ui.EinkProgress
import org.vaachak.supernote.core.ui.EinkSectionTitle
import org.vaachak.supernote.leisure.ui.CoverTile
import org.vaachak.supernote.leisure.ui.Section
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicShelfFiltering
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore
import org.vaachak.supernote.leisure.ui.loadBookCover
import org.vaachak.supernote.leisure.ui.loadComicCover

private const val RECENT_COUNT = 4

/** Start screen: resume the last book or comic, then the most recent of each. */
@Composable
fun HomeScreen(
    vaultId: String,
    refreshKey: Int,
    onOpenBook: (BookShelfStore.Book) -> Unit,
    onOpenComic: (String) -> Unit,
    onGo: (Section) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext
    val books = remember(context) { BookShelfStore(context) }
    val comics = remember(context) { ComicShelfStore(context) }
    var bookList by remember { mutableStateOf(books.list()) }
    var comicList by remember { mutableStateOf(comics.list(vaultId)) }
    LaunchedEffect(refreshKey) {
        bookList = books.list()
        comicList = comics.list(vaultId)
    }
    val resume = ContinueReading.pick(bookList, comicList)
    val recentBooks = BookShelfStore.ordered(bookList).take(RECENT_COUNT)
    val recentComics = (ComicShelfFiltering.recent(comicList) + comicList).distinctBy { it.id }.take(RECENT_COUNT)

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Home", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            EinkIconButton(Icons.Outlined.Search, "Search books", onSearch)
        }
        if (bookList.isEmpty() && comicList.isEmpty()) {
            EmptyHome(onGo)
            return@Column
        }
        resume?.let { item -> ResumeCard(item, books, comics, onOpenBook, onOpenComic) }
        if (recentBooks.isNotEmpty()) {
            ShelfRow("Recent books", "All books", { onGo(Section.BOOKS) }) {
                recentBooks.forEach { book ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CoverTile(
                            key = book.id, title = book.title, description = "Open ${book.title}",
                            load = { loadBookCover(books, book) }, onClick = { onOpenBook(book) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        CoverCaption(book.title, book.author)
                    }
                }
                repeat(RECENT_COUNT - recentBooks.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (recentComics.isNotEmpty()) {
            ShelfRow("Recent comics", "All comics", { onGo(Section.COMICS) }) {
                recentComics.forEach { comic ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CoverTile(
                            key = comic.id, title = comic.title, description = "Open comic ${comic.title}",
                            load = { loadComicCover(comics, comic) }, onClick = { onOpenComic(comic.id) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        CoverCaption(comic.title, "${comic.lastPage + 1} / ${comic.pageCount} pages")
                    }
                }
                repeat(RECENT_COUNT - recentComics.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ResumeCard(
    item: ContinueItem,
    books: BookShelfStore,
    comics: ComicShelfStore,
    onOpenBook: (BookShelfStore.Book) -> Unit,
    onOpenComic: (String) -> Unit
) {
    val title: String
    val subtitle: String?
    val open: () -> Unit
    val load: suspend () -> android.graphics.Bitmap?
    when (item) {
        is ContinueItem.Book -> {
            title = item.book.title; subtitle = item.book.author
            open = { onOpenBook(item.book) }; load = { loadBookCover(books, item.book) }
        }
        is ContinueItem.Comic -> {
            title = item.comic.title; subtitle = "Comic"
            open = { onOpenComic(item.comic.id) }; load = { loadComicCover(comics, item.comic) }
        }
    }
    EinkCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            CoverTile(resumeId(title), title = title, description = "Cover of $title", load = load,
                onClick = open, modifier = Modifier.width(150.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EinkSectionTitle("Continue reading")
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Text(ContinueReading.progressLabel(item), style = MaterialTheme.typography.bodyMedium)
                EinkProgress(ContinueReading.progressFraction(item))
                EinkPrimaryButton("Continue", open, Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun ShelfRow(
    title: String,
    allLabel: String,
    onAll: () -> Unit,
    covers: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextButton(onClick = onAll) { Text("$allLabel ›", fontWeight = FontWeight.SemiBold) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), content = covers)
    }
}

/** Title (two lines) and author or progress under a Home shelf cover. */
@Composable
private fun CoverCaption(title: String, detail: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        detail?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EmptyHome(onGo: (Section) -> Unit) {
    EinkCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Your library is empty", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Copy EPUB books or CBZ/CBR comics to the Supernote's Document folder, then add them here.",
                style = MaterialTheme.typography.bodyLarge
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EinkPrimaryButton("Add books", { onGo(Section.BOOKS) })
                EinkOutlinedButton("Add comics", { onGo(Section.COMICS) })
            }
        }
    }
}

private fun resumeId(title: String) = "resume-$title"
