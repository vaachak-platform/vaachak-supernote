package org.vaachak.supernote.leisure.catalog

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vaachak.supernote.leisure.testing.CatalogServer
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.bookEntry
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.feed
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class CatalogClientTest {
    private val server = CatalogServer()
    private val login = CatalogLogin(READER, "fixture".reversed())

    @After fun tearDown() = server.close()

    private fun catalog(path: String = "/opds") = Catalog("mine-1", "Mine", server.url(path), READER)

    @Test fun pagesAreFetchedOverHttpsWithTheAppUserAgent() = runBlocking {
        server.atom("/opds", feed("Home", bookEntry("Book", "Ann", "/b.epub")))
        val page = server.client().page(catalog(), server.url("/opds"))
        assertEquals("Home", page.title)
        assertEquals(server.url("/b.epub"), page.entries.single().downloadHref)
        val request = server.server.takeRequest()
        assertEquals(CatalogClient.USER_AGENT, request.getHeader("User-Agent"))
        assertNull(request.getHeader("Authorization"))
    }

    @Test fun signInIsSentToTheCatalogsOwnOriginOnly() = runBlocking {
        server.atom("/opds", feed("Home"))
        val client = server.client { login }
        client.page(catalog(), server.url("/opds"))
        assertTrue(server.server.takeRequest().getHeader("Authorization")!!.startsWith("Basic "))
        // Same server, but the catalog was saved under another host name: no sign-in.
        client.page(Catalog("mine-2", "Other", "https://127.0.0.1:${server.server.port}/opds", READER), server.url("/opds"))
        assertNull(server.server.takeRequest().getHeader("Authorization"))
    }

    @Test fun httpErrorsReadClearly() = runBlocking {
        server.respond("/401", MockResponse().setResponseCode(401))
        server.respond("/500", MockResponse().setResponseCode(500))
        val client = server.client()
        suspend fun message(path: String) = runCatching { client.page(catalog(), server.url(path)) }.exceptionOrNull()?.message.orEmpty()
        assertTrue(message("/401").contains("Check the sign-in"))
        assertTrue(message("/missing").contains("404"))
        assertTrue(message("/500").contains("HTTP 500"))
    }

    @Test fun plainHttpAndRedirectsAwayFromHttpsAreRefused() = runBlocking {
        val client = server.client()
        val plain = runCatching { client.page(catalog(), "http://localhost:${server.server.port}/opds") }.exceptionOrNull()
        assertTrue(plain is IllegalArgumentException)
        server.respond("/jump", MockResponse().setResponseCode(302).setHeader("Location", "http://localhost:1/opds"))
        val jump = runCatching { client.page(catalog(), server.url("/jump")) }.exceptionOrNull()
        assertTrue(jump is IOException)
    }

    @Test fun redirectsWithinHttpsAreFollowed() = runBlocking {
        server.respond("/old", MockResponse().setResponseCode(301).setHeader("Location", "/new"))
        server.atom("/new", feed("Moved"))
        assertEquals("Moved", server.client().page(catalog(), server.url("/old")).title)
    }

    @Test fun webPagesAreNotCatalogs() = runBlocking {
        server.respond("/login", MockResponse().setHeader("Content-Type", "text/html").setBody("<html><body>Sign in</body></html>"))
        val error = runCatching { server.client().page(catalog(), server.url("/login")) }.exceptionOrNull()
        assertTrue(error!!.message!!.contains("web page"))
    }

    @Test fun downloadsSaveTheFileAndCleanUpFailures() = runBlocking {
        val bytes = ByteArray(5000) { it.toByte() }
        server.file("/b.epub", bytes)
        val target = File.createTempFile("download", ".epub")
        server.client().download(catalog(), server.url("/b.epub"), target)
        assertArrayEquals(bytes, target.readBytes())
        val failed = runCatching { server.client().download(catalog(), server.url("/gone.epub"), target) }.exceptionOrNull()
        assertTrue(failed is IOException)
        assertFalse(target.exists())
    }

    @Test fun searchDescriptionsAreFetched() = runBlocking {
        server.respond("/os.xml", MockResponse().setBody(
            """<OpenSearchDescription><Url type="application/atom+xml" template="/s?q={searchTerms}"/></OpenSearchDescription>"""))
        server.respond("/bad.xml", MockResponse().setBody("<OpenSearchDescription><Url"))
        val client = server.client()
        assertEquals(server.url("/s?q={searchTerms}"), client.searchTemplate(catalog(), server.url("/os.xml")))
        assertNull(client.searchTemplate(catalog(), server.url("/bad.xml")))
    }

    @Test fun copiesStopAtTheLimit() {
        val out = ByteArrayOutputStream()
        assertEquals(10L, CatalogClient.copyLimited(ByteArrayInputStream(ByteArray(10)), out, 10))
        assertThrows(IOException::class.java) { CatalogClient.copyLimited(ByteArrayInputStream(ByteArray(11)), out, 10) }
    }

    @Test fun downloadPagesWithAMetaRefreshAreFollowed() = runBlocking {
        val bytes = ByteArray(3000) { (it % 7).toByte() }
        server.respond("/thanks.epub", MockResponse().setHeader("Content-Type", "text/html; charset=utf-8").setBody(
            """<html><head><meta http-equiv="refresh" content="0; url=/real.epub?download-token=abc&amp;x=1"/></head></html>"""))
        server.file("/real.epub?download-token=abc&x=1", bytes)
        val target = File.createTempFile("download", ".epub")
        server.client().download(catalog(), server.url("/thanks.epub"), target)
        assertArrayEquals(bytes, target.readBytes())
        server.server.takeRequest()
        assertTrue(server.server.takeRequest().getHeader("Accept")!!.startsWith("application/epub+zip"))
    }

    @Test fun webPagesInsteadOfBooksAreRefused() = runBlocking {
        server.respond("/login.epub", MockResponse().setHeader("Content-Type", "text/html").setBody("<html>Please sign in</html>"))
        server.respond("/loop.epub", MockResponse().setHeader("Content-Type", "text/html")
            .setBody("""<meta http-equiv="refresh" content="0; url=/loop.epub">"""))
        val target = File.createTempFile("download", ".epub")
        val login = runCatching { server.client().download(catalog(), server.url("/login.epub"), target) }.exceptionOrNull()
        assertTrue(login!!.message!!.contains("sign in"))
        val loop = runCatching { server.client().download(catalog(), server.url("/loop.epub"), target) }.exceptionOrNull()
        assertTrue(loop!!.message!!.contains("web pages"))
        assertFalse(target.exists())
    }

    private companion object {
        /** Test account name only; the catalogs here are a local test server. */
        const val READER = "reader"
    }
}
