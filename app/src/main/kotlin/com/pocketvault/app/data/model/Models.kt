package com.pocketvault.app.data.model

import java.time.LocalDate

enum class AccountType(val label: String, val isLiability: Boolean, val isInvestment: Boolean) {
    CHECKING("Checking", isLiability = false, isInvestment = false),
    SAVINGS("Savings", isLiability = false, isInvestment = false),
    CREDIT_CARD("Credit Card", isLiability = true, isInvestment = false),
    INVESTMENT("Brokerage", isLiability = false, isInvestment = true),
    RETIREMENT("Retirement", isLiability = false, isInvestment = true),
    LOAN("Loan", isLiability = true, isInvestment = false),
    CASH("Cash", isLiability = false, isInvestment = false);

    companion object {
        fun fromString(raw: String): AccountType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CHECKING
    }
}

enum class RuleMatchType {
    CONTAINS,
    STARTS_WITH,
    REGEX;

    companion object {
        fun fromString(raw: String): RuleMatchType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CONTAINS
    }
}

enum class ImportSourceType {
    CSV,
    XLSX,
    PDF,
    SIMPLEFIN;

    companion object {
        fun fromString(raw: String): ImportSourceType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CSV
    }
}

data class Account(
    val id: String,
    val externalId: String? = null,
    val name: String,
    val institution: String,
    val type: AccountType,
    val balanceCents: Long,
    val currency: String = "USD",
    val lastSyncedEpochMs: Long? = null,
    val isSample: Boolean = false,
) {
    /** Extracts masked last-4 account digits from the institution account name when present. */
    val lastFour: String?
        get() {
            val tagged = Regex("(?:\\.\\.\\.|x|\\*|#|ending\\s+in\\s+|-\\s*|\\()\\s*(\\d{4})\\b", RegexOption.IGNORE_CASE)
                .find(name)
            val fallback = Regex("\\b(\\d{4})\\b").findAll(name).lastOrNull()
            return (tagged ?: fallback)?.groupValues?.getOrNull(1)
        }

    val shortAccountLabel: String
        get() = if (lastFour != null) {
            "$institution ••••$lastFour"
        } else {
            "$institution • $name"
        }
}

data class Transaction(
    val id: String,
    val externalId: String? = null,
    val fingerprint: String,
    val accountId: String,
    val postedDate: LocalDate,
    /** Negative = spending/outflow, Positive = income/inflow */
    val amountCents: Long,
    val merchant: String,
    val rawDescription: String,
    val categoryId: String,
    val isTransfer: Boolean = false,
    val isRecurring: Boolean = false,
    val notes: String = "",
    val importBatchId: String? = null,
    val isSample: Boolean = false,
)

data class Holding(
    val id: String,
    val accountId: String,
    val symbol: String,
    val name: String,
    val shares: Double,
    val costBasisCents: Long? = null,
    val marketValueCents: Long,
    val assetClass: String = "US Equity",
    val updatedEpochMs: Long = System.currentTimeMillis(),
    val isSample: Boolean = false,
)

data class BalanceSnapshot(
    val id: String,
    val accountId: String,
    val snapshotDate: LocalDate,
    val balanceCents: Long,
    val isSample: Boolean = false,
)

data class Category(
    val id: String,
    val name: String,
    val colorHex: Long,
    val isIncome: Boolean = false,
    val isTransfer: Boolean = false,
    val isSystem: Boolean = true,
)

data class CategoryRule(
    val id: String,
    val name: String,
    val pattern: String,
    val matchType: RuleMatchType = RuleMatchType.CONTAINS,
    val categoryId: String,
    val priority: Int = 50,
    val isBuiltIn: Boolean = false,
)

data class Budget(
    val id: String,
    val categoryId: String,
    val monthlyLimitCents: Long,
    val alertThresholdPercent: Int = 80,
)

data class ImportBatch(
    val id: String,
    val fileName: String,
    val sourceType: ImportSourceType,
    val importedAtEpochMs: Long,
    val rowCount: Int,
    val duplicateCount: Int,
)

object VaultSettingsKeys {
    const val SIMPLEFIN_ACCESS_URL = "simplefin_access_url"
    const val SIMPLEFIN_LAST_SYNC_MS = "simplefin_last_sync_ms"
    const val OLLAMA_ENABLED = "ollama_enabled"
    const val OLLAMA_BASE_URL = "ollama_base_url"
    const val OLLAMA_MODEL = "ollama_model"
    const val AUTO_LOCK_MINUTES = "auto_lock_minutes"
    const val SAMPLE_DATA_LOADED = "sample_data_loaded"
    const val BIOMETRIC_ENABLED = "biometric_enabled"
    const val GITHUB_UPDATE_REPO = "github_update_repo"
    const val GITHUB_UPDATE_TOKEN = "github_update_token"
    const val DISMISSED_ALERT_IDS = "dismissed_alert_ids"
    const val IGNORED_RECURRING_MERCHANTS = "ignored_recurring_merchants"
    const val ACCOUNT_SORT_ORDER = "account_sort_order"
    const val ACCOUNT_GROUP_OVERRIDES = "account_group_overrides"
    const val ADP_PAYSTUB_SUMMARIES = "adp_paystub_summaries"
    const val LAST_PAYSTUB_UPLOAD_YM = "last_paystub_upload_ym"
    const val DISMISSED_PAYSTUB_REMINDER_YM = "dismissed_paystub_reminder_ym"
    const val FINISH_PROS_ANNUAL_COMP = "finish_pros_annual_comp"
    const val TAX_FORM_SUMMARIES = "tax_form_summaries"
    const val MARKET_HISTORY_CACHE = "market_history_cache"
}

object DefaultCategories {
    const val GROCERIES = "cat_groceries"
    const val DINING = "cat_dining"
    const val HOUSING = "cat_housing"
    const val UTILITIES = "cat_utilities"
    const val SUBSCRIPTIONS = "cat_subscriptions"
    const val TRANSPORT = "cat_transport"
    const val SHOPPING = "cat_shopping"
    const val HEALTHCARE = "cat_healthcare"
    const val TRAVEL = "cat_travel"
    const val ENTERTAINMENT = "cat_entertainment"
    const val INSURANCE = "cat_insurance"
    const val PERSONAL = "cat_personal"
    const val INCOME = "cat_income"
    const val INVESTMENTS = "cat_investments"
    const val TRANSFERS = "cat_transfers"
    const val UNCATEGORIZED = "cat_uncategorized"

    val all: List<Category> = listOf(
        Category(GROCERIES, "Groceries", 0xFF2E7D32, isIncome = false, isTransfer = false),
        Category(DINING, "Dining & Coffee", 0xFFEF6C00, isIncome = false, isTransfer = false),
        Category(HOUSING, "Housing & Rent", 0xFF1565C0, isIncome = false, isTransfer = false),
        Category(UTILITIES, "Utilities & Internet", 0xFF00838F, isIncome = false, isTransfer = false),
        Category(SUBSCRIPTIONS, "Subscriptions", 0xFF6A1B9A, isIncome = false, isTransfer = false),
        Category(TRANSPORT, "Gas & Transit", 0xFF455A64, isIncome = false, isTransfer = false),
        Category(SHOPPING, "Shopping", 0xFFC2185B, isIncome = false, isTransfer = false),
        Category(HEALTHCARE, "Healthcare", 0xFFD32F2F, isIncome = false, isTransfer = false),
        Category(TRAVEL, "Travel", 0xFF0277BD, isIncome = false, isTransfer = false),
        Category(ENTERTAINMENT, "Entertainment", 0xFF8E24AA, isIncome = false, isTransfer = false),
        Category(INSURANCE, "Insurance", 0xFF5D4037, isIncome = false, isTransfer = false),
        Category(PERSONAL, "Personal & Home", 0xFF558B2F, isIncome = false, isTransfer = false),
        Category(INCOME, "Income & Payroll", 0xFF1B5E20, isIncome = true, isTransfer = false),
        Category(INVESTMENTS, "Investments", 0xFF283593, isIncome = false, isTransfer = true),
        Category(TRANSFERS, "Transfers & CC Pay", 0xFF78909C, isIncome = false, isTransfer = true),
        Category(UNCATEGORIZED, "Uncategorized", 0xFF9E9E9E, isIncome = false, isTransfer = false),
    )
}
