package com.pocketvault.app.data.importer

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.serialization.Serializable
import java.io.InputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Serializable
data class AdpPaystubSummary(
    val year: Int,
    val payDateIso: String,
    val fileName: String = "",
    val grossYtdCents: Long = 0L,
    val taxesYtdCents: Long = 0L,
    val benefitsYtdCents: Long = 0L,
    val retirementYtdCents: Long = 0L,
    val employerMatchYtdCents: Long = 0L,
    val netPayYtdCents: Long = 0L,
) {
    val totalCompWithMatchCents: Long
        get() = grossYtdCents + employerMatchYtdCents
}

/**
 * Pure Kotlin parser for ADP Earnings Statement / Paystub PDFs.
 * Extracts Year-to-Date (YTD) totals for Gross, Taxes, Benefits, Retirement (401k),
 * and ADP RS Employer Match.
 */
object AdpPaystubParser {

    private val amountRegex = Regex("-?\\$?\\d{1,3}(?:,\\d{3})*\\.\\d{2}")
    private val explicitPayDateRegex = Regex(
        "(?:pay\\s*date|check\\s*date)\\s*:?\\s*(\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4})",
        RegexOption.IGNORE_CASE,
    )
    private val periodEndingRegex = Regex(
        "period\\s*ending\\s*:?\\s*(\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4})",
        RegexOption.IGNORE_CASE,
    )
    private val anyDateRegex = Regex("\\b(\\d{1,2}/\\d{1,2}/20\\d{2})\\b")

    private val dateFormatters = listOf(
        DateTimeFormatter.ofPattern("M/d/yyyy", Locale.US),
        DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US),
        DateTimeFormatter.ofPattern("M-d-yyyy", Locale.US),
        DateTimeFormatter.ofPattern("M/d/yy", Locale.US),
    )

    fun extractAndParse(
        context: Context,
        inputStream: InputStream,
        fileName: String = "",
        fallbackDate: LocalDate = LocalDate.now(),
    ): AdpPaystubSummary {
        PDFBoxResourceLoader.init(context.applicationContext)
        val rawText = PDDocument.load(inputStream).use { doc ->
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            stripper.getText(doc).orEmpty()
        }
        return parsePaystubText(rawText, fileName, fallbackDate)
    }

    fun looksLikePaystub(rawText: String): Boolean {
        val lower = rawText.lowercase(Locale.US)
        val signals = listOf(
            "earnings statement",
            "pay statement",
            "gross pay",
            "net pay",
            "federal income tax",
            "social security tax",
            "medicare tax",
            "adp rs",
            "employer match",
            "period beginning",
            "period ending",
            "pay date",
        )
        return signals.count { lower.contains(it) } >= 2
    }

    fun parsePaystubText(
        rawText: String,
        fileName: String = "",
        fallbackDate: LocalDate = LocalDate.now(),
    ): AdpPaystubSummary {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }

        val detectedDate = extractPayDate(rawText) ?: fallbackDate

        var grossYtd = 0L
        var explicitTaxesYtd = 0L
        var summedTaxesYtd = 0L
        var explicitBenefitsYtd = 0L
        var summedBenefitsYtd = 0L
        var explicitRetirementYtd = 0L
        var summedRetirementYtd = 0L
        var employerMatchYtd = 0L
        val seenMatchLabels = mutableSetOf<String>()
        var netPayYtd = 0L

        val taxKeywords = listOf(
            "federal income tax",
            "fed income tax",
            "federal w/h",
            "fed w/h",
            "supplemental",
            "social security tax",
            "soc sec",
            "oasdi",
            "medicare tax",
            "medicare surtax",
            "medicare",
            "state income tax",
            "state w/h",
            "local income tax",
            "city income tax",
            "sui/sdi",
            "fica",
        )
        val benefitKeywords = listOf(
            "medical",
            "dental",
            "vision",
            "hsa",
            "fsa",
            "health savings",
            "life ins",
            "group term life",
            "std ",
            "ltd ",
            "short term dis",
            "long term dis",
            "ad&d",
            "accident ins",
            "critical illness",
        )
        val matchKeywords = listOf(
            "adp rs employer match",
            "adp rs match",
            "employer match",
            "company match",
            "comp match",
            "corp match",
            "401k match",
            "401(k) match",
            "co match",
            "safe harbor match",
            "sh match",
            "qaca",
            "match contrib",
            "employer contrib",
            "company contrib",
            "co contrib",
            "profit sharing",
        )
        val erWordRegex = Regex("\\ber\\s+(?:match|contrib|401)|\\b401\\(?k\\)?\\s+er\\b")
        val retirementKeywords = listOf(
            "401(k)",
            "401k",
            "roth 401",
            "pre-tax 401",
            "pretax 401",
            "401k pre",
            "401k roth",
            "retirement",
            "ee 401",
            "403(b)",
            "403b",
        )

        for (i in lines.indices) {
            val line = lines[i]
            val lower = line.lowercase(Locale.US)
            var amounts = extractAmountsCents(line)
            if (amounts.isEmpty() && i + 1 < lines.size) {
                // Handle PDFBox column breaks where the label is on one line and the amounts are on the next
                val nextLine = lines[i + 1]
                val nextAmounts = extractAmountsCents(nextLine)
                if (nextAmounts.isNotEmpty() && nextLine.replace(amountRegex, "").trim().length <= 6) {
                    amounts = nextAmounts
                }
            }
            if (amounts.isEmpty()) continue
            // On ADP paystubs, lines with both Current and YTD show YTD as the last/rightmost amount
            val ytdAmt = kotlin.math.abs(amounts.last())

            when {
                matchKeywords.any { lower.contains(it) } || erWordRegex.containsMatchIn(lower) -> {
                    val labelKey = lower.replace(amountRegex, "").replace(Regex("\\s+"), " ").trim()
                    if (seenMatchLabels.add(labelKey)) {
                        employerMatchYtd += ytdAmt
                    } else {
                        employerMatchYtd = maxOf(employerMatchYtd, ytdAmt)
                    }
                }
                lower.startsWith("gross pay") || lower.startsWith("total gross") || lower.startsWith("gross earnings") || Regex("^gross\\b").containsMatchIn(lower) -> {
                    grossYtd = maxOf(grossYtd, ytdAmt)
                }
                lower.startsWith("net pay") || lower.startsWith("total net") -> {
                    netPayYtd = maxOf(netPayYtd, ytdAmt)
                }
                lower.startsWith("total taxes") || lower.startsWith("statutory taxes") || Regex("^taxes\\b").containsMatchIn(lower) -> {
                    explicitTaxesYtd = maxOf(explicitTaxesYtd, ytdAmt)
                }
                lower.startsWith("total benefits") || Regex("^benefits\\b").containsMatchIn(lower) -> {
                    explicitBenefitsYtd = maxOf(explicitBenefitsYtd, ytdAmt)
                }
                lower.startsWith("total retirement") || Regex("^retirement\\b").containsMatchIn(lower) -> {
                    explicitRetirementYtd = maxOf(explicitRetirementYtd, ytdAmt)
                }
                retirementKeywords.any { lower.contains(it) } && !lower.contains("match") && !lower.contains("employer") -> {
                    summedRetirementYtd += ytdAmt
                }
                taxKeywords.any { lower.contains(it) } -> {
                    summedTaxesYtd += ytdAmt
                }
                benefitKeywords.any { lower.contains(it) } && !lower.contains("employer") -> {
                    summedBenefitsYtd += ytdAmt
                }
            }
        }

        val finalTaxes = if (explicitTaxesYtd > 0L) explicitTaxesYtd else summedTaxesYtd
        val finalBenefits = if (explicitBenefitsYtd > 0L) explicitBenefitsYtd else summedBenefitsYtd
        val finalRetirement = if (explicitRetirementYtd > 0L) explicitRetirementYtd else summedRetirementYtd

        return AdpPaystubSummary(
            year = detectedDate.year,
            payDateIso = detectedDate.toString(),
            fileName = fileName,
            grossYtdCents = grossYtd,
            taxesYtdCents = finalTaxes,
            benefitsYtdCents = finalBenefits,
            retirementYtdCents = finalRetirement,
            employerMatchYtdCents = employerMatchYtd,
            netPayYtdCents = netPayYtd,
        )
    }

    private fun extractPayDate(rawText: String): LocalDate? {
        // Strictly prioritize Pay Date / Check Date over Period Ending so the stub's own
        // paycheck (which posts on Pay Date, days after Period Ending) is never double-counted.
        val candidate = explicitPayDateRegex.find(rawText)?.groupValues?.getOrNull(1)
            ?: periodEndingRegex.find(rawText)?.groupValues?.getOrNull(1)
            ?: anyDateRegex.find(rawText)?.groupValues?.getOrNull(1)
            ?: return null
        for (fmt in dateFormatters) {
            runCatching { return LocalDate.parse(candidate.trim(), fmt) }
        }
        return null
    }

    private fun extractAmountsCents(line: String): List<Long> =
        amountRegex.findAll(line).mapNotNull { match ->
            val cleaned = match.value.replace("$", "").replace(",", "").trim()
            cleaned.toBigDecimalOrNull()
                ?.multiply(BigDecimal(100))
                ?.setScale(0, RoundingMode.HALF_UP)
                ?.toLong()
        }.toList()
}
