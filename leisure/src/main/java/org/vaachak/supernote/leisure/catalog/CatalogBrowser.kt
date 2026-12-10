package org.vaachak.supernote.leisure.catalog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException

/** One page in the browsing history. [url] is null for a built-in catalog's start menu. */
data class CatalogPage(val url: String?, val feed: CatalogFeed)

/**
 * Browsing state for one catalog at a time, like Leisure's catalog view model: a history of
 * pages, next and previous pages, and search. Page loads are suspend calls so the screen decides
 * where they run; [loading] guards against a second tap starting a second load.
 */
class CatalogBrowser(private val client: CatalogClient) {
    var catalog by mutableStateOf<Catalog?>(null)
        private set
    var history by mutableStateOf<List<CatalogPage>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    val page: CatalogPage? get() = history.lastOrNull()

    /** True when the current page can be searched. */
    val canSearch: Boolean
        get() = page?.feed?.let { it.searchTemplate != null || it.searchDescription != null } == true ||
            catalog?.searchTemplate != null

    /** Opens a catalog at its start menu, or loads its first page. */
    suspend fun start(target: Catalog) {
        catalog = target
        history = emptyList()
        error = null
        if (target.menu.isNotEmpty()) {
            history = listOf(CatalogPage(null, CatalogFeed(target.title, target.menu, searchTemplate = target.searchTemplate)))
        } else {
            load(target.url, Move.PUSH)
        }
    }

    /** Opens a section row. */
    suspend fun open(entry: CatalogEntry) {
        val page = entry.page
        if (page != null) {
            error = null
            history = history + CatalogPage(null, page)
        } else {
            entry.navHref?.let { load(it, Move.PUSH) }
        }
    }

    suspend fun next() {
        page?.feed?.nextHref?.let { load(it, Move.REPLACE) }
    }

    suspend fun previous() {
        page?.feed?.previousHref?.let { load(it, Move.REPLACE) }
    }

    /** Runs a search with the page's template, its OpenSearch description, or the catalog's own template. */
    suspend fun search(query: String) {
        val current = catalog ?: return
        if (query.isBlank() || loading) return
        val feed = page?.feed
        val template = feed?.searchTemplate
            ?: feed?.searchDescription?.let { guarded { client.searchTemplate(current, it) } }
            ?: current.searchTemplate
        if (template == null) {
            if (error == null) error = "This catalog cannot be searched."
            return
        }
        load(CatalogPageReader.searchUrl(template, query), Move.PUSH)
    }

    /** Goes one page back. Returns false when the catalog list should show again. */
    fun back(): Boolean {
        error = null
        if (history.size > 1) {
            history = history.dropLast(1)
            return true
        }
        close()
        return false
    }

    fun close() {
        catalog = null
        history = emptyList()
        error = null
    }

    private suspend fun load(url: String, move: Move) {
        val current = catalog ?: return
        if (loading) return
        val feed = guarded { client.page(current, url) } ?: return
        history = when {
            move == Move.REPLACE && history.isNotEmpty() -> history.dropLast(1) + CatalogPage(url, feed)
            else -> history + CatalogPage(url, feed)
        }
    }

    private suspend fun <T> guarded(block: suspend () -> T): T? {
        loading = true
        error = null
        return try {
            block()
        } catch (e: IOException) {
            error = e.message ?: "The catalog could not be reached."
            null
        } catch (e: IllegalArgumentException) {
            error = e.message ?: "That address cannot be opened."
            null
        } finally {
            loading = false
        }
    }

    private enum class Move { PUSH, REPLACE }
}
