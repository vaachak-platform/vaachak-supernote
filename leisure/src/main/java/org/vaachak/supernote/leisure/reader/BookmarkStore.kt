package org.vaachak.supernote.leisure.reader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import kotlin.math.abs

/** Page bookmarks per book, kept on the device in one JSON array per book. */
class BookmarkStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("vaachak_bookmarks_v1", Context.MODE_PRIVATE)

    data class Bookmark(val locatorJson: String, val label: String, val progression: Double, val createdAt: Long)

    fun list(bookId: String): List<Bookmark> = decode(prefs.getString(bookId, null)).sortedBy { it.progression }

    /** Adds a bookmark for [locator], or removes the one already on that page. Returns true when one was added. */
    fun toggle(bookId: String, locator: Locator, label: String, now: Long = System.currentTimeMillis()): Boolean {
        val current = list(bookId)
        val existing = current.firstOrNull { samePage(it, locator) }
        val next = if (existing != null) current - existing else current + Bookmark(
            locator.toJSON().toString(), label.take(MAX_LABEL), locator.locations.totalProgression ?: 0.0, now
        )
        prefs.edit().putString(bookId, encode(next)).apply()
        return existing == null
    }

    fun remove(bookId: String, bookmark: Bookmark) {
        prefs.edit().putString(bookId, encode(list(bookId) - bookmark)).apply()
    }

    fun removeAll(bookId: String) {
        prefs.edit().remove(bookId).apply()
    }

    fun isBookmarked(bookId: String, locator: Locator?): Boolean =
        locator != null && list(bookId).any { samePage(it, locator) }

    companion object {
        private const val MAX_LABEL = 120

        /** Same rule as Leisure Vaachak: same resource and within 1% of the book. */
        private const val SAME_PAGE = 0.01

        fun samePage(bookmark: Bookmark, locator: Locator): Boolean {
            val saved = runCatching { Locator.fromJSON(JSONObject(bookmark.locatorJson)) }.getOrNull() ?: return false
            return saved.href == locator.href &&
                abs((saved.locations.totalProgression ?: 0.0) - (locator.locations.totalProgression ?: 0.0)) < SAME_PAGE
        }

        internal fun encode(bookmarks: List<Bookmark>): String = JSONArray().apply {
            bookmarks.forEach {
                put(JSONObject().put("locator", it.locatorJson).put("label", it.label)
                    .put("progression", it.progression).put("createdAt", it.createdAt))
            }
        }.toString()

        internal fun decode(json: String?): List<Bookmark> {
            if (json.isNullOrBlank()) return emptyList()
            val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                Bookmark(
                    item.optString("locator"), item.optString("label"),
                    item.optDouble("progression", 0.0), item.optLong("createdAt")
                )
            }
        }
    }
}
