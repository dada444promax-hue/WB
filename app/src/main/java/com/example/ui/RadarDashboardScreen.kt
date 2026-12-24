package com.example.ui

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.radar.IncomingRadarMessage
import com.example.radar.PanelTab
import com.example.radar.RadarAlertAction
import com.example.radar.RadarPermissions
import com.example.radar.RadarViewModel
import com.example.ui.components.ControlPanel
import com.example.ui.components.RadarScope
import com.example.ui.theme.RadarBgDeep
import com.example.ui.theme.RadarBgNavy
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.RadarGreen
import com.example.ui.theme.RadarGreenSubtle
import com.example.ui.theme.RadarSurfaceHighlight
import com.example.ui.theme.RadarTextPrimary
import com.example.ui.theme.RadarTextSecondary

@Composable
fun RadarDashboardScreen(
    viewModel: RadarViewModel = viewModel()
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onAppForeground()
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val allGranted = result.values.all { it }
        val permanentlyDenied = !allGranted && activity != null && result.any { (perm, granted) ->
            !granted && !ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
        }
        viewModel.onPermissionsResult(
            grantedAll = allGranted,
            permanentlyDenied = permanentlyDenied
        )
    }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshHardwareStatus()
    }

    val requestPermissions = {
        permissionLauncher.launch(RadarPermissions.requiredScanPermissions())
    }

    val handleAlertAction: (RadarAlertAction) -> Unit = { action ->
        when (action) {
            RadarAlertAction.REQUEST_PERMISSIONS -> requestPermissions()
            RadarAlertAction.OPEN_APP_SETTINGS -> {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                context.safeStartActivity(intent)
            }
            RadarAlertAction.ENABLE_BLUETOOTH -> {
                try {
                    enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                } catch (_: SecurityException) {
                    requestPermissions()
                } catch (_: Exception) {
                    context.safeStartActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            }
            RadarAlertAction.OPEN_WIFI_SETTINGS -> {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_WIFI)
                } else {
                    Intent(Settings.ACTION_WIFI_SETTINGS)
                }
                context.safeStartActivity(intent)
            }
            RadarAlertAction.OPEN_LOCATION_SETTINGS -> {
                context.safeStartActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
            RadarAlertAction.NONE -> Unit
        }
    }

    val handleToggleRadar = {
        if (state.isScanning) {
            viewModel.stopRadar()
        } else {
            val missingPerms = !RadarPermissions.hasAllCorePermissions(context) ||
                !RadarPermissions.hasBleAdvertisePermission(context)
            if (missingPerms) {
                requestPermissions()
            }
            if (RadarPermissions.hasBleScanPermission(context) ||
                RadarPermissions.hasWifiScanPermission(context)
            ) {
                viewModel.startRadar()
            }
        }
    }

    BackHandler(enabled = state.selectedTargetId != null || state.activeTab != PanelTab.SIGNALS) {
        if (state.selectedTargetId != null) {
            viewModel.selectTarget(null)
        } else {
            viewModel.setTab(PanelTab.SIGNALS)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(RadarBgNavy, RadarBgDeep),
                    radius = 1600f
                )
            )
            .drawBehind {
                val step = 36.dp.toPx()
                val gridColor = RadarGreenSubtle.copy(alpha = 0.28f)
                var x = 0f
                while (x <= size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.7f)
                    x += step
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.7f)
                    y += step
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscapeLayout = maxWidth >= maxHeight
            if (isLandscapeLayout) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadarScope(
                        targets = state.filteredTargets,
                        selectedTargetId = state.selectedTargetId,
                        isScanning = state.isScanning,
                        onTargetSelected = { viewModel.selectTarget(it) },
                        modifier = Modifier
                            .weight(0.51f)
                            .fillMaxHeight()
                    )

                    ControlPanel(
                        state = state,
                        onToggleRadar = handleToggleRadar,
                        onAlertAction = handleAlertAction,
                        onSelectTab = viewModel::setTab,
                        onSelectFilter = viewModel::setFilter,
                        onSelectTarget = viewModel::selectTarget,
                        onClearTargets = viewModel::clearTargets,
                        onToggleHaptics = viewModel::toggleHaptics,
                        onTogglePeerReceiver = viewModel::togglePeerReceiver,
                        onSendVibration = viewModel::sendVibrationPing,
                        onSendMessage = viewModel::sendTextMessage,
                        onBroadcastVibration = viewModel::broadcastVibrationToAll,
                        onBroadcastMessage = viewModel::broadcastMessageToAll,
                        onClearInbox = viewModel::clearIncomingMessages,
                        onManualWifiScan = viewModel::triggerManualWifiScan,
                        modifier = Modifier
                            .weight(0.49f)
                            .fillMaxHeight()
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadarScope(
                        targets = state.filteredTargets,
                        selectedTargetId = state.selectedTargetId,
                        isScanning = state.isScanning,
                        onTargetSelected = { viewModel.selectTarget(it) },
                        modifier = Modifier
                            .weight(0.48f)
                            .fillMaxWidth()
                    )
                    ControlPanel(
                        state = state,
                        onToggleRadar = handleToggleRadar,
                        onAlertAction = handleAlertAction,
                        onSelectTab = viewModel::setTab,
                        onSelectFilter = viewModel::setFilter,
                        onSelectTarget = viewModel::selectTarget,
                        onClearTargets = viewModel::clearTargets,
                        onToggleHaptics = viewModel::toggleHaptics,
                        onTogglePeerReceiver = viewModel::togglePeerReceiver,
                        onSendVibration = viewModel::sendVibrationPing,
                        onSendMessage = viewModel::sendTextMessage,
                        onBroadcastVibration = viewModel::broadcastVibrationToAll,
                        onBroadcastMessage = viewModel::broadcastMessageToAll,
                        onClearInbox = viewModel::clearIncomingMessages,
                        onManualWifiScan = viewModel::triggerManualWifiScan,
                        modifier = Modifier
                            .weight(0.52f)
                            .fillMaxWidth()
                    )
                }
            }
        }

        // Live floating tactical banner when a real message or vibration ping arrives from a peer phone
        AnimatedVisibility(
            visible = state.latestIncomingAlert != null,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 4.dp)
        ) {
            state.latestIncomingAlert?.let { alert ->
                IncomingAlertOverlay(
                    message = alert,
                    onDismiss = viewModel::dismissIncomingAlert
                )
            }
        }
    }
}

@Composable
private fun IncomingAlertOverlay(
    message: IncomingRadarMessage,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth(0.75f)
            .testTag("incoming_alert_banner"),
        shape = RoundedCornerShape(10.dp),
        color = RadarSurfaceHighlight,
        border = BorderStroke(1.5.dp, RadarCyan)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (message.isVibrationOnly) Icons.Filled.Vibration else Icons.Filled.MarkEmailUnread,
                contentDescription = null,
                tint = RadarCyan,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "INCOMING · ${message.senderName} · ${message.vibrationDurationSec}s VIB",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = RadarGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = RadarTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.peer_inbox_dismiss),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = RadarTextSecondary
                )
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun Context.safeStartActivity(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        // Safe ignore
    }
}
