package org.vaachak.supernote.leisure.catalog

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts small secrets such as catalog passwords. */
interface SecretBox {
    fun seal(plain: String): String
    /** Null when the secret can no longer be read, for example after the device's keys were reset. */
    fun open(sealed: String): String?
}

/** Keeps the key in the Android Keystore, so the password file is useless off the device. */
class KeystoreSecretBox(private val alias: String = "vaachak_catalog_logins") : SecretBox {
    override fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
    }

    override fun open(sealed: String): String? = runCatching {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
    }.getOrNull()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val IV_BYTES = 12
    }
}

/** The built-in catalogs plus the ones the reader added. Passwords are kept sealed by [box]. */
class CatalogStore(context: Context, private val box: SecretBox = KeystoreSecretBox()) {
    private val prefs = context.applicationContext.getSharedPreferences("vaachak_catalogs_v1", Context.MODE_PRIVATE)

    fun list(): List<Catalog> = BuiltInCatalogs.all + mine()

    fun mine(): List<Catalog> {
        val array = runCatching { JSONArray(prefs.getString(KEY_LIST, "[]")) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            Catalog(
                id = item.optString("id"),
                title = item.optString("title"),
                url = item.optString("url"),
                username = item.optString("username").takeIf { it.isNotEmpty() }
            ).takeIf { it.id.isNotEmpty() && it.url.isNotEmpty() }
        }
    }

    /**
     * Adds a catalog, or changes [existing]. A blank [username] removes the sign-in; a null
     * [password] keeps the saved one. Throws [IllegalArgumentException] with a readable reason.
     */
    fun save(existing: Catalog?, title: String, url: String, username: String, password: String?): Catalog {
        require(existing?.builtIn != true) { "Built-in catalogs cannot be changed." }
        val address = CatalogUrls.normalize(url)
        val name = title.trim().ifEmpty { address.substringAfter("://").substringBefore('/') }.take(MAX_TITLE)
        val user = username.trim().take(MAX_TITLE)
        val catalog = Catalog(existing?.id ?: "mine-${UUID.randomUUID()}", name, address, user.ifEmpty { null })
        val keepPassword = password == null && existing?.username != null && user.isNotEmpty()
        require(user.isEmpty() || keepPassword || !password.isNullOrEmpty() || isStandardEbooks(address)) {
            "Enter the password for this sign-in."
        }
        val edit = prefs.edit().putString(KEY_LIST, encode(mine().filterNot { it.id == catalog.id } + catalog))
        when {
            user.isEmpty() -> edit.remove(passwordKey(catalog.id))
            !keepPassword -> edit.putString(passwordKey(catalog.id), box.seal(password.orEmpty()))
        }
        if (!edit.commit()) throw IOException("Could not save the catalog.")
        return catalog
    }

    fun remove(catalog: Catalog) {
        prefs.edit().putString(KEY_LIST, encode(mine().filterNot { it.id == catalog.id }))
            .remove(passwordKey(catalog.id)).apply()
    }

    /** The saved sign-in, or null for open catalogs and passwords that can no longer be read. */
    fun login(catalog: Catalog): CatalogLogin? {
        val user = catalog.username ?: return null
        val sealed = prefs.getString(passwordKey(catalog.id), null) ?: return null
        return box.open(sealed)?.let { CatalogLogin(user, it) }
    }

    private fun encode(catalogs: List<Catalog>) = JSONArray().apply {
        catalogs.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("url", it.url).put("username", it.username ?: "")) }
    }.toString()

    private fun passwordKey(id: String) = "password_$id"

    private fun isStandardEbooks(address: String): Boolean =
        address.toHttpUrlOrNull()?.host?.let { it == STANDARD_EBOOKS || it.endsWith(".$STANDARD_EBOOKS") } == true

    private companion object {
        const val KEY_LIST = "catalogs"
        const val MAX_TITLE = 120
        // Standard Ebooks signs patrons in with their email and no password.
        const val STANDARD_EBOOKS = "standardebooks.org"
    }
}
