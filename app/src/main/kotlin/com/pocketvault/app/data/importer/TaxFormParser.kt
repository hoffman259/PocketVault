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
import java.util.Locale

@Serializable
data class TaxFormSummary(
    val id: String,
    val formType: String, // "W-2", "1099-NEC", "1099-MISC", "1099-INT", "1099-DIV", "1099"
    val taxYear: Int,
    val payerName: String = "",
    val fileName: String = "",
    val grossWagesCents: Long = 0L,
    val box1WagesCents: Long = 0L,
    val federalTaxWithheldCents: Long = 0L,
    val socialSecurityTaxCents: Long = 0L,
    val medicareTaxCents: Long = 0L,
    val stateTaxWithheldCents: Long = 0L,
    val retirement401kCents: Long = 0L,
    val benefitsHsaCents: Long = 0L,
    /** Optional explicit earner override: true = Finish Pros, false = Primary, null = auto-detect */
    val isFinishPros: Boolean? = null,
) {
    val totalTaxesCents: Long
        get() = federalTaxWithheldCents + socialSecurityTaxCents + medicareTaxCents + stateTaxWithheldCents
}

/**
 * Pure Kotlin parser for IRS Form W-2 and Form 1099 (NEC, MISC, INT, DIV, R) PDFs.
 * Extracts tax year, gross/taxable wages or 1099 income, federal/FICA/state taxes withheld,
 * and W-2 Box 12 401(k) / HSA amounts.
 */
object TaxFormParser {

    // Support both comma-formatted (128,500.00) and uncommad (128500.00) W-2/1099 amounts
    private val amountRegex = Regex("(?<!\\d)-?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}(?!\\d)")
    private val yearRegex = Regex("\\b(20[1-3]\\d)\\b")
    private val box12CodeRegex = Regex("\\b(D|AA|E|W)\\s+\\$?((?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2})(?!\\d)")

    fun looksLikeTaxForm(rawText: String): Boolean {
        val lower = rawText.lowercase(Locale.US)
        val w2Signals = listOf(
            "form w-2",
            "wage and tax statement",
            "wages, tips, other",
            "federal income tax withheld",
            "social security wages",
            "medicare wages",
        )
        val form1099Signals = listOf(
            "form 1099",
            "1099-nec",
            "1099-misc",
            "1099-int",
            "1099-div",
            "1099-r",
            "nonemployee compensation",
            "miscellaneous information",
            "interest income",
            "dividends and distributions",
        )
        return w2Signals.count { lower.contains(it) } >= 2 ||
            form1099Signals.count { lower.contains(it) } >= 2
    }

    fun extractAndParse(
        context: Context,
        inputStream: InputStream,
        fileName: String = "",
        fallbackYear: Int = LocalDate.now().year - 1,
    ): TaxFormSummary {
        PDFBoxResourceLoader.init(context.applicationContext)
        val rawText = PDDocument.load(inputStream).use { doc ->
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            stripper.getText(doc).orEmpty()
        }
        return parseTaxFormText(rawText, fileName, fallbackYear)
    }

    fun parseTaxFormText(
        rawText: String,
        fileName: String = "",
        fallbackYear: Int = LocalDate.now().year - 1,
    ): TaxFormSummary {
        val lower = rawText.lowercase(Locale.US)
        val formType = detectFormType(lower)
        val taxYear = detectTaxYear(rawText, fileName, fallbackYear)
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }

        return if (formType == "W-2") {
            parseW2(lines, rawText, taxYear, fileName)
        } else {
            parse1099(lines, formType, taxYear, fileName)
        }
    }

    private fun detectFormType(lower: String): String = when {
        lower.contains("1099-nec") || lower.contains("nonemployee compensation") -> "1099-NEC"
        lower.contains("1099-misc") || lower.contains("miscellaneous information") -> "1099-MISC"
        lower.contains("1099-int") -> "1099-INT"
        lower.contains("1099-div") || lower.contains("dividends and distributions") -> "1099-DIV"
        lower.contains("1099-r") -> "1099-R"
        lower.contains("1099") -> "1099"
        else -> "W-2"
    }

    private fun detectTaxYear(rawText: String, fileName: String, fallbackYear: Int): Int {
        // Check explicit "2025 Form W-2", "Form 1099-NEC 2025", "For calendar year 2025", or filename
        val contextual = Regex(
            "(?:calendar\\s+year|tax\\s+year|form\\s+w-?2|form\\s+1099[a-z-]*|wage\\s+and\\s+tax\\s+statement)\\D{0,20}(20[1-3]\\d)",
            RegexOption.IGNORE_CASE,
        ).find(rawText)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (contextual != null) return contextual

        val beforeForm = Regex(
            "(20[1-3]\\d)\\D{0,15}(?:form\\s+w-?2|form\\s+1099|wage\\s+and\\s+tax)",
            RegexOption.IGNORE_CASE,
        ).find(rawText)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (beforeForm != null) return beforeForm

        val fromFile = yearRegex.find(fileName)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (fromFile != null) return fromFile

        val maxAllowed = LocalDate.now().year
        return yearRegex.findAll(rawText)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .filter { it in 2015..maxAllowed }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
            ?: fallbackYear
    }

    private fun parseW2(
        lines: List<String>,
        rawText: String,
        taxYear: Int,
        fileName: String,
    ): TaxFormSummary {
        var box1 = 0L
        var box2 = 0L
        var box4 = 0L
        var box5 = 0L
        var box6 = 0L
        var box17 = 0L
        val box12MaxByCode = mutableMapOf<String, Long>()
        var payerName = ""

        fun looksLikeW2BoxHeader(text: String): Boolean {
            val l = text.lowercase(Locale.US)
            return l.contains("wages, tips") ||
                l.contains("federal income tax") ||
                l.contains("social security") ||
                l.contains("medicare") ||
                l.contains("state income tax") ||
                l.contains("allocated tips") ||
                l.contains("dependent care") ||
                l.contains("nonqualified plans") ||
                l.contains("employer's name")
        }

        for (i in lines.indices) {
            val line = lines[i]
            val lower = line.lowercase(Locale.US)
            var amounts = extractAmountsCents(line)
            if (amounts.isEmpty()) {
                // Look ahead up to 2 lines for values below wrapped W-2 box headers
                for (offset in 1..2) {
                    if (i + offset >= lines.size) break
                    val next = lines[i + offset]
                    val nextAmts = extractAmountsCents(next)
                    if (nextAmts.isNotEmpty()) {
                        val nonAmountText = next.replace(amountRegex, "").trim()
                        if (nonAmountText.length <= 10 || !looksLikeW2BoxHeader(next)) {
                            amounts = nextAmts
                        }
                        break
                    } else if (offset == 1 && looksLikeW2BoxHeader(next) && !lower.contains("wages, tips")) {
                        // Don't skip past a different box header unless it's a wrapped line of the same row
                        break
                    }
                }
            }

            if (payerName.isEmpty() && lower.contains("employer's name") && i + 1 < lines.size) {
                val candidate = lines[i + 1]
                    .replace(amountRegex, "")
                    .replace(Regex("\\b\\d{2}-\\d{7}\\b"), "")
                    .replace(Regex("\\s{2,}"), " ")
                    .trim()
                if (candidate.isNotBlank() && !looksLikeW2BoxHeader(candidate)) {
                    payerName = candidate.take(48)
                }
            }

            // Box 12 codes (D = 401k, AA = Roth 401k, E = 403b, W = HSA).
            // Use max per code so multi-copy W-2 PDFs (Copy B, C, 2, 2) never multiply Box 12 totals.
            for (m in box12CodeRegex.findAll(line)) {
                val code = m.groupValues[1].uppercase(Locale.US)
                val amt = parseCents(m.groupValues[2]) ?: continue
                box12MaxByCode[code] = maxOf(box12MaxByCode[code] ?: 0L, amt)
            }

            if (amounts.isEmpty()) continue
            val firstAmt = kotlin.math.abs(amounts.first())
            val secondAmt = if (amounts.size >= 2) kotlin.math.abs(amounts[1]) else firstAmt
            val lastAmt = kotlin.math.abs(amounts.last())

            val hasBox1 = lower.contains("wages, tips") || Regex("^1\\s+wages").containsMatchIn(lower)
            val hasBox2 = lower.contains("federal income tax") || Regex("^2\\s+federal").containsMatchIn(lower)
            val hasBox3 = lower.contains("social security wages") || Regex("^3\\s+social").containsMatchIn(lower)
            val hasBox4 = lower.contains("social security tax") || Regex("^4\\s+social").containsMatchIn(lower)
            val hasBox5 = lower.contains("medicare wages") || Regex("^5\\s+medicare").containsMatchIn(lower)
            val hasBox6 = lower.contains("medicare tax") || Regex("^6\\s+medicare").containsMatchIn(lower)
            val hasBox16 = lower.contains("state wages") || Regex("^16\\s+state").containsMatchIn(lower)
            val hasBox17 = lower.contains("state income tax") || Regex("^17\\s+state").containsMatchIn(lower)

            if (hasBox1) {
                box1 = maxOf(box1, firstAmt)
            }
            if (hasBox2) {
                box2 = maxOf(box2, if (hasBox1 && amounts.size >= 2) secondAmt else lastAmt)
            }
            if (hasBox4) {
                box4 = maxOf(box4, if (hasBox3 && amounts.size >= 2) secondAmt else lastAmt)
            }
            if (hasBox5) {
                box5 = maxOf(box5, firstAmt)
            }
            if (hasBox6) {
                box6 = maxOf(box6, if (hasBox5 && amounts.size >= 2) secondAmt else lastAmt)
            }
            if (hasBox17) {
                box17 = maxOf(box17, if (hasBox16 && amounts.size >= 2) secondAmt else lastAmt)
            }
        }

        val retirement401k = (box12MaxByCode["D"] ?: 0L) +
            (box12MaxByCode["AA"] ?: 0L) +
            (box12MaxByCode["E"] ?: 0L)
        val benefitsHsa = box12MaxByCode["W"] ?: 0L

        // Box 5 (Medicare wages) includes pre-tax 401(k) contributions, so maxOf(box5, box1 + 401k)
        // best reflects true Gross Compensation from a W-2.
        val gross = maxOf(box5, box1 + retirement401k, box1)
        val cleanId = "w2_${taxYear}_${fileName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").take(24)}"

        return TaxFormSummary(
            id = cleanId,
            formType = "W-2",
            taxYear = taxYear,
            payerName = payerName.ifBlank { fileName.substringBeforeLast('.') },
            fileName = fileName,
            grossWagesCents = gross,
            box1WagesCents = box1,
            federalTaxWithheldCents = box2,
            socialSecurityTaxCents = box4,
            medicareTaxCents = box6,
            stateTaxWithheldCents = box17,
            retirement401kCents = retirement401k,
            benefitsHsaCents = benefitsHsa,
        )
    }

    private fun parse1099(
        lines: List<String>,
        formType: String,
        taxYear: Int,
        fileName: String,
    ): TaxFormSummary {
        var grossIncome = 0L
        var fedTax = 0L
        var stateTax = 0L
        var payerName = ""

        for (i in lines.indices) {
            val line = lines[i]
            val lower = line.lowercase(Locale.US)
            var amounts = extractAmountsCents(line)
            if (amounts.isEmpty() && i + 1 < lines.size) {
                val next = lines[i + 1]
                val nextAmts = extractAmountsCents(next)
                if (nextAmts.isNotEmpty() && next.replace(amountRegex, "").trim().length <= 10) {
                    amounts = nextAmts
                }
            }

            if (payerName.isEmpty() && lower.contains("payer's name") && i + 1 < lines.size) {
                payerName = lines[i + 1].take(48)
            }

            if (amounts.isEmpty()) continue
            val amt = kotlin.math.abs(amounts.last())

            when {
                lower.contains("nonemployee compensation") ||
                    lower.contains("other income") ||
                    lower.contains("interest income") ||
                    lower.contains("total ordinary dividends") ||
                    lower.contains("gross distribution") ||
                    lower.contains("rents") ||
                    lower.contains("royalties") -> {
                    grossIncome = maxOf(grossIncome, amt)
                }
                lower.contains("federal income tax withheld") -> {
                    fedTax = maxOf(fedTax, amt)
                }
                lower.contains("state tax withheld") || lower.contains("state income tax") -> {
                    stateTax = maxOf(stateTax, amt)
                }
            }
        }

        val cleanId = "${formType.lowercase(Locale.US).replace("-", "")}_${taxYear}_${fileName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").take(24)}"
        return TaxFormSummary(
            id = cleanId,
            formType = formType,
            taxYear = taxYear,
            payerName = payerName.ifBlank { fileName.substringBeforeLast('.') },
            fileName = fileName,
            grossWagesCents = grossIncome,
            box1WagesCents = grossIncome,
            federalTaxWithheldCents = fedTax,
            stateTaxWithheldCents = stateTax,
        )
    }

    private fun extractAmountsCents(line: String): List<Long> =
        amountRegex.findAll(line).mapNotNull { parseCents(it.value) }.toList()

    private fun parseCents(raw: String): Long? {
        val cleaned = raw.replace("$", "").replace(",", "").trim()
        return cleaned.toBigDecimalOrNull()
            ?.multiply(BigDecimal(100))
            ?.setScale(0, RoundingMode.HALF_UP)
            ?.toLong()
    }
}
