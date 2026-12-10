package org.vaachak.supernote.leisure.catalog

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.vaachak.supernote.leisure.R
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/** The extra roots in res/raw must parse, or Android ignores the whole network security config. */
@RunWith(RobolectricTestRunner::class)
class CatalogRootsTest {
    @Test fun bundledRootsParseAndIncludeNewerCas() {
        val certificates = RuntimeEnvironment.getApplication().resources.openRawResource(R.raw.catalog_roots).use {
            CertificateFactory.getInstance("X.509").generateCertificates(it).map { cert -> cert as X509Certificate }
        }
        assertTrue(certificates.size > 100)
        val names = certificates.map { it.subjectX500Principal.name }
        // Project Gutenberg (Oct 2026), Sectigo's 2021 roots, Let's Encrypt's ECDSA root.
        listOf("SSL.com TLS RSA Root CA 2022", "Sectigo Public Server Authentication Root R46", "ISRG Root X2").forEach { cn ->
            assertTrue(cn, names.any { it.contains("CN=$cn") })
        }
    }
}
