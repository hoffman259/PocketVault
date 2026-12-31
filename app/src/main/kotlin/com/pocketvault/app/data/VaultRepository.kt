package com.pocketvault.app.data

import android.content.Context
import android.net.Uri
import com.pocketvault.app.data.backup.VaultBackupCodec
import com.pocketvault.app.data.categorizer.OllamaClient
import com.pocketvault.app.data.categorizer.RulesCategorizer
import com.pocketvault.app.data.db.VaultDatabase
import com.pocketvault.app.data.importer.AdpPaystubParser
import com.pocketvault.app.data.importer.AdpPaystubSummary
import com.pocketvault.app.data.importer.ColumnMapping
import com.pocketvault.app.data.importer.CsvExcelParser
import com.pocketvault.app.data.importer.ParsedRow
import com.pocketvault.app.data.importer.PdfStatementParser
import com.pocketvault.app.data.importer.TaxFormParser
import com.pocketvault.app.data.importer.TaxFormSummary
import com.pocketvault.app.data.importer.TransactionFingerprint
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
import com.pocketvault.app.data.model.VaultSettingsKeys
import com.pocketvault.app.data.sync.CachedMarketHistory
import com.pocketvault.app.data.sync.MarketHistoryClient
import com.pocketvault.app.data.sync.SimpleFinClient
import com.pocketvault.app.data.update.AppUpdateInfo
import com.pocketvault.app.data.update.AppUpdater
import com.pocketvault.app.domain.analytics.BudgetProgress
import com.pocketvault.app.domain.analytics.FinanceAnalyticsEngine
import com.pocketvault.app.domain.analytics.IncreasingSpendAlert
import com.pocketvault.app.domain.analytics.MonthlyCashFlow
import com.pocketvault.app.domain.analytics.MonthlyIncomeForecast
import com.pocketvault.app.domain.analytics.PortfolioSummary
import com.pocketvault.app.domain.analytics.RecurringSummary
import com.pocketvault.app.domain.analytics.SpendingBreakdown
import com.pocketvault.app.domain.analytics.Timeframe
import com.pocketvault.app.security.VaultSecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

data class VaultState(
    val isInitialized: Boolean = false,
    val isUnlocked: Boolean = false,
    val biometricAvailable: Boolean = false,
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = DefaultCategories.all,
    val transactions: List<Transaction> = emptyList(),
    val holdings: List<Holding> = emptyList(),
    val snapshots: List<BalanceSnapshot> = emptyList(),
    val userRules: List<CategoryRule> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val importBatches: List<ImportBatch> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
    val selectedTimeframe: Timeframe = Timeframe.MONTHLY,
    val spendingBreakdown: SpendingBreakdown = SpendingBreakdown(Timeframe.MONTHLY, 0L, emptyList(), emptyList()),
    val recurringSummary: RecurringSummary = RecurringSummary(),
    val increasingAlerts: List<IncreasingSpendAlert> = emptyList(),
    val cashFlow: List<MonthlyCashFlow> = emptyList(),
    val incomeForecast: MonthlyIncomeForecast = MonthlyIncomeForecast(),
    val budgetProgress: List<BudgetProgress> = emptyList(),
    val portfolio: PortfolioSummary = PortfolioSummary(0, 0, 0, 0, 0, 0, 0, 0, emptyList(), emptyList()),
    val adpPaystubsByYear: Map<Int, AdpPaystubSummary> = emptyMap(),
    val taxFormsByYear: Map<Int, List<TaxFormSummary>> = emptyMap(),
    val showMonthlyPaystubReminder: Boolean = false,
) {
    val isSimpleFinConnected: Boolean
        get() = !settings[VaultSettingsKeys.SIMPLEFIN_ACCESS_URL].isNullOrBlank()

    val isSampleDataLoaded: Boolean
        get() = settings[VaultSettingsKeys.SAMPLE_DATA_LOADED] == "true"

    val isOllamaEnabled: Boolean
        get() = settings[VaultSettingsKeys.OLLAMA_ENABLED] == "true"

    val ollamaUrl: String
        get() = settings[VaultSettingsKeys.OLLAMA_BASE_URL] ?: "http://192.168.1.100:11434"

    val ollamaModel: String
        get() = settings[VaultSettingsKeys.OLLAMA_MODEL] ?: "llama3.2"

    val githubUpdateRepo: String
        get() = settings[VaultSettingsKeys.GITHUB_UPDATE_REPO] ?: AppUpdater.DEFAULT_REPO

    val hasGithubUpdateToken: Boolean
        get() = !settings[VaultSettingsKeys.GITHUB_UPDATE_TOKEN].isNullOrBlank()
}

data class PendingImportPreview(
    val fileName: String,
    val sourceType: ImportSourceType,
    val rows: List<ParsedRow>,
    val duplicateFingerprints: Set<String>,
    val rawPdfText: String? = null,
    val headers: List<String> = emptyList(),
    val rawTabularRows: List<List<String>> = emptyList(),
    val columnMapping: ColumnMapping? = null,
    val errorMessage: String? = null,
)

data class PendingBatchImportPreview(
    val files: List<PendingImportPreview>,
) {
    val totalRows: Int get() = files.sumOf { it.rows.size }
    val totalDuplicates: Int get() = files.sumOf { it.duplicateFingerprints.size }
    val hasAnyPdf: Boolean get() = files.any { it.sourceType == ImportSourceType.PDF && !it.rawPdfText.isNullOrBlank() }
    val allRows: List<ParsedRow> get() = files.flatMap { it.rows }
}

class VaultRepository(private val appContext: Context) {

    val security = VaultSecurityManager(appContext)
    val simpleFinClient = SimpleFinClient()
    val marketHistoryClient = MarketHistoryClient()
    val ollamaClient = OllamaClient()
    val appUpdater = AppUpdater()

    private var db: VaultDatabase? = null
    private var activeKey: ByteArray? = null

    private val _state = MutableStateFlow(
        VaultState(
            isInitialized = security.isVaultInitialized(),
            isUnlocked = false,
            biometricAvailable = security.isBiometricWrappedKeyAvailable(),
        ),
    )
    val state: StateFlow<VaultState> = _state.asStateFlow()

    suspend fun setupFingerprintVault(loadSampleImmediately: Boolean = false): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val key = security.setupFingerprintOnlyVault()
                openDatabaseWithKey(key)
                db?.putSetting(VaultSettingsKeys.BIOMETRIC_ENABLED, "true")
                if (loadSampleImmediately) {
                    db?.let { SampleDataGenerator.loadInto(it) }
                }
                refreshState()
            }
        }

    suspend fun setupPassphrase(passphrase: String, loadSampleImmediately: Boolean = false): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val chars = passphrase.toCharArray()
                val key = security.setupPassphrase(chars)
                chars.fill('\u0000')
                openDatabaseWithKey(key)
                if (loadSampleImmediately) {
                    db?.let { SampleDataGenerator.loadInto(it) }
                }
                refreshState()
            }
        }

    suspend fun unlockWithPassphrase(passphrase: String): Boolean = withContext(Dispatchers.IO) {
        val chars = passphrase.toCharArray()
        val key = security.verifyAndDeriveKey(chars)
        chars.fill('\u0000')
        if (key == null) return@withContext false
        openDatabaseWithKey(key)
        refreshState()
        true
    }

    suspend fun unlockWithBiometricKey(): Boolean = withContext(Dispatchers.IO) {
        val key = security.unwrapBiometricKey() ?: return@withContext false
        openDatabaseWithKey(key)
        refreshState()
        true
    }

    fun enableBiometricUnlock(): Boolean {
        val key = activeKey ?: return false
        security.enableBiometricKeyWrap(key)
        db?.putSetting(VaultSettingsKeys.BIOMETRIC_ENABLED, "true")
        _state.value = _state.value.copy(biometricAvailable = true)
        return true
    }

    fun disableBiometricUnlock() {
        security.disableBiometricKeyWrap()
        db?.putSetting(VaultSettingsKeys.BIOMETRIC_ENABLED, "false")
        _state.value = _state.value.copy(biometricAvailable = false)
    }

    fun lockVault() {
        db?.close()
        db = null
        activeKey?.fill(0)
        activeKey = null
        _state.value = VaultState(
            isInitialized = security.isVaultInitialized(),
            isUnlocked = false,
            biometricAvailable = security.isBiometricWrappedKeyAvailable(),
        )
    }

    private fun openDatabaseWithKey(key: ByteArray) {
        db?.close()
        activeKey?.fill(0)
        activeKey = key.copyOf()
        db = VaultDatabase(appContext, key.copyOf()).also {
            // Force open immediately to verify decryption succeeds
            it.readableDatabase
        }
    }

    suspend fun setTimeframe(timeframe: Timeframe) = withContext(Dispatchers.IO) {
        _state.value = _state.value.copy(selectedTimeframe = timeframe)
        refreshState()
    }

    suspend fun refreshState() = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        // Automatically fix misclassified credit cards (e.g. Capital One Savor) already stored in DB
        val rawAccounts = database.getAllAccounts()
        val accounts = rawAccounts.map { acct ->
            val inferred = SimpleFinClient.inferAccountType(acct.name, acct.institution, hasHoldings = false)
            if (acct.type == AccountType.CHECKING && inferred == AccountType.CREDIT_CARD) {
                val fixed = acct.copy(type = AccountType.CREDIT_CARD)
                database.upsertAccount(fixed)
                fixed
            } else {
                acct
            }
        }
        val categories = database.getAllCategories()
        val batches = database.getAllImportBatches()
        val schwabAccountIds = accounts
            .filter { FinanceAnalyticsEngine.isInvestmentOrSchwabAccount(it) }
            .map { it.id }
            .toSet()
        val schwabBatchIds = batches
            .filter { it.fileName.contains("schwab", ignoreCase = true) }
            .map { it.id }
            .toSet()
        val rawTransactions = database.getAllTransactions()
        // Auto-categorize any already-imported Schwab / investment transactions into Investments
        // so they are excluded from income and cash flow immediately on unlock.
        val transactions = if (schwabAccountIds.isNotEmpty() || schwabBatchIds.isNotEmpty()) {
            rawTransactions.map { tx ->
                val isSchwabTx = tx.accountId in schwabAccountIds ||
                    (tx.importBatchId != null && tx.importBatchId in schwabBatchIds)
                if (isSchwabTx && (tx.categoryId != DefaultCategories.INVESTMENTS || !tx.isTransfer)) {
                    database.updateTransactionCategory(tx.id, DefaultCategories.INVESTMENTS, isTransfer = true)
                    tx.copy(categoryId = DefaultCategories.INVESTMENTS, isTransfer = true)
                } else {
                    tx
                }
            }
        } else {
            rawTransactions
        }
        val holdings = database.getAllHoldings()
        val snapshots = database.getAllBalanceSnapshots()
        val rules = database.getAllRules()
        val budgets = database.getAllBudgets()
        val settings = database.getAllSettings()
        val tf = _state.value.selectedTimeframe
        val today = LocalDate.now()

        val dismissedIds = settings[VaultSettingsKeys.DISMISSED_ALERT_IDS]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()

        val ignoredRecurringKeys = settings[VaultSettingsKeys.IGNORED_RECURRING_MERCHANTS]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()

        val adpPaystubsByYear = parseAdpPaystubsJson(settings[VaultSettingsKeys.ADP_PAYSTUB_SUMMARIES])
        val taxFormsByYear = parseTaxFormsJson(settings[VaultSettingsKeys.TAX_FORM_SUMMARIES])
            .groupBy { it.taxYear }
        val cachedMarket = parseMarketHistoryJson(settings[VaultSettingsKeys.MARKET_HISTORY_CACHE])
        val marketPricesBySymbol = cachedMarket.seriesBySymbol.mapValues { (_, dateStrMap) ->
            dateStrMap.entries.mapNotNull { (iso, price) ->
                runCatching { LocalDate.parse(iso) to price }.getOrNull()
            }.toMap()
        }

        val breakdown = FinanceAnalyticsEngine.computeSpendingBreakdown(transactions, categories, tf, today, accounts)
        val recurring = FinanceAnalyticsEngine.detectRecurringCharges(
            transactions = transactions,
            categories = categories,
            accounts = accounts,
            ignoredMerchantKeys = ignoredRecurringKeys,
        )
        val alerts = FinanceAnalyticsEngine.detectIncreasingSpend(transactions, categories, today, accounts)
            .filterNot { it.id in dismissedIds }
        val cashFlow = FinanceAnalyticsEngine.computeMonthlyCashFlow(transactions, categories, 12, today, accounts)
        val incomeForecast = FinanceAnalyticsEngine.forecastCurrentMonthIncome(transactions, categories, today, accounts)
        val budgetProgress = FinanceAnalyticsEngine.computeBudgetProgress(budgets, transactions, categories, today)
        val portfolio = FinanceAnalyticsEngine.computePortfolioSummary(
            accounts = accounts,
            holdings = holdings,
            snapshots = snapshots,
            transactions = transactions,
            referenceDate = today,
            categories = categories,
            marketPricesBySymbol = marketPricesBySymbol,
            adpPaystubsByYear = adpPaystubsByYear,
            taxFormsByYear = taxFormsByYear,
        )

        val currentYmStr = YearMonth.from(today).toString()
        val lastUploadYm = settings[VaultSettingsKeys.LAST_PAYSTUB_UPLOAD_YM]
        val dismissedReminderYm = settings[VaultSettingsKeys.DISMISSED_PAYSTUB_REMINDER_YM]
        // Show the 1st-of-the-month reminder until a paystub is uploaded this month or dismissed for this month
        val showPaystubReminder = lastUploadYm != currentYmStr && dismissedReminderYm != currentYmStr

        _state.value = VaultState(
            isInitialized = true,
            isUnlocked = true,
            biometricAvailable = security.isBiometricWrappedKeyAvailable(),
            accounts = accounts,
            categories = categories,
            transactions = transactions,
            holdings = holdings,
            snapshots = snapshots,
            userRules = rules,
            budgets = budgets,
            importBatches = batches,
            settings = settings,
            selectedTimeframe = tf,
            spendingBreakdown = breakdown,
            recurringSummary = recurring,
            increasingAlerts = alerts,
            cashFlow = cashFlow,
            incomeForecast = incomeForecast,
            budgetProgress = budgetProgress,
            portfolio = portfolio,
            adpPaystubsByYear = adpPaystubsByYear,
            taxFormsByYear = taxFormsByYear,
            showMonthlyPaystubReminder = showPaystubReminder,
        )
    }

    // --- Sample Data ---
    suspend fun loadSampleData() = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        SampleDataGenerator.loadInto(database)
        refreshState()
    }

    suspend fun clearSampleData() = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        database.clearSampleData()
        refreshState()
    }

    // --- SimpleFIN Bridge ---
    suspend fun connectSimpleFin(setupToken: String): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        simpleFinClient.claimSetupToken(setupToken).map { accessUrl ->
            database.putSetting(VaultSettingsKeys.SIMPLEFIN_ACCESS_URL, accessUrl)
            refreshState()
            accessUrl
        }
    }

    suspend fun disconnectSimpleFin() = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        database.removeSetting(VaultSettingsKeys.SIMPLEFIN_ACCESS_URL)
        refreshState()
    }

    suspend fun syncSimpleFin(): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        val accessUrl = database.getSetting(VaultSettingsKeys.SIMPLEFIN_ACCESS_URL)
            ?: return@withContext Result.failure(IllegalStateException("SimpleFIN is not connected"))

        simpleFinClient.fetchAccounts(accessUrl).map { payload ->
            persistSimpleFinPayload(database, payload, batchLabel = "SimpleFIN Bridge Sync", includeOldestDate = false)
        }
    }

    suspend fun syncSimpleFinFullHistory(): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        val accessUrl = database.getSetting(VaultSettingsKeys.SIMPLEFIN_ACCESS_URL)
            ?: return@withContext Result.failure(IllegalStateException("SimpleFIN is not connected"))

        simpleFinClient.fetchFullHistory(accessUrl).map { payload ->
            persistSimpleFinPayload(database, payload, batchLabel = "SimpleFIN Full History Sync", includeOldestDate = true)
        }
    }

    suspend fun sync401kHistory(targetYear: Int = LocalDate.now().year): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        val accessUrl = database.getSetting(VaultSettingsKeys.SIMPLEFIN_ACCESS_URL)
            ?: return@withContext Result.failure(IllegalStateException("SimpleFIN is not connected"))

        val accounts = database.getAllAccounts()
        val retirementAccts = accounts.filter { acct ->
            val combined = "${acct.name} ${acct.institution}".lowercase()
            acct.type == AccountType.RETIREMENT ||
                combined.contains("401k") ||
                combined.contains("401(k)") ||
                combined.contains("adp") ||
                combined.contains("alight") ||
                combined.contains("empower") ||
                combined.contains("voya") ||
                combined.contains("principal") ||
                combined.contains("savings plan") ||
                combined.contains("retirement")
        }
        val retirementExtIds = retirementAccts.mapNotNull { it.externalId?.takeIf { id -> id.isNotBlank() } }
        val startDate = minOf(LocalDate.of(targetYear, 1, 1), LocalDate.of(2025, 1, 1))

        simpleFinClient.fetchTargetedAccountHistory(
            accessUrl = accessUrl,
            accountExternalIds = retirementExtIds,
            startDate = startDate,
        ).map { payload ->
            val baseMsg = persistSimpleFinPayload(
                database = database,
                payload = payload,
                batchLabel = "SimpleFIN 401(k) History Search",
                includeOldestDate = true,
            )
            val oldestReturned = payload.transactions.minOfOrNull { it.postedDate }
            val ninetyFiveDaysAgo = LocalDate.now().minusDays(95)
            val warningSuffix = payload.warnings.firstOrNull()?.let { " Note: $it" }.orEmpty()
            when {
                oldestReturned == null -> "Searched back to $startDate: no 401(k) transactions returned by SimpleFIN.$warningSuffix"
                !oldestReturned.isBefore(ninetyFiveDaysAgo) ->
                    "Searched all windows back to $startDate — provider only returned 401(k) history back to $oldestReturned (~90-day SimpleFIN limit). Upload your ADP 401(k) CSV/PDF or ADP Paystub PDF for older months.$warningSuffix"
                else -> "$baseMsg$warningSuffix"
            }
        }
    }

    private suspend fun persistSimpleFinPayload(
        database: VaultDatabase,
        payload: com.pocketvault.app.data.sync.SimpleFinSyncPayload,
        batchLabel: String,
        includeOldestDate: Boolean,
    ): String {
        val userRules = database.getAllRules()
        val existingFingerprints = database.getExistingTransactionFingerprints()
        val existingExtIds = database.getExistingExternalIds()
        val today = LocalDate.now()
        val nowMs = System.currentTimeMillis()

        payload.accounts.forEach { acct ->
            database.upsertAccount(acct)
            database.upsertBalanceSnapshots(
                listOf(
                    BalanceSnapshot(
                        id = "snap_${acct.id}_$today",
                        accountId = acct.id,
                        snapshotDate = today,
                        balanceCents = acct.balanceCents,
                    ),
                ),
            )
        }
        database.upsertHoldings(payload.holdings)

        val batchId = "sfin_${UUID.randomUUID().toString().take(8)}"
        var dupes = 0
        val acctById = payload.accounts.associateBy { it.id }
        val newTxs = payload.transactions.mapNotNull { tx ->
            if (tx.externalId != null && tx.externalId in existingExtIds) {
                dupes++
                return@mapNotNull null
            }
            if (tx.fingerprint in existingFingerprints) {
                dupes++
                return@mapNotNull null
            }
            if (FinanceAnalyticsEngine.isInvestmentOrSchwabAccount(acctById[tx.accountId])) {
                tx.copy(
                    categoryId = DefaultCategories.INVESTMENTS,
                    isTransfer = true,
                    importBatchId = batchId,
                )
            } else {
                val catResult = RulesCategorizer.categorize(
                    merchant = tx.merchant,
                    rawDescription = tx.rawDescription,
                    amountCents = tx.amountCents,
                    userRules = userRules,
                )
                tx.copy(
                    categoryId = catResult.categoryId,
                    isTransfer = catResult.isTransfer,
                    importBatchId = batchId,
                )
            }
        }

        val inserted = database.insertTransactions(newTxs)
        database.insertImportBatch(
            ImportBatch(
                id = batchId,
                fileName = batchLabel,
                sourceType = ImportSourceType.SIMPLEFIN,
                importedAtEpochMs = nowMs,
                rowCount = inserted,
                duplicateCount = dupes,
            ),
        )
        database.putSetting(VaultSettingsKeys.SIMPLEFIN_LAST_SYNC_MS, nowMs.toString())
        refreshState()
        runCatching { refreshMarketHistory(force = false) }

        val oldestDate = payload.transactions.minOfOrNull { it.postedDate }
        return if (includeOldestDate && oldestDate != null) {
            "Full history sync: $inserted new transactions added (oldest returned: $oldestDate, $dupes duplicates skipped)."
        } else {
            "Synced ${payload.accounts.size} accounts, $inserted new transactions ($dupes duplicates skipped)."
        }
    }

    // --- Manual Account Creation ---
    suspend fun addManualAccount(
        name: String,
        institution: String,
        type: AccountType,
        balanceCents: Long,
    ) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val id = "acct_${UUID.randomUUID().toString().take(8)}"
        val signedBalance = if (type.isLiability) -kotlin.math.abs(balanceCents) else balanceCents
        database.upsertAccount(
            Account(
                id = id,
                name = name.trim(),
                institution = institution.trim().ifBlank { "Manual" },
                type = type,
                balanceCents = signedBalance,
            ),
        )
        database.upsertBalanceSnapshots(
            listOf(
                BalanceSnapshot(
                    id = "snap_${id}_${LocalDate.now()}",
                    accountId = id,
                    snapshotDate = LocalDate.now(),
                    balanceCents = signedBalance,
                ),
            ),
        )
        refreshState()
    }

    // --- Document Import (CSV, Excel, PDF) ---
    suspend fun previewImportFile(
        uri: Uri,
        fileName: String,
        targetAccountId: String,
    ): Result<PendingImportPreview> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val lower = fileName.lowercase()
            val existingFps = database.getExistingTransactionFingerprints()
            when {
                lower.endsWith(".pdf") -> {
                    val stream = appContext.contentResolver.openInputStream(uri)
                        ?: error("Could not open PDF file")
                    val pdfResult = stream.use { PdfStatementParser.extractAndParse(appContext, it) }
                    val dupes = pdfResult.parsedRows.map { row ->
                        TransactionFingerprint.compute(targetAccountId, row.postedDate, row.amountCents, row.rawDescription)
                    }.filter { it in existingFps }.toSet()
                    PendingImportPreview(
                        fileName = fileName,
                        sourceType = ImportSourceType.PDF,
                        rows = pdfResult.parsedRows,
                        duplicateFingerprints = dupes,
                        rawPdfText = pdfResult.extractedText,
                    )
                }
                lower.endsWith(".xlsx") -> {
                    val stream = appContext.contentResolver.openInputStream(uri)
                        ?: error("Could not open Excel file")
                    val preview = stream.use { CsvExcelParser.parseXlsx(it) }
                    val dupes = preview.parsedRows.map { row ->
                        TransactionFingerprint.compute(targetAccountId, row.postedDate, row.amountCents, row.rawDescription)
                    }.filter { it in existingFps }.toSet()
                    PendingImportPreview(
                        fileName = fileName,
                        sourceType = ImportSourceType.XLSX,
                        rows = preview.parsedRows,
                        duplicateFingerprints = dupes,
                        headers = preview.headers,
                        rawTabularRows = preview.rawRows,
                        columnMapping = preview.suggestedMapping,
                    )
                }
                else -> {
                    val text = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not open CSV file")
                    val preview = CsvExcelParser.parseCsv(text)
                    val dupes = preview.parsedRows.map { row ->
                        TransactionFingerprint.compute(targetAccountId, row.postedDate, row.amountCents, row.rawDescription)
                    }.filter { it in existingFps }.toSet()
                    PendingImportPreview(
                        fileName = fileName,
                        sourceType = ImportSourceType.CSV,
                        rows = preview.parsedRows,
                        duplicateFingerprints = dupes,
                        headers = preview.headers,
                        rawTabularRows = preview.rawRows,
                        columnMapping = preview.suggestedMapping,
                    )
                }
            }
        }
    }

    suspend fun reparsePdfWithOllama(
        preview: PendingImportPreview,
        targetAccountId: String,
    ): Result<PendingImportPreview> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        val rawText = preview.rawPdfText
            ?: return@withContext Result.failure(IllegalStateException("No PDF text available"))
        val current = _state.value
        if (!current.isOllamaEnabled) {
            return@withContext Result.failure(IllegalStateException("Enable local Ollama in Settings first"))
        }
        ollamaClient.parseMessyPdfText(current.ollamaUrl, current.ollamaModel, rawText).map { rows ->
            val existingFps = database.getExistingTransactionFingerprints()
            val dupes = rows.map { row ->
                TransactionFingerprint.compute(targetAccountId, row.postedDate, row.amountCents, row.rawDescription)
            }.filter { it in existingFps }.toSet()
            preview.copy(rows = rows, duplicateFingerprints = dupes)
        }
    }

    suspend fun commitImport(
        preview: PendingImportPreview,
        targetAccountId: String,
        invertAmounts: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val existingFps = database.getExistingTransactionFingerprints()
            val userRules = database.getAllRules()
            val batchId = "imp_${UUID.randomUUID().toString().take(8)}"
            var dupes = 0

            val targetAccount = database.getAllAccounts().firstOrNull { it.id == targetAccountId }
            val forceInvestment = FinanceAnalyticsEngine.isInvestmentOrSchwabAccount(targetAccount) ||
                preview.fileName.contains("schwab", ignoreCase = true)

            val toInsert = preview.rows.mapNotNull { row ->
                val amt = if (invertAmounts) -row.amountCents else row.amountCents
                val fp = TransactionFingerprint.compute(targetAccountId, row.postedDate, amt, row.rawDescription)
                if (fp in existingFps) {
                    dupes++
                    return@mapNotNull null
                }
                val (catId, isTransferFlag) = if (forceInvestment) {
                    DefaultCategories.INVESTMENTS to true
                } else {
                    val cat = RulesCategorizer.categorize(
                        merchant = row.merchant,
                        rawDescription = row.rawDescription,
                        amountCents = amt,
                        userRules = userRules,
                        sourceCategoryHint = row.sourceCategoryHint,
                    )
                    cat.categoryId to cat.isTransfer
                }
                Transaction(
                    id = "tx_${UUID.randomUUID().toString().take(12)}",
                    fingerprint = fp,
                    accountId = targetAccountId,
                    postedDate = row.postedDate,
                    amountCents = amt,
                    merchant = row.merchant,
                    rawDescription = row.rawDescription,
                    categoryId = catId,
                    isTransfer = isTransferFlag,
                    importBatchId = batchId,
                )
            }

            val inserted = database.insertTransactions(toInsert)
            database.insertImportBatch(
                ImportBatch(
                    id = batchId,
                    fileName = preview.fileName,
                    sourceType = preview.sourceType,
                    importedAtEpochMs = System.currentTimeMillis(),
                    rowCount = inserted,
                    duplicateCount = dupes,
                ),
            )
            refreshState()
            "Imported $inserted transactions from ${preview.fileName} ($dupes duplicates skipped)."
        }
    }

    // --- Categorization & Rules ---
    suspend fun updateTransactionCategory(
        tx: Transaction,
        newCategoryId: String,
        createMerchantRule: Boolean,
        customPattern: String? = null,
    ) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val isTransfer = RulesCategorizer.isTransferCategory(newCategoryId)
        database.updateTransactionCategory(tx.id, newCategoryId, isTransfer)
        val pattern = customPattern?.trim()?.takeIf { it.isNotEmpty() } ?: tx.merchant.trim()
        if (createMerchantRule && pattern.isNotEmpty()) {
            // Replace any existing user rule with the same pattern so there are no conflicting duplicates
            database.getAllRules()
                .filter { !it.isBuiltIn && it.pattern.equals(pattern, ignoreCase = true) }
                .forEach { database.deleteRule(it.id) }

            val rule = CategoryRule(
                id = "rule_${UUID.randomUUID().toString().take(8)}",
                name = "Auto: $pattern",
                pattern = pattern,
                matchType = RuleMatchType.CONTAINS,
                categoryId = newCategoryId,
                priority = 100,
                isBuiltIn = false,
            )
            database.upsertRule(rule)
            // Re-categorize all existing matching transactions (merchant or raw description)
            database.getAllTransactions()
                .filter { existing ->
                    existing.merchant.contains(pattern, ignoreCase = true) ||
                        existing.rawDescription.contains(pattern, ignoreCase = true)
                }
                .forEach { matching ->
                    database.updateTransactionCategory(matching.id, newCategoryId, isTransfer)
                }
        }
        refreshState()
    }

    suspend fun saveCustomRule(name: String, pattern: String, matchType: RuleMatchType, categoryId: String) =
        withContext(Dispatchers.IO) {
            val database = db ?: return@withContext
            database.upsertRule(
                CategoryRule(
                    id = "rule_${UUID.randomUUID().toString().take(8)}",
                    name = name.trim().ifBlank { pattern.trim() },
                    pattern = pattern.trim(),
                    matchType = matchType,
                    categoryId = categoryId,
                    priority = 100,
                    isBuiltIn = false,
                ),
            )
            refreshState()
        }

    suspend fun saveCategory(
        id: String?,
        name: String,
        colorHex: Long,
    ) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext
        val existing = id?.let { targetId -> database.getAllCategories().firstOrNull { it.id == targetId } }
        val category = if (existing != null) {
            existing.copy(name = trimmed, colorHex = colorHex)
        } else {
            Category(
                id = "cat_custom_${UUID.randomUUID().toString().take(8)}",
                name = trimmed,
                colorHex = colorHex,
                isIncome = false,
                isTransfer = false,
                isSystem = false,
            )
        }
        database.upsertCategory(category)
        refreshState()
    }

    suspend fun deleteCategory(categoryId: String) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val protectedIds = setOf(
            DefaultCategories.UNCATEGORIZED,
            DefaultCategories.TRANSFERS,
            DefaultCategories.INCOME,
            DefaultCategories.INVESTMENTS,
        )
        if (categoryId in protectedIds) return@withContext
        database.deleteCategory(categoryId)
        refreshState()
    }

    suspend fun cleanupDuplicateTransactions(): Int = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext 0
        val allTxs = database.getAllTransactions()
        val dupIds = FinanceAnalyticsEngine.findDuplicateTransactionIds(allTxs)
        if (dupIds.isEmpty()) return@withContext 0
        val deleted = database.deleteTransactionsByIds(dupIds)
        refreshState()
        deleted
    }

    suspend fun deleteImportBatch(batchId: String): Int = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext 0
        val deleted = database.deleteImportBatch(batchId)
        refreshState()
        deleted
    }

    private val paystubJson = Json { ignoreUnknownKeys = true }

    private fun parseAdpPaystubsJson(raw: String?): Map<Int, AdpPaystubSummary> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            paystubJson.decodeFromString<List<AdpPaystubSummary>>(raw).associateBy { it.year }
        }.getOrElse { emptyMap() }
    }

    suspend fun importAdpPaystubPdf(uri: Uri, fileName: String): Result<AdpPaystubSummary> =
        withContext(Dispatchers.IO) {
            val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
            runCatching {
                val stream = appContext.contentResolver.openInputStream(uri)
                    ?: error("Could not open ADP file")
                val mimeType = appContext.contentResolver.getType(uri).orEmpty().lowercase()
                val lowerName = fileName.lowercase()
                val isImage = mimeType.startsWith("image/") ||
                    lowerName.endsWith(".png") ||
                    lowerName.endsWith(".jpg") ||
                    lowerName.endsWith(".jpeg") ||
                    lowerName.endsWith(".webp")
                val parsed = stream.use {
                    if (isImage) {
                        AdpPaystubParser.extractAndParseImage(appContext, it, fileName)
                    } else {
                        AdpPaystubParser.extractAndParse(appContext, it, fileName)
                    }
                }
                if (parsed.grossYtdCents == 0L && parsed.retirementYtdCents == 0L && parsed.employerMatchYtdCents == 0L && parsed.taxesYtdCents == 0L) {
                    error("Could not find Gross, Taxes, Retirement, or Employer Match figures in '$fileName'. You can also enter them manually via Edit.")
                }
                val currentMap = parseAdpPaystubsJson(database.getSetting(VaultSettingsKeys.ADP_PAYSTUB_SUMMARIES)).toMutableMap()
                currentMap[parsed.year] = parsed
                database.putSetting(
                    VaultSettingsKeys.ADP_PAYSTUB_SUMMARIES,
                    paystubJson.encodeToString(currentMap.values.sortedByDescending { it.year }),
                )
                database.putSetting(VaultSettingsKeys.LAST_PAYSTUB_UPLOAD_YM, YearMonth.now().toString())
                refreshState()
                parsed
            }
        }

    suspend fun saveAdpPaystubSummary(summary: AdpPaystubSummary) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val currentMap = parseAdpPaystubsJson(database.getSetting(VaultSettingsKeys.ADP_PAYSTUB_SUMMARIES)).toMutableMap()
        currentMap[summary.year] = summary
        database.putSetting(
            VaultSettingsKeys.ADP_PAYSTUB_SUMMARIES,
            paystubJson.encodeToString(currentMap.values.sortedByDescending { it.year }),
        )
        database.putSetting(VaultSettingsKeys.LAST_PAYSTUB_UPLOAD_YM, YearMonth.now().toString())
        refreshState()
    }

    suspend fun dismissMonthlyPaystubReminder() = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        database.putSetting(VaultSettingsKeys.DISMISSED_PAYSTUB_REMINDER_YM, YearMonth.now().toString())
        refreshState()
    }

    suspend fun saveFinishProsAnnualComp(year: Int, annualCompCents: Long) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val existing = database.getSetting(VaultSettingsKeys.FINISH_PROS_ANNUAL_COMP)
            ?.split(";")
            ?.mapNotNull { entry ->
                val parts = entry.split("=")
                val y = parts.getOrNull(0)?.trim()?.toIntOrNull()
                val c = parts.getOrNull(1)?.trim()?.toLongOrNull()
                if (y != null && c != null) y to c else null
            }
            ?.toMap()
            ?.toMutableMap()
            ?: mutableMapOf()
        existing[year] = annualCompCents.coerceAtLeast(0L)
        database.putSetting(
            VaultSettingsKeys.FINISH_PROS_ANNUAL_COMP,
            existing.entries.joinToString(";") { "${it.key}=${it.value}" },
        )
        refreshState()
    }

    private fun parseMarketHistoryJson(raw: String?): CachedMarketHistory {
        if (raw.isNullOrBlank()) return CachedMarketHistory()
        return runCatching {
            paystubJson.decodeFromString<CachedMarketHistory>(raw)
        }.getOrElse { CachedMarketHistory() }
    }

    /**
     * Fetches daily historical market prices for current investment holdings + SPY benchmark
     * (only public ticker symbols are queried; zero personal data leaves the device) and caches
     * them encrypted in SQLCipher so Wealth Over Time accurately reflects historical market moves.
     */
    suspend fun refreshMarketHistory(force: Boolean = false): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val accounts = database.getAllAccounts()
            val hasInvestments = accounts.any { FinanceAnalyticsEngine.isInvestmentOrSchwabAccount(it) }
            if (!hasInvestments) {
                refreshState()
                return@runCatching "Recalculated net worth from accounts and transactions."
            }
            val holdings = database.getAllHoldings()
            val transactions = database.getAllTransactions()
            val today = LocalDate.now()
            val earliestTx = transactions.minOfOrNull { it.postedDate }
            val chartFloor = LocalDate.of(2025, 1, 1)
            val startDate = listOfNotNull(earliestTx?.minusDays(7), chartFloor)
                .minOrNull()
                ?.coerceAtLeast(chartFloor.minusDays(7))
                ?: chartFloor

            val symbols = holdings
                .filterNot { MarketHistoryClient.isCashOrMoneyMarket(it.symbol, it.name, it.assetClass) }
                .mapNotNull { MarketHistoryClient.normalizeYahooSymbol(it.symbol) }
                .distinct()

            val cached = parseMarketHistoryJson(database.getSetting(VaultSettingsKeys.MARKET_HISTORY_CACHE))
            val cacheAgeMs = System.currentTimeMillis() - cached.fetchedAtEpochMs
            val cacheFresh = cacheAgeMs in 0L..(12L * 3_600_000L)
            val requiredSymbols = (symbols + MarketHistoryClient.BENCHMARK_SYMBOL).toSet()
            val cacheHasAll = requiredSymbols.all { it in cached.seriesBySymbol }

            if (!force && cacheFresh && cacheHasAll && cached.seriesBySymbol.isNotEmpty()) {
                return@runCatching "Net worth history is already up to date."
            }

            val fetched = marketHistoryClient.fetchDailyHistory(
                symbols = symbols,
                startDate = startDate,
                endDate = today,
            )
            if (fetched.isEmpty()) {
                refreshState()
                return@runCatching "Recalculated net worth from local data (could not reach market prices)."
            }

            val mergedSeries = cached.seriesBySymbol.toMutableMap()
            for ((sym, dateMap) in fetched) {
                mergedSeries[sym] = dateMap.entries.associate { (d, p) -> d.toString() to p }
            }
            val updatedCache = CachedMarketHistory(
                fetchedAtEpochMs = System.currentTimeMillis(),
                seriesBySymbol = mergedSeries,
            )
            database.putSetting(
                VaultSettingsKeys.MARKET_HISTORY_CACHE,
                paystubJson.encodeToString(updatedCache),
            )
            refreshState()
            "Recalculated net worth using historical prices for ${fetched.size} symbol(s)."
        }
    }

    private fun parseTaxFormsJson(raw: String?): List<TaxFormSummary> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            paystubJson.decodeFromString<List<TaxFormSummary>>(raw)
        }.getOrElse { emptyList() }
    }

    suspend fun importTaxFormPdf(uri: Uri, fileName: String): Result<TaxFormSummary> =
        withContext(Dispatchers.IO) {
            val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
            runCatching {
                val stream = appContext.contentResolver.openInputStream(uri)
                    ?: error("Could not open tax form PDF")
                val parsed = stream.use { TaxFormParser.extractAndParse(appContext, it, fileName) }
                if (parsed.grossWagesCents == 0L && parsed.totalTaxesCents == 0L && parsed.retirement401kCents == 0L) {
                    error("Could not extract wages or tax figures from '$fileName'.")
                }
                saveTaxFormSummaryInternal(database, parsed)
                refreshState()
                parsed
            }
        }

    suspend fun saveTaxFormSummary(summary: TaxFormSummary) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        saveTaxFormSummaryInternal(database, summary)
        refreshState()
    }

    suspend fun deleteTaxForm(formId: String) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val updated = parseTaxFormsJson(database.getSetting(VaultSettingsKeys.TAX_FORM_SUMMARIES))
            .filterNot { it.id == formId }
        database.putSetting(VaultSettingsKeys.TAX_FORM_SUMMARIES, paystubJson.encodeToString(updated))
        refreshState()
    }

    private fun saveTaxFormSummaryInternal(database: VaultDatabase, summary: TaxFormSummary) {
        val current = parseTaxFormsJson(database.getSetting(VaultSettingsKeys.TAX_FORM_SUMMARIES))
            .filterNot { it.id == summary.id } + summary
        database.putSetting(
            VaultSettingsKeys.TAX_FORM_SUMMARIES,
            paystubJson.encodeToString(current.sortedWith(compareByDescending<TaxFormSummary> { it.taxYear }.thenBy { it.formType })),
        )
    }

    suspend fun deleteCustomRule(ruleId: String) = withContext(Dispatchers.IO) {
        db?.deleteRule(ruleId)
        refreshState()
    }

    suspend fun dismissAlert(alertId: String) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val existing = database.getSetting(VaultSettingsKeys.DISMISSED_ALERT_IDS)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toMutableSet()
            ?: mutableSetOf()
        existing.add(alertId)
        database.putSetting(VaultSettingsKeys.DISMISSED_ALERT_IDS, existing.joinToString(","))
        refreshState()
    }

    suspend fun dismissAllAlerts() = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val existing = database.getSetting(VaultSettingsKeys.DISMISSED_ALERT_IDS)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toMutableSet()
            ?: mutableSetOf()
        _state.value.increasingAlerts.forEach { existing.add(it.id) }
        database.putSetting(VaultSettingsKeys.DISMISSED_ALERT_IDS, existing.joinToString(","))
        refreshState()
    }

    suspend fun restoreDismissedAlerts() = withContext(Dispatchers.IO) {
        db?.removeSetting(VaultSettingsKeys.DISMISSED_ALERT_IDS)
        refreshState()
    }

    suspend fun ignoreRecurringMerchant(merchantKey: String) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val normalized = merchantKey.trim()
        if (normalized.isEmpty()) return@withContext
        val existing = database.getSetting(VaultSettingsKeys.IGNORED_RECURRING_MERCHANTS)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toMutableSet()
            ?: mutableSetOf()
        existing.add(normalized)
        database.putSetting(VaultSettingsKeys.IGNORED_RECURRING_MERCHANTS, existing.joinToString(","))
        refreshState()
    }

    suspend fun saveAccountLayout(
        orderedAccountIds: List<String>,
        groupOverrides: Map<String, String>,
    ) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        database.putSetting(VaultSettingsKeys.ACCOUNT_SORT_ORDER, orderedAccountIds.joinToString(","))
        val encodedGroups = groupOverrides.entries.joinToString(";") { (k, v) -> "$k=$v" }
        database.putSetting(VaultSettingsKeys.ACCOUNT_GROUP_OVERRIDES, encodedGroups)
        refreshState()
    }

    // --- Budgets ---
    suspend fun saveBudget(categoryId: String, monthlyLimitCents: Long, alertThresholdPercent: Int = 80) =
        withContext(Dispatchers.IO) {
            val database = db ?: return@withContext
            val existing = database.getAllBudgets().firstOrNull { it.categoryId == categoryId }
            database.upsertBudget(
                Budget(
                    id = existing?.id ?: "budget_${UUID.randomUUID().toString().take(8)}",
                    categoryId = categoryId,
                    monthlyLimitCents = monthlyLimitCents,
                    alertThresholdPercent = alertThresholdPercent,
                ),
            )
            refreshState()
        }

    suspend fun deleteBudget(budgetId: String) = withContext(Dispatchers.IO) {
        db?.deleteBudget(budgetId)
        refreshState()
    }

    // --- Optional LAN Ollama ---
    suspend fun saveOllamaSettings(enabled: Boolean, baseUrl: String, model: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
            runCatching {
                if (enabled) {
                    ollamaClient.validateLocalEndpoint(baseUrl).getOrThrow()
                }
                database.putSetting(VaultSettingsKeys.OLLAMA_ENABLED, enabled.toString())
                database.putSetting(VaultSettingsKeys.OLLAMA_BASE_URL, baseUrl.trim())
                database.putSetting(VaultSettingsKeys.OLLAMA_MODEL, model.trim().ifBlank { "llama3.2" })
                refreshState()
            }
        }

    suspend fun testOllamaConnection(baseUrl: String): Result<List<String>> =
        ollamaClient.listModels(baseUrl)

    suspend fun categorizeUncategorizedWithOllama(): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        val current = _state.value
        if (!current.isOllamaEnabled) {
            return@withContext Result.failure(IllegalStateException("Enable local Ollama in Settings first"))
        }
        val uncategorized = current.transactions
            .filter { it.categoryId == DefaultCategories.UNCATEGORIZED }
            .take(20)
        if (uncategorized.isEmpty()) {
            return@withContext Result.success("All transactions are already categorized.")
        }
        var updated = 0
        for (tx in uncategorized) {
            val suggested = ollamaClient.suggestCategory(
                baseUrl = current.ollamaUrl,
                model = current.ollamaModel,
                merchant = tx.merchant,
                rawDescription = tx.rawDescription,
                amountCents = tx.amountCents,
                categories = current.categories,
            ).getOrNull()
            if (suggested != null && suggested != DefaultCategories.UNCATEGORIZED) {
                database.updateTransactionCategory(tx.id, suggested, RulesCategorizer.isTransferCategory(suggested))
                updated++
            }
        }
        refreshState()
        Result.success("Ollama categorized $updated of ${uncategorized.size} unknown transactions.")
    }

    suspend fun previewImportBatch(
        files: List<Pair<Uri, String>>,
        targetAccountId: String,
    ): Result<PendingBatchImportPreview> = withContext(Dispatchers.IO) {
        if (db == null) return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val previews = files.map { (uri, name) ->
                previewImportFile(uri, name, targetAccountId).getOrElse { err ->
                    PendingImportPreview(
                        fileName = name,
                        sourceType = if (name.lowercase().endsWith(".pdf")) ImportSourceType.PDF else ImportSourceType.CSV,
                        rows = emptyList(),
                        duplicateFingerprints = emptySet(),
                        errorMessage = err.message ?: "Failed to parse file",
                    )
                }
            }
            PendingBatchImportPreview(previews)
        }
    }

    suspend fun reparseBatchPdfsWithOllama(
        batch: PendingBatchImportPreview,
        targetAccountId: String,
    ): Result<PendingBatchImportPreview> = withContext(Dispatchers.IO) {
        val current = _state.value
        if (!current.isOllamaEnabled) {
            return@withContext Result.failure(IllegalStateException("Enable local Ollama in Settings first"))
        }
        runCatching {
            val updatedFiles = batch.files.map { file ->
                if (file.sourceType == ImportSourceType.PDF && !file.rawPdfText.isNullOrBlank()) {
                    reparsePdfWithOllama(file, targetAccountId).getOrDefault(file)
                } else {
                    file
                }
            }
            PendingBatchImportPreview(updatedFiles)
        }
    }

    suspend fun commitImportBatch(
        batch: PendingBatchImportPreview,
        targetAccountId: String,
        invertAmounts: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val seenFps = database.getExistingTransactionFingerprints().toMutableSet()
            val userRules = database.getAllRules()
            var totalInserted = 0
            var totalDupes = 0
            var filesImported = 0

            for (file in batch.files) {
                if (file.rows.isEmpty()) continue
                val batchId = "imp_${UUID.randomUUID().toString().take(8)}"
                var fileDupes = 0
                val toInsert = file.rows.mapNotNull { row ->
                    val amt = if (invertAmounts) -row.amountCents else row.amountCents
                    val fp = TransactionFingerprint.compute(targetAccountId, row.postedDate, amt, row.rawDescription)
                    if (!seenFps.add(fp)) {
                        fileDupes++
                        return@mapNotNull null
                    }
                    val cat = RulesCategorizer.categorize(
                        merchant = row.merchant,
                        rawDescription = row.rawDescription,
                        amountCents = amt,
                        userRules = userRules,
                        sourceCategoryHint = row.sourceCategoryHint,
                    )
                    Transaction(
                        id = "tx_${UUID.randomUUID().toString().take(12)}",
                        fingerprint = fp,
                        accountId = targetAccountId,
                        postedDate = row.postedDate,
                        amountCents = amt,
                        merchant = row.merchant,
                        rawDescription = row.rawDescription,
                        categoryId = cat.categoryId,
                        isTransfer = cat.isTransfer,
                        importBatchId = batchId,
                    )
                }
                val inserted = database.insertTransactions(toInsert)
                database.insertImportBatch(
                    ImportBatch(
                        id = batchId,
                        fileName = file.fileName,
                        sourceType = file.sourceType,
                        importedAtEpochMs = System.currentTimeMillis(),
                        rowCount = inserted,
                        duplicateCount = fileDupes,
                    ),
                )
                totalInserted += inserted
                totalDupes += fileDupes
                filesImported++
            }
            refreshState()
            "Imported $totalInserted transactions from $filesImported file(s) ($totalDupes duplicates skipped)."
        }
    }

    // --- In-App GitHub Releases Updater ---
    suspend fun saveGitHubUpdateSettings(repoSlug: String, token: String?) = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext
        val cleanRepo = repoSlug.trim().ifBlank { AppUpdater.DEFAULT_REPO }
        database.putSetting(VaultSettingsKeys.GITHUB_UPDATE_REPO, cleanRepo)
        if (!token.isNullOrBlank()) {
            database.putSetting(VaultSettingsKeys.GITHUB_UPDATE_TOKEN, token.trim())
        }
        refreshState()
    }

    suspend fun clearGitHubUpdateToken() = withContext(Dispatchers.IO) {
        db?.removeSetting(VaultSettingsKeys.GITHUB_UPDATE_TOKEN)
        refreshState()
    }

    suspend fun checkForAppUpdate(): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        val repo = db?.getSetting(VaultSettingsKeys.GITHUB_UPDATE_REPO) ?: AppUpdater.DEFAULT_REPO
        val token = db?.getSetting(VaultSettingsKeys.GITHUB_UPDATE_TOKEN)
        appUpdater.checkForUpdate(repoSlug = repo, githubToken = token)
    }

    suspend fun downloadUpdateApk(
        updateInfo: AppUpdateInfo,
        onProgress: (Int) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        val token = db?.getSetting(VaultSettingsKeys.GITHUB_UPDATE_TOKEN)
        appUpdater.downloadApk(appContext, updateInfo, token, onProgress)
    }

    // --- Portable Password-Encrypted Backup & Restore ---
    suspend fun exportEncryptedBackup(destUri: Uri, password: String): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val snapshot = database.exportSnapshot()
            val chars = password.toCharArray()
            val encrypted = try {
                VaultBackupCodec.encrypt(snapshot, chars)
            } finally {
                chars.fill('\u0000')
            }
            val out = appContext.contentResolver.openOutputStream(destUri)
                ?: error("Could not open backup destination")
            out.use { it.write(encrypted) }
            val sizeKb = (encrypted.size + 1023) / 1024
            "Encrypted backup saved (${snapshot.accounts.size} accounts, ${snapshot.transactions.size} transactions, $sizeKb KB)."
        }
    }

    suspend fun restoreEncryptedBackup(sourceUri: Uri, password: String): Result<String> = withContext(Dispatchers.IO) {
        val database = db ?: return@withContext Result.failure(IllegalStateException("Vault is locked"))
        runCatching {
            val encrypted = appContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                ?: error("Could not open backup file")
            val chars = password.toCharArray()
            val snapshot = try {
                VaultBackupCodec.decrypt(encrypted, chars)
            } finally {
                chars.fill('\u0000')
            }
            database.restoreSnapshot(snapshot)
            refreshState()
            "Restored ${snapshot.accounts.size} accounts, ${snapshot.transactions.size} transactions, ${snapshot.holdings.size} holdings & all settings."
        }
    }
}
