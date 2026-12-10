package org.vaachak.supernote.leisure.catalog

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/*
 * How a catalog page is read, shared by OPDS 1 (Atom) and OPDS 2 (JSON). The rules are the
 * ones Vaachak OS uses on the Xteink X4: only free downloads are offered, the most readable
 * file wins when a book has several, and navigation links that only move around the page
 * (self, up, search, next...) are not rows.
 */

internal const val MAX_ENTRIES = 100
private const val MAX_TITLE = 300
private const val MAX_AUTHOR = 160
private const val NO_IMAGES_BONUS = 2
private const val ADVANCED_PENALTY = 5
private const val KEPUB_PENALTY = 6
private const val EPUB_SCORE = 10
private const val COMIC_SCORE = 9
private const val SECTION_SCORE = 5
private const val GROUP_SCORE = 4
private const val RELATED_SCORE = 2

/** One link as both formats describe it, with [href] already made absolute. */
internal data class OpdsLink(
    val rel: String = "",
    val href: String = "",
    val type: String = "",
    val title: String = "",
    val length: Long? = null,
    val templated: Boolean = false
)

internal fun isFeedType(type: String): Boolean =
    type.contains("atom+xml") || type.contains("opds+json") || type.contains("opds-catalog")

/** Paid, borrowed or sample links need an account; they are not offered. */
internal fun isFreeAcquisition(rel: String): Boolean {
    if (rel == "enclosure") return true
    if (!rel.contains("opds-spec.org/acquisition")) return false
    return listOf("buy", "borrow", "subscribe", "sample", "preview").none { rel.contains(it) }
}

/** Higher is better. Gutenberg's "no images" EPUB is lighter; Standard Ebooks' "advanced" EPUB needs a newer reader. */
internal fun bookScore(link: OpdsLink, format: DownloadFormat): Int {
    var score = if (format == DownloadFormat.EPUB) EPUB_SCORE else COMIC_SCORE
    val title = link.title.lowercase()
    if (link.href.contains("noimages") || title.contains("no images")) score += NO_IMAGES_BONUS
    if (link.href.contains("advanced") || title.contains("advanced")) score -= ADVANCED_PENALTY
    if (link.href.contains("kepub")) score -= KEPUB_PENALTY
    return score
}

/** How good a page link is as a row's "open" target. OPDS relations are compared without their `opds-spec.org/` prefix. */
internal fun navScore(rel: String): Int {
    val name = rel.substringAfter(OPDS_REL_PREFIX)
    return when {
        name == "subsection" || name.isEmpty() -> SECTION_SCORE
        name == "collection" || name == "group" -> GROUP_SCORE
        name == "start" -> 1
        listOf("sort/", "featured", "recommended", "crawlable").any { name.startsWith(it) } -> GROUP_SCORE
        name == "related" || name == "alternate" -> RELATED_SCORE
        name in setOf("self", "up", "search", "next", "previous", "prev", "first", "last") -> -1
        listOf("thumbnail", "image", "cover").any { name.contains(it) } -> -1
        else -> 1
    }
}

private const val OPDS_REL_PREFIX = "opds-spec.org/"

/** [href] resolved against the page it came from; null when it cannot be made absolute. Search templates keep their `{...}`. */
internal fun resolveHref(base: String, href: String): String? {
    val clean = href.trim().replace(" ", "%20").replace("{", "%7B").replace("}", "%7D")
    if (clean.isEmpty()) return null
    // OkHttp resolves by RFC 3986, so "?page=2" keeps the page's own path.
    return base.toHttpUrlOrNull()?.resolve(clean)?.toString()
        ?.replace("%7B", "{")?.replace("%7D", "}")
}

/** Collects one entry's links, keeping the best download and the best page to open. */
internal class EntryBuilder {
    var title = ""
    var author = ""
    var id = ""
    private var navHref: String? = null
    private var navRank = 0
    private var download: OpdsLink? = null
    private var format: DownloadFormat? = null
    private var downloadRank = Int.MIN_VALUE

    fun consider(link: OpdsLink) {
        if (link.href.isEmpty()) return
        val linkFormat = DownloadFormat.of(link.type)
        if (linkFormat != null && isFreeAcquisition(link.rel)) {
            val score = bookScore(link, linkFormat)
            if (score > downloadRank) {
                download = link; format = linkFormat; downloadRank = score
            }
        } else if (isFeedType(link.type)) {
            val score = navScore(link.rel)
            if (score > 0 && score > navRank) {
                navHref = link.href; navRank = score
            }
        }
    }

    fun addAuthor(name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || author.length >= MAX_AUTHOR) return
        author = (if (author.isEmpty()) clean else "$author, $clean").take(MAX_AUTHOR)
    }

    fun build(): CatalogEntry? {
        val cleanTitle = title.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(MAX_TITLE)
        if (cleanTitle.isEmpty()) return null
        val entry = CatalogEntry(
            cleanTitle, author, id.trim(), navHref,
            download?.href?.takeIf { format != null }, format, download?.length
        )
        return entry.takeIf { it.isBook || it.navHref != null }
    }
}

/** Collects a page: its title, rows (at most [MAX_ENTRIES]) and the links between pages. */
internal class FeedBuilder {
    var title = ""
    private val entries = mutableListOf<CatalogEntry>()
    private var next: String? = null
    private var previous: String? = null
    private var template: String? = null
    private var description: String? = null
    private var truncated = false

    fun add(entry: CatalogEntry?) {
        if (entry == null) return
        if (entries.size >= MAX_ENTRIES) truncated = true else entries += entry
    }

    fun consider(link: OpdsLink) {
        if (link.href.isEmpty()) return
        when (link.rel) {
            "next" -> next = next ?: link.href
            "previous", "prev" -> previous = previous ?: link.href
            "search" -> considerSearch(link)
        }
    }

    private fun considerSearch(link: OpdsLink) {
        if (link.href.contains('{') || link.templated) {
            if (template == null && (link.type.isEmpty() || isFeedType(link.type))) template = link.href
        } else if (link.type.contains("opensearchdescription") && description == null) {
            description = link.href
        }
    }

    fun build() = CatalogFeed(title.trim().ifEmpty { "Catalog" }, entries.toList(), next, previous, template, description, truncated)
}

/** Catalog XML never needs a DTD; refusing one rules out entity-expansion attacks. */
internal fun withoutDoctype(bytes: ByteArray): ByteArray {
    check(!bytes.toString(Charsets.UTF_8).contains("<!DOCTYPE", ignoreCase = true)) { "Catalog page has a DOCTYPE" }
    return bytes
}
