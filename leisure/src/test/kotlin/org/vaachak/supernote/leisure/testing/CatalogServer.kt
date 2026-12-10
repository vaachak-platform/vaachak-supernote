package org.vaachak.supernote.leisure.testing

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.vaachak.supernote.leisure.catalog.CatalogClient
import org.vaachak.supernote.leisure.catalog.CatalogLogin
import org.vaachak.supernote.leisure.catalog.Catalog
import java.net.InetAddress

/** A local HTTPS catalog server for tests, with a self-signed certificate only the test client trusts. */
class CatalogServer : AutoCloseable {
    private val routes = java.util.concurrent.ConcurrentHashMap<String, MockResponse>()
    val server = MockWebServer()

    init {
        server.useHttps(serverCertificates.sslSocketFactory(), false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                routes[request.path] ?: MockResponse().setResponseCode(NOT_FOUND)
        }
        server.start(InetAddress.getByName("localhost"), 0)
    }

    fun url(path: String): String = "https://localhost:${server.port}$path"

    fun atom(path: String, body: String) = respond(path, MockResponse().setHeader("Content-Type", ATOM).setBody(body))

    fun json(path: String, body: String) = respond(path, MockResponse().setHeader("Content-Type", "application/opds+json").setBody(body))

    fun file(path: String, bytes: ByteArray, type: String = "application/epub+zip") =
        respond(path, MockResponse().setHeader("Content-Type", type).setBody(Buffer().write(bytes)))

    fun respond(path: String, response: MockResponse) {
        routes[path] = response
    }

    fun client(login: (Catalog) -> CatalogLogin? = { null }): CatalogClient = CatalogClient(http(), login)

    override fun close() = server.shutdown()

    companion object {
        const val ATOM = "application/atom+xml;profile=opds-catalog"
        private const val NOT_FOUND = 404
        private val localhost: HeldCertificate = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .build()
        val serverCertificates: HandshakeCertificates = HandshakeCertificates.Builder().heldCertificate(localhost).build()
        private val clientCertificates: HandshakeCertificates =
            HandshakeCertificates.Builder().addTrustedCertificate(localhost.certificate).build()

        /** The app's own client settings, trusting only the test certificate. */
        fun http(): OkHttpClient = CatalogClient.defaultClient().newBuilder()
            .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager)
            .build()

        fun feed(title: String, entries: String = "", links: String = ""): String = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom" xmlns:opds="http://opds-spec.org/2010/catalog">
  <title>$title</title>
  $links
  $entries
</feed>"""

        fun navEntry(title: String, href: String) = """<entry><title>$title</title><id>$href</id>
  <link rel="subsection" href="$href" type="$ATOM"/></entry>"""

        fun bookEntry(title: String, author: String, href: String, type: String = "application/epub+zip", length: Long? = null) =
            """<entry><title>$title</title><author><name>$author</name></author><id>urn:$title</id>
  <link rel="http://opds-spec.org/acquisition" href="$href" type="$type"${length?.let { " length=\"$it\"" } ?: ""}/></entry>"""
    }
}
