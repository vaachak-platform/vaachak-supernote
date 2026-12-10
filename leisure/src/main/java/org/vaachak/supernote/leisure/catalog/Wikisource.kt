package org.vaachak.supernote.leisure.catalog

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import org.vaachak.supernote.core.model.ReadingLanguages
import java.net.URLEncoder

/**
 * Wikisource in the reading languages. Wikisource's own OPDS feed is one fixed English list, so
 * search goes to each language's Wikisource search API, and books come as EPUB from Wikimedia's
 * export service (ws-export), the same file as the "Download EPUB" link on Wikisource.
 */
object Wikisource {
    const val READY_FOR_EXPORT = "https://ws-export.wmcloud.org/opds/en/Ready_for_export.xml"
    private const val EXPORT = "https://ws-export.wmcloud.org/?format=epub&lang="
    private const val API_PATH = "/w/api.php"
    private const val RESULTS = 100

    /** The first page: the English ready-to-read list, then one search page per language. */
    fun menu(): List<CatalogEntry> =
        listOf(CatalogEntry("English: ready to read", navHref = READY_FOR_EXPORT)) +
            ReadingLanguages.supported.map { language ->
                CatalogEntry(
                    "Search ${language.label}",
                    page = CatalogFeed(
                        title = "${language.englishName} Wikisource",
                        entries = emptyList(),
                        searchTemplate = searchTemplate(language.code),
                        hint = "Search ${language.englishName} Wikisource by title or author."
                    )
                )
            }

    /** Search in the main namespace of one language's Wikisource. */
    fun searchTemplate(lang: String): String =
        "https://$lang.wikisource.org$API_PATH?action=query&format=json&formatversion=2&list=search" +
            "&srnamespace=0&srlimit=$RESULTS&srsearch={searchTerms}"

    /** True for a Wikisource search API address, which is read by [read] instead of as OPDS. */
    fun isApi(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.host.endsWith(".wikisource.org") && parsed.encodedPath == API_PATH
    }

    /**
     * One page of search results. Chapters (sub-pages, "Work/Chapter 3") count as their work, so
     * each row is a whole book. The next page continues from the API's `sroffset`.
     */
    fun read(bytes: ByteArray, url: String): CatalogFeed {
        val parsed = requireNotNull(url.toHttpUrlOrNull())
        val lang = parsed.host.substringBefore('.')
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        val results = root.getJSONObject("query").getJSONArray("search")
        val works = (0 until results.length())
            .map { results.getJSONObject(it).getString("title").substringBefore('/').trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val next = root.optJSONObject("continue")?.optInt("sroffset", -1)?.takeIf { it > 0 }
        val language = ReadingLanguages.supported.firstOrNull { it.code == lang }?.englishName ?: lang
        return CatalogFeed(
            title = "$language Wikisource: ${parsed.queryParameter("srsearch").orEmpty()}",
            entries = works.map { CatalogEntry(it, id = it, downloadHref = exportUrl(lang, it), format = DownloadFormat.EPUB) },
            nextHref = next?.let { parsed.newBuilder().setQueryParameter("sroffset", it.toString()).build().toString() },
            searchTemplate = searchTemplate(lang),
            hint = "No books found. Try another spelling, or the title in the book's own script."
        )
    }

    fun exportUrl(lang: String, title: String): String =
        EXPORT + lang + "&page=" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
}
