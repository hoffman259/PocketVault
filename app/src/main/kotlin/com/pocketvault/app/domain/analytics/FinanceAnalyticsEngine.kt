package com.pocketvault.app.domain.analytics

import com.pocketvault.app.data.importer.TransactionFingerprint
import com.pocketvault.app.data.model.Account
import com.pocketvault.app.data.model.BalanceSnapshot
import com.pocketvault.app.data.model.Budget
import com.pocketvault.app.data.model.Category
import com.pocketvault.app.data.model.Holding
import com.pocketvault.app.data.model.Transaction
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Timeframe(val label: String, val months: Long) {
    MONTHLY("1M", 1),
    QUARTERLY("3M", 3),
    YEARLY("1Y", 12),
}

data class CategorySpendSummary(
    val category: Category,
    val totalCents: Long,
    val percentage: Double,
    val transactionCount: Int,
)

data class MerchantSpendSummary(
    val merchant: String,
    val categoryName: String,
    val totalCents: Long,
    val transactionCount: Int,
)

data class SpendingBreakdown(
    val timeframe: Timeframe,
    val totalSpendCents: Long,
    val byCategory: List<CategorySpendSummary>,
    val topMerchants: List<MerchantSpendSummary>,
)

enum class IncreaseAlertType(val label: String) {
    CATEGORY_CREEP("Category Creep"),
    SUBSCRIPTION_HIKE("Recurring Hike"),
    ANOMALY("Unusual Charge"),
}

data class IncreasingSpendAlert(
    val id: String,
    val type: IncreaseAlertType,
    val title: String,
    val subtitle: String,
    val previousCents: Long,
    val currentCents: Long,
    val deltaCents: Long,
    val percentIncrease: Double,
    val categoryId: String? = null,
    val accountLabel: String? = null,
    val rawDescription: String? = null,
    val transactionId: String? = null,
    val merchantName: String? = null,
    val merchantKey: String? = null,
    val cadence: RecurringCadence? = null,
)

enum class RecurringCadence(val label: String) {
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
}

data class RecurringCharge(
    val id: String,
    val merchant: String,
    val categoryName: String,
    val accountLabel: String?,
    val cadence: RecurringCadence,
    val latestAmountCents: Long,
    val previousAmountCents: Long?,
    val estimatedAnnualCents: Long,
    val lastChargedDate: LocalDate,
    val nextExpectedDate: LocalDate,
    val occurrenceCount: Int,
    val merchantKey: String = "",
    val matchedMerchantKeys: Set<String> = emptySet(),
)

data class RecurringSummary(
    val monthly: List<RecurringCharge> = emptyList(),
    val yearly: List<RecurringCharge> = emptyList(),
    val totalMonthlyEquivalentCents: Long = 0L,
    val totalAnnualCents: Long = 0L,
)

data class MonthlyCashFlow(
    val month: YearMonth,
    val incomeCents: Long,
    val expenseCents: Long,
    val netCents: Long,
    val savingsRatePercent: Double,
)

data class AnticipatedPaycheck(
    val source: String,
    val expectedDate: LocalDate,
    val expectedAmountCents: Long,
)

data class MonthlyIncomeForecast(
    val receivedSoFarCents: Long = 0L,
    val anticipatedRemainingCents: Long = 0L,
    val anticipatedTotalCents: Long = 0L,
    val upcomingPaychecks: List<AnticipatedPaycheck> = emptyList(),
)

data class TotalCompensationSummary(
    val year: Int,
    val cashIncomeCents: Long = 0L,
    val employee401kCents: Long = 0L,
    val employerMatchCents: Long = 0L,
    val totalCompensationCents: Long = 0L,
    val cashIncomeItems: List<Transaction> = emptyList(),
    val employee401kItems: List<Transaction> = emptyList(),
    val employerMatchItems: List<Transaction> = emptyList(),
    val finishProsTrackedCents: Long = 0L,
    val finishProsItems: List<Transaction> = emptyList(),
)

data class ProjectedAdpBreakdown(
    val grossCents: Long,
    val taxesCents: Long,
    val benefitsCents: Long,
    val retirementCents: Long,
    val employerMatchCents: Long,
    val postStubDepositCount: Int = 0,
    val postStubEstimatedGrossCents: Long = 0L,
) {
    val totalCompWithMatchCents: Long
        get() = grossCents + employerMatchCents
}

enum class BudgetStatus {
    ON_TRACK,
    WARNING,
    OVER_BUDGET,
}

data class BudgetProgress(
    val budget: Budget,
    val category: Category,
    val spentCents: Long,
    val remainingCents: Long,
    val percentUsed: Double,
    val projectedMonthEndCents: Long,
    val status: BudgetStatus,
)

data class AssetAllocationSlice(
    val assetClass: String,
    val totalCents: Long,
    val percentage: Double,
)

data class NetWorthPoint(
    val date: LocalDate,
    val netWorthCents: Long,
)

data class PortfolioSummary(
    val netWorthCents: Long,
    val totalAssetsCents: Long,
    val totalLiabilitiesCents: Long,
    val cashTotalCents: Long,
    val investmentTotalCents: Long,
    val debtTotalCents: Long,
    val totalCostBasisCents: Long,
    val totalGainLossCents: Long,
    val allocation: List<AssetAllocationSlice>,
    val netWorthHistory: List<NetWorthPoint>,
)

/**
 * Pure Kotlin financial analytics engine powering PocketVault's dashboards,
 * increasing-spend detector, budgets, cash flow, and investment views.
 */
object FinanceAnalyticsEngine {

    fun isInvestmentOrSchwabAccount(acct: Account?): Boolean {
        if (acct == null) return false
        if (acct.type.isInvestment) return true
        val combined = "${acct.name} ${acct.institution}".lowercase()
        return combined.contains("schwab") || combined.contains("529") || combined.contains("brokerage")
    }

    fun computeSpendingBreakdown(
        transactions: List<Transaction>,
        categories: List<Category>,
        timeframe: Timeframe,
        referenceDate: LocalDate = LocalDate.now(),
        accounts: List<Account> = emptyList(),
    ): SpendingBreakdown {
        val catMap = categories.associateBy { it.id }
        val investmentAccountIds = accounts.filter { isInvestmentOrSchwabAccount(it) }.map { it.id }.toSet()
        val startDate = when (timeframe) {
            Timeframe.MONTHLY -> referenceDate.withDayOfMonth(1)
            Timeframe.QUARTERLY -> referenceDate.minusMonths(2).withDayOfMonth(1)
            Timeframe.YEARLY -> referenceDate.minusMonths(11).withDayOfMonth(1)
        }

        val expenses = transactions.filter { tx ->
            !tx.isTransfer &&
                tx.amountCents < 0L &&
                tx.accountId !in investmentAccountIds &&
                !tx.postedDate.isBefore(startDate) &&
                !tx.postedDate.isAfter(referenceDate) &&
                catMap[tx.categoryId]?.isTransfer != true
        }

        val totalSpend = expenses.sumOf { abs(it.amountCents) }

        val byCategory = expenses
            .groupBy { it.categoryId }
            .mapNotNull { (catId, txs) ->
                val cat = catMap[catId] ?: return@mapNotNull null
                val sum = txs.sumOf { abs(it.amountCents) }
                val pct = if (totalSpend > 0) (sum.toDouble() / totalSpend) * 100.0 else 0.0
                CategorySpendSummary(
                    category = cat,
                    totalCents = sum,
                    percentage = pct,
                    transactionCount = txs.size,
                )
            }
            .sortedByDescending { it.totalCents }

        val topMerchants = expenses
            .groupBy { recurringMerchantKey(it).ifEmpty { it.merchant.lowercase() } }
            .map { (_, txs) ->
                val primaryCat = txs.groupingBy { it.categoryId }.eachCount().maxByOrNull { it.value }?.key
                val cleanDisplay = TransactionFingerprint.cleanMerchant(
                    txs.maxByOrNull { it.postedDate }?.merchant ?: txs.first().merchant,
                )
                MerchantSpendSummary(
                    merchant = cleanDisplay,
                    categoryName = catMap[primaryCat]?.name ?: "Uncategorized",
                    totalCents = txs.sumOf { abs(it.amountCents) },
                    transactionCount = txs.size,
                )
            }
            .sortedByDescending { it.totalCents }
            .take(10)

        return SpendingBreakdown(
            timeframe = timeframe,
            totalSpendCents = totalSpend,
            byCategory = byCategory,
            topMerchants = topMerchants,
        )
    }

    /**
     * Detects three kinds of increasing spend:
     * 1. Category Creep (current/latest month vs trailing 3-6 month average)
     * 2. Recurring / Subscription Price Hikes (same merchant charging more than prior baseline)
     * 3. Spending Anomalies (individual charges significantly above category average)
     */
    fun detectIncreasingSpend(
        transactions: List<Transaction>,
        categories: List<Category>,
        referenceDate: LocalDate = LocalDate.now(),
        accounts: List<Account> = emptyList(),
    ): List<IncreasingSpendAlert> {
        val catMap = categories.associateBy { it.id }
        val accountMap = accounts.associateBy { it.id }
        val investmentAccountIds = accounts
            .filter { it.type.isInvestment }
            .map { it.id }
            .toSet()
        val expenses = transactions.filter { tx ->
            !tx.isTransfer &&
                tx.amountCents < 0L &&
                tx.accountId !in investmentAccountIds &&
                !tx.postedDate.isAfter(referenceDate) &&
                catMap[tx.categoryId]?.isTransfer != true
        }
        if (expenses.isEmpty()) return emptyList()

        val alerts = mutableListOf<IncreasingSpendAlert>()
        val currentMonth = YearMonth.from(referenceDate)

        // 1. Category Creep: compare currentMonth vs average of previous 3-6 months
        val baselineMonths = (1L..6L).map { currentMonth.minusMonths(it) }.toSet()
        val byCategoryAndMonth = expenses.groupBy { it.categoryId }
        for ((catId, catTxs) in byCategoryAndMonth) {
            val cat = catMap[catId] ?: continue
            val currentMonthTxs = catTxs.filter { YearMonth.from(it.postedDate) == currentMonth }
            val currentSpend = currentMonthTxs.sumOf { abs(it.amountCents) }

            val priorMonthTotals = catTxs
                .filter { YearMonth.from(it.postedDate) in baselineMonths }
                .groupBy { YearMonth.from(it.postedDate) }
                .values
                .map { monthTxs -> monthTxs.sumOf { abs(it.amountCents) } }

            if (priorMonthTotals.size >= 2 && currentSpend > 0L) {
                val avgPrior = priorMonthTotals.average().toLong()
                val delta = currentSpend - avgPrior
                if (avgPrior > 0L && delta >= 2_500L) { // at least +$25 increase
                    val pct = (delta.toDouble() / avgPrior) * 100.0
                    if (pct >= 15.0) {
                        val topAccountId = currentMonthTxs
                            .groupBy { it.accountId }
                            .maxByOrNull { (_, txs) -> txs.sumOf { abs(it.amountCents) } }
                            ?.key
                        alerts += IncreasingSpendAlert(
                            id = "creep_$catId",
                            type = IncreaseAlertType.CATEGORY_CREEP,
                            title = "${cat.name} up ${pct.roundToInt()}%",
                            subtitle = "This month vs ${priorMonthTotals.size}-mo avg",
                            previousCents = avgPrior,
                            currentCents = currentSpend,
                            deltaCents = delta,
                            percentIncrease = pct,
                            categoryId = catId,
                            accountLabel = topAccountId?.let { accountMap[it]?.shortAccountLabel },
                        )
                    }
                }
            }
        }

        // 2. Recurring / Subscription Price Hikes
        val byMerchantKey = expenses.groupBy { TransactionFingerprint.normalizeForFingerprint(it.merchant) }
        for ((key, mTxs) in byMerchantKey) {
            if (key.isEmpty()) continue
            val sortedByDate = mTxs.sortedBy { it.postedDate }
            val distinctMonths = sortedByDate.map { YearMonth.from(it.postedDate) }.distinct()
            val gaps = sortedByDate.zipWithNext { a, b ->
                java.time.temporal.ChronoUnit.DAYS.between(a.postedDate, b.postedDate)
            }.filter { it > 0L }
            val medianGap = if (gaps.isNotEmpty()) gaps.sorted()[gaps.size / 2] else 0L
            val isYearly = medianGap in 330L..400L
            if (!isYearly && (distinctMonths.size < 3 || sortedByDate.size > distinctMonths.size + 1)) continue
            if (isYearly && sortedByDate.size < 2) continue

            val latest = sortedByDate.last()
            val latestAmount = abs(latest.amountCents)
            val priorAmounts = sortedByDate.dropLast(1).takeLast(4).map { abs(it.amountCents) }
            if (priorAmounts.isEmpty()) continue

            val priorMedian = priorAmounts.sorted()[priorAmounts.size / 2]
            val priorConsistent = priorAmounts.all { amt ->
                priorMedian > 0 && abs(amt - priorMedian).toDouble() / priorMedian <= 0.12
            }
            if (priorConsistent && latestAmount > priorMedian) {
                val delta = latestAmount - priorMedian
                val pct = (delta.toDouble() / priorMedian) * 100.0
                if (delta >= 150L && pct >= 5.0) {
                    alerts += IncreasingSpendAlert(
                        id = "hike_$key",
                        type = IncreaseAlertType.SUBSCRIPTION_HIKE,
                        title = "${latest.merchant} increased",
                        subtitle = "${if (isYearly) "Yearly" else "Monthly"} recurring bill rose ${pct.roundToInt()}%",
                        previousCents = priorMedian,
                        currentCents = latestAmount,
                        deltaCents = delta,
                        percentIncrease = pct,
                        categoryId = latest.categoryId,
                        accountLabel = accountMap[latest.accountId]?.shortAccountLabel,
                        rawDescription = latest.rawDescription,
                        transactionId = latest.id,
                        merchantName = latest.merchant,
                        merchantKey = key,
                        cadence = if (isYearly) RecurringCadence.YEARLY else RecurringCadence.MONTHLY,
                    )
                }
            }
        }

        // 3. Unusual / Anomaly Charges in the last 45 days
        val recentCutoff = referenceDate.minusDays(45)
        for ((catId, catTxs) in byCategoryAndMonth) {
            if (catTxs.size < 5) continue
            val amounts = catTxs.map { abs(it.amountCents).toDouble() }
            val mean = amounts.average()
            val variance = amounts.map { (it - mean) * (it - mean) }.average()
            val stdDev = sqrt(variance)
            val threshold = maxOf(mean * 2.2, mean + 2.0 * stdDev, 10_000.0)

            val outlier = catTxs
                .filter { !it.postedDate.isBefore(recentCutoff) && abs(it.amountCents) >= threshold }
                .maxByOrNull { abs(it.amountCents) }

            if (outlier != null && mean > 0) {
                val amt = abs(outlier.amountCents)
                val meanLong = mean.toLong()
                val pct = ((amt - meanLong).toDouble() / meanLong) * 100.0
                alerts += IncreasingSpendAlert(
                    id = "anom_${outlier.id}",
                    type = IncreaseAlertType.ANOMALY,
                    title = "Unusual charge: ${outlier.merchant}",
                    subtitle = "${catMap[catId]?.name ?: "Expense"} on ${outlier.postedDate}",
                    previousCents = meanLong,
                    currentCents = amt,
                    deltaCents = amt - meanLong,
                    percentIncrease = pct,
                    categoryId = catId,
                    accountLabel = accountMap[outlier.accountId]?.shortAccountLabel,
                    rawDescription = outlier.rawDescription,
                    transactionId = outlier.id,
                )
            }
        }

        return alerts.sortedWith(
            compareByDescending<IncreasingSpendAlert> {
                when (it.type) {
                    IncreaseAlertType.SUBSCRIPTION_HIKE -> 3
                    IncreaseAlertType.CATEGORY_CREEP -> 2
                    IncreaseAlertType.ANOMALY -> 1
                }
            }.thenByDescending { it.deltaCents },
        )
    }

    fun recurringMerchantKey(tx: Transaction): String {
        val mKey = TransactionFingerprint.canonicalMerchantKey(tx.merchant)
        return mKey.ifEmpty { TransactionFingerprint.canonicalMerchantKey(tx.rawDescription) }
    }

    fun keysRepresentSameMerchant(a: String, b: String): Boolean {
        if (a == b) return true
        val shorter = if (a.length <= b.length) a else b
        val longer = if (a.length <= b.length) b else a
        if (shorter.length < 4) return false
        if (longer.startsWith(shorter) || longer.contains(shorter)) return true
        // Handle bank CSV truncation (e.g. "harpsmillcreativeschool" vs "harpsmillcreativesc")
        val commonPrefixLen = shorter.zip(longer).takeWhile { (c1, c2) -> c1 == c2 }.size
        return commonPrefixLen >= 8
    }

    fun dedupeOverlappingTransactions(txs: List<Transaction>): List<Transaction> {
        val dupIds = findDuplicateTransactionIds(txs)
        return txs.filterNot { it.id in dupIds }
            .sortedWith(compareBy<Transaction> { it.postedDate }.thenBy { it.id })
    }

    /**
     * Identifies duplicate transactions caused by overlapping SimpleFIN syncs and bank CSV imports
     * (same amount, within ±3 days, matching merchant alias, on the same account OR a SimpleFIN + CSV pair).
     * Always prefers keeping the SimpleFIN-synced record (externalId != null) over a duplicate CSV row.
     */
    fun findDuplicateTransactionIds(txs: List<Transaction>): Set<String> {
        // Put authoritative SimpleFIN rows first so duplicates from CSV imports are the ones removed
        val ordered = txs.sortedWith(
            compareByDescending<Transaction> { it.externalId != null }
                .thenBy { it.postedDate }
                .thenBy { it.id },
        )
        val kept = mutableListOf<Pair<Transaction, String>>()
        val duplicateIds = mutableSetOf<String>()

        for (tx in ordered) {
            val txKey = recurringMerchantKey(tx)
            val isDup = kept.any { (prev, prevKey) ->
                if (prev.amountCents != tx.amountCents) return@any false
                val daysApart = abs(java.time.temporal.ChronoUnit.DAYS.between(prev.postedDate, tx.postedDate))
                if (daysApart > 4L) return@any false
                val merchantMatches = txKey.isNotEmpty() && prevKey.isNotEmpty() && keysRepresentSameMerchant(prevKey, txKey)
                if (!merchantMatches) return@any false
                val sameAccount = prev.accountId == tx.accountId
                val involvesFileImport = prev.importBatchId != null || tx.importBatchId != null
                sameAccount || involvesFileImport
            }
            if (isDup) {
                duplicateIds += tx.id
            } else {
                kept += tx to txKey
            }
        }
        return duplicateIds
    }

    fun detectRecurringCharges(
        transactions: List<Transaction>,
        categories: List<Category>,
        accounts: List<Account> = emptyList(),
        ignoredMerchantKeys: Set<String> = emptySet(),
    ): RecurringSummary {
        val catMap = categories.associateBy { it.id }
        val accountMap = accounts.associateBy { it.id }
        val recurringFriendlyCats = setOf(
            com.pocketvault.app.data.model.DefaultCategories.SUBSCRIPTIONS,
            com.pocketvault.app.data.model.DefaultCategories.UTILITIES,
            com.pocketvault.app.data.model.DefaultCategories.INSURANCE,
            com.pocketvault.app.data.model.DefaultCategories.HOUSING,
        )

        val expenses = transactions.filter { tx ->
            !tx.isTransfer &&
                tx.amountCents < 0L &&
                catMap[tx.categoryId]?.isTransfer != true
        }
        if (expenses.isEmpty()) return RecurringSummary()

        val latestDatasetDate = expenses.maxOf { it.postedDate }
        val monthly = mutableListOf<RecurringCharge>()
        val yearly = mutableListOf<RecurringCharge>()

        // Cluster transactions by canonical merchant key and merge bank CSV / SimpleFIN naming aliases
        // (e.g. "Netflix" + "NETFLIX.COM", "YouTube Premium" + "GOOGLE *YouTubePremium", "CFCU" + "CFCU Auto Loan").
        data class MerchantCluster(
            val rootKey: String,
            val keys: MutableSet<String>,
            val txs: MutableList<Transaction>,
        )

        val rawGroups = expenses
            .groupBy { recurringMerchantKey(it) }
            .filterKeys { it.isNotEmpty() }
            .entries
            .sortedBy { it.key.length }

        val clusters = mutableListOf<MerchantCluster>()
        for ((key, txs) in rawGroups) {
            val groupAccounts = txs.map { it.accountId }.toSet()
            val groupAmounts = txs.map { abs(it.amountCents) }.sorted()
            val groupMedian = groupAmounts[groupAmounts.size / 2]

            val match = clusters.firstOrNull { cluster ->
                val keyMatches = cluster.keys.any { existingKey -> keysRepresentSameMerchant(existingKey, key) }
                if (!keyMatches) return@firstOrNull false
                val sharesAccount = cluster.txs.any { it.accountId in groupAccounts }
                val clusterAmounts = cluster.txs.map { abs(it.amountCents) }.sorted()
                val clusterMedian = clusterAmounts[clusterAmounts.size / 2]
                val similarAmount = clusterMedian > 0L &&
                    (abs(groupMedian - clusterMedian) <= 300L || abs(groupMedian - clusterMedian).toDouble() / clusterMedian <= 0.20)
                sharesAccount || similarAmount
            }

            if (match != null) {
                match.keys.add(key)
                match.txs.addAll(txs)
            } else {
                clusters += MerchantCluster(
                    rootKey = key,
                    keys = mutableSetOf(key),
                    txs = txs.toMutableList(),
                )
            }
        }

        for (cluster in clusters) {
            val key = cluster.rootKey
            if (cluster.keys.any { it in ignoredMerchantKeys }) continue
            val sorted = dedupeOverlappingTransactions(cluster.txs)
            if (sorted.isEmpty()) continue
            val latest = sorted.last()
            val latestAmt = abs(latest.amountCents)
            val prevAmt = if (sorted.size >= 2) abs(sorted[sorted.size - 2].amountCents) else null
            val catName = catMap[latest.categoryId]?.name ?: "Uncategorized"
            val acctLabel = accountMap[latest.accountId]?.shortAccountLabel
            val descLower = "${latest.merchant} ${latest.rawDescription}".lowercase()
            val isRecurringFriendly = latest.categoryId in recurringFriendlyCats || latest.isRecurring
            val daysSinceLatest = java.time.temporal.ChronoUnit.DAYS.between(latest.postedDate, latestDatasetDate)

            var detectedCadence: RecurringCadence? = null

            if (sorted.size >= 2) {
                val distinctMonths = sorted.map { YearMonth.from(it.postedDate) }.distinct()
                val spanMonths = (
                    java.time.temporal.ChronoUnit.MONTHS.between(distinctMonths.first(), distinctMonths.last()).toInt() + 1
                    ).coerceAtLeast(1)
                val gaps = sorted.zipWithNext { a, b ->
                    java.time.temporal.ChronoUnit.DAYS.between(a.postedDate, b.postedDate)
                }.filter { it > 0L }

                if (gaps.isNotEmpty()) {
                    val sortedGaps = gaps.sorted()
                    val medianGap = sortedGaps[sortedGaps.size / 2]
                    val amounts = sorted.map { abs(it.amountCents) }
                    val medianAmt = amounts.sorted()[amounts.size / 2]
                    val tightAmountConsistent = amounts.all { amt ->
                        medianAmt > 0L && (abs(amt - medianAmt) <= 200L || abs(amt - medianAmt).toDouble() / medianAmt <= 0.15)
                    }
                    val yearlyAmountConsistent = amounts.all { amt ->
                        medianAmt > 0L && abs(amt - medianAmt).toDouble() / medianAmt <= 0.20
                    }

                    val monthlyCoverage = distinctMonths.size.toDouble() / spanMonths.toDouble()
                    val consistentMonthlyGaps = gaps.count { it in 22L..40L }.toDouble() / gaps.size.toDouble() >= 0.75
                    val roughlyOncePerMonth = sorted.size <= distinctMonths.size + 1

                    val isYearly = medianGap in 330L..400L &&
                        roughlyOncePerMonth &&
                        daysSinceLatest <= 410L &&
                        (isRecurringFriendly || yearlyAmountConsistent)

                    val isConsistentMonthly = !isYearly &&
                        daysSinceLatest <= 65L &&
                        roughlyOncePerMonth &&
                        medianGap in 25L..36L &&
                        consistentMonthlyGaps &&
                        monthlyCoverage >= 0.80 &&
                        (
                            (distinctMonths.size >= 3 && (isRecurringFriendly || tightAmountConsistent)) ||
                                (isRecurringFriendly && distinctMonths.size == 2 && spanMonths == 2 && daysSinceLatest <= 45L)
                            )

                    when {
                        isYearly -> detectedCadence = RecurringCadence.YEARLY
                        isConsistentMonthly -> detectedCadence = RecurringCadence.MONTHLY
                    }
                }
            } else if (isRecurringFriendly) {
                val looksAnnual = descLower.contains("annual") ||
                    descLower.contains("yearly") ||
                    descLower.contains("membership") ||
                    (descLower.contains("prime") && latestAmt >= 10_000L)
                if (looksAnnual && daysSinceLatest <= 410L) {
                    detectedCadence = RecurringCadence.YEARLY
                } else if (latest.isRecurring || (latest.categoryId == com.pocketvault.app.data.model.DefaultCategories.SUBSCRIPTIONS && daysSinceLatest <= 45L)) {
                    detectedCadence = RecurringCadence.MONTHLY
                }
            }

            if (detectedCadence != null) {
                val nextDate = when (detectedCadence) {
                    RecurringCadence.MONTHLY -> latest.postedDate.plusMonths(1)
                    RecurringCadence.YEARLY -> latest.postedDate.plusYears(1)
                }
                val annualCents = when (detectedCadence) {
                    RecurringCadence.MONTHLY -> latestAmt * 12L
                    RecurringCadence.YEARLY -> latestAmt
                }
                val item = RecurringCharge(
                    id = "rec_${detectedCadence.name.lowercase()}_$key",
                    merchant = TransactionFingerprint.cleanMerchant(latest.merchant),
                    categoryName = catName,
                    accountLabel = acctLabel,
                    cadence = detectedCadence,
                    latestAmountCents = latestAmt,
                    previousAmountCents = prevAmt,
                    estimatedAnnualCents = annualCents,
                    lastChargedDate = latest.postedDate,
                    nextExpectedDate = nextDate,
                    occurrenceCount = sorted.size,
                    merchantKey = key,
                    matchedMerchantKeys = cluster.keys.toSet(),
                )
                if (detectedCadence == RecurringCadence.MONTHLY) monthly += item else yearly += item
            }
        }

        val sortedMonthly = monthly.sortedByDescending { it.latestAmountCents }
        val sortedYearly = yearly.sortedByDescending { it.latestAmountCents }
        val totalAnnual = sortedMonthly.sumOf { it.estimatedAnnualCents } + sortedYearly.sumOf { it.estimatedAnnualCents }
        val totalMonthlyEq = totalAnnual / 12L

        return RecurringSummary(
            monthly = sortedMonthly,
            yearly = sortedYearly,
            totalMonthlyEquivalentCents = totalMonthlyEq,
            totalAnnualCents = totalAnnual,
        )
    }

    fun computeMonthlyCashFlow(
        transactions: List<Transaction>,
        categories: List<Category>,
        monthsBack: Int = 6,
        referenceDate: LocalDate = LocalDate.now(),
        accounts: List<Account> = emptyList(),
    ): List<MonthlyCashFlow> {
        val catMap = categories.associateBy { it.id }
        val investmentAccountIds = accounts.filter { isInvestmentOrSchwabAccount(it) }.map { it.id }.toSet()
        val currentMonth = YearMonth.from(referenceDate)
        val months = ((monthsBack - 1) downTo 0).map { currentMonth.minusMonths(it.toLong()) }

        return months.map { ym ->
            val monthTxs = transactions.filter { tx ->
                !tx.isTransfer &&
                    tx.accountId !in investmentAccountIds &&
                    YearMonth.from(tx.postedDate) == ym &&
                    catMap[tx.categoryId]?.isTransfer != true
            }
            val income = monthTxs.filter { it.amountCents > 0L }.sumOf { it.amountCents }
            val expense = monthTxs.filter { it.amountCents < 0L }.sumOf { abs(it.amountCents) }
            val net = income - expense
            val savingsRate = if (income > 0L) (net.toDouble() / income) * 100.0 else 0.0
            MonthlyCashFlow(
                month = ym,
                incomeCents = income,
                expenseCents = expense,
                netCents = net,
                savingsRatePercent = savingsRate,
            )
        }
    }

    /**
     * Detects active biweekly (14-day) pay cycles across all household income streams
     * and forecasts anticipated remaining income + anticipated full-month income for [referenceDate]'s month.
     */
    fun forecastCurrentMonthIncome(
        transactions: List<Transaction>,
        categories: List<Category>,
        referenceDate: LocalDate = LocalDate.now(),
        accounts: List<Account> = emptyList(),
    ): MonthlyIncomeForecast {
        val catMap = categories.associateBy { it.id }
        val investmentAccountIds = accounts.filter { isInvestmentOrSchwabAccount(it) }.map { it.id }.toSet()
        val currentMonth = YearMonth.from(referenceDate)
        val endOfMonth = currentMonth.atEndOfMonth()
        val lookbackStart = referenceDate.minusDays(120)

        val incomeTxs = dedupeOverlappingTransactions(
            transactions.filter { tx ->
                !tx.isTransfer &&
                    tx.amountCents > 0L &&
                    tx.accountId !in investmentAccountIds &&
                    !tx.postedDate.isAfter(referenceDate) &&
                    catMap[tx.categoryId]?.isTransfer != true
            },
        )

        val receivedSoFar = incomeTxs
            .filter { YearMonth.from(it.postedDate) == currentMonth }
            .sumOf { it.amountCents }

        val recentPayCandidates = incomeTxs.filter {
            !it.postedDate.isBefore(lookbackStart) && it.amountCents >= 20_000L // >= $200
        }

        // Cluster by canonical merchant key + similar amount (within 12%) so two household members
        // paid through different employers (or the same payroll provider with different paychecks)
        // stay in distinct biweekly streams.
        val streams = mutableListOf<MutableList<Transaction>>()
        for (tx in recentPayCandidates.sortedBy { it.postedDate }) {
            val txKey = recurringMerchantKey(tx)
            val match = streams.firstOrNull { stream ->
                val sample = stream.last()
                val sampleKey = recurringMerchantKey(sample)
                val keyMatches = txKey.isNotEmpty() && sampleKey.isNotEmpty() && (
                    txKey == sampleKey ||
                        (minOf(txKey.length, sampleKey.length) >= 5 && (txKey.startsWith(sampleKey) || sampleKey.startsWith(txKey)))
                    )
                val amtMatches = abs(tx.amountCents - sample.amountCents).toDouble() / sample.amountCents.toDouble() <= 0.12
                keyMatches && amtMatches
            }
            if (match != null) {
                match += tx
            } else {
                streams += mutableListOf(tx)
            }
        }

        val upcoming = mutableListOf<AnticipatedPaycheck>()
        for (stream in streams) {
            if (stream.size < 2) continue
            val sorted = stream.sortedBy { it.postedDate }
            val latest = sorted.last()
            val daysSinceLatest = java.time.temporal.ChronoUnit.DAYS.between(latest.postedDate, referenceDate)
            if (daysSinceLatest > 35L) continue

            val gaps = sorted.zipWithNext { a, b ->
                java.time.temporal.ChronoUnit.DAYS.between(a.postedDate, b.postedDate)
            }.filter { it > 0L }
            if (gaps.isEmpty()) continue

            val sortedGaps = gaps.sorted()
            val medianGap = sortedGaps[sortedGaps.size / 2]
            if (medianGap !in 12L..16L) continue

            val recentAmounts = sorted.takeLast(3).map { it.amountCents }.sorted()
            val expectedAmt = recentAmounts[recentAmounts.size / 2]
            val sourceName = TransactionFingerprint.cleanMerchant(latest.merchant)

            var nextDate = latest.postedDate.plusDays(14)
            while (!nextDate.isAfter(endOfMonth)) {
                if (!nextDate.isBefore(referenceDate) && YearMonth.from(nextDate) == currentMonth) {
                    upcoming += AnticipatedPaycheck(
                        source = sourceName,
                        expectedDate = nextDate,
                        expectedAmountCents = expectedAmt,
                    )
                }
                nextDate = nextDate.plusDays(14)
            }
        }

        val sortedUpcoming = upcoming.sortedBy { it.expectedDate }
        val anticipatedRemaining = sortedUpcoming.sumOf { it.expectedAmountCents }
        return MonthlyIncomeForecast(
            receivedSoFarCents = receivedSoFar,
            anticipatedRemainingCents = anticipatedRemaining,
            anticipatedTotalCents = receivedSoFar + anticipatedRemaining,
            upcomingPaychecks = sortedUpcoming,
        )
    }

    /**
     * Computes annual Total Compensation = Cash / Payroll Income + Employee 401(k) Contributions + Employer Match
     * for [year], separating ADP / 401(k) retirement account contributions into employee vs employer match lists.
     */
    fun computeTotalCompensation(
        transactions: List<Transaction>,
        accounts: List<Account>,
        categories: List<Category>,
        year: Int = LocalDate.now().year,
    ): TotalCompensationSummary {
        val catMap = categories.associateBy { it.id }
        val acctMap = accounts.associateBy { it.id }

        fun isRetirementAccount(acct: Account?): Boolean {
            if (acct == null) return false
            if (acct.type == com.pocketvault.app.data.model.AccountType.RETIREMENT) return true
            val combined = "${acct.name} ${acct.institution}".lowercase()
            return combined.contains("401k") ||
                combined.contains("401(k)") ||
                combined.contains("adp") ||
                combined.contains("alight") ||
                combined.contains("retirement")
        }

        val yearTxs = dedupeOverlappingTransactions(
            transactions.filter { it.postedDate.year == year },
        )

        val matchKeywords = listOf(
            "match",
            "employer",
            "company contrib",
            "co contrib",
            "safe harbor",
            "profit sharing",
            "er contrib",
            "er match",
            "firm contrib",
        )
        val employee401kKeywords = listOf(
            "employee",
            "deferral",
            "pre-tax",
            "pretax",
            "before-tax",
            "before tax",
            "roth",
            "401k",
            "401(k)",
            "ee contrib",
            "salary",
            "payroll",
            "contribution",
            "after-tax",
            "after tax",
        )
        val nonContributionNoise = listOf(
            "dividend",
            "interest",
            "fee",
            "rebalance",
            "exchange",
            "gain",
            "loss",
            "distribution",
            "withdrawal",
            "loan",
            "reinvest",
            "transfer",
        )

        val cashItems = mutableListOf<Transaction>()
        val finishProsItems = mutableListOf<Transaction>()
        val employee401kItems = mutableListOf<Transaction>()
        val employerMatchItems = mutableListOf<Transaction>()

        fun isFinishProsIncome(tx: Transaction): Boolean {
            val combined = "${tx.merchant} ${tx.rawDescription}".lowercase()
            val key = recurringMerchantKey(tx)
            return combined.contains("finish pros") || key.contains("finishpros")
        }

        for (tx in yearTxs) {
            val acct = acctMap[tx.accountId]
            val text = "${tx.merchant} ${tx.rawDescription} ${tx.notes}".lowercase()
            val inRetirementAcct = isRetirementAccount(acct)

            if (inRetirementAcct) {
                val isNoise = nonContributionNoise.any { kw -> text.contains(kw) } &&
                    matchKeywords.none { kw -> text.contains(kw) } &&
                    !text.contains("contribution") &&
                    !text.contains("deferral")
                if (isNoise) continue

                when {
                    matchKeywords.any { kw -> text.contains(kw) } -> employerMatchItems += tx
                    employee401kKeywords.any { kw -> text.contains(kw) } || tx.amountCents > 0L -> employee401kItems += tx
                }
            } else {
                val isInvestmentAcct = acct?.type?.isInvestment == true
                if (!isInvestmentAcct &&
                    !tx.isTransfer &&
                    tx.amountCents > 0L &&
                    catMap[tx.categoryId]?.isTransfer != true
                ) {
                    if (isFinishProsIncome(tx)) {
                        finishProsItems += tx
                    } else {
                        cashItems += tx
                    }
                }
            }
        }

        val sortedCash = cashItems.sortedByDescending { it.postedDate }
        val sortedFinishPros = finishProsItems.sortedByDescending { it.postedDate }
        val sortedEmp401k = employee401kItems.sortedByDescending { it.postedDate }
        val sortedMatch = employerMatchItems.sortedByDescending { it.postedDate }

        val cashTotal = sortedCash.sumOf { it.amountCents }
        val finishProsTotal = sortedFinishPros.sumOf { it.amountCents }
        val emp401kTotal = sortedEmp401k.sumOf { abs(it.amountCents) }
        val matchTotal = sortedMatch.sumOf { abs(it.amountCents) }

        return TotalCompensationSummary(
            year = year,
            cashIncomeCents = cashTotal,
            employee401kCents = emp401kTotal,
            employerMatchCents = matchTotal,
            totalCompensationCents = cashTotal + emp401kTotal + matchTotal,
            cashIncomeItems = sortedCash,
            employee401kItems = sortedEmp401k,
            employerMatchItems = sortedMatch,
            finishProsTrackedCents = finishProsTotal,
            finishProsItems = sortedFinishPros,
        )
    }

    /**
     * Scales an imported ADP paystub YTD breakdown forward for any subsequent payroll or larger
     * bonus deposits received in the same year after the paystub's pay date, using the user's
     * actual ADP effective tax, benefits, 401(k), and employer match ratios on the larger Gross value.
     */
    fun projectAdpBreakdownWithPostStubDeposits(
        adpStub: com.pocketvault.app.data.importer.AdpPaystubSummary,
        cashIncomeItems: List<Transaction>,
    ): ProjectedAdpBreakdown {
        val stubDate = runCatching { LocalDate.parse(adpStub.payDateIso) }.getOrNull()
        val postStubDeposits = if (stubDate != null && adpStub.grossYtdCents > 0L) {
            cashIncomeItems.filter { tx ->
                tx.postedDate.year == adpStub.year &&
                    tx.postedDate.isAfter(stubDate) &&
                    tx.amountCents >= 20_000L
            }
        } else {
            emptyList()
        }

        if (postStubDeposits.isEmpty() || adpStub.grossYtdCents <= 0L) {
            return ProjectedAdpBreakdown(
                grossCents = adpStub.grossYtdCents,
                taxesCents = adpStub.taxesYtdCents,
                benefitsCents = adpStub.benefitsYtdCents,
                retirementCents = adpStub.retirementYtdCents,
                employerMatchCents = adpStub.employerMatchYtdCents,
            )
        }

        val impliedNetYtd = adpStub.netPayYtdCents.takeIf { it > 0L }
            ?: (adpStub.grossYtdCents - adpStub.taxesYtdCents - adpStub.benefitsYtdCents - adpStub.retirementYtdCents)
                .coerceAtLeast(1L)
        val grossPerNet = (adpStub.grossYtdCents.toDouble() / impliedNetYtd.toDouble()).coerceIn(1.0, 2.5)
        val taxRate = adpStub.taxesYtdCents.toDouble() / adpStub.grossYtdCents.toDouble()
        val benefitsRate = adpStub.benefitsYtdCents.toDouble() / adpStub.grossYtdCents.toDouble()
        val retirementRate = adpStub.retirementYtdCents.toDouble() / adpStub.grossYtdCents.toDouble()
        val matchRate = adpStub.employerMatchYtdCents.toDouble() / adpStub.grossYtdCents.toDouble()

        val postStubNetSum = postStubDeposits.sumOf { it.amountCents }
        val addedGross = (postStubNetSum * grossPerNet).toLong()
        val addedTaxes = (addedGross * taxRate).toLong()
        val addedBenefits = (addedGross * benefitsRate).toLong()
        val addedRetirement = (addedGross * retirementRate).toLong()
        val addedMatch = (addedGross * matchRate).toLong()

        return ProjectedAdpBreakdown(
            grossCents = adpStub.grossYtdCents + addedGross,
            taxesCents = adpStub.taxesYtdCents + addedTaxes,
            benefitsCents = adpStub.benefitsYtdCents + addedBenefits,
            retirementCents = adpStub.retirementYtdCents + addedRetirement,
            employerMatchCents = adpStub.employerMatchYtdCents + addedMatch,
            postStubDepositCount = postStubDeposits.size,
            postStubEstimatedGrossCents = addedGross,
        )
    }

    fun computeBudgetProgress(
        budgets: List<Budget>,
        transactions: List<Transaction>,
        categories: List<Category>,
        referenceDate: LocalDate = LocalDate.now(),
    ): List<BudgetProgress> {
        val catMap = categories.associateBy { it.id }
        val ym = YearMonth.from(referenceDate)
        val dayOfMonth = referenceDate.dayOfMonth.coerceAtLeast(1)
        val daysInMonth = ym.lengthOfMonth()

        val monthExpensesByCat = transactions
            .filter { tx ->
                !tx.isTransfer &&
                    tx.amountCents < 0L &&
                    YearMonth.from(tx.postedDate) == ym
            }
            .groupBy { it.categoryId }
            .mapValues { (_, txs) -> txs.sumOf { abs(it.amountCents) } }

        return budgets.mapNotNull { budget ->
            val cat = catMap[budget.categoryId] ?: return@mapNotNull null
            val spent = monthExpensesByCat[budget.categoryId] ?: 0L
            val remaining = budget.monthlyLimitCents - spent
            val pct = if (budget.monthlyLimitCents > 0L) {
                (spent.toDouble() / budget.monthlyLimitCents) * 100.0
            } else {
                0.0
            }
            val projected = ((spent.toDouble() / dayOfMonth) * daysInMonth).toLong()
            val status = when {
                spent > budget.monthlyLimitCents -> BudgetStatus.OVER_BUDGET
                pct >= budget.alertThresholdPercent || projected > budget.monthlyLimitCents -> BudgetStatus.WARNING
                else -> BudgetStatus.ON_TRACK
            }
            BudgetProgress(
                budget = budget,
                category = cat,
                spentCents = spent,
                remainingCents = remaining,
                percentUsed = pct,
                projectedMonthEndCents = projected,
                status = status,
            )
        }.sortedByDescending { it.percentUsed }
    }

    fun computePortfolioSummary(
        accounts: List<Account>,
        holdings: List<Holding>,
        snapshots: List<BalanceSnapshot>,
        transactions: List<Transaction> = emptyList(),
        referenceDate: LocalDate = LocalDate.now(),
        categories: List<Category> = emptyList(),
    ): PortfolioSummary {
        val catMap = categories.associateBy { it.id }
        val investmentAccountIds = accounts
            .filter { it.type.isInvestment }
            .map { it.id }
            .toSet()
        val cashTotal = accounts
            .filter { !it.type.isLiability && !it.type.isInvestment }
            .sumOf { it.balanceCents }
        val investmentTotal = accounts
            .filter { it.type.isInvestment }
            .sumOf { it.balanceCents }
        val debtTotal = accounts
            .filter { it.type.isLiability }
            .sumOf { abs(it.balanceCents) }

        val totalAssets = cashTotal + investmentTotal
        val netWorth = totalAssets - debtTotal

        val totalHoldingsValue = holdings.sumOf { it.marketValueCents }
        val totalCostBasis = holdings.mapNotNull { it.costBasisCents }.sum()
        val gainLoss = if (totalCostBasis > 0L) totalHoldingsValue - totalCostBasis else 0L

        val allocation = holdings
            .groupBy { it.assetClass }
            .map { (cls, list) ->
                val sum = list.sumOf { it.marketValueCents }
                val pct = if (totalHoldingsValue > 0L) (sum.toDouble() / totalHoldingsValue) * 100.0 else 0.0
                AssetAllocationSlice(cls, sum, pct)
            }
            .sortedByDescending { it.totalCents }

        val accountTypeMap = accounts.associate { it.id to it.type }
        val activeAccountIds = accounts.map { it.id }.toSet()
        // Carry forward / fill in missing accounts on any partial snapshot date so an account
        // never disappears from historical net worth on days when only a subset of accounts synced.
        val snapsByDate = snapshots
            .filter { it.accountId in activeAccountIds }
            .groupBy { it.snapshotDate }
            .toSortedMap()

        val latestKnownBalance = accounts.associate { acct ->
            val signed = if (acct.type.isLiability) -abs(acct.balanceCents) else acct.balanceCents
            acct.id to signed
        }.toMutableMap()

        val snapshotHistory = if (snapsByDate.isEmpty()) {
            emptyList()
        } else {
            // Walk dates in ascending order, initializing any account not yet seen on earlier dates
            // with its earliest snapshot (or current balance) so partial snapshot dates never drop wealth.
            val earliestSnapPerAcct = snapshots
                .filter { it.accountId in activeAccountIds }
                .groupBy { it.accountId }
                .mapValues { (acctId, list) ->
                    val first = list.minBy { it.snapshotDate }
                    if (accountTypeMap[acctId]?.isLiability == true) -abs(first.balanceCents) else first.balanceCents
                }
            val runningAcctBalances = accounts.associate { acct ->
                val initial = earliestSnapPerAcct[acct.id]
                    ?: if (acct.type.isLiability) -abs(acct.balanceCents) else acct.balanceCents
                acct.id to initial
            }.toMutableMap()

            snapsByDate.map { (date, dateSnaps) ->
                dateSnaps.forEach { snap ->
                    val signed = if (accountTypeMap[snap.accountId]?.isLiability == true) {
                        -abs(snap.balanceCents)
                    } else {
                        snap.balanceCents
                    }
                    runningAcctBalances[snap.accountId] = signed
                }
                NetWorthPoint(date, runningAcctBalances.values.sum())
            }
        }

        val historyByDate = linkedMapOf<LocalDate, Long>()
        snapshotHistory.forEach { historyByDate[it.date] = it.netWorthCents }
        if (accounts.isNotEmpty()) {
            // Ensure today's exact current net worth is always the final anchor point
            historyByDate[referenceDate] = netWorth
        }

        // Backfill daily net worth points backward from the earliest snapshot date across all
        // deduplicated non-transfer cash-flow dates for high-granularity charting.
        val anchorDate = historyByDate.keys.minOrNull() ?: referenceDate
        val anchorNetWorth = historyByDate[anchorDate] ?: netWorth
        val transferKeywords = listOf(
            "payment thank you",
            "autopay",
            "card payment",
            "credit crd",
            "mobile pymt",
            "online payment",
            "transfer to",
            "transfer from",
            "internal transfer",
            "online transfer",
            "external transfer",
            "wire transfer",
        )
        val earlierTxs = dedupeOverlappingTransactions(
            transactions.filter { tx ->
                if (tx.isTransfer || !tx.postedDate.isBefore(anchorDate)) return@filter false
                if (tx.accountId in investmentAccountIds) return@filter false
                if (catMap[tx.categoryId]?.isTransfer == true) return@filter false
                val text = "${tx.merchant} ${tx.rawDescription}".lowercase()
                transferKeywords.none { kw -> text.contains(kw) }
            },
        )
        if (earlierTxs.isNotEmpty() && accounts.isNotEmpty()) {
            val netFlowByDate = earlierTxs
                .groupBy { it.postedDate }
                .mapValues { (_, txs) -> txs.sumOf { it.amountCents } }

            val descendingDates = netFlowByDate.keys.sortedDescending()
            var runningNetWorth = anchorNetWorth
            for (txDate in descendingDates) {
                val dayFlow = netFlowByDate[txDate] ?: 0L
                // Balance at the end of txDate (before stepping back past txDate's flow)
                if (txDate !in historyByDate) {
                    historyByDate[txDate] = runningNetWorth
                }
                runningNetWorth -= dayFlow
            }
            // Add one point just before the earliest transaction so the opening level is visible
            val openingDate = descendingDates.last().minusDays(1)
            if (openingDate !in historyByDate) {
                historyByDate[openingDate] = runningNetWorth
            }
        }

        val history = historyByDate.entries
            .sortedBy { it.key }
            .map { NetWorthPoint(it.key, it.value) }

        return PortfolioSummary(
            netWorthCents = netWorth,
            totalAssetsCents = totalAssets,
            totalLiabilitiesCents = debtTotal,
            cashTotalCents = cashTotal,
            investmentTotalCents = investmentTotal,
            debtTotalCents = debtTotal,
            totalCostBasisCents = totalCostBasis,
            totalGainLossCents = gainLoss,
            allocation = allocation,
            netWorthHistory = history,
        )
    }
}
