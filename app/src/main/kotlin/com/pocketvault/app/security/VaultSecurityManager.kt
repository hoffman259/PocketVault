package com.pocketvault.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Manages passphrase key derivation (PBKDF2WithHmacSHA256) for SQLCipher and optional
 * Android Keystore wrapping so biometric unlock can release the derived DB key without
 * storing any plaintext passphrase on disk.
 */
class VaultSecurityManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isVaultInitialized(): Boolean =
        isBiometricWrappedKeyAvailable() || (prefs.contains(KEY_SALT) && prefs.contains(KEY_VERIFIER))

    fun isBiometricWrappedKeyAvailable(): Boolean =
        prefs.contains(KEY_WRAPPED_DB_KEY) && prefs.contains(KEY_WRAPPED_IV)

    /**
     * Initializes a passwordless, fingerprint-only vault using a random 256-bit SQLCipher key
     * wrapped by an Android Keystore AES-256-GCM hardware-backed key.
     */
    fun setupFingerprintOnlyVault(): ByteArray {
        val dbKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        enableBiometricKeyWrap(dbKey)
        return dbKey
    }

    /**
     * Initializes a brand-new vault passphrase and returns the 32-byte derived SQLCipher key.
     */
    fun setupPassphrase(passphrase: CharArray): ByteArray {
        require(passphrase.size >= MIN_PASSPHRASE_LENGTH) {
            "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters"
        }
        val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val dbKey = deriveKey(passphrase, salt)
        val verifier = sha256(dbKey + VERIFIER_DOMAIN)

        prefs.edit()
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_VERIFIER, Base64.encodeToString(verifier, Base64.NO_WRAP))
            .remove(KEY_WRAPPED_DB_KEY)
            .remove(KEY_WRAPPED_IV)
            .apply()

        return dbKey
    }

    /**
     * Verifies the passphrase against the stored verifier and returns the 32-byte SQLCipher key,
     * or null if the passphrase is incorrect.
     */
    fun verifyAndDeriveKey(passphrase: CharArray): ByteArray? {
        val saltB64 = prefs.getString(KEY_SALT, null) ?: return null
        val verifierB64 = prefs.getString(KEY_VERIFIER, null) ?: return null
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expected = Base64.decode(verifierB64, Base64.NO_WRAP)

        val candidate = deriveKey(passphrase, salt)
        val candidateVerifier = sha256(candidate + VERIFIER_DOMAIN)
        return if (MessageDigest.isEqual(candidateVerifier, expected)) {
            candidate
        } else {
            candidate.fill(0)
            null
        }
    }

    /**
     * Stores an Android Keystore AES-GCM wrapped copy of the SQLCipher key for biometric unlock.
     */
    fun enableBiometricKeyWrap(dbKey: ByteArray) {
        val keyStoreKey = getOrCreateKeystoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keyStoreKey)
        val encrypted = cipher.doFinal(dbKey)
        prefs.edit()
            .putString(KEY_WRAPPED_DB_KEY, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_WRAPPED_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    fun disableBiometricKeyWrap() {
        prefs.edit()
            .remove(KEY_WRAPPED_DB_KEY)
            .remove(KEY_WRAPPED_IV)
            .apply()
    }

    /**
     * Unwraps the SQLCipher key after biometric authentication succeeds.
     */
    fun unwrapBiometricKey(): ByteArray? {
        val wrappedB64 = prefs.getString(KEY_WRAPPED_DB_KEY, null) ?: return null
        val ivB64 = prefs.getString(KEY_WRAPPED_IV, null) ?: return null
        return runCatching {
            val keyStoreKey = getOrCreateKeystoreKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, keyStoreKey, GCMParameterSpec(128, iv))
            cipher.doFinal(Base64.decode(wrappedB64, Base64.NO_WRAP))
        }.getOrNull()
    }

    fun clearAllSecurityState() {
        prefs.edit().clear().apply()
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    companion object {
        const val MIN_PASSPHRASE_LENGTH = 6
        private const val PREFS_NAME = "pocketvault_security_meta"
        private const val KEY_SALT = "kdf_salt"
        private const val KEY_VERIFIER = "kdf_verifier"
        private const val KEY_WRAPPED_DB_KEY = "bio_wrapped_key"
        private const val KEY_WRAPPED_IV = "bio_wrapped_iv"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "pocketvault_bio_wrap_key"
        private const val KDF_ITERATIONS = 120_000
        private val VERIFIER_DOMAIN = "pocketvault-verifier-v1".toByteArray(Charsets.UTF_8)

        fun deriveKey(passphrase: CharArray, salt: ByteArray): ByteArray {
            val spec = PBEKeySpec(passphrase, salt, KDF_ITERATIONS, 256)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return try {
                factory.generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }

        fun sha256(input: ByteArray): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(input)
    }
}
