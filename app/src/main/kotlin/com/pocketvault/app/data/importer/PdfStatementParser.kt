package com.pocketvault.app.data.importer

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.InputStream
import java.time.LocalDate
import java.time.Month
import java.util.Locale

data class PdfParseResult(
    val extractedText: String,
    val parsedRows: List<ParsedRow>,
    val detectedYear: Int,
)

/**
 * On-device PDF statement extractor (PDFBox-Android) + structured transaction line parser
 * for US bank, credit card, and brokerage monthly PDF statements.
 */
object PdfStatementParser {

    private val yearRegex = Regex("\\b(20[1-3]\\d)\\b")

    // Matches lines like: "03/14/2026 WHOLE FOODS MARKET #1024 -84.32" or "03/14 TRADER JOES $52.10"
    private val numericDateLineRegex = Regex(
        """^\s*(\d{1,2}/\d{1,2}(?:/\d{2,4})?)\s+(.+?)\s+(-?\$?\(?[\d,]+\.\d{2}\)?(?:\s*CR)?)\s*$""",
        RegexOption.IGNORE_CASE,
    )

    // Matches lines like: "Mar 14 NETFLIX.COM 22.99" or "Nov 02, 2026 DELTA AIR LINES $412.00"
    private val monthNameLineRegex = Regex(
        """^\s*([A-Za-z]{3})\s+(\d{1,2})(?:,?\s*(\d{4}))?\s+(.+?)\s+(-?\$?\(?[\d,]+\.\d{2}\)?(?:\s*CR)?)\s*$""",
        RegexOption.IGNORE_CASE,
    )

    private val ignoreKeywords = listOf(
        "beginning balance",
        "ending balance",
        "previous balance",
        "new balance",
        "statement balance",
        "total credits",
        "total debits",
        "total deposits",
        "total withdrawals",
        "total payments",
        "minimum payment",
        "credit limit",
        "available credit",
        "page ",
    )

    fun extractAndParse(context: Context, inputStream: InputStream): PdfParseResult {
        PDFBoxResourceLoader.init(context.applicationContext)
        val rawText = PDDocument.load(inputStream).use { doc ->
            PDFTextStripper().apply { sortByPosition = true }.getText(doc)
        }
        return parseStatementText(rawText)
    }

    /**
     * Pure Kotlin parser for extracted PDF statement text (easily unit-tested on JVM).
     */
    fun parseStatementText(
        rawText: String,
        fallbackYear: Int = LocalDate.now().year,
    ): PdfParseResult {
        val detectedYear = detectStatementYear(rawText) ?: fallbackYear
        val isCreditCardStatement = rawText.lowercase(Locale.US).let { lower ->
            lower.contains("credit limit") || lower.contains("minimum payment") ||
                lower.contains("new balance") || lower.contains("cardmember")
        }

        val rows = mutableListOf<ParsedRow>()
        for (rawLine in rawText.lineSequence()) {
            val line = rawLine.trim().replace(Regex("\\s{2,}"), " ")
            if (line.length < 10) continue
            val lower = line.lowercase(Locale.US)
            if (ignoreKeywords.any { lower.contains(it) }) continue

            val parsed = parseNumericDateLine(line, detectedYear, isCreditCardStatement)
                ?: parseMonthNameLine(line, detectedYear, isCreditCardStatement)
            if (parsed != null) {
                rows += parsed
            }
        }

        return PdfParseResult(
            extractedText = rawText,
            parsedRows = rows,
            detectedYear = detectedYear,
        )
    }

    private fun detectStatementYear(text: String): Int? {
        val header = text.take(1200)
        return yearRegex.findAll(header)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .firstOrNull { it in 2015..2035 }
    }

    private fun parseNumericDateLine(
        line: String,
        statementYear: Int,
        isCreditCardStatement: Boolean,
    ): ParsedRow? {
        val match = numericDateLineRegex.matchEntire(line) ?: return null
        val dateToken = match.groupValues[1]
        val descToken = match.groupValues[2].trim()
        val amountToken = match.groupValues[3].trim()

        val date = parseMonthDayOrFull(dateToken, statementYear) ?: return null
        val amountCents = normalizeStatementAmount(amountToken, descToken, isCreditCardStatement) ?: return null
        if (descToken.length < 2) return null

        return ParsedRow(
            postedDate = date,
            rawDescription = descToken,
            merchant = TransactionFingerprint.cleanMerchant(descToken),
            amountCents = amountCents,
        )
    }

    private fun parseMonthNameLine(
        line: String,
        statementYear: Int,
        isCreditCardStatement: Boolean,
    ): ParsedRow? {
        val match = monthNameLineRegex.matchEntire(line) ?: return null
        val month = parseShortMonth(match.groupValues[1]) ?: return null
        val day = match.groupValues[2].toIntOrNull() ?: return null
        val year = match.groupValues[3].toIntOrNull() ?: statementYear
        val descToken = match.groupValues[4].trim()
        val amountToken = match.groupValues[5].trim()

        val date = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
        val amountCents = normalizeStatementAmount(amountToken, descToken, isCreditCardStatement) ?: return null
        if (descToken.length < 2) return null

        return ParsedRow(
            postedDate = date,
            rawDescription = descToken,
            merchant = TransactionFingerprint.cleanMerchant(descToken),
            amountCents = amountCents,
        )
    }

    private fun normalizeStatementAmount(
        amountToken: String,
        description: String,
        isCreditCardStatement: Boolean,
    ): Long? {
        val rawCents = CsvExcelParser.parseAmountCents(amountToken) ?: return null
        val hasExplicitSign = amountToken.startsWith("-") || amountToken.startsWith("(") ||
            amountToken.endsWith("CR", ignoreCase = true)
        if (hasExplicitSign) return rawCents

        // On credit card statements, positive numbers are charges (outflows = negative)
        // unless description indicates a payment or refund.
        if (isCreditCardStatement) {
            val l = description.lowercase(Locale.US)
            val isPaymentOrRefund = l.contains("payment") || l.contains("refund") ||
                l.contains("credit") || l.contains("autopay")
            return if (isPaymentOrRefund) kotlin.math.abs(rawCents) else -kotlin.math.abs(rawCents)
        }
        return rawCents
    }

    private fun parseMonthDayOrFull(token: String, defaultYear: Int): LocalDate? {
        val parts = token.split("/")
        if (parts.size == 2) {
            val m = parts[0].toIntOrNull() ?: return null
            val d = parts[1].toIntOrNull() ?: return null
            return runCatching { LocalDate.of(defaultYear, m, d) }.getOrNull()
        }
        if (parts.size == 3) {
            val m = parts[0].toIntOrNull() ?: return null
            val d = parts[1].toIntOrNull() ?: return null
            val yRaw = parts[2].toIntOrNull() ?: return null
            val y = if (yRaw < 100) 2000 + yRaw else yRaw
            return runCatching { LocalDate.of(y, m, d) }.getOrNull()
        }
        return null
    }

    private fun parseShortMonth(abbr: String): Month? = when (abbr.lowercase(Locale.US)) {
        "jan" -> Month.JANUARY
        "feb" -> Month.FEBRUARY
        "mar" -> Month.MARCH
        "apr" -> Month.APRIL
        "may" -> Month.MAY
        "jun" -> Month.JUNE
        "jul" -> Month.JULY
        "aug" -> Month.AUGUST
        "sep" -> Month.SEPTEMBER
        "oct" -> Month.OCTOBER
        "nov" -> Month.NOVEMBER
        "dec" -> Month.DECEMBER
        else -> null
    }
}
