package com.pocketvault.app.data.importer

import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale

object TransactionFingerprint {

    private val whitespaceRegex = Regex("\\s+")
    private val trailingIdRegex = Regex("(#\\d+|\\*{2,}\\d+|\\b\\d{4,}\\b)")
    private val domainSuffixRegex = Regex("\\.(com|net|org|io|co|us|tv|app)\\b", RegexOption.IGNORE_CASE)
    private val prefixNoiseRegex = Regex(
        "^(POS\\s+DEBIT|DEBIT\\s+CARD\\s+PURCHASE|DEBIT\\s+CARD|CHECKCARD|ACH\\s+DEBIT|ACH\\s+CREDIT|(?:ACH\\s+|ELECTRONIC\\s+|EXTERNAL\\s+|DEBIT\\s+)?WITHDRAWAL(?:\\s+FROM|\\s+TO)?|(?:ACH\\s+|ELECTRONIC\\s+|DIRECT\\s+)?DEPOSIT(?:\\s+FROM)?|ACH\\s+PAYMENT|RECURRING\\s+PAYMENT|RECURRING\\s+DEBIT|ONLINE\\s+PAYMENT|PURCHASE\\s+AUTHORIZED\\s+ON\\s+\\d{2}/\\d{2}|SQ\\s*\\*|TST\\*\\s*|PAYPAL\\s*\\*|GOOGLE\\s*\\*|APL\\*\\s*|SP\\s+)\\s*",
        RegexOption.IGNORE_CASE,
    )

    fun cleanMerchant(rawDescription: String): String {
        val trimmed = rawDescription.trim()
        if (trimmed.isEmpty()) return "Unknown Merchant"
        var stripped = trimmed
        // Strip stacked bank/processor prefixes (e.g. "ACH Withdrawal - GOOGLE *YouTubePremium")
        repeat(3) {
            val next = stripped.replace(prefixNoiseRegex, "").trim(' ', '-', '*', '/', '.')
            if (next == stripped) return@repeat
            stripped = next
        }
        stripped = stripped
            .replace(trailingIdRegex, "")
            .replace(whitespaceRegex, " ")
            .trim(' ', '-', '*', '/', '.')
        if (stripped.isEmpty()) return trimmed.take(48)
        return stripped
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                if (word.length <= 2 && word.all { it.isUpperCase() }) {
                    word
                } else {
                    word.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
                }
            }
            .take(56)
    }

    fun normalizeForFingerprint(text: String): String =
        cleanMerchant(text)
            .replace(domainSuffixRegex, "")
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")
            .take(32)

    /**
     * Canonical merchant key for grouping recurring charges across SimpleFIN and bank CSV exports
     * (e.g., "Netflix" + "NETFLIX.COM", "YouTube Premium" + "GOOGLE *YouTubePremium").
     */
    fun canonicalMerchantKey(text: String): String =
        normalizeForFingerprint(text)
            .removePrefix("google")
            .takeIf { it.length >= 4 }
            ?: normalizeForFingerprint(text)

    fun compute(
        accountId: String,
        postedDate: LocalDate,
        amountCents: Long,
        description: String,
    ): String {
        val payload = "$accountId|$postedDate|$amountCents|${normalizeForFingerprint(description)}"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}
