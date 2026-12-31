package com.lo.minimal.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale

/**
 * Pure, Android-free domain logic so it can be unit-tested on the JVM.
 *
 * Money is stored as minor units (cents) in a [Long] to avoid floating point
 * errors. Zero-decimal currencies (TWD, JPY, KRW) display, accept input and
 * export as integers rounded half-up; USD, EUR and HKD use two decimals.
 * Stored values stay precise, so switching currency never loses data.
 */
data class ExpenseRecord(
    val id: Long,
    val amountCents: Long,
    val date: LocalDate,
    val categoryName: String,
    val note: String,
)

object Money {
    /** Currencies shown and entered without decimals (Taiwan, Japan, Korea). */
    private val ZERO_DECIMAL = setOf("TWD", "JPY", "KRW")

    /** Fraction digits for display, input and CSV export per currency. */
    fun fractionDigits(currencyCode: String): Int =
        if (currencyCode.uppercase() in ZERO_DECIMAL) 0 else 2

    /**
     * Parse user input like "1,200.50" or "120" into cents. Null if invalid or <= 0.
     * Amounts are always stored precisely as cents; for zero-decimal
     * currencies the value is rounded half-up to a whole unit.
     */
    fun parseToCents(input: String, currencyCode: String = "USD"): Long? {
        val cleaned = input.trim().replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        val value = try { BigDecimal(cleaned) } catch (e: NumberFormatException) { return null }
        if (value <= BigDecimal.ZERO) return null
        val rounded = value.setScale(fractionDigits(currencyCode), RoundingMode.HALF_UP)
        if (rounded <= BigDecimal.ZERO) return null
        return rounded.movePointRight(2).toLong()
    }

    /**
     * Plain decimal string for CSV. Without a currency the exact stored
     * value is written; with one, zero-decimal currencies export integers
     * (rounded half-up) and others export exactly two decimals.
     */
    fun centsToPlain(cents: Long, currencyCode: String? = null): String {
        val value = BigDecimal(cents).movePointLeft(2)
        return if (currencyCode == null) {
            value.stripTrailingZeros().toPlainString()
        } else {
            value.setScale(fractionDigits(currencyCode), RoundingMode.HALF_UP).toPlainString()
        }
    }

    /** Editable text for an amount field, rounded to the currency's decimals. */
    fun centsToInput(cents: Long, currencyCode: String = "USD"): String =
        if (fractionDigits(currencyCode) == 0) centsToPlain(cents, currencyCode)
        else BigDecimal(cents).movePointLeft(2).stripTrailingZeros().toPlainString()

    fun format(cents: Long, currencyCode: String, locale: Locale = Locale.US): String {
        val format = NumberFormat.getCurrencyInstance(locale)
        format.currency = Currency.getInstance(currencyCode)
        val digits = fractionDigits(currencyCode)
        format.minimumFractionDigits = digits
        format.maximumFractionDigits = digits
        format.roundingMode = RoundingMode.HALF_UP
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

/** Inclusive custom date range for queries. Start must not be after end. */
data class DateRange(val start: LocalDate, val end: LocalDate) {
    init { require(!start.isAfter(end)) { "Start date must not be after end date." } }

    /** Number of days in the range, both endpoints included (single day = 1). */
    val days: Long get() = ChronoUnit.DAYS.between(start, end) + 1

    fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)

    companion object {
        fun isValid(start: LocalDate, end: LocalDate): Boolean = !start.isAfter(end)
        fun of(start: LocalDate, end: LocalDate): DateRange? =
            if (isValid(start, end)) DateRange(start, end) else null
    }
}

enum class RangePreset(val label: String) {
    LAST_7_DAYS("Last 7 days"),
    LAST_30_DAYS("Last 30 days"),
    THIS_MONTH("This month"),
    THIS_YEAR("This year"),
    ALL_TIME("All time"),
}

object RangePresets {
    /**
     * Resolve a preset against [today]. "Last N days" includes today.
     * All time spans the earliest to the latest record (today when empty),
     * so future-dated records are included too.
     */
    fun range(
        preset: RangePreset,
        today: LocalDate,
        earliest: LocalDate? = null,
        latest: LocalDate? = null,
    ): DateRange = when (preset) {
        RangePreset.LAST_7_DAYS -> DateRange(today.minusDays(6), today)
        RangePreset.LAST_30_DAYS -> DateRange(today.minusDays(29), today)
        RangePreset.THIS_MONTH -> DateRange(today.withDayOfMonth(1), YearMonth.from(today).atEndOfMonth())
        RangePreset.THIS_YEAR -> DateRange(LocalDate.of(today.year, 1, 1), LocalDate.of(today.year, 12, 31))
        RangePreset.ALL_TIME -> DateRange(
            earliest ?: today,
            maxOf(today, latest ?: today),
        )
    }
}

data class RangeSummary(
    val range: DateRange,
    val totalCents: Long,
    val count: Int,
    val dailyAverageCents: Long,
    val byCategory: List<CategoryTotal>,
)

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

    fun inRange(records: List<ExpenseRecord>, range: DateRange): List<ExpenseRecord> =
        records.filter { range.contains(it.date) }

    /** Summary for a custom range; empty ranges yield zero totals. */
    fun rangeSummary(records: List<ExpenseRecord>, range: DateRange): RangeSummary {
        val summary = summarize(inRange(records, range))
        return RangeSummary(
            range = range,
            totalCents = summary.totalCents,
            count = summary.count,
            dailyAverageCents = if (range.days == 0L) 0 else summary.totalCents / range.days,
            byCategory = summary.byCategory,
        )
    }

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

enum class ExportScope { ALL, MONTHLY, YEARLY, RANGE }

object Csv {
    const val HEADER = "Date,Amount,Category,Note"
    const val BOM = "\uFEFF"

    fun fileName(
        scope: ExportScope,
        month: YearMonth? = null,
        year: Int? = null,
        range: DateRange? = null,
    ): String = when (scope) {
        ExportScope.ALL -> "Expenses_All_Records.csv"
        ExportScope.MONTHLY -> "Expenses_${month}.csv" // yyyy-MM
        ExportScope.YEARLY -> "Expenses_${year}.csv"
        ExportScope.RANGE -> "Expenses_${requireNotNull(range).start}_${requireNotNull(range).end}.csv"
    }

    fun filter(
        records: List<ExpenseRecord>,
        scope: ExportScope,
        month: YearMonth? = null,
        year: Int? = null,
        range: DateRange? = null,
    ): List<ExpenseRecord> =
        when (scope) {
            ExportScope.ALL -> records
            ExportScope.MONTHLY -> Aggregation.inMonth(records, requireNotNull(month))
            ExportScope.YEARLY -> Aggregation.inYear(records, requireNotNull(year))
            ExportScope.RANGE -> Aggregation.inRange(records, requireNotNull(range))
        }.sortedWith(compareBy({ it.date }, { it.id }))

    /** RFC 4180 field escaping. */
    fun escape(field: String): String =
        if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else field

    /**
     * Full CSV text including UTF-8 BOM, CRLF line endings, sorted old to new.
     * Amounts follow [currencyCode] decimals when given (TWD integer,
     * USD/EUR two decimals); stored values stay precise internally.
     */
    fun build(records: List<ExpenseRecord>, currencyCode: String? = null): String {
        val sorted = records.sortedWith(compareBy({ it.date }, { it.id }))
        val sb = StringBuilder()
        sb.append(BOM).append(HEADER).append("\r\n")
        for (r in sorted) {
            sb.append(r.date.toString()).append(',')
                .append(Money.centsToPlain(r.amountCents, currencyCode)).append(',')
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
