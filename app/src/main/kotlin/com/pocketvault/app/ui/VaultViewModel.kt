package com.pocketvault.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketvault.app.PocketVaultApp
import com.pocketvault.app.data.PendingBatchImportPreview
import com.pocketvault.app.data.VaultRepository
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.data.importer.AdpPaystubSummary
import com.pocketvault.app.data.importer.TaxFormParser
import com.pocketvault.app.data.importer.TaxFormSummary
import com.pocketvault.app.data.model.AccountType
import com.pocketvault.app.data.model.RuleMatchType
import com.pocketvault.app.data.model.Transaction
import com.pocketvault.app.data.update.AppUpdateInfo
import com.pocketvault.app.domain.analytics.Timeframe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class VaultViewModel(application: Application) : AndroidViewModel(application) {
    val repository: VaultRepository = (application as PocketVaultApp).repository
    val state: StateFlow<VaultState> = repository.state

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _pendingImport = MutableStateFlow<PendingBatchImportPreview?>(null)
    val pendingImport: StateFlow<PendingBatchImportPreview?> = _pendingImport.asStateFlow()

    private val _ollamaModels = MutableStateFlow<List<String>>(emptyList())
    val ollamaModels: StateFlow<List<String>> = _ollamaModels.asStateFlow()

    private val _updateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val updateInfo: StateFlow<AppUpdateInfo?> = _updateInfo.asStateFlow()

    private val _downloadProgressPct = MutableStateFlow<Int?>(null)
    val downloadProgressPct: StateFlow<Int?> = _downloadProgressPct.asStateFlow()

    private val _pendingAdpReview = MutableStateFlow<AdpPaystubSummary?>(null)
    val pendingAdpReview: StateFlow<AdpPaystubSummary?> = _pendingAdpReview.asStateFlow()

    fun clearPendingAdpReview() {
        _pendingAdpReview.value = null
    }

    fun showMessage(message: String) {
        _statusMessage.value = message
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun setupFingerprintVault(loadSample: Boolean, onError: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.setupFingerprintVault(loadSample)
            _isBusy.value = false
            res.onFailure { onError(it.message ?: "Failed to create encrypted vault") }
        }
    }

    fun setupVault(passphrase: String, loadSample: Boolean, onError: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.setupPassphrase(passphrase, loadSample)
            _isBusy.value = false
            res.onFailure { onError(it.message ?: "Failed to initialize vault") }
        }
    }

    fun unlockWithPassphrase(passphrase: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val ok = repository.unlockWithPassphrase(passphrase)
            _isBusy.value = false
            if (!ok) {
                onError("Incorrect passphrase")
            } else {
                viewModelScope.launch { repository.refreshMarketHistory(force = false) }
            }
        }
    }

    fun unlockWithBiometrics(onError: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = runCatching { repository.unlockWithBiometricKey() }
            _isBusy.value = false
            result.onSuccess { ok ->
                if (!ok) {
                    onError("Could not unlock with biometrics. Use your passphrase.")
                } else {
                    viewModelScope.launch { repository.refreshMarketHistory(force = false) }
                }
            }.onFailure { err ->
                onError("Unlock failed: ${err.message ?: "unexpected error"}")
            }
        }
    }

    fun recalculateNetWorthHistory() {
        viewModelScope.launch {
            _isBusy.value = true
            _statusMessage.value = "Recalculating net worth with historical market prices…"
            val res = repository.refreshMarketHistory(force = true)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = it }
                .onFailure { _statusMessage.value = "Recalculation failed: ${it.message}" }
        }
    }

    fun lockVault() = repository.lockVault()

    fun toggleBiometrics(enable: Boolean) {
        if (enable) {
            val ok = repository.enableBiometricUnlock()
            _statusMessage.value = if (ok) "Biometric unlock enabled" else "Unlock vault first"
        } else {
            repository.disableBiometricUnlock()
            _statusMessage.value = "Biometric unlock disabled"
        }
    }

    fun selectTimeframe(timeframe: Timeframe) {
        viewModelScope.launch { repository.setTimeframe(timeframe) }
    }

    fun loadSampleData() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.loadSampleData()
            _isBusy.value = false
            _statusMessage.value = "6 months of sample data loaded."
        }
    }

    fun clearSampleData() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.clearSampleData()
            _isBusy.value = false
            _statusMessage.value = "Sample data cleared."
        }
    }

    fun connectSimpleFin(setupToken: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.connectSimpleFin(setupToken)
            _isBusy.value = false
            res.onSuccess {
                _statusMessage.value = "SimpleFIN Bridge connected! Tap Sync Now to fetch accounts."
            }.onFailure {
                _statusMessage.value = "SimpleFIN error: ${it.message}"
            }
        }
    }

    fun syncSimpleFin() {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.syncSimpleFin()
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = it }
                .onFailure { _statusMessage.value = "Sync failed: ${it.message}" }
        }
    }

    fun syncSimpleFinFullHistory() {
        viewModelScope.launch {
            _isBusy.value = true
            _statusMessage.value = "Pulling full available bank history via SimpleFIN…"
            val res = repository.syncSimpleFinFullHistory()
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = it }
                .onFailure { _statusMessage.value = "Full history sync failed: ${it.message}" }
        }
    }

    fun search401kHistory(targetYear: Int) {
        viewModelScope.launch {
            _isBusy.value = true
            _statusMessage.value = "Searching SimpleFIN across all windows for older 401(k) contributions…"
            val res = repository.sync401kHistory(targetYear)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = it }
                .onFailure { _statusMessage.value = "401(k) history search failed: ${it.message}" }
        }
    }

    fun disconnectSimpleFin() {
        viewModelScope.launch {
            repository.disconnectSimpleFin()
            _statusMessage.value = "SimpleFIN disconnected."
        }
    }

    fun addManualAccount(name: String, institution: String, type: AccountType, balanceCents: Long) {
        viewModelScope.launch {
            repository.addManualAccount(name, institution, type, balanceCents)
            _statusMessage.value = "Account '$name' added."
        }
    }

    fun previewImportBatch(files: List<Pair<Uri, String>>, accountId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.previewImportBatch(files, accountId)
            _isBusy.value = false
            res.onSuccess { batch ->
                // Auto-detect W-2 / 1099 Tax Form PDFs and ADP Paystub PDFs even if picked via Vault -> Choose Files
                val importedTaxForms = mutableListOf<TaxFormSummary>()
                val importedStubs = mutableListOf<AdpPaystubSummary>()
                val handledFileNames = mutableSetOf<String>()

                for (file in batch.files) {
                    if (file.sourceType != com.pocketvault.app.data.model.ImportSourceType.PDF || file.rawPdfText.isNullOrBlank()) {
                        continue
                    }
                    val rawText = file.rawPdfText
                    if (TaxFormParser.looksLikeTaxForm(rawText)) {
                        val parsedForm = TaxFormParser.parseTaxFormText(rawText, file.fileName)
                        if (parsedForm.grossWagesCents > 0L || parsedForm.totalTaxesCents > 0L || parsedForm.retirement401kCents > 0L) {
                            repository.saveTaxFormSummary(parsedForm)
                            importedTaxForms += parsedForm
                            handledFileNames += file.fileName
                            continue
                        }
                    }
                    if (file.rows.isEmpty() || com.pocketvault.app.data.importer.AdpPaystubParser.looksLikePaystub(rawText)) {
                        val parsed = com.pocketvault.app.data.importer.AdpPaystubParser.parsePaystubText(
                            rawText = rawText,
                            fileName = file.fileName,
                        )
                        if (parsed.grossYtdCents > 0L || parsed.retirementYtdCents > 0L || parsed.employerMatchYtdCents > 0L) {
                            repository.saveAdpPaystubSummary(parsed)
                            importedStubs += parsed
                            handledFileNames += file.fileName
                        }
                    }
                }
                val remainingFiles = batch.files.filterNot { it.fileName in handledFileNames }
                if (handledFileNames.isNotEmpty() && remainingFiles.isEmpty()) {
                    _statusMessage.value = when {
                        importedTaxForms.isNotEmpty() -> {
                            val f = importedTaxForms.first()
                            "Imported ${importedTaxForms.size} tax form(s) (${f.formType} ${f.taxYear}) into Wealth → Total Comp."
                        }
                        else -> {
                            val latest = importedStubs.maxBy { it.year }
                            "Detected ADP Paystub! Imported ${latest.year} YTD breakdown into Wealth → Total Comp (Gross: ${com.pocketvault.app.ui.components.MoneyFormat.format(latest.grossYtdCents, true)})."
                        }
                    }
                } else {
                    if (handledFileNames.isNotEmpty()) {
                        _statusMessage.value = "Imported ${handledFileNames.size} paystub/tax form(s) into Wealth → Total Comp."
                    }
                    _pendingImport.value = batch.copy(files = remainingFiles)
                }
            }.onFailure {
                _statusMessage.value = "Import preview failed: ${it.message}"
            }
        }
    }

    fun reparsePendingPdfWithOllama(accountId: String) {
        val current = _pendingImport.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.reparseBatchPdfsWithOllama(current, accountId)
            _isBusy.value = false
            res.onSuccess {
                _pendingImport.value = it
                _statusMessage.value = "Ollama extracted ${it.totalRows} total transactions."
            }.onFailure {
                _statusMessage.value = "Ollama parse failed: ${it.message}"
            }
        }
    }

    fun commitPendingImport(accountId: String, invertAmounts: Boolean) {
        val preview = _pendingImport.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.commitImportBatch(preview, accountId, invertAmounts)
            _isBusy.value = false
            _pendingImport.value = null
            res.onSuccess { _statusMessage.value = it }
                .onFailure { _statusMessage.value = "Import failed: ${it.message}" }
        }
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.checkForAppUpdate()
            _isBusy.value = false
            res.onSuccess { info ->
                _updateInfo.value = info
                _statusMessage.value = if (info.isUpdateAvailable) {
                    "Update available: ${info.releaseName}"
                } else {
                    "You're on the latest version (${info.latestTag})."
                }
            }.onFailure {
                _statusMessage.value = it.message ?: "Could not check for updates"
            }
        }
    }

    fun downloadAndInstallUpdate(onApkReady: (java.io.File) -> Boolean) {
        val info = _updateInfo.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            _downloadProgressPct.value = 0
            val res = repository.downloadUpdateApk(info) { pct ->
                _downloadProgressPct.value = pct
            }
            _downloadProgressPct.value = null
            _isBusy.value = false
            res.onSuccess { apkFile ->
                val startedInstaller = onApkReady(apkFile)
                _statusMessage.value = if (startedInstaller) {
                    "Opening Android installer for ${info.latestTag}..."
                } else {
                    "Enable 'Allow from this source' for PocketVault, then tap Install again."
                }
            }.onFailure {
                _statusMessage.value = "Update download failed: ${it.message}"
            }
        }
    }

    fun saveGitHubUpdateSettings(repoSlug: String, token: String?) {
        viewModelScope.launch {
            repository.saveGitHubUpdateSettings(repoSlug, token)
            _statusMessage.value = "Update settings saved."
        }
    }

    fun clearGitHubUpdateToken() {
        viewModelScope.launch {
            repository.clearGitHubUpdateToken()
            _statusMessage.value = "GitHub token removed."
        }
    }

    fun dismissImportPreview() {
        _pendingImport.value = null
    }

    fun recategorizeTransaction(
        tx: Transaction,
        newCategoryId: String,
        createRule: Boolean,
        customPattern: String? = null,
    ) {
        viewModelScope.launch {
            repository.updateTransactionCategory(tx, newCategoryId, createRule, customPattern)
            val label = customPattern?.trim()?.takeIf { it.isNotEmpty() } ?: tx.merchant
            _statusMessage.value = if (createRule) {
                "Saved & remembered for future '$label' charges"
            } else {
                "Category updated"
            }
        }
    }

    fun addCustomRule(name: String, pattern: String, matchType: RuleMatchType, categoryId: String) {
        viewModelScope.launch {
            repository.saveCustomRule(name, pattern, matchType, categoryId)
            _statusMessage.value = "Rule '$name' saved."
        }
    }

    fun deleteCustomRule(ruleId: String) {
        viewModelScope.launch { repository.deleteCustomRule(ruleId) }
    }

    fun saveCategory(id: String?, name: String, colorHex: Long) {
        viewModelScope.launch {
            repository.saveCategory(id, name, colorHex)
            _statusMessage.value = if (id == null) "Category '${name.trim()}' added." else "Category '${name.trim()}' updated."
        }
    }

    fun deleteCategory(categoryId: String, categoryName: String) {
        viewModelScope.launch {
            repository.deleteCategory(categoryId)
            _statusMessage.value = "Category '$categoryName' deleted (transactions moved to Uncategorized)."
        }
    }

    fun cleanupDuplicateTransactions() {
        viewModelScope.launch {
            _isBusy.value = true
            val removed = repository.cleanupDuplicateTransactions()
            _isBusy.value = false
            _statusMessage.value = if (removed > 0) {
                "Removed $removed duplicate transaction(s)."
            } else {
                "No duplicate transactions found."
            }
        }
    }

    fun deleteImportBatch(batchId: String, fileName: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val removed = repository.deleteImportBatch(batchId)
            _isBusy.value = false
            _statusMessage.value = "Removed '$fileName' ($removed transactions deleted)."
        }
    }

    fun importAdpPaystubPdf(uri: Uri, fileName: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.importAdpPaystubPdf(uri, fileName)
            _isBusy.value = false
            res.onSuccess { p ->
                _pendingAdpReview.value = p
                _statusMessage.value = "Imported ${p.year} ADP data — review & confirm the extracted totals."
            }.onFailure {
                _statusMessage.value = it.message ?: "Could not parse ADP file."
            }
        }
    }

    fun saveAdpPaystubSummary(summary: AdpPaystubSummary) {
        viewModelScope.launch {
            repository.saveAdpPaystubSummary(summary)
            _statusMessage.value = "Saved ${summary.year} ADP paystub breakdown."
        }
    }

    fun dismissMonthlyPaystubReminder() {
        viewModelScope.launch {
            repository.dismissMonthlyPaystubReminder()
        }
    }

    fun saveFinishProsAnnualComp(year: Int, annualCompCents: Long) {
        viewModelScope.launch {
            repository.saveFinishProsAnnualComp(year, annualCompCents)
            _statusMessage.value = "Updated Finish Pros $year total compensation."
        }
    }

    fun importTaxFormPdf(uri: Uri, fileName: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.importTaxFormPdf(uri, fileName)
            _isBusy.value = false
            res.onSuccess { form ->
                _statusMessage.value = "Imported ${form.formType} (${form.taxYear}): ${com.pocketvault.app.ui.components.MoneyFormat.format(form.grossWagesCents, true)} gross, ${com.pocketvault.app.ui.components.MoneyFormat.format(form.totalTaxesCents, true)} taxes."
            }.onFailure {
                _statusMessage.value = it.message ?: "Could not parse W-2 / 1099 PDF."
            }
        }
    }

    fun deleteTaxForm(formId: String, label: String) {
        viewModelScope.launch {
            repository.deleteTaxForm(formId)
            _statusMessage.value = "Removed $label."
        }
    }

    fun saveTaxFormSummary(summary: TaxFormSummary) {
        viewModelScope.launch {
            repository.saveTaxFormSummary(summary)
            _statusMessage.value = "Updated ${summary.formType} (${summary.taxYear})."
        }
    }

    fun dismissAlert(alertId: String) {
        viewModelScope.launch {
            repository.dismissAlert(alertId)
            _statusMessage.value = "Alert cleared."
        }
    }

    fun dismissAllAlerts() {
        viewModelScope.launch {
            repository.dismissAllAlerts()
            _statusMessage.value = "All alerts cleared."
        }
    }

    fun restoreDismissedAlerts() {
        viewModelScope.launch {
            repository.restoreDismissedAlerts()
            _statusMessage.value = "Cleared alerts restored."
        }
    }

    fun ignoreRecurringMerchant(merchantKey: String, merchantName: String) {
        viewModelScope.launch {
            repository.ignoreRecurringMerchant(merchantKey)
            _statusMessage.value = "Removed '$merchantName' from recurring charges."
        }
    }

    fun saveAccountLayout(orderedIds: List<String>, groupOverrides: Map<String, String>) {
        viewModelScope.launch {
            repository.saveAccountLayout(orderedIds, groupOverrides)
        }
    }

    fun saveBudget(categoryId: String, monthlyLimitCents: Long, alertPercent: Int) {
        viewModelScope.launch {
            repository.saveBudget(categoryId, monthlyLimitCents, alertPercent)
            _statusMessage.value = "Budget saved."
        }
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch { repository.deleteBudget(budgetId) }
    }

    fun saveOllamaSettings(enabled: Boolean, baseUrl: String, model: String) {
        viewModelScope.launch {
            val res = repository.saveOllamaSettings(enabled, baseUrl, model)
            res.onSuccess { _statusMessage.value = "Local AI settings saved." }
                .onFailure { _statusMessage.value = it.message }
        }
    }

    fun testOllama(baseUrl: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.testOllamaConnection(baseUrl)
            _isBusy.value = false
            res.onSuccess { models ->
                _ollamaModels.value = models
                _statusMessage.value = if (models.isEmpty()) {
                    "Connected to Ollama, but no models installed."
                } else {
                    "Connected! Found ${models.size} local model(s)."
                }
            }.onFailure {
                _statusMessage.value = "Cannot reach Ollama: ${it.message}"
            }
        }
    }

    fun runOllamaCategorizer() {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.categorizeUncategorizedWithOllama()
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = it }
                .onFailure { _statusMessage.value = it.message }
        }
    }

    fun exportEncryptedBackup(destUri: Uri, password: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.exportEncryptedBackup(destUri, password)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = it }
                .onFailure { _statusMessage.value = "Backup failed: ${it.message}" }
        }
    }

    fun restoreEncryptedBackup(sourceUri: Uri, password: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.restoreEncryptedBackup(sourceUri, password)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = it }
                .onFailure { _statusMessage.value = "Restore failed: ${it.message}" }
        }
    }
}
