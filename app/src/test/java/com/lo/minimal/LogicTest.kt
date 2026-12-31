package com.lo.minimal

import com.lo.minimal.domain.Aggregation
import com.lo.minimal.domain.CategoryRules
import com.lo.minimal.domain.Csv
import com.lo.minimal.domain.ExpenseRecord
import com.lo.minimal.domain.ExportScope
import com.lo.minimal.domain.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class LogicTest {

    private fun record(id: Long, cents: Long, date: String, category: String, note: String = "") =
        ExpenseRecord(id, cents, LocalDate.parse(date), category, note)

    private val sample = listOf(
        record(1, 12_000, "2026-12-01", "Food", "Lunch"),
        record(2, 85_000, "2026-12-02", "Transportation", "Taxi"),
        record(3, 150_000, "2026-12-03", "Clothing", "New shirt"),
        record(4, 30_000, "2026-12-04", "Bills", "Internet"),
        record(5, 50_000, "2026-01-15", "Food", "Groceries"),
        record(6, 20_000, "2025-12-31", "Travel", "Hotel"),
    )

    // ---- Money ----

    @Test fun parseAmount() {
        assertEquals(12_000L, Money.parseToCents("120"))
        assertEquals(120_050L, Money.parseToCents("1,200.50"))
        assertEquals(99L, Money.parseToCents("0.99"))
        assertNull(Money.parseToCents(""))
        assertNull(Money.parseToCents("abc"))
        assertNull(Money.parseToCents("0"))
        assertNull(Money.parseToCents("-5"))
    }

    @Test fun plainAmount() {
        assertEquals("120", Money.centsToPlain(12_000))
        assertEquals("120.5", Money.centsToPlain(12_050))
        assertEquals("0.99", Money.centsToPlain(99))
    }

    @Test fun currencyFormatting() {
        assertTrue(Money.format(120_000, "USD").contains("1,200"))
        assertTrue(Money.format(120_000, "TWD").isNotBlank())
        assertTrue(Money.format(120_000, "JPY").isNotBlank())
    }

    // ---- Aggregation ----

    @Test fun monthlySummary() {
        val dec = Aggregation.inMonth(sample, YearMonth.of(2026, 12))
        val summary = Aggregation.summarize(dec)
        assertEquals(277_000L, summary.totalCents)
        assertEquals(4, summary.count)
        assertEquals("Clothing", summary.byCategory.first().categoryName)
    }

    @Test fun yearlySummaryAndAverages() {
        val year = Aggregation.inYear(sample, 2026)
        val summary = Aggregation.summarize(year)
        assertEquals(327_000L, summary.totalCents)
        assertEquals(5, summary.count)
        assertEquals(327_000L / 12, Aggregation.monthlyAverageCents(summary.totalCents))
        assertEquals(277_000L / 31, Aggregation.dailyAverageCents(277_000, YearMonth.of(2026, 12)))
    }

    @Test fun monthlyTotalsIncludeZeroMonths() {
        val totals = Aggregation.monthlyTotals(sample, 2026)
        assertEquals(12, totals.size)
        assertEquals(50_000L, totals[0])   // January
        assertEquals(0L, totals[1])        // February empty
        assertEquals(277_000L, totals[11]) // December
        assertEquals(12, Aggregation.highestMonth(sample, 2026))
    }

    @Test fun emptyYear() {
        val totals = Aggregation.monthlyTotals(sample, 2030)
        assertTrue(totals.all { it == 0L })
        assertNull(Aggregation.highestMonth(sample, 2030))
        val summary = Aggregation.summarize(Aggregation.inYear(sample, 2030))
        assertEquals(0L, summary.totalCents)
        assertEquals(0, summary.count)
    }

    // ---- CSV ----

    @Test fun csvAllRecords() {
        val csv = Csv.build(Csv.filter(sample, ExportScope.ALL))
        assertTrue(csv.startsWith(Csv.BOM + "Date,Amount,Category,Note"))
        val lines = csv.trim().lines()
        assertEquals(7, lines.size) // header + 6 records, nothing omitted
        assertTrue(lines[1].startsWith("2025-12-31")) // sorted old to new
        assertTrue(lines[6].startsWith("2026-12-04"))
        assertTrue(csv.contains("2026-12-01,120,Food,Lunch"))
    }

    @Test fun csvMonthlyAndYearly() {
        val monthly = Csv.filter(sample, ExportScope.MONTHLY, month = YearMonth.of(2026, 12))
        assertEquals(4, monthly.size)
        val yearly = Csv.filter(sample, ExportScope.YEARLY, year = 2026)
        assertEquals(5, yearly.size)
        val empty = Csv.filter(sample, ExportScope.MONTHLY, month = YearMonth.of(2030, 1))
        assertEquals(0, empty.size)
        assertEquals(Csv.BOM + Csv.HEADER + "\r\n", Csv.build(empty))
    }

    @Test fun csvEscaping() {
        val tricky = listOf(
            record(1, 10_000, "2026-12-01", "Food", "Lunch, with friends"),
            record(2, 20_000, "2026-12-02", "Food", "Said \"hello\""),
            record(3, 30_000, "2026-12-03", "Food", "Line one\nLine two"),
        )
        val csv = Csv.build(tricky)
        assertTrue(csv.contains("\"Lunch, with friends\""))
        assertTrue(csv.contains("\"Said \"\"hello\"\"\""))
        assertTrue(csv.contains("\"Line one\nLine two\""))
    }

    @Test fun csvFileNames() {
        assertEquals("Expenses_All_Records.csv", Csv.fileName(ExportScope.ALL))
        assertEquals("Expenses_2026-12.csv", Csv.fileName(ExportScope.MONTHLY, month = YearMonth.of(2026, 12)))
        assertEquals("Expenses_2026.csv", Csv.fileName(ExportScope.YEARLY, year = 2026))
    }

    // ---- Categories ----

    @Test fun defaultCategoriesExact() {
        assertEquals(
            listOf("Bills", "Clothing", "Entertainment", "Family", "Food",
                "Healthcare", "Miscellaneous", "Personal Care", "Transportation", "Travel"),
            CategoryRules.DEFAULT_CATEGORIES,
        )
    }

    @Test fun categoryDeleteGuard() {
        assertFalse(CategoryRules.canDelete(isDefault = true, transactionCount = 0))
        assertFalse(CategoryRules.canDelete(isDefault = false, transactionCount = 3))
        assertTrue(CategoryRules.canDelete(isDefault = false, transactionCount = 0))
    }
}
