package org.vaachak.supernote.leisure.catalog

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

/** Catalog addresses: HTTPS only, no user name or password inside the address. */
object CatalogUrls {
    private const val MAX_PORT = 65_535

    /** The address as typed, made into a full HTTPS URL. Throws [IllegalArgumentException] with a readable reason. */
    fun normalize(typed: String): String {
        val trimmed = typed.trim()
        require(trimmed.isNotEmpty()) { "Enter the catalog's address." }
        require(!trimmed.startsWith("http://", ignoreCase = true)) {
            "Use an https:// address. Vaachak only connects to catalogs over HTTPS."
        }
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val parsed = withScheme.toHttpUrlOrNull()
        require(parsed != null && parsed.scheme == "https") { "That is not a valid https:// address." }
        require(parsed.username.isEmpty() && parsed.password.isEmpty()) {
            "Put the user name and password in their own fields, not in the address."
        }
        return parsed.toString()
    }

    /** True when both are HTTPS on the same host and port, so a catalog's sign-in may be sent. */
    fun sameOrigin(catalogUrl: String, requestUrl: String): Boolean {
        val catalog = catalogUrl.toHttpUrlOrNull() ?: return false
        val request = requestUrl.toHttpUrlOrNull() ?: return false
        return catalog.isHttps && request.isHttps &&
            catalog.host.lowercase(Locale.ROOT) == request.host.lowercase(Locale.ROOT) &&
            catalog.port == request.port && catalog.port in 1..MAX_PORT
    }
}
