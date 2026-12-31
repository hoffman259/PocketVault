package com.pocketvault.app.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultBackupCodecTest {

    private fun sampleSnapshot(): VaultBackupSnapshot = VaultBackupSnapshot(
        createdAtEpochMs = 1_767_139_200_000L,
        accounts = listOf(
            BackupAccount(
                id = "acct_1",
                externalId = "sfin_acct_1",
                name = "Main Checking",
                institution = "Chase",
                type = "CHECKING",
                balanceCents = 1234567L,
                currency = "USD",
                lastSyncedEpochMs = 1_767_139_000_000L,
                isSample = false,
            ),
        ),
        categories = listOf(
            BackupCategory(
                id = "cat_groceries",
                name = "Groceries",
                colorHex = 0xFF4CAF50L,
                isIncome = false,
                isTransfer = false,
                isSystem = true,
            ),
        ),
        transactions = listOf(
            BackupTransaction(
                id = "tx_1",
                externalId = "sfin_tx_1",
                fingerprint = "fp_abc123",
                accountId = "acct_1",
                postedDate = "2026-12-20",
                amountCents = -8425L,
                merchant = "Trader Joe's",
                rawDescription = "TRADER JOES #123",
                categoryId = "cat_groceries",
                isTransfer = false,
                isRecurring = false,
                notes = "Weekly groceries",
                importBatchId = "imp_1",
                isSample = false,
            ),
        ),
        holdings = listOf(
            BackupHolding(
                id = "hold_1",
                accountId = "acct_1",
                symbol = "VTI",
                name = "Vanguard Total Stock Market ETF",
                shares = 125.5,
                costBasisCents = 2500000L,
                marketValueCents = 3450000L,
                assetClass = "US Equity",
                updatedEpochMs = 1_767_139_000_000L,
                isSample = false,
            ),
        ),
        balanceSnapshots = listOf(
            BackupBalanceSnapshot(
                id = "snap_1",
                accountId = "acct_1",
                snapshotDate = "2026-12-20",
                balanceCents = 1234567L,
                isSample = false,
            ),
        ),
        categoryRules = listOf(
            BackupCategoryRule(
                id = "rule_1",
                name = "Auto: Trader Joe's",
                pattern = "Trader Joe",
                matchType = "CONTAINS",
                categoryId = "cat_groceries",
                priority = 100,
                isBuiltIn = false,
            ),
        ),
        budgets = listOf(
            BackupBudget(
                id = "budget_1",
                categoryId = "cat_groceries",
                monthlyLimitCents = 80000L,
                alertThresholdPercent = 80,
            ),
        ),
        importBatches = listOf(
            BackupImportBatch(
                id = "imp_1",
                fileName = "chase_dec_2026.pdf",
                sourceType = "PDF",
                importedAtEpochMs = 1_767_139_000_000L,
                rowCount = 42,
                duplicateCount = 3,
            ),
        ),
        settings = mapOf(
            "simplefin_access_url" to "https://user:pass@beta-bridge.simplefin.org/simplefin",
            "adp_paystub_summaries" to """[{"year":2026,"grossYtdCents":15000000}]""",
            "tax_form_summaries" to """[{"id":"w2_2025","taxYear":2025}]""",
        ),
    )

    @Test
    fun encryptAndDecryptRoundTripPreservesAllData() {
        val original = sampleSnapshot()
        val encrypted = VaultBackupCodec.encrypt(original, "Transfer2026!".toCharArray())
        val restored = VaultBackupCodec.decrypt(encrypted, "Transfer2026!".toCharArray())
        assertEquals(original, restored)
    }

    @Test
    fun decryptWithWrongPasswordFailsClearly() {
        val encrypted = VaultBackupCodec.encrypt(sampleSnapshot(), "CorrectPass123".toCharArray())
        val err = assertThrows(IllegalArgumentException::class.java) {
            VaultBackupCodec.decrypt(encrypted, "WrongPass123".toCharArray())
        }
        assertTrue(err.message.orEmpty().contains("Incorrect backup password", ignoreCase = true))
    }

    @Test
    fun decryptTamperedBytesFailsClearly() {
        val encrypted = VaultBackupCodec.encrypt(sampleSnapshot(), "CorrectPass123".toCharArray())
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 0xFF).toByte()
        assertThrows(IllegalArgumentException::class.java) {
            VaultBackupCodec.decrypt(encrypted, "CorrectPass123".toCharArray())
        }
    }

    @Test
    fun encryptRejectsShortPassword() {
        assertThrows(IllegalArgumentException::class.java) {
            VaultBackupCodec.encrypt(sampleSnapshot(), "12345".toCharArray())
        }
    }
}
