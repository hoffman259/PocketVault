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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.pocketvault.app.data.model.DefaultCategories
import com.pocketvault.app.ui.theme.CoralAlert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.data.model.Transaction
import com.pocketvault.app.domain.analytics.RecurringCharge
import com.pocketvault.app.domain.analytics.Timeframe
import com.pocketvault.app.ui.components.DonutChart
import com.pocketvault.app.ui.components.DonutSlice
import com.pocketvault.app.ui.components.MoneyFormat
import com.pocketvault.app.ui.theme.CoralAlert
import com.pocketvault.app.ui.theme.PositiveGreen
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpendingScreen(
    state: VaultState,
    selectedSubTab: Int,
    onSelectSubTab: (Int) -> Unit,
    onSelectTimeframe: (Timeframe) -> Unit,
    onRecategorize: (tx: Transaction, newCategoryId: String, createRule: Boolean, customPattern: String?) -> Unit,
    onSaveBudget: (categoryId: String, monthlyLimitCents: Long, alertThresholdPct: Int) -> Unit,
    onDeleteBudget: (budgetId: String) -> Unit,
    onMarkAsTransfer: (tx: Transaction) -> Unit,
    onDismissAlert: (alertId: String) -> Unit,
    onDismissAllAlerts: () -> Unit,
    onRestoreDismissedAlerts: () -> Unit,
    onOpenRecurringHistory: (RecurringHistoryRequest) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedSubTab) {
            Tab(
                selected = selectedSubTab == 0,
                onClick = { onSelectSubTab(0) },
                text = { Text("Breakdown") },
            )
            Tab(
                selected = selectedSubTab == 1,
                onClick = { onSelectSubTab(1) },
                text = { Text("Recurring") },
            )
            Tab(
                selected = selectedSubTab == 2,
                onClick = { onSelectSubTab(2) },
                text = {
                    if (state.increasingAlerts.isNotEmpty()) {
                        BadgedBox(
                            badge = {
                                Badge(containerColor = CoralAlert) {
                                    Text("${state.increasingAlerts.size}")
                                }
                            },
                        ) {
                            Text("Alerts", modifier = Modifier.padding(end = 10.dp))
                        }
                    } else {
                        Text("Alerts")
                    }
                },
            )
        }

        when (selectedSubTab) {
            1 -> {
                RecurringChargesContent(
                    state = state,
                    onOpenRecurringHistory = onOpenRecurringHistory,
                )
                return
            }
            2 -> {
                AlertsAndBudgetsScreen(
                    state = state,
                    onSaveBudget = onSaveBudget,
                    onDeleteBudget = onDeleteBudget,
                    onMarkAsTransfer = onMarkAsTransfer,
                    onDismissAlert = onDismissAlert,
                    onDismissAllAlerts = onDismissAllAlerts,
                    onRestoreDismissedAlerts = onRestoreDismissedAlerts,
                    onOpenRecurringHistory = onOpenRecurringHistory,
                )
                return
            }
        }

        SpendingBreakdownContent(
            state = state,
            onSelectTimeframe = onSelectTimeframe,
            onRecategorize = onRecategorize,
        )
    }
}

@Composable
private fun RecurringChargesContent(
    state: VaultState,
    onOpenRecurringHistory: (RecurringHistoryRequest) -> Unit,
) {
    val recurring = state.recurringSummary
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Recurring Spend Estimate",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                "Monthly Equivalent",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                            Text(
                                MoneyFormat.format(recurring.totalMonthlyEquivalentCents),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "Yearly Total",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                            Text(
                                MoneyFormat.format(recurring.totalAnnualCents, wholeDollars = true),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }

        if (recurring.monthly.isEmpty() && recurring.yearly.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Text(
                        text = "No recurring monthly or yearly charges detected yet. Sync accounts or import 2+ months of statements to detect recurring bills automatically.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        if (recurring.monthly.isNotEmpty()) {
            item {
                Text(
                    text = "Monthly Charges (${recurring.monthly.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(recurring.monthly, key = { it.id }) { item ->
                RecurringChargeCard(
                    item = item,
                    onClick = {
                        onOpenRecurringHistory(
                            RecurringHistoryRequest(
                                merchantName = item.merchant,
                                merchantKey = item.merchantKey,
                                cadence = item.cadence,
                            ),
                        )
                    },
                )
            }
        }

        if (recurring.yearly.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Yearly Charges (${recurring.yearly.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(recurring.yearly, key = { it.id }) { item ->
                RecurringChargeCard(
                    item = item,
                    onClick = {
                        onOpenRecurringHistory(
                            RecurringHistoryRequest(
                                merchantName = item.merchant,
                                merchantKey = item.merchantKey,
                                cadence = item.cadence,
                            ),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun RecurringChargeCard(
    item: RecurringCharge,
    onClick: () -> Unit,
) {
    val priceDelta = item.previousAmountCents?.let { item.latestAmountCents - it } ?: 0L
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.merchant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "${item.categoryName} • Last: ${item.lastChargedDate} • Next: ${item.nextExpectedDate}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!item.accountLabel.isNullOrBlank()) {
                    Text(
                        text = "Account: ${item.accountLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = MoneyFormat.format(item.latestAmountCents) + if (item.cadence.name == "MONTHLY") "/mo" else "/yr",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (priceDelta > 100L) {
                    Text(
                        text = "↑ +${MoneyFormat.format(priceDelta)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CoralAlert,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Text(
                        text = "${MoneyFormat.format(item.estimatedAnnualCents, wholeDollars = true)}/yr",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpendingBreakdownContent(
    state: VaultState,
    onSelectTimeframe: (Timeframe) -> Unit,
    onRecategorize: (tx: Transaction, newCategoryId: String, createRule: Boolean, customPattern: String?) -> Unit,
) {
    var selectedCategoryFilter by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var editingTx by remember { mutableStateOf<Transaction?>(null) }
    val catMap = remember(state.categories) { state.categories.associateBy { it.id } }
    val acctMap = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val uncategorizedCount = remember(state.transactions) {
        state.transactions.count { it.categoryId == DefaultCategories.UNCATEGORIZED }
    }

    val filteredTransactions = remember(state.transactions, selectedCategoryFilter, searchQuery) {
        val q = searchQuery.trim()
        state.transactions
            .filter { tx ->
                val matchesCat = selectedCategoryFilter == null || tx.categoryId == selectedCategoryFilter
                val matchesQuery = q.isEmpty() ||
                    tx.merchant.contains(q, ignoreCase = true) ||
                    tx.rawDescription.contains(q, ignoreCase = true) ||
                    (acctMap[tx.accountId]?.shortAccountLabel?.contains(q, ignoreCase = true) == true)
                matchesCat && matchesQuery
            }
            .take(200)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Timeframe selector
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Spending",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Timeframe.entries.forEach { tf ->
                    FilterChip(
                        selected = state.selectedTimeframe == tf,
                        onClick = { onSelectTimeframe(tf) },
                        label = { Text(tf.label) },
                    )
                }
            }
        }

        // Donut Chart Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    DonutChart(
                        slices = state.spendingBreakdown.byCategory.take(8).map {
                            DonutSlice(
                                label = it.category.name,
                                value = it.totalCents.toFloat(),
                                color = Color(it.category.colorHex),
                            )
                        },
                        centerLabel = "${state.selectedTimeframe.label} Total",
                        centerValue = MoneyFormat.format(state.spendingBreakdown.totalSpendCents, wholeDollars = true),
                    )
                    Spacer(Modifier.height(12.dp))
                    state.spendingBreakdown.byCategory.forEach { item ->
                        val isSelected = selectedCategoryFilter == item.category.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedCategoryFilter = if (isSelected) null else item.category.id
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(item.category.colorHex)),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.category.name + if (isSelected) " (Filtered)" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                )
                                Text(
                                    text = "${item.transactionCount} transactions",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = MoneyFormat.format(item.totalCents),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "${item.percentage.roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
            }
        }

        // Top Merchants
        if (state.spendingBreakdown.topMerchants.isNotEmpty()) {
            item {
                Text(
                    text = "Top Merchants (${state.selectedTimeframe.label})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        state.spendingBreakdown.topMerchants.take(6).forEachIndexed { idx, m ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.merchant, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${m.categoryName} • ${m.transactionCount}x",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(MoneyFormat.format(m.totalCents), fontWeight = FontWeight.SemiBold)
                            }
                            if (idx < 5 && idx < state.spendingBreakdown.topMerchants.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Transactions List (search + quick Uncategorized filter + tap to recategorize)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (selectedCategoryFilter != null) {
                            "Transactions: ${catMap[selectedCategoryFilter]?.name}"
                        } else {
                            "Transactions (tap any to categorize)"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (selectedCategoryFilter != null || searchQuery.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                selectedCategoryFilter = null
                                searchQuery = ""
                            },
                        ) {
                            Text("Clear")
                        }
                    }
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search merchant, description, or last 4...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedCategoryFilter == null,
                        onClick = { selectedCategoryFilter = null },
                        label = { Text("All (${state.transactions.size})") },
                    )
                    FilterChip(
                        selected = selectedCategoryFilter == DefaultCategories.UNCATEGORIZED,
                        onClick = {
                            selectedCategoryFilter = if (selectedCategoryFilter == DefaultCategories.UNCATEGORIZED) {
                                null
                            } else {
                                DefaultCategories.UNCATEGORIZED
                            }
                        },
                        label = { Text("Uncategorized ($uncategorizedCount)") },
                    )
                }
            }
        }

        items(filteredTransactions, key = { it.id }) { tx ->
            val cat = catMap[tx.categoryId]
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editingTx = tx },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(cat?.colorHex ?: 0xFF9E9E9E)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tx.merchant, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        val acctLabel = acctMap[tx.accountId]?.shortAccountLabel
                        Text(
                            text = buildString {
                                append(tx.postedDate)
                                append(" • ")
                                append(cat?.name ?: "Uncategorized")
                                if (!acctLabel.isNullOrBlank()) {
                                    append(" • ")
                                    append(acctLabel)
                                }
                                if (tx.isTransfer) append(" (Transfer)")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = MoneyFormat.formatSigned(tx.amountCents),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (tx.amountCents > 0) PositiveGreen else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    // Recategorize Transaction Dialog with editable auto-rule keyword
    val txToEdit = editingTx
    if (txToEdit != null) {
        var chosenCat by remember(txToEdit.id) { mutableStateOf(txToEdit.categoryId) }
        var createRule by remember(txToEdit.id) { mutableStateOf(true) }
        var rulePattern by remember(txToEdit.id) { mutableStateOf(txToEdit.merchant) }
        val acctLabel = acctMap[txToEdit.accountId]?.shortAccountLabel

        AlertDialog(
            onDismissRequest = { editingTx = null },
            title = { Text("Categorize Charge") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${txToEdit.merchant} • ${MoneyFormat.formatSigned(txToEdit.amountCents)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = buildString {
                            append(txToEdit.postedDate)
                            if (!acctLabel.isNullOrBlank()) append(" • $acctLabel")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (txToEdit.rawDescription.isNotBlank() && txToEdit.rawDescription != txToEdit.merchant) {
                        Text(
                            text = txToEdit.rawDescription,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LazyColumn(modifier = Modifier.height(210.dp)) {
                        items(state.categories, key = { it.id }) { cat ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { chosenCat = cat.id }
                                    .padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = chosenCat == cat.id, onClick = { chosenCat = cat.id })
                                Spacer(Modifier.width(6.dp))
                                Text(cat.name, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = createRule, onCheckedChange = { createRule = it })
                        Text(
                            "Remember & auto-categorize future charges",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (createRule) {
                        OutlinedTextField(
                            value = rulePattern,
                            onValueChange = { rulePattern = it },
                            label = { Text("Match charges containing") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRecategorize(txToEdit, chosenCat, createRule, rulePattern)
                        editingTx = null
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingTx = null }) { Text("Cancel") }
            },
        )
    }
}
