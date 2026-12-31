package com.lo.minimal.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lo.minimal.data.Appearance
import com.lo.minimal.data.CategoryEntity
import com.lo.minimal.data.SettingsStore
import com.lo.minimal.domain.Csv
import com.lo.minimal.domain.DateRange
import com.lo.minimal.domain.CsvImport
import com.lo.minimal.domain.CsvParseResult
import com.lo.minimal.domain.ExpenseRecord
import com.lo.minimal.domain.ExportScope
import com.lo.minimal.domain.ImportReport
import com.lo.minimal.domain.ImportRow
import com.lo.minimal.domain.Money
import com.lo.minimal.util.CsvExport
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    records: List<ExpenseRecord>,
    recordCount: Int,
    categories: List<CategoryEntity>,
    currency: String,
    appearance: Appearance,
    range: DateRange,
    onRangeChange: (DateRange) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onAppearanceChange: (Appearance) -> Unit,
    onRenameCategory: (CategoryEntity, String) -> Unit,
    onDeleteCategory: (CategoryEntity, (String?) -> Unit) -> Unit,
    onBuildBackupJson: suspend () -> String,
    onRestoreBackupJson: suspend (String, Boolean) -> Int,
    onImportCsv: suspend (List<ImportRow>, Boolean) -> ImportReport,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var pendingCsv by remember { mutableStateOf<Pair<String, String>?>(null) } // fileName to text
    var exportScope by remember { mutableStateOf(ExportScope.ALL) }
    var exportMonth by remember { mutableStateOf(YearMonth.now()) }
    var exportYear by remember { mutableIntStateOf(LocalDate.now().year) }
    var renameTarget by remember { mutableStateOf<CategoryEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<CategoryEntity?>(null) }

    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val pending = pendingCsv
        if (uri != null && pending != null) {
            val ok = CsvExport.writeToUri(context, uri, pending.second)
            Toast.makeText(context, if (ok) "CSV exported." else "Export failed.", Toast.LENGTH_SHORT).show()
            if (ok) CsvExport.share(context, pending.first, pending.second)
        }
        pendingCsv = null
    }

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var importPreview by remember { mutableStateOf<CsvParseResult?>(null) }
    var importBusy by remember { mutableStateOf(false) }

    val openDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importBusy = true
        scope.launch {
            try {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    }
                }
                if (text.isNullOrBlank()) {
                    Toast.makeText(context, "That file is empty.", Toast.LENGTH_SHORT).show()
                } else {
                    val result = CsvImport.parse(text)
                    if (result.totalRows == 0) {
                        Toast.makeText(context, "No expense rows found in that file.",
                            Toast.LENGTH_SHORT).show()
                    } else {
                        importPreview = result
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Could not read that file.", Toast.LENGTH_SHORT).show()
            } finally {
                importBusy = false
            }
        }
    }

    fun prepareExport(): Pair<String, String> {
        val filtered = Csv.filter(
            records, exportScope,
            month = if (exportScope == ExportScope.MONTHLY) exportMonth else null,
            year = if (exportScope == ExportScope.YEARLY) exportYear else null,
            range = if (exportScope == ExportScope.RANGE) range else null,
        )
        val fileName = Csv.fileName(
            exportScope,
            month = if (exportScope == ExportScope.MONTHLY) exportMonth else null,
            year = if (exportScope == ExportScope.YEARLY) exportYear else null,
            range = if (exportScope == ExportScope.RANGE) range else null,
        )
        return fileName to Csv.build(filtered, currency)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }

        SectionTitle("Currency")
        var currencyExpanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(expanded = currencyExpanded, onExpandedChange = { currencyExpanded = it }) {
            OutlinedTextField(
                value = "$currency  ${Money.symbol(currency)}",
                onValueChange = {},
                readOnly = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = currencyExpanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = currencyExpanded, onDismissRequest = { currencyExpanded = false }) {
                SettingsStore.CURRENCIES.forEach { code ->
                    DropdownMenuItem(
                        text = { Text("$code  ${Money.symbol(code)}") },
                        onClick = { onCurrencyChange(code); currencyExpanded = false },
                    )
                }
            }
        }

        SectionTitle("Appearance")
        listOf(
            Appearance.LIGHT to "Light Mode",
            Appearance.DARK to "Dark Mode",
            Appearance.SYSTEM to "System Default",
        ).forEach { (value, label) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = appearance == value, onClick = { onAppearanceChange(value) })
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }

        SectionTitle("Data")
        Text("$recordCount record(s) stored on this device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text("All data is stored locally. No account, no cloud sync.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        Text("Export CSV", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        listOf(
            ExportScope.ALL to "All Records",
            ExportScope.MONTHLY to "Monthly",
            ExportScope.YEARLY to "Yearly",
            ExportScope.RANGE to "Date Range",
        ).forEach { (scope, label) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = exportScope == scope, onClick = { exportScope = scope })
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (exportScope == ExportScope.MONTHLY) {
            Spacer(Modifier.height(8.dp))
            PeriodHeader(exportMonth.format(MonthTitleFormatter), exportMonth == YearMonth.now(),
                "Current Month", { exportMonth = exportMonth.minusMonths(1) },
                { exportMonth = exportMonth.plusMonths(1) }, { exportMonth = YearMonth.now() })
        }
        if (exportScope == ExportScope.YEARLY) {
            Spacer(Modifier.height(8.dp))
            PeriodHeader(exportYear.toString(), exportYear == LocalDate.now().year,
                "Current Year", { exportYear -= 1 }, { exportYear += 1 },
                { exportYear = LocalDate.now().year })
        }
        if (exportScope == ExportScope.RANGE) {
            Spacer(Modifier.height(12.dp))
            RangeSelector(
                range = range,
                earliest = records.minOfOrNull { it.date },
                latest = records.maxOfOrNull { it.date },
                onRangeChange = onRangeChange,
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = {
                    val (fileName, text) = prepareExport()
                    pendingCsv = fileName to text
                    createDocument.launch(fileName)
                },
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Icon(Icons.Outlined.FileDownload, contentDescription = null)
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text("Export CSV")
            }
            OutlinedButton(
                onClick = {
                    val (fileName, text) = prepareExport()
                    CsvExport.share(context, fileName, text)
                },
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Icon(Icons.Outlined.Share, contentDescription = null)
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text("Share CSV")
            }
        }

        Spacer(Modifier.height(28.dp))
        Text("Import CSV", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Import expenses from a CSV file with columns Date, Amount, Category, Note. " +
                "Files exported by Minimal work as they are. " +
                "New categories are created automatically.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = {
                openDocument.launch(arrayOf("text/csv", "text/comma-separated-values", "text/*", "*/*"))
            },
            enabled = !importBusy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Icon(Icons.Outlined.FileUpload, contentDescription = null)
            Spacer(Modifier.padding(horizontal = 4.dp))
            Text(if (importBusy) "Reading file..." else "Import CSV")
        }

        SectionTitle("Google Drive")
        DriveSection(
            records = records,
            currency = currency,
            onBuildBackupJson = onBuildBackupJson,
            onRestoreBackupJson = onRestoreBackupJson,
        )

        SectionTitle("Categories")
        categories.forEach { category ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(categoryIcon(category.iconKey), contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.padding(horizontal = 6.dp))
                Column(Modifier.weight(1f)) {
                    Text(category.name, style = MaterialTheme.typography.bodyLarge)
                    if (category.isDefault) {
                        Text("Default", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = { renameTarget = category; renameText = category.name }) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Rename")
                }
                IconButton(onClick = { deleteTarget = category }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete")
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        SectionTitle("About")
        Text("Minimal", style = MaterialTheme.typography.bodyLarge)
        Text("Version 1.2.0", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Text(
            "A simple, fast, private expense tracker. " +
                "Open the app, enter an amount, choose a category, save.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(48.dp))
    }

    importPreview?.let { preview ->
        var skipDuplicates by remember { mutableStateOf(true) }
        val duplicateCount = remember(preview, records) {
            CsvImport.planImport(preview.rows, records, skipDuplicates = true).skippedDuplicates
        }
        val newCategories = remember(preview, categories) {
            CsvImport.resolveCategories(preview.rows, categories.map { it.name }).second
        }
        AlertDialog(
            onDismissRequest = { if (!importBusy) importPreview = null },
            title = { Text("Import CSV") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "${preview.totalRows} row(s) found. " +
                            "${preview.validCount} valid, ${preview.invalidCount} invalid.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (preview.validCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Total ${Money.format(preview.totalCents, currency)}" +
                                if (preview.earliestDate != null) {
                                    "  ·  ${preview.earliestDate} to ${preview.latestDate}"
                                } else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        preview.rows.take(5).forEach { row ->
                            Text(
                                "${row.date}  ${Money.format(row.amountCents, currency)}  " +
                                    row.categoryName +
                                    if (row.note.isNotBlank()) "  ${row.note}" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        if (preview.validCount > 5) {
                            Text(
                                "and ${preview.validCount - 5} more",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (newCategories.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "New categories will be created: ${newCategories.joinToString(", ")}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (preview.invalidCount > 0) {
                        Spacer(Modifier.height(12.dp))
                        preview.invalidRows.take(5).forEach { invalid ->
                            Text(
                                "Line ${invalid.lineNumber}: ${invalid.reason}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (preview.invalidCount > 5) {
                            Text(
                                "and ${preview.invalidCount - 5} more invalid row(s) will be ignored",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Skip duplicates", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (duplicateCount > 0) {
                                    "$duplicateCount row(s) already exist"
                                } else {
                                    "Same date, amount, category and note"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = skipDuplicates,
                            onCheckedChange = { skipDuplicates = it },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = preview.validCount > 0 && !importBusy,
                    onClick = {
                        importBusy = true
                        scope.launch {
                            try {
                                val report = onImportCsv(preview.rows, skipDuplicates)
                                importPreview = null
                                val message = buildString {
                                    append("Imported ${report.imported} record(s).")
                                    if (report.skippedDuplicates > 0) {
                                        append(" Skipped ${report.skippedDuplicates} duplicate(s).")
                                    }
                                    if (preview.invalidCount > 0) {
                                        append(" Ignored ${preview.invalidCount} invalid row(s).")
                                    }
                                    if (report.createdCategories.isNotEmpty()) {
                                        append(" Created ${report.createdCategories.size} new category(ies).")
                                    }
                                }
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context,
                                    "Import failed. Nothing was changed.",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } finally {
                                importBusy = false
                            }
                        }
                    },
                ) { Text(if (importBusy) "Importing..." else "Import") }
            },
            dismissButton = {
                TextButton(
                    enabled = !importBusy,
                    onClick = { importPreview = null },
                ) { Text("Cancel") }
            },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Category") },
            text = {
                OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameText.isNotBlank()) onRenameCategory(target, renameText.trim())
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${target.name}\"?") },
            text = { Text("Categories with records cannot be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteCategory(target) { error ->
                        Toast.makeText(
                            context,
                            error ?: "Category deleted.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    deleteTarget = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Spacer(Modifier.height(36.dp))
    Text(title.uppercase(), style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
}


@Composable
private fun DriveSection(
    records: List<ExpenseRecord>,
    currency: String,
    onBuildBackupJson: suspend () -> String,
    onRestoreBackupJson: suspend (String, Boolean) -> Int,
) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val manager = remember { com.lo.minimal.drive.DriveBackupManager(context) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var connected by remember { mutableStateOf(manager.isConnected) }
    var lastBackup by remember { mutableStateOf(manager.lastBackupAt) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<String?>(null) }
    var restoreJson by remember { mutableStateOf<String?>(null) }

    fun runWithToken(action: String, token: String) {
        busy = true
        scope.launch {
            try {
                when (action) {
                    "connect" -> {
                        connected = true
                        status = "Connected to Google Drive."
                    }
                    "upload" -> {
                        val json = onBuildBackupJson()
                        val csv = Csv.build(Csv.filter(records, ExportScope.ALL), currency)
                        lastBackup = manager.uploadBackup(token, json, csv)
                        connected = true
                        status = "Backup uploaded to Google Drive folder Minimal."
                    }
                    "restore" -> {
                        val json = manager.downloadBackup(token)
                        if (json == null) {
                            status = "No backup found in Google Drive yet."
                        } else {
                            restoreJson = json
                        }
                        connected = true
                    }
                }
            } catch (e: Exception) {
                status = com.lo.minimal.drive.DriveBackupManager.friendlyError(e)
            } finally {
                busy = false
            }
        }
    }

    val authLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val action = pendingAction ?: "connect"
        pendingAction = null
        if (activity == null) return@rememberLauncherForActivityResult
        try {
            when (val outcome = manager.resultFromIntent(activity, result.data)) {
                is com.lo.minimal.drive.DriveBackupManager.AuthOutcome.Authorized ->
                    runWithToken(action, outcome.accessToken)
                is com.lo.minimal.drive.DriveBackupManager.AuthOutcome.NeedsResolution ->
                    status = "Google sign-in was cancelled."
            }
        } catch (e: Exception) {
            status = com.lo.minimal.drive.DriveBackupManager.friendlyError(e)
        }
    }

    fun startAction(action: String) {
        if (activity == null) {
            status = "Google Drive is not available right now."
            return
        }
        busy = true
        scope.launch {
            try {
                when (val outcome = manager.authorize(activity)) {
                    is com.lo.minimal.drive.DriveBackupManager.AuthOutcome.Authorized -> {
                        busy = false
                        runWithToken(action, outcome.accessToken)
                    }
                    is com.lo.minimal.drive.DriveBackupManager.AuthOutcome.NeedsResolution -> {
                        busy = false
                        pendingAction = action
                        authLauncher.launch(
                            androidx.activity.result.IntentSenderRequest.Builder(
                                outcome.pendingIntent.intentSender
                            ).build()
                        )
                    }
                }
            } catch (e: Exception) {
                busy = false
                status = com.lo.minimal.drive.DriveBackupManager.friendlyError(e)
            }
        }
    }

    Text(
        if (connected) "Connected. Backups go to the Minimal folder in your Drive."
        else "Optional. Nothing leaves this device until you connect and upload.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (lastBackup > 0) {
        Spacer(Modifier.height(4.dp))
        Text(
            "Last backup: " + java.text.DateFormat.getDateTimeInstance()
                .format(java.util.Date(lastBackup)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(16.dp))
    if (!connected) {
        OutlinedButton(
            onClick = { startAction("connect") },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (busy) "Connecting..." else "Connect Google Account") }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { startAction("upload") },
                enabled = !busy,
                modifier = Modifier.weight(1f).height(52.dp),
            ) { Text(if (busy) "Working..." else "Upload Backup") }
            OutlinedButton(
                onClick = { startAction("restore") },
                enabled = !busy,
                modifier = Modifier.weight(1f).height(52.dp),
            ) { Text("Restore") }
        }
        Spacer(Modifier.height(12.dp))
        TextButton(
            onClick = {
                manager.disconnect()
                connected = false
                lastBackup = 0
                status = "Disconnected from Google Drive."
            },
            enabled = !busy,
        ) { Text("Disconnect") }
    }
    status?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    restoreJson?.let { json ->
        AlertDialog(
            onDismissRequest = { restoreJson = null },
            title = { Text("Restore from Google Drive?") },
            text = {
                Text("Merge keeps current records and adds missing ones. " +
                    "Replace deletes current expenses first.")
            },
            confirmButton = {
                TextButton(onClick = {
                    restoreJson = null
                    busy = true
                    scope.launch {
                        try {
                            val count = onRestoreBackupJson(json, false)
                            status = "Restored $count record(s) from Google Drive."
                        } catch (e: Exception) {
                            status = "Restore failed. The backup file may be damaged."
                        } finally { busy = false }
                    }
                }) { Text("Merge") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        restoreJson = null
                        busy = true
                        scope.launch {
                            try {
                                val count = onRestoreBackupJson(json, true)
                                status = "Replaced with $count record(s) from Google Drive."
                            } catch (e: Exception) {
                                status = "Restore failed. The backup file may be damaged."
                            } finally { busy = false }
                        }
                    }) { Text("Replace", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { restoreJson = null }) { Text("Cancel") }
                }
            },
        )
    }
}
