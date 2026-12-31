package com.pocketvault.app.data.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class BackupAccount(
    val id: String,
    val externalId: String? = null,
    val name: String,
    val institution: String,
    val type: String,
    val balanceCents: Long,
    val currency: String = "USD",
    val lastSyncedEpochMs: Long? = null,
    val isSample: Boolean = false,
)

@Serializable
data class BackupCategory(
    val id: String,
    val name: String,
    val colorHex: Long,
    val isIncome: Boolean = false,
    val isTransfer: Boolean = false,
    val isSystem: Boolean = true,
)

@Serializable
data class BackupTransaction(
    val id: String,
    val externalId: String? = null,
    val fingerprint: String,
    val accountId: String,
    val postedDate: String,
    val amountCents: Long,
    val merchant: String,
    val rawDescription: String,
    val categoryId: String,
    val isTransfer: Boolean = false,
    val isRecurring: Boolean = false,
    val notes: String = "",
    val importBatchId: String? = null,
    val isSample: Boolean = false,
)

@Serializable
data class BackupHolding(
    val id: String,
    val accountId: String,
    val symbol: String,
    val name: String,
    val shares: Double,
    val costBasisCents: Long? = null,
    val marketValueCents: Long,
    val assetClass: String = "US Equity",
    val updatedEpochMs: Long,
    val isSample: Boolean = false,
)

@Serializable
data class BackupBalanceSnapshot(
    val id: String,
    val accountId: String,
    val snapshotDate: String,
    val balanceCents: Long,
    val isSample: Boolean = false,
)

@Serializable
data class BackupCategoryRule(
    val id: String,
    val name: String,
    val pattern: String,
    val matchType: String,
    val categoryId: String,
    val priority: Int = 50,
    val isBuiltIn: Boolean = false,
)

@Serializable
data class BackupBudget(
    val id: String,
    val categoryId: String,
    val monthlyLimitCents: Long,
    val alertThresholdPercent: Int = 80,
)

@Serializable
data class BackupImportBatch(
    val id: String,
    val fileName: String,
    val sourceType: String,
    val importedAtEpochMs: Long,
    val rowCount: Int,
    val duplicateCount: Int,
)

@Serializable
data class VaultBackupSnapshot(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val accounts: List<BackupAccount> = emptyList(),
    val categories: List<BackupCategory> = emptyList(),
    val transactions: List<BackupTransaction> = emptyList(),
    val holdings: List<BackupHolding> = emptyList(),
    val balanceSnapshots: List<BackupBalanceSnapshot> = emptyList(),
    val categoryRules: List<BackupCategoryRule> = emptyList(),
    val budgets: List<BackupBudget> = emptyList(),
    val importBatches: List<BackupImportBatch> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}

/**
 * Portable, device-independent encrypted backup codec for PocketVault.
 *
 * Wire format:
 *   [0..3]   Magic bytes: "PVBK"
 *   [4]      Envelope version: 1
 *   [5..8]   PBKDF2 iteration count (big-endian Int)
 *   [9..40]  32-byte random salt
 *   [41..52] 12-byte random AES-GCM IV
 *   [53..]   AES-256-GCM ciphertext + 128-bit auth tag over GZIP(UTF-8 JSON),
 *            with bytes [0..52] authenticated as AAD.
 */
object VaultBackupCodec {
    const val MIN_PASSWORD_LENGTH = 6
    private val MAGIC = byteArrayOf('P'.code.toByte(), 'V'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    private const val ENVELOPE_VERSION: Byte = 1
    private const val DEFAULT_ITERATIONS = 120_000
    private const val SALT_BYTES = 32
    private const val IV_BYTES = 12
    private const val HEADER_BYTES = 4 + 1 + 4 + SALT_BYTES + IV_BYTES // 53 bytes
    private const val GCM_TAG_BITS = 128

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encrypt(snapshot: VaultBackupSnapshot, password: CharArray): ByteArray {
        require(password.size >= MIN_PASSWORD_LENGTH) {
            "Backup password must be at least $MIN_PASSWORD_LENGTH characters."
        }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }

        val header = ByteBuffer.allocate(HEADER_BYTES)
            .put(MAGIC)
            .put(ENVELOPE_VERSION)
            .putInt(DEFAULT_ITERATIONS)
            .put(salt)
            .put(iv)
            .array()

        val keyBytes = deriveKey(password, salt, DEFAULT_ITERATIONS)
        return try {
            val plaintextJson = json.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
            val compressed = gzip(plaintextJson)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(header)
            val ciphertext = cipher.doFinal(compressed)

            ByteBuffer.allocate(header.size + ciphertext.size)
                .put(header)
                .put(ciphertext)
                .array()
        } finally {
            keyBytes.fill(0)
        }
    }

    fun decrypt(encryptedBytes: ByteArray, password: CharArray): VaultBackupSnapshot {
        require(password.isNotEmpty()) { "Enter your backup password." }
        if (encryptedBytes.size <= HEADER_BYTES + 16) {
            throw IllegalArgumentException("Backup file is empty or invalid.")
        }

        val header = encryptedBytes.copyOfRange(0, HEADER_BYTES)
        for (i in MAGIC.indices) {
            if (header[i] != MAGIC[i]) {
                throw IllegalArgumentException("This file is not a portable PocketVault backup (.pvbackup).")
            }
        }
        val version = header[4]
        if (version != ENVELOPE_VERSION) {
            throw IllegalArgumentException("Unsupported backup version ($version). Update PocketVault and try again.")
        }

        val buf = ByteBuffer.wrap(header, 5, HEADER_BYTES - 5)
        val iterations = buf.int
        if (iterations < 10_000 || iterations > 2_000_000) {
            throw IllegalArgumentException("Backup header is corrupted.")
        }
        val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
        val iv = ByteArray(IV_BYTES).also { buf.get(it) }

        val keyBytes = deriveKey(password, salt, iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(header)
            val compressed = try {
                cipher.doFinal(encryptedBytes, HEADER_BYTES, encryptedBytes.size - HEADER_BYTES)
            } catch (_: AEADBadTagException) {
                throw IllegalArgumentException("Incorrect backup password or corrupted backup file.")
            }
            val jsonText = gunzip(compressed).toString(Charsets.UTF_8)
            json.decodeFromString<VaultBackupSnapshot>(jsonText)
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun gzip(data: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(data) }
        return baos.toByteArray()
    }

    private fun gunzip(data: ByteArray): ByteArray {
        return GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
    }
}
