package com.pocketvault.app.data.db

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import com.pocketvault.app.data.backup.BackupAccount
import com.pocketvault.app.data.backup.BackupBalanceSnapshot
import com.pocketvault.app.data.backup.BackupBudget
import com.pocketvault.app.data.backup.BackupCategory
import com.pocketvault.app.data.backup.BackupCategoryRule
import com.pocketvault.app.data.backup.BackupHolding
import com.pocketvault.app.data.backup.BackupImportBatch
import com.pocketvault.app.data.backup.BackupTransaction
import com.pocketvault.app.data.backup.VaultBackupSnapshot
import com.pocketvault.app.data.model.Account
import com.pocketvault.app.data.model.AccountType
import com.pocketvault.app.data.model.BalanceSnapshot
import com.pocketvault.app.data.model.Budget
import com.pocketvault.app.data.model.Category
import com.pocketvault.app.data.model.CategoryRule
import com.pocketvault.app.data.model.DefaultCategories
import com.pocketvault.app.data.model.Holding
import com.pocketvault.app.data.model.ImportBatch
import com.pocketvault.app.data.model.ImportSourceType
import com.pocketvault.app.data.model.RuleMatchType
import com.pocketvault.app.data.model.Transaction
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper
import java.io.File
import java.time.LocalDate

/**
 * SQLCipher-encrypted local SQLite database for PocketVault.
 * Every table, credential, and financial record is encrypted on disk using AES-256.
 */
class VaultDatabase(
    context: Context,
    passphraseKey: ByteArray,
) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    passphraseKey,
    null,
    DB_VERSION,
    0,
    null,
    null,
    false,
) {
    private val appContext = context.applicationContext

    init {
        System.loadLibrary("sqlcipher")
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE accounts (
                id TEXT PRIMARY KEY,
                external_id TEXT UNIQUE,
                name TEXT NOT NULL,
                institution TEXT NOT NULL,
                type TEXT NOT NULL,
                balance_cents INTEGER NOT NULL,
                currency TEXT NOT NULL DEFAULT 'USD',
                last_synced_ms INTEGER,
                is_sample INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE categories (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                color_hex INTEGER NOT NULL,
                is_income INTEGER NOT NULL DEFAULT 0,
                is_transfer INTEGER NOT NULL DEFAULT 0,
                is_system INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE transactions (
                id TEXT PRIMARY KEY,
                external_id TEXT UNIQUE,
                fingerprint TEXT NOT NULL,
                account_id TEXT NOT NULL,
                posted_date TEXT NOT NULL,
                amount_cents INTEGER NOT NULL,
                merchant TEXT NOT NULL,
                raw_description TEXT NOT NULL,
                category_id TEXT NOT NULL,
                is_transfer INTEGER NOT NULL DEFAULT 0,
                is_recurring INTEGER NOT NULL DEFAULT 0,
                notes TEXT NOT NULL DEFAULT '',
                import_batch_id TEXT,
                is_sample INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_tx_date ON transactions(posted_date)")
        db.execSQL("CREATE INDEX idx_tx_account ON transactions(account_id)")
        db.execSQL("CREATE INDEX idx_tx_category ON transactions(category_id)")
        db.execSQL("CREATE INDEX idx_tx_fingerprint ON transactions(fingerprint)")

        db.execSQL(
            """
            CREATE TABLE holdings (
                id TEXT PRIMARY KEY,
                account_id TEXT NOT NULL,
                symbol TEXT NOT NULL,
                name TEXT NOT NULL,
                shares REAL NOT NULL,
                cost_basis_cents INTEGER,
                market_value_cents INTEGER NOT NULL,
                asset_class TEXT NOT NULL DEFAULT 'US Equity',
                updated_ms INTEGER NOT NULL,
                is_sample INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE balance_snapshots (
                id TEXT PRIMARY KEY,
                account_id TEXT NOT NULL,
                snapshot_date TEXT NOT NULL,
                balance_cents INTEGER NOT NULL,
                is_sample INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_snap_date ON balance_snapshots(snapshot_date)")

        db.execSQL(
            """
            CREATE TABLE category_rules (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                pattern TEXT NOT NULL,
                match_type TEXT NOT NULL,
                category_id TEXT NOT NULL,
                priority INTEGER NOT NULL DEFAULT 50,
                is_built_in INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE budgets (
                id TEXT PRIMARY KEY,
                category_id TEXT NOT NULL UNIQUE,
                monthly_limit_cents INTEGER NOT NULL,
                alert_threshold_pct INTEGER NOT NULL DEFAULT 80
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE import_batches (
                id TEXT PRIMARY KEY,
                file_name TEXT NOT NULL,
                source_type TEXT NOT NULL,
                imported_at_ms INTEGER NOT NULL,
                row_count INTEGER NOT NULL,
                duplicate_count INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE vault_settings (
                setting_key TEXT PRIMARY KEY,
                setting_value TEXT NOT NULL
            )
            """.trimIndent(),
        )

        seedDefaultCategories(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 initial schema
    }

    private fun seedDefaultCategories(db: SQLiteDatabase) {
        for (cat in DefaultCategories.all) {
            val cv = ContentValues().apply {
                put("id", cat.id)
                put("name", cat.name)
                put("color_hex", cat.colorHex)
                put("is_income", if (cat.isIncome) 1 else 0)
                put("is_transfer", if (cat.isTransfer) 1 else 0)
                put("is_system", if (cat.isSystem) 1 else 0)
            }
            db.insertWithOnConflict("categories", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    fun getDatabaseFile(): File = appContext.getDatabasePath(DB_NAME)

    // --- Accounts ---
    fun getAllAccounts(): List<Account> = readableDatabase.rawQuery(
        "SELECT id, external_id, name, institution, type, balance_cents, currency, last_synced_ms, is_sample FROM accounts ORDER BY type, name",
        emptyArray(),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    Account(
                        id = cursor.getString(0),
                        externalId = cursor.getStringOrNull(1),
                        name = cursor.getString(2),
                        institution = cursor.getString(3),
                        type = AccountType.fromString(cursor.getString(4)),
                        balanceCents = cursor.getLong(5),
                        currency = cursor.getString(6),
                        lastSyncedEpochMs = cursor.getLongOrNull(7),
                        isSample = cursor.getInt(8) == 1,
                    ),
                )
            }
        }
    }

    fun upsertAccount(account: Account) {
        val cv = ContentValues().apply {
            put("id", account.id)
            put("external_id", account.externalId)
            put("name", account.name)
            put("institution", account.institution)
            put("type", account.type.name)
            put("balance_cents", account.balanceCents)
            put("currency", account.currency)
            put("last_synced_ms", account.lastSyncedEpochMs)
            put("is_sample", if (account.isSample) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("accounts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // --- Categories ---
    fun getAllCategories(): List<Category> = readableDatabase.rawQuery(
        "SELECT id, name, color_hex, is_income, is_transfer, is_system FROM categories ORDER BY name",
        emptyArray(),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    Category(
                        id = cursor.getString(0),
                        name = cursor.getString(1),
                        colorHex = cursor.getLong(2),
                        isIncome = cursor.getInt(3) == 1,
                        isTransfer = cursor.getInt(4) == 1,
                        isSystem = cursor.getInt(5) == 1,
                    ),
                )
            }
        }
    }

    fun upsertCategory(category: Category) {
        val cv = ContentValues().apply {
            put("id", category.id)
            put("name", category.name)
            put("color_hex", category.colorHex)
            put("is_income", if (category.isIncome) 1 else 0)
            put("is_transfer", if (category.isTransfer) 1 else 0)
            put("is_system", if (category.isSystem) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("categories", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteCategory(
        categoryId: String,
        fallbackCategoryId: String = DefaultCategories.UNCATEGORIZED,
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply { put("category_id", fallbackCategoryId) }
            db.update("transactions", cv, "category_id = ?", arrayOf(categoryId))
            db.delete("budgets", "category_id = ?", arrayOf(categoryId))
            db.delete("category_rules", "category_id = ?", arrayOf(categoryId))
            db.delete("categories", "id = ?", arrayOf(categoryId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // --- Transactions ---
    fun getAllTransactions(): List<Transaction> = readableDatabase.rawQuery(
        """
        SELECT id, external_id, fingerprint, account_id, posted_date, amount_cents,
               merchant, raw_description, category_id, is_transfer, is_recurring,
               notes, import_batch_id, is_sample
        FROM transactions
        ORDER BY posted_date DESC, id DESC
        """.trimIndent(),
        emptyArray(),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    Transaction(
                        id = cursor.getString(0),
                        externalId = cursor.getStringOrNull(1),
                        fingerprint = cursor.getString(2),
                        accountId = cursor.getString(3),
                        postedDate = LocalDate.parse(cursor.getString(4)),
                        amountCents = cursor.getLong(5),
                        merchant = cursor.getString(6),
                        rawDescription = cursor.getString(7),
                        categoryId = cursor.getString(8),
                        isTransfer = cursor.getInt(9) == 1,
                        isRecurring = cursor.getInt(10) == 1,
                        notes = cursor.getString(11),
                        importBatchId = cursor.getStringOrNull(12),
                        isSample = cursor.getInt(13) == 1,
                    ),
                )
            }
        }
    }

    fun getExistingTransactionFingerprints(): Set<String> = readableDatabase.rawQuery(
        "SELECT fingerprint FROM transactions",
        emptyArray(),
    ).use { cursor ->
        buildSet {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    fun getExistingExternalIds(): Set<String> = readableDatabase.rawQuery(
        "SELECT external_id FROM transactions WHERE external_id IS NOT NULL",
        emptyArray(),
    ).use { cursor ->
        buildSet {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    fun insertTransactions(transactions: List<Transaction>): Int {
        if (transactions.isEmpty()) return 0
        val db = writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            for (tx in transactions) {
                val cv = ContentValues().apply {
                    put("id", tx.id)
                    put("external_id", tx.externalId)
                    put("fingerprint", tx.fingerprint)
                    put("account_id", tx.accountId)
                    put("posted_date", tx.postedDate.toString())
                    put("amount_cents", tx.amountCents)
                    put("merchant", tx.merchant)
                    put("raw_description", tx.rawDescription)
                    put("category_id", tx.categoryId)
                    put("is_transfer", if (tx.isTransfer) 1 else 0)
                    put("is_recurring", if (tx.isRecurring) 1 else 0)
                    put("notes", tx.notes)
                    put("import_batch_id", tx.importBatchId)
                    put("is_sample", if (tx.isSample) 1 else 0)
                }
                val rowId = db.insertWithOnConflict("transactions", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
                if (rowId != -1L) inserted++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return inserted
    }

    fun updateTransactionCategory(transactionId: String, categoryId: String, isTransfer: Boolean) {
        val cv = ContentValues().apply {
            put("category_id", categoryId)
            put("is_transfer", if (isTransfer) 1 else 0)
        }
        writableDatabase.update("transactions", cv, "id = ?", arrayOf(transactionId))
    }

    // --- Holdings ---
    fun getAllHoldings(): List<Holding> = readableDatabase.rawQuery(
        "SELECT id, account_id, symbol, name, shares, cost_basis_cents, market_value_cents, asset_class, updated_ms, is_sample FROM holdings ORDER BY market_value_cents DESC",
        emptyArray(),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    Holding(
                        id = cursor.getString(0),
                        accountId = cursor.getString(1),
                        symbol = cursor.getString(2),
                        name = cursor.getString(3),
                        shares = cursor.getDouble(4),
                        costBasisCents = cursor.getLongOrNull(5),
                        marketValueCents = cursor.getLong(6),
                        assetClass = cursor.getString(7),
                        updatedEpochMs = cursor.getLong(8),
                        isSample = cursor.getInt(9) == 1,
                    ),
                )
            }
        }
    }

    fun upsertHoldings(holdings: List<Holding>) {
        if (holdings.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (h in holdings) {
                val cv = ContentValues().apply {
                    put("id", h.id)
                    put("account_id", h.accountId)
                    put("symbol", h.symbol)
                    put("name", h.name)
                    put("shares", h.shares)
                    put("cost_basis_cents", h.costBasisCents)
                    put("market_value_cents", h.marketValueCents)
                    put("asset_class", h.assetClass)
                    put("updated_ms", h.updatedEpochMs)
                    put("is_sample", if (h.isSample) 1 else 0)
                }
                db.insertWithOnConflict("holdings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // --- Balance Snapshots ---
    fun getAllBalanceSnapshots(): List<BalanceSnapshot> = readableDatabase.rawQuery(
        "SELECT id, account_id, snapshot_date, balance_cents, is_sample FROM balance_snapshots ORDER BY snapshot_date ASC",
        emptyArray(),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    BalanceSnapshot(
                        id = cursor.getString(0),
                        accountId = cursor.getString(1),
                        snapshotDate = LocalDate.parse(cursor.getString(2)),
                        balanceCents = cursor.getLong(3),
                        isSample = cursor.getInt(4) == 1,
                    ),
                )
            }
        }
    }

    fun upsertBalanceSnapshots(snapshots: List<BalanceSnapshot>) {
        if (snapshots.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (s in snapshots) {
                val cv = ContentValues().apply {
                    put("id", s.id)
                    put("account_id", s.accountId)
                    put("snapshot_date", s.snapshotDate.toString())
                    put("balance_cents", s.balanceCents)
                    put("is_sample", if (s.isSample) 1 else 0)
                }
                db.insertWithOnConflict("balance_snapshots", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // --- Category Rules ---
    fun getAllRules(): List<CategoryRule> = readableDatabase.rawQuery(
        "SELECT id, name, pattern, match_type, category_id, priority, is_built_in FROM category_rules ORDER BY priority DESC, name ASC",
        emptyArray(),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    CategoryRule(
                        id = cursor.getString(0),
                        name = cursor.getString(1),
                        pattern = cursor.getString(2),
                        matchType = RuleMatchType.fromString(cursor.getString(3)),
                        categoryId = cursor.getString(4),
                        priority = cursor.getInt(5),
                        isBuiltIn = cursor.getInt(6) == 1,
                    ),
                )
            }
        }
    }

    fun upsertRule(rule: CategoryRule) {
        val cv = ContentValues().apply {
            put("id", rule.id)
            put("name", rule.name)
            put("pattern", rule.pattern)
            put("match_type", rule.matchType.name)
            put("category_id", rule.categoryId)
            put("priority", rule.priority)
            put("is_built_in", if (rule.isBuiltIn) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("category_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteRule(ruleId: String) {
        writableDatabase.delete("category_rules", "id = ?", arrayOf(ruleId))
    }

    // --- Budgets ---
    fun getAllBudgets(): List<Budget> = readableDatabase.rawQuery(
        "SELECT id, category_id, monthly_limit_cents, alert_threshold_pct FROM budgets",
        emptyArray(),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    Budget(
                        id = cursor.getString(0),
                        categoryId = cursor.getString(1),
                        monthlyLimitCents = cursor.getLong(2),
                        alertThresholdPercent = cursor.getInt(3),
                    ),
                )
            }
        }
    }

    fun upsertBudget(budget: Budget) {
        val cv = ContentValues().apply {
            put("id", budget.id)
            put("category_id", budget.categoryId)
            put("monthly_limit_cents", budget.monthlyLimitCents)
            put("alert_threshold_pct", budget.alertThresholdPercent)
        }
        writableDatabase.insertWithOnConflict("budgets", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteBudget(budgetId: String) {
        writableDatabase.delete("budgets", "id = ?", arrayOf(budgetId))
    }

    // --- Import Batches ---
    fun getAllImportBatches(): List<ImportBatch> = readableDatabase.rawQuery(
        "SELECT id, file_name, source_type, imported_at_ms, row_count, duplicate_count FROM import_batches ORDER BY imported_at_ms DESC",
        emptyArray(),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    ImportBatch(
                        id = cursor.getString(0),
                        fileName = cursor.getString(1),
                        sourceType = ImportSourceType.fromString(cursor.getString(2)),
                        importedAtEpochMs = cursor.getLong(3),
                        rowCount = cursor.getInt(4),
                        duplicateCount = cursor.getInt(5),
                    ),
                )
            }
        }
    }

    fun insertImportBatch(batch: ImportBatch) {
        val cv = ContentValues().apply {
            put("id", batch.id)
            put("file_name", batch.fileName)
            put("source_type", batch.sourceType.name)
            put("imported_at_ms", batch.importedAtEpochMs)
            put("row_count", batch.rowCount)
            put("duplicate_count", batch.duplicateCount)
        }
        writableDatabase.insertWithOnConflict("import_batches", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteTransactionsByIds(ids: Collection<String>): Int {
        if (ids.isEmpty()) return 0
        val db = writableDatabase
        var deleted = 0
        db.beginTransaction()
        try {
            for (id in ids) {
                deleted += db.delete("transactions", "id = ?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return deleted
    }

    fun deleteImportBatch(batchId: String): Int {
        val db = writableDatabase
        var deletedTxs = 0
        db.beginTransaction()
        try {
            deletedTxs = db.delete("transactions", "import_batch_id = ?", arrayOf(batchId))
            db.delete("import_batches", "id = ?", arrayOf(batchId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return deletedTxs
    }

    // --- Vault Settings ---
    fun getSetting(key: String): String? = readableDatabase.rawQuery(
        "SELECT setting_value FROM vault_settings WHERE setting_key = ?",
        arrayOf(key),
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }

    fun getAllSettings(): Map<String, String> = readableDatabase.rawQuery(
        "SELECT setting_key, setting_value FROM vault_settings",
        emptyArray(),
    ).use { cursor ->
        buildMap {
            while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1))
        }
    }

    fun putSetting(key: String, value: String) {
        val cv = ContentValues().apply {
            put("setting_key", key)
            put("setting_value", value)
        }
        writableDatabase.insertWithOnConflict("vault_settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun removeSetting(key: String) {
        writableDatabase.delete("vault_settings", "setting_key = ?", arrayOf(key))
    }

    // --- Portable Encrypted Backup Snapshot ---
    fun exportSnapshot(): VaultBackupSnapshot {
        val db = readableDatabase
        db.beginTransaction()
        return try {
            val snapshot = VaultBackupSnapshot(
                createdAtEpochMs = System.currentTimeMillis(),
                accounts = getAllAccounts().map {
                    BackupAccount(
                        id = it.id,
                        externalId = it.externalId,
                        name = it.name,
                        institution = it.institution,
                        type = it.type.name,
                        balanceCents = it.balanceCents,
                        currency = it.currency,
                        lastSyncedEpochMs = it.lastSyncedEpochMs,
                        isSample = it.isSample,
                    )
                },
                categories = getAllCategories().map {
                    BackupCategory(
                        id = it.id,
                        name = it.name,
                        colorHex = it.colorHex,
                        isIncome = it.isIncome,
                        isTransfer = it.isTransfer,
                        isSystem = it.isSystem,
                    )
                },
                transactions = getAllTransactions().map {
                    BackupTransaction(
                        id = it.id,
                        externalId = it.externalId,
                        fingerprint = it.fingerprint,
                        accountId = it.accountId,
                        postedDate = it.postedDate.toString(),
                        amountCents = it.amountCents,
                        merchant = it.merchant,
                        rawDescription = it.rawDescription,
                        categoryId = it.categoryId,
                        isTransfer = it.isTransfer,
                        isRecurring = it.isRecurring,
                        notes = it.notes,
                        importBatchId = it.importBatchId,
                        isSample = it.isSample,
                    )
                },
                holdings = getAllHoldings().map {
                    BackupHolding(
                        id = it.id,
                        accountId = it.accountId,
                        symbol = it.symbol,
                        name = it.name,
                        shares = it.shares,
                        costBasisCents = it.costBasisCents,
                        marketValueCents = it.marketValueCents,
                        assetClass = it.assetClass,
                        updatedEpochMs = it.updatedEpochMs,
                        isSample = it.isSample,
                    )
                },
                balanceSnapshots = getAllBalanceSnapshots().map {
                    BackupBalanceSnapshot(
                        id = it.id,
                        accountId = it.accountId,
                        snapshotDate = it.snapshotDate.toString(),
                        balanceCents = it.balanceCents,
                        isSample = it.isSample,
                    )
                },
                categoryRules = getAllRules().map {
                    BackupCategoryRule(
                        id = it.id,
                        name = it.name,
                        pattern = it.pattern,
                        matchType = it.matchType.name,
                        categoryId = it.categoryId,
                        priority = it.priority,
                        isBuiltIn = it.isBuiltIn,
                    )
                },
                budgets = getAllBudgets().map {
                    BackupBudget(
                        id = it.id,
                        categoryId = it.categoryId,
                        monthlyLimitCents = it.monthlyLimitCents,
                        alertThresholdPercent = it.alertThresholdPercent,
                    )
                },
                importBatches = getAllImportBatches().map {
                    BackupImportBatch(
                        id = it.id,
                        fileName = it.fileName,
                        sourceType = it.sourceType.name,
                        importedAtEpochMs = it.importedAtEpochMs,
                        rowCount = it.rowCount,
                        duplicateCount = it.duplicateCount,
                    )
                },
                settings = getAllSettings(),
            )
            db.setTransactionSuccessful()
            snapshot
        } finally {
            db.endTransaction()
        }
    }

    fun restoreSnapshot(snapshot: VaultBackupSnapshot) {
        val preserveBiometric = getSetting("biometric_enabled") == "true"
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("transactions", null, null)
            db.delete("holdings", null, null)
            db.delete("balance_snapshots", null, null)
            db.delete("category_rules", null, null)
            db.delete("budgets", null, null)
            db.delete("import_batches", null, null)
            db.delete("accounts", null, null)
            db.delete("categories", null, null)
            db.delete("vault_settings", null, null)

            seedDefaultCategories(db)

            for (cat in snapshot.categories) {
                val cv = ContentValues().apply {
                    put("id", cat.id)
                    put("name", cat.name)
                    put("color_hex", cat.colorHex)
                    put("is_income", if (cat.isIncome) 1 else 0)
                    put("is_transfer", if (cat.isTransfer) 1 else 0)
                    put("is_system", if (cat.isSystem) 1 else 0)
                }
                db.insertWithOnConflict("categories", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            for (acct in snapshot.accounts) {
                val cv = ContentValues().apply {
                    put("id", acct.id)
                    put("external_id", acct.externalId)
                    put("name", acct.name)
                    put("institution", acct.institution)
                    put("type", acct.type)
                    put("balance_cents", acct.balanceCents)
                    put("currency", acct.currency)
                    put("last_synced_ms", acct.lastSyncedEpochMs)
                    put("is_sample", if (acct.isSample) 1 else 0)
                }
                db.insertWithOnConflict("accounts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            for (tx in snapshot.transactions) {
                val cv = ContentValues().apply {
                    put("id", tx.id)
                    put("external_id", tx.externalId)
                    put("fingerprint", tx.fingerprint)
                    put("account_id", tx.accountId)
                    put("posted_date", tx.postedDate)
                    put("amount_cents", tx.amountCents)
                    put("merchant", tx.merchant)
                    put("raw_description", tx.rawDescription)
                    put("category_id", tx.categoryId)
                    put("is_transfer", if (tx.isTransfer) 1 else 0)
                    put("is_recurring", if (tx.isRecurring) 1 else 0)
                    put("notes", tx.notes)
                    put("import_batch_id", tx.importBatchId)
                    put("is_sample", if (tx.isSample) 1 else 0)
                }
                db.insertWithOnConflict("transactions", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            for (h in snapshot.holdings) {
                val cv = ContentValues().apply {
                    put("id", h.id)
                    put("account_id", h.accountId)
                    put("symbol", h.symbol)
                    put("name", h.name)
                    put("shares", h.shares)
                    put("cost_basis_cents", h.costBasisCents)
                    put("market_value_cents", h.marketValueCents)
                    put("asset_class", h.assetClass)
                    put("updated_ms", h.updatedEpochMs)
                    put("is_sample", if (h.isSample) 1 else 0)
                }
                db.insertWithOnConflict("holdings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            for (s in snapshot.balanceSnapshots) {
                val cv = ContentValues().apply {
                    put("id", s.id)
                    put("account_id", s.accountId)
                    put("snapshot_date", s.snapshotDate)
                    put("balance_cents", s.balanceCents)
                    put("is_sample", if (s.isSample) 1 else 0)
                }
                db.insertWithOnConflict("balance_snapshots", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            for (r in snapshot.categoryRules) {
                val cv = ContentValues().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("pattern", r.pattern)
                    put("match_type", r.matchType)
                    put("category_id", r.categoryId)
                    put("priority", r.priority)
                    put("is_built_in", if (r.isBuiltIn) 1 else 0)
                }
                db.insertWithOnConflict("category_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            for (b in snapshot.budgets) {
                val cv = ContentValues().apply {
                    put("id", b.id)
                    put("category_id", b.categoryId)
                    put("monthly_limit_cents", b.monthlyLimitCents)
                    put("alert_threshold_pct", b.alertThresholdPercent)
                }
                db.insertWithOnConflict("budgets", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            for (batch in snapshot.importBatches) {
                val cv = ContentValues().apply {
                    put("id", batch.id)
                    put("file_name", batch.fileName)
                    put("source_type", batch.sourceType)
                    put("imported_at_ms", batch.importedAtEpochMs)
                    put("row_count", batch.rowCount)
                    put("duplicate_count", batch.duplicateCount)
                }
                db.insertWithOnConflict("import_batches", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            for ((k, v) in snapshot.settings) {
                val cv = ContentValues().apply {
                    put("setting_key", k)
                    put("setting_value", v)
                }
                db.insertWithOnConflict("vault_settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            if (preserveBiometric) {
                val cv = ContentValues().apply {
                    put("setting_key", "biometric_enabled")
                    put("setting_value", "true")
                }
                db.insertWithOnConflict("vault_settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // --- Sample Data Cleanup ---
    fun clearSampleData() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("transactions", "is_sample = 1", null)
            db.delete("holdings", "is_sample = 1", null)
            db.delete("balance_snapshots", "is_sample = 1", null)
            db.delete("accounts", "is_sample = 1", null)
            db.delete("budgets", "id LIKE 'sample_%'", null)
            db.delete("vault_settings", "setting_key = 'sample_data_loaded'", null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun Cursor.getStringOrNull(index: Int): String? =
        if (isNull(index)) null else getString(index)

    private fun Cursor.getLongOrNull(index: Int): Long? =
        if (isNull(index)) null else getLong(index)

    companion object {
        const val DB_NAME = "pocketvault_encrypted.db"
        private const val DB_VERSION = 1
    }
}
