package org.vaachak.supernote.leisure.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogUrlsTest {
    @Test fun typedAddressesBecomeHttpsUrls() {
        assertEquals("https://calibre.example.org/opds", CatalogUrls.normalize("  calibre.example.org/opds "))
        assertEquals("https://books.example.org:8443/", CatalogUrls.normalize("HTTPS://books.example.org:8443"))
    }

    @Test fun unsafeOrBrokenAddressesAreRefused() {
        val http = assertThrows(IllegalArgumentException::class.java) { CatalogUrls.normalize("http://books.example.org") }
        assertTrue(http.message!!.contains("https://"))
        assertThrows(IllegalArgumentException::class.java) { CatalogUrls.normalize("   ") }
        assertThrows(IllegalArgumentException::class.java) { CatalogUrls.normalize("ftp://books.example.org") }
        assertThrows(IllegalArgumentException::class.java) { CatalogUrls.normalize("https://") }
        val inline = assertThrows(IllegalArgumentException::class.java) { CatalogUrls.normalize("https://me:pw@books.example.org") }
        assertTrue(inline.message!!.contains("own fields"))
    }

    @Test fun signInOnlyGoesToTheSameHttpsOrigin() {
        val catalog = "https://Books.example.org/opds"
        assertTrue(CatalogUrls.sameOrigin(catalog, "https://books.example.org/get/1.epub"))
        assertFalse(CatalogUrls.sameOrigin(catalog, "https://cdn.example.org/get/1.epub"))
        assertFalse(CatalogUrls.sameOrigin(catalog, "https://books.example.org:8443/get"))
        assertFalse(CatalogUrls.sameOrigin(catalog, "http://books.example.org/get"))
        assertFalse(CatalogUrls.sameOrigin("http://books.example.org", "http://books.example.org/get"))
        assertFalse(CatalogUrls.sameOrigin("not a url", "https://books.example.org"))
        assertFalse(CatalogUrls.sameOrigin(catalog, "not a url"))
    }
}
