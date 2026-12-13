package com.pocketvault.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.domain.analytics.FinanceAnalyticsEngine
import com.pocketvault.app.ui.components.MoneyFormat
import com.pocketvault.app.ui.theme.CoralAlert
import com.pocketvault.app.ui.theme.PositiveGreen
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashFlowDetailScreen(
    state: VaultState,
    onBack: () -> Unit,
    onMarkAsTransfer: (com.pocketvault.app.data.model.Transaction) -> Unit = {},
    onMarkAsShoppingReturn: (com.pocketvault.app.data.model.Transaction) -> Unit = {},
) {
    val monthsDescending = remember(state.cashFlow) { state.cashFlow.reversed() }
    var selectedMonth by remember {
        mutableStateOf(monthsDescending.firstOrNull()?.month ?: YearMonth.now())
    }
    var transferCandidate by remember { mutableStateOf<com.pocketvault.app.data.model.Transaction?>(null) }
    val acctMap = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val catMap = remember(state.categories) { state.categories.associateBy { it.id } }
    val chipFmt = remember { DateTimeFormatter.ofPattern("MMM ''yy") }
    val fullMonthFmt = remember { DateTimeFormatter.ofPattern("MMMM yyyy") }
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }

    val monthTxs = remember(state.transactions, state.categories, state.accounts, selectedMonth) {
        val raw = state.transactions.filter { tx ->
            !tx.isTransfer &&
                !FinanceAnalyticsEngine.isInvestmentOrSchwabAccount(acctMap[tx.accountId]) &&
                YearMonth.from(tx.postedDate) == selectedMonth &&
                catMap[tx.categoryId]?.isTransfer != true
        }
        FinanceAnalyticsEngine.dedupeOverlappingTransactions(raw)
    }

    val incomeItems = remember(monthTxs, catMap) {
        monthTxs
            .filter { it.amountCents > 0L && !FinanceAnalyticsEngine.isExpenseRefund(it, catMap) }
            .sortedWith(compareByDescending<com.pocketvault.app.data.model.Transaction> { it.amountCents }.thenByDescending { it.postedDate })
    }

    val top10Expenses = remember(monthTxs) {
        monthTxs
            .filter { it.amountCents < 0L }
            .sortedByDescending { abs(it.amountCents) }
            .take(10)
    }

    val refundTotal = monthTxs
        .filter { FinanceAnalyticsEngine.isExpenseRefund(it, catMap) }
        .sumOf { it.amountCents }
    val totalIncome = incomeItems.sumOf { it.amountCents }
    val totalExpenses = (monthTxs.filter { it.amountCents < 0L }.sumOf { abs(it.amountCents) } - refundTotal).coerceAtLeast(0L)
    val netCents = totalIncome - totalExpenses
    val savingsRate = if (totalIncome > 0L) ((netCents.toDouble() / totalIncome) * 100.0).roundToInt() else 0

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("12-Month Cash Flow") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Month selector strip
            if (monthsDescending.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(monthsDescending, key = { it.month.toString() }) { cf ->
                            FilterChip(
                                selected = cf.month == selectedMonth,
                                onClick = { selectedMonth = cf.month },
                                label = { Text(cf.month.format(chipFmt)) },
                            )
                        }
                    }
                }
            }

            // Monthly Summary Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = selectedMonth.format(fullMonthFmt),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = "Income",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = MoneyFormat.format(totalIncome, wholeDollars = totalIncome >= 100_000),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PositiveGreen,
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Expenses",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = MoneyFormat.format(totalExpenses, wholeDollars = totalExpenses >= 100_000),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = CoralAlert,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Net ($savingsRate%)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = MoneyFormat.formatSigned(netCents, wholeDollars = abs(netCents) >= 100_000),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (netCents >= 0L) PositiveGreen else CoralAlert,
                                )
                            }
                        }
                    }
                }
            }

            // All Income Items
            item {
                Text(
                    text = "Income (${incomeItems.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (incomeItems.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Text(
                            text = "No income items recorded for ${selectedMonth.format(fullMonthFmt)}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            } else {
                items(incomeItems, key = { "inc_${it.id}" }) { tx ->
                    val acctLabel = acctMap[tx.accountId]?.shortAccountLabel
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { transferCandidate = tx },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tx.merchant,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = buildString {
                                        append(tx.postedDate.format(dateFmt))
                                        if (!acctLabel.isNullOrBlank()) append(" • $acctLabel")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (tx.rawDescription.isNotBlank() && !tx.rawDescription.equals(tx.merchant, ignoreCase = true)) {
                                    Text(
                                        text = tx.rawDescription,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = MoneyFormat.formatSigned(tx.amountCents),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = PositiveGreen,
                            )
                        }
                    }
                }
            }

            // Top 10 Largest Expenses
            item {
                Text(
                    text = "Top 10 Largest Expenses",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (top10Expenses.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Text(
                            text = "No expenses recorded for ${selectedMonth.format(fullMonthFmt)}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            } else {
                itemsIndexed(top10Expenses, key = { _, tx -> "exp_${tx.id}" }) { idx, tx ->
                    val acctLabel = acctMap[tx.accountId]?.shortAccountLabel
                    val catName = catMap[tx.categoryId]?.name ?: "Uncategorized"
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { transferCandidate = tx },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "#${idx + 1} ${tx.merchant}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = buildString {
                                        append(catName)
                                        append(" • ")
                                        append(tx.postedDate.format(dateFmt))
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (!acctLabel.isNullOrBlank()) {
                                    Text(
                                        text = acctLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = MoneyFormat.format(abs(tx.amountCents)),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = CoralAlert,
                            )
                        }
                    }
                }
            }
        }
    }

    val txToTransfer = transferCandidate
    if (txToTransfer != null) {
        val isPositiveIncome = txToTransfer.amountCents > 0L
        AlertDialog(
            onDismissRequest = { transferCandidate = null },
            title = { Text(if (isPositiveIncome) "Reclassify Income Item" else "Mark as Internal Transfer?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isPositiveIncome) {
                            "Choose how to handle '${txToTransfer.merchant}' (${MoneyFormat.formatSigned(txToTransfer.amountCents)} on ${txToTransfer.postedDate}):"
                        } else {
                            "Remove '${txToTransfer.merchant}' (${MoneyFormat.formatSigned(txToTransfer.amountCents)} on ${txToTransfer.postedDate}) from Cash Flow? Its value will stay included in your historical Net Worth."
                        },
                    )
                    if (isPositiveIncome) {
                        Text(
                            text = "• Shopping Return: removes from Income and reduces your Shopping spend.\n• Internal Transfer: removes from Cash Flow while keeping Net Worth intact.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                if (isPositiveIncome) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                onMarkAsShoppingReturn(txToTransfer)
                                transferCandidate = null
                            },
                        ) { Text("Shopping Return") }
                        TextButton(
                            onClick = {
                                onMarkAsTransfer(txToTransfer)
                                transferCandidate = null
                            },
                        ) { Text("Transfer") }
                    }
                } else {
                    TextButton(
                        onClick = {
                            onMarkAsTransfer(txToTransfer)
                            transferCandidate = null
                        },
                    ) { Text("Mark as Transfer") }
                }
            },
            dismissButton = {
                TextButton(onClick = { transferCandidate = null }) { Text("Cancel") }
            },
        )
    }
}
