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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.ui.components.CashFlowBarChart
import com.pocketvault.app.ui.components.DonutChart
import com.pocketvault.app.ui.components.DonutSlice
import com.pocketvault.app.ui.components.MoneyFormat
import com.pocketvault.app.ui.components.NetWorthLineChart
import com.pocketvault.app.ui.theme.CoralAlert
import com.pocketvault.app.ui.theme.PositiveGreen
import kotlin.math.roundToInt

private val allocationPalette = listOf(
    Color(0xFF0E6B5C),
    Color(0xFF1565C0),
    Color(0xFFEF6C00),
    Color(0xFF6A1B9A),
    Color(0xFF455A64),
)

@Composable
fun WealthScreen(state: VaultState) {
    val portfolio = state.portfolio

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "Wealth & Cash Flow",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }

        // Net Worth History Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Net Worth Over Time", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = MoneyFormat.format(portfolio.netWorthCents, wholeDollars = true),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (portfolio.totalGainLossCents != 0L) {
                        Text(
                            text = "Unrealized investment gain/loss: ${MoneyFormat.formatSigned(portfolio.totalGainLossCents, true)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (portfolio.totalGainLossCents >= 0) PositiveGreen else CoralAlert,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    NetWorthLineChart(points = portfolio.netWorthHistory)
                }
            }
        }

        // 6-Month Cash Flow & Savings Rate
        if (state.cashFlow.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("6-Month Cash Flow", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        CashFlowBarChart(months = state.cashFlow)
                        Spacer(Modifier.height(10.dp))
                        val avgSavings = state.cashFlow.filter { it.incomeCents > 0 }.map { it.savingsRatePercent }
                            .takeIf { it.isNotEmpty() }?.average() ?: 0.0
                        Text(
                            text = "Average savings rate: ${avgSavings.roundToInt()}% (excludes internal transfers)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Asset Allocation Donut
        if (portfolio.allocation.isNotEmpty()) {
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
                        Text(
                            text = "Investment Allocation",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.align(Alignment.Start),
                        )
                        Spacer(Modifier.height(10.dp))
                        DonutChart(
                            slices = portfolio.allocation.mapIndexed { idx, slice ->
                                DonutSlice(
                                    label = slice.assetClass,
                                    value = slice.totalCents.toFloat(),
                                    color = allocationPalette[idx % allocationPalette.size],
                                )
                            },
                            centerLabel = "Invested",
                            centerValue = MoneyFormat.format(portfolio.investmentTotalCents, true),
                        )
                        Spacer(Modifier.height(10.dp))
                        portfolio.allocation.forEachIndexed { idx, slice ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(allocationPalette[idx % allocationPalette.size]),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(slice.assetClass, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${MoneyFormat.format(slice.totalCents, true)} (${slice.percentage.roundToInt()}%)",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Accounts Summary
        if (state.accounts.isNotEmpty()) {
            item {
                Text("Accounts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        state.accounts.forEachIndexed { idx, acct ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(acct.name, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${acct.institution} • ${acct.type.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = MoneyFormat.format(acct.balanceCents),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (acct.balanceCents < 0) CoralAlert else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (idx < state.accounts.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Investment Holdings
        if (state.holdings.isNotEmpty()) {
            item {
                Text("Investment Holdings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(state.holdings, key = { it.id }) { h ->
                val gain = h.costBasisCents?.let { h.marketValueCents - it }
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
                            Text("${h.symbol} — ${h.name}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${String.format("%.2f", h.shares)} shares • ${h.assetClass}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(MoneyFormat.format(h.marketValueCents, true), fontWeight = FontWeight.Bold)
                            if (gain != null) {
                                Text(
                                    text = MoneyFormat.formatSigned(gain, true),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (gain >= 0) PositiveGreen else CoralAlert,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
