package com.pocketvault.app.data.importer

import java.io.InputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

data class ParsedRow(
    val postedDate: LocalDate,
    val rawDescription: String,
    val merchant: String,
    val amountCents: Long,
    val sourceCategoryHint: String? = null,
)

data class ColumnMapping(
    val dateColumn: Int,
    val descriptionColumn: Int,
    val amountColumn: Int? = null,
    val debitColumn: Int? = null,
    val creditColumn: Int? = null,
    val typeColumn: Int? = null,
    val categoryColumn: Int? = null,
    val invertSign: Boolean = false,
)

data class TabularPreview(
    val headers: List<String>,
    val rawRows: List<List<String>>,
    val suggestedMapping: ColumnMapping,
    val parsedRows: List<ParsedRow>,
)

/**
 * Pure Kotlin CSV and Excel (.xlsx) parser with zero external native/AWT dependencies.
 * Works identically on Android devices and JVM unit tests.
 */
object CsvExcelParser {

    private val dateFormatters: List<DateTimeFormatter> = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("M/d/yyyy", Locale.US),
        DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US),
        DateTimeFormatter.ofPattern("M/d/yy", Locale.US),
        DateTimeFormatter.ofPattern("M-d-yyyy", Locale.US),
        DateTimeFormatter.ofPattern("yyyy/M/d", Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("MMM d, yyyy").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("MMM d yyyy").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d-MMM-yyyy").toFormatter(Locale.US),
    )

    fun parseCsv(text: String): TabularPreview {
        val cleaned = text.removePrefix("\uFEFF")
        val delimiter = detectDelimiter(cleaned)
        val rows = parseDelimitedLines(cleaned, delimiter).filter { row -> row.any { it.isNotBlank() } }
        return buildPreview(rows)
    }

    fun parseXlsx(inputStream: InputStream): TabularPreview {
        val sharedStrings = mutableListOf<String>()
        var sheetXmlBytes: ByteArray? = null

        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                when {
                    entry.name == "xl/sharedStrings.xml" -> {
                        val bytes = zip.readBytes()
                        sharedStrings.addAll(parseSharedStringsXml(bytes))
                    }
                    entry.name == "xl/worksheets/sheet1.xml" -> {
                        sheetXmlBytes = zip.readBytes()
                    }
                    sheetXmlBytes == null && entry.name.startsWith("xl/worksheets/sheet") && entry.name.endsWith(".xml") -> {
                        sheetXmlBytes = zip.readBytes()
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val rows = sheetXmlBytes?.let { parseWorksheetXml(it, sharedStrings) }.orEmpty()
            .filter { row -> row.any { it.isNotBlank() } }
        return buildPreview(rows)
    }

    fun applyMapping(
        rawRows: List<List<String>>,
        mapping: ColumnMapping,
    ): List<ParsedRow> {
        val results = mutableListOf<ParsedRow>()
        for (row in rawRows) {
            val dateStr = row.getOrNull(mapping.dateColumn)?.trim().orEmpty()
            val descStr = row.getOrNull(mapping.descriptionColumn)?.trim().orEmpty()
            if (dateStr.isEmpty() || descStr.isEmpty()) continue

            val date = parseFlexibleDate(dateStr) ?: continue
            val amountCents = extractAmountCents(row, mapping) ?: continue
            val adjustedAmount = if (mapping.invertSign) -amountCents else amountCents
            val catHint = mapping.categoryColumn?.let { row.getOrNull(it)?.trim()?.ifBlank { null } }

            results += ParsedRow(
                postedDate = date,
                rawDescription = descStr,
                merchant = TransactionFingerprint.cleanMerchant(descStr),
                amountCents = adjustedAmount,
                sourceCategoryHint = catHint,
            )
        }
        return results
    }

    private fun buildPreview(allRows: List<List<String>>): TabularPreview {
        if (allRows.isEmpty()) {
            return TabularPreview(
                headers = emptyList(),
                rawRows = emptyList(),
                suggestedMapping = ColumnMapping(0, 1, amountColumn = 2),
                parsedRows = emptyList(),
            )
        }
        val firstRow = allRows.first()
        val hasHeader = firstRow.any { cell ->
            val l = cell.lowercase(Locale.US)
            l.contains("date") || l.contains("desc") || l.contains("amount") ||
                l.contains("merchant") || l.contains("debit") || l.contains("credit")
        }
        val headers = if (hasHeader) firstRow else firstRow.indices.map { "Column ${it + 1}" }
        val dataRows = if (hasHeader) allRows.drop(1) else allRows
        val mapping = suggestMapping(headers, dataRows)
        val parsed = applyMapping(dataRows, mapping)
        return TabularPreview(headers, dataRows, mapping, parsed)
    }

    private fun suggestMapping(headers: List<String>, dataRows: List<List<String>>): ColumnMapping {
        val lower = headers.map { it.lowercase(Locale.US).trim() }

        val dateCol = lower.indexOfFirst { it.contains("post") && it.contains("date") }
            .takeIf { it >= 0 }
            ?: lower.indexOfFirst { it.contains("date") }.takeIf { it >= 0 }
            ?: 0

        val descCol = lower.indexOfFirst {
            it.contains("description") || it.contains("merchant") || it.contains("payee") || it.contains("name") || it.contains("memo")
        }.takeIf { it >= 0 } ?: 1.coerceAtMost((headers.size - 1).coerceAtLeast(0))

        val debitCol = lower.indexOfFirst { it.contains("debit") || it.contains("withdrawal") || it.contains("charge") }
            .takeIf { it >= 0 }
        val creditCol = lower.indexOfFirst { it.contains("credit") || it.contains("deposit") || it.contains("payment") }
            .takeIf { it >= 0 && it != debitCol }
        val amountCol = if (debitCol == null || creditCol == null) {
            lower.indexOfFirst { it == "amount" || it.contains("amount") || it.contains("total") }
                .takeIf { it >= 0 }
                ?: (headers.size - 1).coerceAtLeast(0)
        } else {
            null
        }
        val typeCol = lower.indexOfFirst {
            it == "type" || it.contains("transaction type") || it.contains("debit/credit") || it.contains("dr/cr")
        }.takeIf { it >= 0 }
        val categoryCol = lower.indexOfFirst { it.contains("category") }.takeIf { it >= 0 }

        // Detect credit-card exports where purchases are positive numbers (e.g. Amex/Discover)
        val invertSign = if (amountCol != null && dataRows.isNotEmpty()) {
            val sampleAmounts = dataRows.take(25).mapNotNull { row ->
                row.getOrNull(amountCol)?.let { parseAmountCents(it) }
            }
            val positives = sampleAmounts.count { it > 0 }
            val negatives = sampleAmounts.count { it < 0 }
            val headerHint = lower.any { it.contains("card") }
            headerHint && positives > negatives * 3
        } else {
            false
        }

        return ColumnMapping(
            dateColumn = dateCol,
            descriptionColumn = descCol,
            amountColumn = amountCol,
            debitColumn = debitCol,
            creditColumn = creditCol,
            typeColumn = typeCol,
            categoryColumn = categoryCol,
            invertSign = invertSign,
        )
    }

    private fun extractAmountCents(row: List<String>, mapping: ColumnMapping): Long? {
        if (mapping.amountColumn != null) {
            val raw = row.getOrNull(mapping.amountColumn) ?: return null
            val parsed = parseAmountCents(raw) ?: return null
            val typeVal = mapping.typeColumn?.let { row.getOrNull(it)?.trim()?.lowercase(Locale.US) }
            return when {
                typeVal == null -> parsed
                typeVal == "debit" || typeVal == "dr" || typeVal == "withdrawal" || typeVal == "charge" -> -kotlin.math.abs(parsed)
                typeVal == "credit" || typeVal == "cr" || typeVal == "deposit" -> kotlin.math.abs(parsed)
                else -> parsed
            }
        }
        val debit = mapping.debitColumn?.let { row.getOrNull(it) }?.let { parseAmountCents(it) }
        val credit = mapping.creditColumn?.let { row.getOrNull(it) }?.let { parseAmountCents(it) }
        return when {
            debit != null && debit != 0L -> -kotlin.math.abs(debit)
            credit != null && credit != 0L -> kotlin.math.abs(credit)
            else -> null
        }
    }

    fun parseAmountCents(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "-" || trimmed.equals("n/a", ignoreCase = true)) return null
        val isParenNegative = trimmed.startsWith("(") && trimmed.endsWith(")")
        val isCrCredit = trimmed.endsWith("CR", ignoreCase = true)
        val numeric = trimmed
            .removePrefix("(")
            .removeSuffix(")")
            .replace(Regex("CR$", RegexOption.IGNORE_CASE), "")
            .replace("$", "")
            .replace(",", "")
            .replace(" ", "")
            .trim()
        val decimal = numeric.toBigDecimalOrNull() ?: return null
        val cents = decimal.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toLong()
        return when {
            isParenNegative -> -kotlin.math.abs(cents)
            isCrCredit -> kotlin.math.abs(cents)
            else -> cents
        }
    }

    fun parseFlexibleDate(raw: String): LocalDate? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        // Handle Excel serial dates (e.g. 45678)
        val numericSerial = trimmed.toDoubleOrNull()
        if (numericSerial != null && numericSerial in 25000.0..65000.0) {
            return LocalDate.of(1899, 12, 30).plusDays(numericSerial.toLong())
        }
        val dateOnly = trimmed.substringBefore("T").substringBefore(" ")
        for (fmt in dateFormatters) {
            runCatching { return LocalDate.parse(trimmed, fmt) }
            if (dateOnly != trimmed) {
                runCatching { return LocalDate.parse(dateOnly, fmt) }
            }
        }
        return null
    }

    private fun detectDelimiter(text: String): Char {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val counts = listOf(',', ';', '\t').associateWith { ch -> firstLine.count { it == ch } }
        return counts.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key ?: ','
    }

    private fun parseDelimitedLines(text: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    currentRow += cell.toString().trim()
                    cell.clear()
                }
                (c == '\n' || c == '\r') && !inQuotes -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    currentRow += cell.toString().trim()
                    cell.clear()
                    if (currentRow.any { it.isNotEmpty() }) {
                        rows += currentRow.toList()
                    }
                    currentRow.clear()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += cell.toString().trim()
            if (currentRow.any { it.isNotEmpty() }) rows += currentRow.toList()
        }
        return rows
    }

    private fun parseSharedStringsXml(bytes: ByteArray): List<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(bytes.inputStream())
        val items = doc.getElementsByTagName("si")
        return buildList {
            for (i in 0 until items.length) {
                val si = items.item(i) as? Element ?: continue
                val textNodes = si.getElementsByTagName("t")
                val sb = StringBuilder()
                for (j in 0 until textNodes.length) {
                    sb.append(textNodes.item(j).textContent.orEmpty())
                }
                add(sb.toString())
            }
        }
    }

    private fun parseWorksheetXml(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(bytes.inputStream())
        val rowNodes = doc.getElementsByTagName("row")
        return buildList {
            for (r in 0 until rowNodes.length) {
                val rowEl = rowNodes.item(r) as? Element ?: continue
                val cells = rowEl.getElementsByTagName("c")
                val rowMap = mutableMapOf<Int, String>()
                var maxCol = -1
                for (c in 0 until cells.length) {
                    val cellEl = cells.item(c) as? Element ?: continue
                    val ref = cellEl.getAttribute("r")
                    val colIdx = columnLettersToIndex(ref.takeWhile { it.isLetter() })
                    if (colIdx > maxCol) maxCol = colIdx
                    val type = cellEl.getAttribute("t")
                    val value = when (type) {
                        "s" -> {
                            val idx = cellEl.getElementsByTagName("v").item(0)?.textContent?.toIntOrNull()
                            idx?.let { sharedStrings.getOrNull(it) }.orEmpty()
                        }
                        "inlineStr" -> {
                            cellEl.getElementsByTagName("t").item(0)?.textContent.orEmpty()
                        }
                        else -> {
                            cellEl.getElementsByTagName("v").item(0)?.textContent.orEmpty()
                        }
                    }
                    rowMap[colIdx] = value.trim()
                }
                if (maxCol >= 0) {
                    add((0..maxCol).map { idx -> rowMap[idx].orEmpty() })
                }
            }
        }
    }

    private fun columnLettersToIndex(letters: String): Int {
        var result = 0
        for (ch in letters.uppercase(Locale.US)) {
            result = result * 26 + (ch - 'A' + 1)
        }
        return (result - 1).coerceAtLeast(0)
    }
}
