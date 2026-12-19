package com.kosha.grocery.ui.geofence

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeofenceScreen(
    uiState: GeofenceUiState,
    onRefreshPermissions: () -> Unit,
    onCaptureHomeLocation: () -> Unit,
    onRadiusChangeFinished: (Float) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSimulateLeave: () -> Unit,
    onSimulateReturn: () -> Unit,
    onOpenPermissionGuide: () -> Unit,
    onClearBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }

    var sliderRadius by remember(uiState.homeConfig.radiusMeters) {
        mutableFloatStateOf(uiState.homeConfig.radiusMeters)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.statusBanner) {
        val msg = uiState.statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearBanner()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onRefreshPermissions() }

    val fineLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { onRefreshPermissions() }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onRefreshPermissions() }

    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
        context.startActivity(intent)
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text("Home Radar")
                        Text(
                            text = "Silent reminder when you head out",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "hero_status") {
                RadarHeroCard(
                    uiState = uiState,
                    onToggleEnabled = onToggleEnabled
                )
            }

            item(key = "home_pin") {
                HomeLocationSetupCard(
                    uiState = uiState,
                    sliderRadius = sliderRadius,
                    onSliderChange = { sliderRadius = it },
                    onSliderFinished = {
                        val snapped = (sliderRadius / 50f).roundToInt() * 50f
                        sliderRadius = snapped.coerceIn(100f, 500f)
                        onRadiusChangeFinished(sliderRadius)
                    },
                    onCaptureHome = {
                        if (!uiState.permissions.fineLocationGranted) {
                            fineLocationLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        } else {
                            onCaptureHomeLocation()
                        }
                    }
                )
            }

            item(key = "permissions") {
                PermissionsCard(
                    permissions = uiState.permissions,
                    isOnePlusDevice = uiState.isOnePlusDevice,
                    onOpenVisualGuide = onOpenPermissionGuide,
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openAppSettings()
                        }
                    },
                    onRequestFineLocation = {
                        fineLocationLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    onRequestBackgroundLocation = {
                        if (!uiState.permissions.fineLocationGranted) {
                            fineLocationLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        } else {
                            openAppSettings()
                        }
                    },
                    onRequestBatteryUnrestricted = {
                        requestIgnoreBatteryOptimizations(context)
                    }
                )
            }

            item(key = "simulator") {
                PilotSimulatorCard(
                    pendingCount = uiState.pendingItemCount,
                    isAway = uiState.session.isAwayFromHome,
                    isReminderActive = uiState.session.isNotificationActive,
                    onSimulateLeave = onSimulateLeave,
                    onSimulateReturn = onSimulateReturn
                )
            }

            item(key = "roadmap") {
                UpcomingFeaturesCard()
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun RadarHeroCard(
    uiState: GeofenceUiState,
    onToggleEnabled: (Boolean) -> Unit
) {
    val containerColor = when {
        uiState.session.isNotificationActive -> MaterialTheme.colorScheme.tertiaryContainer
        uiState.homeConfig.isEnabled && uiState.homeConfig.hasLocation -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        uiState.session.isNotificationActive -> MaterialTheme.colorScheme.onTertiaryContainer
        uiState.homeConfig.isEnabled && uiState.homeConfig.hasLocation -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    val title = when {
        uiState.session.isNotificationActive -> "Out · Silent Reminder Active"
        uiState.session.isAwayFromHome -> "Away from Home"
        uiState.homeConfig.isEnabled && uiState.homeConfig.hasLocation -> "At Home · Radar Armed"
        uiState.homeConfig.hasLocation -> "Home Saved · Radar Paused"
        else -> "Home Not Set Yet"
    }

    val icon = when {
        uiState.session.isNotificationActive -> Icons.Rounded.NotificationsActive
        uiState.session.isAwayFromHome -> Icons.AutoMirrored.Rounded.DirectionsWalk
        uiState.homeConfig.isEnabled && uiState.homeConfig.hasLocation -> Icons.Rounded.Home
        else -> Icons.Rounded.Radar
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = containerColor,
        contentColor = contentColor
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(contentColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
                    }
                    Column {
                        Text(text = title, style = MaterialTheme.typography.titleMedium)
                        val countText = when (uiState.pendingItemCount) {
                            0 -> "No pending items"
                            1 -> "1 grocery item queued"
                            else -> "${uiState.pendingItemCount} grocery items queued"
                        }
                        Text(
                            text = countText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor.copy(alpha = 0.8f)
                        )
                    }
                }

                if (uiState.homeConfig.hasLocation) {
                    Switch(
                        checked = uiState.homeConfig.isEnabled,
                        onCheckedChange = onToggleEnabled
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = contentColor.copy(alpha = 0.08f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = uiState.session.lastEventSummary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (uiState.session.lastTransitionAtMs > 0L) {
                        val time = remember(uiState.session.lastTransitionAtMs) {
                            DateFormat.getTimeInstance(DateFormat.SHORT)
                                .format(Date(uiState.session.lastTransitionAtMs))
                        }
                        Text(
                            text = "Last update at $time",
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor.copy(alpha = 0.72f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeLocationSetupCard(
    uiState: GeofenceUiState,
    sliderRadius: Float,
    onSliderChange: (Float) -> Unit,
    onSliderFinished: () -> Unit,
    onCaptureHome: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("Home Location", style = MaterialTheme.typography.titleMedium)
            }

            if (uiState.homeConfig.hasLocation) {
                val lat = uiState.homeConfig.latitude ?: 0.0
                val lng = uiState.homeConfig.longitude ?: 0.0
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = uiState.homeConfig.addressLabel.ifBlank { "Home Coordinates" },
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = String.format(Locale.US, "%.5f, %.5f", lat, lng),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = "Stand at home and tap below to lock in your home geofence.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = onCaptureHome,
                enabled = !uiState.isCapturingLocation,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(vertical = 14.dp)
            ) {
                if (uiState.isCapturingLocation) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Acquiring GPS fix...")
                } else {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (uiState.homeConfig.hasLocation) "Update Home to Current GPS" else "Use Current Location as Home")
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Geofence radius",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "${sliderRadius.roundToInt()} m",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = sliderRadius,
                    onValueChange = onSliderChange,
                    onValueChangeFinished = onSliderFinished,
                    valueRange = 100f..500f,
                    steps = 7
                )
                Text(
                    text = "150–200 m avoids indoor GPS drift while triggering reliably once you step out.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PermissionsCard(
    permissions: PermissionStatus,
    isOnePlusDevice: Boolean,
    onOpenVisualGuide: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestFineLocation: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Permission Readiness", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${permissions.readyCount} of 4 ready",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (permissions.allReady) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                Surface(
                    onClick = onOpenVisualGuide,
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Why needed?",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            PermissionRow(
                title = "Silent Notifications",
                subtitle = "Shows your grocery list quietly in the shade while out",
                granted = permissions.notificationsGranted,
                actionLabel = "Allow",
                onAction = onRequestNotifications
            )

            PermissionRow(
                title = "Precise Location",
                subtitle = "Pins your Home coordinates accurately",
                granted = permissions.fineLocationGranted,
                actionLabel = "Allow",
                onAction = onRequestFineLocation
            )

            PermissionRow(
                title = "Background Location (All the time)",
                subtitle = "Detects leaving and returning home even when Kosha is closed",
                granted = permissions.backgroundLocationGranted,
                actionLabel = "Grant",
                onAction = onRequestBackgroundLocation
            )

            PermissionRow(
                title = "Unrestricted Battery",
                subtitle = if (isOnePlusDevice) {
                    "Prevents OnePlus OxygenOS from freezing Home Radar in the background"
                } else {
                    "Prevents Android Doze from delaying exit & auto-dismiss reminders"
                },
                granted = permissions.batteryUnrestricted,
                actionLabel = "Fix",
                onAction = onRequestBatteryUnrestricted
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!granted) {
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun PilotSimulatorCard(
    pendingCount: Int,
    isAway: Boolean,
    isReminderActive: Boolean,
    onSimulateLeave: () -> Unit,
    onSimulateReturn: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsNone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Text("Pilot Reminder Simulator", style = MaterialTheme.typography.titleMedium)
            }

            Text(
                text = "Test leaving home (posts a silent notification if your list has items) and coming back home (auto-dismisses if you didn't touch it).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onSimulateLeave,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Simulate Leave")
                }

                OutlinedButton(
                    onClick = onSimulateReturn,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Simulate Return")
                }
            }

            val hint = when {
                pendingCount == 0 -> "Tip: Add 1–2 items on the Pantry tab first, then tap Simulate Leave."
                isReminderActive -> "Silent reminder is live in your notification shade. Don't tap it, then hit Simulate Return to watch it vanish!"
                isAway -> "Marked away from home."
                else -> "Ready with $pendingCount queued item(s)."
            }
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun UpcomingFeaturesCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Next on the Kosha Roadmap",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            RoadmapRow(
                icon = Icons.Rounded.Groups,
                title = "Phase 2 · Shared Household Pantry",
                description = "Real-time family sync with invite codes and member badges."
            )
            RoadmapRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Phase 3 · Swiggy Instamart MCP + Gemini COD",
                description = "One-tap Gemini ordering for selected items with Cash on Delivery confirmation."
            )
        }
    }
}

@Composable
private fun RoadmapRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
