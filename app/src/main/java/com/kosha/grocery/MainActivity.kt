package com.kosha.grocery

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ShoppingBasket
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kosha.grocery.geofence.ReminderNotificationManager
import com.kosha.grocery.ui.geofence.GeofenceScreen
import com.kosha.grocery.ui.geofence.GeofenceViewModel
import com.kosha.grocery.ui.geofence.PermissionGuideScreen
import com.kosha.grocery.ui.list.GroceryListScreen
import com.kosha.grocery.ui.list.GroceryListViewModel
import com.kosha.grocery.ui.theme.KoshaTheme
import kotlinx.coroutines.launch

private object KoshaRoutes {
    const val PANTRY = "pantry"
    const val RADAR = "radar"
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleLaunchIntent(intent)

        val container = (application as KoshaApplication).container

        setContent {
            KoshaTheme {
                KoshaRootApp(container = container)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        val fromReminder = intent?.getBooleanExtra(
            ReminderNotificationManager.EXTRA_FROM_REMINDER,
            false
        ) == true
        if (fromReminder) {
            val container = (application as KoshaApplication).container
            lifecycleScope.launch {
                container.geofenceCoordinator.handleUserInteracted(
                    reason = "Opened pantry list from silent reminder",
                    notificationStillVisible = false
                )
            }
        }
    }
}

@Composable
private fun KoshaRootApp(container: KoshaContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: KoshaRoutes.PANTRY

    val listViewModel: GroceryListViewModel = viewModel(
        factory = GroceryListViewModel.factory(
            repository = container.groceryRepository,
            preferencesRepository = container.homePreferencesRepository,
            geofenceCoordinator = container.geofenceCoordinator
        )
    )
    val appContext = LocalContext.current.applicationContext
    val geofenceViewModel: GeofenceViewModel = viewModel(
        factory = GeofenceViewModel.factory(
            appContext = appContext,
            groceryRepository = container.groceryRepository,
            preferencesRepository = container.homePreferencesRepository,
            geofenceManager = container.geofenceManager,
            notificationManager = container.notificationManager,
            geofenceCoordinator = container.geofenceCoordinator,
            diagnosticLogger = container.diagnosticLogger
        )
    )

    val listState by listViewModel.uiState.collectAsStateWithLifecycle()
    val geofenceState by geofenceViewModel.uiState.collectAsStateWithLifecycle()
    var showGuideManually by rememberSaveable { mutableStateOf(false) }

    val showPermissionGuide = showGuideManually ||
        (!geofenceState.permissionGuideSeen && !geofenceState.permissions.allReady)

    if (showPermissionGuide) {
        PermissionGuideScreen(
            permissions = geofenceState.permissions,
            isOnePlusDevice = geofenceState.isOnePlusDevice,
            onRefreshPermissions = geofenceViewModel::refreshPermissions,
            onFinish = {
                showGuideManually = false
                geofenceViewModel.markPermissionGuideSeen()
            }
        )
        return
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentRoute == KoshaRoutes.PANTRY,
                    onClick = { navigateTo(KoshaRoutes.PANTRY) },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (listState.pendingCount > 0) {
                                    Badge { Text("${listState.pendingCount}") }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (currentRoute == KoshaRoutes.PANTRY) {
                                    Icons.Rounded.ShoppingBasket
                                } else {
                                    Icons.Outlined.ShoppingBasket
                                },
                                contentDescription = "Pantry"
                            )
                        }
                    },
                    label = { Text("Pantry") }
                )

                NavigationBarItem(
                    selected = currentRoute == KoshaRoutes.RADAR,
                    onClick = { navigateTo(KoshaRoutes.RADAR) },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (geofenceState.session.isNotificationActive) {
                                    Badge()
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (currentRoute == KoshaRoutes.RADAR) {
                                    Icons.Rounded.Home
                                } else {
                                    Icons.Outlined.Home
                                },
                                contentDescription = "Home Radar"
                            )
                        }
                    },
                    label = { Text("Home Radar") }
                )
            }
        }
    ) { outerPadding ->
        NavHost(
            navController = navController,
            startDestination = KoshaRoutes.PANTRY,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = outerPadding.calculateBottomPadding())
        ) {
            composable(KoshaRoutes.PANTRY) {
                GroceryListScreen(
                    uiState = listState,
                    onOpenQuickAdd = listViewModel::openQuickAdd,
                    onOpenEdit = listViewModel::openEdit,
                    onCloseSheet = listViewModel::closeSheet,
                    onAddItem = listViewModel::addItem,
                    onUpdateItem = listViewModel::updateItem,
                    onAddSuggestion = listViewModel::addSuggestion,
                    onToggleChecked = listViewModel::toggleChecked,
                    onDeleteItem = listViewModel::deleteItem,
                    onRestoreItem = listViewModel::restoreItem,
                    onClearChecked = listViewModel::clearChecked,
                    onSelectCategory = listViewModel::selectCategory,
                    onNavigateToRadar = { navigateTo(KoshaRoutes.RADAR) }
                )
            }

            composable(KoshaRoutes.RADAR) {
                GeofenceScreen(
                    uiState = geofenceState,
                    onRefreshPermissions = geofenceViewModel::refreshPermissions,
                    onSelectDetectionMode = geofenceViewModel::selectDetectionMode,
                    onSelectExitDelay = geofenceViewModel::selectExitDelayMinutes,
                    onCaptureHomeLocation = geofenceViewModel::captureCurrentLocationAsHome,
                    onCaptureHomeWifi = geofenceViewModel::captureCurrentWifiAsHome,
                    onRadiusChangeFinished = geofenceViewModel::updateRadius,
                    onToggleEnabled = geofenceViewModel::toggleGeofenceEnabled,
                    onSimulateLeave = geofenceViewModel::simulateLeaveHome,
                    onSimulateReturn = geofenceViewModel::simulateReturnHome,
                    onLogMarker = geofenceViewModel::logWalkTestMarker,
                    onResetForFreshTest = geofenceViewModel::resetForFreshTest,
                    onClearDiagnostics = geofenceViewModel::clearDiagnosticLogs,
                    onBuildDiagnosticReport = geofenceViewModel::buildDiagnosticReportText,
                    onOpenPermissionGuide = { showGuideManually = true },
                    onClearBanner = geofenceViewModel::clearBanner
                )
            }
        }
    }
}
