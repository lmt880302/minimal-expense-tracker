package com.lo.minimal

import com.lo.minimal.domain.Aggregation
import com.lo.minimal.domain.Csv
import com.lo.minimal.domain.DateRange
import com.lo.minimal.domain.ExpenseRecord
import com.lo.minimal.domain.ExportScope
import com.lo.minimal.domain.RangePreset
import com.lo.minimal.domain.RangePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RangeTest {

    private fun record(id: Long, cents: Long, date: String, category: String, note: String = "") =
        ExpenseRecord(id, cents, LocalDate.parse(date), category, note)

    private val sample = listOf(
        record(1, 10_000, "2026-12-01", "Food", "Start day"),
        record(2, 20_000, "2026-12-15", "Food", "Middle"),
        record(3, 30_000, "2026-12-31", "Travel", "End day"),
        record(4, 40_000, "2026-11-30", "Bills", "Before"),
        record(5, 50_000, "2027-01-01", "Bills", "After"),
    )

    private val december = DateRange(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"))

    @Test fun inclusiveBoundaries() {
        val inRange = Aggregation.inRange(sample, december)
        assertEquals(listOf(1L, 2L, 3L), inRange.map { it.id })
        assertTrue(december.contains(LocalDate.parse("2026-12-01")))
        assertTrue(december.contains(LocalDate.parse("2026-12-31")))
        assertFalse(december.contains(LocalDate.parse("2026-11-30")))
        assertFalse(december.contains(LocalDate.parse("2027-01-01")))
        assertEquals(31L, december.days)
    }

    @Test fun singleDayRange() {
        val day = DateRange(LocalDate.parse("2026-12-15"), LocalDate.parse("2026-12-15"))
        assertEquals(1L, day.days)
        val summary = Aggregation.rangeSummary(sample, day)
        assertEquals(20_000L, summary.totalCents)
        assertEquals(1, summary.count)
        assertEquals(20_000L, summary.dailyAverageCents)
    }

    @Test fun rangeSummaryTotalsAndCategories() {
        val summary = Aggregation.rangeSummary(sample, december)
        assertEquals(60_000L, summary.totalCents)
        assertEquals(3, summary.count)
        assertEquals(60_000L / 31, summary.dailyAverageCents)
        assertEquals(listOf("Food", "Travel"), summary.byCategory.map { it.categoryName })
        assertEquals(30_000L, summary.byCategory[0].totalCents)
        assertEquals(0.5, summary.byCategory[0].shareOf(summary.totalCents), 0.0001)
    }

    @Test fun emptyRangeIsZero() {
        val empty = DateRange(LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-30"))
        val summary = Aggregation.rangeSummary(sample, empty)
        assertEquals(0L, summary.totalCents)
        assertEquals(0, summary.count)
        assertEquals(0L, summary.dailyAverageCents)
        assertTrue(summary.byCategory.isEmpty())
        assertTrue(Aggregation.inRange(sample, empty).isEmpty())
    }

    @Test fun invalidRangeRejected() {
        assertFalse(DateRange.isValid(LocalDate.parse("2026-12-31"), LocalDate.parse("2026-12-01")))
        assertNull(DateRange.of(LocalDate.parse("2026-12-31"), LocalDate.parse("2026-12-01")))
        assertTrue(DateRange.isValid(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-01")))
    }

    @Test fun presetDateMath() {
        val today = LocalDate.parse("2026-12-31")
        assertEquals(
            DateRange(LocalDate.parse("2026-12-25"), today),
            RangePresets.range(RangePreset.LAST_7_DAYS, today),
        )
        assertEquals(7L, RangePresets.range(RangePreset.LAST_7_DAYS, today).days)
        assertEquals(
            DateRange(LocalDate.parse("2026-12-02"), today),
            RangePresets.range(RangePreset.LAST_30_DAYS, today),
        )
        assertEquals(30L, RangePresets.range(RangePreset.LAST_30_DAYS, today).days)
        assertEquals(
            DateRange(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31")),
            RangePresets.range(RangePreset.THIS_MONTH, today),
        )
        // February in a leap year ends on the 29th.
        assertEquals(
            LocalDate.parse("2024-02-29"),
            RangePresets.range(RangePreset.THIS_MONTH, LocalDate.parse("2024-02-10")).end,
        )
        assertEquals(
            DateRange(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31")),
            RangePresets.range(RangePreset.THIS_YEAR, today),
        )
    }

    @Test fun allTimePresetUsesRecordBounds() {
        val today = LocalDate.parse("2026-12-31")
        // Includes a future-dated record as the end bound.
        assertEquals(
            DateRange(LocalDate.parse("2026-11-30"), LocalDate.parse("2027-01-01")),
            RangePresets.range(
                RangePreset.ALL_TIME, today,
                earliest = LocalDate.parse("2026-11-30"),
                latest = LocalDate.parse("2027-01-01"),
            ),
        )
        // No records: falls back to today only.
        assertEquals(
            DateRange(today, today),
            RangePresets.range(RangePreset.ALL_TIME, today),
        )
    }

    @Test fun rangeCsvFileNameAndFilter() {
        assertEquals(
            "Expenses_2026-12-01_2026-12-31.csv",
            Csv.fileName(ExportScope.RANGE, range = december),
        )
        val filtered = Csv.filter(sample, ExportScope.RANGE, range = december)
        assertEquals(listOf(1L, 2L, 3L), filtered.map { it.id })
        val csv = Csv.build(filtered)
        assertTrue(csv.contains("2026-12-01,100,Food,Start day"))
        assertFalse(csv.contains("Before"))
        assertFalse(csv.contains("After"))
    }
}
