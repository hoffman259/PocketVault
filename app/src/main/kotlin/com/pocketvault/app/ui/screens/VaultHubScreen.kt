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
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.pocketvault.app.data.PendingImportPreview
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.data.model.AccountType
import com.pocketvault.app.data.model.ImportSourceType
import com.pocketvault.app.ui.components.MoneyFormat

@Composable
fun VaultHubScreen(
    state: VaultState,
    isBusy: Boolean,
    pendingImport: PendingImportPreview?,
    ollamaModels: List<String>,
    onConnectSimpleFin: (String) -> Unit,
    onSyncSimpleFin: () -> Unit,
    onDisconnectSimpleFin: () -> Unit,
    onAddManualAccount: (name: String, institution: String, type: AccountType, balanceCents: Long) -> Unit,
    onPickImportFile: (targetAccountId: String) -> Unit,
    onReparsePdfWithOllama: (targetAccountId: String) -> Unit,
    onCommitImport: (targetAccountId: String, invertAmounts: Boolean) -> Unit,
    onDismissImportPreview: () -> Unit,
    onDeleteRule: (String) -> Unit,
    onSaveOllama: (enabled: Boolean, baseUrl: String, model: String) -> Unit,
    onTestOllama: (baseUrl: String) -> Unit,
    onRunOllamaCategorizer: () -> Unit,
    onLoadSampleData: () -> Unit,
    onClearSampleData: () -> Unit,
    onToggleBiometrics: (Boolean) -> Unit,
    onExportBackup: () -> Unit,
    onLockVault: () -> Unit,
) {
    var setupToken by remember { mutableStateOf("") }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var selectedImportAccountId by remember(state.accounts) {
        mutableStateOf(state.accounts.firstOrNull()?.id ?: "acct_default_import")
    }
    var ollamaEnabled by remember(state.isOllamaEnabled) { mutableStateOf(state.isOllamaEnabled) }
    var ollamaUrl by remember(state.ollamaUrl) { mutableStateOf(state.ollamaUrl) }
    var ollamaModel by remember(state.ollamaModel) { mutableStateOf(state.ollamaModel) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Vault & Connections", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        // 1. SimpleFIN Bridge Live Bank & Investment Sync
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
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onSyncSimpleFin, enabled = !isBusy) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sync Now")
                            }
                            OutlinedButton(onClick = onDisconnectSimpleFin, enabled = !isBusy) {
                                Text("Disconnect")
                            }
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

        // 2. Document Importer (CSV / Excel / PDF)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Import Statements (CSV, Excel, PDF)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Load bank CSVs, .xlsx exports, or monthly PDF statements directly on-device with automatic duplicate detection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.accounts.isNotEmpty()) {
                        val targetName = state.accounts.firstOrNull { it.id == selectedImportAccountId }?.name
                            ?: state.accounts.first().name
                        Text(
                            text = "Target account: $targetName",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onPickImportFile(selectedImportAccountId) },
                            enabled = !isBusy,
                        ) {
                            Text("Choose File")
                        }
                        OutlinedButton(onClick = { showAddAccountDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Manual Account")
                        }
                    }
                }
            }
        }

        // 3. Optional Local AI (Ollama on Home Wi-Fi)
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

        // 4. Sample Data Toggle
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Sample Data Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Try out all dashboards, net worth charts, budgets, and increasing-spend alerts with 6 months of realistic US sample data. Clearing removes only sample rows.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onLoadSampleData, enabled = !isBusy) {
                            Text(if (state.isSampleDataLoaded) "Reload Sample Data" else "Load Sample Data")
                        }
                        if (state.isSampleDataLoaded) {
                            OutlinedButton(onClick = onClearSampleData, enabled = !isBusy) {
                                Text("Clear Sample Data")
                            }
                        }
                    }
                }
            }
        }

        // 5. Privacy, Biometrics & Encrypted Backup
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Privacy & Security", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Unlock", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Uses Android Keystore hardware-wrapped key",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.biometricAvailable,
                            onCheckedChange = onToggleBiometrics,
                        )
                    }
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onExportBackup, enabled = !isBusy) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export Encrypted DB")
                        }
                        FilledTonalButton(onClick = onLockVault) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Lock Vault")
                        }
                    }
                }
            }
        }

        // 6. Custom Rules List
        if (state.userRules.isNotEmpty()) {
            item {
                Text("Your Custom Categorization Rules", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(state.userRules, key = { it.id }) { rule ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.name, fontWeight = FontWeight.Medium)
                            Text(
                                "${rule.matchType.name}: \"${rule.pattern}\"",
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

    // Import Preview Dialog
    if (pendingImport != null) {
        var invertAmounts by remember(pendingImport.fileName) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onDismissImportPreview,
            title = { Text("Import Preview: ${pendingImport.fileName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Found ${pendingImport.rows.size} transactions (${pendingImport.duplicateFingerprints.size} already in vault and will be skipped).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = invertAmounts, onCheckedChange = { invertAmounts = it })
                        Text("Invert +/- signs (e.g. credit card CSV)", style = MaterialTheme.typography.bodySmall)
                    }
                    if (pendingImport.sourceType == ImportSourceType.PDF && state.isOllamaEnabled) {
                        OutlinedButton(
                            onClick = { onReparsePdfWithOllama(selectedImportAccountId) },
                            enabled = !isBusy,
                        ) {
                            Text("Re-parse PDF with Local Ollama")
                        }
                    }
                    LazyColumn(modifier = Modifier.height(200.dp)) {
                        items(pendingImport.rows.take(25)) { row ->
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
                    enabled = pendingImport.rows.isNotEmpty() && !isBusy,
                ) { Text("Import") }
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
}
