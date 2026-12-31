package com.lo.minimal.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lo.minimal.domain.CategoryRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [ExpenseEntity::class, CategoryEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class MinimalDatabase : RoomDatabase() {
    abstract fun expenseDao(): ExpenseDao
    abstract fun categoryDao(): CategoryDao

    companion object {
        @Volatile private var instance: MinimalDatabase? = null

        /**
         * Example migration for future schema changes. User data must never be
         * wiped on upgrade, so destructive fallback is intentionally NOT used.
         * When bumping the version, add a real Migration here and register it.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Example only: db.execSQL("ALTER TABLE expenses ADD COLUMN ...")
            }
        }

        fun get(context: Context): MinimalDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                MinimalDatabase::class.java,
                "minimal.db",
            ).addCallback(seedCallback).build().also { instance = it }
        }

        private val seedCallback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                // Seed the 10 default categories exactly once, on first creation.
                CoroutineScope(Dispatchers.IO).launch {
                    instance?.let { database ->
                        if (database.categoryDao().count() == 0) {
                            database.categoryDao().insertAll(
                                CategoryRules.DEFAULT_CATEGORIES.mapIndexed { index, name ->
                                    CategoryEntity(
                                        name = name,
                                        iconKey = name,
                                        isDefault = true,
                                        sortOrder = index,
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
