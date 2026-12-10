package org.vaachak.supernote.leisure.catalog

import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.vaachak.supernote.core.common.AppCoroutineConfig
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/** A user name and password for one catalog. */
data class CatalogLogin(val username: String, val password: String)

/**
 * Fetches catalog pages and downloads books over HTTPS. A catalog's sign-in is only ever sent
 * to that catalog's own host and port, never to download mirrors or other sites. Redirects may
 * not leave HTTPS, and every response is size-limited.
 */
class CatalogClient(
    private val http: OkHttpClient = defaultClient(),
    private val login: (Catalog) -> CatalogLogin? = { null }
) {

    suspend fun page(catalog: Catalog, url: String): CatalogFeed = withContext(AppCoroutineConfig.io) {
        call(catalog, url).use { response ->
            val bytes = readLimited(response, MAX_PAGE_BYTES)
            CatalogPageReader.read(bytes, response.header("Content-Type").orEmpty(), response.request.url.toString())
        }
    }

    /** Reads the search template out of an OpenSearch description. */
    suspend fun searchTemplate(catalog: Catalog, descriptionUrl: String): String? = withContext(AppCoroutineConfig.io) {
        call(catalog, descriptionUrl).use { response ->
            runCatching { CatalogPageReader.searchTemplate(readLimited(response, MAX_PAGE_BYTES), response.request.url.toString()) }
                .getOrNull()
        }
    }

    /**
     * Saves the file at [url] to [target]. A partial file is deleted when anything fails.
     * Some catalogs (Standard Ebooks) answer with a "your download has started" page whose
     * meta refresh holds the real file address; that address is followed, as a browser would,
     * at most [MAX_PAGE_HOPS] times.
     */
    suspend fun download(catalog: Catalog, url: String, target: File) = withContext(AppCoroutineConfig.io) {
        try {
            var current = url
            repeat(MAX_PAGE_HOPS + 1) {
                current = call(catalog, current, ACCEPT_BOOK, downloads).use { save(it, target) } ?: return@withContext
            }
            throw IOException("The catalog kept sending web pages instead of the book.")
        } catch (e: IOException) {
            if (target.exists() && !target.delete()) e.addSuppressed(IOException("Could not delete the partial download."))
            throw e
        }
    }

    /** Writes the book to [target], or returns the address a download page moves on to. */
    private fun save(response: Response, target: File): String? {
        val body = response.body ?: ioError("The catalog sent an empty file.")
        if (body.contentLength() > MAX_BOOK_BYTES) ioError("This book is too large to download (over 1 GB).")
        if (body.contentType()?.subtype?.contains("html") == true) {
            val source = body.source()
            source.request(SNIFF_BYTES)
            val page = source.buffer.readUtf8(minOf(source.buffer.size, SNIFF_BYTES))
            val next = CatalogPageReader.metaRefreshUrl(page)?.let { resolveHref(response.request.url.toString(), it) }
            return next ?: ioError("The catalog sent a web page instead of the book. It may need you to sign in.")
        }
        body.byteStream().use { input -> target.outputStream().use { copyLimited(input, it, MAX_BOOK_BYTES) } }
        return null
    }

    /** Downloads may wait longer for the first byte: Wikisource's export service builds the EPUB first. */
    private val downloads: OkHttpClient by lazy { http.newBuilder().readTimeout(DOWNLOAD_READ_SECONDS, TimeUnit.SECONDS).build() }

    private fun call(catalog: Catalog, url: String, accept: String = ACCEPT_FEED, client: OkHttpClient = http): Response {
        val secure = CatalogUrls.normalize(url)
        val request = Request.Builder().url(secure).header("Accept", accept)
        val signIn = login(catalog)
        if (signIn != null && CatalogUrls.sameOrigin(catalog.url, secure)) {
            request.header("Authorization", Credentials.basic(signIn.username, signIn.password, Charsets.UTF_8))
        }
        val response = try {
            client.newCall(request.build()).execute()
        } catch (e: javax.net.ssl.SSLException) {
            throw IOException("Could not make a secure connection to this catalog. Its certificate is not trusted on this device.", e)
        }
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw IOException(
                when (code) {
                    HTTP_UNAUTHORIZED, HTTP_FORBIDDEN -> "The catalog refused access (HTTP $code). Check the sign-in."
                    HTTP_NOT_FOUND -> "The catalog has no page at this address (HTTP 404)."
                    else -> "The catalog is not responding (HTTP $code). Try again later."
                }
            )
        }
        return response
    }

    private fun readLimited(response: Response, limit: Long): ByteArray {
        val body = response.body ?: throw IOException("The catalog sent an empty page.")
        if (body.contentLength() > limit) throw IOException("This catalog page is too large.")
        val out = java.io.ByteArrayOutputStream()
        body.byteStream().use { copyLimited(it, out, limit) }
        return out.toByteArray()
    }

    companion object {
        const val MAX_PAGE_BYTES = 8L * 1024 * 1024
        const val MAX_BOOK_BYTES = 1024L * 1024 * 1024
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
        private const val CONNECT_SECONDS = 20L
        private const val READ_SECONDS = 60L
        private const val DOWNLOAD_READ_SECONDS = 180L
        const val USER_AGENT = "Vaachak-Supernote/1.0 (Android e-reader)"
        private const val MAX_PAGE_HOPS = 2
        private const val SNIFF_BYTES = 16L * 1024
        private const val ACCEPT_FEED =
            "application/atom+xml;profile=opds-catalog, application/opds+json;q=0.9, " +
                "application/atom+xml;q=0.8, application/xml;q=0.5, */*;q=0.1"
        private const val ACCEPT_BOOK =
            "application/epub+zip, application/vnd.comicbook+zip, application/vnd.comicbook-rar, */*;q=0.1"

        private fun ioError(message: String): Nothing = throw IOException(message)

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                if (!request.url.isHttps) throw IOException("The catalog tried to switch to an insecure address.")
                chain.proceed(request.newBuilder().header("User-Agent", USER_AGENT).build())
            }
            .build()

        internal fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Long {
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) return total
                total += read
                if (total > limit) throw IOException("The download is larger than Vaachak allows.")
                output.write(buffer, 0, read)
            }
        }
    }
}
