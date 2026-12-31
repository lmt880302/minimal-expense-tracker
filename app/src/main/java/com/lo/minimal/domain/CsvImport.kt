package com.lo.minimal.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/**
 * Pure, Android-free CSV import logic so it can be unit-tested on the JVM.
 *
 * Accepts files produced by the app's own export (header
 * `Date,Amount,Category,Note`, UTF-8 with BOM, RFC 4180 quoting) as well as
 * reasonable hand-made variants: header optional, columns reordered when a
 * header is present, `yyyy/MM/dd` dates, thousands separators and currency
 * symbols/codes in amounts.
 */
data class ImportRow(
    val lineNumber: Int,
    val date: LocalDate,
    val amountCents: Long,
    val categoryName: String,
    val note: String,
)

data class InvalidImportRow(
    val lineNumber: Int,
    val reason: String,
)

data class CsvParseResult(
    /** Valid data rows, in file order. */
    val rows: List<ImportRow>,
    val invalidRows: List<InvalidImportRow>,
    /** Data rows seen, excluding the header and blank lines. */
    val totalRows: Int,
) {
    val validCount: Int get() = rows.size
    val invalidCount: Int get() = invalidRows.size
    val totalCents: Long get() = rows.sumOf { it.amountCents }
    val earliestDate: LocalDate? get() = rows.minOfOrNull { it.date }
    val latestDate: LocalDate? get() = rows.maxOfOrNull { it.date }
}

data class ImportPlan(
    val toImport: List<ImportRow>,
    val skippedDuplicates: Int,
)

data class ImportReport(
    val imported: Int,
    val skippedDuplicates: Int,
    val createdCategories: List<String>,
)

object CsvImport {

    private val DATE_FORMATS = listOf(
        DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu/MM/dd").withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu-M-d").withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu/M/d").withResolverStyle(ResolverStyle.STRICT),
    )

    private val CURRENCY_CODES = listOf(
        "NT$", "TWD", "USD", "JPY", "KRW", "EUR", "HKD", "CNY", "GBP",
    )

    /** Normalized category key used for case-insensitive matching. */
    fun categoryKey(name: String): String = name.trim().lowercase()

    /**
     * Which of [rows]' categories already exist and which must be created.
     * Returns existing-name-by-key to the list of new category names to create
     * (first-seen spelling preserved, in first-seen order).
     */
    fun resolveCategories(
        rows: List<ImportRow>,
        existingCategoryNames: Collection<String>,
    ): Pair<Map<String, String>, List<String>> {
        val byKey = existingCategoryNames.associateBy { categoryKey(it) }.toMutableMap()
        val toCreate = mutableListOf<String>()
        for (row in rows) {
            val key = categoryKey(row.categoryName)
            if (key !in byKey) {
                byKey[key] = row.categoryName.trim()
                toCreate += row.categoryName.trim()
            }
        }
        return byKey to toCreate
    }

    private data class DedupeKey(
        val date: LocalDate,
        val amountCents: Long,
        val categoryKey: String,
        val note: String,
    )

    private fun keyOf(date: LocalDate, amountCents: Long, categoryName: String, note: String) =
        DedupeKey(date, amountCents, categoryKey(categoryName), note.trim())

    /**
     * Decide which rows to insert. When [skipDuplicates] is on, a row is a
     * duplicate if an existing record — or an earlier row in the same file —
     * has the same date, amount, category (case-insensitive) and note.
     */
    fun planImport(
        rows: List<ImportRow>,
        existing: List<ExpenseRecord>,
        skipDuplicates: Boolean,
    ): ImportPlan {
        if (!skipDuplicates) return ImportPlan(rows, 0)
        val seen = existing
            .map { keyOf(it.date, it.amountCents, it.categoryName, it.note) }
            .toMutableSet()
        val toImport = mutableListOf<ImportRow>()
        var skipped = 0
        for (row in rows) {
            val key = keyOf(row.date, row.amountCents, row.categoryName, row.note)
            if (key in seen) {
                skipped++
            } else {
                seen += key
                toImport += row
            }
        }
        return ImportPlan(toImport, skipped)
    }

    fun parse(text: String): CsvParseResult {
        val rawRows = splitRows(text.removePrefix(Csv.BOM))
            .filter { (_, fields) -> fields.any { it.isNotBlank() } }
        if (rawRows.isEmpty()) return CsvParseResult(emptyList(), emptyList(), 0)

        // Header detection: first row naming at least Date and Amount.
        val firstFields = rawRows.first().second.map { it.trim().lowercase() }
        val hasHeader = "date" in firstFields && "amount" in firstFields
        val dateIdx: Int
        val amountIdx: Int
        val categoryIdx: Int
        val noteIdx: Int
        val dataRows: List<Pair<Int, List<String>>>
        if (hasHeader) {
            dateIdx = firstFields.indexOf("date")
            amountIdx = firstFields.indexOf("amount")
            categoryIdx = firstFields.indexOf("category")
            noteIdx = firstFields.indexOf("note")
            dataRows = rawRows.drop(1)
        } else {
            dateIdx = 0; amountIdx = 1; categoryIdx = 2; noteIdx = 3
            dataRows = rawRows
        }

        val rows = mutableListOf<ImportRow>()
        val invalid = mutableListOf<InvalidImportRow>()
        for ((lineNumber, fields) in dataRows) {
            fun field(index: Int): String =
                if (index in fields.indices) fields[index].trim() else ""

            val dateText = field(dateIdx)
            val date = parseDate(dateText)
            if (date == null) {
                invalid += InvalidImportRow(lineNumber, "Invalid date \"$dateText\"")
                continue
            }
            val amountText = field(amountIdx)
            val amountCents = parseAmount(amountText)
            if (amountCents == null) {
                invalid += InvalidImportRow(lineNumber, "Invalid amount \"$amountText\"")
                continue
            }
            val category = field(categoryIdx)
            if (category.isBlank()) {
                invalid += InvalidImportRow(lineNumber, "Missing category")
                continue
            }
            // Without a header, extra trailing fields belong to the note.
            val note = if (!hasHeader && fields.size > 4) {
                fields.drop(3).joinToString(",").trim()
            } else {
                field(noteIdx)
            }
            rows += ImportRow(lineNumber, date, amountCents, category, note)
        }
        return CsvParseResult(rows, invalid, dataRows.size)
    }

    fun parseDate(text: String): LocalDate? {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return null
        for (format in DATE_FORMATS) {
            try {
                return LocalDate.parse(cleaned, format)
            } catch (e: Exception) {
                // try next format
            }
        }
        return null
    }

    /** Tolerates thousands separators, spaces and currency symbols/codes. */
    fun parseAmount(text: String): Long? {
        var cleaned = text.trim()
            .replace("\u00A0", "")
            .replace(" ", "")
            .replace(",", "")
        for (code in CURRENCY_CODES) {
            cleaned = cleaned.replace(code, "", ignoreCase = true)
        }
        cleaned = cleaned.replace(Regex("[$€£¥₩]"), "")
        return Money.parseToCents(cleaned)
    }

    /**
     * RFC 4180 row splitter: quoted fields may contain commas, doubled
     * quotes and embedded newlines. Returns (1-based start line, fields).
     */
    private fun splitRows(text: String): List<Pair<Int, List<String>>> {
        val rows = mutableListOf<Pair<Int, List<String>>>()
        var fields = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var line = 1
        var rowStartLine = 1
        var i = 0
        fun endField() {
            fields += field.toString()
            field.setLength(0)
        }
        fun endRow() {
            endField()
            rows += rowStartLine to fields
            fields = mutableListOf()
        }
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                when {
                    c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                        field.append('"'); i += 2
                    }
                    c == '"' -> { inQuotes = false; i++ }
                    else -> {
                        if (c == '\n') line++
                        field.append(c); i++
                    }
                }
            } else {
                when (c) {
                    '"' -> {
                        // A quote at the start of a field opens a quoted field;
                        // elsewhere it is kept literally.
                        if (field.isEmpty()) inQuotes = true else field.append(c)
                        i++
                    }
                    ',' -> { endField(); i++ }
                    '\r' -> {
                        endRow(); line++; rowStartLine = line
                        i += if (i + 1 < text.length && text[i + 1] == '\n') 2 else 1
                    }
                    '\n' -> { endRow(); line++; rowStartLine = line; i++ }
                    else -> { field.append(c); i++ }
                }
            }
        }
        if (field.isNotEmpty() || fields.isNotEmpty()) endRow()
        return rows
    }
}
