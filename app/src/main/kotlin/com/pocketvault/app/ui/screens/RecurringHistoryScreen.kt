package com.pocketvault.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.data.importer.TransactionFingerprint
import com.pocketvault.app.domain.analytics.FinanceAnalyticsEngine
import com.pocketvault.app.domain.analytics.RecurringCadence
import com.pocketvault.app.ui.components.MoneyFormat
import com.pocketvault.app.ui.theme.CoralAlert
import com.pocketvault.app.ui.theme.PositiveGreen
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

data class RecurringHistoryRequest(
    val merchantName: String,
    val merchantKey: String,
    val cadence: RecurringCadence,
    val alertId: String? = null,
    val matchedMerchantKeys: Set<String> = emptySet(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringHistoryScreen(
    request: RecurringHistoryRequest,
    state: VaultState,
    onBack: () -> Unit,
    onClearAlert: ((String) -> Unit)? = null,
    onMarkNotRecurring: ((merchantKey: String, merchantName: String) -> Unit)? = null,
) {
    val acctMap = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val catMap = remember(state.categories) { state.categories.associateBy { it.id } }
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }

    val currentYear = remember { LocalDate.now().year }

    val historyTxs = remember(state.transactions, request) {
        val targetKeys = (request.matchedMerchantKeys + request.merchantKey)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toSet()
        val matched = state.transactions
            .filter { tx ->
                tx.amountCents < 0L &&
                    run {
                        val merchantKey = FinanceAnalyticsEngine.recurringMerchantKey(tx)
                        val rawKey = TransactionFingerprint.canonicalMerchantKey(tx.rawDescription)
                        val keysToCheck = listOf(merchantKey, rawKey).filter { it.isNotEmpty() }
                        keysToCheck.any { k ->
                            targetKeys.any { target ->
                                FinanceAnalyticsEngine.keysRepresentSameMerchant(k, target)
                            }
                        }
                    }
            }
        FinanceAnalyticsEngine.dedupeOverlappingTransactions(matched)
            .sortedByDescending { it.postedDate }
    }

    val yearlyGroups = remember(historyTxs) {
        historyTxs
            .groupBy { it.postedDate.year }
            .entries
            .sortedByDescending { it.key }
    }

    val windowLabel = if (yearlyGroups.isEmpty()) {
        "All History"
    } else if (yearlyGroups.size == 1) {
        "${yearlyGroups.first().key}"
    } else {
        "${yearlyGroups.last().key}–${yearlyGroups.first().key}"
    }

    val latestAmt = historyTxs.firstOrNull()?.let { abs(it.amountCents) } ?: 0L
    val earliestAmt = historyTxs.lastOrNull()?.let { abs(it.amountCents) } ?: 0L
    val totalWindowSpend = historyTxs.sumOf { abs(it.amountCents) }
    val overallDelta = latestAmt - earliestAmt

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(request.merchantName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (request.alertId != null && onClearAlert != null) {
                        TextButton(
                            onClick = {
                                onClearAlert(request.alertId)
                                onBack()
                            },
                        ) {
                            Text("Clear Alert")
                        }
                    } else if (request.merchantKey.isNotBlank() && onMarkNotRecurring != null) {
                        TextButton(
                            onClick = {
                                onMarkNotRecurring(request.merchantKey, request.merchantName)
                                onBack()
                            },
                        ) {
                            Text("Not Recurring")
                        }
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
            // Summary Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${request.cadence.label} Recurring History",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = windowLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    "Latest Charge",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    MoneyFormat.format(latestAmt),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "Charges Found",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    "${historyTxs.size}",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "Window Total",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    MoneyFormat.format(totalWindowSpend, wholeDollars = totalWindowSpend >= 100_000),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        if (historyTxs.size >= 2 && overallDelta != 0L) {
                            val pct = if (earliestAmt > 0L) ((overallDelta.toDouble() / earliestAmt) * 100.0).roundToInt() else 0
                            Text(
                                text = "Change over $windowLabel: ${MoneyFormat.formatSigned(overallDelta)} (${if (pct > 0) "+$pct%" else "$pct%"})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (overallDelta > 0L) CoralAlert else PositiveGreen,
                            )
                        }
                        if (yearlyGroups.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            yearlyGroups.forEach { (year, yearTxs) ->
                                val yearSum = yearTxs.sumOf { abs(it.amountCents) }
                                val label = if (year == currentYear) "$year YTD" else "$year Total"
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "$label (${yearTxs.size} charges)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    )
                                    Text(
                                        text = MoneyFormat.format(yearSum),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (historyTxs.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Text(
                            text = "No charges found for ${request.merchantName}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                yearlyGroups.forEach { (year, yearTxs) ->
                    val yearSum = yearTxs.sumOf { abs(it.amountCents) }
                    val yearHeader = if (year == currentYear) "$year YTD" else "$year Total"

                    item(key = "year_hdr_$year") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "$yearHeader (${yearTxs.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = MoneyFormat.format(yearSum),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    itemsIndexed(yearTxs, key = { _, tx -> tx.id }) { _, tx ->
                        val globalIdx = historyTxs.indexOfFirst { it.id == tx.id }
                        val amount = abs(tx.amountCents)
                        val olderTx = if (globalIdx >= 0) historyTxs.getOrNull(globalIdx + 1) else null
                        val deltaVsPrev = olderTx?.let { amount - abs(it.amountCents) }
                        val acctLabel = acctMap[tx.accountId]?.shortAccountLabel
                        val catName = catMap[tx.categoryId]?.name ?: "Uncategorized"

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tx.postedDate.format(dateFmt),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = buildString {
                                            append(catName)
                                            if (!acctLabel.isNullOrBlank()) append(" • $acctLabel")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (tx.rawDescription.isNotBlank()) {
                                        Text(
                                            text = tx.rawDescription,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = MoneyFormat.format(amount),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (deltaVsPrev != null && deltaVsPrev != 0L) {
                                        val prevAmt = abs(olderTx.amountCents)
                                        val pct = if (prevAmt > 0L) ((deltaVsPrev.toDouble() / prevAmt) * 100.0).roundToInt() else 0
                                        Text(
                                            text = "${MoneyFormat.formatSigned(deltaVsPrev)} (${if (pct > 0) "+$pct%" else "$pct%"})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (deltaVsPrev > 0L) CoralAlert else PositiveGreen,
                                        )
                                    } else if (olderTx != null) {
                                        Text(
                                            text = "No change",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
