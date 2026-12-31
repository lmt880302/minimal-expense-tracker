package com.lo.minimal.data

import com.lo.minimal.domain.BackupCategory
import com.lo.minimal.domain.BackupData
import com.lo.minimal.domain.BackupExpense
import androidx.room.withTransaction
import com.lo.minimal.domain.CategoryRules
import com.lo.minimal.domain.CsvImport
import com.lo.minimal.domain.ExpenseRecord
import com.lo.minimal.domain.ImportReport
import com.lo.minimal.domain.ImportRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

class ExpenseRepository(private val db: MinimalDatabase) {
    private val expenseDao = db.expenseDao()
    private val categoryDao = db.categoryDao()

    val expenses: Flow<List<ExpenseWithCategory>> = expenseDao.observeAll()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val recordCount: Flow<Int> = expenseDao.observeCount()

    /** Records for aggregation / CSV, with category names resolved. */
    val records: Flow<List<ExpenseRecord>> = expenses.map { list ->
        list.map {
            ExpenseRecord(
                id = it.id,
                amountCents = it.amountCents,
                date = LocalDate.ofEpochDay(it.dateEpochDay),
                categoryName = it.categoryName,
                note = it.note,
            )
        }
    }

    suspend fun addExpense(amountCents: Long, date: LocalDate, categoryId: Long, note: String): Long =
        expenseDao.insert(
            ExpenseEntity(
                amountCents = amountCents,
                dateEpochDay = date.toEpochDay(),
                categoryId = categoryId,
                note = note.trim(),
            )
        )

    suspend fun updateExpense(id: Long, amountCents: Long, date: LocalDate, categoryId: Long, note: String) {
        val existing = expenseDao.getById(id) ?: return
        expenseDao.update(
            existing.copy(
                amountCents = amountCents,
                dateEpochDay = date.toEpochDay(),
                categoryId = categoryId,
                note = note.trim(),
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteExpense(id: Long) {
        expenseDao.getById(id)?.let { expenseDao.delete(it) }
    }

    suspend fun addCategory(name: String): Long =
        categoryDao.insert(CategoryEntity(name = name.trim(), iconKey = "Custom", sortOrder = 100))

    suspend fun renameCategory(category: CategoryEntity, newName: String) {
        categoryDao.update(category.copy(name = newName.trim()))
    }

    /** Snapshot for Google Drive backup. */
    suspend fun buildBackup(currencyCode: String, appearance: String): BackupData {
        val categories = categoryDao.getAll()
        val nameById = categories.associate { it.id to it.name }
        val expenses = expenseDao.observeAll().first()
        return BackupData(
            exportedAt = System.currentTimeMillis(),
            currencyCode = currencyCode,
            appearance = appearance,
            categories = categories.map {
                BackupCategory(it.name, it.iconKey, it.isDefault, it.sortOrder)
            },
            expenses = expenses.map {
                BackupExpense(
                    amountCents = it.amountCents,
                    date = LocalDate.ofEpochDay(it.dateEpochDay),
                    categoryName = nameById[it.categoryId] ?: it.categoryName,
                    note = it.note,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt,
                )
            },
        )
    }

    /**
     * Restore a Drive backup. [replace] clears existing expenses first;
     * otherwise records are merged and exact duplicates are skipped.
     * Returns the number of expenses imported.
     */
    suspend fun restoreBackup(data: BackupData, replace: Boolean): Int {
        val existingCategories = categoryDao.getAll().toMutableList()
        val idByName = existingCategories.associate { it.name to it.id }.toMutableMap()
        for (backupCategory in data.categories) {
            if (backupCategory.name !in idByName) {
                val id = categoryDao.insert(
                    CategoryEntity(
                        name = backupCategory.name,
                        iconKey = backupCategory.iconKey,
                        isDefault = backupCategory.isDefault,
                        sortOrder = backupCategory.sortOrder,
                    )
                )
                idByName[backupCategory.name] = id
            }
        }
        if (replace) expenseDao.deleteAll()
        val existingKeys = if (replace) mutableSetOf() else {
            expenseDao.observeAll().first().map { Triple(it.amountCents, it.dateEpochDay, it.categoryName to it.note) }.toMutableSet()
        }
        var imported = 0
        for (expense in data.expenses) {
            val categoryId = idByName[expense.categoryName] ?: categoryDao.insert(
                CategoryEntity(name = expense.categoryName, iconKey = "Custom", sortOrder = 100)
            ).also { idByName[expense.categoryName] = it }
            val key = Triple(expense.amountCents, expense.date.toEpochDay(), expense.categoryName to expense.note)
            if (!replace && key in existingKeys) continue
            expenseDao.insert(
                ExpenseEntity(
                    amountCents = expense.amountCents,
                    dateEpochDay = expense.date.toEpochDay(),
                    categoryId = categoryId,
                    note = expense.note,
                    createdAt = if (expense.createdAt > 0) expense.createdAt else System.currentTimeMillis(),
                    updatedAt = if (expense.updatedAt > 0) expense.updatedAt else System.currentTimeMillis(),
                )
            )
            existingKeys.add(key)
            imported++
        }
        return imported
    }

    /**
     * Import parsed CSV rows in one transaction. Unknown categories are
     * auto-created as custom categories; existing categories are matched
     * case-insensitively. When [skipDuplicates] is on, rows matching an
     * existing record (or an earlier row in the file) on date, amount,
     * category and note are skipped.
     */
    suspend fun importCsv(rows: List<ImportRow>, skipDuplicates: Boolean): ImportReport =
        db.withTransaction {
            val existingCategories = categoryDao.getAll()
            val (_, toCreate) = CsvImport.resolveCategories(
                rows, existingCategories.map { it.name },
            )
            val idByKey = existingCategories
                .associate { CsvImport.categoryKey(it.name) to it.id }
                .toMutableMap()
            for (name in toCreate) {
                idByKey[CsvImport.categoryKey(name)] = categoryDao.insert(
                    CategoryEntity(name = name, iconKey = "Custom", sortOrder = 100)
                )
            }
            val existingRecords = expenseDao.observeAll().first().map {
                ExpenseRecord(
                    id = it.id,
                    amountCents = it.amountCents,
                    date = LocalDate.ofEpochDay(it.dateEpochDay),
                    categoryName = it.categoryName,
                    note = it.note,
                )
            }
            val plan = CsvImport.planImport(rows, existingRecords, skipDuplicates)
            val now = System.currentTimeMillis()
            for (row in plan.toImport) {
                val categoryId = idByKey.getValue(CsvImport.categoryKey(row.categoryName))
                expenseDao.insert(
                    ExpenseEntity(
                        amountCents = row.amountCents,
                        dateEpochDay = row.date.toEpochDay(),
                        categoryId = categoryId,
                        note = row.note.trim(),
                        createdAt = now,
                        updatedAt = now,
                    )
                )
            }
            ImportReport(
                imported = plan.toImport.size,
                skippedDuplicates = plan.skippedDuplicates,
                createdCategories = toCreate,
            )
        }

    /** Returns an error message when deletion is blocked, null on success. */
    suspend fun deleteCategory(category: CategoryEntity): String? {
        val count = expenseDao.countForCategory(category.id)
        CategoryRules.deleteBlockReason(category.isDefault, count)?.let { return it }
        categoryDao.delete(category)
        return null
    }
}
