package com.pocketvault.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pocketvault.app.BuildConfig
import com.pocketvault.app.data.PendingBatchImportPreview
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.data.model.AccountType
import com.pocketvault.app.data.model.ImportSourceType
import com.pocketvault.app.data.update.AppUpdateInfo
import com.pocketvault.app.ui.components.MoneyFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun VaultHubScreen(
    state: VaultState,
    isBusy: Boolean,
    pendingImport: PendingBatchImportPreview?,
    ollamaModels: List<String>,
    updateInfo: AppUpdateInfo?,
    downloadProgressPct: Int?,
    onConnectSimpleFin: (String) -> Unit,
    onSyncSimpleFin: () -> Unit,
    onSyncSimpleFinFullHistory: () -> Unit = {},
    onDisconnectSimpleFin: () -> Unit,
    onAddManualAccount: (name: String, institution: String, type: AccountType, balanceCents: Long) -> Unit,
    onPickImportFiles: (targetAccountId: String) -> Unit,
    onCleanupDuplicates: () -> Unit = {},
    onDeleteImportBatch: (batchId: String, fileName: String) -> Unit = { _, _ -> },
    onReparsePdfWithOllama: (targetAccountId: String) -> Unit,
    onCommitImport: (targetAccountId: String, invertAmounts: Boolean) -> Unit,
    onDismissImportPreview: () -> Unit,
    onDeleteRule: (String) -> Unit,
    onSaveOllama: (enabled: Boolean, baseUrl: String, model: String) -> Unit,
    onTestOllama: (baseUrl: String) -> Unit,
    onRunOllamaCategorizer: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onSaveGitHubUpdateSettings: (repoSlug: String, token: String?) -> Unit,
    onClearGitHubUpdateToken: () -> Unit,
    onLoadSampleData: () -> Unit,
    onClearSampleData: () -> Unit,
    onToggleBiometrics: (Boolean) -> Unit,
    onExportBackup: (password: String) -> Unit,
    onPickRestoreBackup: () -> Unit,
    pendingRestoreFileName: String? = null,
    onConfirmRestoreBackup: (password: String) -> Unit = {},
    onDismissRestoreBackup: () -> Unit = {},
    onLockVault: () -> Unit,
) {
    var setupToken by remember { mutableStateOf("") }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var showImportedFilesDialog by remember { mutableStateOf(false) }
    var showExportBackupDialog by remember { mutableStateOf(false) }
    val importedFileBatches = remember(state.importBatches) {
        state.importBatches
            .filter { it.sourceType != ImportSourceType.SIMPLEFIN }
            .sortedByDescending { it.importedAtEpochMs }
    }
    var selectedImportAccountId by remember(state.accounts) {
        mutableStateOf(
            state.accounts.firstOrNull()?.id ?: "acct_default_import",
        )
    }
    var ollamaEnabled by remember(state.isOllamaEnabled) { mutableStateOf(state.isOllamaEnabled) }
    var ollamaUrl by remember(state.ollamaUrl) { mutableStateOf(state.ollamaUrl) }
    var ollamaModel by remember(state.ollamaModel) { mutableStateOf(state.ollamaModel) }
    var githubTokenInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Vault & Connections", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        // 1. Batch Document Importer (CSV / Excel / PDF) with Account Picker
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Batch Import Statements (PDF, CSV, Excel)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Select one or multiple PDF statements, CSVs, or .xlsx files directly from your phone. Everything is parsed on-device with automatic deduplication.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.accounts.isNotEmpty()) {
                        Text(
                            text = "Import into account:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.accounts, key = { it.id }) { acct ->
                                FilterChip(
                                    selected = selectedImportAccountId == acct.id,
                                    onClick = { selectedImportAccountId = acct.id },
                                    label = { Text("${acct.name} (${acct.type.label})") },
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Tip: Add your checking or credit card account first so statements stay organized.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onPickImportFiles(selectedImportAccountId) },
                            enabled = !isBusy,
                        ) {
                            Text("Choose Files")
                        }
                        OutlinedButton(onClick = { showAddAccountDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Account")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { showImportedFilesDialog = true }) {
                            Text(
                                if (importedFileBatches.isEmpty()) {
                                    "Imported Files"
                                } else {
                                    "Imported Files (${importedFileBatches.size})"
                                },
                            )
                        }
                        OutlinedButton(onClick = onCleanupDuplicates, enabled = !isBusy) {
                            Text("Remove Duplicates")
                        }
                    }
                }
            }
        }

        // 2. SimpleFIN Bridge Live Bank & Investment Sync
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("SimpleFIN Bridge (Live Sync)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Connect checking, credit cards, and brokerage accounts directly from your phone. Your Access URL is stored encrypted inside SQLCipher.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.isSimpleFinConnected) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onSyncSimpleFin, enabled = !isBusy) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sync Now")
                            }
                            OutlinedButton(onClick = onSyncSimpleFinFullHistory, enabled = !isBusy) {
                                Text("Pull Full History")
                            }
                        }
                        Text(
                            text = "Sync Now pulls the last 90 days. Pull Full History walks back in 85-day windows (up to 3 years) to fetch everything your bank exposes via SimpleFIN.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = onDisconnectSimpleFin, enabled = !isBusy) {
                            Text("Disconnect SimpleFIN")
                        }
                    } else {
                        OutlinedTextField(
                            value = setupToken,
                            onValueChange = { setupToken = it },
                            label = { Text("Paste SimpleFIN Setup Token") },
                            placeholder = { Text("aHR0cHM6Ly9iZXRhLWJyaWRnZS...") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                onConnectSimpleFin(setupToken)
                                setupToken = ""
                            },
                            enabled = !isBusy && setupToken.trim().length > 10,
                        ) {
                            Text("Claim Token & Connect")
                        }
                    }
                }
            }
        }

        // 3. In-App Updates (GitHub Releases)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("App Updates (v${BuildConfig.VERSION_NAME})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Check GitHub Releases and install updates in one tap without manually browsing for APKs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onCheckForUpdates, enabled = !isBusy) {
                            Text("Check for Updates")
                        }
                        if (updateInfo != null && updateInfo.isUpdateAvailable) {
                            FilledTonalButton(onClick = onDownloadAndInstallUpdate, enabled = !isBusy) {
                                Text("Install ${updateInfo.latestTag}")
                            }
                        }
                    }
                    if (downloadProgressPct != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Downloading update… $downloadProgressPct%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            LinearProgressIndicator(
                                progress = { downloadProgressPct / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (updateInfo != null) {
                        Text(
                            text = if (updateInfo.isUpdateAvailable) {
                                "New release ready: ${updateInfo.releaseName} (${updateInfo.apkSizeBytes / (1024 * 1024)} MB)"
                            } else {
                                "Up to date (${updateInfo.latestTag})"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = "Your encrypted vault data is preserved automatically when installing updates.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 4. Optional Local AI (Ollama on Home Wi-Fi)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Optional Local AI (Ollama)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Switch(
                            checked = ollamaEnabled,
                            onCheckedChange = {
                                ollamaEnabled = it
                                onSaveOllama(it, ollamaUrl, ollamaModel)
                            },
                        )
                    }
                    Text(
                        text = "Off by default. Connects only to your PC's private LAN IP on home Wi-Fi to help parse messy PDFs or categorize unknown merchants.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (ollamaEnabled) {
                        OutlinedTextField(
                            value = ollamaUrl,
                            onValueChange = { ollamaUrl = it },
                            label = { Text("LAN Ollama URL") },
                            placeholder = { Text("http://192.168.1.50:11434") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = ollamaModel,
                            onValueChange = { ollamaModel = it },
                            label = { Text("Model Name") },
                            placeholder = { Text("llama3.2") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (ollamaModels.isNotEmpty()) {
                            Text(
                                text = "Available: ${ollamaModels.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { onSaveOllama(true, ollamaUrl, ollamaModel) }) {
                                Text("Save")
                            }
                            OutlinedButton(onClick = { onTestOllama(ollamaUrl) }, enabled = !isBusy) {
                                Text("Test LAN")
                            }
                            OutlinedButton(onClick = onRunOllamaCategorizer, enabled = !isBusy) {
                                Text("Categorize Unknowns")
                            }
                        }
                    }
                }
            }
        }

        // 5. Privacy, Biometrics & Portable Encrypted Backup / Restore
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Privacy, Security & Transfer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Protected by Device Fingerprint (Android Keystore AES-256). Export a password-encrypted .pvbackup file to transfer all accounts, transactions, holdings, paystubs, tax forms, rules, budgets, and SimpleFIN connection to a new phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { showExportBackupDialog = true }, enabled = !isBusy) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export Backup")
                        }
                        OutlinedButton(onClick = onPickRestoreBackup, enabled = !isBusy) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore Backup")
                        }
                    }
                    FilledTonalButton(onClick = onLockVault) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Lock Vault")
                    }
                }
            }
        }

        // 7. Custom Rules List
        if (state.userRules.isNotEmpty()) {
            val catMap = state.categories.associateBy { it.id }
            item {
                Text("Remembered Auto-Categorization Rules (${state.userRules.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(state.userRules, key = { it.id }) { rule ->
                val catName = catMap[rule.categoryId]?.name ?: "Unknown"
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("\"${rule.pattern}\" → $catName", fontWeight = FontWeight.Medium)
                            Text(
                                "Auto-applied to matching current & future charges",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onDeleteRule(rule.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete rule")
                        }
                    }
                }
            }
        }
    }

    // Batch Import Preview Dialog
    if (pendingImport != null) {
        var invertAmounts by remember(pendingImport) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onDismissImportPreview,
            title = { Text("Batch Import (${pendingImport.files.size} file${if (pendingImport.files.size == 1) "" else "s"})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Extracted ${pendingImport.totalRows} transactions (${pendingImport.totalDuplicates} duplicates will be skipped).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    // Per-file summary
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        pendingImport.files.take(6).forEach { f ->
                            val detail = if (f.errorMessage != null) {
                                "Error: ${f.errorMessage}"
                            } else {
                                "${f.rows.size} rows"
                            }
                            Text(
                                text = "• ${f.fileName} ($detail)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (f.errorMessage != null || f.rows.isEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        if (pendingImport.files.size > 6) {
                            Text(
                                text = "+ ${pendingImport.files.size - 6} more file(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = invertAmounts, onCheckedChange = { invertAmounts = it })
                        Text("Invert +/- signs (e.g. credit card CSV)", style = MaterialTheme.typography.bodySmall)
                    }
                    if (pendingImport.hasAnyPdf && state.isOllamaEnabled) {
                        OutlinedButton(
                            onClick = { onReparsePdfWithOllama(selectedImportAccountId) },
                            enabled = !isBusy,
                        ) {
                            Text("Re-parse PDFs with Local Ollama")
                        }
                    }
                    LazyColumn(modifier = Modifier.height(170.dp)) {
                        items(pendingImport.allRows.take(30)) { row ->
                            val amt = if (invertAmounts) -row.amountCents else row.amountCents
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(row.merchant, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    Text(row.postedDate.toString(), style = MaterialTheme.typography.labelSmall)
                                }
                                Text(MoneyFormat.formatSigned(amt), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onCommitImport(selectedImportAccountId, invertAmounts) },
                    enabled = pendingImport.totalRows > 0 && !isBusy,
                ) { Text("Import All") }
            },
            dismissButton = {
                TextButton(onClick = onDismissImportPreview) { Text("Cancel") }
            },
        )
    }

    // Add Manual Account Dialog
    if (showAddAccountDialog) {
        var name by remember { mutableStateOf("") }
        var institution by remember { mutableStateOf("") }
        var balance by remember { mutableStateOf("0") }
        var type by remember { mutableStateOf(AccountType.CHECKING) }

        AlertDialog(
            onDismissRequest = { showAddAccountDialog = false },
            title = { Text("Add Manual Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Account Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = institution,
                        onValueChange = { institution = it },
                        label = { Text("Bank / Brokerage") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = balance,
                        onValueChange = { balance = it },
                        label = { Text("Current Balance (USD)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(modifier = Modifier.height(150.dp)) {
                        items(AccountType.entries) { t ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { type = t }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = type == t, onClick = { type = t })
                                Text(t.label, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = ((balance.toDoubleOrNull() ?: 0.0) * 100).toLong()
                        if (name.isNotBlank()) {
                            onAddManualAccount(name, institution, type, cents)
                            showAddAccountDialog = false
                        }
                    },
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddAccountDialog = false }) { Text("Cancel") }
            },
        )
    }

    // Export Portable Encrypted Backup Dialog
    if (showExportBackupDialog) {
        var password by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        var errorText by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showExportBackupDialog = false },
            title = { Text("Export Encrypted Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Create a password-encrypted .pvbackup file containing all accounts, transactions, holdings, paystubs, tax forms, budgets, rules, and SimpleFIN connection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            errorText = null
                        },
                        label = { Text("Backup Password (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            errorText = null
                        },
                        label = { Text("Confirm Backup Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (errorText != null) {
                        Text(
                            text = errorText!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when {
                            password.length < 6 -> errorText = "Password must be at least 6 characters."
                            password != confirmPassword -> errorText = "Passwords do not match."
                            else -> {
                                val chosen = password
                                showExportBackupDialog = false
                                onExportBackup(chosen)
                            }
                        }
                    },
                ) { Text("Save Backup") }
            },
            dismissButton = {
                TextButton(onClick = { showExportBackupDialog = false }) { Text("Cancel") }
            },
        )
    }

    // Restore Portable Encrypted Backup Dialog
    if (pendingRestoreFileName != null) {
        var restorePassword by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = onDismissRestoreBackup,
            title = { Text("Restore Encrypted Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "File: $pendingRestoreFileName",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Enter the password used when creating this backup. Restoring will replace any current data on this phone with the backup contents.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = restorePassword,
                        onValueChange = { restorePassword = it },
                        label = { Text("Backup Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onConfirmRestoreBackup(restorePassword) },
                    enabled = restorePassword.isNotEmpty() && !isBusy,
                ) { Text("Restore Now") }
            },
            dismissButton = {
                TextButton(onClick = onDismissRestoreBackup) { Text("Cancel") }
            },
        )
    }

    // Imported Files History Dialog
    if (showImportedFilesDialog) {
        val acctMap = remember(state.accounts) { state.accounts.associateBy { it.id } }
        val batchAccountMap = remember(state.transactions, acctMap) {
            state.transactions
                .mapNotNull { tx -> tx.importBatchId?.let { batchId -> batchId to acctMap[tx.accountId]?.shortAccountLabel } }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, labels) -> labels.filterNotNull().firstOrNull() }
        }
        val tsFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy • h:mm a") }

        AlertDialog(
            onDismissRequest = { showImportedFilesDialog = false },
            title = { Text("Imported Files (${importedFileBatches.size})") },
            text = {
                if (importedFileBatches.isEmpty()) {
                    Text(
                        text = "No CSV, Excel, or PDF files have been imported yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(importedFileBatches, key = { it.id }) { batch ->
                            val importedAt = Instant.ofEpochMilli(batch.importedAtEpochMs)
                                .atZone(ZoneId.systemDefault())
                                .format(tsFmt)
                            val acctLabel = batchAccountMap[batch.id]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = batch.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (!acctLabel.isNullOrBlank()) {
                                        Text(
                                            text = acctLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Text(
                                        text = "${batch.sourceType.name} • ${batch.rowCount} added • ${batch.duplicateCount} dupes skipped",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = importedAt,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteImportBatch(batch.id, batch.fileName) },
                                    enabled = !isBusy,
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Undo import ${batch.fileName}",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(top = 6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showImportedFilesDialog = false }) { Text("Close") }
            },
        )
    }
}
