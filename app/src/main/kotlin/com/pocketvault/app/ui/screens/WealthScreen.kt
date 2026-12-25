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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pocketvault.app.data.model.VaultSettingsKeys
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.data.importer.AdpPaystubSummary
import com.pocketvault.app.data.importer.TransactionFingerprint
import com.pocketvault.app.data.model.Account
import com.pocketvault.app.data.model.AccountType
import com.pocketvault.app.data.model.Transaction
import com.pocketvault.app.domain.analytics.FinanceAnalyticsEngine
import com.pocketvault.app.ui.components.CashFlowBarChart
import com.pocketvault.app.ui.components.DonutChart
import com.pocketvault.app.ui.components.DonutSlice
import com.pocketvault.app.ui.components.MoneyFormat
import com.pocketvault.app.ui.components.NetWorthLineChart
import com.pocketvault.app.ui.theme.CoralAlert
import com.pocketvault.app.ui.theme.PositiveGreen
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class WealthChartRange(val label: String, val months: Long?) {
    THREE_MONTHS("3M", 3L),
    SIX_MONTHS("6M", 6L),
    ONE_YEAR("1Y", 12L),
    ALL("ALL", null),
}

private val allocationPalette = listOf(
    Color(0xFF0E6B5C),
    Color(0xFF1565C0),
    Color(0xFFEF6C00),
    Color(0xFF6A1B9A),
    Color(0xFF455A64),
)

private fun isCapitalOneSavings(acct: Account): Boolean {
    val inst = acct.institution.lowercase()
    val name = acct.name.lowercase()
    return inst.contains("capital one") && (acct.type == AccountType.SAVINGS || name.contains("saving"))
}

private fun is529Account(acct: Account): Boolean =
    acct.name.lowercase().contains("529")

private fun is401kAccount(acct: Account): Boolean {
    val combined = "${acct.name} ${acct.institution}".lowercase()
    return combined.contains("401k") || combined.contains("401(k)") ||
        combined.contains("adp") || combined.contains("alight")
}

private const val GROUP_CHECKING_SAVINGS = "CHECKING_SAVINGS"
private const val GROUP_INVESTMENTS = "INVESTMENTS"

private fun parseGroupOverrides(raw: String?): Map<String, String> =
    raw?.split(";")
        ?.mapNotNull { entry ->
            val parts = entry.split("=")
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                parts[0].trim() to parts[1].trim()
            } else {
                null
            }
        }
        ?.toMap()
        ?: emptyMap()

private fun parseSortOrder(raw: String?): List<String> =
    raw?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

private fun partitionAndSortAccounts(
    accounts: List<Account>,
    settings: Map<String, String>,
): Pair<List<Account>, List<Account>> {
    val overrides = parseGroupOverrides(settings[VaultSettingsKeys.ACCOUNT_GROUP_OVERRIDES])
    val savedOrder = parseSortOrder(settings[VaultSettingsKeys.ACCOUNT_SORT_ORDER])
    val orderIndex = savedOrder.withIndex().associate { (i, id) -> id to i }

    fun defaultGroup(acct: Account): String = when {
        isCapitalOneSavings(acct) -> GROUP_INVESTMENTS
        acct.type.isInvestment -> GROUP_INVESTMENTS
        else -> GROUP_CHECKING_SAVINGS
    }

    val checkingRaw = accounts.filter { (overrides[it.id] ?: defaultGroup(it)) == GROUP_CHECKING_SAVINGS }
    val investRaw = accounts.filter { (overrides[it.id] ?: defaultGroup(it)) == GROUP_INVESTMENTS }

    fun sortChecking(list: List<Account>): List<Account> =
        list.sortedWith(
            compareBy<Account> { orderIndex[it.id] ?: Int.MAX_VALUE }
                .thenBy { acct ->
                    when {
                        acct.name.lowercase().contains("savor") -> 0
                        acct.type == AccountType.CREDIT_CARD -> 1
                        acct.type == AccountType.CHECKING -> 2
                        acct.type == AccountType.SAVINGS -> 3
                        else -> 4
                    }
                }
                .thenBy { it.name },
        )

    fun sortInvestments(list: List<Account>): List<Account> {
        if (list.any { it.id in orderIndex }) {
            return list.sortedWith(
                compareBy<Account> { orderIndex[it.id] ?: Int.MAX_VALUE }.thenBy { it.name },
            )
        }
        val capOneSav = list.filter { isCapitalOneSavings(it) }
        val nonCapSav = list.filterNot { isCapitalOneSavings(it) }
        val plan401ks = nonCapSav.filter { is401kAccount(it) }.sortedBy { it.name }
        val plan529s = nonCapSav.filter { is529Account(it) && !is401kAccount(it) }.sortedBy { it.name }
        val others = nonCapSav.filter { !is401kAccount(it) && !is529Account(it) }.sortedBy { it.name }
        val result = mutableListOf<Account>()
        result.addAll(plan401ks)
        result.addAll(others)
        if (capOneSav.isNotEmpty()) {
            result.addAll(3.coerceAtMost(result.size), capOneSav)
        }
        result.addAll(plan529s)
        return result
    }

    return sortChecking(checkingRaw) to sortInvestments(investRaw)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WealthScreen(
    state: VaultState,
    selectedSubTab: Int = 0,
    onSelectSubTab: (Int) -> Unit = {},
    onSaveAccountLayout: (orderedIds: List<String>, groupOverrides: Map<String, String>) -> Unit = { _, _ -> },
    onOpenCashFlowDetail: () -> Unit = {},
    onUploadAdpPaystub: () -> Unit = {},
    onSaveAdpPaystub: (AdpPaystubSummary) -> Unit = {},
    pendingAdpReview: AdpPaystubSummary? = null,
    onDismissAdpReview: () -> Unit = {},
    onUploadTaxForm: () -> Unit = {},
    onSaveTaxForm: (com.pocketvault.app.data.importer.TaxFormSummary) -> Unit = {},
    onDeleteTaxForm: (formId: String, label: String) -> Unit = { _, _ -> },
    onSaveFinishProsAnnualComp: (year: Int, annualCompCents: Long) -> Unit = { _, _ -> },
    onMarkAsTransfer: (Transaction) -> Unit = {},
    onMarkAsShoppingReturn: (Transaction) -> Unit = {},
    onRecalculateNetWorth: () -> Unit = {},
    onSearch401kHistory: (year: Int) -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedSubTab) {
            Tab(
                selected = selectedSubTab == 0,
                onClick = { onSelectSubTab(0) },
                text = { Text("Wealth") },
            )
            Tab(
                selected = selectedSubTab == 1,
                onClick = { onSelectSubTab(1) },
                text = { Text("Total Comp") },
            )
        }

        if (selectedSubTab == 1) {
            TotalCompContent(
                state = state,
                onUploadAdpPaystub = onUploadAdpPaystub,
                onSaveAdpPaystub = onSaveAdpPaystub,
                pendingAdpReview = pendingAdpReview,
                onDismissAdpReview = onDismissAdpReview,
                onUploadTaxForm = onUploadTaxForm,
                onSaveTaxForm = onSaveTaxForm,
                onDeleteTaxForm = onDeleteTaxForm,
                onSaveFinishProsAnnualComp = onSaveFinishProsAnnualComp,
                onMarkAsTransfer = onMarkAsTransfer,
                onMarkAsShoppingReturn = onMarkAsShoppingReturn,
                onSearch401kHistory = onSearch401kHistory,
            )
            return
        }

        WealthOverviewContent(
            state = state,
            onSaveAccountLayout = onSaveAccountLayout,
            onOpenCashFlowDetail = onOpenCashFlowDetail,
            onMarkAsTransfer = onMarkAsTransfer,
            onMarkAsShoppingReturn = onMarkAsShoppingReturn,
            onRecalculateNetWorth = onRecalculateNetWorth,
        )
    }
}

@Composable
private fun WealthOverviewContent(
    state: VaultState,
    onSaveAccountLayout: (orderedIds: List<String>, groupOverrides: Map<String, String>) -> Unit,
    onOpenCashFlowDetail: () -> Unit,
    onMarkAsTransfer: (Transaction) -> Unit,
    onMarkAsShoppingReturn: (Transaction) -> Unit,
    onRecalculateNetWorth: () -> Unit,
) {
    val portfolio = state.portfolio
    var editAccountsMode by remember { mutableStateOf(false) }
    var selectedWealthRange by remember { mutableStateOf(WealthChartRange.ALL) }
    var selectedIncomeSourceKey by remember { mutableStateOf<String?>(null) }
    var expandedIncomeSources by remember { mutableStateOf<Set<String>>(emptySet()) }
    var transferCandidateTx by remember { mutableStateOf<Transaction?>(null) }
    val acctMap = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val catMap = remember(state.categories) { state.categories.associateBy { it.id } }
    val currentYear = remember { LocalDate.now().year }
    val incomeDateFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }

    data class IncomeSourceGroup(
        val key: String,
        val displayName: String,
        val transactions: List<Transaction>,
        val totalCents: Long,
        val totalsByYear: List<com.pocketvault.app.domain.analytics.IncomeSourceYearTotal>,
    )

    val incomeGroups = remember(
        state.transactions,
        state.accounts,
        state.categories,
        state.adpPaystubsByYear,
        state.taxFormsByYear,
    ) {
        val actualIncome = FinanceAnalyticsEngine.dedupeOverlappingTransactions(
            state.transactions.filter { tx ->
                tx.postedDate.year >= 2025 &&
                    !tx.isTransfer &&
                    tx.amountCents > 0L &&
                    !FinanceAnalyticsEngine.isExpenseRefund(tx, catMap) &&
                    !FinanceAnalyticsEngine.isInvestmentOrSchwabAccount(acctMap[tx.accountId]) &&
                    catMap[tx.categoryId]?.isTransfer != true
            },
        )
        val extrapolated2025Income = FinanceAnalyticsEngine.buildExtrapolated2025PayrollTransactions(
            existingIncomeTxs = actualIncome,
            catMap = catMap,
        )
        val rawIncome = actualIncome + extrapolated2025Income
        val rawByKey = rawIncome
            .groupBy { tx ->
                FinanceAnalyticsEngine.recurringMerchantKey(tx)
                    .ifEmpty { tx.merchant.lowercase().trim() }
            }
            .filterKeys { it.isNotEmpty() }
            .entries
            .sortedBy { it.key.length }

        val merged = mutableListOf<Pair<MutableSet<String>, MutableList<Transaction>>>()
        for ((key, txs) in rawByKey) {
            val match = merged.firstOrNull { (keys, _) ->
                keys.any { existing -> FinanceAnalyticsEngine.keysRepresentSameMerchant(existing, key) }
            }
            if (match != null) {
                match.first.add(key)
                match.second.addAll(txs)
            } else {
                merged += mutableSetOf(key) to txs.toMutableList()
            }
        }

        val groupTriples = merged.map { (keys, txs) ->
            val sortedTxs = txs.sortedByDescending { it.postedDate }
            val display = TransactionFingerprint.cleanMerchant(sortedTxs.first().merchant)
            Triple(keys.first(), display, sortedTxs)
        }
        val primaryEmployerKey = FinanceAnalyticsEngine.identifyPrimaryEmployerSourceKey(
            groups = groupTriples,
            taxFormsByYear = state.taxFormsByYear,
        )
        val compSummaryCache = mutableMapOf<Int, com.pocketvault.app.domain.analytics.TotalCompensationSummary>()

        groupTriples.map { (key, display, sortedTxs) ->
            val combinedLower = "$display $key".lowercase()
            val isFinishPros = combinedLower.contains("finish pros") || combinedLower.contains("finishpro")
            val isPrimary = key == primaryEmployerKey
            val byYear = sortedTxs
                .groupBy { it.postedDate.year }
                .entries
                .sortedByDescending { it.key }
                .map { (y, list) ->
                    val directDep = list.sumOf { it.amountCents }
                    val yearSummary = compSummaryCache.getOrPut(y) {
                        FinanceAnalyticsEngine.computeTotalCompensation(
                            transactions = state.transactions,
                            accounts = state.accounts,
                            categories = state.categories,
                            year = y,
                        )
                    }
                    FinanceAnalyticsEngine.resolveIncomeSourceYearTotal(
                        year = y,
                        directDepositCents = directDep,
                        isPrimaryEmployer = isPrimary,
                        isFinishPros = isFinishPros,
                        yearSummary = yearSummary,
                        adpPaystubsByYear = state.adpPaystubsByYear,
                        taxFormsByYear = state.taxFormsByYear,
                    )
                }
            IncomeSourceGroup(
                key = key,
                displayName = display,
                transactions = sortedTxs,
                totalCents = byYear.sumOf { it.displayTotalCents },
                totalsByYear = byYear,
            )
        }.sortedByDescending { it.totalCents }
    }
    val (checkingAndSavingsAccounts, investmentAccounts) = remember(state.accounts, state.settings) {
        partitionAndSortAccounts(state.accounts, state.settings)
    }

    fun persistLayout(newChecking: List<Account>, newInvest: List<Account>) {
        val orderedIds = (newChecking + newInvest).map { it.id }
        val groups = buildMap {
            newChecking.forEach { put(it.id, GROUP_CHECKING_SAVINGS) }
            newInvest.forEach { put(it.id, GROUP_INVESTMENTS) }
        }
        onSaveAccountLayout(orderedIds, groups)
    }

    fun moveWithinGroup(isInvestmentGroup: Boolean, index: Int, delta: Int) {
        val targetIdx = index + delta
        if (isInvestmentGroup) {
            if (targetIdx !in investmentAccounts.indices) return
            val mutable = investmentAccounts.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(targetIdx, item)
            persistLayout(checkingAndSavingsAccounts, mutable)
        } else {
            if (targetIdx !in checkingAndSavingsAccounts.indices) return
            val mutable = checkingAndSavingsAccounts.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(targetIdx, item)
            persistLayout(mutable, investmentAccounts)
        }
    }

    fun toggleAccountGroup(acct: Account, currentlyInInvestments: Boolean) {
        if (currentlyInInvestments) {
            persistLayout(
                checkingAndSavingsAccounts + acct,
                investmentAccounts.filterNot { it.id == acct.id },
            )
        } else {
            persistLayout(
                checkingAndSavingsAccounts.filterNot { it.id == acct.id },
                investmentAccounts + acct,
            )
        }
    }
    val trackingSinceText = remember(portfolio.netWorthHistory) {
        portfolio.netWorthHistory.firstOrNull()?.date?.let { firstDate ->
            "Since ${firstDate.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))}"
        }
    }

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
            val filteredWealthHistory = remember(portfolio.netWorthHistory, selectedWealthRange) {
                val months = selectedWealthRange.months
                if (months == null || portfolio.netWorthHistory.size <= 2) {
                    portfolio.netWorthHistory
                } else {
                    val latest = portfolio.netWorthHistory.lastOrNull()?.date ?: LocalDate.now()
                    val cutoff = latest.minusMonths(months)
                    val inWindow = portfolio.netWorthHistory.filter { !it.date.isBefore(cutoff) }
                    if (inWindow.size >= 2) inWindow else portfolio.netWorthHistory
                }
            }
            val periodStart = filteredWealthHistory.firstOrNull()?.netWorthCents
            val periodEnd = filteredWealthHistory.lastOrNull()?.netWorthCents
            val periodDelta = if (periodStart != null && periodEnd != null && filteredWealthHistory.size >= 2) {
                periodEnd - periodStart
            } else {
                null
            }
            val periodPct = if (periodDelta != null && periodStart != null && periodStart != 0L) {
                (periodDelta.toDouble() / abs(periodStart).toDouble()) * 100.0
            } else {
                null
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wealth Over Time", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            if (trackingSinceText != null) {
                                Text(
                                    text = trackingSinceText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        TextButton(
                            onClick = onRecalculateNetWorth,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("Recalculate", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = MoneyFormat.format(portfolio.netWorthCents, wholeDollars = true),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (periodDelta != null) {
                        val pctText = periodPct?.let {
                            val rounded = (it * 10.0).roundToInt() / 10.0
                            " (${if (rounded >= 0) "+$rounded%" else "$rounded%"})"
                        }.orEmpty()
                        Text(
                            text = "${selectedWealthRange.label} change: ${MoneyFormat.formatSigned(periodDelta, true)}$pctText",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (periodDelta >= 0L) PositiveGreen else CoralAlert,
                        )
                    }
                    if (portfolio.totalGainLossCents != 0L) {
                        Text(
                            text = "Unrealized investment gain/loss: ${MoneyFormat.formatSigned(portfolio.totalGainLossCents, true)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (portfolio.totalGainLossCents >= 0) PositiveGreen else CoralAlert,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WealthChartRange.entries.forEach { range ->
                            FilterChip(
                                selected = selectedWealthRange == range,
                                onClick = { selectedWealthRange = range },
                                label = { Text(range.label) },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    NetWorthLineChart(points = filteredWealthHistory)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Tap any point on the chart to inspect date & net worth.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 12-Month Cash Flow & Savings Rate
        if (state.cashFlow.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenCashFlowDetail() },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("12-Month Cash Flow", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Breakdown ›",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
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

        // Income by Source (Filterable with Yearly & YTD totals + entries below)
        if (incomeGroups.isNotEmpty()) {
            val visibleIncomeGroups = if (selectedIncomeSourceKey == null) {
                incomeGroups
            } else {
                incomeGroups.filter { it.key == selectedIncomeSourceKey }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Income by Source",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Tap any entry to switch it to a Shopping Return (reduces Shopping spend) or mark it as an internal transfer.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item(key = "inc_filter_all") {
                                FilterChip(
                                    selected = selectedIncomeSourceKey == null,
                                    onClick = { selectedIncomeSourceKey = null },
                                    label = { Text("All (${incomeGroups.size})") },
                                )
                            }
                            items(incomeGroups, key = { "inc_chip_${it.key}" }) { grp ->
                                FilterChip(
                                    selected = selectedIncomeSourceKey == grp.key,
                                    onClick = {
                                        selectedIncomeSourceKey = if (selectedIncomeSourceKey == grp.key) null else grp.key
                                    },
                                    label = { Text(grp.displayName) },
                                )
                            }
                        }

                        visibleIncomeGroups.forEachIndexed { grpIdx, grp ->
                            if (grpIdx > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = grp.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "${grp.transactions.size} entries",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                // Yearly & YTD totals row (shows actual Gross incl. taxes, 401k, benefits when available)
                                grp.totalsByYear.forEach { yrTotal ->
                                    val yearLabel = if (yrTotal.year == currentYear) "${yrTotal.year} YTD" else "${yrTotal.year} Total"
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = yearLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = MoneyFormat.format(yrTotal.displayTotalCents),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = PositiveGreen,
                                            )
                                        }
                                        if (yrTotal.isGrossAdjusted) {
                                            val parts = buildList {
                                                add("Checking: ${MoneyFormat.format(yrTotal.directDepositCents, true)}")
                                                if (yrTotal.taxesCents > 0L) add("Taxes: ${MoneyFormat.format(yrTotal.taxesCents, true)}")
                                                if (yrTotal.retirement401kCents > 0L) add("401(k): ${MoneyFormat.format(yrTotal.retirement401kCents, true)}")
                                                if (yrTotal.benefitsCents > 0L) add("Benefits: ${MoneyFormat.format(yrTotal.benefitsCents, true)}")
                                                if (!yrTotal.sourceNote.isNullOrBlank()) add(yrTotal.sourceNote)
                                            }
                                            Text(
                                                text = parts.joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(2.dp))
                                val showAllForGroup = selectedIncomeSourceKey != null || grp.key in expandedIncomeSources
                                val displayedTxs = if (showAllForGroup) grp.transactions else grp.transactions.take(5)
                                displayedTxs.forEach { tx ->
                                    val isEstimated = tx.id.startsWith("est_2025_")
                                    val acctLabel = acctMap[tx.accountId]?.shortAccountLabel
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (!isEstimated) Modifier.clickable { transferCandidateTx = tx } else Modifier)
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tx.postedDate.format(incomeDateFmt),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            val subLabel = buildString {
                                                if (!acctLabel.isNullOrBlank()) append(acctLabel)
                                                if (isEstimated) {
                                                    if (isNotEmpty()) append(" • ")
                                                    append("Estimated")
                                                }
                                            }
                                            if (subLabel.isNotEmpty()) {
                                                Text(
                                                    text = subLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Text(
                                            text = MoneyFormat.formatSigned(tx.amountCents),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PositiveGreen,
                                        )
                                    }
                                }
                                if (grp.transactions.size > 5 && selectedIncomeSourceKey == null) {
                                    TextButton(
                                        onClick = {
                                            expandedIncomeSources = if (grp.key in expandedIncomeSources) {
                                                expandedIncomeSources - grp.key
                                            } else {
                                                expandedIncomeSources + grp.key
                                            }
                                        },
                                    ) {
                                        Text(
                                            if (grp.key in expandedIncomeSources) {
                                                "Show fewer"
                                            } else {
                                                "Show all ${grp.transactions.size} entries"
                                            },
                                        )
                                    }
                                }
                            }
                        }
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

        // Grouped Accounts Summary: Checking & Savings -> Divider -> Investments (with Reorder & Group Swap)
        if (state.accounts.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Accounts",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            TextButton(onClick = { editAccountsMode = !editAccountsMode }) {
                                Text(if (editAccountsMode) "Done" else "Reorder")
                            }
                        }
                        if (editAccountsMode) {
                            Text(
                                text = "Use arrows to move up/down, or ⇅ to move between Checking & Savings and Investments.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }

                        if (checkingAndSavingsAccounts.isNotEmpty()) {
                            Text(
                                text = "Checking & Savings",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                            checkingAndSavingsAccounts.forEachIndexed { idx, acct ->
                                AccountRow(
                                    acct = acct,
                                    editMode = editAccountsMode,
                                    canMoveUp = idx > 0,
                                    canMoveDown = idx < checkingAndSavingsAccounts.lastIndex,
                                    onMoveUp = { moveWithinGroup(isInvestmentGroup = false, index = idx, delta = -1) },
                                    onMoveDown = { moveWithinGroup(isInvestmentGroup = false, index = idx, delta = 1) },
                                    onSwapGroup = { toggleAccountGroup(acct, currentlyInInvestments = false) },
                                )
                                if (idx < checkingAndSavingsAccounts.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                                }
                            }
                        }

                        if (checkingAndSavingsAccounts.isNotEmpty() && investmentAccounts.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(
                                thickness = 1.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                        }

                        if (investmentAccounts.isNotEmpty()) {
                            Text(
                                text = "Investments",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                            investmentAccounts.forEachIndexed { idx, acct ->
                                AccountRow(
                                    acct = acct,
                                    editMode = editAccountsMode,
                                    canMoveUp = idx > 0,
                                    canMoveDown = idx < investmentAccounts.lastIndex,
                                    onMoveUp = { moveWithinGroup(isInvestmentGroup = true, index = idx, delta = -1) },
                                    onMoveDown = { moveWithinGroup(isInvestmentGroup = true, index = idx, delta = 1) },
                                    onSwapGroup = { toggleAccountGroup(acct, currentlyInInvestments = true) },
                                )
                                if (idx < investmentAccounts.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Investment Holdings (each tagged with its parent account)
        if (state.holdings.isNotEmpty()) {
            item {
                Text("Investment Holdings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(state.holdings, key = { it.id }) { h ->
                val gain = h.costBasisCents?.let { h.marketValueCents - it }
                val parentAcct = acctMap[h.accountId]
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
                            if (parentAcct != null) {
                                Text(
                                    text = "Account: ${parentAcct.shortAccountLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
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

    val txToTransfer = transferCandidateTx
    if (txToTransfer != null) {
        AlertDialog(
            onDismissRequest = { transferCandidateTx = null },
            title = { Text("Reclassify Income Item") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Choose how to handle '${txToTransfer.merchant}' (${MoneyFormat.formatSigned(txToTransfer.amountCents)} on ${txToTransfer.postedDate}):",
                    )
                    Text(
                        text = "• Shopping Return: removes from Income and reduces your Shopping spend.\n• Internal Transfer: removes from Income while keeping Net Worth intact.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            onMarkAsShoppingReturn(txToTransfer)
                            transferCandidateTx = null
                        },
                    ) { Text("Shopping Return") }
                    TextButton(
                        onClick = {
                            onMarkAsTransfer(txToTransfer)
                            transferCandidateTx = null
                        },
                    ) { Text("Transfer") }
                }
            },
            dismissButton = {
                TextButton(onClick = { transferCandidateTx = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun AccountRow(
    acct: Account,
    editMode: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSwapGroup: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(acct.name, fontWeight = FontWeight.Medium)
            Text(
                "${acct.institution} • ${acct.type.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (editMode) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onSwapGroup, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Default.SwapVert,
                        contentDescription = "Switch group",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            Text(
                text = MoneyFormat.format(acct.balanceCents),
                fontWeight = FontWeight.SemiBold,
                color = if (acct.balanceCents < 0) CoralAlert else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
