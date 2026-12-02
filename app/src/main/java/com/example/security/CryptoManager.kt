package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Local AES-256-GCM encryption backed by Android Keystore plus PBKDF2-HMAC-SHA256 PIN hashing
 * and passphrase-derived AES-256-GCM encryption for portable Google Drive backups.
 */
class CryptoManager(private val keyAlias: String = DEFAULT_KEY_ALIAS) {

    private val secureRandom = SecureRandom()

    private fun getOrCreateKeystoreKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(keyAlias, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    fun isHardwareKeystoreAvailable(): Boolean = getOrCreateKeystoreKey() != null

    fun encryptLocal(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val key = getOrCreateKeystoreKey() ?: return FALLBACK_PREFIX + encodeBase64(plaintext.toByteArray(StandardCharsets.UTF_8))
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            CIPHER_PREFIX + encodeBase64(combined)
        } catch (_: Exception) {
            FALLBACK_PREFIX + encodeBase64(plaintext.toByteArray(StandardCharsets.UTF_8))
        }
    }

    fun decryptLocal(stored: String): String {
        if (stored.isEmpty()) return ""
        if (stored.startsWith(FALLBACK_PREFIX)) {
            return try {
                String(decodeBase64(stored.removePrefix(FALLBACK_PREFIX)), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                ""
            }
        }
        if (!stored.startsWith(CIPHER_PREFIX)) {
            return stored
        }
        val key = getOrCreateKeystoreKey() ?: return ""
        return try {
            val combined = decodeBase64(stored.removePrefix(CIPHER_PREFIX))
            val ivLength = combined[0].toInt() and 0xFF
            if (ivLength < 12 || combined.size <= 1 + ivLength) return ""
            val iv = combined.copyOfRange(1, 1 + ivLength)
            val ciphertext = combined.copyOfRange(1 + ivLength, combined.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return encodeBase64(bytes)
    }

    fun hashPin(pin: String, saltBase64: String): String {
        val salt = decodeBase64(saltBase64)
        val spec = PBEKeySpec(pin.toCharArray(), salt, PIN_ITERATIONS, 256)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            val derived = factory.generateSecret(spec).encoded
            encodeBase64(derived)
        } finally {
            spec.clearPassword()
        }
    }

    fun verifyPin(candidatePin: String, saltBase64: String, expectedHashBase64: String): Boolean {
        if (candidatePin.isEmpty() || saltBase64.isEmpty() || expectedHashBase64.isEmpty()) return false
        return try {
            val candidateHash = decodeBase64(hashPin(candidatePin, saltBase64))
            val expectedHash = decodeBase64(expectedHashBase64)
            MessageDigest.isEqual(candidateHash, expectedHash)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Encrypts backup JSON with a user passphrase (AES-256-GCM + PBKDF2 key derivation)
     * so encrypted `.fgbackup` snapshots can be safely stored on Google Drive and restored on any device.
     */
    fun encryptPortableBackup(jsonPayload: String, passphrase: String): ByteArray {
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val secretKey = derivePortableKey(passphrase, salt)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(jsonPayload.toByteArray(StandardCharsets.UTF_8))
        val header = BACKUP_MAGIC.toByteArray(StandardCharsets.UTF_8)
        return ByteArray(header.size + salt.size + iv.size + ciphertext.size).apply {
            var offset = 0
            System.arraycopy(header, 0, this, offset, header.size); offset += header.size
            System.arraycopy(salt, 0, this, offset, salt.size); offset += salt.size
            System.arraycopy(iv, 0, this, offset, iv.size); offset += iv.size
            System.arraycopy(ciphertext, 0, this, offset, ciphertext.size)
        }
    }

    fun decryptPortableBackup(blob: ByteArray, passphrase: String): String? {
        val header = BACKUP_MAGIC.toByteArray(StandardCharsets.UTF_8)
        if (blob.size <= header.size + 16 + 12 + 16) return null
        for (i in header.indices) {
            if (blob[i] != header[i]) return null
        }
        return try {
            var offset = header.size
            val salt = blob.copyOfRange(offset, offset + 16); offset += 16
            val iv = blob.copyOfRange(offset, offset + 12); offset += 12
            val ciphertext = blob.copyOfRange(offset, blob.size)
            val secretKey = derivePortableKey(passphrase, salt)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun derivePortableKey(passphrase: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, BACKUP_ITERATIONS, 256)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun encodeBase64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decodeBase64(text: String): ByteArray =
        Base64.decode(text, Base64.NO_WRAP)

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "focusguard_master_aes256_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val GCM_TAG_BITS = 128
        private const val PIN_ITERATIONS = 65_536
        private const val BACKUP_ITERATIONS = 65_536
        private const val CIPHER_PREFIX = "fg_aes256:"
        private const val FALLBACK_PREFIX = "fg_local:"
        private const val BACKUP_MAGIC = "FGBK01"
    }
}
