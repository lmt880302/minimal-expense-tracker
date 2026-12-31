package com.lo.minimal

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lo.minimal.data.CategoryEntity
import com.lo.minimal.data.ExpenseEntity
import com.lo.minimal.data.MinimalDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Instrumented Room test: add / edit / delete and persistence of joined data. */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private lateinit var db: MinimalDatabase

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MinimalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After fun tearDown() = db.close()

    @Test fun expenseCrud() = runBlocking {
        val categoryId = db.categoryDao().insert(
            CategoryEntity(name = "Food", iconKey = "Food", isDefault = true, sortOrder = 4)
        )
        val id = db.expenseDao().insert(
            ExpenseEntity(
                amountCents = 12_000,
                dateEpochDay = LocalDate.of(2026, 12, 1).toEpochDay(),
                categoryId = categoryId,
                note = "Lunch",
            )
        )
        var all = db.expenseDao().observeAll().first()
        assertEquals(1, all.size)
        assertEquals("Food", all[0].categoryName)
        assertEquals(12_000L, all[0].amountCents)

        val stored = db.expenseDao().getById(id)!!
        db.expenseDao().update(stored.copy(amountCents = 15_000, note = "Dinner"))
        all = db.expenseDao().observeAll().first()
        assertEquals(15_000L, all[0].amountCents)
        assertEquals("Dinner", all[0].note)

        db.expenseDao().delete(db.expenseDao().getById(id)!!)
        assertEquals(0, db.expenseDao().observeAll().first().size)
    }
}
