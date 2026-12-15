package com.example.tutoringtracker.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.tutoringtracker.R

private data class NavigationTab(
    val route: String,
    @StringRes val labelResId: Int,
    val icon: ImageVector
)

private val tabs = listOf(
    NavigationTab("calendar", R.string.tab_calendar, Icons.Default.CalendarMonth),
    NavigationTab("students", R.string.tab_students, Icons.Default.School),
    NavigationTab("due", R.string.tab_due, Icons.Default.Payments),
    NavigationTab("tariffs", R.string.tab_tariffs, Icons.Default.Sell),
    NavigationTab("settings", R.string.tab_settings, Icons.Default.Settings)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppRoot(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val undoOffer by viewModel.undoOffer.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val undoLabel = stringResource(R.string.undo)
    val undoMessage = undoOffer?.let { stringResource(it.message) }
    LaunchedEffect(undoOffer) {
        val offer = undoOffer ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(undoMessage.orEmpty(), actionLabel = undoLabel, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) viewModel.undo(offer)
        viewModel.undoShown(offer)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabs.any { it.route == currentRoute }) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelResId)) },
                            label = { Text(stringResource(tab.labelResId)) }
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = "calendar",
            // consumeWindowInsets: the inner screens with their own top bar must not add the status bar again.
            modifier = Modifier.padding(paddingValues).consumeWindowInsets(paddingValues)
        ) {
            composable("calendar") { CalendarScreen(viewModel = viewModel) }
            composable("students") {
                StudentsScreen(
                    viewModel = viewModel,
                    onStudentClick = { studentId -> navController.navigate("student_detail/$studentId") },
                    onEditStudent = { studentId -> navController.navigate("student_edit/$studentId") }
                )
            }
            composable(
                "student_detail/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { backStackEntry ->
                val sId = backStackEntry.arguments?.getLong("id") ?: 0L
                StudentDetailScreen(
                    viewModel = viewModel,
                    studentId = sId,
                    onEdit = { navController.navigate("student_edit/$sId") },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                "student_edit/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { backStackEntry ->
                StudentEditScreen(
                    viewModel = viewModel,
                    studentId = backStackEntry.arguments?.getLong("id") ?: 0L,
                    onDone = { navController.popBackStack() },
                    // The profile page of a deleted student no longer exists: go back to the list.
                    onDeleted = { navController.popBackStack("students", inclusive = false) }
                )
            }
            composable("due") {
                DueScreen(
                    viewModel = viewModel,
                    onOpenReports = { navController.navigate("reports") },
                    onOpenPackages = { navController.navigate("packages") },
                    onEditStudent = { studentId -> navController.navigate("student_edit/$studentId") }
                )
            }
            composable("packages") {
                PackagesScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
            }
            composable("reports") {
                ReportsScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
            }
            composable("tariffs") { TariffsScreen(viewModel = viewModel) }
            composable("settings") { SettingsScreen(viewModel = viewModel) }
        }
    }

    // Shown over any screen: opened by tapping a lesson or a "lesson ended" notification.
    LessonDialogHost(viewModel = viewModel)
}
