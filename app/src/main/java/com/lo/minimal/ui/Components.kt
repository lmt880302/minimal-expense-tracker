package com.lo.minimal.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lo.minimal.data.ExpenseWithCategory
import com.lo.minimal.domain.DateRange
import com.lo.minimal.domain.Money
import com.lo.minimal.domain.RangePreset
import com.lo.minimal.domain.RangePresets
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

fun categoryIcon(iconKey: String): ImageVector = when (iconKey) {
    "Bills" -> Icons.Outlined.ReceiptLong
    "Clothing" -> Icons.Outlined.Checkroom
    "Entertainment" -> Icons.Outlined.Movie
    "Family" -> Icons.Outlined.FamilyRestroom
    "Food" -> Icons.Outlined.Restaurant
    "Healthcare" -> Icons.Outlined.HealthAndSafety
    "Personal Care" -> Icons.Outlined.Spa
    "Transportation" -> Icons.Outlined.DirectionsBus
    "Travel" -> Icons.Outlined.Flight
    "Miscellaneous" -> Icons.Outlined.Category
    else -> Icons.Outlined.Category
}

enum class PeriodMode { MONTHLY, YEARLY, RANGE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodToggle(
    mode: PeriodMode,
    onChange: (PeriodMode) -> Unit,
    modifier: Modifier = Modifier,
    includeRange: Boolean = false,
) {
    val entries = if (includeRange) PeriodMode.entries
        else listOf(PeriodMode.MONTHLY, PeriodMode.YEARLY)
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        entries.forEachIndexed { index, entry ->
            SegmentedButton(
                selected = mode == entry,
                onClick = { onChange(entry) },
                shape = SegmentedButtonDefaults.itemShape(index, entries.size),
            ) {
                Text(when (entry) {
                    PeriodMode.MONTHLY -> "Monthly"
                    PeriodMode.YEARLY -> "Yearly"
                    PeriodMode.RANGE -> "Range"
                })
            }
        }
    }
}

/**
 * Custom date-range picker: quick presets plus start/end date pickers.
 * Invalid ranges (start after end) are rejected with a message and the
 * previous valid range stays in effect. [earliest]/[latest] bound "All time".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RangeSelector(
    range: DateRange,
    earliest: LocalDate?,
    latest: LocalDate?,
    onRangeChange: (DateRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedPreset by remember { mutableStateOf<RangePreset?>(null) }
    var pickingStart by remember { mutableStateOf<Boolean?>(null) } // true=start, false=end
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RangePreset.entries.forEach { preset ->
                FilterChip(
                    selected = selectedPreset == preset,
                    onClick = {
                        selectedPreset = preset
                        error = null
                        onRangeChange(RangePresets.range(preset, LocalDate.now(), earliest, latest))
                    },
                    label = { Text(preset.label) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { pickingStart = true }, modifier = Modifier.weight(1f)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Start", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(range.start.format(FullDateFormatter), style = MaterialTheme.typography.bodyLarge)
                }
            }
            OutlinedButton(onClick = { pickingStart = false }, modifier = Modifier.weight(1f)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("End", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(range.end.format(FullDateFormatter), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Text(
            "${range.days} day(s) selected",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        error?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
        }
    }

    pickingStart?.let { isStart ->
        val initial = if (isStart) range.start else range.end
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { pickingStart = null },
            confirmButton = {
                TextButton(onClick = {
                    val picked = state.selectedDateMillis?.let { millis ->
                        Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                    }
                    if (picked != null) {
                        val candidate = if (isStart) DateRange.of(picked, range.end)
                            else DateRange.of(range.start, picked)
                        if (candidate == null) {
                            error = "Start date must not be after end date."
                        } else {
                            error = null
                            selectedPreset = null
                            onRangeChange(candidate)
                        }
                    }
                    pickingStart = null
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = null }) { Text("Cancel") }
            },
        ) { DatePicker(state = state) }
    }
}

@Composable
fun StatBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun ExpenseRow(expense: ExpenseWithCategory, currency: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(categoryIcon(expense.iconKey), contentDescription = expense.categoryName,
            modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(expense.categoryName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (expense.note.isNotBlank()) {
                Text(expense.note, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        Text(Money.format(expense.amountCents, currency), style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun EmptyState(message: String) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

val MonthTitleFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")
val DayTitleFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")
val FullDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

fun friendlyDay(date: LocalDate): String = when (date) {
    LocalDate.now() -> "Today"
    LocalDate.now().minusDays(1) -> "Yesterday"
    else -> date.format(DayTitleFormatter)
}
