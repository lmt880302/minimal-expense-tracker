package com.lo.minimal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.lo.minimal.domain.Aggregation
import com.lo.minimal.domain.CategoryTotal
import com.lo.minimal.domain.DateRange
import com.lo.minimal.domain.ExpenseRecord
import com.lo.minimal.domain.Money
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max

@Composable
fun StatisticsScreen(
    records: List<ExpenseRecord>,
    currency: String,
    range: DateRange,
    onRangeChange: (DateRange) -> Unit,
) {
    var mode by remember { mutableStateOf(PeriodMode.MONTHLY) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var year by remember { mutableIntStateOf(LocalDate.now().year) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Text("Statistics", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(20.dp))
        PeriodToggle(mode, { mode = it }, includeRange = true)
        Spacer(Modifier.height(16.dp))

        if (mode == PeriodMode.MONTHLY) {
            val summary = Aggregation.summarize(Aggregation.inMonth(records, month))
            PeriodHeader(month.format(MonthTitleFormatter), month == YearMonth.now(), "Current Month",
                { month = month.minusMonths(1) }, { month = month.plusMonths(1) }, { month = YearMonth.now() })
            Spacer(Modifier.height(12.dp))
            Text(Money.format(summary.totalCents, currency), style = MaterialTheme.typography.displayLarge)
            Text("Total spending", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            if (summary.byCategory.isEmpty()) EmptyState("No expenses this month.")
            else {
                DonutChart(summary.byCategory, summary.totalCents)
                Spacer(Modifier.height(28.dp))
                CategoryBars(summary.byCategory, summary.totalCents, currency)
            }
        } else if (mode == PeriodMode.RANGE) {
            val summary = Aggregation.rangeSummary(records, range)
            RangeSelector(
                range = range,
                earliest = records.minOfOrNull { it.date },
                latest = records.maxOfOrNull { it.date },
                onRangeChange = onRangeChange,
            )
            Spacer(Modifier.height(20.dp))
            Text(Money.format(summary.totalCents, currency), style = MaterialTheme.typography.displayLarge)
            Text("Total spending", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatBlock("Records", summary.count.toString())
                StatBlock("Days", summary.range.days.toString())
                StatBlock("Daily Average", Money.format(summary.dailyAverageCents, currency))
            }
            Spacer(Modifier.height(28.dp))
            if (summary.byCategory.isEmpty()) EmptyState("No expenses in this range.")
            else {
                DonutChart(summary.byCategory, summary.totalCents)
                Spacer(Modifier.height(28.dp))
                CategoryBars(summary.byCategory, summary.totalCents, currency)
            }
        } else {
            val summary = Aggregation.summarize(Aggregation.inYear(records, year))
            val monthlyTotals = Aggregation.monthlyTotals(records, year)
            PeriodHeader(year.toString(), year == LocalDate.now().year, "Current Year",
                { year -= 1 }, { year += 1 }, { year = LocalDate.now().year })
            Spacer(Modifier.height(12.dp))
            Text(Money.format(summary.totalCents, currency), style = MaterialTheme.typography.displayLarge)
            Text("Total spending", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            Text("Monthly Spending", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            MonthBarChart(monthlyTotals) { monthNumber ->
                month = YearMonth.of(year, monthNumber)
                mode = PeriodMode.MONTHLY
            }
            Spacer(Modifier.height(8.dp))
            monthlyTotals.forEachIndexed { index, total ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        month = YearMonth.of(year, index + 1)
                        mode = PeriodMode.MONTHLY
                    }.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(java.time.Month.of(index + 1).getDisplayName(TextStyle.FULL, Locale.US),
                        style = MaterialTheme.typography.bodyLarge)
                    Text(Money.format(total, currency), style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(28.dp))
            Text("Categories", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))
            if (summary.byCategory.isEmpty()) EmptyState("No expenses this year.")
            else {
                DonutChart(summary.byCategory, summary.totalCents)
                Spacer(Modifier.height(28.dp))
                CategoryBars(summary.byCategory, summary.totalCents, currency)
            }
        }
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun DonutChart(items: List<CategoryTotal>, totalCents: Long) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(200.dp)) {
            val stroke = 26.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(trackColor, -90f, 360f, false, Offset(inset, inset), arcSize,
                style = Stroke(stroke, cap = StrokeCap.Butt))
            var start = -90f
            items.forEachIndexed { index, item ->
                val sweep = (item.shareOf(totalCents) * 360.0).toFloat()
                if (sweep > 0f) {
                    drawArc(ChartColors[index % ChartColors.size], start, sweep, false,
                        Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
                }
                start += sweep
            }
        }
    }
}

@Composable
private fun CategoryBars(items: List<CategoryTotal>, totalCents: Long, currency: String) {
    items.forEachIndexed { index, item ->
        val share = item.shareOf(totalCents)
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(10.dp).background(ChartColors[index % ChartColors.size], CircleShape))
                Text(item.categoryName, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Money.format(item.totalCents, currency), style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(
                    Modifier.fillMaxWidth(share.toFloat().coerceIn(0f, 1f)).height(4.dp)
                        .background(ChartColors[index % ChartColors.size])
                )
            }
        }
    }
}

@Composable
private fun MonthBarChart(monthlyTotals: List<Long>, onMonthClick: (Int) -> Unit) {
    val maxValue = max(1L, monthlyTotals.maxOrNull() ?: 0L)
    val barColor = MaterialTheme.colorScheme.primary
    val zeroColor = MaterialTheme.colorScheme.surfaceVariant
    Row(
        Modifier.fillMaxWidth().height(160.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        monthlyTotals.forEachIndexed { index, total ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f).clickable { onMonthClick(index + 1) },
            ) {
                val fraction = total.toFloat() / maxValue.toFloat()
                Box(
                    Modifier.size(width = 14.dp, height = max(2, (120 * fraction).toInt()).dp)
                        .background(if (total == 0L) zeroColor else barColor)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    java.time.Month.of(index + 1).getDisplayName(TextStyle.NARROW, Locale.US),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
