package com.lo.minimal.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lo.minimal.data.ExpenseWithCategory
import com.lo.minimal.domain.Aggregation
import com.lo.minimal.domain.ExpenseRecord
import com.lo.minimal.domain.Money
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun OverviewScreen(
    records: List<ExpenseRecord>,
    expenses: List<ExpenseWithCategory>,
    currency: String,
    onExpenseClick: (Long) -> Unit,
) {
    var mode by remember { mutableStateOf(PeriodMode.MONTHLY) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var year by remember { mutableIntStateOf(LocalDate.now().year) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Text("Overview", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(20.dp))
        PeriodToggle(mode, { mode = it })
        Spacer(Modifier.height(28.dp))

        if (mode == PeriodMode.MONTHLY) {
            val monthRecords = Aggregation.inMonth(records, month)
            val summary = Aggregation.summarize(monthRecords)
            val todayTotal = records.filter { it.date == LocalDate.now() }.sumOf { it.amountCents }
            val recent = expenses.filter { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) == month }.take(5)

            PeriodHeader(
                title = month.format(MonthTitleFormatter),
                isCurrent = month == YearMonth.now(),
                currentLabel = "Current Month",
                onPrev = { month = month.minusMonths(1) },
                onNext = { month = month.plusMonths(1) },
                onCurrent = { month = YearMonth.now() },
            )
            Spacer(Modifier.height(12.dp))
            Text(Money.format(summary.totalCents, currency), style = MaterialTheme.typography.displayLarge)
            Text("Total spending", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatBlock("Records", summary.count.toString())
                StatBlock("Today", Money.format(todayTotal, currency))
                StatBlock("Daily Average", Money.format(Aggregation.dailyAverageCents(summary.totalCents, month), currency))
            }
            Spacer(Modifier.height(32.dp))
            CategorySummary(summary.byCategory.map { it.categoryName to it.totalCents }, currency)
            Spacer(Modifier.height(32.dp))
            Text("Recent", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            if (recent.isEmpty()) EmptyState("No expenses this month.")
            recent.forEach { expense ->
                Column(Modifier.clickable { onExpenseClick(expense.id) }) {
                    ExpenseRow(expense, currency) { onExpenseClick(expense.id) }
                }
            }
        } else {
            val yearRecords = Aggregation.inYear(records, year)
            val summary = Aggregation.summarize(yearRecords)
            val monthlyTotals = Aggregation.monthlyTotals(records, year)
            val highest = Aggregation.highestMonth(records, year)

            PeriodHeader(
                title = year.toString(),
                isCurrent = year == LocalDate.now().year,
                currentLabel = "Current Year",
                onPrev = { year -= 1 },
                onNext = { year += 1 },
                onCurrent = { year = LocalDate.now().year },
            )
            Spacer(Modifier.height(12.dp))
            Text(Money.format(summary.totalCents, currency), style = MaterialTheme.typography.displayLarge)
            Text("Total spending", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatBlock("Records", summary.count.toString())
                StatBlock("Monthly Average", Money.format(Aggregation.monthlyAverageCents(summary.totalCents), currency))
                StatBlock(
                    "Highest Month",
                    highest?.let { java.time.Month.of(it).getDisplayName(TextStyle.SHORT, Locale.US) } ?: "—",
                )
            }
            Spacer(Modifier.height(32.dp))
            CategorySummary(summary.byCategory.map { it.categoryName to it.totalCents }, currency)
            Spacer(Modifier.height(32.dp))
            Text("Monthly Overview", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            monthlyTotals.forEachIndexed { index, total ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(java.time.Month.of(index + 1).getDisplayName(TextStyle.FULL, Locale.US),
                        style = MaterialTheme.typography.bodyLarge)
                    Text(Money.format(total, currency), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
fun PeriodHeader(
    title: String,
    isCurrent: Boolean,
    currentLabel: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCurrent: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrev) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous")
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (!isCurrent) TextButton(onClick = onCurrent) { Text(currentLabel) }
        IconButton(onClick = onNext) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next")
        }
    }
}

@Composable
fun CategorySummary(items: List<Pair<String, Long>>, currency: String) {
    Text("Categories", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    if (items.isEmpty()) {
        Text("No spending yet.", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    items.forEach { (name, total) ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(Money.format(total, currency), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
