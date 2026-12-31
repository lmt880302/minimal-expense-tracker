package com.lo.minimal.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Expense joined with its category name, newest first. */
data class ExpenseWithCategory(
    val id: Long,
    val amountCents: Long,
    val dateEpochDay: Long,
    val categoryId: Long,
    val categoryName: String,
    val iconKey: String,
    val note: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface ExpenseDao {
    @Query(
        """
        SELECT e.id, e.amountCents, e.dateEpochDay, e.categoryId,
               c.name AS categoryName, c.iconKey, e.note, e.createdAt, e.updatedAt
        FROM expenses e JOIN categories c ON c.id = e.categoryId
        ORDER BY e.dateEpochDay DESC, e.id DESC
        """
    )
    fun observeAll(): Flow<List<ExpenseWithCategory>>

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getById(id: Long): ExpenseEntity?

    @Insert suspend fun insert(expense: ExpenseEntity): Long
    @Update suspend fun update(expense: ExpenseEntity)
    @Delete suspend fun delete(expense: ExpenseEntity)

    @Query("SELECT COUNT(*) FROM expenses WHERE categoryId = :categoryId")
    suspend fun countForCategory(categoryId: Long): Int

    @Query("SELECT COUNT(*) FROM expenses")
    fun observeCount(): Flow<Int>

    @Query("DELETE FROM expenses")
    suspend fun deleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Query("SELECT * FROM categories")
    suspend fun getAll(): List<CategoryEntity>

    @Insert suspend fun insert(category: CategoryEntity): Long
    @Insert suspend fun insertAll(categories: List<CategoryEntity>)
    @Update suspend fun update(category: CategoryEntity)
    @Delete suspend fun delete(category: CategoryEntity)
}
