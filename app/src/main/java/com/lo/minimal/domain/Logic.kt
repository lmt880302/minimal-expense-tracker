package com.lo.minimal.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Currency
import java.util.Locale

/**
 * Pure, Android-free domain logic so it can be unit-tested on the JVM.
 *
 * Money is stored as minor units (cents) in a [Long] to avoid floating point
 * errors. For zero-decimal currencies (JPY, KRW) the UI still stores cents
 * internally and formatting rounds for display; CSV exports the exact value.
 */
data class ExpenseRecord(
    val id: Long,
    val amountCents: Long,
    val date: LocalDate,
    val categoryName: String,
    val note: String,
)

object Money {
    /** Parse user input like "1,200.50" or "120" into cents. Null if invalid or <= 0. */
    fun parseToCents(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        val value = try { BigDecimal(cleaned) } catch (e: NumberFormatException) { return null }
        if (value <= BigDecimal.ZERO) return null
        return value.setScale(2, RoundingMode.HALF_UP).movePointRight(2).toLong()
    }

    /** Plain decimal string for CSV, e.g. 12000 -> "120", 12050 -> "120.5". */
    fun centsToPlain(cents: Long): String =
        BigDecimal(cents).movePointLeft(2).stripTrailingZeros().toPlainString()

    /** Editable text for an amount field, e.g. 120050 -> "1200.5". */
    fun centsToInput(cents: Long): String = centsToPlain(cents)

    fun format(cents: Long, currencyCode: String, locale: Locale = Locale.US): String {
        val format = NumberFormat.getCurrencyInstance(locale)
        format.currency = Currency.getInstance(currencyCode)
        // TWD/JPY/KRW etc. keep their standard fraction digits from the currency.
        return format.format(BigDecimal(cents).movePointLeft(2))
    }

    fun symbol(currencyCode: String, locale: Locale = Locale.US): String =
        Currency.getInstance(currencyCode).getSymbol(locale)
}

data class PeriodSummary(
    val totalCents: Long,
    val count: Int,
    val byCategory: List<CategoryTotal>,
)

data class CategoryTotal(val categoryName: String, val totalCents: Long, val count: Int) {
    fun shareOf(totalCents: Long): Double =
        if (totalCents == 0L) 0.0 else this.totalCents.toDouble() / totalCents.toDouble()
}

object Aggregation {
    fun summarize(records: List<ExpenseRecord>): PeriodSummary {
        val byCategory = records.groupBy { it.categoryName }
            .map { (name, items) -> CategoryTotal(name, items.sumOf { it.amountCents }, items.size) }
            .sortedByDescending { it.totalCents }
        return PeriodSummary(records.sumOf { it.amountCents }, records.size, byCategory)
    }

    fun inMonth(records: List<ExpenseRecord>, month: YearMonth): List<ExpenseRecord> =
        records.filter { YearMonth.from(it.date) == month }

    fun inYear(records: List<ExpenseRecord>, year: Int): List<ExpenseRecord> =
        records.filter { it.date.year == year }

    /** Daily average for a month: total / days in month. */
    fun dailyAverageCents(totalCents: Long, month: YearMonth): Long =
        if (month.lengthOfMonth() == 0) 0 else totalCents / month.lengthOfMonth()

    /** Monthly average for a year: total / 12. */
    fun monthlyAverageCents(totalCents: Long): Long = totalCents / 12

    /** Totals for months 1..12 of [year], always 12 entries, zeros included. */
    fun monthlyTotals(records: List<ExpenseRecord>, year: Int): List<Long> {
        val totals = LongArray(12)
        records.filter { it.date.year == year }.forEach { totals[it.date.monthValue - 1] += it.amountCents }
        return totals.toList()
    }

    /** 1-based month with the highest spending, or null when the year is empty. */
    fun highestMonth(records: List<ExpenseRecord>, year: Int): Int? {
        val totals = monthlyTotals(records, year)
        if (totals.all { it == 0L }) return null
        return totals.indices.maxByOrNull { totals[it] }!! + 1
    }
}

enum class ExportScope { ALL, MONTHLY, YEARLY }

object Csv {
    const val HEADER = "Date,Amount,Category,Note"
    const val BOM = "\uFEFF"

    fun fileName(scope: ExportScope, month: YearMonth? = null, year: Int? = null): String = when (scope) {
        ExportScope.ALL -> "Expenses_All_Records.csv"
        ExportScope.MONTHLY -> "Expenses_${month}.csv" // yyyy-MM
        ExportScope.YEARLY -> "Expenses_${year}.csv"
    }

    fun filter(records: List<ExpenseRecord>, scope: ExportScope, month: YearMonth? = null, year: Int? = null): List<ExpenseRecord> =
        when (scope) {
            ExportScope.ALL -> records
            ExportScope.MONTHLY -> Aggregation.inMonth(records, requireNotNull(month))
            ExportScope.YEARLY -> Aggregation.inYear(records, requireNotNull(year))
        }.sortedWith(compareBy({ it.date }, { it.id }))

    /** RFC 4180 field escaping. */
    fun escape(field: String): String =
        if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else field

    /** Full CSV text including UTF-8 BOM, CRLF line endings, sorted old to new. */
    fun build(records: List<ExpenseRecord>): String {
        val sorted = records.sortedWith(compareBy({ it.date }, { it.id }))
        val sb = StringBuilder()
        sb.append(BOM).append(HEADER).append("\r\n")
        for (r in sorted) {
            sb.append(r.date.toString()).append(',')
                .append(Money.centsToPlain(r.amountCents)).append(',')
                .append(escape(r.categoryName)).append(',')
                .append(escape(r.note)).append("\r\n")
        }
        return sb.toString()
    }
}

object CategoryRules {
    val DEFAULT_CATEGORIES = listOf(
        "Bills", "Clothing", "Entertainment", "Family", "Food",
        "Healthcare", "Miscellaneous", "Personal Care", "Transportation", "Travel",
    )

    /** A category may be deleted only if it is custom and has no transactions. */
    fun canDelete(isDefault: Boolean, transactionCount: Int): Boolean =
        !isDefault && transactionCount == 0

    fun deleteBlockReason(isDefault: Boolean, transactionCount: Int): String? = when {
        isDefault -> "Default categories cannot be deleted."
        transactionCount > 0 -> "This category has $transactionCount record(s) and cannot be deleted."
        else -> null
    }
}
