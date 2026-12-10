package org.vaachak.supernote.leisure.catalog

import org.json.JSONArray
import org.json.JSONObject

/** Reads an OPDS 2 page (JSON), including the publications and navigation inside its groups. */
internal object Opds2FeedReader {

    fun read(bytes: ByteArray, baseUrl: String): CatalogFeed {
        val root = JSONObject(bytes.toString(Charsets.UTF_8).trimStart('\uFEFF'))
        val feed = FeedBuilder()
        feed.title = root.optJSONObject("metadata")?.optString("title").orEmpty()
        links(root.optJSONArray("links"), baseUrl).forEach(feed::consider)
        collect(root, baseUrl, feed)
        root.optJSONArray("groups")?.let { groups ->
            for (i in 0 until groups.length()) groups.optJSONObject(i)?.let { collect(it, baseUrl, feed) }
        }
        return feed.build()
    }

    private fun collect(node: JSONObject, baseUrl: String, feed: FeedBuilder) {
        links(node.optJSONArray("navigation"), baseUrl).forEach { link ->
            val entry = EntryBuilder().apply { title = link.title }
            // Navigation links often leave out the type; they always open another page.
            entry.consider(link.copy(type = link.type.ifEmpty { "application/opds+json" }))
            feed.add(entry.build())
        }
        val publications = node.optJSONArray("publications") ?: return
        for (i in 0 until publications.length()) {
            feed.add(publications.optJSONObject(i)?.let { publication(it, baseUrl) })
        }
    }

    private fun publication(json: JSONObject, baseUrl: String): CatalogEntry? {
        val entry = EntryBuilder()
        val metadata = json.optJSONObject("metadata") ?: JSONObject()
        entry.title = metadata.optString("title")
        entry.id = metadata.optString("identifier")
        authors(metadata.opt("author")).forEach(entry::addAuthor)
        links(json.optJSONArray("links"), baseUrl).forEach(entry::consider)
        return entry.build()
    }

    /** `author` may be a name, an object with a name, or a list of either. */
    private fun authors(value: Any?): List<String> = when (value) {
        is String -> listOf(value)
        is JSONObject -> listOf(value.optString("name"))
        is JSONArray -> (0 until value.length()).flatMap { authors(value.opt(it)) }
        else -> emptyList()
    }

    private fun links(array: JSONArray?, baseUrl: String): List<OpdsLink> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val json = array.optJSONObject(i) ?: return@mapNotNull null
            val href = resolveHref(baseUrl, json.optString("href")) ?: return@mapNotNull null
            val rels = when (val rel = json.opt("rel")) {
                is JSONArray -> (0 until rel.length()).map { rel.optString(it) }
                is String -> listOf(rel)
                else -> listOf("")
            }
            val link = OpdsLink(
                rel = rels.firstOrNull { isFreeAcquisition(it) } ?: rels.firstOrNull().orEmpty(),
                href = href,
                type = json.optString("type"),
                title = json.optString("title"),
                length = json.optJSONObject("properties")?.optLong("length")?.takeIf { it > 0 },
                templated = json.optBoolean("templated")
            )
            link
        }
    }
}
