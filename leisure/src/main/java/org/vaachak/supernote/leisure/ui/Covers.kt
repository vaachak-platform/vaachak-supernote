package org.vaachak.supernote.leisure.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withContext
import org.vaachak.supernote.core.common.AppCoroutineConfig
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore
import org.vaachak.supernote.leisure.ui.comics.decodeBoundedBitmap

private const val COVER_PIXELS = 420
const val COVER_RATIO = 0.7f

/** A cover with a black outline. Until [load] returns a picture (or if it fails) the title is shown. */
@Composable
fun CoverTile(
    key: String,
    title: String,
    description: String,
    load: suspend () -> Bitmap?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var image by remember(key) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(key) { image = runCatching { load() }.getOrNull() }
    Box(
        modifier.aspectRatio(COVER_RATIO).border(2.dp, Color.Black).background(Color.White)
            .clickable(onClick = onClick).semantics { contentDescription = description }
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
        } else {
            Text(
                title, Modifier.padding(10.dp), maxLines = 5, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
            )
        }
    }
}

suspend fun loadBookCover(store: BookShelfStore, book: BookShelfStore.Book): Bitmap? =
    withContext(AppCoroutineConfig.io) {
        store.coverFile(book).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    }

suspend fun loadComicCover(store: ComicShelfStore, comic: ComicShelfStore.Comic): Bitmap? =
    withContext(AppCoroutineConfig.io) {
        store.pageNames(comic).firstOrNull()?.let { decodeBoundedBitmap(store.readPage(comic, it), COVER_PIXELS) }
    }
