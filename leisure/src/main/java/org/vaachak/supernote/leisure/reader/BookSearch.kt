package org.vaachak.supernote.leisure.reader

import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.search.search

/** Full-text search in the open book, as Leisure Vaachak does it: plain text, at most 50 matches. */
object BookSearch {
    const val MAX_RESULTS = 50
    const val MAX_QUERY = 100

    /** Drops control characters and surrounding space; null when nothing searchable is left or it is too long. */
    fun sanitize(query: String): String? =
        query.filter { !it.isISOControl() }.trim().takeIf { it.isNotEmpty() && it.length <= MAX_QUERY }

    @OptIn(ExperimentalReadiumApi::class)
    suspend fun run(publication: Publication, query: String): List<Locator> {
        val clean = sanitize(query) ?: return emptyList()
        val iterator = publication.search(clean) ?: return emptyList()
        val results = mutableListOf<Locator>()
        try {
            var more = true
            while (more && results.size < MAX_RESULTS) {
                val locators = iterator.next().getOrNull()?.locators.orEmpty()
                results += locators
                more = locators.isNotEmpty()
            }
        } finally {
            iterator.close()
        }
        return results.take(MAX_RESULTS)
    }

    /** Text around a match, with the match itself as the middle part. */
    fun snippet(locator: Locator): Triple<String, String, String> = Triple(
        locator.text.before.orEmpty().takeLast(CONTEXT).trimStart(),
        locator.text.highlight.orEmpty(),
        locator.text.after.orEmpty().take(CONTEXT).trimEnd()
    )

    private const val CONTEXT = 60
}
