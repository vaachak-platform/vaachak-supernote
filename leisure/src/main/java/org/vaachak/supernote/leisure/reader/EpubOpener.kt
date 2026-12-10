package org.vaachak.supernote.leisure.reader

import android.content.Context
import android.graphics.Bitmap
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.cover
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

/** Opens local EPUB files with Readium. No network: the HTTP client is only required by the API. */
class EpubOpener(context: Context) {
    private val httpClient = DefaultHttpClient()
    private val assetRetriever = AssetRetriever(context.applicationContext.contentResolver, httpClient)
    private val opener = PublicationOpener(
        publicationParser = DefaultPublicationParser(context.applicationContext, httpClient, assetRetriever, null)
    )

    suspend fun open(file: File): Publication? {
        val asset = assetRetriever.retrieve(file).getOrNull() ?: return null
        return opener.open(asset, allowUserInteraction = false).getOrNull()
    }

    /** Title, author and a small cover, read once at import time. */
    suspend fun metadata(file: File, coverTarget: File): Pair<String?, String?> {
        val publication = open(file) ?: return null to null
        try {
            runCatching {
                publication.cover()?.let { cover ->
                    val scaled = scale(cover, COVER_HEIGHT)
                    coverTarget.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
                }
            }
            return publication.metadata.title to publication.metadata.authors.firstOrNull()?.name
        } finally {
            publication.close()
        }
    }

    private companion object {
        const val COVER_HEIGHT = 420
        const val PNG_QUALITY = 100
    }

    private fun scale(bitmap: Bitmap, maxHeight: Int): Bitmap {
        if (bitmap.height <= maxHeight) return bitmap
        val width = (bitmap.width * maxHeight.toFloat() / bitmap.height).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, maxHeight, true)
    }
}

/** Hands an opened publication to [EpubReaderActivity]; Readium publications cannot be parcelled. */
object ReaderSession {
    @Volatile var bookId: String? = null
        private set
    @Volatile var publication: Publication? = null
        private set

    fun start(bookId: String, publication: Publication) {
        close()
        this.bookId = bookId
        this.publication = publication
    }

    fun close() {
        publication?.close()
        publication = null
        bookId = null
    }
}
