package com.lo.minimal

import com.lo.minimal.domain.BackupCategory
import com.lo.minimal.domain.BackupData
import com.lo.minimal.domain.BackupExpense
import com.lo.minimal.domain.BackupJson
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class BackupTest {

    @Test fun roundTrip() {
        val data = BackupData(
            exportedAt = 1_700_000_000_000,
            currencyCode = "TWD",
            appearance = "DARK",
            categories = listOf(
                BackupCategory("Food", "Food", true, 4),
                BackupCategory("Pets \"special\", care", "Custom", false, 100),
            ),
            expenses = listOf(
                BackupExpense(12_000, LocalDate.of(2026, 12, 1), "Food", "Lunch, with \"friends\"\nsecond line", 1, 2),
                BackupExpense(99, LocalDate.of(2026, 12, 2), "Pets \"special\", care", "", 3, 4),
            ),
        )
        val parsed = BackupJson.parse(BackupJson.serialize(data))
        assertEquals(data, parsed)
    }

    @Test fun parseEmptyBackup() {
        val json = """{"version":1,"exportedAt":0,"currency":"USD","appearance":"SYSTEM","categories":[],"expenses":[]}"""
        val parsed = BackupJson.parse(json)
        assertEquals("USD", parsed.currencyCode)
        assertEquals(0, parsed.expenses.size)
    }

    @Test(expected = Exception::class)
    fun parseInvalidThrows() {
        BackupJson.parse("not json")
    }
}
