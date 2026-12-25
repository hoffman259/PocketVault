package com.pocketvault.app.data.importer

import android.content.Context
import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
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

    // Match currency amounts (comma-formatted or uncommad), excluding percentages like 6.00%
    private val amountRegex = Regex("(?<!\\d)-?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}(?!\\d|%)")
    // Match whole-dollar currency amounts with explicit $ sign on mobile YTD screenshots (e.g. $125,000)
    private val wholeDollarRegex = Regex("(?<!\\d)-?\\$(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?!\\.\\d|\\d|%)")
    private val ytdYearRegex = Regex("(?:(20[1-3]\\d)\\s*ytd|ytd\\s*(20[1-3]\\d))", RegexOption.IGNORE_CASE)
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

    /**
     * Runs 100% on-device ML Kit OCR on a PNG/JPG/WebP screenshot of the ADP YTD screen,
     * reconstructs horizontal rows by vertical Y-position so left-side labels and right-side
     * dollar figures stay paired on the same line, and parses the YTD summary.
     */
    fun extractAndParseImage(
        context: Context,
        inputStream: InputStream,
        fileName: String = "",
        fallbackDate: LocalDate = LocalDate.now(),
    ): AdpPaystubSummary {
        val bitmap = BitmapFactory.decodeStream(inputStream)
            ?: error("Could not decode image '$fileName'")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val visionText = try {
            val image = InputImage.fromBitmap(bitmap, 0)
            Tasks.await(recognizer.process(image))
        } finally {
            recognizer.close()
            bitmap.recycle()
        }

        // Collect all OCR lines with bounding boxes and group lines that share the same horizontal row
        data class OcrRowItem(val top: Int, val left: Int, val height: Int, val text: String)
        val items = visionText.textBlocks
            .flatMap { it.lines }
            .mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                val txt = line.text.trim()
                if (txt.isEmpty()) null else OcrRowItem(box.top, box.left, (box.bottom - box.top).coerceAtLeast(12), txt)
            }
            .sortedWith(compareBy<OcrRowItem> { it.top }.thenBy { it.left })

        val rows = mutableListOf<MutableList<OcrRowItem>>()
        for (item in items) {
            val matchRow = rows.lastOrNull { row ->
                val ref = row.first()
                val tolerance = (maxOf(ref.height, item.height) * 0.65).toInt().coerceAtLeast(14)
                kotlin.math.abs(item.top - ref.top) <= tolerance
            }
            if (matchRow != null) {
                matchRow += item
            } else {
                rows += mutableListOf(item)
            }
        }

        val reconstructedText = rows.joinToString("\n") { row ->
            row.sortedBy { it.left }.joinToString("   ") { it.text }
        }
        return parsePaystubText(reconstructedText, fileName, fallbackDate)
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

        var grossYtdMultiCol = 0L
        var grossYtdSingleCol = 0L
        var explicitTaxesYtd = 0L
        var explicitTaxesSingleCol = 0L
        var explicitBenefitsYtd = 0L
        var explicitBenefitsSingleCol = 0L
        var explicitRetirementYtd = 0L
        var explicitRetirementSingleCol = 0L
        var employerMatchYtd = 0L
        val seenMatchLabels = mutableSetOf<String>()
        val taxByLabel = linkedMapOf<String, Long>()
        val benefitByLabel = linkedMapOf<String, Long>()
        val retirementByLabel = linkedMapOf<String, Long>()
        var netPayYtd = 0L

        val taxKeywords = listOf(
            "income tax",
            "federal w/h",
            "fed w/h",
            "fed tax",
            "state tax",
            "state w/h",
            "local tax",
            "city tax",
            "supplemental tax",
            "supp tax",
            "social security tax",
            "soc sec tax",
            "oasdi",
            "medicare tax",
            "medicare surtax",
            "sui/sdi",
            "sdi tax",
            "fica",
        )
        val nonDeductionWageKeywords = listOf(
            "wage",
            "taxable",
            "eligible",
            "limit",
            "loan",
            "basis",
            "subject",
            "subj",
            "ytd gross",
            "gross pay",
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
            val segments = extractLabelAmountSegments(line).ifEmpty {
                // Handle PDFBox/OCR column breaks where the label is on one line and the amount is on the next
                // (or amount on the previous line, as on ADP Mobile YTD cards).
                val nextSeg = if (i + 1 < lines.size) {
                    val nextLine = lines[i + 1]
                    val nextAmounts = extractAmountsCents(nextLine)
                    val strippedNext = nextLine.replace(amountRegex, "").replace(wholeDollarRegex, "").trim()
                    if (nextAmounts.isNotEmpty() && strippedNext.length <= 6) {
                        listOf(line to nextAmounts)
                    } else {
                        emptyList()
                    }
                } else {
                    emptyList()
                }
                if (nextSeg.isNotEmpty()) {
                    nextSeg
                } else if (i > 0) {
                    val prevLine = lines[i - 1]
                    val prevAmounts = extractAmountsCents(prevLine)
                    val strippedPrev = prevLine.replace(amountRegex, "").replace(wholeDollarRegex, "").trim()
                    val strippedCurr = line.replace(amountRegex, "").replace(wholeDollarRegex, "").trim()
                    if (prevAmounts.isNotEmpty() && strippedPrev.length <= 6 && strippedCurr.length >= 4) {
                        listOf(line to prevAmounts)
                    } else {
                        emptyList()
                    }
                } else {
                    emptyList()
                }
            }

            for ((segLabel, amounts) in segments) {
                if (amounts.isEmpty()) continue
                val lower = segLabel.trim().lowercase(Locale.US)
                if (lower.isEmpty()) continue
                // On ADP paystubs, each label's amounts end with YTD as the rightmost amount
                val ytdAmt = kotlin.math.abs(amounts.last())
                val hasMultiAmounts = amounts.size >= 2
                val labelKey = lower.replace(amountRegex, "").replace(Regex("\\s+"), " ").trim()
                val looksLikeWageOrLoanLine = nonDeductionWageKeywords.any { lower.contains(it) }

                when {
                    matchKeywords.any { lower.contains(it) } || erWordRegex.containsMatchIn(lower) -> {
                        if (seenMatchLabels.add(labelKey)) {
                            employerMatchYtd += ytdAmt
                        } else {
                            employerMatchYtd = maxOf(employerMatchYtd, ytdAmt)
                        }
                    }
                    lower.startsWith("gross pay") ||
                        lower.startsWith("total gross") ||
                        lower.startsWith("gross earnings") ||
                        lower.startsWith("total earnings") ||
                        lower.startsWith("total pay") ||
                        lower.startsWith("ytd gross") ||
                        Regex("^gross\\b").containsMatchIn(lower) -> {
                        if (hasMultiAmounts) {
                            grossYtdMultiCol = maxOf(grossYtdMultiCol, ytdAmt)
                        } else {
                            grossYtdSingleCol = maxOf(grossYtdSingleCol, ytdAmt)
                        }
                    }
                    lower.startsWith("net pay") || lower.startsWith("total net") || lower.startsWith("take home") -> {
                        if (hasMultiAmounts || netPayYtd == 0L) {
                            netPayYtd = maxOf(netPayYtd, ytdAmt)
                        }
                    }
                    lower.startsWith("total taxes") || lower.startsWith("statutory taxes") || Regex("^taxes\\b").containsMatchIn(lower) -> {
                        if (hasMultiAmounts) {
                            explicitTaxesYtd = maxOf(explicitTaxesYtd, ytdAmt)
                        } else {
                            explicitTaxesSingleCol = maxOf(explicitTaxesSingleCol, ytdAmt)
                        }
                    }
                    lower.startsWith("total benefits") || Regex("^benefits\\b").containsMatchIn(lower) -> {
                        if (hasMultiAmounts) {
                            explicitBenefitsYtd = maxOf(explicitBenefitsYtd, ytdAmt)
                        } else {
                            explicitBenefitsSingleCol = maxOf(explicitBenefitsSingleCol, ytdAmt)
                        }
                    }
                    lower.startsWith("total retirement") || Regex("^retirement\\b").containsMatchIn(lower) -> {
                        if (hasMultiAmounts) {
                            explicitRetirementYtd = maxOf(explicitRetirementYtd, ytdAmt)
                        } else {
                            explicitRetirementSingleCol = maxOf(explicitRetirementSingleCol, ytdAmt)
                        }
                    }
                    !looksLikeWageOrLoanLine &&
                        retirementKeywords.any { lower.contains(it) } &&
                        !lower.contains("match") &&
                        !lower.contains("employer") -> {
                        retirementByLabel[labelKey] = maxOf(retirementByLabel[labelKey] ?: 0L, ytdAmt)
                    }
                    !looksLikeWageOrLoanLine && taxKeywords.any { lower.contains(it) } -> {
                        taxByLabel[labelKey] = maxOf(taxByLabel[labelKey] ?: 0L, ytdAmt)
                    }
                    !looksLikeWageOrLoanLine &&
                        benefitKeywords.any { lower.contains(it) } &&
                        !lower.contains("employer") -> {
                        benefitByLabel[labelKey] = maxOf(benefitByLabel[labelKey] ?: 0L, ytdAmt)
                    }
                }
            }
        }

        val grossYtd = if (grossYtdMultiCol > 0L) maxOf(grossYtdMultiCol, grossYtdSingleCol) else grossYtdSingleCol
        val summedTaxesYtd = taxByLabel.values.sum()
        val summedBenefitsYtd = benefitByLabel.values.sum()
        val summedRetirementYtd = retirementByLabel.values.sum()

        val finalTaxes = maxOf(explicitTaxesYtd, summedTaxesYtd).takeIf { it > 0L } ?: explicitTaxesSingleCol
        val finalBenefits = maxOf(explicitBenefitsYtd, summedBenefitsYtd).takeIf { it > 0L } ?: explicitBenefitsSingleCol
        val finalRetirement = maxOf(explicitRetirementYtd, summedRetirementYtd).takeIf { it > 0L } ?: explicitRetirementSingleCol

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
        if (candidate != null) {
            for (fmt in dateFormatters) {
                runCatching { return LocalDate.parse(candidate.trim(), fmt) }
            }
        }
        val ytdMatch = ytdYearRegex.find(rawText)
        val ytdYear = (ytdMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: ytdMatch?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() })?.toIntOrNull()
        if (ytdYear != null) {
            val today = LocalDate.now()
            return if (ytdYear == today.year) today else LocalDate.of(ytdYear, 12, 31)
        }
        return null
    }

    /**
     * Splits a single horizontal PDF line into (label, amounts) pairs so two-column ADP paystubs
     * (e.g. "401(k) Pre-Tax 650.00 16,250.00   ADP RS Employer Match 350.00 9,100.00") parse
     * each column with its own adjacent amounts instead of leaking across columns.
     */
    private fun extractLabelAmountSegments(line: String): List<Pair<String, List<Long>>> {
        val matches = amountRegex.findAll(line).toList().ifEmpty {
            wholeDollarRegex.findAll(line).toList()
        }
        if (matches.isEmpty()) return emptyList()

        val result = mutableListOf<Pair<String, List<Long>>>()
        var currentLabel = line.substring(0, matches.first().range.first).trim()
        var currentAmounts = mutableListOf<Long>()

        for (idx in matches.indices) {
            val m = matches[idx]
            val cents = parseAmountTokenCents(m.value)
            if (idx > 0) {
                val gapText = line.substring(matches[idx - 1].range.last + 1, m.range.first).trim()
                val gapClean = gapText.replace(Regex("[^A-Za-z]"), "").lowercase(Locale.US)
                val isInlineMarker = gapClean.isEmpty() || gapClean in setOf("ytd", "cr", "dr", "pre", "post")
                val startsNewSegment = !isInlineMarker
                if (startsNewSegment) {
                    if (currentLabel.isNotBlank() && currentAmounts.isNotEmpty()) {
                        result += currentLabel to currentAmounts.toList()
                    }
                    currentLabel = gapText
                    currentAmounts = mutableListOf()
                }
            }
            if (cents != null) currentAmounts += cents
        }
        if (currentLabel.isNotBlank() && currentAmounts.isNotEmpty()) {
            result += currentLabel to currentAmounts.toList()
        }
        return result
    }

    private fun parseAmountTokenCents(raw: String): Long? {
        val cleaned = raw.replace("$", "").replace(",", "").trim()
        return cleaned.toBigDecimalOrNull()
            ?.multiply(BigDecimal(100))
            ?.setScale(0, RoundingMode.HALF_UP)
            ?.toLong()
    }

    private fun extractAmountsCents(line: String): List<Long> {
        val decimal = amountRegex.findAll(line).mapNotNull { parseAmountTokenCents(it.value) }.toList()
        if (decimal.isNotEmpty()) return decimal
        return wholeDollarRegex.findAll(line).mapNotNull { parseAmountTokenCents(it.value) }.toList()
    }
}
