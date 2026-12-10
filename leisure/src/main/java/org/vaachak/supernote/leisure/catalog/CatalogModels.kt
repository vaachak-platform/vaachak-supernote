package org.vaachak.supernote.leisure.catalog

/** Book files Vaachak can download from a catalog, and where each one goes. */
enum class DownloadFormat(val extension: String, val label: String, val comic: Boolean) {
    EPUB("epub", "EPUB", comic = false),
    CBZ("cbz", "CBZ", comic = true),
    CBR("cbr", "CBR", comic = true);

    companion object {
        /** The format for a link's media type, ignoring parameters such as `;profile=...`. */
        fun of(mediaType: String): DownloadFormat? = when (mediaType.substringBefore(';').trim().lowercase()) {
            "application/epub+zip" -> EPUB
            "application/vnd.comicbook+zip", "application/x-cbz" -> CBZ
            "application/vnd.comicbook-rar", "application/x-cbr" -> CBR
            else -> null
        }
    }
}

/** One row of a catalog page: a section to open, or a book to download (or both). */
data class CatalogEntry(
    val title: String,
    val author: String = "",
    val id: String = "",
    val navHref: String? = null,
    val downloadHref: String? = null,
    val format: DownloadFormat? = null,
    val size: Long? = null,
    /** A page built into the app (such as a search page), opened without the network. */
    val page: CatalogFeed? = null
) {
    val isBook: Boolean get() = format != null && downloadHref != null
}

/** One catalog page, keeping only what the screen shows. */
data class CatalogFeed(
    val title: String,
    val entries: List<CatalogEntry>,
    val nextHref: String? = null,
    val previousHref: String? = null,
    /** A search URL with `{searchTerms}` in it ... */
    val searchTemplate: String? = null,
    /** ... or an OpenSearch description to read the template from. */
    val searchDescription: String? = null,
    /** The page had more rows than Vaachak keeps. */
    val truncated: Boolean = false,
    /** What an empty page says instead of "Nothing here." */
    val hint: String? = null
)

/**
 * A catalog on the Catalog screen. Built-in catalogs can start from a short menu instead of a
 * feed, and cannot be removed. Only [username] is kept here; the password is stored encrypted.
 */
data class Catalog(
    val id: String,
    val title: String,
    val url: String,
    val username: String? = null,
    val builtIn: Boolean = false,
    val menu: List<CatalogEntry> = emptyList(),
    val searchTemplate: String? = null,
    val note: String? = null
)
