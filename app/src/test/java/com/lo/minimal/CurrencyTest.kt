package com.lo.minimal

import com.lo.minimal.domain.Csv
import com.lo.minimal.domain.CsvImport
import com.lo.minimal.domain.ExpenseRecord
import com.lo.minimal.domain.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CurrencyTest {

    @Test fun fractionDigitsPerCurrency() {
        assertEquals(0, Money.fractionDigits("TWD"))
        assertEquals(0, Money.fractionDigits("JPY"))
        assertEquals(0, Money.fractionDigits("KRW"))
        assertEquals(2, Money.fractionDigits("USD"))
        assertEquals(2, Money.fractionDigits("EUR"))
        assertEquals(2, Money.fractionDigits("HKD"))
    }

    @Test fun twdDisplayHasNoDecimalsAndRoundsHalfUp() {
        val formatted = Money.format(120_050, "TWD") // 1200.50 stored
        assertTrue(formatted.contains("1,201"))
        assertFalse(formatted.contains("."))
        assertTrue(Money.format(120_049, "TWD").contains("1,200"))
        assertFalse(Money.format(99_900, "JPY").contains("."))
        assertFalse(Money.format(99_900, "KRW").contains("."))
    }

    @Test fun usdEurDisplayKeepsTwoDecimals() {
        assertTrue(Money.format(120_050, "USD").contains("1,200.50"))
        assertTrue(Money.format(120_000, "EUR").contains("1,200.00"))
        assertTrue(Money.format(99, "HKD").contains("0.99"))
    }

    @Test fun parseRoundsForZeroDecimalCurrencies() {
        assertEquals(12_000L, Money.parseToCents("120", "TWD"))
        assertEquals(12_100L, Money.parseToCents("120.5", "TWD")) // half-up
        assertEquals(12_000L, Money.parseToCents("120.49", "TWD"))
        assertNull(Money.parseToCents("0.4", "TWD")) // rounds to zero
        assertEquals(12_050L, Money.parseToCents("120.5", "USD"))
        assertEquals(12_051L, Money.parseToCents("120.505", "EUR"))
    }

    @Test fun inputTextPerCurrency() {
        assertEquals("1201", Money.centsToInput(120_050, "TWD"))
        assertEquals("1200.5", Money.centsToInput(120_050, "USD"))
        assertEquals("1200", Money.centsToInput(120_000, "EUR"))
    }

    @Test fun csvExportAmountPerCurrency() {
        val records = listOf(
            ExpenseRecord(1, 120_050, LocalDate.parse("2026-12-01"), "Food", "Lunch"),
            ExpenseRecord(2, 99, LocalDate.parse("2026-12-02"), "Food", "Snack"),
        )
        val twd = Csv.build(records, "TWD")
        assertTrue(twd.contains("2026-12-01,1201,Food,Lunch"))
        assertTrue(twd.contains("2026-12-02,1,Food,Snack"))
        val usd = Csv.build(records, "USD")
        assertTrue(usd.contains("2026-12-01,1200.50,Food,Lunch"))
        assertTrue(usd.contains("2026-12-02,0.99,Food,Snack"))
        // No currency: exact stored value, as before.
        assertTrue(Csv.build(records).contains("2026-12-01,1200.5,Food,Lunch"))
    }

    @Test fun csvImportStillAcceptsDecimals() {
        val result = CsvImport.parse(
            "Date,Amount,Category,Note\n2026-12-01,120.50,Food,Lunch\n"
        )
        assertEquals(1, result.rows.size)
        assertEquals(12_050L, result.rows[0].amountCents) // stored precisely
        // Displayed rounded under TWD.
        assertTrue(Money.format(result.rows[0].amountCents, "TWD").contains("121"))
    }
}
