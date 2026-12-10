package org.vaachak.supernote.leisure.ui.books

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.vaachak.supernote.leisure.ui.comics.ComicFileFingerprint
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale

/**
 * Local EPUB shelf. Each imported book is copied into app-private storage, named by its SHA-256,
 * so it keeps opening even if the original file on the Supernote is moved or renamed.
 * Shelf records live in one JSON array in SharedPreferences, like the comic shelf.
 */
class BookShelfStore(private val context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val prefs = context.applicationContext.getSharedPreferences("vaachak_books_v1", Context.MODE_PRIVATE)

    data class Book(
        val id: String,
        val title: String,
        val author: String?,
        val fileName: String,
        val locatorJson: String? = null,
        val progression: Double = 0.0,
        val lastOpenedAt: Long = 0L
    )

    fun list(): List<Book> = decode(prefs.getString(SHELF_ENTRY, null))

    fun file(book: Book): File = File(directory(), book.fileName).also {
        check(it.canonicalFile.parentFile == directory().canonicalFile) { "Book is outside private storage" }
    }

    fun coverFile(book: Book): File = File(directory(), "${book.id}.cover.png")

    /** Copy and fingerprint the EPUB; [readMetadata] returns title/author and writes the cover. */
    fun importBook(uri: Uri, readMetadata: (epub: File, cover: File) -> Pair<String?, String?>): Book =
        importFrom(displayName(resolver, uri), readMetadata) {
            resolver.openInputStream(uri) ?: throw IOException("Could not read the selected book")
        }

    /** Add an EPUB downloaded from a catalog. [file] is left in place; the shelf keeps its own copy. */
    fun importDownloaded(file: File, displayName: String, readMetadata: (epub: File, cover: File) -> Pair<String?, String?>): Book =
        importFrom(displayName, readMetadata) { file.inputStream() }

    @Synchronized
    private fun importFrom(
        displayName: String,
        readMetadata: (epub: File, cover: File) -> Pair<String?, String?>,
        open: () -> InputStream
    ): Book {
        check(displayName.lowercase(Locale.ROOT).endsWith(".epub")) { "Choose an .epub file" }
        val dir = directory().apply { mkdirs() }
        val staged = File.createTempFile("import-", ".part", dir)
        try {
            val hash = open().use { input ->
                staged.outputStream().use { output -> ComicFileFingerprint.calculate(input, output) }
            }
            check(isZip(staged)) { "File is not an EPUB" }
            val existing = list()
            val duplicate = existing.firstOrNull { it.id == hash }
            check(duplicate == null) { "'${duplicate?.title}' is already on your shelf" }
            val target = File(dir, "$hash.epub")
            check(staged.renameTo(target)) { "Could not save the book" }
            val (title, author) = runCatching { readMetadata(target, File(dir, "$hash.cover.png")) }
                .getOrDefault(null to null)
            val book = Book(
                id = hash,
                title = title?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TEXT)
                    ?: displayName.substringBeforeLast('.').ifBlank { "Untitled" },
                author = author?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TEXT),
                fileName = target.name
            )
            save(existing + book)
            return book
        } finally {
            deleteQuietly(staged)
        }
    }

    @Synchronized
    fun updateProgress(id: String, locatorJson: String, progression: Double) {
        save(list().map {
            if (it.id == id) it.copy(locatorJson = locatorJson, progression = progression.coerceIn(0.0, 1.0),
                lastOpenedAt = System.currentTimeMillis()) else it
        })
    }

    @Synchronized
    fun remove(id: String) {
        val current = list()
        val book = current.firstOrNull { it.id == id } ?: return
        save(current.filterNot { it.id == id })
        // The shelf entry is gone either way; a leftover private file is only wasted space.
        deleteQuietly(file(book))
        deleteQuietly(coverFile(book))
    }

    private fun directory(): File = File(context.applicationContext.noBackupFilesDir.canonicalFile, "books")

    private fun save(books: List<Book>) {
        if (!prefs.edit().putString(SHELF_ENTRY, encode(books)).commit()) throw IOException("Could not save the shelf")
    }

    companion object {
        private const val SHELF_ENTRY = "books"
        private const val MAX_TEXT = 200

        internal fun encode(books: List<Book>): String = JSONArray().apply {
            books.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id); put("title", b.title); put("fileName", b.fileName)
                    b.author?.let { put("author", it) }
                    b.locatorJson?.let { put("locator", it) }
                    put("progression", b.progression); put("lastOpenedAt", b.lastOpenedAt)
                })
            }
        }.toString()

        internal fun decode(json: String?): List<Book> {
            if (json.isNullOrBlank()) return emptyList()
            val array = JSONArray(json)
            return (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Book(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    author = o.optString("author").takeIf { it.isNotBlank() },
                    fileName = o.getString("fileName"),
                    locatorJson = o.optString("locator").takeIf { it.isNotBlank() },
                    progression = o.optDouble("progression", 0.0),
                    lastOpenedAt = o.optLong("lastOpenedAt", 0L)
                )
            }
        }

        /** Recently read first, then the rest in import order. */
        fun ordered(books: List<Book>): List<Book> =
            books.filter { it.lastOpenedAt > 0 }.sortedByDescending { it.lastOpenedAt } +
                books.filter { it.lastOpenedAt == 0L }
    }
}

private const val LOG_TAG = "BookShelfStore"
private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

private fun displayName(resolver: ContentResolver, uri: Uri): String {
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst() && !c.isNull(0)) return c.getString(0)
    }
    return uri.lastPathSegment.orEmpty()
}

private fun isZip(file: File): Boolean = file.inputStream().use { input ->
    val header = ByteArray(ZIP_MAGIC.size)
    input.read(header) == header.size && header.contentEquals(ZIP_MAGIC)
}

/** True when the file is gone afterwards. Failures are logged, never thrown. */
private fun deleteQuietly(file: File): Boolean {
    val gone = !file.exists() || file.delete()
    if (!gone) Log.w(LOG_TAG, "Could not delete a private book file")
    return gone
}
