package com.pocketvault.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocketvault.app.ui.VaultViewModel
import com.pocketvault.app.ui.screens.CashFlowDetailScreen
import com.pocketvault.app.ui.screens.OverviewScreen
import com.pocketvault.app.ui.screens.RecurringHistoryRequest
import com.pocketvault.app.ui.screens.RecurringHistoryScreen
import com.pocketvault.app.ui.screens.SpendingScreen
import com.pocketvault.app.ui.screens.VaultHubScreen
import com.pocketvault.app.ui.screens.VaultLockScreen
import com.pocketvault.app.ui.screens.WealthScreen
import com.pocketvault.app.ui.theme.CoralAlert
import com.pocketvault.app.ui.theme.PocketVaultTheme
import java.time.LocalDate

private enum class PocketTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Default.Dashboard),
    SPENDING("Spending", Icons.Default.PieChart),
    WEALTH("Wealth", Icons.Default.AccountBalanceWallet),
    VAULT("Vault", Icons.Default.Shield),
}

private data class NavDestination(
    val tab: Int,
    val spendingSubTab: Int = 0,
    val wealthSubTab: Int = 0,
)

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PocketVaultTheme {
                PocketVaultRoot(
                    onPromptBiometric = { title, subtitle, onSuccess, onError ->
                        launchBiometricPrompt(title, subtitle, onSuccess, onError)
                    },
                    resolveFileName = { uri -> queryDisplayName(uri) },
                    onInstallApkFile = { apkFile ->
                        (application as PocketVaultApp).repository.appUpdater
                            .launchInstallerOrPermissionSettings(this, apkFile)
                    },
                )
            }
        }
    }

    private fun launchBiometricPrompt(
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            },
        )
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    private fun queryDisplayName(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return@runCatching cursor.getString(idx)?.takeIf { it.isNotBlank() }
            }
        }
        null
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "statement.csv"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PocketVaultRoot(
    viewModel: VaultViewModel = viewModel(),
    onPromptBiometric: (title: String, subtitle: String, onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit,
    resolveFileName: (Uri) -> String,
    onInstallApkFile: (java.io.File) -> Boolean,
) {
    val state by viewModel.state.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val pendingImport by viewModel.pendingImport.collectAsState()
    val ollamaModels by viewModel.ollamaModels.collectAsState()
    val updateInfo by viewModel.updateInfo.collectAsState()
    val downloadProgressPct by viewModel.downloadProgressPct.collectAsState()
    val pendingAdpReview by viewModel.pendingAdpReview.collectAsState()
    var importAccountTarget by remember { mutableStateOf("acct_default_import") }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreFileName by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Register ActivityResultLaunchers unconditionally at the root composable so they are
    // never unmounted/re-registered across lock screen or sub-screen transitions.
    val openDocsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val uris = buildList {
                val clip = data?.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i)?.uri?.let { add(it) }
                    }
                } else {
                    data?.data?.let { add(it) }
                }
            }
            if (uris.isNotEmpty()) {
                val files = uris.map { uri -> uri to resolveFileName(uri) }
                viewModel.previewImportBatch(files, importAccountTarget)
            }
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val pw = pendingExportPassword
        pendingExportPassword = null
        if (uri != null && !pw.isNullOrEmpty()) {
            viewModel.exportEncryptedBackup(uri, pw)
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
            pendingRestoreFileName = resolveFileName(uri)
        }
    }

    val adpPaystubLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                viewModel.importAdpPaystubPdf(uri, resolveFileName(uri))
            }
        }
    }

    val taxFormLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val uris = buildList {
                val clip = data?.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i)?.uri?.let { add(it) }
                    }
                } else {
                    data?.data?.let { add(it) }
                }
            }
            uris.forEach { uri ->
                viewModel.importTaxFormPdf(uri, resolveFileName(uri))
            }
        }
    }

    fun launchTaxFormPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        runCatching {
            taxFormLauncher.launch(intent)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            runCatching {
                taxFormLauncher.launch(Intent.createChooser(fallback, "Choose W-2 or 1099 PDF"))
            }.onFailure { err ->
                viewModel.showMessage("Could not open PDF picker: ${err.message}")
            }
        }
    }

    fun launchAdpPaystubPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("application/pdf", "image/png", "image/jpeg", "image/webp", "image/*"),
            )
        }
        runCatching {
            adpPaystubLauncher.launch(intent)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            runCatching {
                adpPaystubLauncher.launch(Intent.createChooser(fallback, "Choose ADP Paystub PDF or PNG"))
            }.onFailure { err ->
                viewModel.showMessage("Could not open file picker: ${err.message}")
            }
        }
    }

    if (!state.isUnlocked) {
        VaultLockScreen(
            isInitialized = state.isInitialized,
            isBusy = isBusy,
            onAuthenticateFingerprint = { isFirstSetup, loadSample, onErr ->
                val title = if (isFirstSetup) "Create PocketVault" else "Unlock PocketVault"
                val subtitle = if (isFirstSetup) {
                    "Verify your fingerprint to secure your encrypted vault"
                } else {
                    "Touch your fingerprint sensor to open your vault"
                }
                onPromptBiometric(
                    title,
                    subtitle,
                    {
                        if (isFirstSetup) {
                            viewModel.setupFingerprintVault(loadSample, onErr)
                        } else {
                            viewModel.unlockWithBiometrics(onErr)
                        }
                    },
                    onErr,
                )
            },
        )
        return
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var spendingSubTab by remember { mutableIntStateOf(0) }
    var wealthSubTab by remember { mutableIntStateOf(0) }
    var spendingCategoryFilter by remember { mutableStateOf<String?>(null) }
    var scrollToTransactionsTick by remember { mutableIntStateOf(0) }
    val navBackStack = remember { mutableStateListOf<NavDestination>() }
    var activeRecurringHistory by remember { mutableStateOf<RecurringHistoryRequest?>(null) }
    var showCashFlowDetail by remember { mutableStateOf(false) }

    fun navigateTo(
        newTab: Int,
        newSpendingSubTab: Int = spendingSubTab,
        newWealthSubTab: Int = wealthSubTab,
    ) {
        val current = NavDestination(selectedTab, spendingSubTab, wealthSubTab)
        val target = NavDestination(newTab, newSpendingSubTab, newWealthSubTab)
        if (current != target) {
            navBackStack.add(current)
            if (navBackStack.size > 25) {
                navBackStack.removeAt(0)
            }
            selectedTab = newTab
            spendingSubTab = newSpendingSubTab
            wealthSubTab = newWealthSubTab
        }
    }

    val recurringReq = activeRecurringHistory
    if (recurringReq != null) {
        BackHandler(enabled = true) {
            activeRecurringHistory = null
        }
        RecurringHistoryScreen(
            request = recurringReq,
            state = state,
            onBack = { activeRecurringHistory = null },
            onClearAlert = { alertId -> viewModel.dismissAlert(alertId) },
            onMarkNotRecurring = { key, name -> viewModel.ignoreRecurringMerchant(key, name) },
        )
        return
    }

    if (showCashFlowDetail) {
        BackHandler(enabled = true) {
            showCashFlowDetail = false
        }
        CashFlowDetailScreen(
            state = state,
            onBack = { showCashFlowDetail = false },
            onMarkAsTransfer = { tx ->
                viewModel.recategorizeTransaction(tx, com.pocketvault.app.data.model.DefaultCategories.TRANSFERS, false)
            },
            onMarkAsShoppingReturn = { tx ->
                viewModel.recategorizeTransaction(tx, com.pocketvault.app.data.model.DefaultCategories.SHOPPING, false)
            },
        )
        return
    }

    val canNavigateBack = pendingImport != null ||
        navBackStack.isNotEmpty() ||
        selectedTab != 0 ||
        spendingSubTab != 0 ||
        wealthSubTab != 0

    BackHandler(enabled = canNavigateBack) {
        when {
            pendingImport != null -> viewModel.dismissImportPreview()
            navBackStack.isNotEmpty() -> {
                val prev = navBackStack.removeAt(navBackStack.lastIndex)
                selectedTab = prev.tab
                spendingSubTab = prev.spendingSubTab
                wealthSubTab = prev.wealthSubTab
            }
            selectedTab == PocketTab.SPENDING.ordinal && spendingSubTab != 0 -> {
                spendingSubTab = 0
            }
            selectedTab == PocketTab.WEALTH.ordinal && wealthSubTab != 0 -> {
                wealthSubTab = 0
            }
            else -> {
                selectedTab = 0
            }
        }
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PocketVault") },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                PocketTab.entries.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { navigateTo(idx) },
                        icon = {
                            if (tab == PocketTab.SPENDING && state.increasingAlerts.isNotEmpty()) {
                                BadgedBox(
                                    badge = {
                                        Badge(containerColor = CoralAlert) {
                                            Text("${state.increasingAlerts.size}")
                                        }
                                    },
                                ) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (PocketTab.entries[selectedTab]) {
                PocketTab.OVERVIEW -> OverviewScreen(
                    state = state,
                    onNavigateToAlerts = {
                        navigateTo(PocketTab.SPENDING.ordinal, newSpendingSubTab = 2)
                    },
                    onNavigateToSpending = {
                        spendingCategoryFilter = null
                        viewModel.selectTimeframe(com.pocketvault.app.domain.analytics.Timeframe.MONTHLY)
                        navigateTo(PocketTab.SPENDING.ordinal, newSpendingSubTab = 0)
                    },
                    onNavigateToSpendingCategory = { categoryId ->
                        spendingCategoryFilter = categoryId
                        scrollToTransactionsTick++
                        navigateTo(PocketTab.SPENDING.ordinal, newSpendingSubTab = 0)
                    },
                    onNavigateToIncome = { showCashFlowDetail = true },
                    onNavigateToVaultHub = { navigateTo(PocketTab.VAULT.ordinal) },
                    onSyncSimpleFin = { viewModel.syncSimpleFin() },
                    onLoadSampleData = { viewModel.loadSampleData() },
                    onOpenRecurringHistory = { activeRecurringHistory = it },
                    onUploadAdpPaystub = { launchAdpPaystubPicker() },
                    onDismissPaystubReminder = { viewModel.dismissMonthlyPaystubReminder() },
                )
                PocketTab.SPENDING -> SpendingScreen(
                    state = state,
                    selectedSubTab = spendingSubTab,
                    onSelectSubTab = { navigateTo(PocketTab.SPENDING.ordinal, newSpendingSubTab = it) },
                    selectedCategoryFilter = spendingCategoryFilter,
                    onSelectCategoryFilter = { spendingCategoryFilter = it },
                    scrollToTransactionsTick = scrollToTransactionsTick,
                    onConsumedScrollToTransactions = { scrollToTransactionsTick = 0 },
                    onSelectTimeframe = { viewModel.selectTimeframe(it) },
                    onRecategorize = { tx, catId, createRule, pattern ->
                        viewModel.recategorizeTransaction(tx, catId, createRule, pattern)
                    },
                    onSaveBudget = { catId, limit, pct -> viewModel.saveBudget(catId, limit, pct) },
                    onDeleteBudget = { viewModel.deleteBudget(it) },
                    onMarkAsTransfer = { tx ->
                        viewModel.recategorizeTransaction(tx, com.pocketvault.app.data.model.DefaultCategories.TRANSFERS, false)
                    },
                    onDismissAlert = { viewModel.dismissAlert(it) },
                    onDismissAllAlerts = { viewModel.dismissAllAlerts() },
                    onRestoreDismissedAlerts = { viewModel.restoreDismissedAlerts() },
                    onOpenRecurringHistory = { activeRecurringHistory = it },
                    onSaveCategory = { id, name, colorHex -> viewModel.saveCategory(id, name, colorHex) },
                    onDeleteCategory = { id, name -> viewModel.deleteCategory(id, name) },
                )
                PocketTab.WEALTH -> WealthScreen(
                    state = state,
                    selectedSubTab = wealthSubTab,
                    onSelectSubTab = { navigateTo(PocketTab.WEALTH.ordinal, newWealthSubTab = it) },
                    onSaveAccountLayout = { ids, groups -> viewModel.saveAccountLayout(ids, groups) },
                    onOpenCashFlowDetail = { showCashFlowDetail = true },
                    onUploadAdpPaystub = { launchAdpPaystubPicker() },
                    onSaveAdpPaystub = {
                        viewModel.saveAdpPaystubSummary(it)
                        viewModel.clearPendingAdpReview()
                    },
                    pendingAdpReview = pendingAdpReview,
                    onDismissAdpReview = { viewModel.clearPendingAdpReview() },
                    onUploadTaxForm = { launchTaxFormPicker() },
                    onSaveTaxForm = { viewModel.saveTaxFormSummary(it) },
                    onDeleteTaxForm = { id, label -> viewModel.deleteTaxForm(id, label) },
                    onSaveFinishProsAnnualComp = { year, cents -> viewModel.saveFinishProsAnnualComp(year, cents) },
                    onMarkAsTransfer = { tx ->
                        viewModel.recategorizeTransaction(tx, com.pocketvault.app.data.model.DefaultCategories.TRANSFERS, false)
                    },
                    onMarkAsShoppingReturn = { tx ->
                        viewModel.recategorizeTransaction(tx, com.pocketvault.app.data.model.DefaultCategories.SHOPPING, false)
                    },
                    onRecalculateNetWorth = { viewModel.recalculateNetWorthHistory() },
                    onSearch401kHistory = { yr -> viewModel.search401kHistory(yr) },
                )
                PocketTab.VAULT -> VaultHubScreen(
                    state = state,
                    isBusy = isBusy,
                    pendingImport = pendingImport,
                    ollamaModels = ollamaModels,
                    updateInfo = updateInfo,
                    downloadProgressPct = downloadProgressPct,
                    onConnectSimpleFin = { viewModel.connectSimpleFin(it) },
                    onSyncSimpleFin = { viewModel.syncSimpleFin() },
                    onSyncSimpleFinFullHistory = { viewModel.syncSimpleFinFullHistory() },
                    onDisconnectSimpleFin = { viewModel.disconnectSimpleFin() },
                    onAddManualAccount = { name, inst, type, cents ->
                        viewModel.addManualAccount(name, inst, type, cents)
                    },
                    onPickImportFiles = { acctId ->
                        importAccountTarget = acctId
                        val primaryIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                        runCatching {
                            openDocsLauncher.launch(primaryIntent)
                        }.onFailure { primaryErr ->
                            val fallbackIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "*/*"
                                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                            }
                            runCatching {
                                openDocsLauncher.launch(Intent.createChooser(fallbackIntent, "Choose CSV, Excel, or PDF files"))
                            }.onFailure { fallbackErr ->
                                viewModel.showMessage("Could not open file picker: ${fallbackErr.message ?: primaryErr.message}")
                            }
                        }
                    },
                    onCleanupDuplicates = { viewModel.cleanupDuplicateTransactions() },
                    onDeleteImportBatch = { id, name -> viewModel.deleteImportBatch(id, name) },
                    onReparsePdfWithOllama = { acctId -> viewModel.reparsePendingPdfWithOllama(acctId) },
                    onCommitImport = { acctId, invert -> viewModel.commitPendingImport(acctId, invert) },
                    onDismissImportPreview = { viewModel.dismissImportPreview() },
                    onDeleteRule = { viewModel.deleteCustomRule(it) },
                    onSaveOllama = { enabled, url, model -> viewModel.saveOllamaSettings(enabled, url, model) },
                    onTestOllama = { viewModel.testOllama(it) },
                    onRunOllamaCategorizer = { viewModel.runOllamaCategorizer() },
                    onCheckForUpdates = { viewModel.checkForUpdates() },
                    onDownloadAndInstallUpdate = {
                        viewModel.downloadAndInstallUpdate(onApkReady = onInstallApkFile)
                    },
                    onSaveGitHubUpdateSettings = { repo, token -> viewModel.saveGitHubUpdateSettings(repo, token) },
                    onClearGitHubUpdateToken = { viewModel.clearGitHubUpdateToken() },
                    onLoadSampleData = { viewModel.loadSampleData() },
                    onClearSampleData = { viewModel.clearSampleData() },
                    onToggleBiometrics = { viewModel.toggleBiometrics(it) },
                    onExportBackup = { password ->
                        pendingExportPassword = password
                        createBackupLauncher.launch("PocketVault_Backup_${LocalDate.now()}.pvbackup")
                    },
                    onPickRestoreBackup = {
                        runCatching {
                            restoreBackupLauncher.launch(arrayOf("*/*"))
                        }.onFailure { err ->
                            viewModel.showMessage("Could not open backup picker: ${err.message}")
                        }
                    },
                    pendingRestoreFileName = pendingRestoreFileName,
                    onConfirmRestoreBackup = { password ->
                        val uri = pendingRestoreUri
                        pendingRestoreUri = null
                        pendingRestoreFileName = null
                        if (uri != null) {
                            viewModel.restoreEncryptedBackup(uri, password)
                        }
                    },
                    onDismissRestoreBackup = {
                        pendingRestoreUri = null
                        pendingRestoreFileName = null
                    },
                    onLockVault = { viewModel.lockVault() },
                )
            }
        }
    }
}
