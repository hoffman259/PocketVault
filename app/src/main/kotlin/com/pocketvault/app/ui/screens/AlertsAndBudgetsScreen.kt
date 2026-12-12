package com.pocketvault.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.TrendingUp
import com.pocketvault.app.data.model.VaultSettingsKeys
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.data.model.DefaultCategories
import com.pocketvault.app.data.model.Transaction
import com.pocketvault.app.domain.analytics.BudgetStatus
import com.pocketvault.app.domain.analytics.IncreaseAlertType
import com.pocketvault.app.domain.analytics.IncreasingSpendAlert
import com.pocketvault.app.ui.components.MoneyFormat
import com.pocketvault.app.ui.theme.AmberWarning
import com.pocketvault.app.ui.theme.CoralAlert
import com.pocketvault.app.ui.theme.PositiveGreen
import kotlin.math.roundToInt

@Composable
fun AlertsAndBudgetsScreen(
    state: VaultState,
    onSaveBudget: (categoryId: String, monthlyLimitCents: Long, alertThresholdPct: Int) -> Unit,
    onDeleteBudget: (budgetId: String) -> Unit,
    onMarkAsTransfer: (tx: Transaction) -> Unit = {},
    onDismissAlert: (alertId: String) -> Unit = {},
    onDismissAllAlerts: () -> Unit = {},
    onRestoreDismissedAlerts: () -> Unit = {},
    onOpenRecurringHistory: (RecurringHistoryRequest) -> Unit = {},
) {
    var showAddBudgetDialog by remember { mutableStateOf(false) }
    var inspectingAlert by remember { mutableStateOf<IncreasingSpendAlert?>(null) }
    val txMap = remember(state.transactions) { state.transactions.associateBy { it.id } }
    val hasDismissedAlerts = !state.settings[VaultSettingsKeys.DISMISSED_ALERT_IDS].isNullOrBlank()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.TrendingUp, contentDescription = null, tint = CoralAlert)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Increasing Spend",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (state.increasingAlerts.isNotEmpty()) {
                    TextButton(onClick = onDismissAllAlerts) {
                        Text("Clear All")
                    }
                } else if (hasDismissedAlerts) {
                    TextButton(onClick = onRestoreDismissedAlerts) {
                        Text("Restore")
                    }
                }
            }
            Text(
                text = "Flags rising categories, recurring hikes, and unusual charges. Tap any alert for details or X to clear.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        if (state.increasingAlerts.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Text(
                        text = "All clear! Once you have 2+ months of transactions, any category creep or bill hikes will appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(state.increasingAlerts, key = { it.id }) { alert ->
                val badgeColor = when (alert.type) {
                    IncreaseAlertType.SUBSCRIPTION_HIKE -> CoralAlert
                    IncreaseAlertType.CATEGORY_CREEP -> AmberWarning
                    IncreaseAlertType.ANOMALY -> MaterialTheme.colorScheme.error
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (alert.type == IncreaseAlertType.SUBSCRIPTION_HIKE && !alert.merchantKey.isNullOrBlank()) {
                                onOpenRecurringHistory(
                                    RecurringHistoryRequest(
                                        merchantName = alert.merchantName ?: alert.title,
                                        merchantKey = alert.merchantKey,
                                        cadence = alert.cadence ?: com.pocketvault.app.domain.analytics.RecurringCadence.MONTHLY,
                                        alertId = alert.id,
                                    ),
                                )
                            } else {
                                inspectingAlert = alert
                            }
                        },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(badgeColor.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = alert.type.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "+${MoneyFormat.format(alert.deltaCents)} (+${alert.percentIncrease.roundToInt()}%)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = badgeColor,
                                    fontWeight = FontWeight.Bold,
                                )
                                IconButton(
                                    onClick = { onDismissAlert(alert.id) },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear alert",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(alert.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${alert.subtitle} • Baseline ${MoneyFormat.format(alert.previousCents)} → Now ${MoneyFormat.format(alert.currentCents)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!alert.accountLabel.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Account: ${alert.accountLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        // Monthly Budgets Section
        item {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Monthly Budgets",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                FilledTonalButton(onClick = { showAddBudgetDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Set Budget")
                }
            }
        }

        if (state.budgetProgress.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Text(
                        text = "No monthly budgets configured yet. Tap 'Set Budget' to add targets and pacing alerts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(state.budgetProgress, key = { it.budget.id }) { bp ->
                val statusColor = when (bp.status) {
                    BudgetStatus.ON_TRACK -> PositiveGreen
                    BudgetStatus.WARNING -> AmberWarning
                    BudgetStatus.OVER_BUDGET -> CoralAlert
                }
                val statusLabel = when (bp.status) {
                    BudgetStatus.ON_TRACK -> "On track"
                    BudgetStatus.WARNING -> "Projected ${MoneyFormat.format(bp.projectedMonthEndCents, true)}"
                    BudgetStatus.OVER_BUDGET -> "Over by ${MoneyFormat.format(-bp.remainingCents, true)}"
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bp.category.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${MoneyFormat.format(bp.spentCents)} of ${MoneyFormat.format(bp.budget.monthlyLimitCents)} • $statusLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = statusColor,
                                )
                            }
                            IconButton(onClick = { onDeleteBudget(bp.budget.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete budget", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (bp.percentUsed / 100.0).toFloat().coerceIn(0f, 1f) },
                            color = statusColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                    }
                }
            }
        }
    }

    // Alert Details Dialog (shows exact account, raw bank description, and one-tap Mark as Transfer)
    val detail = inspectingAlert
    if (detail != null) {
        val linkedTx = detail.transactionId?.let { txMap[it] }
        AlertDialog(
            onDismissRequest = { inspectingAlert = null },
            title = { Text(detail.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(detail.subtitle, style = MaterialTheme.typography.bodyMedium)
                    if (!detail.accountLabel.isNullOrBlank()) {
                        Text(
                            text = "Account: ${detail.accountLabel}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = "Amount: ${MoneyFormat.format(detail.currentCents)} (Baseline: ${MoneyFormat.format(detail.previousCents)})",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (!detail.rawDescription.isNullOrBlank()) {
                        Text(
                            text = "Bank description:\n${detail.rawDescription}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                if (linkedTx != null) {
                    TextButton(
                        onClick = {
                            onMarkAsTransfer(linkedTx)
                            inspectingAlert = null
                        },
                    ) { Text("Mark as Transfer") }
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            onDismissAlert(detail.id)
                            inspectingAlert = null
                        },
                    ) { Text("Clear Alert") }
                    TextButton(onClick = { inspectingAlert = null }) { Text("Close") }
                }
            },
        )
    }

    if (showAddBudgetDialog) {
        val spendCategories = state.categories.filter { !it.isIncome && !it.isTransfer }
        var selectedCatId by remember { mutableStateOf(spendCategories.firstOrNull()?.id.orEmpty()) }
        var limitDollars by remember { mutableStateOf("400") }

        AlertDialog(
            onDismissRequest = { showAddBudgetDialog = false },
            title = { Text("Set Monthly Budget") },
            text = {
                Column {
                    OutlinedTextField(
                        value = limitDollars,
                        onValueChange = { limitDollars = it },
                        label = { Text("Monthly Limit (USD)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(modifier = Modifier.height(220.dp)) {
                        items(spendCategories, key = { it.id }) { cat ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedCatId = cat.id }
                                    .padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = selectedCatId == cat.id, onClick = { selectedCatId = cat.id })
                                Text(cat.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val dollars = limitDollars.toDoubleOrNull() ?: 0.0
                        if (selectedCatId.isNotEmpty() && dollars > 0.0) {
                            onSaveBudget(selectedCatId, (dollars * 100).toLong(), 80)
                            showAddBudgetDialog = false
                        }
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddBudgetDialog = false }) { Text("Cancel") }
            },
        )
    }
}
