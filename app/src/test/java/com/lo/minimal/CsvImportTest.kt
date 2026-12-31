package com.lo.minimal

import com.lo.minimal.domain.CategoryRules
import com.lo.minimal.domain.Csv
import com.lo.minimal.domain.CsvImport
import com.lo.minimal.domain.ExpenseRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CsvImportTest {

    @Test
    fun `parses exported format with BOM and header`() {
        val text = Csv.BOM + "Date,Amount,Category,Note\r\n" +
            "2026-12-01,120,Food,Lunch\r\n" +
            "2026-12-02,850.5,Transportation,Taxi\r\n"
        val result = CsvImport.parse(text)
        assertEquals(2, result.totalRows)
        assertEquals(2, result.validCount)
        assertEquals(0, result.invalidCount)
        assertEquals(LocalDate.of(2026, 12, 1), result.rows[0].date)
        assertEquals(12_000L, result.rows[0].amountCents)
        assertEquals("Food", result.rows[0].categoryName)
        assertEquals("Lunch", result.rows[0].note)
        assertEquals(85_050L, result.rows[1].amountCents)
        assertEquals(97_050L, result.totalCents)
        assertEquals(LocalDate.of(2026, 12, 1), result.earliestDate)
        assertEquals(LocalDate.of(2026, 12, 2), result.latestDate)
    }

    @Test
    fun `round trip export then import preserves records`() {
        val records = listOf(
            ExpenseRecord(1, 12_000, LocalDate.of(2026, 12, 1), "Food", "Lunch, with \"friends\""),
            ExpenseRecord(2, 85_050, LocalDate.of(2026, 12, 2), "Transportation", "Taxi\nlate night"),
            ExpenseRecord(3, 30_000, LocalDate.of(2026, 12, 4), "Bills", ""),
        )
        val result = CsvImport.parse(Csv.build(records))
        assertEquals(3, result.validCount)
        assertEquals(0, result.invalidCount)
        assertEquals(records.map { it.amountCents }, result.rows.map { it.amountCents })
        assertEquals(records.map { it.date }, result.rows.map { it.date })
        assertEquals(records.map { it.categoryName }, result.rows.map { it.categoryName })
        assertEquals(records.map { it.note }, result.rows.map { it.note })
    }

    @Test
    fun `quoted commas quotes and embedded newlines`() {
        val text = "Date,Amount,Category,Note\n" +
            "2026-12-01,120,Food,\"Lunch, dinner\"\n" +
            "2026-12-02,200,Food,\"He said \"\"hi\"\"\"\n" +
            "2026-12-03,300,Travel,\"Line one\nLine two\"\n" +
            "2026-12-04,400,Bills,Internet\n"
        val result = CsvImport.parse(text)
        assertEquals(4, result.validCount)
        assertEquals("Lunch, dinner", result.rows[0].note)
        assertEquals("He said \"hi\"", result.rows[1].note)
        assertEquals("Line one\nLine two", result.rows[2].note)
        // Line numbers account for the embedded newline.
        assertEquals(6, result.rows[3].lineNumber)
    }

    @Test
    fun `header optional and blank lines skipped`() {
        val text = "\n2026-12-01,120,Food,Lunch\n\n2026-12-02,850,Transportation,\n"
        val result = CsvImport.parse(text)
        assertEquals(2, result.totalRows)
        assertEquals(2, result.validCount)
        assertEquals("", result.rows[1].note)
    }

    @Test
    fun `header column reorder and case insensitive`() {
        val text = "note,CATEGORY,amount,Date\n" +
            "Lunch,Food,120,2026-12-01\n"
        val result = CsvImport.parse(text)
        assertEquals(1, result.validCount)
        assertEquals("Food", result.rows[0].categoryName)
        assertEquals(12_000L, result.rows[0].amountCents)
        assertEquals("Lunch", result.rows[0].note)
    }

    @Test
    fun `date and amount variants`() {
        val text = "Date,Amount,Category,Note\n" +
            "2026/12/01,\"1,200.50\",Food,Lunch\n" +
            "2026-12-02,NT$850,Transportation,Taxi\n" +
            "2026-12-03,$ 300,Bills,Internet\n" +
            "2026-12-04,1500 TWD,Clothing,Shirt\n"
        val result = CsvImport.parse(text)
        assertEquals(4, result.validCount)
        assertEquals(120_050L, result.rows[0].amountCents)
        assertEquals(85_000L, result.rows[1].amountCents)
        assertEquals(30_000L, result.rows[2].amountCents)
        assertEquals(150_000L, result.rows[3].amountCents)
    }

    @Test
    fun `invalid rows reported with reasons and line numbers`() {
        val text = "Date,Amount,Category,Note\n" +
            "not-a-date,120,Food,Lunch\n" +
            "2026-12-02,abc,Transportation,Taxi\n" +
            "2026-12-03,300,,No category\n" +
            "2026-12-04,-50,Bills,Negative\n" +
            "2026-02-30,100,Food,Impossible date\n" +
            "2026-12-05,100,Food,Good\n"
        val result = CsvImport.parse(text)
        assertEquals(6, result.totalRows)
        assertEquals(1, result.validCount)
        assertEquals(5, result.invalidCount)
        assertEquals(2, result.invalidRows[0].lineNumber)
        assertTrue(result.invalidRows[0].reason.contains("date", ignoreCase = true))
        assertTrue(result.invalidRows[1].reason.contains("amount", ignoreCase = true))
        assertTrue(result.invalidRows[2].reason.contains("category", ignoreCase = true))
        assertEquals("Good", result.rows[0].note)
    }

    @Test
    fun `empty and header only files have no rows`() {
        assertEquals(0, CsvImport.parse("").totalRows)
        assertEquals(0, CsvImport.parse(Csv.BOM + Csv.HEADER + "\r\n").totalRows)
        assertNull(CsvImport.parse("").earliestDate)
    }

    @Test
    fun `dedupe against existing records and within file`() {
        val existing = listOf(
            ExpenseRecord(1, 12_000, LocalDate.of(2026, 12, 1), "Food", "Lunch"),
        )
        val rows = CsvImport.parse(
            "Date,Amount,Category,Note\n" +
                "2026-12-01,120,food,Lunch\n" +       // duplicate of existing (case-insensitive)
                "2026-12-02,850,Transportation,Taxi\n" +
                "2026-12-02,850,Transportation,Taxi\n" + // duplicate within file
                "2026-12-01,120,Food,Dinner\n"          // different note, kept
        ).rows
        val plan = CsvImport.planImport(rows, existing, skipDuplicates = true)
        assertEquals(2, plan.toImport.size)
        assertEquals(2, plan.skippedDuplicates)

        val noSkip = CsvImport.planImport(rows, existing, skipDuplicates = false)
        assertEquals(4, noSkip.toImport.size)
        assertEquals(0, noSkip.skippedDuplicates)
    }

    @Test
    fun `category resolution matches case insensitive and lists new ones`() {
        val rows = CsvImport.parse(
            "Date,Amount,Category,Note\n" +
                "2026-12-01,120,food,Lunch\n" +
                "2026-12-02,500,Pets,Cat food\n" +
                "2026-12-03,600,pets,Dog food\n" +
                "2026-12-04,700,Gifts,Birthday\n"
        ).rows
        val (byKey, toCreate) = CsvImport.resolveCategories(
            rows, CategoryRules.DEFAULT_CATEGORIES,
        )
        assertEquals("Food", byKey[CsvImport.categoryKey("food")])
        assertEquals(listOf("Pets", "Gifts"), toCreate)
        assertEquals("Pets", byKey[CsvImport.categoryKey("PETS")])
    }
}
