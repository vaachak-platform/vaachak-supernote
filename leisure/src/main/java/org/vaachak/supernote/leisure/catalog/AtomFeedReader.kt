package org.vaachak.supernote.leisure.catalog

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

/**
 * Reads an OPDS 1 page (Atom XML): Project Gutenberg, Standard Ebooks, ManyBooks, Wikisource,
 * Calibre and most self-hosted servers. Plain Atom feeds with `enclosure` links work too.
 * Pages with a DOCTYPE are refused, so no DTD or entity definitions are ever read.
 */
internal object AtomFeedReader {
    private const val MAX_DEPTH = 64

    fun read(bytes: ByteArray, baseUrl: String): CatalogFeed {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(withoutDoctype(withoutBom(bytes))), null)
        val state = State(parser, baseUrl)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            check(parser.depth <= MAX_DEPTH) { "Catalog page is nested too deeply" }
            when (event) {
                XmlPullParser.START_TAG -> state.start(parser.name?.substringAfter(':'))
                XmlPullParser.END_TAG -> state.end(parser.name?.substringAfter(':'))
            }
            event = parser.next()
        }
        // A book's own page is a lone <entry>; it reads as a page with one row.
        return state.feed.build()
    }

    private class State(val parser: XmlPullParser, val baseUrl: String) {
        val feed = FeedBuilder()
        var entry: EntryBuilder? = null
        var inAuthor = false

        fun start(name: String?) {
            when (name) {
                "entry" -> entry = EntryBuilder()
                "author" -> inAuthor = true
                "link" -> link(parser, baseUrl)?.let { entry?.consider(it) ?: feed.consider(it) }
                "title" -> title(readText(parser))
                "name" -> if (inAuthor) entry?.addAuthor(readText(parser))
                "id" -> entry?.let { it.id = readText(parser) }
            }
        }

        fun end(name: String?) {
            when (name) {
                "entry" -> { feed.add(entry?.build()); entry = null }
                "author" -> inAuthor = false
            }
        }

        private fun title(value: String) {
            val current = entry
            if (current != null) current.title = value else if (feed.title.isEmpty()) feed.title = value
        }
    }

    /** All text inside the current element, including any XHTML inside it (some feeds wrap titles in a div). */
    private fun readText(parser: XmlPullParser): String {
        val depth = parser.depth
        val text = StringBuilder()
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == depth) && event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT) text.append(parser.text)
            event = parser.next()
        }
        return text.toString()
    }

    private fun link(parser: XmlPullParser, baseUrl: String): OpdsLink? {
        fun attr(key: String) = (0 until parser.attributeCount)
            .firstOrNull { parser.getAttributeName(it).substringAfter(':') == key }
            ?.let { parser.getAttributeValue(it) }
        val href = resolveHref(baseUrl, attr("href").orEmpty()) ?: return null
        return OpdsLink(
            rel = attr("rel").orEmpty().trim(),
            href = href,
            type = attr("type").orEmpty().trim(),
            title = attr("title").orEmpty(),
            length = attr("length")?.toLongOrNull()
        )
    }

    private val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    private fun withoutBom(bytes: ByteArray): ByteArray =
        if (bytes.size >= BOM.size && bytes.copyOf(BOM.size).contentEquals(BOM)) bytes.copyOfRange(BOM.size, bytes.size) else bytes
}
