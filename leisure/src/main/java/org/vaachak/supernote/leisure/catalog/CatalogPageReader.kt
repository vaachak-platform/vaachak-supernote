package org.vaachak.supernote.leisure.catalog

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URLEncoder

/** Turns a downloaded catalog page into rows, whichever OPDS version the server speaks. */
object CatalogPageReader {

    fun read(bytes: ByteArray, contentType: String, baseUrl: String): CatalogFeed {
        val start = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t').take(HEAD)
        val lower = start.lowercase()
        if (lower.startsWith("<!doctype html") || lower.startsWith("<html") || contentType.contains("text/html")) {
            throw IOException("The address returned a web page, not a catalog. It may need you to sign in.")
        }
        val feed = runCatching {
            if (start.startsWith("{") || contentType.contains("json")) Opds2FeedReader.read(bytes, baseUrl)
            else AtomFeedReader.read(bytes, baseUrl)
        }.getOrNull()
        return feed ?: throw IOException("This page is not a catalog Vaachak can read.")
    }

    /** The search template from an OpenSearch description, preferring the catalog (Atom) result type. */
    fun searchTemplate(bytes: ByteArray, baseUrl: String): String? {
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(withoutDoctype(bytes)), null)
        var best: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name?.substringAfter(':') == "Url") {
                val template = parser.getAttributeValue(null, "template")
                val type = parser.getAttributeValue(null, "type").orEmpty()
                if (template != null && (best == null || isFeedType(type))) best = resolveHref(baseUrl, template)
            }
            event = parser.next()
        }
        return best
    }

    /**
     * Fills in a search template: OpenSearch `{searchTerms}`, or OPDS 2's `{?query}` / `{query}`.
     * Every other parameter, such as `{startPage?}`, is left empty.
     */
    fun searchUrl(template: String, query: String): String {
        val terms = URLEncoder.encode(query.trim(), "UTF-8")
        return template.replace("{searchTerms}", terms)
            .replace(Regex("\\{\\?query[^}]*}"), "?query=$terms")
            .replace(Regex("\\{&query[^}]*}"), "&query=$terms")
            .replace("{query}", terms)
            .replace(Regex("\\{[^}]*}"), "")
    }

    private const val HEAD = 256
}
