package com.pocketvault.app.data.categorizer

import com.pocketvault.app.data.model.CategoryRule
import com.pocketvault.app.data.model.DefaultCategories
import com.pocketvault.app.data.model.RuleMatchType
import java.util.Locale

data class CategorizationResult(
    val categoryId: String,
    val isTransfer: Boolean,
    val matchedRuleName: String? = null,
)

/**
 * 100% offline rule-based transaction categorizer.
 * Evaluates user-created rules first (sorted by priority), then built-in US merchant rules.
 */
object RulesCategorizer {

    val builtInRules: List<CategoryRule> = listOf(
        // Transfers & Credit Card Payments (checked first so they don't count as spending)
        rule("r_xfer_cc", "Credit Card Payment", "credit card payment|autopay payment|chase card serv|amex epayment|citi card online|payment thank you|online transfer|zelle transfer|venmo cashout|ach transfer", DefaultCategories.TRANSFERS, 95, RuleMatchType.REGEX),
        rule("r_inv_contrib", "Investment Contribution", "vanguard buy|fidelity brokerage|schwab brokerage|401k|ira contribution|robinhood|wealthfront|betterment", DefaultCategories.INVESTMENTS, 92, RuleMatchType.REGEX),

        // Income
        rule("r_inc_pay", "Payroll / Direct Deposit", "payroll|direct dep|salary|adp pay|gusto|workday|dividend|interest paid", DefaultCategories.INCOME, 90, RuleMatchType.REGEX),

        // Groceries
        rule("r_groc", "Groceries", "whole foods|trader joe|kroger|publix|safeway|aldi|wegmans|heb |sprouts|costco whse|sam's club|market basket|giant food|stop & shop|meijer|winco|fresh market", DefaultCategories.GROCERIES, 80, RuleMatchType.REGEX),

        // Dining & Coffee
        rule("r_dine", "Dining & Coffee", "starbucks|dunkin|chipotle|panera|sweetgreen|chick-fil-a|mcdonald|doordash|uber eats|grubhub|cava |shake shack|olive garden|coffee|cafe|bakery|pizza|sushi|taco|restaurant|bistro|grill|bar &", DefaultCategories.DINING, 78, RuleMatchType.REGEX),

        // Subscriptions
        rule("r_subs", "Subscriptions", "netflix|spotify|hulu|disney\\+|disney plus|apple\\.com/bill|icloud|youtube premium|amazon prime|chatgpt|openai|nytimes|wsj|audible|dropbox|adobe|microsoft 365|peloton|planet fitness|gym|peacock|max\\.com|paramount", DefaultCategories.SUBSCRIPTIONS, 82, RuleMatchType.REGEX),

        // Utilities & Internet
        rule("r_util", "Utilities & Internet", "comcast|xfinity|verizon|at&t|t-mobile|spectrum|cox comm|google fiber|duke energy|pg&e|con edison|electric|water bill|city water|gas company|utility|sewer|trash", DefaultCategories.UTILITIES, 80, RuleMatchType.REGEX),

        // Housing
        rule("r_house", "Housing & Rent", "rent |apartment|mortgage|hoa |property mgmt|avalon|greystar|equity residential", DefaultCategories.HOUSING, 80, RuleMatchType.REGEX),

        // Insurance
        rule("r_ins", "Insurance", "geico|state farm|progressive|allstate|liberty mutual|usaa ins|lemonade ins|insurance", DefaultCategories.INSURANCE, 80, RuleMatchType.REGEX),

        // Gas & Transit
        rule("r_trans", "Gas & Transit", "shell |chevron|exxon|mobil|bp |sunoco|wawa|sheetz|circle k|speedway|uber trip|lyft|parking|ezpass|toll|metro|transit|mta |bart |amtrak|tesla supercharger|chargepoint", DefaultCategories.TRANSPORT, 76, RuleMatchType.REGEX),

        // Healthcare
        rule("r_health", "Healthcare", "cvs|walgreens|rite aid|pharmacy|hospital|clinic|dental|dentist|optometr|doctor|urgent care|labcorp|quest diag|kaiser|medical", DefaultCategories.HEALTHCARE, 76, RuleMatchType.REGEX),

        // Travel
        rule("r_travel", "Travel", "delta air|united air|american air|southwest air|jetblue|alaska air|airbnb|vrbo|marriott|hilton|hyatt|expedia|booking\\.com|hotel|hertz|enterprise rent", DefaultCategories.TRAVEL, 76, RuleMatchType.REGEX),

        // Shopping
        rule("r_shop", "Shopping", "amazon|amzn|target|walmart|best buy|apple store|home depot|lowe's|ikea|nordstrom|nike|uniqlo|etsy|ebay|wayfair|rei |chewy", DefaultCategories.SHOPPING, 70, RuleMatchType.REGEX),

        // Entertainment
        rule("r_ent", "Entertainment", "amc |regal |ticketmaster|stubhub|steam|playstation|xbox|nintendo|bowling|concert|museum|theater|cinema", DefaultCategories.ENTERTAINMENT, 72, RuleMatchType.REGEX),
    )

    fun categorize(
        merchant: String,
        rawDescription: String,
        amountCents: Long,
        userRules: List<CategoryRule> = emptyList(),
        sourceCategoryHint: String? = null,
    ): CategorizationResult {
        val combined = "$merchant $rawDescription".lowercase(Locale.US)

        // 1. User-defined rules take top precedence
        val sortedUserRules = userRules.sortedByDescending { it.priority }
        for (r in sortedUserRules) {
            if (matches(combined, r)) {
                return CategorizationResult(
                    categoryId = r.categoryId,
                    isTransfer = isTransferCategory(r.categoryId),
                    matchedRuleName = r.name,
                )
            }
        }

        // 2. Built-in rules
        for (r in builtInRules.sortedByDescending { it.priority }) {
            if (matches(combined, r)) {
                // Guard: positive refund at a store shouldn't become Income, keep category;
                // but positive payroll matches Income.
                return CategorizationResult(
                    categoryId = r.categoryId,
                    isTransfer = isTransferCategory(r.categoryId),
                    matchedRuleName = r.name,
                )
            }
        }

        // 3. Optional source CSV category hint
        if (!sourceCategoryHint.isNullOrBlank()) {
            val hint = sourceCategoryHint.lowercase(Locale.US)
            val mapped = when {
                hint.contains("grocer") || hint.contains("supermarket") -> DefaultCategories.GROCERIES
                hint.contains("food") || hint.contains("dining") || hint.contains("restaurant") -> DefaultCategories.DINING
                hint.contains("gas") || hint.contains("auto") || hint.contains("transport") -> DefaultCategories.TRANSPORT
                hint.contains("util") || hint.contains("bill") -> DefaultCategories.UTILITIES
                hint.contains("travel") || hint.contains("airline") -> DefaultCategories.TRAVEL
                hint.contains("health") || hint.contains("medical") -> DefaultCategories.HEALTHCARE
                hint.contains("entertain") -> DefaultCategories.ENTERTAINMENT
                hint.contains("shop") || hint.contains("merchandise") -> DefaultCategories.SHOPPING
                hint.contains("transfer") || hint.contains("payment") -> DefaultCategories.TRANSFERS
                hint.contains("income") || hint.contains("pay") -> DefaultCategories.INCOME
                else -> null
            }
            if (mapped != null) {
                return CategorizationResult(
                    categoryId = mapped,
                    isTransfer = isTransferCategory(mapped),
                    matchedRuleName = "CSV Category Hint",
                )
            }
        }

        // 4. Fallback: large positive inflows default to Income if no transfer matched
        if (amountCents >= 50_000L) {
            return CategorizationResult(
                categoryId = DefaultCategories.INCOME,
                isTransfer = false,
                matchedRuleName = "Positive Inflow Fallback",
            )
        }

        return CategorizationResult(
            categoryId = DefaultCategories.UNCATEGORIZED,
            isTransfer = false,
            matchedRuleName = null,
        )
    }

    private fun matches(textLower: String, rule: CategoryRule): Boolean {
        val pattern = rule.pattern.trim()
        if (pattern.isEmpty()) return false
        return when (rule.matchType) {
            RuleMatchType.CONTAINS -> textLower.contains(pattern.lowercase(Locale.US))
            RuleMatchType.STARTS_WITH -> textLower.startsWith(pattern.lowercase(Locale.US))
            RuleMatchType.REGEX -> runCatching {
                Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(textLower)
            }.getOrDefault(false)
        }
    }

    fun isTransferCategory(categoryId: String): Boolean =
        categoryId == DefaultCategories.TRANSFERS || categoryId == DefaultCategories.INVESTMENTS

    private fun rule(
        id: String,
        name: String,
        pattern: String,
        categoryId: String,
        priority: Int,
        matchType: RuleMatchType,
    ) = CategoryRule(
        id = id,
        name = name,
        pattern = pattern,
        matchType = matchType,
        categoryId = categoryId,
        priority = priority,
        isBuiltIn = true,
    )
}
