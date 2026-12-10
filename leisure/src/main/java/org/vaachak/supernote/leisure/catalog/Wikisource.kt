package org.vaachak.supernote.leisure.catalog

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import org.vaachak.supernote.core.model.ReadingLanguages
import java.net.URLEncoder

/**
 * Wikisource in the reading languages. Wikisource's own OPDS feed is one fixed English list, so
 * each language is browsed (every book, A to Z) and searched through that language's Wikisource
 * API, and books come as EPUB from Wikimedia's export service (ws-export), the same file as the
 * "Download EPUB" link on Wikisource.
 */
object Wikisource {
    const val READY_FOR_EXPORT = "https://ws-export.wmcloud.org/opds/en/Ready_for_export.xml"
    private const val EXPORT = "https://ws-export.wmcloud.org/?format=epub&lang="
    private const val API_PATH = "/w/api.php"
    private const val API_QUERY = "action=query&format=json&formatversion=2"
    private const val TITLES_PER_CALL = 500
    private const val SUBPAGE = '/'

    /** The character after '/', so a page that starts here skips the rest of a work's chapters. */
    private const val AFTER_SUBPAGES = "0"

    /** The first page: the English ready-to-read list, then every book in each reading language. */
    fun menu(): List<CatalogEntry> =
        listOf(CatalogEntry("English: ready to read", navHref = READY_FOR_EXPORT)) +
            ReadingLanguages.supported.map { CatalogEntry("${it.label}: all books", navHref = browseUrl(it.code)) }

    /** Every book in one language's Wikisource, A to Z, without redirects. */
    fun browseUrl(lang: String): String =
        "https://$lang.wikisource.org$API_PATH?$API_QUERY&list=allpages&apnamespace=0&apfilterredir=nonredirects" +
            "&aplimit=$TITLES_PER_CALL"

    /** Search in the main namespace of one language's Wikisource. */
    fun searchTemplate(lang: String): String =
        "https://$lang.wikisource.org$API_PATH?$API_QUERY&list=search&srnamespace=0&srlimit=$MAX_ENTRIES" +
            "&srsearch={searchTerms}"

    /** True for a Wikisource API address, which is read by [read] instead of as OPDS. */
    fun isApi(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.host.endsWith(".wikisource.org") && parsed.encodedPath == API_PATH
    }

    /**
     * One page of books, from the A to Z list or a search. Chapters (sub-pages, "Work/Chapter 3")
     * count as their work, so each row is a whole book.
     */
    fun read(bytes: ByteArray, url: String): CatalogFeed {
        val parsed = requireNotNull(url.toHttpUrlOrNull()) { "Not a Wikisource address." }
        val lang = parsed.host.substringBefore('.')
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        val query = root.getJSONObject("query")
        val language = ReadingLanguages.supported.firstOrNull { it.code == lang }?.englishName ?: lang
        val browse = query.optJSONArray("allpages")
        val (works, next) = if (browse != null) {
            browsePage(titles(browse), root.optJSONObject("continue")?.optString("apcontinue").orEmpty(), parsed)
        } else {
            val offset = root.optJSONObject("continue")?.optInt("sroffset", -1)?.takeIf { it > 0 }
            works(titles(query.getJSONArray("search"))).take(MAX_ENTRIES) to
                offset?.let { parsed.newBuilder().setQueryParameter("sroffset", it.toString()).build().toString() }
        }
        return CatalogFeed(
            title = if (browse != null) "$language Wikisource: all books"
            else "$language Wikisource: ${parsed.queryParameter("srsearch").orEmpty()}",
            entries = works.map { CatalogEntry(it, id = it, downloadHref = exportUrl(lang, it), format = DownloadFormat.EPUB) },
            nextHref = next,
            searchTemplate = searchTemplate(lang),
            hint = if (browse != null) "No more books." else "No books found. Try another spelling, or the title in the book's own script."
        )
    }

    /**
     * At most [MAX_ENTRIES] works from an A to Z call, and where the next page starts: at the first
     * work left over, or past the last work's chapters when the call ended inside them.
     */
    private fun browsePage(titles: List<String>, apiContinue: String, url: HttpUrl): Pair<List<String>, String?> {
        val works = works(titles)
        val from = when {
            works.size > MAX_ENTRIES -> titles.first { work(it) == works[MAX_ENTRIES] }
            apiContinue.isEmpty() -> null
            titles.lastOrNull()?.contains(SUBPAGE) == true -> work(titles.last()) + AFTER_SUBPAGES
            else -> apiContinue
        }
        val next = from?.let {
            url.newBuilder().removeAllQueryParameters("apcontinue").setQueryParameter("apfrom", it).build().toString()
        }
        return works.take(MAX_ENTRIES) to next
    }

    private fun titles(results: org.json.JSONArray): List<String> =
        (0 until results.length()).map { results.getJSONObject(it).getString("title") }

    private fun works(titles: List<String>): List<String> = titles.map(::work).filter { it.isNotEmpty() }.distinct()

    private fun work(title: String): String = title.substringBefore(SUBPAGE).trim()

    fun exportUrl(lang: String, title: String): String =
        EXPORT + lang + "&page=" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
}
