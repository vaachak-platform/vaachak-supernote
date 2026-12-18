/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core.vault

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Device-bound key access is injected so host tests never depend on AndroidKeyStore. */
internal interface LearningKey {
    fun existing(): SecretKey?
    fun create(): SecretKey
}

/** VLS2 is device-bound; VBP2 is portable. Both authenticate their distinct headers.
 * No plaintext is returned until the entire GCM tag is verified. No compression or streaming
 * unauthenticated plaintext to disk. Inputs are capped by the existing learning snapshot limit.
 */
internal object ProtectedSnapshot {
    private const val DEVICE = 0x564c5332
    private const val PORTABLE = 0x56425032
    private const val SALT = 16
    private const val NONCE = 12
    private const val TAG = 16
    private const val ROUNDS = 600_000
    const val OVERHEAD = 4 + SALT + NONCE + TAG
    private val random = SecureRandom()

    fun isDevice(bytes: ByteArray): Boolean = bytes.size >= 4 && ByteBuffer.wrap(bytes).int == DEVICE

    private fun checkPlain(bytes: ByteArray) {
        require(bytes.size.toLong() in 8..LearningLimits.MAX_TOTAL_BYTES)
    }

    fun sealDevice(bytes: ByteArray, key: SecretKey): ByteArray {
        checkPlain(bytes)
        val header = ByteBuffer.allocate(4).putInt(DEVICE).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // AndroidKeyStore generates the random IV; never pass a caller-selected IV to encrypt.
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == NONCE)
        cipher.updateAAD(header)
        return header + cipher.iv + cipher.doFinal(bytes)
    }

    fun openDevice(bytes: ByteArray, key: SecretKey): ByteArray {
        require(isDevice(bytes))
        return open(bytes, 4, key)
    }

    fun sealPortable(bytes: ByteArray, password: CharArray): ByteArray {
        checkPlain(bytes)
        val salt = ByteArray(SALT).also(random::nextBytes)
        val header = ByteBuffer.allocate(4 + SALT).putInt(PORTABLE).put(salt).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, derive(password, salt))
        check(cipher.iv.size == NONCE)
        cipher.updateAAD(header)
        return header + cipher.iv + cipher.doFinal(bytes)
    }

    fun openPortable(bytes: ByteArray, password: CharArray): ByteArray {
        require(bytes.size.toLong() in (OVERHEAD + 8L)..(LearningLimits.MAX_TOTAL_BYTES + OVERHEAD))
        require(ByteBuffer.wrap(bytes).int == PORTABLE) { "Unsupported protected backup" }
        return open(bytes, 4 + SALT, derive(password, bytes.copyOfRange(4, 4 + SALT)))
    }

    private fun open(bytes: ByteArray, headerSize: Int, key: SecretKey): ByteArray {
        val overhead = headerSize + NONCE + TAG
        require(bytes.size.toLong() in (overhead + 8L)..(LearningLimits.MAX_TOTAL_BYTES + overhead))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG * 8, bytes, headerSize, NONCE))
        cipher.updateAAD(bytes, 0, headerSize)
        return cipher.doFinal(bytes, headerSize + NONCE, bytes.size - headerSize - NONCE).also(::checkPlain)
    }

    private fun derive(password: CharArray, salt: ByteArray): SecretKey {
        require(password.size in 12..128) { "Use a passphrase of 12–128 characters" }
        val spec = PBEKeySpec(password, salt, ROUNDS, 256)
        try {
            val encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            try { return SecretKeySpec(encoded, "AES") } finally { encoded.fill(0) }
        } finally { spec.clearPassword() }
    }
}
