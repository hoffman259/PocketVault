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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.data.model.Transaction
import com.pocketvault.app.domain.analytics.Timeframe
import com.pocketvault.app.ui.components.DonutChart
import com.pocketvault.app.ui.components.DonutSlice
import com.pocketvault.app.ui.components.MoneyFormat
import com.pocketvault.app.ui.theme.PositiveGreen
import kotlin.math.roundToInt

@Composable
fun SpendingScreen(
    state: VaultState,
    onSelectTimeframe: (Timeframe) -> Unit,
    onRecategorize: (tx: Transaction, newCategoryId: String, createRule: Boolean) -> Unit,
) {
    var selectedCategoryFilter by remember { mutableStateOf<String?>(null) }
    var editingTx by remember { mutableStateOf<Transaction?>(null) }
    val catMap = remember(state.categories) { state.categories.associateBy { it.id } }

    val filteredTransactions = remember(state.transactions, selectedCategoryFilter) {
        state.transactions
            .filter { tx -> selectedCategoryFilter == null || tx.categoryId == selectedCategoryFilter }
            .take(80)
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

        // Transactions List (tap to recategorize)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (selectedCategoryFilter != null) {
                        "Transactions: ${catMap[selectedCategoryFilter]?.name}"
                    } else {
                        "Recent Transactions (tap to edit)"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (selectedCategoryFilter != null) {
                    TextButton(onClick = { selectedCategoryFilter = null }) {
                        Text("Clear")
                    }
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
                        Text(
                            text = "${tx.postedDate} • ${cat?.name ?: "Uncategorized"}" + if (tx.isTransfer) " (Transfer)" else "",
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

    // Recategorize Transaction Dialog
    val txToEdit = editingTx
    if (txToEdit != null) {
        var chosenCat by remember(txToEdit.id) { mutableStateOf(txToEdit.categoryId) }
        var createRule by remember(txToEdit.id) { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { editingTx = null },
            title = { Text("Categorize: ${txToEdit.merchant}") },
            text = {
                Column {
                    Text(
                        text = "${txToEdit.postedDate} • ${MoneyFormat.formatSigned(txToEdit.amountCents)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.height(260.dp)) {
                        items(state.categories, key = { it.id }) { cat ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { chosenCat = cat.id }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = chosenCat == cat.id, onClick = { chosenCat = cat.id })
                                Spacer(Modifier.width(6.dp))
                                Text(cat.name, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = createRule, onCheckedChange = { createRule = it })
                        Text("Always apply to '${txToEdit.merchant}'", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRecategorize(txToEdit, chosenCat, createRule)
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
