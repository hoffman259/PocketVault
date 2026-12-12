package com.pocketvault.app.data.importer

import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale

object TransactionFingerprint {

    private val whitespaceRegex = Regex("\\s+")
    private val trailingIdRegex = Regex("(#\\d+|\\*{2,}\\d+|\\b\\d{4,}\\b)")
    private val prefixNoiseRegex = Regex(
        "^(POS\\s+DEBIT|DEBIT\\s+CARD\\s+PURCHASE|CHECKCARD|ACH\\s+DEBIT|ACH\\s+CREDIT|PURCHASE\\s+AUTHORIZED\\s+ON\\s+\\d{2}/\\d{2}|SQ\\s*\\*|TST\\*\\s*|PAYPAL\\s*\\*|SP\\s+)\\s*",
        RegexOption.IGNORE_CASE,
    )

    fun cleanMerchant(rawDescription: String): String {
        val trimmed = rawDescription.trim()
        if (trimmed.isEmpty()) return "Unknown Merchant"
        val stripped = trimmed
            .replace(prefixNoiseRegex, "")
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
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")
            .take(32)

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
