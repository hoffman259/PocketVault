package com.pocketvault.app

import com.pocketvault.app.data.categorizer.OllamaClient
import com.pocketvault.app.data.categorizer.RulesCategorizer
import com.pocketvault.app.data.importer.CsvExcelParser
import com.pocketvault.app.data.importer.PdfStatementParser
import com.pocketvault.app.data.importer.TransactionFingerprint
import com.pocketvault.app.data.model.Account
import com.pocketvault.app.data.model.AccountType
import com.pocketvault.app.data.model.Budget
import com.pocketvault.app.data.model.CategoryRule
import com.pocketvault.app.data.model.DefaultCategories
import com.pocketvault.app.data.model.RuleMatchType
import com.pocketvault.app.data.model.Transaction
import com.pocketvault.app.data.sync.SimpleFinClient
import com.pocketvault.app.domain.analytics.BudgetStatus
import com.pocketvault.app.domain.analytics.FinanceAnalyticsEngine
import com.pocketvault.app.domain.analytics.IncreaseAlertType
import com.pocketvault.app.domain.analytics.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PocketVaultCoreTest {

    @Test
    fun simpleFinJsonParsesAccountsTransactionsAndHoldings() {
        val sampleJson = """
            {
              "errors": [],
              "accounts": [
                {
                  "org": {"name": "Vanguard", "domain": "vanguard.com"},
                  "id": "vg-1",
                  "name": "Individual Brokerage",
                  "currency": "USD",
                  "balance": "54200.50",
                  "transactions": [
                    {"id": "tx-1", "posted": 1735689600, "amount": "-84.32", "description": "WHOLE FOODS MARKET #104"},
                    {"id": "tx-2", "posted": 1735776000, "amount": "-15.49", "description": "NETFLIX.COM", "pending": true}
                  ],
                  "holdings": [
                    {"id": "h-1", "symbol": "VTI", "description": "Vanguard Total Stock ETF", "shares": "100.5", "cost_basis": "22000.00", "market_value": "28500.00"}
                  ]
                }
              ]
            }
        """.trimIndent()

        val payload = SimpleFinClient().parseSyncJson(sampleJson)
        assertEquals(1, payload.accounts.size)
        assertEquals(AccountType.INVESTMENT, payload.accounts[0].type)
        assertEquals(5_420_050L, payload.accounts[0].balanceCents)
        // Pending tx is skipped
        assertEquals(1, payload.transactions.size)
        assertEquals(-8_432L, payload.transactions[0].amountCents)
        assertEquals(1, payload.holdings.size)
        assertEquals("VTI", payload.holdings[0].symbol)
        assertEquals(2_850_000L, payload.holdings[0].marketValueCents)
    }

    @Test
    fun csvParserHandlesQuotedFieldsAndSplitDebitCredit() {
        val csv = """
            Post Date,Description,Debit,Credit
            01/15/2026,"WHOLE FOODS, INC #104",92.45,
            01/16/2026,ADP PAYROLL DIRECT DEP,,3450.00
        """.trimIndent()

        val preview = CsvExcelParser.parseCsv(csv)
        assertEquals(2, preview.parsedRows.size)
        assertEquals(-9_245L, preview.parsedRows[0].amountCents)
        assertEquals(LocalDate.of(2026, 1, 15), preview.parsedRows[0].postedDate)
        assertEquals(345_000L, preview.parsedRows[1].amountCents)
    }

    @Test
    fun csvParserHandlesCapitalOne360TransactionTypeColumn() {
        val capOne360Csv = """
            Account Number,Transaction Description,Transaction Date,Transaction Type,Transaction Amount,Balance
            1234,WHOLE FOODS MARKET,05/12/25,Debit,84.32,2400.00
            1234,EMPLOYER PAYROLL,05/15/25,Credit,3450.00,5850.00
        """.trimIndent()

        val preview = CsvExcelParser.parseCsv(capOne360Csv)
        assertEquals(2, preview.parsedRows.size)
        assertEquals(-8_432L, preview.parsedRows[0].amountCents)
        assertEquals(LocalDate.of(2025, 5, 12), preview.parsedRows[0].postedDate)
        assertEquals(345_000L, preview.parsedRows[1].amountCents)
    }

    @Test
    fun xlsxParserExtractsMinimalWorkbook() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <si><t>Date</t></si>
                  <si><t>Description</t></si>
                  <si><t>Amount</t></si>
                  <si><t>2026-02-10</t></si>
                  <si><t>TRADER JOE'S</t></si>
                </sst>
                """.trimIndent().toByteArray(),
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>1</v></c>
                      <c r="C1" t="s"><v>2</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="s"><v>3</v></c>
                      <c r="B2" t="s"><v>4</v></c>
                      <c r="C2"><v>-64.20</v></c>
                    </row>
                  </sheetData>
                </worksheet>
                """.trimIndent().toByteArray(),
            )
            zos.closeEntry()
        }

        val preview = CsvExcelParser.parseXlsx(baos.toByteArray().inputStream())
        assertEquals(1, preview.parsedRows.size)
        assertEquals(LocalDate.of(2026, 2, 10), preview.parsedRows[0].postedDate)
        assertEquals(-6_420L, preview.parsedRows[0].amountCents)
    }

    @Test
    fun pdfStatementParserExtractsChargesAndSkipsSummaryLines() {
        val rawPdfText = """
            CHASE SAPPHIRE CARDMEMBER STATEMENT
            Statement Period: 03/01/2026 - 03/31/2026
            Previous Balance 1,240.00
            New Balance 1,412.50
            Credit Limit 15,000.00
            03/04 WHOLE FOODS MARKET 112.40
            03/07 NETFLIX.COM 22.99
            03/12 PAYMENT THANK YOU - WEB -1,240.00
            Mar 19 DELTA AIR LINES $389.00
            Ending Balance 1,412.50
        """.trimIndent()

        val result = PdfStatementParser.parseStatementText(rawPdfText)
        assertEquals(2026, result.detectedYear)
        assertEquals(4, result.parsedRows.size)
        // Credit card charges normalized to negative
        assertEquals(-11_240L, result.parsedRows[0].amountCents)
        assertEquals(-2_299L, result.parsedRows[1].amountCents)
        assertEquals(-38_900L, result.parsedRows[3].amountCents)
    }

    @Test
    fun rulesEnginePrioritizesUserRulesAndFlagsTransfers() {
        val custom = listOf(
            CategoryRule("u1", "Local Cafe", "blue bottle", RuleMatchType.CONTAINS, DefaultCategories.DINING, priority = 100),
        )
        val cafe = RulesCategorizer.categorize("Blue Bottle Coffee", "BLUE BOTTLE #4", -650L, custom)
        assertEquals(DefaultCategories.DINING, cafe.categoryId)
        assertFalse(cafe.isTransfer)

        val ccPay = RulesCategorizer.categorize("Chase Card Payment", "CHASE CARD SERV AUTOPAY PAYMENT", -150_000L)
        assertEquals(DefaultCategories.TRANSFERS, ccPay.categoryId)
        assertTrue(ccPay.isTransfer)
    }

    @Test
    fun analyticsDetectsCategoryCreepSubscriptionHikesAndExcludesTransfers() {
        val ref = LocalDate.of(2026, 6, 20)
        val txs = mutableListOf<Transaction>()
        var id = 1
        fun tx(date: LocalDate, cents: Long, merchant: String, cat: String, transfer: Boolean = false) {
            txs += Transaction(
                id = "t${id++}",
                fingerprint = TransactionFingerprint.compute("a1", date, cents, merchant),
                accountId = "a1",
                postedDate = date,
                amountCents = cents,
                merchant = merchant,
                rawDescription = merchant,
                categoryId = cat,
                isTransfer = transfer,
            )
        }

        // 3 prior months: Netflix $15.49, Dining $200/mo, Income $5000/mo
        for (m in listOf(3, 4, 5)) {
            tx(LocalDate.of(2026, m, 1), 500_000L, "Employer Payroll", DefaultCategories.INCOME)
            tx(LocalDate.of(2026, m, 4), -1_549L, "Netflix", DefaultCategories.SUBSCRIPTIONS)
            tx(LocalDate.of(2026, m, 10), -20_000L, "Chipotle", DefaultCategories.DINING)
            tx(LocalDate.of(2026, m, 15), -100_000L, "CC Payment", DefaultCategories.TRANSFERS, transfer = true)
        }
        // Current month (June): Netflix hiked to $22.99, Dining surged to $450
        tx(LocalDate.of(2026, 6, 1), 500_000L, "Employer Payroll", DefaultCategories.INCOME)
        tx(LocalDate.of(2026, 6, 4), -2_299L, "Netflix", DefaultCategories.SUBSCRIPTIONS)
        tx(LocalDate.of(2026, 6, 10), -45_000L, "Chipotle", DefaultCategories.DINING)
        tx(LocalDate.of(2026, 6, 15), -100_000L, "CC Payment", DefaultCategories.TRANSFERS, transfer = true)

        val alerts = FinanceAnalyticsEngine.detectIncreasingSpend(txs, DefaultCategories.all, ref)
        assertTrue(alerts.any { it.type == IncreaseAlertType.SUBSCRIPTION_HIKE && it.title.contains("Netflix") })
        assertTrue(alerts.any { it.type == IncreaseAlertType.CATEGORY_CREEP && it.categoryId == DefaultCategories.DINING })

        val cashFlow = FinanceAnalyticsEngine.computeMonthlyCashFlow(txs, DefaultCategories.all, 4, ref)
        val june = cashFlow.last()
        // Transfer of $1000 must NOT be counted as expense
        assertEquals(500_000L, june.incomeCents)
        assertEquals(47_299L, june.expenseCents)

        val budgets = FinanceAnalyticsEngine.computeBudgetProgress(
            budgets = listOf(Budget("b1", DefaultCategories.DINING, 30_000L, 80)),
            transactions = txs,
            categories = DefaultCategories.all,
            referenceDate = ref,
        )
        assertEquals(BudgetStatus.OVER_BUDGET, budgets.first().status)

        val breakdown = FinanceAnalyticsEngine.computeSpendingBreakdown(txs, DefaultCategories.all, Timeframe.MONTHLY, ref)
        assertEquals(47_299L, breakdown.totalSpendCents)
    }

    @Test
    fun ollamaEndpointValidationBlocksPublicHttp() {
        val client = OllamaClient()
        assertTrue(client.validateLocalEndpoint("http://192.168.1.42:11434").isSuccess)
        assertTrue(client.validateLocalEndpoint("http://localhost:11434").isSuccess)
        assertTrue(client.validateLocalEndpoint("http://example.com:11434").isFailure)
    }

    @Test
    fun alertsExcludeInvestmentAndRetirementAccounts() {
        val ref = LocalDate.of(2026, 6, 20)
        val accounts = listOf(
            Account("chk1", null, "360 Checking (...1111)", "Capital One", AccountType.CHECKING, 100_000L),
            Account("inv1", null, "Brokerage (...2222)", "Charles Schwab", AccountType.INVESTMENT, 5_000_000L),
        )
        val txs = (1..6).map { idx ->
            Transaction(
                id = "t$idx",
                fingerprint = "fp$idx",
                accountId = "inv1",
                postedDate = ref.minusDays(idx.toLong()),
                amountCents = if (idx == 1) -360_000L else -5_000L,
                merchant = if (idx == 1) "Anthropic" else "Fund Buy",
                rawDescription = "BROKERAGE TRADE",
                categoryId = DefaultCategories.UNCATEGORIZED,
            )
        }
        val alerts = FinanceAnalyticsEngine.detectIncreasingSpend(txs, DefaultCategories.all, ref, accounts)
        assertTrue(alerts.isEmpty())
    }

    @Test
    fun recurringDetectorFindsMonthlyAndYearlyCharges() {
        val accts = listOf(Account("a1", null, "Savor (...4821)", "Capital One", AccountType.CREDIT_CARD, 0L))
        val txs = listOf(
            Transaction("m1", null, "f1", "a1", LocalDate.of(2026, 3, 5), -1_549L, "Netflix", "NETFLIX.COM", DefaultCategories.SUBSCRIPTIONS),
            Transaction("m2", null, "f2", "a1", LocalDate.of(2026, 4, 5), -1_549L, "Netflix", "NETFLIX.COM", DefaultCategories.SUBSCRIPTIONS),
            Transaction("m3", null, "f3", "a1", LocalDate.of(2026, 5, 5), -2_299L, "Netflix", "NETFLIX.COM", DefaultCategories.SUBSCRIPTIONS),
            Transaction("y1", null, "f4", "a1", LocalDate.of(2025, 6, 10), -13_900L, "Amazon Prime", "AMAZON PRIME MEMBERSHIP", DefaultCategories.SUBSCRIPTIONS),
            Transaction("y2", null, "f5", "a1", LocalDate.of(2026, 6, 10), -13_900L, "Amazon Prime", "AMAZON PRIME MEMBERSHIP", DefaultCategories.SUBSCRIPTIONS),
        )
        val summary = FinanceAnalyticsEngine.detectRecurringCharges(txs, DefaultCategories.all, accts)
        assertEquals(1, summary.monthly.size)
        assertEquals("Netflix", summary.monthly[0].merchant)
        assertEquals("Capital One ••••4821", summary.monthly[0].accountLabel)
        assertEquals(1, summary.yearly.size)
        assertEquals("Amazon Prime", summary.yearly[0].merchant)
        assertEquals(2_299L * 12L + 13_900L, summary.totalAnnualCents)
    }

    @Test
    fun recurringDetectorIgnoresCoincidentalTwoMonthAndSporadicCharges() {
        val accts = listOf(Account("a1", null, "Savor (...4821)", "Capital One", AccountType.CREDIT_CARD, 0L))
        val txs = listOf(
            // Coincidental 2 visits to Sheetz on the same day of 2 months -> NOT recurring
            Transaction("s1", null, "fs1", "a1", LocalDate.of(2026, 4, 12), -3_500L, "Sheetz", "SHEETZ #412", DefaultCategories.TRANSPORT),
            Transaction("s2", null, "fs2", "a1", LocalDate.of(2026, 5, 12), -3_800L, "Sheetz", "SHEETZ #412", DefaultCategories.TRANSPORT),
            // Sporadic 3 visits over 6 months (skipped months) -> NOT recurring
            Transaction("c1", null, "fc1", "a1", LocalDate.of(2026, 1, 10), -1_500L, "Chipotle", "CHIPOTLE", DefaultCategories.DINING),
            Transaction("c2", null, "fc2", "a1", LocalDate.of(2026, 3, 10), -1_500L, "Chipotle", "CHIPOTLE", DefaultCategories.DINING),
            Transaction("c3", null, "fc3", "a1", LocalDate.of(2026, 6, 10), -1_500L, "Chipotle", "CHIPOTLE", DefaultCategories.DINING),
            // Real consistent monthly gym membership (3 consecutive months, consistent amount) -> recurring
            Transaction("g1", null, "fg1", "a1", LocalDate.of(2026, 4, 1), -4_999L, "Planet Fitness", "PLANET FITNESS", DefaultCategories.PERSONAL),
            Transaction("g2", null, "fg2", "a1", LocalDate.of(2026, 5, 1), -4_999L, "Planet Fitness", "PLANET FITNESS", DefaultCategories.PERSONAL),
            Transaction("g3", null, "fg3", "a1", LocalDate.of(2026, 6, 1), -4_999L, "Planet Fitness", "PLANET FITNESS", DefaultCategories.PERSONAL),
        )
        val summary = FinanceAnalyticsEngine.detectRecurringCharges(txs, DefaultCategories.all, accts)
        assertEquals(listOf("Planet Fitness"), summary.monthly.map { it.merchant })

        // Manually ignoring Planet Fitness excludes it
        val ignored = FinanceAnalyticsEngine.detectRecurringCharges(
            transactions = txs,
            categories = DefaultCategories.all,
            accounts = accts,
            ignoredMerchantKeys = setOf(TransactionFingerprint.normalizeForFingerprint("Planet Fitness")),
        )
        assertTrue(ignored.monthly.isEmpty())
    }

    @Test
    fun recurringDetectorMergesBankCsvAndSimpleFinAliasesAndDedupesOverlap() {
        val accts = listOf(Account("a1", null, "Savor (...4821)", "Capital One", AccountType.CREDIT_CARD, 0L))
        val txs = listOf(
            // Netflix vs NETFLIX.COM across CSV + SimpleFIN with overlapping month
            Transaction("n1", null, "fn1", "a1", LocalDate.of(2026, 3, 5), -1_549L, "NETFLIX.COM", "NETFLIX.COM", DefaultCategories.SUBSCRIPTIONS),
            Transaction("n2", null, "fn2", "a1", LocalDate.of(2026, 4, 5), -1_549L, "NETFLIX.COM", "NETFLIX.COM", DefaultCategories.SUBSCRIPTIONS),
            Transaction("n3", null, "fn3", "a1", LocalDate.of(2026, 5, 5), -1_549L, "NETFLIX.COM", "NETFLIX.COM", DefaultCategories.SUBSCRIPTIONS),
            Transaction("n3_sfin", "ext_n3", "fn3s", "a1", LocalDate.of(2026, 5, 6), -1_549L, "Netflix", "Netflix", DefaultCategories.SUBSCRIPTIONS),
            // YouTube Premium vs GOOGLE *YouTubePremium
            Transaction("y1", null, "fy1", "a1", LocalDate.of(2026, 3, 10), -1_399L, "GOOGLE *YouTubePremium", "GOOGLE *YouTubePremium", DefaultCategories.SUBSCRIPTIONS),
            Transaction("y2", null, "fy2", "a1", LocalDate.of(2026, 4, 10), -1_399L, "GOOGLE *YouTubePremium", "GOOGLE *YouTubePremium", DefaultCategories.SUBSCRIPTIONS),
            Transaction("y3", "ext_y3", "fy3", "a1", LocalDate.of(2026, 5, 10), -1_399L, "YouTube Premium", "YouTube Premium", DefaultCategories.SUBSCRIPTIONS),
            // CFCU vs Withdrawal from CFCU Loan Payment
            Transaction("cf1", null, "fc1", "a1", LocalDate.of(2026, 3, 15), -35_000L, "Withdrawal from CFCU Loan", "ACH Withdrawal CFCU Loan", DefaultCategories.PERSONAL),
            Transaction("cf2", null, "fc2", "a1", LocalDate.of(2026, 4, 15), -35_000L, "Withdrawal from CFCU Loan", "ACH Withdrawal CFCU Loan", DefaultCategories.PERSONAL),
            Transaction("cf3", "ext_cf3", "fc3", "a1", LocalDate.of(2026, 5, 15), -35_000L, "CFCU", "CFCU", DefaultCategories.PERSONAL),
        )
        val summary = FinanceAnalyticsEngine.detectRecurringCharges(txs, DefaultCategories.all, accts)
        assertEquals(3, summary.monthly.size)
        val netflix = summary.monthly.first { it.merchantKey == "netflix" }
        assertEquals(3, netflix.occurrenceCount) // Overlap in May deduped from 4 -> 3!
        assertTrue(summary.monthly.any { it.merchantKey == "youtubepremium" })
        assertTrue(summary.monthly.any { it.merchantKey == "cfcu" })
    }

    @Test
    fun duplicateFinderCatchesSimpleFinVsCsvOverlapAcrossCards() {
        val txs = listOf(
            Transaction("sfin1", "ext_1", "f1", "a_1370", LocalDate.of(2026, 12, 4), -75_000L, "Carolina Conceptions", "Carolina Conceptions", DefaultCategories.HEALTHCARE),
            Transaction("csv1", null, "f2", "a_0428", LocalDate.of(2026, 12, 3), -75_000L, "Carolina Conceptions P", "CAROLINA CONCEPTIONS P", DefaultCategories.HEALTHCARE, importBatchId = "b1"),
            Transaction("sfin2", "ext_2", "f3", "a_1370", LocalDate.of(2026, 11, 21), -2_000L, "Raleigh Wakefield", "Raleigh Wakefield", DefaultCategories.HEALTHCARE),
            Transaction("csv2", null, "f4", "a_0428", LocalDate.of(2026, 11, 21), -2_000L, "Raleigh Wakefield 12", "RALEIGH WAKEFIELD 12", DefaultCategories.HEALTHCARE, importBatchId = "b1"),
        )
        val dups = FinanceAnalyticsEngine.findDuplicateTransactionIds(txs)
        assertEquals(setOf("csv1", "csv2"), dups)
    }

    @Test
    fun withdrawalFromPrefixUnifiesHarpsMillAndCfcu() {
        assertEquals("harpsmill", TransactionFingerprint.canonicalMerchantKey("Harps Mill"))
        assertEquals("harpsmill", TransactionFingerprint.canonicalMerchantKey("Withdrawal from Harps Mill"))
        assertEquals("harpsmill", TransactionFingerprint.canonicalMerchantKey("ACH Withdrawal from Harps Mill"))
        assertEquals("cfcu", TransactionFingerprint.canonicalMerchantKey("CFCU"))
        assertEquals("cfcu", TransactionFingerprint.canonicalMerchantKey("Withdrawal from CFCU"))
        assertEquals("cfcu", TransactionFingerprint.canonicalMerchantKey("Electronic Withdrawal from CFCU"))

        val txs = listOf(
            Transaction("h1", "ext_h1", "fh1", "chk1", LocalDate.of(2026, 11, 2), -120_000L, "Harps Mill", "HARPS MILL", DefaultCategories.PERSONAL),
            Transaction("h2", null, "fh2", "chk1", LocalDate.of(2026, 10, 30), -120_000L, "Withdrawal From Harps Mill", "Withdrawal from HARPS MILL", DefaultCategories.PERSONAL, importBatchId = "b1"),
            Transaction("c1", "ext_c1", "fc1", "chk1", LocalDate.of(2026, 11, 15), -45_000L, "CFCU", "CFCU", DefaultCategories.PERSONAL),
            Transaction("c2", null, "fc2", "chk1", LocalDate.of(2026, 11, 14), -45_000L, "Electronic Withdrawal from CFCU", "Electronic Withdrawal from CFCU", DefaultCategories.PERSONAL, importBatchId = "b1"),
        )
        val dups = FinanceAnalyticsEngine.findDuplicateTransactionIds(txs)
        assertEquals(setOf("h2", "c2"), dups)
    }

    @Test
    fun incomeForecastProjectsDualBiweeklyPayCyclesForRestOfMonth() {
        val ref = LocalDate.of(2026, 12, 13)
        val txs = listOf(
            // Paycheck A: every 2 weeks on Fridays ($3,000) -> Nov 20, Dec 4 -> upcoming Dec 18
            Transaction("pa1", null, "fpa1", "chk1", LocalDate.of(2026, 11, 20), 300_000L, "Employer A Payroll", "EMPLOYER A", DefaultCategories.INCOME),
            Transaction("pa2", null, "fpa2", "chk1", LocalDate.of(2026, 12, 4), 300_000L, "Employer A Payroll", "EMPLOYER A", DefaultCategories.INCOME),
            // Paycheck B: every 2 weeks on alternating Fridays ($2,500) -> Nov 27, Dec 11 -> upcoming Dec 25
            Transaction("pb1", null, "fpb1", "chk1", LocalDate.of(2026, 11, 27), 250_000L, "Employer B Payroll", "EMPLOYER B", DefaultCategories.INCOME),
            Transaction("pb2", null, "fpb2", "chk1", LocalDate.of(2026, 12, 11), 250_000L, "Employer B Payroll", "EMPLOYER B", DefaultCategories.INCOME),
        )
        val forecast = FinanceAnalyticsEngine.forecastCurrentMonthIncome(txs, DefaultCategories.all, ref)
        assertEquals(550_000L, forecast.receivedSoFarCents)
        assertEquals(550_000L, forecast.anticipatedRemainingCents)
        assertEquals(1_100_000L, forecast.anticipatedTotalCents)
        assertEquals(2, forecast.upcomingPaychecks.size)
        assertEquals(LocalDate.of(2026, 12, 18), forecast.upcomingPaychecks[0].expectedDate)
        assertEquals(LocalDate.of(2026, 12, 25), forecast.upcomingPaychecks[1].expectedDate)
    }

    @Test
    fun totalCompensationCombinesPayroll401kAndEmployerMatch() {
        val accts = listOf(
            Account("chk1", null, "360 Checking", "Capital One", AccountType.CHECKING, 100_000L),
            Account("adp1", null, "401(k) Savings Plan", "ADP", AccountType.RETIREMENT, 15_000_000L),
        )
        val txs = listOf(
            Transaction("p1", null, "fp1", "chk1", LocalDate.of(2026, 6, 5), 350_000L, "ADP Payroll", "ADP PAYROLL", DefaultCategories.INCOME),
            Transaction("fp_inc", null, "ffp1", "chk1", LocalDate.of(2026, 6, 5), 140_000L, "Finish Pros", "FINISH PROS PAYROLL", DefaultCategories.INCOME),
            Transaction("e1", null, "fe1", "adp1", LocalDate.of(2026, 6, 5), 85_000L, "Employee Pre-Tax Contribution", "Employee Pre-Tax 401k Deferral", DefaultCategories.INVESTMENTS),
            Transaction("m1", null, "fm1", "adp1", LocalDate.of(2026, 6, 5), 35_000L, "Employer Match", "Company Match Contribution", DefaultCategories.INVESTMENTS),
            Transaction("d1", null, "fd1", "adp1", LocalDate.of(2026, 6, 30), 12_000L, "Dividend Reinvestment", "Dividend Reinvest", DefaultCategories.INVESTMENTS),
        )
        val comp = FinanceAnalyticsEngine.computeTotalCompensation(txs, accts, DefaultCategories.all, 2026)
        assertEquals(350_000L, comp.cashIncomeCents)
        assertEquals(140_000L, comp.finishProsTrackedCents)
        assertEquals(1, comp.finishProsItems.size)
        assertEquals(85_000L, comp.employee401kCents)
        assertEquals(35_000L, comp.employerMatchCents)
        assertEquals(470_000L, comp.totalCompensationCents)
        assertEquals(1, comp.employee401kItems.size)
        assertEquals(1, comp.employerMatchItems.size)
    }

    @Test
    fun adpPaystubParserExtractsGrossTaxesBenefitsRetirementAndEmployerMatch() {
        val sampleAdpText = """
            ADP EARNINGS STATEMENT
            Period Ending: 12/05/2026
            Pay Date: 12/11/2026
            Gross Pay            5,200.00   124,800.00
            Federal Income Tax     810.00    19,440.00
            Social Security Tax    322.40     7,737.60
            Medicare Tax            75.40     1,809.60
            NC State Income Tax    220.00     5,280.00
            Medical Pre-Tax        185.00     4,440.00
            Dental Pre-Tax          25.00       600.00
            401(k) Pre-Tax         625.00    15,000.00
            Other Benefits and Information
            ADP RS employer match  260.00     6,240.00
            Net Pay              2,902.20    70,492.80
        """.trimIndent()

        val parsed = com.pocketvault.app.data.importer.AdpPaystubParser.parsePaystubText(sampleAdpText, "adp_dec.pdf")
        assertEquals(2026, parsed.year)
        assertEquals("2026-12-11", parsed.payDateIso)
        assertEquals(12_480_000L, parsed.grossYtdCents)
        assertEquals(3_426_720L, parsed.taxesYtdCents)
        assertEquals(504_000L, parsed.benefitsYtdCents)
        assertEquals(1_500_000L, parsed.retirementYtdCents)
        assertEquals(624_000L, parsed.employerMatchYtdCents)
        assertEquals(13_104_000L, parsed.totalCompWithMatchCents)

        // Larger bonus deposit after paystub date (>4 day buffer) scales Gross, Taxes, Benefits, 401k, and Match proportionally,
        // while same-cycle bank-delayed paycheck (2 days after stub) and non-payroll Zelle deposit are NOT double-counted.
        val bonusTxs = listOf(
            Transaction("late_same", null, "fl1", "chk1", LocalDate.of(2026, 12, 13), 290_220L, "ADP Payroll", "ADP PAYROLL", DefaultCategories.INCOME),
            Transaction("zelle_non_pay", null, "fz1", "chk1", LocalDate.of(2026, 12, 20), 150_000L, "Zelle Friend", "ZELLE FROM ALEX", DefaultCategories.INCOME),
            Transaction("b1", null, "fb1", "chk1", LocalDate.of(2026, 12, 18), 600_000L, "ADP Bonus Payroll", "ADP BONUS", DefaultCategories.INCOME),
        )
        val projected = FinanceAnalyticsEngine.projectAdpBreakdownWithPostStubDeposits(parsed, bonusTxs)
        assertEquals(1, projected.postStubDepositCount)
        assertTrue(projected.grossCents > parsed.grossYtdCents)
        assertTrue(projected.taxesCents > parsed.taxesYtdCents)
        assertTrue(projected.retirementCents > parsed.retirementYtdCents)
        assertTrue(projected.employerMatchCents > parsed.employerMatchYtdCents)
    }

    @Test
    fun taxFormParserExtractsW2And1099TotalsForSubmittedYear() {
        val sampleW2 = """
            Form W-2 Wage and Tax Statement 2025
            Employer's name, address, and ZIP code
            ACME TECH INC
            1 Wages, tips, other compensation 112,000.00
            2 Federal income tax withheld 18,500.00
            4 Social security tax withheld 7,900.00
            5 Medicare wages and tips 130,000.00
            6 Medicare tax withheld 1,885.00
            12a D 18,000.00
            12b W 4,150.00
            17 State income tax 5,400.00
        """.trimIndent()

        val w2 = com.pocketvault.app.data.importer.TaxFormParser.parseTaxFormText(sampleW2, "w2_2025.pdf")
        assertEquals("W-2", w2.formType)
        assertEquals(2025, w2.taxYear)
        assertEquals(13_000_000L, w2.grossWagesCents) // Box 5 Medicare wages includes 401k
        assertEquals(1_800_000L, w2.retirement401kCents)
        assertEquals(415_000L, w2.benefitsHsaCents)
        assertEquals(3_368_500L, w2.totalTaxesCents)

        val sample1099 = """
            2025 Form 1099-NEC
            PAYER'S name
            FINISH PROS LLC
            1 Nonemployee compensation 55,000.00
            4 Federal income tax withheld 0.00
        """.trimIndent()

        val f1099 = com.pocketvault.app.data.importer.TaxFormParser.parseTaxFormText(sample1099, "1099nec_2025.pdf")
        assertEquals("1099-NEC", f1099.formType)
        assertEquals(2025, f1099.taxYear)
        assertEquals(5_500_000L, f1099.grossWagesCents)
    }

    @Test
    fun accountTypeInferenceHandlesSavor529And401k() {
        assertEquals(AccountType.CREDIT_CARD, SimpleFinClient.inferAccountType("Savor One", "Capital One", false))
        assertEquals(AccountType.INVESTMENT, SimpleFinClient.inferAccountType("College 529 Plan", "Charles Schwab", false))
        assertEquals(AccountType.RETIREMENT, SimpleFinClient.inferAccountType("Savings Plan", "ADP", false))
        assertEquals(AccountType.RETIREMENT, SimpleFinClient.inferAccountType("Employer Plan", "Alight", false))
    }

    @Test
    fun accountExtractsLastFourDigitsCleanly() {
        val a1 = Account("1", null, "360 Checking (...4821)", "Capital One", AccountType.CHECKING, 0L)
        assertEquals("4821", a1.lastFour)
        assertEquals("Capital One ••••4821", a1.shortAccountLabel)

        val a2 = Account("2", null, "Individual Brokerage - 9012", "Charles Schwab", AccountType.INVESTMENT, 0L)
        assertEquals("9012", a2.lastFour)
        assertEquals("Charles Schwab ••••9012", a2.shortAccountLabel)

        val a3 = Account("3", null, "401k Plan", "Alight", AccountType.RETIREMENT, 0L)
        assertEquals(null, a3.lastFour)
        assertEquals("Alight • 401k Plan", a3.shortAccountLabel)
    }

    @Test
    fun appUpdaterComparesSemverTagsAccurately() {
        assertTrue(com.pocketvault.app.data.update.AppUpdater.isNewerVersion("v1.1.0", "1.0.0"))
        assertTrue(com.pocketvault.app.data.update.AppUpdater.isNewerVersion("v1.2.0", "1.1.0"))
        assertFalse(com.pocketvault.app.data.update.AppUpdater.isNewerVersion("v1.1.0", "1.1.0"))
        assertFalse(com.pocketvault.app.data.update.AppUpdater.isNewerVersion("v1.0.0", "1.1.0"))
    }

    @Test
    fun marketHistoryClientParsesYahooChartJsonAndNormalizesSymbols() {
        val sample = """
            {
              "chart": {
                "result": [
                  {
                    "timestamp": [1751328000, 1751414400],
                    "indicators": {
                      "quote": [{"close": [500.0, 510.0]}],
                      "adjclose": [{"adjclose": [495.5, 505.5]}]
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed = com.pocketvault.app.data.sync.MarketHistoryClient().parseYahooChartJson(sample)
        assertEquals(2, parsed.size)
        assertEquals(495.5, parsed[LocalDate.of(2025, 7, 1)]!!, 0.001)
        assertEquals(505.5, parsed[LocalDate.of(2025, 7, 2)]!!, 0.001)

        assertEquals("BRK-B", com.pocketvault.app.data.sync.MarketHistoryClient.normalizeYahooSymbol("brk.b"))
        assertEquals(null, com.pocketvault.app.data.sync.MarketHistoryClient.normalizeYahooSymbol("SWVXX"))
        assertEquals(null, com.pocketvault.app.data.sync.MarketHistoryClient.normalizeYahooSymbol("037833100"))
        assertTrue(com.pocketvault.app.data.sync.MarketHistoryClient.isCashOrMoneyMarket("SWVXX", "Schwab Value Advantage"))
        assertFalse(com.pocketvault.app.data.sync.MarketHistoryClient.isCashOrMoneyMarket("VTI", "Vanguard Total Stock"))
    }

    @Test
    fun portfolioNetWorthReconstructsMarketPeakPullbackAnd401kContributions() {
        val today = LocalDate.of(2026, 12, 13)
        val peakDate = LocalDate.of(2026, 10, 15)
        val startDate = LocalDate.of(2026, 7, 1)

        val accounts = listOf(
            Account("chk", null, "Checking", "Capital One", AccountType.CHECKING, 3_000_000L), // $30K
            Account("brok", null, "Individual Brokerage", "Charles Schwab", AccountType.INVESTMENT, 20_000_000L), // $200K
            Account("ret", null, "401k Plan", "ADP", AccountType.RETIREMENT, 20_000_000L), // $200K
        )
        val holdings = listOf(
            com.pocketvault.app.data.model.Holding(
                id = "h1",
                accountId = "brok",
                symbol = "VTI",
                name = "Vanguard Total Stock ETF",
                shares = 1000.0,
                marketValueCents = 20_000_000L, // $200K today
            ),
        )
        val txs = listOf(
            Transaction("t0", null, "fp0", "chk", LocalDate.of(2024, 6, 15), 400_000L, "Old 2024 Payroll", "PAYROLL", DefaultCategories.INCOME),
            Transaction("t1", null, "fp1", "chk", startDate, 500_000L, "Employer Payroll", "PAYROLL", DefaultCategories.INCOME),
            Transaction("t2", null, "fp2", "chk", peakDate, -1_000_000L, "Schwab Transfer", "ACH SCHWAB BROKERAGE", DefaultCategories.TRANSFERS, isTransfer = true),
        )
        // Market rallied from 100 on Jul 1 -> 125 on Oct 15 -> pulled back to 100 on Dec 13
        val prices = mapOf(
            "VTI" to mapOf(
                startDate.minusDays(2) to 100.0,
                startDate to 100.0,
                peakDate to 125.0,
                today to 100.0,
            ),
            "SPY" to mapOf(
                startDate.minusDays(2) to 100.0,
                startDate to 100.0,
                peakDate to 120.0,
                today to 100.0,
            ),
        )
        val adpStubs = mapOf(
            2026 to com.pocketvault.app.data.importer.AdpPaystubSummary(
                year = 2026,
                payDateIso = "2026-12-01",
                grossYtdCents = 15_000_000L,
                retirementYtdCents = 2_000_000L,
                employerMatchYtdCents = 1_000_000L,
            ),
        )

        val summary = FinanceAnalyticsEngine.computePortfolioSummary(
            accounts = accounts,
            holdings = holdings,
            snapshots = emptyList(),
            transactions = txs,
            referenceDate = today,
            categories = DefaultCategories.all,
            marketPricesBySymbol = prices,
            adpPaystubsByYear = adpStubs,
        )

        assertEquals(43_000_000L, summary.netWorthCents) // $430K today
        // 2024 transactions must not extend the chart before Jan 1, 2025
        assertFalse(summary.netWorthHistory.first().date.isBefore(LocalDate.of(2025, 1, 1)))
        val peakPt = summary.netWorthHistory.first { it.date == peakDate }
        val endPt = summary.netWorthHistory.last()
        assertEquals(today, endPt.date)
        assertEquals(43_000_000L, endPt.netWorthCents)
        // Peak on Oct 15 should be significantly higher than Dec 13 ($430K) due to +25% VTI / +20% SPY peak
        assertTrue("Expected Oct 15 peak > $500K, got ${peakPt.netWorthCents}", peakPt.netWorthCents > 50_000_000L)
        // Jul 1 should be lower than Dec 13 due to 401k contributions accumulated over Jul-Dec
        val startPt = summary.netWorthHistory.first { it.date == startDate }
        assertTrue("Expected Jul 1 < Dec 13 due to 401k contributions, got ${startPt.netWorthCents}", startPt.netWorthCents < endPt.netWorthCents)
    }

    @Test
    fun totalCompensationFinds401kContributionsWithTransferWordAndOutsideRetirementAccount() {
        val accounts = listOf(
            Account("ret1", null, "Savings Plan", "Empower", AccountType.INVESTMENT, 5_000_000L),
            Account("chk1", null, "Checking", "Capital One", AccountType.CHECKING, 1_000_000L),
        )
        val txs = listOf(
            Transaction("r1", null, "fr1", "ret1", LocalDate.of(2026, 2, 15), 85_000L, "Payroll Transfer", "401K PAYROLL TRANSFER", DefaultCategories.INVESTMENTS),
            Transaction("r2", null, "fr2", "ret1", LocalDate.of(2026, 2, 15), 42_500L, "Employer Match Transfer", "ER MATCH TRANSFER", DefaultCategories.INVESTMENTS),
            Transaction("r3", null, "fr3", "chk1", LocalDate.of(2026, 1, 15), 85_000L, "ADP RS", "ADP RS PRE-TAX DEFERRAL", DefaultCategories.INVESTMENTS),
        )
        val comp = FinanceAnalyticsEngine.computeTotalCompensation(txs, accounts, DefaultCategories.all, 2026)
        assertEquals(2, comp.employee401kItems.size)
        assertEquals(1, comp.employerMatchItems.size)
        assertEquals(170_000L, comp.employee401kCents)
        assertEquals(42_500L, comp.employerMatchCents)
    }

    @Test
    fun shoppingReturnsAreExcludedFromIncomeAndReduceShoppingSpend() {
        val ref = LocalDate.of(2026, 6, 20)
        val accts = listOf(Account("cc1", null, "Savor", "Capital One", AccountType.CREDIT_CARD, 0L))
        val txs = listOf(
            Transaction("p1", null, "fp1", "cc1", LocalDate.of(2026, 6, 1), 500_000L, "Employer Payroll", "PAYROLL", DefaultCategories.INCOME),
            Transaction("s1", null, "fs1", "cc1", LocalDate.of(2026, 6, 5), -20_000L, "Amazon", "AMAZON.COM", DefaultCategories.SHOPPING),
            Transaction("r1", null, "fr1", "cc1", LocalDate.of(2026, 6, 8), 7_500L, "Amazon Refund", "AMAZON RETURN", DefaultCategories.SHOPPING),
        )

        val breakdown = FinanceAnalyticsEngine.computeSpendingBreakdown(txs, DefaultCategories.all, Timeframe.MONTHLY, ref, accts)
        assertEquals(12_500L, breakdown.totalSpendCents) // $200 - $75 return = $125

        val cf = FinanceAnalyticsEngine.computeMonthlyCashFlow(txs, DefaultCategories.all, 1, ref, accts).single()
        assertEquals(500_000L, cf.incomeCents) // $75 return NOT counted as income
        assertEquals(12_500L, cf.expenseCents) // $75 return reduces expenses

        val comp = FinanceAnalyticsEngine.computeTotalCompensation(txs, accts, DefaultCategories.all, 2026)
        assertEquals(500_000L, comp.cashIncomeCents)
    }

    @Test
    fun partialEmployerMatchScalesToFullYtdUsingObservedMatchRatio() {
        val accounts = listOf(
            Account("ret1", null, "401k Plan", "ADP", AccountType.RETIREMENT, 10_000_000L),
        )
        // Only 3 months of SimpleFIN 401k transactions: $4,000 employee + $2,000 employer match (50% match)
        val txs = listOf(
            Transaction("e1", null, "fe1", "ret1", LocalDate.of(2026, 10, 1), 200_000L, "Pre-Tax 401k", "PRE-TAX 401K", DefaultCategories.INVESTMENTS),
            Transaction("m1", null, "fm1", "ret1", LocalDate.of(2026, 10, 1), 100_000L, "EMPLR CONTRIB", "QACA SH MATCH", DefaultCategories.INVESTMENTS),
            Transaction("e2", null, "fe2", "ret1", LocalDate.of(2026, 11, 1), 200_000L, "Pre-Tax 401k", "PRE-TAX 401K", DefaultCategories.INVESTMENTS),
            Transaction("m2", null, "fm2", "ret1", LocalDate.of(2026, 11, 1), 100_000L, "CO MATCH", "CO MATCH", DefaultCategories.INVESTMENTS),
        )
        val summary = FinanceAnalyticsEngine.computeTotalCompensation(txs, accounts, DefaultCategories.all, 2026)
        assertEquals(400_000L, summary.employee401kCents)
        assertEquals(200_000L, summary.employerMatchCents)

        // Full-year YTD 401(k) from ADP paystub / W-2 is $16,000 (4x the 3-month window)
        val estimate = FinanceAnalyticsEngine.resolveEffectiveEmployerMatch(
            summary = summary,
            projectedAdp = null,
            effective401kCents = 1_600_000L,
        )
        assertTrue(estimate.isProjectedFromPartialHistory)
        assertEquals(800_000L, estimate.totalMatchCents) // 50% of $16,000 = $8,000
    }

    @Test
    fun adpPaystubParserHandlesTwoColumnSideBySideLines() {
        val twoColText = """
            ADP EARNINGS STATEMENT
            Period Ending: 12/05/2026    Pay Date: 12/11/2026
            Gross Pay 5,000.00 124,000.00    Federal Income Tax 800.00 19,200.00
            401(k) Pre-Tax 650.00 16,250.00    ADP RS Employer Match 375.00 9,375.00
            Medical Pre-Tax 180.00 4,320.00    Net Pay 2,850.00 68,400.00
        """.trimIndent()
        val parsed = com.pocketvault.app.data.importer.AdpPaystubParser.parsePaystubText(twoColText, "adp_twocol.pdf")
        assertEquals("2026-12-11", parsed.payDateIso)
        assertEquals(12_400_000L, parsed.grossYtdCents)
        assertEquals(1_920_000L, parsed.taxesYtdCents)
        assertEquals(1_625_000L, parsed.retirementYtdCents)
        assertEquals(937_500L, parsed.employerMatchYtdCents)
        assertEquals(432_000L, parsed.benefitsYtdCents)
        assertEquals(6_840_000L, parsed.netPayYtdCents)
    }

    @Test
    fun resolveAnnualCompensationUsesImportedLighthouseAndFinishProsW2sWithoutDoubleCounting() {
        val accounts = listOf(
            Account("chk", null, "Checking", "Capital One", AccountType.CHECKING, 500_000L),
            Account("ret", null, "401k Plan", "ADP", AccountType.RETIREMENT, 5_000_000L),
        )
        val txs = listOf(
            Transaction("t1", null, "fp1", "chk", LocalDate.of(2025, 11, 15), 350_000L, "Lighthouse Payroll", "DIRECT DEP LIGHTHOUSE", DefaultCategories.INCOME),
            Transaction("t2", null, "fp2", "chk", LocalDate.of(2025, 11, 20), 180_000L, "Finish Pros Payroll", "FINISH PROS DIRECT DEP", DefaultCategories.INCOME),
            Transaction("t3", null, "fp3", "ret", LocalDate.of(2025, 11, 15), 75_000L, "Employee Deferral", "401K PRE-TAX CONTRIBUTION", DefaultCategories.INVESTMENTS),
            Transaction("t4", null, "fp4", "ret", LocalDate.of(2025, 11, 15), 37_500L, "Employer Match", "ADP RS EMPLOYER MATCH", DefaultCategories.INVESTMENTS),
        )
        val summary = FinanceAnalyticsEngine.computeTotalCompensation(txs, accounts, DefaultCategories.all, 2025)
        val lighthouseW2 = com.pocketvault.app.data.importer.TaxFormSummary(
            id = "w2_2025_lighthouse",
            formType = "W-2",
            taxYear = 2025,
            payerName = "LIGHTHOUSE INC",
            fileName = "lighthouse_2025_w2.pdf",
            grossWagesCents = 12_850_000L,
            box1WagesCents = 11_050_000L,
            federalTaxWithheldCents = 1_900_000L,
            stateTaxWithheldCents = 600_000L,
            retirement401kCents = 1_800_000L,
        )
        val finishProsW2 = com.pocketvault.app.data.importer.TaxFormSummary(
            id = "w2_2025_finishpros",
            formType = "W-2",
            taxYear = 2025,
            payerName = "FINISH PROS LLC",
            fileName = "finish_pros_2025_w2.pdf",
            grossWagesCents = 5_240_000L,
            box1WagesCents = 5_240_000L,
            federalTaxWithheldCents = 650_000L,
            stateTaxWithheldCents = 240_000L,
        )

        val resolved = FinanceAnalyticsEngine.resolveAnnualCompensation(
            summary = summary,
            projectedAdp = null,
            yearTaxForms = listOf(lighthouseW2, finishProsW2),
            finishProsManualOverrideCents = 0L,
        )

        assertTrue(resolved.hasPrimaryTaxForms)
        assertTrue(resolved.hasFinishProsTaxForms)
        assertEquals(12_850_000L, resolved.primaryGrossOrCashCents)
        assertEquals(12_850_000L, resolved.primaryTotalCompCents)
        assertEquals(1_800_000L, resolved.effective401kCents)
        assertEquals(5_240_000L, resolved.finishProsAnnualCompCents)
        assertEquals(890_000L, resolved.finishProsTaxesWithheldCents)
        // Combined household = Lighthouse W-2 + Finish Pros W-2 (no double-counting Finish Pros deposits)
        assertEquals(18_090_000L, resolved.householdTotalCompCents)
    }

    @Test
    fun taxFormParserDeduplicatesMultiCopyW2Box12AndParsesTwoColumnRows() {
        val copyBlock = """
            Form W-2 Wage and Tax Statement 2025
            c Employer's name, address, and ZIP code    1 Wages, tips, other compensation    2 Federal income tax withheld
            LIGHTHOUSE INC    100,000.00    18,000.00
            5 Medicare wages and tips    6 Medicare tax withheld
            115,000.00    1,667.50
            12a D 15,000.00
            12b W 3,200.00
            17 State income tax 4,500.00
        """.trimIndent()
        val fourUpPdfText = List(4) { copyBlock }.joinToString("\n\n")

        val parsed = com.pocketvault.app.data.importer.TaxFormParser.parseTaxFormText(fourUpPdfText, "lighthouse_w2_2025.pdf")
        assertEquals(2025, parsed.taxYear)
        assertEquals("LIGHTHOUSE INC", parsed.payerName)
        assertEquals(10_000_000L, parsed.box1WagesCents)
        assertEquals(1_500_000L, parsed.retirement401kCents)
        assertEquals(320_000L, parsed.benefitsHsaCents)
        assertEquals(11_500_000L, parsed.grossWagesCents)
    }

    @Test
    fun spendingBreakdownListsIncomeFor1m3m1yTimeframes() {
        val ref = LocalDate.of(2026, 6, 20)
        val accounts = listOf(
            Account("chk1", null, "Checking (...1111)", "Bank", AccountType.CHECKING, 500_000L),
            Account("inv1", null, "Brokerage (...2222)", "Charles Schwab", AccountType.INVESTMENT, 2_000_000L),
        )
        val txs = listOf(
            // Current month (1M)
            Transaction("i_jun", null, "fi_jun", "chk1", LocalDate.of(2026, 6, 15), 400_000L, "Employer Payroll", "PAYROLL", DefaultCategories.INCOME),
            Transaction("r_jun", null, "fr_jun", "chk1", LocalDate.of(2026, 6, 10), 5_000L, "Target Return", "TARGET REFUND", DefaultCategories.SHOPPING),
            Transaction("t_jun", null, "ft_jun", "chk1", LocalDate.of(2026, 6, 12), 100_000L, "Transfer In", "INTERNAL TRANSFER", DefaultCategories.TRANSFERS, isTransfer = true),
            Transaction("inv_jun", null, "finv_jun", "inv1", LocalDate.of(2026, 6, 14), 50_000L, "Dividend", "DIVIDEND", DefaultCategories.INCOME),
            // 2 months ago (in 3M and 1Y, not 1M)
            Transaction("i_apr", null, "fi_apr", "chk1", LocalDate.of(2026, 4, 15), 350_000L, "Employer Payroll", "PAYROLL", DefaultCategories.INCOME),
            // 8 months ago (in 1Y only)
            Transaction("i_oct", null, "fi_oct", "chk1", LocalDate.of(2025, 10, 15), 300_000L, "Bonus Deposit", "BONUS", DefaultCategories.INCOME),
            // 14 months ago (outside 1Y)
            Transaction("i_old", null, "fi_old", "chk1", LocalDate.of(2025, 4, 15), 250_000L, "Old Payroll", "PAYROLL", DefaultCategories.INCOME),
        )

        val m1 = FinanceAnalyticsEngine.computeSpendingBreakdown(txs, DefaultCategories.all, Timeframe.MONTHLY, ref, accounts)
        assertEquals(400_000L, m1.totalIncomeCents)
        assertEquals(listOf("i_jun"), m1.incomeTransactions.map { it.id })

        val m3 = FinanceAnalyticsEngine.computeSpendingBreakdown(txs, DefaultCategories.all, Timeframe.QUARTERLY, ref, accounts)
        assertEquals(750_000L, m3.totalIncomeCents)
        assertEquals(listOf("i_jun", "i_apr"), m3.incomeTransactions.map { it.id })

        val y1 = FinanceAnalyticsEngine.computeSpendingBreakdown(txs, DefaultCategories.all, Timeframe.YEARLY, ref, accounts)
        assertEquals(1_050_000L, y1.totalIncomeCents)
        assertEquals(listOf("i_jun", "i_apr", "i_oct"), y1.incomeTransactions.map { it.id })
    }

    @Test
    fun estimateAdpBreakdownFromPriorYearUsesPriorW2RatiosForCurrentYtdDeposits() {
        val txs2026 = listOf(
            Transaction("p1", null, "fp1", "chk", LocalDate.of(2026, 1, 15), 300_000L, "Lighthouse Payroll", "LIGHTHOUSE DIRECT DEP", DefaultCategories.INCOME),
            Transaction("p2", null, "fp2", "chk", LocalDate.of(2026, 1, 30), 300_000L, "Lighthouse Payroll", "LIGHTHOUSE DIRECT DEP", DefaultCategories.INCOME),
        )
        // Prior 2025 W-2: $100,000 gross, $25,000 taxes, $15,000 401k -> implied net = $60,000 (grossPerNet = 100/60 = 1.6667)
        val w2_2025 = com.pocketvault.app.data.importer.TaxFormSummary(
            id = "w2_2025",
            formType = "W-2",
            taxYear = 2025,
            payerName = "Lighthouse Inc",
            grossWagesCents = 10_000_000L,
            federalTaxWithheldCents = 1_800_000L,
            socialSecurityTaxCents = 400_000L,
            medicareTaxCents = 100_000L,
            stateTaxWithheldCents = 200_000L,
            retirement401kCents = 1_500_000L,
        )

        val est = FinanceAnalyticsEngine.estimateAdpBreakdownFromPriorYear(
            year = 2026,
            cashIncomeItems = txs2026,
            adpPaystubsByYear = emptyMap(),
            taxFormsByYear = mapOf(2025 to listOf(w2_2025)),
        )

        assertTrue(est != null)
        assertTrue(est!!.isEstimatedFromPriorYear)
        assertEquals("2025 W-2", est.estimatedSourceLabel)
        // $6,000 net deposits * (100k / 60k) = $10,000 gross, $2,500 taxes, $1,500 401(k)
        assertEquals(1_000_000L, est.grossCents)
        assertEquals(250_000L, est.taxesCents)
        assertEquals(150_000L, est.retirementCents)
    }

    @Test
    fun incomeSourceYearTotalIncludesTaxesAnd401kForPrimaryEmployer() {
        val accounts = listOf(
            Account("chk", null, "Checking", "Bank", AccountType.CHECKING, 500_000L),
        )
        val txs = listOf(
            Transaction("lh1", null, "flh1", "chk", LocalDate.of(2026, 2, 15), 320_000L, "Lighthouse", "LIGHTHOUSE DIRECT DEP", DefaultCategories.INCOME),
            Transaction("lh2", null, "flh2", "chk", LocalDate.of(2026, 3, 1), 320_000L, "Lighthouse", "LIGHTHOUSE DIRECT DEP", DefaultCategories.INCOME),
            Transaction("int1", null, "fint1", "chk", LocalDate.of(2026, 3, 1), 2_500L, "Interest Paid", "INTEREST PAYMENT", DefaultCategories.INCOME),
        )
        val adp2026 = com.pocketvault.app.data.importer.AdpPaystubSummary(
            year = 2026,
            payDateIso = "2026-03-01",
            grossYtdCents = 1_100_000L,
            taxesYtdCents = 280_000L,
            benefitsYtdCents = 40_000L,
            retirementYtdCents = 140_000L,
            employerMatchYtdCents = 60_000L,
            netPayYtdCents = 640_000L,
        )
        val summary2026 = FinanceAnalyticsEngine.computeTotalCompensation(txs, accounts, DefaultCategories.all, 2026)

        val primaryKey = FinanceAnalyticsEngine.identifyPrimaryEmployerSourceKey(
            groups = listOf(
                Triple("lighthouse", "Lighthouse", txs.take(2)),
                Triple("interestpaid", "Interest Paid", txs.drop(2)),
            ),
            taxFormsByYear = emptyMap(),
        )
        assertEquals("lighthouse", primaryKey)

        val primaryTotal = FinanceAnalyticsEngine.resolveIncomeSourceYearTotal(
            year = 2026,
            directDepositCents = 640_000L,
            isPrimaryEmployer = true,
            isFinishPros = false,
            yearSummary = summary2026,
            adpPaystubsByYear = mapOf(2026 to adp2026),
            taxFormsByYear = emptyMap(),
        )
        assertTrue(primaryTotal.isGrossAdjusted)
        assertEquals(1_100_000L, primaryTotal.displayTotalCents)
        assertEquals(280_000L, primaryTotal.taxesCents)
        assertEquals(140_000L, primaryTotal.retirement401kCents)
        assertEquals("ADP Paystub", primaryTotal.sourceNote)

        val interestTotal = FinanceAnalyticsEngine.resolveIncomeSourceYearTotal(
            year = 2026,
            directDepositCents = 2_500L,
            isPrimaryEmployer = false,
            isFinishPros = false,
            yearSummary = summary2026,
            adpPaystubsByYear = mapOf(2026 to adp2026),
            taxFormsByYear = emptyMap(),
        )
        assertFalse(interestTotal.isGrossAdjusted)
        assertEquals(2_500L, interestTotal.displayTotalCents)
    }

    @Test
    fun netWorthBackfillDoesNotInflateJan2025FromExpenseOnlyMonthsOrUnmarkedTransfers() {
        val accounts = listOf(
            Account("chk", null, "Checking", "Bank", AccountType.CHECKING, 2_000_000L), // $20,000
            Account("sav", null, "High Yield Savings", "Bank", AccountType.SAVINGS, 3_000_000L), // $30,000
            Account("cc", null, "Rewards Card", "CardBank", AccountType.CREDIT_CARD, 200_000L), // -$2,000
        )
        // Credit card CSV starts in Jan 2025 (expenses only), while checking payroll starts in Apr 2025
        val txs = listOf(
            Transaction("cc_jan", null, "fcc1", "cc", LocalDate.of(2025, 1, 15), -400_000L, "Groceries", "GROCERIES", DefaultCategories.GROCERIES),
            Transaction("cc_feb", null, "fcc2", "cc", LocalDate.of(2025, 2, 15), -400_000L, "Travel", "TRAVEL", DefaultCategories.TRAVEL),
            Transaction("cc_mar", null, "fcc3", "cc", LocalDate.of(2025, 3, 15), -400_000L, "Shopping", "SHOPPING", DefaultCategories.SHOPPING),
            // Checking starts Apr 2025 with income + unmarked transfer to savings
            Transaction("pay_apr", null, "fpay1", "chk", LocalDate.of(2025, 4, 15), 500_000L, "Employer Payroll", "PAYROLL", DefaultCategories.INCOME),
            Transaction("cc_apr", null, "fcc4", "cc", LocalDate.of(2025, 4, 18), -300_000L, "Dining", "DINING", DefaultCategories.DINING),
            Transaction("xfer_out", null, "fx1", "chk", LocalDate.of(2025, 4, 20), -800_000L, "Bank Move", "ACH DEBIT", DefaultCategories.UNCATEGORIZED),
            Transaction("xfer_in", null, "fx2", "sav", LocalDate.of(2025, 4, 21), 800_000L, "Bank Move", "ACH CREDIT", DefaultCategories.UNCATEGORIZED),
        )

        val summary = FinanceAnalyticsEngine.computePortfolioSummary(
            accounts = accounts,
            holdings = emptyList(),
            snapshots = emptyList(),
            transactions = txs,
            referenceDate = LocalDate.of(2025, 5, 1),
            categories = DefaultCategories.all,
        )

        // Net worth on May 1 is $20k + $30k - $2k = $48k.
        // Only Apr's balanced cash flow (+$5k - $3k = +$2k) should walk backward -> $46k.
        // Jan-Mar expense-only credit card charges (-$12k) and the unmarked $8k transfer pair must NOT inflate Jan 2025.
        val janPt = summary.netWorthHistory.first()
        val endPt = summary.netWorthHistory.last()
        assertEquals(4_800_000L, endPt.netWorthCents)
        assertEquals(4_600_000L, janPt.netWorthCents)
    }

    @Test
    fun retirementAccountWithHoldingsStepsDown401kContributionsWalkingBackward() {
        val accounts = listOf(
            Account("k401", null, "ADP 401k", "ADP", AccountType.RETIREMENT, 10_000_000L), // $100,000
        )
        val holdings = listOf(
            com.pocketvault.app.data.model.Holding(
                id = "h1",
                accountId = "k401",
                symbol = "VTI",
                name = "Vanguard Total Stock",
                shares = 100.0,
                marketValueCents = 10_000_000L,
            ),
        )
        // Flat market prices so only 401(k) contributions affect the historical value
        val flatPrices = mapOf(
            "VTI" to mapOf(
                LocalDate.of(2025, 1, 1) to 100.0,
                LocalDate.of(2025, 12, 31) to 100.0,
            ),
            "SPY" to mapOf(
                LocalDate.of(2025, 1, 1) to 100.0,
                LocalDate.of(2025, 12, 31) to 100.0,
            ),
        )
        val adp2025 = com.pocketvault.app.data.importer.AdpPaystubSummary(
            year = 2025,
            payDateIso = "2025-12-31",
            grossYtdCents = 12_000_000L,
            retirementYtdCents = 1_500_000L, // $15k employee
            employerMatchYtdCents = 500_000L, // $5k match -> $20k total/yr
        )

        val summary = FinanceAnalyticsEngine.computePortfolioSummary(
            accounts = accounts,
            holdings = holdings,
            snapshots = emptyList(),
            transactions = emptyList(),
            referenceDate = LocalDate.of(2025, 12, 31),
            categories = DefaultCategories.all,
            marketPricesBySymbol = flatPrices,
            adpPaystubsByYear = mapOf(2025 to adp2025),
        )

        val startPt = summary.netWorthHistory.first { it.date == LocalDate.of(2025, 1, 1) }
        val endPt = summary.netWorthHistory.last()
        assertEquals(10_000_000L, endPt.netWorthCents)
        // Jan 1, 2025 should be ~$80,000 ($100k - $20k annual contributions), NOT $100,000
        assertTrue("Expected Jan 1 401k near $80k, got ${startPt.netWorthCents}", startPt.netWorthCents in 7_950_000L..8_050_000L)
    }

    @Test
    fun recurringChargesDeduplicatesImportedSfbInsuranceIntoLinkedSouthernFarmBureau() {
        val accounts = listOf(
            Account("cap8498", "sfin_8498", "Capital One (...8498)", "Capital One", AccountType.CREDIT_CARD, 100_000L),
            Account("cap0428", null, "Capital One (...0428)", "Capital One", AccountType.CREDIT_CARD, 0L),
        )
        val txs = listOf(
            // Linked SimpleFIN account (Capital One ....8498)
            Transaction("l1", "sfin_tx_1", "fl1", "cap8498", LocalDate.of(2026, 10, 3), -19_110L, "Southern Farm Bureau", "SOUTHERN FARM BUREAU", DefaultCategories.INSURANCE),
            Transaction("l2", "sfin_tx_2", "fl2", "cap8498", LocalDate.of(2026, 11, 3), -19_110L, "Southern Farm Bureau", "SOUTHERN FARM BUREAU", DefaultCategories.INSURANCE),
            Transaction("l3", "sfin_tx_3", "fl3", "cap8498", LocalDate.of(2026, 12, 3), -19_110L, "Southern Farm Bureau", "SOUTHERN FARM BUREAU", DefaultCategories.INSURANCE),
            // Document-imported account (Capital One ....0428)
            Transaction("c1", null, "fc1", "cap0428", LocalDate.of(2026, 9, 4), -19_110L, "Sfb-farm Bureau Ins.prem", "SFB-FARM BUREAU INS.PREM", DefaultCategories.INSURANCE, importBatchId = "batch1"),
            Transaction("c2", null, "fc2", "cap0428", LocalDate.of(2026, 10, 4), -19_110L, "Sfb-farm Bureau Ins.prem", "SFB-FARM BUREAU INS.PREM", DefaultCategories.INSURANCE, importBatchId = "batch1"),
            Transaction("c3", null, "fc3", "cap0428", LocalDate.of(2026, 11, 4), -19_110L, "Sfb-farm Bureau Ins.prem", "SFB-FARM BUREAU INS.PREM", DefaultCategories.INSURANCE, importBatchId = "batch1"),
        )

        // Ensure unrelated insurers don't collide on "insurance"
        assertFalse(FinanceAnalyticsEngine.keysRepresentSameMerchant("geicoinsurance", "statefarminsurance"))
        assertTrue(FinanceAnalyticsEngine.keysRepresentSameMerchant("southernfarmbureau", "sfbfarmbureauinsprem"))

        val recurring = FinanceAnalyticsEngine.detectRecurringCharges(txs, DefaultCategories.all, accounts)
        assertEquals(1, recurring.monthly.size)
        val item = recurring.monthly.first()
        assertEquals("Southern Farm Bureau", item.merchant)
        assertTrue(item.accountLabel?.contains("8498") == true)
        assertEquals(19_110L, item.latestAmountCents)
        assertEquals(4, item.occurrenceCount) // Sep (from CSV) + Oct, Nov, Dec (from linked SimpleFIN; Oct & Nov CSV dupes dropped)
    }

    @Test
    fun duplicateDetectionCatchesIdenticalAmountSimilarNameMatrixWithoutFalsePositives() {
        val accounts = listOf(
            Account("linked_acct", "sfin_1", "Capital One (...8498)", "Capital One", AccountType.CREDIT_CARD, 100_000L),
            Account("csv_acct", null, "Capital One (...0428)", "Capital One", AccountType.CREDIT_CARD, 0L),
        )

        // Matrix of real-world SimpleFIN vs CSV/PDF statement naming variants with identical amounts
        data class DuplicatePair(
            val linkedName: String,
            val importedName: String,
            val amountCents: Long,
            val categoryId: String,
        )

        val pairs = listOf(
            DuplicatePair("Southern Farm Bureau", "Sfb-farm Bureau Ins.prem", -19_110L, DefaultCategories.INSURANCE),
            DuplicatePair("Duke Energy", "DE-Duke Engy Bill", -14_820L, DefaultCategories.UTILITIES),
            DuplicatePair("State Farm Auto", "SF-State Farm Ins Prem", -12_450L, DefaultCategories.INSURANCE),
            DuplicatePair("GEICO Auto", "GEICO *Ins Prem", -11_200L, DefaultCategories.INSURANCE),
            DuplicatePair("Planet Fitness", "PF*Planet Fit Club", -2_499L, DefaultCategories.SUBSCRIPTIONS),
            DuplicatePair("Spectrum Internet", "CHTR*Spectrum Bill", -7_999L, DefaultCategories.UTILITIES),
            DuplicatePair("YouTube Premium", "GOOGLE *YouTubePremium", -1_399L, DefaultCategories.SUBSCRIPTIONS),
            DuplicatePair("Verizon Wireless", "VZWRLSS*My Vz Wb", -9_450L, DefaultCategories.UTILITIES),
            DuplicatePair("Spotify USA", "SPOTIFY P12345678", -1_199L, DefaultCategories.SUBSCRIPTIONS),
            DuplicatePair("Hulu", "HULU 877-824-4858", -1_799L, DefaultCategories.SUBSCRIPTIONS),
        )

        val allTxs = mutableListOf<Transaction>()
        pairs.forEachIndexed { idx, p ->
            // 3 monthly linked charges + 3 monthly imported charges (1 day apart)
            for (month in 10..12) {
                allTxs += Transaction(
                    id = "lk_${idx}_$month",
                    externalId = "ext_${idx}_$month",
                    fingerprint = "flk_${idx}_$month",
                    accountId = "linked_acct",
                    postedDate = LocalDate.of(2026, month, 3),
                    amountCents = p.amountCents,
                    merchant = p.linkedName,
                    rawDescription = p.linkedName.uppercase(),
                    categoryId = p.categoryId,
                )
                allTxs += Transaction(
                    id = "imp_${idx}_$month",
                    externalId = null,
                    fingerprint = "fimp_${idx}_$month",
                    accountId = "csv_acct",
                    postedDate = LocalDate.of(2026, month, 4),
                    amountCents = p.amountCents,
                    merchant = p.importedName,
                    rawDescription = p.importedName.uppercase(),
                    categoryId = p.categoryId,
                    importBatchId = "batch_csv",
                )
            }
        }

        // Negative control: two genuinely different linked subscriptions with the exact same $15.99 amount
        for (month in 10..12) {
            allTxs += Transaction("neg_nf_$month", "ext_nf_$month", "fnf_$month", "linked_acct", LocalDate.of(2026, month, 10), -1_599L, "Netflix", "NETFLIX.COM", DefaultCategories.SUBSCRIPTIONS)
            allTxs += Transaction("neg_hb_$month", "ext_hb_$month", "fhb_$month", "linked_acct", LocalDate.of(2026, month, 11), -1_599L, "Max Streaming", "HBO MAX", DefaultCategories.SUBSCRIPTIONS)
        }

        val recurring = FinanceAnalyticsEngine.detectRecurringCharges(allTxs, DefaultCategories.all, accounts)
        // Expect exactly pairs.size (10 merged) + 2 distinct negative controls = 12 recurring charges
        assertEquals(pairs.size + 2, recurring.monthly.size)
        // Every merged pair must keep the linked merchant name (never the CSV-imported alias)
        val detectedNames = recurring.monthly.map { it.merchant }.toSet()
        for (p in pairs) {
            assertTrue(
                "Expected linked merchant '${p.linkedName}' in $detectedNames",
                detectedNames.any { it.equals(p.linkedName, ignoreCase = true) },
            )
            assertFalse(
                "Imported duplicate '${p.importedName}' should not appear separately in $detectedNames",
                detectedNames.any { it.equals(p.importedName, ignoreCase = true) },
            )
        }
        assertTrue("Netflix" in detectedNames)
        assertTrue("Max Streaming" in detectedNames)
    }

    @Test
    fun unlockAnalyticsCompleteQuicklyOnLargeTransactionHistory() {
        val accounts = listOf(
            Account("chk", "s1", "Checking", "Bank", AccountType.CHECKING, 1_000_000L),
            Account("cc", "s2", "Card", "Bank", AccountType.CREDIT_CARD, 200_000L),
        )
        val txs = (0 until 1500).map { i ->
            Transaction(
                id = "tx_$i",
                externalId = if (i % 2 == 0) "ext_$i" else null,
                fingerprint = "fp_$i",
                accountId = if (i % 3 == 0) "chk" else "cc",
                postedDate = LocalDate.of(2025, 1, 1).plusDays((i % 700).toLong()),
                amountCents = if (i % 20 == 0) 350_000L else -((i % 97 + 10) * 100L),
                merchant = "Merchant Name Number ${i % 600} Store",
                rawDescription = "POS DEBIT MERCHANT NAME NUMBER ${i % 600} STORE",
                categoryId = DefaultCategories.SHOPPING,
                importBatchId = if (i % 2 == 1) "b1" else null,
            )
        }

        val startMs = System.currentTimeMillis()
        FinanceAnalyticsEngine.detectRecurringCharges(txs, DefaultCategories.all, accounts)
        FinanceAnalyticsEngine.computePortfolioSummary(
            accounts = accounts,
            holdings = emptyList(),
            snapshots = emptyList(),
            transactions = txs,
            referenceDate = LocalDate.of(2026, 12, 25),
            categories = DefaultCategories.all,
        )
        val elapsedMs = System.currentTimeMillis() - startMs
        assertTrue("Unlock analytics took too long: ${elapsedMs}ms", elapsedMs < 2_000L)
    }

    @Test
    fun daycareRecurringDetectedTopMerchantsMergesCfcuW2ParsesUncommadAndFinishProsUses1676Tax() {
        val accounts = listOf(
            Account("chk", "s1", "Checking", "Bank", AccountType.CHECKING, 1_000_000L),
        )
        // 1. Weekly daycare (Harps Mill) + monthly CFCU variants in Top Merchants
        val txs = listOf(
            Transaction("d1", "e1", "fd1", "chk", LocalDate.of(2026, 11, 20), -35_000L, "Harps Mill Creative School", "HARPS MILL", DefaultCategories.PERSONAL),
            Transaction("d2", "e2", "fd2", "chk", LocalDate.of(2026, 11, 27), -35_000L, "Harps Mill Creative School", "HARPS MILL", DefaultCategories.PERSONAL),
            Transaction("d3", "e3", "fd3", "chk", LocalDate.of(2026, 12, 4), -45_000L, "Harps Mill Creative School", "HARPS MILL", DefaultCategories.PERSONAL), // registration fee bump
            Transaction("d4", "e4", "fd4", "chk", LocalDate.of(2026, 12, 11), -35_000L, "Harps Mill Creative School", "HARPS MILL", DefaultCategories.PERSONAL),
            Transaction("d5", "e5", "fd5", "chk", LocalDate.of(2026, 12, 18), -35_000L, "Harps Mill Creative School", "HARPS MILL", DefaultCategories.PERSONAL),
            Transaction("cf1", "e6", "fc1", "chk", LocalDate.of(2026, 12, 1), -40_000L, "CFCU", "CFCU", DefaultCategories.PERSONAL),
            Transaction("cf2", "e7", "fc2", "chk", LocalDate.of(2026, 12, 5), -30_000L, "CFCU Auto Loan", "CFCU AUTO LOAN", DefaultCategories.PERSONAL),
            Transaction("cf3", "e8", "fc3", "chk", LocalDate.of(2026, 12, 10), -20_000L, "Withdrawal from CFCU Loan", "ACH WITHDRAWAL CFCU LOAN", DefaultCategories.PERSONAL),
        )

        val recurring = FinanceAnalyticsEngine.detectRecurringCharges(txs, DefaultCategories.all, accounts)
        val daycare = recurring.monthly.firstOrNull { it.merchant.contains("Harps Mill", ignoreCase = true) }
        assertTrue("Expected Harps Mill daycare in recurring charges: ${recurring.monthly}", daycare != null)
        assertEquals(35_000L * 52L, daycare!!.estimatedAnnualCents)

        // 2. Top Merchants merges all 3 CFCU variants into a single entry
        val breakdown = FinanceAnalyticsEngine.computeSpendingBreakdown(
            transactions = txs,
            categories = DefaultCategories.all,
            timeframe = Timeframe.MONTHLY,
            referenceDate = LocalDate.of(2026, 12, 25),
            accounts = accounts,
        )
        val cfcuEntries = breakdown.topMerchants.filter { it.merchant.contains("cfcu", ignoreCase = true) }
        assertEquals(1, cfcuEntries.size)
        assertEquals(90_000L, cfcuEntries.first().totalCents)
        assertEquals(3, cfcuEntries.first().transactionCount)

        // 3. W-2 parser handles uncommad amounts (e.g. 128500.00) and wrapped headers
        val uncommadW2 = """
            Form W-2 Wage and Tax Statement 2025
            c Employer's name, address, and ZIP code
            LIGHTHOUSE INC
            1 Wages, tips, other
            compensation   2 Federal income tax withheld
            110000.00   19200.00
            3 Social security wages   4 Social security tax withheld
            128500.00   7967.00
            5 Medicare wages and tips   6 Medicare tax withheld
            128500.00   1863.25
            12a D 18500.00
            16 State wages, tips, etc.   17 State income tax
            110000.00   4972.50
        """.trimIndent()
        val parsedW2 = com.pocketvault.app.data.importer.TaxFormParser.parseTaxFormText(uncommadW2, "w2_2025.pdf")
        assertEquals(2025, parsedW2.taxYear)
        assertEquals("LIGHTHOUSE INC", parsedW2.payerName)
        assertEquals(11_000_000L, parsedW2.box1WagesCents)
        assertEquals(12_850_000L, parsedW2.grossWagesCents)
        assertEquals(1_920_000L, parsedW2.federalTaxWithheldCents)
        assertEquals(796_700L, parsedW2.socialSecurityTaxCents)
        assertEquals(186_325L, parsedW2.medicareTaxCents)
        assertEquals(497_250L, parsedW2.stateTaxWithheldCents)
        assertEquals(1_850_000L, parsedW2.retirement401kCents)

        // 4. Finish Pros 16.76% assumed tax withholding
        val emptySummary = com.pocketvault.app.domain.analytics.TotalCompensationSummary(year = 2026)
        val resolved = FinanceAnalyticsEngine.resolveAnnualCompensation(
            summary = emptySummary,
            projectedAdp = null,
            yearTaxForms = emptyList(),
            finishProsManualOverrideCents = 5_500_000L, // $55,000
        )
        assertEquals(921_800L, resolved.finishProsTaxesWithheldCents) // 16.76% of $55,000 = $9,218.00

        val fpSourceYear = FinanceAnalyticsEngine.resolveIncomeSourceYearTotal(
            year = 2026,
            directDepositCents = 832_400L, // net after 16.76% tax on $10,000
            isPrimaryEmployer = false,
            isFinishPros = true,
            yearSummary = emptySummary,
            adpPaystubsByYear = emptyMap(),
            taxFormsByYear = emptyMap(),
        )
        assertTrue(fpSourceYear.isGrossAdjusted)
        assertEquals(1_000_000L, fpSourceYear.displayTotalCents)
        assertEquals(167_600L, fpSourceYear.taxesCents)
    }

    @Test
    fun twoW2sWithoutFinishProsInPayerNameDoNotDoubleCountCombinedHouseholdComp() {
        val accounts = listOf(
            Account("chk", null, "Checking", "Bank", AccountType.CHECKING, 500_000L),
        )
        val txs = listOf(
            Transaction("t1", null, "fp1", "chk", LocalDate.of(2025, 11, 15), 350_000L, "Primary Payroll", "PAYROLL", DefaultCategories.INCOME),
            Transaction("t2", null, "fp2", "chk", LocalDate.of(2025, 11, 20), 180_000L, "Finish Pros", "FINISH PROS PAYROLL", DefaultCategories.INCOME),
        )
        val summary = FinanceAnalyticsEngine.computeTotalCompensation(txs, accounts, DefaultCategories.all, 2025)

        // Neither W-2 has "Finish Pros" in payerName/fileName (e.g. legal entity name on W-2)
        val primaryW2 = com.pocketvault.app.data.importer.TaxFormSummary(
            id = "w2_2025_a",
            formType = "W-2",
            taxYear = 2025,
            payerName = "Lighthouse Inc",
            grossWagesCents = 13_000_000L, // $130,000
            federalTaxWithheldCents = 2_000_000L,
            retirement401kCents = 1_800_000L,
        )
        val secondW2 = com.pocketvault.app.data.importer.TaxFormSummary(
            id = "w2_2025_b",
            formType = "W-2",
            taxYear = 2025,
            payerName = "FP Holdings LLC", // doesn't literally contain "finish pros"
            grossWagesCents = 5_200_000L, // $52,000, no 401k/benefits
            federalTaxWithheldCents = 700_000L,
            stateTaxWithheldCents = 200_000L,
        )

        val resolved = FinanceAnalyticsEngine.resolveAnnualCompensation(
            summary = summary,
            projectedAdp = null,
            yearTaxForms = listOf(primaryW2, secondW2),
            finishProsManualOverrideCents = 5_500_000L,
        )

        assertTrue(resolved.hasPrimaryTaxForms)
        assertTrue(resolved.hasFinishProsTaxForms)
        assertEquals(13_000_000L, resolved.primaryTotalCompCents)
        assertEquals(5_200_000L, resolved.finishProsAnnualCompCents)
        assertEquals(900_000L, resolved.finishProsTaxesWithheldCents)
        // Combined must be $130k + $52k = $182k (NEVER $182k + Finish Pros deposits/override)
        assertEquals(18_200_000L, resolved.householdTotalCompCents)
        // Net income after taxes & benefits keeps 401(k) inside:
        // Lighthouse: $130k - $20k taxes - $0 benefits = $110k (includes $18k 401k)
        // Finish Pros: $52k - $9k taxes = $43k
        // Combined: $153k net after taxes, $29k combined taxes
        assertEquals(2_000_000L, resolved.primaryTaxesCents)
        assertEquals(11_000_000L, resolved.primaryNetAfterTaxesCents)
        assertEquals(4_300_000L, resolved.finishProsNetAfterTaxesCents)
        assertEquals(2_900_000L, resolved.combinedTaxesCents)
        assertEquals(15_300_000L, resolved.combinedNetAfterTaxesCents)
    }

    @Test
    fun netWorthExtrapolatesMissingJanToJunPrimaryAndJanToAugFinishPros2025Income() {
        val accounts = listOf(
            Account("chk", null, "Checking", "Bank", AccountType.CHECKING, 5_000_000L), // $50,000 today
        )
        val txs = mutableListOf<Transaction>()
        // Monthly expenses of $6,800 across all 12 months of 2025
        for (m in 1..12) {
            txs += Transaction("exp_$m", null, "fexp_$m", "chk", LocalDate.of(2025, m, 15), -680_000L, "Living Expenses", "EXPENSES", DefaultCategories.SHOPPING)
        }
        // Small non-payroll deposit in Jan so monthsWithIncome wouldn't skip Jan-Jun
        txs += Transaction("misc_jan", null, "fmisc1", "chk", LocalDate.of(2025, 1, 10), 25_000L, "Rebate Check", "REBATE", DefaultCategories.INCOME)

        // Primary payroll ($1,900 biweekly) only starts July 4, 2025 (missing Jan-Jun)
        var d = LocalDate.of(2025, 7, 4)
        var idx = 0
        while (d.year == 2025) {
            txs += Transaction("lh_$idx", null, "flh_$idx", "chk", d, 190_000L, "Lighthouse Payroll", "LIGHTHOUSE DIRECT DEP", DefaultCategories.INCOME)
            d = d.plusDays(14)
            idx++
        }
        // Finish Pros ($1,500 biweekly) only starts Sept 5, 2025 (missing Jan-Aug)
        var fpDate = LocalDate.of(2025, 9, 5)
        var fpIdx = 0
        while (fpDate.year == 2025) {
            txs += Transaction("fp_$fpIdx", null, "ffp_$fpIdx", "chk", fpDate, 150_000L, "Finish Pros", "FINISH PROS PAYROLL", DefaultCategories.INCOME)
            fpDate = fpDate.plusDays(14)
            fpIdx++
        }

        val summary = FinanceAnalyticsEngine.computePortfolioSummary(
            accounts = accounts,
            holdings = emptyList(),
            snapshots = emptyList(),
            transactions = txs,
            referenceDate = LocalDate.of(2025, 12, 31),
            categories = DefaultCategories.all,
        )

        val janPt = summary.netWorthHistory.first()
        val aprPt = summary.netWorthHistory.first { it.date == LocalDate.of(2025, 4, 15) }
        val endPt = summary.netWorthHistory.last()
        assertEquals(5_000_000L, endPt.netWorthCents)
        // With ~$1,900 biweekly Primary + ~$1,500 biweekly Finish Pros (~$7,367/mo) vs $6,800/mo expenses,
        // Jan 1 -> Apr 15 should NOT show a massive false wealth drop (drop must be < $5,000, not $25k-$80k!)
        val janToAprDelta = aprPt.netWorthCents - janPt.netWorthCents
        assertTrue(
            "Expected no false Jan->Apr drop, got delta=$janToAprDelta (jan=${janPt.netWorthCents}, apr=${aprPt.netWorthCents})",
            janToAprDelta > -500_000L,
        )
        // Cash & Debt must never drift negative when current cash is positive
        assertTrue(summary.netWorthHistory.all { (it.cashDebtCents ?: 0L) >= 0L })

        // Verify Income by Source list receives extrapolated Jan-Jun Primary ($1,900) and Jan-Aug Finish Pros ($1,500) entries
        val synth = FinanceAnalyticsEngine.buildExtrapolated2025PayrollTransactions(txs, DefaultCategories.all.associateBy { it.id })
        val synthPrimary = synth.filter { it.id.startsWith("est_2025_primary_") }
        val synthFp = synth.filter { it.id.startsWith("est_2025_fp_") }
        assertTrue("Expected Jan-Jun primary extrapolated entries, got ${synthPrimary.size}", synthPrimary.size >= 12)
        assertTrue(synthPrimary.all { it.amountCents == 190_000L && it.postedDate.isBefore(LocalDate.of(2025, 7, 1)) })
        assertTrue("Expected Jan-Aug Finish Pros extrapolated entries, got ${synthFp.size}", synthFp.size >= 16)
        assertTrue(synthFp.all { it.amountCents == 150_000L && it.postedDate.isBefore(LocalDate.of(2025, 9, 1)) })
    }

    @Test
    fun adpPaystubParserHandlesSinglePeriodTopSummaryNcIncomeTaxWageLinesAndPercentages() {
        val realAdpText = """
            Earnings Statement
            Period Ending: 12/12/2026    Pay Date: 12/18/2026
            Summary (This Period)
            Gross Pay $5,000.00
            Taxes -$1,420.00
            Retirement -$650.00
            Benefits -$180.00
            Earnings         Rate     Hours     This Period     Year to Date
            Regular          62.50    80.00     5,000.00        125,000.00
            Gross Pay                           5,000.00        125,000.00
            Statutory Taxes                     This Period     Year to Date
            Federal Income Tax                  -800.00         19,200.00
            Social Security Tax                 -310.00          7,750.00
            Medicare Tax                         -72.50          1,812.50
            NC Income Tax                       -237.50          5,700.00
            Medicare Wages                      5,000.00        125,000.00
            Deductions                          This Period     Year to Date
            401(k) Pre-Tax   6.00%              -650.00         16,250.00   ADP RS Employer Match  375.00  9,375.00
            401(k) Eligible Wages               5,000.00        125,000.00
            Medical Pre-Tax                     -180.00          4,320.00
            Net Pay                             2,750.00        70,000.00
        """.trimIndent()

        val parsed = com.pocketvault.app.data.importer.AdpPaystubParser.parsePaystubText(realAdpText, "adp_2026.pdf")
        assertEquals(2026, parsed.year)
        assertEquals(12_500_000L, parsed.grossYtdCents)
        // Taxes = 19,200 + 7,750 + 1,812.50 + 5,700 = 34,462.50 (excludes Medicare Wages 125,000 & ignores single-period Taxes 1,420)
        assertEquals(3_446_250L, parsed.taxesYtdCents)
        // 401(k) = 16,250 (excludes 401(k) Eligible Wages 125,000 & ignores 6.00% and single-period Retirement 650)
        assertEquals(1_625_000L, parsed.retirementYtdCents)
        assertEquals(937_500L, parsed.employerMatchYtdCents)
        assertEquals(432_000L, parsed.benefitsYtdCents)
    }

    @Test
    fun adpPaystubParserHandlesMobileYtdScreenshotOcrText() {
        val adpMobileScreenshotOcr = """
            2026 YTD
            Gross Pay   $128,450.25
            Take Home   $72,110.00
            Taxes   $35,200.50
            Benefits   $4,890.00
            Retirement   $16,249.75
            ADP RS Employer Match   $9,120.00
        """.trimIndent()

        val parsed = com.pocketvault.app.data.importer.AdpPaystubParser.parsePaystubText(
            adpMobileScreenshotOcr,
            "adp_ytd_screenshot.png",
        )
        assertEquals(2026, parsed.year)
        assertEquals(12_845_025L, parsed.grossYtdCents)
        assertEquals(7_211_000L, parsed.netPayYtdCents)
        assertEquals(3_520_050L, parsed.taxesYtdCents)
        assertEquals(489_000L, parsed.benefitsYtdCents)
        assertEquals(1_624_975L, parsed.retirementYtdCents)
        assertEquals(912_000L, parsed.employerMatchYtdCents)
    }
}
