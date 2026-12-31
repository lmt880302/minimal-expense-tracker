package com.lo.minimal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lo.minimal.data.ExpenseWithCategory
import com.lo.minimal.domain.Money
import java.time.LocalDate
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

enum class PeriodMode { MONTHLY, YEARLY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodToggle(mode: PeriodMode, onChange: (PeriodMode) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        PeriodMode.entries.forEachIndexed { index, entry ->
            SegmentedButton(
                selected = mode == entry,
                onClick = { onChange(entry) },
                shape = SegmentedButtonDefaults.itemShape(index, PeriodMode.entries.size),
            ) {
                Text(if (entry == PeriodMode.MONTHLY) "Monthly" else "Yearly")
            }
        }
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
