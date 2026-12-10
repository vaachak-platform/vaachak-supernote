package org.vaachak.supernote.leisure.catalog

import android.content.Context
import android.util.Log
import kotlinx.coroutines.withContext
import org.vaachak.supernote.core.common.AppCoroutineConfig
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Downloads a catalog book and puts it on the right shelf: EPUBs on Books, CBZ and CBR on Comics.
 * The download goes to the cache first and is deleted once the shelf has its own copy.
 */
class CatalogDownloads(
    context: Context,
    private val vaultId: String,
    private val client: CatalogClient,
    private val readMetadata: suspend (epub: File, cover: File) -> Pair<String?, String?>
) {
    private val cache = File(context.applicationContext.cacheDir, "catalog-downloads")
    private val books = BookShelfStore(context)
    private val comics = ComicShelfStore(context)

    /** Lower-cased titles already on either shelf, to mark rows as "On shelf". */
    fun shelfTitles(): Set<String> = (books.list().map { it.title } + comics.list(vaultId).map { it.title })
        .map { titleKey(it) }.toSet()

    /** Downloads [entry] and returns the title it was shelved under. */
    suspend fun fetch(catalog: Catalog, entry: CatalogEntry): String {
        val href = entry.downloadHref
        val format = entry.format
        if (href == null || format == null) throw IOException("This row has no book Vaachak can download.")
        return withContext(AppCoroutineConfig.io) {
            val target = newTarget(format)
            try {
                client.download(catalog, href, target)
                if (format.comic) {
                    comics.importDownloaded(vaultId, target, entry.title, href).title
                } else {
                    books.importDownloaded(target, "${entry.title}.${format.extension}") { epub, cover ->
                        kotlinx.coroutines.runBlocking { readMetadata(epub, cover) }
                    }.title
                }
            } catch (e: IllegalStateException) {
                throw IOException(e.message ?: "The download could not be added to the shelf.", e)
            } finally {
                if (target.exists() && !target.delete()) Log.w(LOG_TAG, "Could not delete a finished download")
            }
        }
    }

    private fun newTarget(format: DownloadFormat): File {
        check(cache.isDirectory || cache.mkdirs()) { "Could not prepare the download folder." }
        return File.createTempFile("download-", ".${format.extension}", cache)
    }

    companion object {
        private const val LOG_TAG = "CatalogDownloads"

        fun titleKey(title: String): String = title.trim().lowercase(Locale.ROOT)
    }
}
