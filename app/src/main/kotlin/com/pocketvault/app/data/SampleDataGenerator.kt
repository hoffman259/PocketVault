package com.pocketvault.app.data

import com.pocketvault.app.data.db.VaultDatabase
import com.pocketvault.app.data.importer.TransactionFingerprint
import com.pocketvault.app.data.model.Account
import com.pocketvault.app.data.model.AccountType
import com.pocketvault.app.data.model.BalanceSnapshot
import com.pocketvault.app.data.model.Budget
import com.pocketvault.app.data.model.DefaultCategories
import com.pocketvault.app.data.model.Holding
import com.pocketvault.app.data.model.Transaction
import com.pocketvault.app.data.model.VaultSettingsKeys
import java.time.LocalDate
import java.time.YearMonth

/**
 * Generates a realistic 6-month US personal finance dataset tagged with `isSample = true`
 * so users can explore all dashboards, budgets, investments, and increasing-spend alerts
 * immediately, then wipe sample data in one tap without affecting real accounts.
 */
object SampleDataGenerator {

    fun loadInto(db: VaultDatabase, referenceDate: LocalDate = LocalDate.now()) {
        db.clearSampleData()
        val nowMs = System.currentTimeMillis()

        val accounts = listOf(
            Account(
                id = "sample_chk",
                name = "Total Checking",
                institution = "Chase",
                type = AccountType.CHECKING,
                balanceCents = 842_500L, // $8,425.00
                lastSyncedEpochMs = nowMs,
                isSample = true,
            ),
            Account(
                id = "sample_sav",
                name = "High-Yield Savings",
                institution = "Ally Bank",
                type = AccountType.SAVINGS,
                balanceCents = 2_450_000L, // $24,500.00
                lastSyncedEpochMs = nowMs,
                isSample = true,
            ),
            Account(
                id = "sample_cc",
                name = "Sapphire Preferred",
                institution = "Chase",
                type = AccountType.CREDIT_CARD,
                balanceCents = -218_450L, // -$2,184.50
                lastSyncedEpochMs = nowMs,
                isSample = true,
            ),
            Account(
                id = "sample_brok",
                name = "Individual Brokerage",
                institution = "Vanguard",
                type = AccountType.INVESTMENT,
                balanceCents = 6_840_000L, // $68,400.00
                lastSyncedEpochMs = nowMs,
                isSample = true,
            ),
            Account(
                id = "sample_401k",
                name = "401(k) Plan",
                institution = "Fidelity",
                type = AccountType.RETIREMENT,
                balanceCents = 9_215_000L, // $92,150.00
                lastSyncedEpochMs = nowMs,
                isSample = true,
            ),
        )
        accounts.forEach { db.upsertAccount(it) }

        val holdings = listOf(
            Holding("sample_h_vti", "sample_brok", "VTI", "Vanguard Total Stock Market ETF", 162.5, 3_620_000L, 4_550_000L, "US Equity", nowMs, true),
            Holding("sample_h_vxus", "sample_brok", "VXUS", "Vanguard Total Intl Stock ETF", 240.0, 1_310_000L, 1_512_000L, "International Equity", nowMs, true),
            Holding("sample_h_bnd", "sample_brok", "BND", "Vanguard Total Bond Market ETF", 106.5, 795_000L, 778_000L, "Bonds & Fixed Income", nowMs, true),
            Holding("sample_h_fxaix", "sample_401k", "FXAIX", "Fidelity 500 Index Fund", 365.0, 5_400_000L, 7_150_000L, "US Equity", nowMs, true),
            Holding("sample_h_fspsx", "sample_401k", "FSPSX", "Fidelity International Index", 250.0, 1_120_000L, 1_365_000L, "International Equity", nowMs, true),
            Holding("sample_h_spaxx", "sample_401k", "SPAXX", "Fidelity Govt Money Market", 7000.0, 700_000L, 700_000L, "Cash & Money Market", nowMs, true),
        )
        db.upsertHoldings(holdings)

        // 6 months of net worth snapshots showing steady growth
        val snapshots = mutableListOf<BalanceSnapshot>()
        val baseMonth = YearMonth.from(referenceDate)
        for (i in 5 downTo 0) {
            val ym = baseMonth.minusMonths(i.toLong())
            val snapDate = if (i == 0) referenceDate else ym.atEndOfMonth()
            val factor = 1.0 - (i * 0.022)
            snapshots += BalanceSnapshot("sample_s_chk_$i", "sample_chk", snapDate, (842_500L * (1.0 - i * 0.015)).toLong(), true)
            snapshots += BalanceSnapshot("sample_s_sav_$i", "sample_sav", snapDate, (2_450_000L - i * 85_000L), true)
            snapshots += BalanceSnapshot("sample_s_cc_$i", "sample_cc", snapDate, -(175_000L + (5 - i) * 8_500L), true)
            snapshots += BalanceSnapshot("sample_s_brok_$i", "sample_brok", snapDate, (6_840_000L * factor).toLong(), true)
            snapshots += BalanceSnapshot("sample_s_401k_$i", "sample_401k", snapDate, (9_215_000L * factor).toLong(), true)
        }
        db.upsertBalanceSnapshots(snapshots)

        // 6 months of realistic transactions with clear increasing-spend patterns
        val txs = mutableListOf<Transaction>()
        var seq = 1
        fun addTx(
            accountId: String,
            date: LocalDate,
            amountCents: Long,
            merchant: String,
            rawDesc: String,
            catId: String,
            isTransfer: Boolean = false,
            isRecurring: Boolean = false,
        ) {
            if (date.isAfter(referenceDate)) return
            val fp = TransactionFingerprint.compute(accountId, date, amountCents, rawDesc)
            txs += Transaction(
                id = "sample_tx_${seq++}",
                fingerprint = fp,
                accountId = accountId,
                postedDate = date,
                amountCents = amountCents,
                merchant = merchant,
                rawDescription = rawDesc,
                categoryId = catId,
                isTransfer = isTransfer,
                isRecurring = isRecurring,
                isSample = true,
            )
        }

        for (monthsAgo in 5 downTo 0) {
            val ym = baseMonth.minusMonths(monthsAgo.toLong())
            fun safeDay(day: Int): LocalDate = ym.atDay(day.coerceAtMost(ym.lengthOfMonth()))
            val isCurrent = monthsAgo == 0

            // Bi-weekly payroll
            addTx("sample_chk", safeDay(1), 345_000L, "Employer Payroll", "ADP PAYROLL DIRECT DEP", DefaultCategories.INCOME, isRecurring = true)
            if (!isCurrent || referenceDate.dayOfMonth >= 15) {
                addTx("sample_chk", safeDay(15), 345_000L, "Employer Payroll", "ADP PAYROLL DIRECT DEP", DefaultCategories.INCOME, isRecurring = true)
            }

            // Housing (fixed)
            addTx("sample_chk", safeDay(2), -215_000L, "Avalon Apartments", "AVALON APARTMENTS RENT", DefaultCategories.HOUSING, isRecurring = true)

            // Recurring bills with deliberate price hikes in the latest month!
            val netflixAmt = if (isCurrent) -2_299L else -1_549L // $15.49 -> $22.99 (+48%)
            addTx("sample_cc", safeDay(4), netflixAmt, "Netflix", "NETFLIX.COM", DefaultCategories.SUBSCRIPTIONS, isRecurring = true)

            val xfinityAmt = if (isCurrent) -8_999L else -6_999L // $69.99 -> $89.99 (+29%)
            addTx("sample_cc", safeDay(6), xfinityAmt, "Xfinity Internet", "COMCAST XFINITY INTERNET", DefaultCategories.UTILITIES, isRecurring = true)

            val geicoAmt = if (isCurrent) -17_800L else -14_200L // $142 -> $178 (+25%)
            addTx("sample_cc", safeDay(8), geicoAmt, "Geico Auto Insurance", "GEICO AUTO INSURANCE", DefaultCategories.INSURANCE, isRecurring = true)

            addTx("sample_cc", safeDay(5), -1_199L, "Spotify", "SPOTIFY USA", DefaultCategories.SUBSCRIPTIONS, isRecurring = true)
            addTx("sample_chk", safeDay(9), -12_450L, "Duke Energy", "DUKE ENERGY ELECTRIC BILL", DefaultCategories.UTILITIES, isRecurring = true)

            // Groceries (steady + slight inflation)
            val grocBoost = if (isCurrent) 2_200L else 0L
            addTx("sample_cc", safeDay(3), -(14_200L + grocBoost), "Whole Foods Market", "WHOLE FOODS MARKET #104", DefaultCategories.GROCERIES)
            addTx("sample_cc", safeDay(10), -(11_800L + grocBoost), "Trader Joe's", "TRADER JOE'S #218", DefaultCategories.GROCERIES)
            if (!isCurrent || referenceDate.dayOfMonth >= 18) {
                addTx("sample_cc", safeDay(18), -(16_400L + grocBoost), "Costco Wholesale", "COSTCO WHSE #0412", DefaultCategories.GROCERIES)
            }
            if (!isCurrent || referenceDate.dayOfMonth >= 25) {
                addTx("sample_cc", safeDay(25), -10_900L, "Whole Foods Market", "WHOLE FOODS MARKET #104", DefaultCategories.GROCERIES)
            }

            // Dining & Coffee — deliberately creeping up sharply in current month!
            addTx("sample_cc", safeDay(2), if (isCurrent) -9_450L else -4_850L, "Sweetgreen & Bistro", "LOCAL BISTRO DINING", DefaultCategories.DINING)
            addTx("sample_cc", safeDay(5), if (isCurrent) -8_200L else -3_900L, "DoorDash", "DOORDASH*THAI KITCHEN", DefaultCategories.DINING)
            addTx("sample_cc", safeDay(7), if (isCurrent) -6_850L else -2_450L, "Chipotle", "CHIPOTLE ONLINE", DefaultCategories.DINING)
            addTx("sample_cc", safeDay(9), if (isCurrent) -5_600L else -1_850L, "Starbucks", "STARBUCKS STORE 4412", DefaultCategories.DINING)
            if (isCurrent) {
                addTx("sample_cc", safeDay(10), -11_200L, "Osteria Italiana", "OSTERIA ITALIANA DINNER", DefaultCategories.DINING)
            } else {
                addTx("sample_cc", safeDay(19), -5_400L, "Sushi House", "SUSHI HOUSE GRILL", DefaultCategories.DINING)
            }

            // Gas & Transit
            addTx("sample_cc", safeDay(6), -5_200L, "Shell Gas", "SHELL OIL 57442", DefaultCategories.TRANSPORT)
            if (!isCurrent || referenceDate.dayOfMonth >= 20) {
                addTx("sample_cc", safeDay(20), -4_900L, "Chevron", "CHEVRON STATION 882", DefaultCategories.TRANSPORT)
            }

            // Shopping (plus an unusual large Home Depot purchase in current month!)
            addTx("sample_cc", safeDay(4), -6_400L, "Amazon", "AMZN MKTP US*2K81A", DefaultCategories.SHOPPING)
            addTx("sample_cc", safeDay(8), -4_800L, "Target", "TARGET 0001824", DefaultCategories.SHOPPING)
            if (isCurrent) {
                addTx("sample_cc", safeDay(10), -48_500L, "Home Depot", "THE HOME DEPOT #0612", DefaultCategories.SHOPPING)
            }

            // Internal credit card payment + investment transfer (excluded from spending/cash flow!)
            addTx("sample_chk", safeDay(11), -180_000L, "Chase Card Payment", "CHASE CARD SERV AUTOPAY PAYMENT", DefaultCategories.TRANSFERS, isTransfer = true)
            addTx("sample_cc", safeDay(11), 180_000L, "Chase Card Payment", "PAYMENT THANK YOU - WEB", DefaultCategories.TRANSFERS, isTransfer = true)
            addTx("sample_chk", safeDay(5), -75_000L, "Vanguard Contribution", "VANGUARD BUY INVESTMENT", DefaultCategories.INVESTMENTS, isTransfer = true)
        }

        db.insertTransactions(txs)

        // Monthly budgets
        val sampleBudgets = listOf(
            Budget("sample_b_groc", DefaultCategories.GROCERIES, 60_000L, 80),
            Budget("sample_b_dine", DefaultCategories.DINING, 30_000L, 80),
            Budget("sample_b_shop", DefaultCategories.SHOPPING, 35_000L, 80),
            Budget("sample_b_util", DefaultCategories.UTILITIES, 25_000L, 85),
            Budget("sample_b_subs", DefaultCategories.SUBSCRIPTIONS, 5_000L, 85),
            Budget("sample_b_trans", DefaultCategories.TRANSPORT, 15_000L, 80),
        )
        sampleBudgets.forEach { db.upsertBudget(it) }

        db.putSetting(VaultSettingsKeys.SAMPLE_DATA_LOADED, "true")
    }
}
