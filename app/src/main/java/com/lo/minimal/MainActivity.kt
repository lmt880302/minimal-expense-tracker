package com.lo.minimal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lo.minimal.ui.ExpenseEditScreen
import com.lo.minimal.ui.HistoryScreen
import com.lo.minimal.ui.MinimalTheme
import com.lo.minimal.ui.OverviewScreen
import com.lo.minimal.ui.SettingsScreen
import com.lo.minimal.ui.StatisticsScreen
import com.lo.minimal.domain.DateRange
import com.lo.minimal.domain.RangePreset
import com.lo.minimal.domain.RangePresets
import com.lo.minimal.viewmodel.MainViewModel
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MinimalApp() }
    }
}

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MinimalApp(viewModel: MainViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val records by viewModel.records.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val recordCount by viewModel.recordCount.collectAsStateWithLifecycle()
    val range = run {
        val start = settings.rangeStartEpochDay?.let { LocalDate.ofEpochDay(it) }
        val end = settings.rangeEndEpochDay?.let { LocalDate.ofEpochDay(it) }
        if (start != null && end != null) DateRange.of(start, end)
            ?: RangePresets.range(RangePreset.LAST_30_DAYS, LocalDate.now())
        else RangePresets.range(RangePreset.LAST_30_DAYS, LocalDate.now())
    }

    MinimalTheme(settings.appearance) {
        val navController = rememberNavController()
        val backStack by navController.currentBackStackEntryAsState()
        val currentRoute = backStack?.destination?.route
        val tabs = listOf(
            Tab("overview", "Overview", Icons.Outlined.Home),
            Tab("history", "History", Icons.Outlined.List),
            Tab("statistics", "Statistics", Icons.Outlined.BarChart),
        )
        val showChrome = currentRoute in tabs.map { it.route }

        Scaffold(
            topBar = {
                if (showChrome) {
                    TopAppBar(
                        title = { Text("Minimal") },
                        actions = {
                            IconButton(onClick = { navController.navigate("settings") }) {
                                Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                            }
                        },
                    )
                }
            },
            bottomBar = {
                if (showChrome) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo("overview") { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (showChrome) {
                    FloatingActionButton(onClick = { navController.navigate("add") }) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add Expense")
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                NavHost(navController = navController, startDestination = "overview") {
                    composable("overview") {
                        OverviewScreen(records, expenses, settings.currencyCode) { id ->
                            navController.navigate("edit/$id")
                        }
                    }
                    composable("history") {
                        HistoryScreen(
                            expenses, records, categories, settings.currencyCode,
                            range, viewModel::setRange,
                        ) { id ->
                            navController.navigate("edit/$id")
                        }
                    }
                    composable("statistics") {
                        StatisticsScreen(records, settings.currencyCode, range, viewModel::setRange)
                    }
                    composable("add") {
                        ExpenseEditScreen(
                            existing = null,
                            categories = categories,
                            currency = settings.currencyCode,
                            onBack = { navController.popBackStack() },
                            onSave = { cents, date, categoryId, note ->
                                viewModel.addExpense(cents, date, categoryId, note)
                                navController.popBackStack()
                            },
                            onDelete = null,
                            onAddCategory = viewModel::addCategory,
                        )
                    }
                    composable(
                        "edit/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("id") ?: 0L
                        val existing = expenses.firstOrNull { it.id == id }
                        ExpenseEditScreen(
                            existing = existing,
                            categories = categories,
                            currency = settings.currencyCode,
                            onBack = { navController.popBackStack() },
                            onSave = { cents, date, categoryId, note ->
                                viewModel.updateExpense(id, cents, date, categoryId, note)
                                navController.popBackStack()
                            },
                            onDelete = {
                                viewModel.deleteExpense(id)
                                navController.popBackStack()
                            },
                            onAddCategory = viewModel::addCategory,
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            records = records,
                            recordCount = recordCount,
                            categories = categories,
                            currency = settings.currencyCode,
                            appearance = settings.appearance,
                            range = range,
                            onRangeChange = viewModel::setRange,
                            onCurrencyChange = viewModel::setCurrency,
                            onAppearanceChange = viewModel::setAppearance,
                            onRenameCategory = viewModel::renameCategory,
                            onDeleteCategory = viewModel::deleteCategory,
                            onBuildBackupJson = viewModel::buildBackupJson,
                            onRestoreBackupJson = viewModel::restoreBackupJson,
                            onImportCsv = viewModel::importCsv,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}
