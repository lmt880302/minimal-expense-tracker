package com.lo.minimal.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lo.minimal.data.CategoryEntity
import com.lo.minimal.data.ExpenseWithCategory
import com.lo.minimal.domain.Aggregation
import com.lo.minimal.domain.Csv
import com.lo.minimal.domain.DateRange
import com.lo.minimal.domain.ExpenseRecord
import com.lo.minimal.domain.ExportScope
import com.lo.minimal.domain.Money
import com.lo.minimal.util.CsvExport
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    expenses: List<ExpenseWithCategory>,
    records: List<ExpenseRecord>,
    categories: List<CategoryEntity>,
    currency: String,
    range: DateRange,
    onRangeChange: (DateRange) -> Unit,
    onExpenseClick: (Long) -> Unit,
) {
    val context = LocalContext.current
    var pendingCsv by remember { mutableStateOf<Pair<String, String>?>(null) }
    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val pending = pendingCsv
        if (uri != null && pending != null) {
            val ok = CsvExport.writeToUri(context, uri, pending.second)
            Toast.makeText(context, if (ok) "CSV exported." else "Export failed.",
                Toast.LENGTH_SHORT).show()
            if (ok) CsvExport.share(context, pending.first, pending.second)
        }
        pendingCsv = null
    }
    var mode by remember { mutableStateOf(PeriodMode.MONTHLY) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var year by remember { mutableIntStateOf(LocalDate.now().year) }
    var query by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    var expandedMonths by remember { mutableStateOf(setOf<Int>()) }

    fun matches(e: ExpenseWithCategory): Boolean {
        val date = LocalDate.ofEpochDay(e.dateEpochDay)
        val inPeriod = when (mode) {
            PeriodMode.MONTHLY -> YearMonth.from(date) == month
            PeriodMode.YEARLY -> date.year == year
            PeriodMode.RANGE -> range.contains(date)
        }
        val inCategory = categoryFilter == null || e.categoryName == categoryFilter
        val inQuery = query.isBlank() || e.note.contains(query, ignoreCase = true) ||
            e.categoryName.contains(query, ignoreCase = true)
        return inPeriod && inCategory && inQuery
    }
    val filtered = expenses.filter { matches(it) }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("History", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(20.dp))
        PeriodToggle(mode, { mode = it }, includeRange = true)
        Spacer(Modifier.height(16.dp))
        if (mode == PeriodMode.MONTHLY) {
            PeriodHeader(month.format(MonthTitleFormatter), month == YearMonth.now(), "Current Month",
                { month = month.minusMonths(1) }, { month = month.plusMonths(1) }, { month = YearMonth.now() })
        } else if (mode == PeriodMode.RANGE) {
            RangeSelector(
                range = range,
                earliest = records.minOfOrNull { it.date },
                latest = records.maxOfOrNull { it.date },
                onRangeChange = onRangeChange,
            )
        } else {
            PeriodHeader(year.toString(), year == LocalDate.now().year, "Current Year",
                { year -= 1 }, { year += 1 }, { year = LocalDate.now().year })
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search notes") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        var menuExpanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(expanded = menuExpanded, onExpandedChange = { menuExpanded = it }) {
            OutlinedTextField(
                value = categoryFilter ?: "All Categories",
                onValueChange = {},
                readOnly = true,
                label = { Text("Category") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuExpanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(text = { Text("All Categories") },
                    onClick = { categoryFilter = null; menuExpanded = false })
                categories.forEach { category ->
                    DropdownMenuItem(text = { Text(category.name) },
                        onClick = { categoryFilter = category.name; menuExpanded = false })
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        if (mode == PeriodMode.RANGE) {
            val summary = Aggregation.rangeSummary(
                filtered.map {
                    ExpenseRecord(it.id, it.amountCents,
                        LocalDate.ofEpochDay(it.dateEpochDay), it.categoryName, it.note)
                },
                range,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatBlock("Total", Money.format(summary.totalCents, currency))
                StatBlock("Records", summary.count.toString())
                StatBlock("Daily Average", Money.format(summary.dailyAverageCents, currency))
            }
            if (summary.byCategory.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                summary.byCategory.forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item.categoryName, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${(item.shareOf(summary.totalCents) * 100).toInt()}%  " +
                                Money.format(item.totalCents, currency),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = {
                    val rangeRecords = Csv.filter(records, ExportScope.RANGE, range = range)
                    val fileName = Csv.fileName(ExportScope.RANGE, range = range)
                    pendingCsv = fileName to Csv.build(rangeRecords, currency)
                    createDocument.launch(fileName)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Export Range CSV") }
            Spacer(Modifier.height(8.dp))
        }

        if (mode == PeriodMode.MONTHLY || mode == PeriodMode.RANGE) {
            if (filtered.isEmpty()) {
                EmptyState(
                    if (mode == PeriodMode.RANGE) "No expenses in this range."
                    else "No expenses found."
                )
            } else {
                val grouped = filtered.groupBy { LocalDate.ofEpochDay(it.dateEpochDay) }
                    .toSortedMap(compareByDescending { it })
                LazyColumn(Modifier.weight(1f)) {
                    grouped.forEach { (date, dayExpenses) ->
                        item(key = "day-$date") {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(friendlyDay(date), style = MaterialTheme.typography.titleMedium)
                                Text(Money.format(dayExpenses.sumOf { it.amountCents }, currency),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        items(dayExpenses, key = { it.id }) { expense ->
                            Column(Modifier.clickable { onExpenseClick(expense.id) }) {
                                ExpenseRow(expense, currency) { onExpenseClick(expense.id) }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(96.dp)) }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f)) {
                (1..12).forEach { monthNumber ->
                    val monthExpenses = filtered.filter {
                        LocalDate.ofEpochDay(it.dateEpochDay).monthValue == monthNumber
                    }
                    item(key = "month-$monthNumber") {
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    expandedMonths = if (monthNumber in expandedMonths)
                                        expandedMonths - monthNumber else expandedMonths + monthNumber
                                }
                                .padding(vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                java.time.Month.of(monthNumber).getDisplayName(TextStyle.FULL, Locale.US),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(Money.format(monthExpenses.sumOf { it.amountCents }, currency),
                                    style = MaterialTheme.typography.bodyLarge)
                                Icon(
                                    if (monthNumber in expandedMonths) Icons.Outlined.ExpandLess
                                    else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                )
                            }
                        }
                    }
                    if (monthNumber in expandedMonths) {
                        if (monthExpenses.isEmpty()) {
                            item(key = "empty-$monthNumber") {
                                Text("No expenses.", style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 12.dp))
                            }
                        }
                        items(monthExpenses, key = { it.id }) { expense ->
                            Column(Modifier.clickable { onExpenseClick(expense.id) }) {
                                ExpenseRow(expense, currency) { onExpenseClick(expense.id) }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(96.dp)) }
            }
        }
    }
}
