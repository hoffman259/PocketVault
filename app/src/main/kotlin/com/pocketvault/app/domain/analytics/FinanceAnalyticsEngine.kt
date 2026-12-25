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
    val totalIncomeCents: Long = 0L,
    val incomeTransactions: List<Transaction> = emptyList(),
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
    val isEstimatedFromPriorYear: Boolean = false,
    val estimatedSourceLabel: String? = null,
) {
    val totalCompWithMatchCents: Long
        get() = grossCents + employerMatchCents
}

data class IncomeSourceYearTotal(
    val year: Int,
    val directDepositCents: Long,
    val displayTotalCents: Long,
    val taxesCents: Long = 0L,
    val retirement401kCents: Long = 0L,
    val benefitsCents: Long = 0L,
    val isGrossAdjusted: Boolean = false,
    val sourceNote: String? = null,
)

data class EmployerMatchEstimate(
    val totalMatchCents: Long,
    val isProjectedFromPartialHistory: Boolean = false,
    val note: String? = null,
)

data class AnnualCompensationResolution(
    val primaryTaxForms: List<com.pocketvault.app.data.importer.TaxFormSummary>,
    val finishProsTaxForms: List<com.pocketvault.app.data.importer.TaxFormSummary>,
    val hasPrimaryTaxForms: Boolean,
    val hasFinishProsTaxForms: Boolean,
    val primaryGrossOrCashCents: Long,
    val primaryTotalCompCents: Long,
    val primaryTaxesCents: Long = 0L,
    val primaryBenefitsCents: Long = 0L,
    val primaryNetAfterTaxesCents: Long = 0L,
    val effective401kCents: Long,
    val matchEstimate: EmployerMatchEstimate,
    val finishProsAnnualCompCents: Long,
    val finishProsTaxesWithheldCents: Long,
    val finishProsNetAfterTaxesCents: Long = 0L,
    val householdTotalCompCents: Long,
    val combinedTaxesCents: Long = 0L,
    val combinedBenefitsCents: Long = 0L,
    val combinedNetAfterTaxesCents: Long = 0L,
)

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
    val cashDebtCents: Long? = null,
    val investmentsCents: Long? = null,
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

    /**
     * True when a positive transaction is a refund/return categorized into an expense category
     * (e.g. Shopping, Travel, Dining) rather than Income or Uncategorized.
     * Refunds are excluded from Income and offset spending in their category.
     */
    fun isExpenseRefund(tx: Transaction, catMap: Map<String, Category>): Boolean {
        if (tx.amountCents <= 0L || tx.isTransfer) return false
        val cat = catMap[tx.categoryId] ?: return false
        return !cat.isIncome && !cat.isTransfer && cat.id != com.pocketvault.app.data.model.DefaultCategories.UNCATEGORIZED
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
        val refundsByCat = transactions.filter { tx ->
            isExpenseRefund(tx, catMap) &&
                tx.accountId !in investmentAccountIds &&
                !tx.postedDate.isBefore(startDate) &&
                !tx.postedDate.isAfter(referenceDate)
        }.groupBy { it.categoryId }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }

        val rawByCategory = expenses
            .groupBy { it.categoryId }
            .mapNotNull { (catId, txs) ->
                val cat = catMap[catId] ?: return@mapNotNull null
                val grossSum = txs.sumOf { abs(it.amountCents) }
                val netSum = (grossSum - (refundsByCat[catId] ?: 0L)).coerceAtLeast(0L)
                Triple(cat, netSum, txs.size)
            }
            .filter { it.second > 0L }

        val totalSpend = rawByCategory.sumOf { it.second }

        val byCategory = rawByCategory
            .map { (cat, sum, count) ->
                val pct = if (totalSpend > 0) (sum.toDouble() / totalSpend) * 100.0 else 0.0
                CategorySpendSummary(
                    category = cat,
                    totalCents = sum,
                    percentage = pct,
                    transactionCount = count,
                )
            }
            .sortedByDescending { it.totalCents }

        // Merge merchant aliases (e.g. "CFCU", "CFCU Auto Loan", "Withdrawal from CFCU")
        // so the same merchant is never listed multiple times in Top Merchants.
        val rawMerchantGroups = expenses
            .groupBy { recurringMerchantKey(it).ifEmpty { it.merchant.lowercase() } }
            .entries
            .sortedBy { it.key.length }

        val mergedMerchantGroups = mutableListOf<Triple<MutableSet<String>, MutableSet<String>, MutableList<Transaction>>>()
        for ((key, txs) in rawMerchantGroups) {
            val cleanName = TransactionFingerprint.cleanMerchant(
                txs.maxByOrNull { it.postedDate }?.merchant ?: txs.first().merchant,
            )
            val normDisplay = cleanName.lowercase()
            val match = mergedMerchantGroups.firstOrNull { (keys, displays, _) ->
                normDisplay in displays || keys.any { existing -> keysRepresentSameMerchant(existing, key) }
            }
            if (match != null) {
                match.first.add(key)
                match.second.add(normDisplay)
                match.third.addAll(txs)
            } else {
                mergedMerchantGroups += Triple(mutableSetOf(key), mutableSetOf(normDisplay), txs.toMutableList())
            }
        }

        val topMerchants = mergedMerchantGroups
            .map { (_, _, txs) ->
                val primaryCat = txs.groupingBy { it.categoryId }.eachCount().maxByOrNull { it.value }?.key
                // Prefer the shortest clean display name (e.g. "CFCU" over "Cfcu Auto Loan") or latest merchant
                val cleanDisplay = txs
                    .map { TransactionFingerprint.cleanMerchant(it.merchant) }
                    .filter { it.isNotBlank() && it != "Unknown Merchant" }
                    .minByOrNull { it.length }
                    ?: TransactionFingerprint.cleanMerchant(txs.first().merchant)
                MerchantSpendSummary(
                    merchant = cleanDisplay,
                    categoryName = catMap[primaryCat]?.name ?: "Uncategorized",
                    totalCents = txs.sumOf { abs(it.amountCents) },
                    transactionCount = txs.size,
                )
            }
            .sortedByDescending { it.totalCents }
            .take(10)

        val incomeTransactions = dedupeOverlappingTransactions(
            transactions.filter { tx ->
                !tx.isTransfer &&
                    tx.amountCents > 0L &&
                    !isExpenseRefund(tx, catMap) &&
                    tx.accountId !in investmentAccountIds &&
                    !tx.postedDate.isBefore(startDate) &&
                    !tx.postedDate.isAfter(referenceDate) &&
                    catMap[tx.categoryId]?.isTransfer != true
            },
        ).sortedWith(
            compareByDescending<Transaction> { it.postedDate }
                .thenByDescending { it.amountCents },
        )
        val totalIncome = incomeTransactions.sumOf { it.amountCents }

        return SpendingBreakdown(
            timeframe = timeframe,
            totalSpendCents = totalSpend,
            byCategory = byCategory,
            topMerchants = topMerchants,
            totalIncomeCents = totalIncome,
            incomeTransactions = incomeTransactions,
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

    private val genericMerchantWords = listOf(
        "insurance",
        "insprem",
        "services",
        "payments",
        "payment",
        "billing",
        "monthly",
        "autopay",
        "premium",
        "company",
        "financial",
        "holdings",
        "solutions",
        "partners",
        "healthcare",
        "medical",
        "wireless",
        "internet",
        "transfer",
        "purchase",
    )

    private fun longestCommonSubstringLen(a: String, b: String): Int {
        if (a.isEmpty() || b.isEmpty()) return 0
        var best = 0
        var prev = IntArray(b.length + 1)
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                if (a[i - 1] == b[j - 1]) {
                    val v = prev[j - 1] + 1
                    curr[j] = v
                    if (v > best) best = v
                } else {
                    curr[j] = 0
                }
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return best
    }

    private val nonAlnumSplitRegex = Regex("[^a-z0-9]+")

    private fun stripGenericMerchantWords(key: String): String {
        var clean = key
        for (word in genericMerchantWords) {
            if (clean.contains(word)) {
                clean = clean.replace(word, "")
            }
        }
        return clean
    }

    fun keysRepresentSameMerchant(a: String, b: String): Boolean {
        if (a == b) return true
        val shorter = if (a.length <= b.length) a else b
        val longer = if (a.length <= b.length) b else a
        if (shorter.length < 4) return false
        if (longer.startsWith(shorter) || longer.contains(shorter)) return true
        // Handle bank CSV truncation (e.g. "harpsmillcreativeschool" vs "harpsmillcreativesc")
        val commonPrefixLen = shorter.zip(longer).takeWhile { (c1, c2) -> c1 == c2 }.size
        if (commonPrefixLen >= 8) return true
        // Handle bank vs CSV abbreviation variants (e.g. "southernfarmbureau" vs "sfbfarmbureauinsprem")
        // after stripping generic industry words so unrelated insurers don't collide on "insurance".
        if (shorter.length < 8) return false
        val cleanA = stripGenericMerchantWords(a)
        if (cleanA.length < 8) return false
        val cleanB = stripGenericMerchantWords(b)
        if (cleanB.length < 8) return false
        return longestCommonSubstringLen(cleanA, cleanB) >= 8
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
    private val genericTokenStopWords = setOf(
        "inc", "llc", "ltd", "corp", "co", "usa", "us", "the", "and", "for", "of", "from", "to",
        "bill", "pmt", "pay", "payment", "payments", "autopay", "auto", "online", "ach", "pos",
        "debit", "credit", "card", "withdrawal", "deposit", "transfer", "xfer", "purchase",
        "ins", "insurance", "prem", "premium", "insprem", "service", "services", "billing",
        "monthly", "annual", "yearly", "plan", "plus", "pro", "com", "net", "org", "www",
        "store", "shop", "market", "club", "group", "holdings", "solutions", "partners",
        "financial", "bank", "national", "american", "first", "united", "general", "mutual",
        "home", "life", "health", "healthcare", "medical", "wireless", "internet", "mobile",
        "telecom", "energy", "power", "water", "gas", "electric", "utility", "utilities",
        "fitness", "media", "digital", "cloud", "tech", "web", "app",
    )

    /**
     * Checks whether two merchant strings share a distinctive (non-generic) brand token
     * of at least 4 characters (e.g. "Duke Energy" vs "DE-Duke Engy Bill" -> "duke",
     * "GEICO Auto" vs "GEICO *Ins Prem" -> "geico", "Southern Farm Bureau" vs "Sfb-farm Bureau Ins.prem" -> "farm"/"bureau").
     * Intended to be combined with exact-amount + date-proximity checks so unrelated charges never collide.
     */
    fun distinctiveTokensOf(raw: String): Set<String> =
        TransactionFingerprint.cleanMerchant(raw)
            .lowercase(java.util.Locale.US)
            .split(nonAlnumSplitRegex)
            .filter { it.length >= 4 && it !in genericTokenStopWords && !it.all { ch -> ch.isDigit() } }
            .toSet()

    fun merchantsShareDistinctiveToken(aRaw: String, bRaw: String): Boolean {
        val ta = distinctiveTokensOf(aRaw)
        if (ta.isEmpty()) return false
        val tb = distinctiveTokensOf(bRaw)
        if (tb.isEmpty()) return false
        return ta.any { it in tb }
    }

    fun findDuplicateTransactionIds(txs: List<Transaction>): Set<String> {
        // Put authoritative SimpleFIN rows first so duplicates from CSV imports are the ones removed
        val ordered = txs.sortedWith(
            compareByDescending<Transaction> { it.externalId != null }
                .thenBy { it.postedDate }
                .thenBy { it.id },
        )
        // Index kept rows by exact amountCents for O(1) candidate lookup instead of O(N^2) scanning
        val keptByAmount = HashMap<Long, MutableList<Pair<Transaction, String>>>()
        val duplicateIds = mutableSetOf<String>()

        for (tx in ordered) {
            val txKey = recurringMerchantKey(tx)
            val candidates = keptByAmount[tx.amountCents]
            val isDup = candidates != null && candidates.any { (prev, prevKey) ->
                val daysApart = abs(java.time.temporal.ChronoUnit.DAYS.between(prev.postedDate, tx.postedDate))
                if (daysApart > 4L) return@any false
                val sameAccount = prev.accountId == tx.accountId
                val involvesFileImport = prev.importBatchId != null || tx.importBatchId != null
                if (!sameAccount && !involvesFileImport) return@any false
                (txKey.isNotEmpty() && prevKey.isNotEmpty() && keysRepresentSameMerchant(prevKey, txKey)) ||
                    merchantsShareDistinctiveToken("${prev.merchant} ${prev.rawDescription}", "${tx.merchant} ${tx.rawDescription}")
            }
            if (isDup) {
                duplicateIds += tx.id
            } else {
                keptByAmount.getOrPut(tx.amountCents) { mutableListOf() }.add(tx to txKey)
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
        // Precompute tokens, medians, accounts, and categories once per group/cluster so unlock stays fast.
        data class MerchantCluster(
            val rootKey: String,
            val keys: MutableSet<String>,
            val tokens: MutableSet<String>,
            val accountIds: MutableSet<String>,
            val txs: MutableList<Transaction>,
            var medianAmount: Long,
            var primaryCat: String?,
            var medianDay: Int,
            var hasLinked: Boolean,
            var isImportOnly: Boolean,
        )

        val rawGroups = expenses
            .groupBy { recurringMerchantKey(it) }
            .filterKeys { it.isNotEmpty() }
            .entries
            .sortedBy { it.key.length }

        val clusters = mutableListOf<MerchantCluster>()
        for ((key, txs) in rawGroups) {
            val groupAccounts = txs.mapTo(HashSet()) { it.accountId }
            val groupAmounts = txs.map { abs(it.amountCents) }.sorted()
            val groupMedian = groupAmounts[groupAmounts.size / 2]

            val groupIsImportOnly = txs.all { it.externalId == null && it.importBatchId != null }
            val groupHasLinked = txs.any { it.externalId != null }
            val groupPrimaryCat = txs.groupingBy { it.categoryId }.eachCount().maxByOrNull { it.value }?.key
            val groupMedianDay = txs.map { it.postedDate.dayOfMonth }.sorted()[txs.size / 2]
            val groupTokens = distinctiveTokensOf(
                txs.take(2).joinToString(" ") { "${it.merchant} ${it.rawDescription}" },
            )

            val match = clusters.firstOrNull { cluster ->
                val clusterMedian = cluster.medianAmount
                val amtDiff = abs(groupMedian - clusterMedian)
                val exactAmount = clusterMedian > 0L && amtDiff <= 5L
                val similarAmount = clusterMedian > 0L &&
                    (amtDiff <= 300L || amtDiff.toDouble() / clusterMedian <= 0.20)
                val sharesAccount = groupAccounts.any { it in cluster.accountIds }

                // Fast path: distinctive token overlap + exact amount (O(1) HashSet check)
                if (exactAmount && groupTokens.isNotEmpty() && groupTokens.any { it in cluster.tokens }) {
                    return@firstOrNull true
                }
                // Key alias match (only evaluate if account or amount is compatible)
                if ((sharesAccount || similarAmount) && cluster.keys.any { existingKey -> keysRepresentSameMerchant(existingKey, key) }) {
                    return@firstOrNull true
                }
                // Fallback: merge a purely document-imported recurring charge into an account-linked one
                // when they have the exact same amount, same category, and same billing day-of-month (±4 days).
                if (!exactAmount) return@firstOrNull false
                val isImportedVsLinkedPair = (groupIsImportOnly && cluster.hasLinked) || (cluster.isImportOnly && groupHasLinked)
                if (!isImportedVsLinkedPair) return@firstOrNull false
                val sameCategory = groupPrimaryCat != null && groupPrimaryCat == cluster.primaryCat
                if (!sameCategory) return@firstOrNull false
                val dayDiff = abs(groupMedianDay - cluster.medianDay)
                dayDiff <= 4 || dayDiff >= 26
            }

            if (match != null) {
                match.keys.add(key)
                match.tokens.addAll(groupTokens)
                match.accountIds.addAll(groupAccounts)
                match.txs.addAll(txs)
                val mergedAmounts = match.txs.map { abs(it.amountCents) }.sorted()
                match.medianAmount = mergedAmounts[mergedAmounts.size / 2]
                match.hasLinked = match.hasLinked || groupHasLinked
                match.isImportOnly = match.isImportOnly && groupIsImportOnly
            } else {
                clusters += MerchantCluster(
                    rootKey = key,
                    keys = mutableSetOf(key),
                    tokens = groupTokens.toMutableSet(),
                    accountIds = groupAccounts,
                    txs = txs.toMutableList(),
                    medianAmount = groupMedian,
                    primaryCat = groupPrimaryCat,
                    medianDay = groupMedianDay,
                    hasLinked = groupHasLinked,
                    isImportOnly = groupIsImportOnly,
                )
            }
        }

        for (cluster in clusters) {
            val key = cluster.rootKey
            if (cluster.keys.any { it in ignoredMerchantKeys }) continue
            // Within an already-matched cluster, also collapse any remaining imported duplicates
            // that land within ±4 days of a linked (SimpleFIN) transaction with the same amount
            // (e.g. "Verizon Wireless" vs "VZWRLSS*My Vz Wb").
            val dedupedBase = dedupeOverlappingTransactions(cluster.txs)
            val clusterOrdered = dedupedBase.sortedWith(
                compareByDescending<Transaction> { it.externalId != null }
                    .thenBy { it.postedDate }
                    .thenBy { it.id },
            )
            val clusterKept = mutableListOf<Transaction>()
            for (tx in clusterOrdered) {
                val isClusterDup = clusterKept.any { prev ->
                    val sameAmt = abs(prev.amountCents - tx.amountCents) <= 5L
                    val daysApart = abs(java.time.temporal.ChronoUnit.DAYS.between(prev.postedDate, tx.postedDate))
                    val involvesImport = prev.importBatchId != null || tx.importBatchId != null
                    sameAmt && daysApart <= 4L && involvesImport
                }
                if (!isClusterDup) clusterKept += tx
            }
            val sorted = clusterKept.sortedWith(compareBy<Transaction> { it.postedDate }.thenBy { it.id })
            if (sorted.isEmpty()) continue
            val latestLinked = sorted.lastOrNull { it.externalId != null }
            val latestOverall = sorted.last()
            val latest = if (latestLinked != null &&
                java.time.temporal.ChronoUnit.DAYS.between(latestLinked.postedDate, latestOverall.postedDate) <= 35L
            ) {
                latestLinked
            } else {
                latestOverall
            }
            val latestAmt = abs(latest.amountCents)
            val prevAmt = if (sorted.size >= 2) abs(sorted[sorted.size - 2].amountCents) else null
            val catName = catMap[latest.categoryId]?.name ?: "Uncategorized"
            val catNameLower = catName.lowercase()
            val acctLabel = accountMap[latest.accountId]?.shortAccountLabel
            val descLower = "${latest.merchant} ${latest.rawDescription}".lowercase()
            val recurringFriendlyKeywords = listOf(
                "daycare",
                "childcare",
                "child care",
                "preschool",
                "pre-school",
                "tuition",
                "harps mill",
                "creative school",
                "montessori",
                "kindercare",
                "goddard",
                "primrose",
                "bright horizons",
                "learning center",
                "academy",
                "afterschool",
                "after school",
                "ymca",
            )
            val isRecurringFriendly = latest.categoryId in recurringFriendlyCats ||
                latest.isRecurring ||
                recurringFriendlyKeywords.any { kw -> descLower.contains(kw) || catNameLower.contains(kw) } ||
                catNameLower.contains("loan") ||
                catNameLower.contains("mortgage") ||
                catNameLower.contains("school")
            val daysSinceLatest = java.time.temporal.ChronoUnit.DAYS.between(latest.postedDate, latestDatasetDate)

            var detectedCadence: RecurringCadence? = null
            var weeklyOrBiweeklyAnnualCents: Long? = null
            var weeklyOrBiweeklyNextDate: LocalDate? = null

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
                    val withinTightBandCount = amounts.count { amt ->
                        medianAmt > 0L && (abs(amt - medianAmt) <= 200L || abs(amt - medianAmt).toDouble() / medianAmt <= 0.15)
                    }
                    // Allow up to 25% of charges to deviate (e.g. annual daycare registration fee or tuition hike)
                    val tightAmountConsistent = withinTightBandCount.toDouble() / amounts.size.toDouble() >= 0.75
                    val yearlyAmountConsistent = amounts.all { amt ->
                        medianAmt > 0L && abs(amt - medianAmt).toDouble() / medianAmt <= 0.20
                    }

                    val monthlyCoverage = distinctMonths.size.toDouble() / spanMonths.toDouble()
                    val consistentMonthlyGaps = gaps.count { it in 22L..40L }.toDouble() / gaps.size.toDouble() >= 0.75
                    val roughlyOncePerMonth = sorted.size <= distinctMonths.size + (if (isRecurringFriendly) 2 else 1)

                    val isYearly = medianGap in 330L..400L &&
                        roughlyOncePerMonth &&
                        daysSinceLatest <= 410L &&
                        (isRecurringFriendly || yearlyAmountConsistent)

                    val isConsistentMonthly = !isYearly &&
                        daysSinceLatest <= 65L &&
                        roughlyOncePerMonth &&
                        medianGap in 25L..36L &&
                        consistentMonthlyGaps &&
                        monthlyCoverage >= (if (isRecurringFriendly) 0.70 else 0.80) &&
                        (
                            (distinctMonths.size >= 3 && (isRecurringFriendly || tightAmountConsistent)) ||
                                (isRecurringFriendly && distinctMonths.size == 2 && spanMonths == 2 && daysSinceLatest <= 45L)
                            )

                    val isWeekly = !isYearly && !isConsistentMonthly &&
                        sorted.size >= 4 &&
                        daysSinceLatest <= 28L &&
                        medianGap in 5L..9L &&
                        gaps.count { it in 5L..10L }.toDouble() / gaps.size.toDouble() >= 0.70 &&
                        (isRecurringFriendly || tightAmountConsistent)

                    val isBiweekly = !isYearly && !isConsistentMonthly && !isWeekly &&
                        sorted.size >= 3 &&
                        daysSinceLatest <= 35L &&
                        medianGap in 11L..17L &&
                        gaps.count { it in 11L..18L }.toDouble() / gaps.size.toDouble() >= 0.70 &&
                        (isRecurringFriendly || tightAmountConsistent)

                    when {
                        isYearly -> detectedCadence = RecurringCadence.YEARLY
                        isConsistentMonthly -> detectedCadence = RecurringCadence.MONTHLY
                        isWeekly -> {
                            detectedCadence = RecurringCadence.MONTHLY
                            weeklyOrBiweeklyAnnualCents = latestAmt * 52L
                            weeklyOrBiweeklyNextDate = latest.postedDate.plusWeeks(1)
                        }
                        isBiweekly -> {
                            detectedCadence = RecurringCadence.MONTHLY
                            weeklyOrBiweeklyAnnualCents = latestAmt * 26L
                            weeklyOrBiweeklyNextDate = latest.postedDate.plusWeeks(2)
                        }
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
                val nextDate = weeklyOrBiweeklyNextDate ?: when (detectedCadence) {
                    RecurringCadence.MONTHLY -> latest.postedDate.plusMonths(1)
                    RecurringCadence.YEARLY -> latest.postedDate.plusYears(1)
                }
                val annualCents = weeklyOrBiweeklyAnnualCents ?: when (detectedCadence) {
                    RecurringCadence.MONTHLY -> latestAmt * 12L
                    RecurringCadence.YEARLY -> latestAmt
                }
                val displayAmt = if (weeklyOrBiweeklyAnnualCents != null) annualCents / 12L else latestAmt
                val item = RecurringCharge(
                    id = "rec_${detectedCadence.name.lowercase()}_$key",
                    merchant = TransactionFingerprint.cleanMerchant(latest.merchant),
                    categoryName = catName,
                    accountLabel = acctLabel,
                    cadence = detectedCadence,
                    latestAmountCents = displayAmt,
                    previousAmountCents = if (weeklyOrBiweeklyAnnualCents != null) null else prevAmt,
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
            val refunds = monthTxs.filter { isExpenseRefund(it, catMap) }.sumOf { it.amountCents }
            val income = monthTxs.filter { it.amountCents > 0L && !isExpenseRefund(it, catMap) }.sumOf { it.amountCents }
            val expense = (monthTxs.filter { it.amountCents < 0L }.sumOf { abs(it.amountCents) } - refunds).coerceAtLeast(0L)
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
                    !isExpenseRefund(tx, catMap) &&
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
                combined.contains("403b") ||
                combined.contains("457") ||
                combined.contains("adp") ||
                combined.contains("alight") ||
                combined.contains("empower") ||
                combined.contains("voya") ||
                combined.contains("principal") ||
                combined.contains("savings plan") ||
                combined.contains("defined contrib") ||
                combined.contains("retirement")
        }

        val yearTxs = dedupeOverlappingTransactions(
            transactions.filter { it.postedDate.year == year },
        )

        val matchKeywords = listOf(
            "match",
            "employer",
            "emplr",
            "company contrib",
            "co contrib",
            "co match",
            "comp match",
            "corp match",
            "safe harbor",
            "sh match",
            "qaca",
            "profit sharing",
            "non-elective",
            "nonelective",
            "discretionary",
            "firm contrib",
            "firm match",
        )
        val erWordRegex = Regex("\\ber\\s+(?:match|contrib|basic|safe|401)|\\b401\\(?k\\)?\\s+er\\b")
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
            "adp rs",
            "regular contrib",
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
            val explicit401kOutside = !inRetirementAcct &&
                (text.contains("401k") || text.contains("401(k)") || text.contains("adp rs") || text.contains("employer match") || text.contains("safe harbor")) &&
                !text.contains("withdrawal") && !text.contains("distribution") && !text.contains("loan")

            if (inRetirementAcct || explicit401kOutside) {
                val hasMatchKw = matchKeywords.any { kw -> text.contains(kw) } || erWordRegex.containsMatchIn(text)
                val hasEmpKw = employee401kKeywords.any { kw -> text.contains(kw) }
                val isHardNoise = listOf("dividend", "interest", "fee", "rebalance", "exchange", "gain", "loss", "distribution", "withdrawal", "loan", "reinvest")
                    .any { kw -> text.contains(kw) }
                val isGenericTransferNoise = text.contains("transfer") && !hasMatchKw && !hasEmpKw
                val isNoise = (isHardNoise && !hasMatchKw && !text.contains("contribution") && !text.contains("deferral")) || isGenericTransferNoise
                if (isNoise) continue

                when {
                    hasMatchKw -> employerMatchItems += tx
                    hasEmpKw || (inRetirementAcct && tx.amountCents > 0L) -> employee401kItems += tx
                }
            } else {
                val isInvestmentAcct = acct?.type?.isInvestment == true
                if (!isInvestmentAcct &&
                    !tx.isTransfer &&
                    tx.amountCents > 0L &&
                    !isExpenseRefund(tx, catMap) &&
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
        includePostStubProjection: Boolean = true,
    ): ProjectedAdpBreakdown {
        val stubDate = runCatching { LocalDate.parse(adpStub.payDateIso) }.getOrNull()
        val payrollKeywords = listOf(
            "payroll",
            "direct dep",
            "dir dep",
            "salary",
            "adp",
            "gusto",
            "workday",
            "paycheck",
            "bonus",
            "wages",
            "employer",
            "pay ",
        )
        val nonPayrollNoise = listOf(
            "interest",
            "dividend",
            "refund",
            "return",
            "rebate",
            "cashback",
            "cash back",
            "zelle",
            "venmo",
            "paypal",
            "reimb",
            "tax ref",
            "irs treas",
        )
        // Identify recurring payroll merchant keys from the year's deposits (>= 2 deposits >= $500)
        val recurringPayrollKeys = cashIncomeItems
            .filter { it.postedDate.year == adpStub.year && it.amountCents >= 50_000L }
            .groupBy { recurringMerchantKey(it) }
            .filter { (key, list) -> key.isNotEmpty() && list.size >= 2 }
            .keys

        // Use a 4-day grace buffer after stubDate so the paycheck already inside the paystub's YTD
        // (even if the bank posts it 1-3 days late) is never double-counted.
        val cutoffDate = stubDate?.plusDays(4)
        val postStubDeposits = if (includePostStubProjection && cutoffDate != null && adpStub.grossYtdCents > 0L) {
            cashIncomeItems.filter { tx ->
                if (tx.postedDate.year != adpStub.year) return@filter false
                if (!tx.postedDate.isAfter(cutoffDate)) return@filter false
                if (tx.amountCents < 50_000L) return@filter false
                val text = "${tx.merchant} ${tx.rawDescription}".lowercase()
                if (nonPayrollNoise.any { kw -> text.contains(kw) }) return@filter false
                val mKey = recurringMerchantKey(tx)
                mKey in recurringPayrollKeys || payrollKeywords.any { kw -> text.contains(kw) }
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

    private val incomePayrollKeywords = listOf(
        "payroll",
        "direct dep",
        "dir dep",
        "salary",
        "adp",
        "gusto",
        "workday",
        "paycheck",
        "bonus",
        "wages",
        "employer",
        "pay ",
    )

    private val incomeNonPayrollNoise = listOf(
        "interest",
        "dividend",
        "refund",
        "return",
        "rebate",
        "cashback",
        "cash back",
        "zelle",
        "venmo",
        "paypal",
        "reimb",
        "tax ref",
        "irs treas",
    )

    /**
     * When a year (such as the current YTD year) has checking payroll deposits but no ADP paystub
     * or W-2 uploaded for that year yet, estimates YTD Gross, Taxes, Benefits, 401(k), and Employer Match
     * using the most recent prior year's ADP paystub or primary W-2 ratios.
     */
    fun estimateAdpBreakdownFromPriorYear(
        year: Int,
        cashIncomeItems: List<Transaction>,
        adpPaystubsByYear: Map<Int, com.pocketvault.app.data.importer.AdpPaystubSummary>,
        taxFormsByYear: Map<Int, List<com.pocketvault.app.data.importer.TaxFormSummary>>,
    ): ProjectedAdpBreakdown? {
        val yearCash = cashIncomeItems.filter { it.postedDate.year == year }
        if (yearCash.isEmpty()) return null

        val recurringPayrollKeys = yearCash
            .filter { it.amountCents >= 50_000L }
            .groupBy { recurringMerchantKey(it) }
            .filter { (key, list) -> key.isNotEmpty() && list.size >= 2 }
            .keys

        var payrollDeposits = yearCash.filter { tx ->
            if (tx.amountCents < 50_000L) return@filter false
            val text = "${tx.merchant} ${tx.rawDescription}".lowercase()
            if (incomeNonPayrollNoise.any { kw -> text.contains(kw) }) return@filter false
            val mKey = recurringMerchantKey(tx)
            mKey in recurringPayrollKeys || incomePayrollKeywords.any { kw -> text.contains(kw) }
        }
        if (payrollDeposits.isEmpty()) {
            // Early in the year there may only be 1 paycheck so far without explicit payroll keywords
            payrollDeposits = yearCash.filter { tx ->
                if (tx.amountCents < 100_000L) return@filter false
                val text = "${tx.merchant} ${tx.rawDescription}".lowercase()
                incomeNonPayrollNoise.none { kw -> text.contains(kw) }
            }
        }
        val payrollNetSum = payrollDeposits.sumOf { it.amountCents }
        if (payrollNetSum <= 0L) return null

        // Priority 1: Most recent prior-year ADP paystub with Gross YTD
        val priorStub = adpPaystubsByYear
            .filter { (yr, stub) -> yr < year && stub.grossYtdCents > 0L }
            .maxByOrNull { it.key }
            ?.value

        if (priorStub != null) {
            val impliedNet = priorStub.netPayYtdCents.takeIf { it > 0L }
                ?: (priorStub.grossYtdCents - priorStub.taxesYtdCents - priorStub.benefitsYtdCents - priorStub.retirementYtdCents)
                    .coerceAtLeast(1L)
            val grossPerNet = (priorStub.grossYtdCents.toDouble() / impliedNet.toDouble()).coerceIn(1.0, 2.5)
            val taxRate = priorStub.taxesYtdCents.toDouble() / priorStub.grossYtdCents.toDouble()
            val benefitsRate = priorStub.benefitsYtdCents.toDouble() / priorStub.grossYtdCents.toDouble()
            val retirementRate = priorStub.retirementYtdCents.toDouble() / priorStub.grossYtdCents.toDouble()
            val matchRate = priorStub.employerMatchYtdCents.toDouble() / priorStub.grossYtdCents.toDouble()

            val estGross = (payrollNetSum * grossPerNet).toLong()
            return ProjectedAdpBreakdown(
                grossCents = estGross,
                taxesCents = (estGross * taxRate).toLong(),
                benefitsCents = (estGross * benefitsRate).toLong(),
                retirementCents = (estGross * retirementRate).toLong(),
                employerMatchCents = (estGross * matchRate).toLong(),
                isEstimatedFromPriorYear = true,
                estimatedSourceLabel = "${priorStub.year} ADP paystub",
            )
        }

        // Priority 2: Most recent prior-year primary W-2 / 1099
        val priorTaxEntry = taxFormsByYear
            .filterKeys { it < year }
            .entries
            .sortedByDescending { it.key }
            .firstNotNullOfOrNull { (yr, forms) ->
                val primaryForms = forms.filterNot { isFinishProsTaxForm(it) }
                val gross = primaryForms.sumOf { it.grossWagesCents }
                if (gross > 0L) yr to primaryForms else null
            } ?: return null

        val (priorYear, priorForms) = priorTaxEntry
        val priorGross = priorForms.sumOf { it.grossWagesCents }
        val priorTaxes = priorForms.sumOf { it.totalTaxesCents }
        val prior401k = priorForms.sumOf { it.retirement401kCents }
        val priorBenefits = priorForms.sumOf { it.benefitsHsaCents }
        val impliedNet = (priorGross - priorTaxes - prior401k - priorBenefits).coerceAtLeast(1L)
        if (impliedNet >= priorGross) return null

        val grossPerNet = (priorGross.toDouble() / impliedNet.toDouble()).coerceIn(1.0, 2.5)
        val taxRate = priorTaxes.toDouble() / priorGross.toDouble()
        val benefitsRate = priorBenefits.toDouble() / priorGross.toDouble()
        val retirementRate = prior401k.toDouble() / priorGross.toDouble()

        val estGross = (payrollNetSum * grossPerNet).toLong()
        return ProjectedAdpBreakdown(
            grossCents = estGross,
            taxesCents = (estGross * taxRate).toLong(),
            benefitsCents = (estGross * benefitsRate).toLong(),
            retirementCents = (estGross * retirementRate).toLong(),
            employerMatchCents = 0L,
            isEstimatedFromPriorYear = true,
            estimatedSourceLabel = "$priorYear W-2",
        )
    }

    /**
     * Identifies which income-source group key represents the primary payroll employer
     * (excluding Finish Pros and non-payroll income like interest, dividends, or P2P transfers).
     */
    fun identifyPrimaryEmployerSourceKey(
        groups: List<Triple<String, String, List<Transaction>>>, // (key, displayName, txs)
        taxFormsByYear: Map<Int, List<com.pocketvault.app.data.importer.TaxFormSummary>>,
    ): String? {
        val candidates = groups.filter { (key, displayName, _) ->
            val combined = "$displayName $key".lowercase(java.util.Locale.US)
            val isFp = combined.contains("finish pros") || combined.contains("finishpro")
            val isNoise = incomeNonPayrollNoise.any { kw -> combined.contains(kw) }
            !isFp && !isNoise
        }
        if (candidates.isEmpty()) return null

        val primaryPayerTokens = taxFormsByYear.values
            .flatten()
            .filterNot { isFinishProsTaxForm(it) }
            .map { it.payerName.lowercase(java.util.Locale.US).replace(Regex("[^a-z0-9]"), "") }
            .filter { it.length >= 4 }

        // 1. Match imported primary W-2 payer name
        candidates.firstOrNull { (key, displayName, _) ->
            val compact = "$displayName $key".lowercase(java.util.Locale.US).replace(Regex("[^a-z0-9]"), "")
            primaryPayerTokens.any { token ->
                val prefix = token.take(8)
                compact.contains(prefix) || token.contains(key.take(8))
            }
        }?.let { return it.first }

        // 2. Match explicit payroll keywords
        candidates
            .filter { (key, displayName, txs) ->
                val sampleText = (listOf(displayName, key) + txs.take(3).map { "${it.merchant} ${it.rawDescription}" })
                    .joinToString(" ")
                    .lowercase(java.util.Locale.US)
                incomePayrollKeywords.any { kw -> sampleText.contains(kw) }
            }
            .maxByOrNull { (_, _, txs) -> txs.sumOf { it.amountCents } }
            ?.let { return it.first }

        // 3. Fallback: largest recurring source with >= 2 deposits >= $500
        return candidates
            .filter { (_, _, txs) -> txs.count { it.amountCents >= 50_000L } >= 2 }
            .maxByOrNull { (_, _, txs) -> txs.sumOf { it.amountCents } }
            ?.first
    }

    /**
     * Resolves the actual Gross total (including taxes, 401(k), and benefits) for a given
     * Income by Source group and calendar year, falling back to checking direct deposits when
     * no paystub, W-2, or 401(k) data applies to that source.
     */
    fun resolveIncomeSourceYearTotal(
        year: Int,
        directDepositCents: Long,
        isPrimaryEmployer: Boolean,
        isFinishPros: Boolean,
        yearSummary: TotalCompensationSummary,
        adpPaystubsByYear: Map<Int, com.pocketvault.app.data.importer.AdpPaystubSummary>,
        taxFormsByYear: Map<Int, List<com.pocketvault.app.data.importer.TaxFormSummary>>,
    ): IncomeSourceYearTotal {
        val (primaryTaxFormsAll, fpFormsAll) = partitionTaxFormsByEarner(
            yearTaxForms = taxFormsByYear[year].orEmpty(),
            hasFinishProsActivity = yearSummary.finishProsTrackedCents > 0L || isFinishPros,
        )
        if (isFinishPros) {
            val fpForms = fpFormsAll
            val fpGross = fpForms.sumOf { it.grossWagesCents }
            val fpTaxes = fpForms.sumOf { it.totalTaxesCents }
            if (fpGross > 0L) {
                val display = maxOf(fpGross, directDepositCents)
                return IncomeSourceYearTotal(
                    year = year,
                    directDepositCents = directDepositCents,
                    displayTotalCents = display,
                    taxesCents = fpTaxes,
                    isGrossAdjusted = display > directDepositCents,
                    sourceNote = "W-2",
                )
            }
            if (directDepositCents > 0L) {
                val estGross = kotlin.math.round(directDepositCents.toDouble() / (1.0 - FINISH_PROS_ASSUMED_TAX_RATE)).toLong()
                val estTaxes = (estGross - directDepositCents).coerceAtLeast(0L)
                return IncomeSourceYearTotal(
                    year = year,
                    directDepositCents = directDepositCents,
                    displayTotalCents = estGross,
                    taxesCents = estTaxes,
                    isGrossAdjusted = estGross > directDepositCents,
                    sourceNote = "Est. 16.76% tax",
                )
            }
            return IncomeSourceYearTotal(
                year = year,
                directDepositCents = directDepositCents,
                displayTotalCents = directDepositCents,
            )
        }

        if (!isPrimaryEmployer) {
            return IncomeSourceYearTotal(
                year = year,
                directDepositCents = directDepositCents,
                displayTotalCents = directDepositCents,
            )
        }

        val primaryTaxForms = primaryTaxFormsAll
        val primaryTaxGross = primaryTaxForms.sumOf { it.grossWagesCents }
        if (primaryTaxForms.isNotEmpty() && primaryTaxGross > 0L) {
            val display = maxOf(primaryTaxGross, directDepositCents)
            return IncomeSourceYearTotal(
                year = year,
                directDepositCents = directDepositCents,
                displayTotalCents = display,
                taxesCents = primaryTaxForms.sumOf { it.totalTaxesCents },
                retirement401kCents = primaryTaxForms.sumOf { it.retirement401kCents },
                benefitsCents = primaryTaxForms.sumOf { it.benefitsHsaCents },
                isGrossAdjusted = display > directDepositCents,
                sourceNote = "W-2",
            )
        }

        val adpStub = adpPaystubsByYear[year]
        val projectedAdp = if (adpStub != null && adpStub.grossYtdCents > 0L) {
            projectAdpBreakdownWithPostStubDeposits(
                adpStub = adpStub,
                cashIncomeItems = yearSummary.cashIncomeItems,
                includePostStubProjection = true,
            )
        } else {
            estimateAdpBreakdownFromPriorYear(
                year = year,
                cashIncomeItems = yearSummary.cashIncomeItems,
                adpPaystubsByYear = adpPaystubsByYear,
                taxFormsByYear = taxFormsByYear,
            )
        }

        if (projectedAdp != null && projectedAdp.grossCents > 0L) {
            val emp401k = maxOf(projectedAdp.retirementCents, yearSummary.employee401kCents)
            val display = maxOf(projectedAdp.grossCents, directDepositCents)
            val note = if (projectedAdp.isEstimatedFromPriorYear) {
                "Est. from ${projectedAdp.estimatedSourceLabel}"
            } else {
                "ADP Paystub"
            }
            return IncomeSourceYearTotal(
                year = year,
                directDepositCents = directDepositCents,
                displayTotalCents = display,
                taxesCents = projectedAdp.taxesCents,
                retirement401kCents = emp401k,
                benefitsCents = projectedAdp.benefitsCents,
                isGrossAdjusted = display > directDepositCents,
                sourceNote = note,
            )
        }

        if (yearSummary.employee401kCents > 0L) {
            return IncomeSourceYearTotal(
                year = year,
                directDepositCents = directDepositCents,
                displayTotalCents = directDepositCents + yearSummary.employee401kCents,
                retirement401kCents = yearSummary.employee401kCents,
                isGrossAdjusted = true,
                sourceNote = "Incl. 401(k)",
            )
        }

        return IncomeSourceYearTotal(
            year = year,
            directDepositCents = directDepositCents,
            displayTotalCents = directDepositCents,
        )
    }

    /**
     * Resolves full YTD Employer Match. Uses ADP paystub (scaled for post-stub deposits) when available;
     * if only partial 401(k) transaction history (e.g. 90-day SimpleFIN window) is present, scales
     * using the observed match-to-401(k) ratio or pay-period coverage so YTD match isn't understated.
     */
    fun resolveEffectiveEmployerMatch(
        summary: TotalCompensationSummary,
        projectedAdp: ProjectedAdpBreakdown?,
        effective401kCents: Long,
    ): EmployerMatchEstimate {
        val adpMatch = projectedAdp?.employerMatchCents ?: 0L
        if (adpMatch > 0L) {
            return EmployerMatchEstimate(totalMatchCents = adpMatch)
        }
        if (summary.employerMatchCents <= 0L) {
            return EmployerMatchEstimate(totalMatchCents = 0L)
        }
        // If full-year 401(k) deferrals (from ADP/W-2) exceed the partial window of 401(k) transactions,
        // scale Employer Match proportionally using the exact observed match/employee ratio.
        if (summary.employee401kCents > 0L && effective401kCents > (summary.employee401kCents * 1.15).toLong()) {
            val matchRatio = (summary.employerMatchCents.toDouble() / summary.employee401kCents.toDouble()).coerceIn(0.0, 2.0)
            val projected = (effective401kCents * matchRatio).toLong()
            if (projected > summary.employerMatchCents) {
                return EmployerMatchEstimate(
                    totalMatchCents = projected,
                    isProjectedFromPartialHistory = true,
                    note = "Projected full YTD from ${summary.employerMatchItems.size} tracked match entries (${(matchRatio * 100.0).roundToInt()}% of 401(k) deferrals).",
                )
            }
        }
        // Fallback: if match transactions only start well into the year (e.g. 90-day SimpleFIN cap)
        // while full-year payroll deposits exist, scale by payroll count ratio.
        val earliestMatchDate = summary.employerMatchItems.minOfOrNull { it.postedDate }
        val marchCutoff = LocalDate.of(summary.year, 3, 15)
        if (earliestMatchDate != null && earliestMatchDate.isAfter(marchCutoff)) {
            val payrolls = summary.cashIncomeItems.filter { it.amountCents >= 20_000L }
            val coveredPayrolls = payrolls.count { !it.postedDate.isBefore(earliestMatchDate.minusDays(5)) }
            if (coveredPayrolls in 1 until payrolls.size) {
                val scale = (payrolls.size.toDouble() / coveredPayrolls.toDouble()).coerceIn(1.0, 6.0)
                val projected = (summary.employerMatchCents * scale).toLong()
                return EmployerMatchEstimate(
                    totalMatchCents = projected,
                    isProjectedFromPartialHistory = true,
                    note = "Projected full YTD from ${summary.employerMatchItems.size} tracked match entries across $coveredPayrolls of ${payrolls.size} pay periods.",
                )
            }
        }
        return EmployerMatchEstimate(totalMatchCents = summary.employerMatchCents)
    }

    const val FINISH_PROS_ASSUMED_TAX_RATE = 0.1676

    fun isFinishProsTaxForm(form: com.pocketvault.app.data.importer.TaxFormSummary): Boolean {
        if (form.isFinishPros != null) return form.isFinishPros
        val combined = "${form.payerName} ${form.fileName} ${form.id}".lowercase(java.util.Locale.US)
        val compact = combined.replace(Regex("[^a-z0-9]"), "")
        return combined.contains("finish pros") ||
            combined.contains("finishpro") ||
            compact.contains("finishpro")
    }

    /**
     * Partitions a year's imported tax forms into (primaryForms, finishProsForms).
     * Respects explicit `isFinishPros` flags and payer/filename matching first.
     * If 2+ W-2s exist for a year, Finish Pros deposits/override exist, and none matched "Finish Pros"
     * by legal payer name, automatically assigns the non-401(k)/non-benefits (or smaller) W-2
     * to Finish Pros so both W-2s are never lumped into Primary AND double-counted with Finish Pros deposits.
     */
    fun partitionTaxFormsByEarner(
        yearTaxForms: List<com.pocketvault.app.data.importer.TaxFormSummary>,
        hasFinishProsActivity: Boolean = false,
    ): Pair<List<com.pocketvault.app.data.importer.TaxFormSummary>, List<com.pocketvault.app.data.importer.TaxFormSummary>> {
        val explicitOrNamedFp = yearTaxForms.filter { isFinishProsTaxForm(it) }
        val remaining = yearTaxForms.filterNot { isFinishProsTaxForm(it) }
        if (explicitOrNamedFp.isNotEmpty() || !hasFinishProsActivity) {
            return remaining to explicitOrNamedFp
        }
        val autoDetectableW2s = remaining.filter {
            it.isFinishPros == null && it.formType.equals("W-2", ignoreCase = true) && it.grossWagesCents > 0L
        }
        if (autoDetectableW2s.size < 2) {
            return remaining to explicitOrNamedFp
        }
        // Finish Pros has no 401(k) and no benefits; prefer a W-2 with 0 401(k) & 0 benefits, else the smaller W-2
        val inferredFp = autoDetectableW2s
            .filter { it.retirement401kCents == 0L && it.benefitsHsaCents == 0L }
            .minByOrNull { it.grossWagesCents }
            ?: autoDetectableW2s.minByOrNull { it.grossWagesCents }
            ?: return remaining to explicitOrNamedFp
        return remaining.filterNot { it.id == inferredFp.id } to listOf(inferredFp)
    }

    /**
     * Resolves annual Primary, Finish Pros, and Combined Household Total Compensation.
     * Imported W-2 / 1099 forms always take top priority for their respective earner (Primary vs Finish Pros)
     * so W-2 gross wages are listed directly as total compensation for that tax year without double-counting.
     */
    fun resolveAnnualCompensation(
        summary: TotalCompensationSummary,
        projectedAdp: ProjectedAdpBreakdown?,
        yearTaxForms: List<com.pocketvault.app.data.importer.TaxFormSummary>,
        finishProsManualOverrideCents: Long = 0L,
    ): AnnualCompensationResolution {
        val hasFpActivity = summary.finishProsTrackedCents > 0L || finishProsManualOverrideCents > 0L
        val (primaryTaxForms, finishProsTaxForms) = partitionTaxFormsByEarner(yearTaxForms, hasFpActivity)

        val primaryTaxGross = primaryTaxForms.sumOf { it.grossWagesCents }
        val primaryTax401k = primaryTaxForms.sumOf { it.retirement401kCents }
        val hasPrimaryTax = primaryTaxForms.isNotEmpty() && primaryTaxGross > 0L

        val finishProsTaxGross = finishProsTaxForms.sumOf { it.grossWagesCents }
        val finishProsTaxWithheld = finishProsTaxForms.sumOf { it.totalTaxesCents }
        val hasFinishProsTax = finishProsTaxForms.isNotEmpty() && finishProsTaxGross > 0L

        val effective401kCents = when {
            hasPrimaryTax && primaryTax401k > 0L -> primaryTax401k
            projectedAdp != null && projectedAdp.retirementCents > 0L -> projectedAdp.retirementCents
            else -> summary.employee401kCents
        }
        val matchEstimate = resolveEffectiveEmployerMatch(
            summary = summary,
            projectedAdp = projectedAdp,
            effective401kCents = effective401kCents,
        )
        val effectiveMatchCents = matchEstimate.totalMatchCents

        val primaryGrossOrCashCents = when {
            hasPrimaryTax -> primaryTaxGross
            projectedAdp != null && projectedAdp.grossCents > 0L -> projectedAdp.grossCents
            else -> summary.cashIncomeCents
        }

        // Once a W-2 / 1099 is imported for the year, use its exact reported gross wages as total compensation.
        val primaryTotalCompCents = when {
            hasPrimaryTax -> primaryTaxGross
            projectedAdp != null && projectedAdp.grossCents > 0L -> projectedAdp.grossCents + effectiveMatchCents
            else -> summary.cashIncomeCents + effective401kCents + effectiveMatchCents
        }

        val primaryTaxesCents = when {
            hasPrimaryTax -> primaryTaxForms.sumOf { it.totalTaxesCents }
            projectedAdp != null && projectedAdp.grossCents > 0L -> projectedAdp.taxesCents
            else -> 0L
        }
        val primaryBenefitsCents = when {
            hasPrimaryTax -> primaryTaxForms.sumOf { it.benefitsHsaCents }
            projectedAdp != null && projectedAdp.grossCents > 0L -> projectedAdp.benefitsCents
            else -> 0L
        }
        // Net income after taxes & benefits (keeps employee 401(k) contributions inside Net Income)
        val primaryNetAfterTaxesCents = (primaryGrossOrCashCents - primaryTaxesCents - primaryBenefitsCents)
            .coerceAtLeast(0L)

        val finishProsAnnualCompCents = when {
            hasFinishProsTax -> finishProsTaxGross
            finishProsManualOverrideCents > 0L -> finishProsManualOverrideCents
            else -> 0L
        }

        val effectiveFinishProsTaxesCents = when {
            hasFinishProsTax -> finishProsTaxWithheld
            finishProsAnnualCompCents > 0L -> kotlin.math.round(finishProsAnnualCompCents * FINISH_PROS_ASSUMED_TAX_RATE).toLong()
            else -> 0L
        }

        val finishProsForHousehold = when {
            finishProsAnnualCompCents > 0L -> finishProsAnnualCompCents
            else -> summary.finishProsTrackedCents
        }
        val finishProsNetAfterTaxesCents = (finishProsForHousehold - effectiveFinishProsTaxesCents)
            .coerceAtLeast(0L)

        return AnnualCompensationResolution(
            primaryTaxForms = primaryTaxForms,
            finishProsTaxForms = finishProsTaxForms,
            hasPrimaryTaxForms = hasPrimaryTax,
            hasFinishProsTaxForms = hasFinishProsTax,
            primaryGrossOrCashCents = primaryGrossOrCashCents,
            primaryTotalCompCents = primaryTotalCompCents,
            primaryTaxesCents = primaryTaxesCents,
            primaryBenefitsCents = primaryBenefitsCents,
            primaryNetAfterTaxesCents = primaryNetAfterTaxesCents,
            effective401kCents = effective401kCents,
            matchEstimate = matchEstimate,
            finishProsAnnualCompCents = finishProsAnnualCompCents,
            finishProsTaxesWithheldCents = effectiveFinishProsTaxesCents,
            finishProsNetAfterTaxesCents = finishProsNetAfterTaxesCents,
            householdTotalCompCents = primaryTotalCompCents + finishProsForHousehold,
            combinedTaxesCents = primaryTaxesCents + effectiveFinishProsTaxesCents,
            combinedBenefitsCents = primaryBenefitsCents,
            combinedNetAfterTaxesCents = primaryNetAfterTaxesCents + finishProsNetAfterTaxesCents,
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
        marketPricesBySymbol: Map<String, Map<LocalDate, Double>> = emptyMap(),
        adpPaystubsByYear: Map<Int, com.pocketvault.app.data.importer.AdpPaystubSummary> = emptyMap(),
        taxFormsByYear: Map<Int, List<com.pocketvault.app.data.importer.TaxFormSummary>> = emptyMap(),
    ): PortfolioSummary {
        val catMap = categories.associateBy { it.id }
        val investmentAccountIds = accounts
            .filter { isInvestmentOrSchwabAccount(it) }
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

        if (accounts.isEmpty()) {
            return PortfolioSummary(
                netWorthCents = 0L,
                totalAssetsCents = 0L,
                totalLiabilitiesCents = 0L,
                cashTotalCents = 0L,
                investmentTotalCents = 0L,
                debtTotalCents = 0L,
                totalCostBasisCents = totalCostBasis,
                totalGainLossCents = gainLoss,
                allocation = allocation,
                netWorthHistory = emptyList(),
            )
        }

        val accountTypeMap = accounts.associate { it.id to it.type }
        val activeAccountIds = accounts.map { it.id }.toSet()

        fun signedBalance(accountId: String, rawCents: Long): Long =
            if (accountTypeMap[accountId]?.isLiability == true) -abs(rawCents) else rawCents

        // 1. Build per-account snapshot timelines (with carry-forward on partial snapshot dates)
        val activeSnaps = snapshots.filter { it.accountId in activeAccountIds }
        val snapsByDate = activeSnaps
            .groupBy { it.snapshotDate }
            .toSortedMap()

        val earliestSnapPerAcct = activeSnaps
            .groupBy { it.accountId }
            .mapValues { (acctId, list) ->
                val first = list.minBy { it.snapshotDate }
                signedBalance(acctId, first.balanceCents)
            }

        val snapshotTotalsByDate = linkedMapOf<LocalDate, Long>()
        val anchorBalancePerAcct = accounts.associate { acct ->
            val initial = earliestSnapPerAcct[acct.id] ?: signedBalance(acct.id, acct.balanceCents)
            acct.id to initial
        }.toMutableMap()

        if (snapsByDate.isNotEmpty()) {
            val running = anchorBalancePerAcct.toMutableMap()
            for ((date, dateSnaps) in snapsByDate) {
                dateSnaps.forEach { snap ->
                    running[snap.accountId] = signedBalance(snap.accountId, snap.balanceCents)
                }
                snapshotTotalsByDate[date] = running.values.sum()
            }
        }
        snapshotTotalsByDate[referenceDate] = netWorth

        val anchorDate = snapshotTotalsByDate.keys.minOrNull() ?: referenceDate

        // 2. Filter & deduplicate non-investment, non-transfer transactions before anchorDate
        val transferKeywords = listOf(
            "payment thank you",
            "autopay",
            "card payment",
            "card pmt",
            "crcardpmt",
            "credit crd",
            "credit card",
            "mobile pymt",
            "online payment",
            "online pmt",
            "ach pmt",
            "epay",
            "e-pay",
            "payment to",
            "transfer to",
            "transfer from",
            "internal transfer",
            "online transfer",
            "external transfer",
            "wire transfer",
            "ach transfer",
            "funds transfer",
            "acct transfer",
            "account transfer",
            "xfer",
            "schwab",
            "charles schwab",
            "vanguard",
            "fidelity",
            "529",
            "collegebound",
            "brightstart",
            "capital one mobile",
            "capital one 360",
            "capital one sav",
            "360 performance",
            "360 savings",
            "chase card",
            "amex epayment",
            "citi card",
            "discover e-payment",
            "robinhood",
            "etrade",
            "e*trade",
            "betterment",
            "wealthfront",
            "merrill",
        )
        val preAnchorNonInvTxs = dedupeOverlappingTransactions(
            transactions.filter { tx ->
                !tx.isTransfer &&
                    tx.postedDate.isBefore(anchorDate) &&
                    tx.accountId !in investmentAccountIds &&
                    catMap[tx.categoryId]?.isTransfer != true
            },
        )

        // Exclude unmarked internal transfer pairs (same absolute amount, opposite sign,
        // different accounts, within ±4 days) so one-sided keyword filtering can't create fake spend/income.
        val pairedTransferIds = mutableSetOf<String>()
        val negTxs = preAnchorNonInvTxs.filter { it.amountCents < 0L }
        val posByAmount = preAnchorNonInvTxs
            .filter { it.amountCents >= 5_000L }
            .groupBy { it.amountCents }
        val usedPosIds = mutableSetOf<String>()
        for (neg in negTxs) {
            val targetAmt = abs(neg.amountCents)
            if (targetAmt < 5_000L) continue // only match transfers >= $50
            val candidates = posByAmount[targetAmt] ?: continue
            val match = candidates.firstOrNull { pos ->
                pos.id !in usedPosIds &&
                    pos.accountId != neg.accountId &&
                    abs(java.time.temporal.ChronoUnit.DAYS.between(neg.postedDate, pos.postedDate)) <= 4L
            }
            if (match != null) {
                pairedTransferIds += neg.id
                pairedTransferIds += match.id
                usedPosIds += match.id
            }
        }

        val earlierCashTxsRaw = preAnchorNonInvTxs.filter { tx ->
            if (tx.id in pairedTransferIds) return@filter false
            val text = "${tx.merchant} ${tx.rawDescription}".lowercase()
            transferKeywords.none { kw -> text.contains(kw) }
        }

        // Extrapolate missing early-2025 payroll deposits (e.g. Primary income missing Jan-Jun 2025
        // and Finish Pros income missing Jan-Aug 2025) backward from the first observed 2025 month's
        // recurring paycheck amount & cadence so early-2025 expenses don't create a false wealth drop.
        val extrapolated2025PayrollByDate = extrapolateMissingEarlier2025Payroll(earlierCashTxsRaw, catMap)

        // Guard against partial-account history inflation (e.g. a credit card CSV starting in Jan 2025
        // while checking/payroll history only starts later): walking backward through expense-only
        // months with zero recorded (or extrapolated) income adds phantom cash onto earlier months.
        val incomeLikeEarlierTxs = earlierCashTxsRaw.filter { tx ->
            tx.amountCents >= 20_000L && !isExpenseRefund(tx, catMap)
        }
        val earliestIncomeDate = (incomeLikeEarlierTxs.map { it.postedDate } + extrapolated2025PayrollByDate.keys)
            .minOrNull()
        val monthsWithIncome = (incomeLikeEarlierTxs.map { YearMonth.from(it.postedDate) } +
            extrapolated2025PayrollByDate.keys.map { YearMonth.from(it) }).toSet()

        val earlierCashTxs = earlierCashTxsRaw.filter { tx ->
            if (earliestIncomeDate != null && tx.postedDate.isBefore(earliestIncomeDate)) {
                false
            } else if (monthsWithIncome.isNotEmpty() && tx.amountCents < 0L && YearMonth.from(tx.postedDate) !in monthsWithIncome) {
                false
            } else {
                true
            }
        }

        // 3. Prepare sorted market price trees for O(log N) floor lookup across weekends/holidays
        val priceTrees: Map<String, java.util.TreeMap<LocalDate, Double>> = marketPricesBySymbol
            .mapValues { (_, dateMap) -> java.util.TreeMap(dateMap) }
        val benchmarkTree = priceTrees[com.pocketvault.app.data.sync.MarketHistoryClient.BENCHMARK_SYMBOL]

        fun priceOnOrBefore(tree: java.util.TreeMap<LocalDate, Double>?, date: LocalDate): Double? {
            if (tree == null || tree.isEmpty()) return null
            return tree.floorEntry(date)?.value ?: tree.firstEntry()?.value
        }

        // Determine earliest date to chart: start no earlier than Jan 1, 2025 so 2024 data is excluded.
        val minChartDate = LocalDate.of(2025, 1, 1)
        val earliestTxDate = (earlierCashTxs.map { it.postedDate } + extrapolated2025PayrollByDate.keys)
            .minOrNull()?.minusDays(1)
        val earliestMarketBackfill = if (earliestTxDate == null && investmentAccountIds.isNotEmpty() && benchmarkTree != null && benchmarkTree.isNotEmpty()) {
            maxOf(benchmarkTree.firstKey(), referenceDate.minusMonths(18))
        } else {
            null
        }
        val rawStartDate = listOfNotNull(anchorDate, earliestTxDate, earliestMarketBackfill).minOrNull() ?: anchorDate
        val startDate = if (anchorDate.isBefore(minChartDate)) anchorDate else maxOf(rawStartDate, minChartDate)

        // 4. Reconstruct daily Non-Investment (Cash & Debt) balance walking backward from anchorDate
        val nonInvAnchorTotal = accounts
            .filter { it.id !in investmentAccountIds }
            .sumOf { anchorBalancePerAcct[it.id] ?: signedBalance(it.id, it.balanceCents) }

        val cashFlowByDate = earlierCashTxs
            .groupBy { it.postedDate }
            .mapValues { (_, txs) -> txs.sumOf { it.amountCents } }
            .toMutableMap()
        for ((date, cents) in extrapolated2025PayrollByDate) {
            cashFlowByDate[date] = (cashFlowByDate[date] ?: 0L) + cents
        }

        val cashFloor = minOf(nonInvAnchorTotal, 0L)
        val dailyCashDebt = HashMap<LocalDate, Long>()
        if (startDate.isBefore(anchorDate)) {
            var runningCash = nonInvAnchorTotal
            var cursor = anchorDate
            dailyCashDebt[anchorDate] = runningCash
            while (cursor.isAfter(startDate)) {
                val prevDay = cursor.minusDays(1)
                val flowOnCursor = cashFlowByDate[cursor] ?: 0L
                // If cursor == anchorDate, anchor balance already reflects anchorDate's end-of-day,
                // while earlierCashTxs only has dates strictly before anchorDate.
                if (cursor.isBefore(anchorDate)) {
                    runningCash = (runningCash - flowOnCursor).coerceAtLeast(cashFloor)
                }
                dailyCashDebt[prevDay] = runningCash
                cursor = prevDay
            }
        } else {
            dailyCashDebt[anchorDate] = nonInvAnchorTotal
        }

        // 5. Estimate daily 401(k) / retirement contributions (employee + employer match) from ADP paystubs & W-2s
        //    so retirement accounts without individual holdings step down accurately as we walk backward.
        fun isRetirementAccount(acct: Account): Boolean {
            if (acct.type == com.pocketvault.app.data.model.AccountType.RETIREMENT) return true
            val combined = "${acct.name} ${acct.institution}".lowercase()
            return combined.contains("401k") ||
                combined.contains("401(k)") ||
                combined.contains("adp") ||
                combined.contains("alight") ||
                combined.contains("retirement")
        }

        val allRetirementAccounts = accounts.filter { acct ->
            acct.id in investmentAccountIds && isRetirementAccount(acct)
        }
        val totalRetirementBal = allRetirementAccounts
            .sumOf { (anchorBalancePerAcct[it.id] ?: it.balanceCents).coerceAtLeast(0L) }

        // Compute average daily retirement contribution (employee + match) per calendar year
        val dailyRetirementContribByYear = mutableMapOf<Int, Double>()
        val latestAdpStub = adpPaystubsByYear.values.maxByOrNull { it.year }
        val adpMatchToEmpRatio = if (latestAdpStub != null && latestAdpStub.retirementYtdCents > 0L) {
            (latestAdpStub.employerMatchYtdCents.toDouble() / latestAdpStub.retirementYtdCents.toDouble()).coerceIn(0.0, 1.5)
        } else {
            0.0
        }

        val coveredYears = (startDate.year..anchorDate.year).toList()
        for (yr in coveredYears) {
            val stub = adpPaystubsByYear[yr]
            val forms = taxFormsByYear[yr].orEmpty()
            val annualContribCents: Long = when {
                stub != null && (stub.retirementYtdCents > 0L || stub.employerMatchYtdCents > 0L) -> {
                    val stubDate = runCatching { LocalDate.parse(stub.payDateIso) }.getOrNull()
                    val ytdTotal = stub.retirementYtdCents + stub.employerMatchYtdCents
                    val daysElapsed = stubDate?.dayOfYear?.coerceAtLeast(14) ?: 365
                    val daysInYear = if (java.time.Year.isLeap(yr.toLong())) 366 else 365
                    // Annualize pace across the year so days before & after stubDate use the same true rate
                    ((ytdTotal.toDouble() / daysElapsed.toDouble()) * daysInYear.toDouble()).toLong()
                }
                forms.any { it.retirement401kCents > 0L } -> {
                    val emp401k = forms.sumOf { it.retirement401kCents }
                    val estMatch = (emp401k * adpMatchToEmpRatio).toLong()
                    emp401k + estMatch
                }
                else -> 0L
            }
            if (annualContribCents > 0L) {
                val daysInYear = if (java.time.Year.isLeap(yr.toLong())) 366.0 else 365.0
                dailyRetirementContribByYear[yr] = annualContribCents.toDouble() / daysInYear
            }
        }

        // 6. Reconstruct daily Investment account values before anchorDate using historical prices + 401(k) flow
        val dailyInvestments = HashMap<LocalDate, Long>()
        val holdingsByAccount = holdings.groupBy { it.accountId }
        val invAnchorTotal = accounts
            .filter { it.id in investmentAccountIds }
            .sumOf { anchorBalancePerAcct[it.id] ?: signedBalance(it.id, it.balanceCents) }
        dailyInvestments[anchorDate] = invAnchorTotal

        if (startDate.isBefore(anchorDate) && investmentAccountIds.isNotEmpty()) {
            // Initialize daily accumulators to 0
            var initCursor = anchorDate.minusDays(1)
            while (!initCursor.isBefore(startDate)) {
                dailyInvestments[initCursor] = 0L
                initCursor = initCursor.minusDays(1)
            }

            for (acct in accounts.filter { it.id in investmentAccountIds }) {
                val acctAnchorBal = anchorBalancePerAcct[acct.id] ?: signedBalance(acct.id, acct.balanceCents)
                val acctHoldings = holdingsByAccount[acct.id].orEmpty()
                val shareOfRetirement = if (acct in allRetirementAccounts && totalRetirementBal > 0L) {
                    acctAnchorBal.coerceAtLeast(0L).toDouble() / totalRetirementBal.toDouble()
                } else {
                    0.0
                }

                if (acctHoldings.isNotEmpty()) {
                    val holdingsTotal = acctHoldings.sumOf { it.marketValueCents }
                    val scaleFactor = if (holdingsTotal > acctAnchorBal && holdingsTotal > 0L) {
                        acctAnchorBal.toDouble() / holdingsTotal.toDouble()
                    } else {
                        1.0
                    }
                    val uninvestedCash = (acctAnchorBal - (holdingsTotal * scaleFactor).toLong()).coerceAtLeast(0L)

                    // Pre-resolve each holding's price tree & anchor price
                    val resolvedHoldings = acctHoldings.map { h ->
                        val isCash = com.pocketvault.app.data.sync.MarketHistoryClient.isCashOrMoneyMarket(
                            h.symbol,
                            h.name,
                            h.assetClass,
                        )
                        val tree = if (isCash) {
                            null
                        } else {
                            val normSym = com.pocketvault.app.data.sync.MarketHistoryClient.normalizeYahooSymbol(h.symbol)
                            normSym?.let { priceTrees[it] } ?: benchmarkTree
                        }
                        val anchorPrice = priceOnOrBefore(tree, anchorDate)
                        Triple((h.marketValueCents * scaleFactor), tree, anchorPrice)
                    }

                    fun holdingsPriceIndexOn(date: LocalDate): Double {
                        var v = uninvestedCash.toDouble()
                        for ((scaledAnchorVal, tree, anchorPrice) in resolvedHoldings) {
                            if (tree != null && anchorPrice != null && anchorPrice > 0.0) {
                                val p = priceOnOrBefore(tree, date) ?: anchorPrice
                                v += scaledAnchorVal * (p / anchorPrice)
                            } else {
                                v += scaledAnchorVal
                            }
                        }
                        return v
                    }

                    var runningBal = acctAnchorBal.toDouble()
                    var nextDayIndex = holdingsPriceIndexOn(anchorDate)
                    var d = anchorDate.minusDays(1)
                    while (!d.isBefore(startDate)) {
                        val nextDay = d.plusDays(1)
                        val currIndex = holdingsPriceIndexOn(d)
                        val ratio = if (nextDayIndex > 0.0) currIndex / nextDayIndex else 1.0
                        val dailyContrib = (dailyRetirementContribByYear[nextDay.year] ?: 0.0) * shareOfRetirement
                        runningBal = ((runningBal - dailyContrib) * ratio).coerceAtLeast(0.0)
                        dailyInvestments[d] = (dailyInvestments[d] ?: 0L) + runningBal.toLong()
                        nextDayIndex = currIndex
                        d = d.minusDays(1)
                    }
                } else {
                    // Investment / 401(k) / 529 account with no individual holdings:
                    // Walk backward using SPY market benchmark + proportional 401(k) contributions
                    var runningBal = acctAnchorBal.toDouble()
                    var d = anchorDate.minusDays(1)
                    while (!d.isBefore(startDate)) {
                        val nextDay = d.plusDays(1)
                        val pNext = priceOnOrBefore(benchmarkTree, nextDay)
                        val pCurr = priceOnOrBefore(benchmarkTree, d)
                        val ratio = if (pCurr != null && pNext != null && pNext > 0.0) pCurr / pNext else 1.0
                        val dailyContrib = (dailyRetirementContribByYear[nextDay.year] ?: 0.0) * shareOfRetirement
                        runningBal = ((runningBal - dailyContrib) * ratio).coerceAtLeast(0.0)
                        dailyInvestments[d] = (dailyInvestments[d] ?: 0L) + runningBal.toLong()
                        d = d.minusDays(1)
                    }
                }
            }
        }

        // 7. Assemble final daily history: reconstructed daily points before anchorDate + snapshot points on/after anchorDate
        val historyByDate = linkedMapOf<LocalDate, NetWorthPoint>()
        if (startDate.isBefore(anchorDate)) {
            var d = startDate
            while (d.isBefore(anchorDate)) {
                val cashPart = dailyCashDebt[d] ?: nonInvAnchorTotal
                val invPart = dailyInvestments[d] ?: invAnchorTotal
                historyByDate[d] = NetWorthPoint(
                    date = d,
                    netWorthCents = cashPart + invPart,
                    cashDebtCents = cashPart,
                    investmentsCents = invPart,
                )
                d = d.plusDays(1)
            }
        }
        // Fill any gaps between anchorDate and referenceDate with carry-forward from snapshots
        var snapCursor = anchorDate
        var lastSnapVal = snapshotTotalsByDate[anchorDate] ?: netWorth
        while (!snapCursor.isAfter(referenceDate)) {
            val exact = snapshotTotalsByDate[snapCursor]
            if (exact != null) {
                lastSnapVal = exact
            }
            historyByDate[snapCursor] = if (snapCursor == referenceDate) {
                NetWorthPoint(
                    date = snapCursor,
                    netWorthCents = lastSnapVal,
                    cashDebtCents = cashTotal - debtTotal,
                    investmentsCents = investmentTotal,
                )
            } else {
                NetWorthPoint(date = snapCursor, netWorthCents = lastSnapVal)
            }
            snapCursor = snapCursor.plusDays(1)
        }

        val history = historyByDate.entries
            .filter { !it.key.isBefore(minChartDate) }
            .sortedBy { it.key }
            .map { it.value }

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

    /**
     * Detects 2025 recurring payroll streams (Primary employer and Finish Pros) that start mid-year
     * (e.g. Primary starting in July 2025, Finish Pros starting in September 2025) and extrapolates
     * their biweekly/weekly/monthly paychecks backward to Jan 1, 2025 using the earliest observed
     * month's median paycheck amount. Prevents missing early-2025 income from inflating Jan 2025
     * net worth and creating a false multi-month drop.
     */
    /**
     * Generates synthetic Transaction rows for missing early-2025 Primary (e.g. Jan-Jun 2025)
     * and Finish Pros (e.g. Jan-Aug 2025) paychecks so they appear in the Income by Source list
     * as clearly labeled estimated entries.
     */
    fun buildExtrapolated2025PayrollTransactions(
        existingIncomeTxs: List<Transaction>,
        catMap: Map<String, Category>,
    ): List<Transaction> {
        val jan1 = LocalDate.of(2025, 1, 1)
        val gapCutoff = LocalDate.of(2025, 1, 20)
        val deposits2025 = existingIncomeTxs.filter { tx ->
            tx.postedDate.year == 2025 &&
                tx.amountCents >= 20_000L &&
                !isExpenseRefund(tx, catMap)
        }
        if (deposits2025.isEmpty()) return emptyList()

        fun isFpTx(tx: Transaction): Boolean {
            val combined = "${tx.merchant} ${tx.rawDescription}".lowercase(java.util.Locale.US)
            val key = recurringMerchantKey(tx)
            return combined.contains("finish pros") || combined.contains("finishpro") || key.contains("finishpro")
        }

        val synthetic = mutableListOf<Transaction>()

        fun emitForStream(streamTxs: List<Transaction>, tag: String) {
            if (streamTxs.size < 2) return
            val sorted = streamTxs.sortedBy { it.postedDate }
            val template = sorted.first()
            val earliest = template.postedDate
            if (!earliest.isAfter(gapCutoff)) return

            val earliestYm = YearMonth.from(earliest)
            val firstMonthAmts = sorted
                .filter { YearMonth.from(it.postedDate) == earliestYm }
                .map { it.amountCents }
                .sorted()
            val anchorAmts = if (firstMonthAmts.isNotEmpty()) firstMonthAmts else sorted.map { it.amountCents }.sorted()
            val paycheckCents = anchorAmts[anchorAmts.size / 2]
            if (paycheckCents <= 0L) return

            val gaps = sorted.zipWithNext { a, b ->
                java.time.temporal.ChronoUnit.DAYS.between(a.postedDate, b.postedDate)
            }.filter { it > 0L }
            val cadenceDays = if (gaps.isNotEmpty()) {
                val medGap = gaps.sorted()[gaps.size / 2]
                when (medGap) {
                    in 5L..9L -> 7L
                    in 11L..17L -> 14L
                    in 25L..35L -> 30L
                    else -> 14L
                }
            } else {
                14L
            }

            var cursor = earliest.minusDays(cadenceDays)
            while (!cursor.isBefore(jan1)) {
                synthetic += Transaction(
                    id = "est_2025_${tag}_$cursor",
                    externalId = null,
                    fingerprint = "est_2025_${tag}_$cursor",
                    accountId = template.accountId,
                    postedDate = cursor,
                    amountCents = paycheckCents,
                    merchant = template.merchant,
                    rawDescription = template.rawDescription,
                    categoryId = template.categoryId,
                    notes = "Estimated (extrapolated)",
                )
                cursor = cursor.minusDays(cadenceDays)
            }
        }

        emitForStream(deposits2025.filter { isFpTx(it) }, "fp")

        val nonFpCandidates = deposits2025.filter { tx ->
            if (isFpTx(tx)) return@filter false
            if (tx.amountCents < 50_000L) return@filter false
            val text = "${tx.merchant} ${tx.rawDescription}".lowercase(java.util.Locale.US)
            incomeNonPayrollNoise.none { kw -> text.contains(kw) }
        }
        val groupedPrimary = mutableListOf<Pair<MutableSet<String>, MutableList<Transaction>>>()
        for (tx in nonFpCandidates) {
            val key = recurringMerchantKey(tx).ifEmpty { tx.merchant.lowercase(java.util.Locale.US) }
            val match = groupedPrimary.firstOrNull { (keys, _) ->
                keys.any { existing -> keysRepresentSameMerchant(existing, key) }
            }
            if (match != null) {
                match.first.add(key)
                match.second.add(tx)
            } else {
                groupedPrimary += mutableSetOf(key) to mutableListOf(tx)
            }
        }
        val primaryStream = groupedPrimary
            .map { it.second }
            .filter { it.size >= 2 }
            .maxByOrNull { list -> list.sumOf { it.amountCents } }
        if (primaryStream != null) {
            emitForStream(primaryStream, "primary")
        }

        return synthetic
    }

    fun extrapolateMissingEarlier2025Payroll(
        earlierCashTxs: List<Transaction>,
        catMap: Map<String, Category>,
    ): Map<LocalDate, Long> =
        buildExtrapolated2025PayrollTransactions(earlierCashTxs, catMap)
            .groupBy { it.postedDate }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }
}
