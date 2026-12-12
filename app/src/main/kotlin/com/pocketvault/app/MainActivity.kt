package com.pocketvault.app

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocketvault.app.ui.VaultViewModel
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

    private fun queryDisplayName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx) ?: "statement.csv"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "statement.csv"
    }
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
    var activeRecurringHistory by remember { mutableStateOf<RecurringHistoryRequest?>(null) }
    var importAccountTarget by remember { mutableStateOf("acct_default_import") }
    val snackbarHostState = remember { SnackbarHostState() }

    val recurringReq = activeRecurringHistory
    if (recurringReq != null) {
        RecurringHistoryScreen(
            request = recurringReq,
            state = state,
            onBack = { activeRecurringHistory = null },
            onClearAlert = { alertId -> viewModel.dismissAlert(alertId) },
            onMarkNotRecurring = { key, name -> viewModel.ignoreRecurringMerchant(key, name) },
        )
        return
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val openDocsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            val files = uris.map { uri -> uri to resolveFileName(uri) }
            viewModel.previewImportBatch(files, importAccountTarget)
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportEncryptedBackup(uri)
        }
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
                        onClick = { selectedTab = idx },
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
                        spendingSubTab = 2
                        selectedTab = PocketTab.SPENDING.ordinal
                    },
                    onNavigateToSpending = {
                        spendingSubTab = 0
                        selectedTab = PocketTab.SPENDING.ordinal
                    },
                    onNavigateToVaultHub = { selectedTab = PocketTab.VAULT.ordinal },
                    onSyncSimpleFin = { viewModel.syncSimpleFin() },
                    onLoadSampleData = { viewModel.loadSampleData() },
                    onOpenRecurringHistory = { activeRecurringHistory = it },
                )
                PocketTab.SPENDING -> SpendingScreen(
                    state = state,
                    selectedSubTab = spendingSubTab,
                    onSelectSubTab = { spendingSubTab = it },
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
                )
                PocketTab.WEALTH -> WealthScreen(
                    state = state,
                    onSaveAccountLayout = { ids, groups -> viewModel.saveAccountLayout(ids, groups) },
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
                        openDocsLauncher.launch(
                            arrayOf(
                                "text/csv",
                                "text/comma-separated-values",
                                "application/pdf",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/octet-stream",
                                "*/*",
                            ),
                        )
                    },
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
                    onExportBackup = {
                        createBackupLauncher.launch("pocketvault-backup-${LocalDate.now()}.db.enc")
                    },
                    onLockVault = { viewModel.lockVault() },
                )
            }
        }
    }
}
