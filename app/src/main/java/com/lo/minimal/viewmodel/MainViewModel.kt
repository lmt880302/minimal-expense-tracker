package com.lo.minimal.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lo.minimal.data.AppSettings
import com.lo.minimal.data.Appearance
import com.lo.minimal.data.CategoryEntity
import com.lo.minimal.data.ExpenseRepository
import com.lo.minimal.data.ExpenseWithCategory
import com.lo.minimal.data.MinimalDatabase
import com.lo.minimal.data.SettingsStore
import com.lo.minimal.domain.ExpenseRecord
import com.lo.minimal.domain.ImportReport
import com.lo.minimal.domain.ImportRow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ExpenseRepository(MinimalDatabase.get(application))
    private val settingsStore = SettingsStore(application)

    val expenses: StateFlow<List<ExpenseWithCategory>> =
        repository.expenses.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val records: StateFlow<List<ExpenseRecord>> =
        repository.records.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val categories: StateFlow<List<CategoryEntity>> =
        repository.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val recordCount: StateFlow<Int> =
        repository.recordCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val settings: StateFlow<AppSettings> = settingsStore.settings

    fun addExpense(amountCents: Long, date: LocalDate, categoryId: Long, note: String) {
        viewModelScope.launch { repository.addExpense(amountCents, date, categoryId, note) }
    }

    fun updateExpense(id: Long, amountCents: Long, date: LocalDate, categoryId: Long, note: String) {
        viewModelScope.launch { repository.updateExpense(id, amountCents, date, categoryId, note) }
    }

    fun deleteExpense(id: Long) {
        viewModelScope.launch { repository.deleteExpense(id) }
    }

    fun addCategory(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.addCategory(name) }
    }

    fun renameCategory(category: CategoryEntity, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch { repository.renameCategory(category, newName) }
    }

    /** [onResult] receives an error message, or null when deleted. */
    fun deleteCategory(category: CategoryEntity, onResult: (String?) -> Unit) {
        viewModelScope.launch { onResult(repository.deleteCategory(category)) }
    }

    suspend fun buildBackupJson(): String {
        val current = settings.value
        val data = repository.buildBackup(current.currencyCode, current.appearance.name)
        return com.lo.minimal.domain.BackupJson.serialize(data)
    }

    suspend fun restoreBackupJson(json: String, replace: Boolean): Int {
        val data = com.lo.minimal.domain.BackupJson.parse(json)
        val imported = repository.restoreBackup(data, replace)
        settingsStore.setCurrency(data.currencyCode)
        runCatching { settingsStore.setAppearance(Appearance.valueOf(data.appearance)) }
        return imported
    }

    suspend fun importCsv(rows: List<ImportRow>, skipDuplicates: Boolean): ImportReport =
        repository.importCsv(rows, skipDuplicates)

    fun setRange(range: com.lo.minimal.domain.DateRange) =
        settingsStore.setRange(range.start.toEpochDay(), range.end.toEpochDay())

    fun setCurrency(code: String) = settingsStore.setCurrency(code)
    fun setAppearance(appearance: Appearance) = settingsStore.setAppearance(appearance)
}
