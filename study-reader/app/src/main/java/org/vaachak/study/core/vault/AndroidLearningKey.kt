/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** App-scoped device encryption, not a user-authenticated vault or a hardware guarantee.
 * Never regenerate a missing key when reading an encrypted snapshot. No export of key bytes.
 */
internal object AndroidLearningKey : LearningKey {
    private const val ALIAS = "org.vaachak.study.reader.learning.v2"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    override fun existing(): SecretKey? = store().let { keys ->
        if (!keys.containsAlias(ALIAS)) null
        else requireNotNull(keys.getKey(ALIAS, null) as? SecretKey) { "Learning key unavailable" }
    }
    @Synchronized override fun create(): SecretKey = existing() ?: KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
    ).apply {
        init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
    }.generateKey()
}
