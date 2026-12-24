package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.radar.BroadcastStatusState
import com.example.radar.HardwareStatus
import com.example.radar.IncomingRadarMessage
import com.example.radar.PanelTab
import com.example.radar.RadarAlert
import com.example.radar.RadarAlertAction
import com.example.radar.RadarAlertSeverity
import com.example.radar.RadarTarget
import com.example.radar.RadarUiState
import com.example.radar.SendResultState
import com.example.radar.SignalFilter
import com.example.radar.SignalSource
import com.example.ui.theme.RadarAmber
import com.example.ui.theme.RadarBleRed
import com.example.ui.theme.RadarBleRedContainer
import com.example.ui.theme.RadarBleRedGlow
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.RadarError
import com.example.ui.theme.RadarGreen
import com.example.ui.theme.RadarGreenContainer
import com.example.ui.theme.RadarGreenSoft
import com.example.ui.theme.RadarOnGreen
import com.example.ui.theme.RadarOnRed
import com.example.ui.theme.RadarOutline
import com.example.ui.theme.RadarOutlineStrong
import com.example.ui.theme.RadarSurfaceElevated
import com.example.ui.theme.RadarSurfaceHighlight
import com.example.ui.theme.RadarSurfacePanel
import com.example.ui.theme.RadarTextMuted
import com.example.ui.theme.RadarTextPrimary
import com.example.ui.theme.RadarTextSecondary
import com.example.ui.theme.RadarWifiYellow
import com.example.ui.theme.RadarWifiYellowContainer
import com.example.ui.theme.RadarWifiYellowGlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ControlPanel(
    state: RadarUiState,
    onToggleRadar: () -> Unit,
    onAlertAction: (RadarAlertAction) -> Unit,
    onSelectTab: (PanelTab) -> Unit,
    onSelectFilter: (SignalFilter) -> Unit,
    onSelectTarget: (String?) -> Unit,
    onClearTargets: () -> Unit,
    onToggleHaptics: () -> Unit,
    onTogglePeerReceiver: () -> Unit,
    onSendVibration: (RadarTarget) -> Unit,
    onSendMessage: (RadarTarget, String) -> Unit,
    onBroadcastVibration: () -> Unit,
    onBroadcastMessage: (String) -> Unit,
    onClearInbox: () -> Unit,
    onManualWifiScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val updatedText = state.lastScanUpdateMs?.let { timeFormatter.format(Date(it)) }
        ?: stringResource(R.string.stat_no_time)

    Surface(
        modifier = modifier.fillMaxSize(),
        color = RadarSurfacePanel.copy(alpha = 0.92f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (state.isScanning) RadarOutlineStrong else RadarOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PanelHeader(
                isScanning = state.isScanning,
                hasWarning = state.alerts.any { it.severity == RadarAlertSeverity.ERROR || it.severity == RadarAlertSeverity.WARNING },
                hapticsEnabled = state.hapticsEnabled,
                onToggleHaptics = onToggleHaptics
            )

            TelemetryRow(
                bleCount = state.bleCount,
                wifiCount = state.wifiCount,
                peakRssi = state.peakRssi,
                updatedTime = updatedText
            )

            val topAlert = state.alerts.firstOrNull()
            if (topAlert != null) {
                AlertBanner(
                    alert = topAlert,
                    extraCount = (state.alerts.size - 1).coerceAtLeast(0),
                    onAction = onAlertAction,
                    onOpenSystemTab = { onSelectTab(PanelTab.SYSTEM) }
                )
            }

            TabBar(
                activeTab = state.activeTab,
                signalCount = state.targets.size,
                inboxCount = state.incomingMessages.size,
                onSelectTab = onSelectTab
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = state.activeTab,
                    label = "panel_tab_content"
                ) { tab ->
                    when (tab) {
                        PanelTab.SIGNALS -> SignalsListSection(
                            isScanning = state.isScanning,
                            allCount = state.targets.size,
                            bleCount = state.bleCount,
                            peerCount = state.peerCount,
                            wifiCount = state.wifiCount,
                            filter = state.filter,
                            targets = state.filteredTargets,
                            selectedTargetId = state.selectedTargetId,
                            onSelectFilter = onSelectFilter,
                            onSelectTarget = onSelectTarget,
                            onOpenBroadcast = { onSelectTab(PanelTab.SYSTEM) }
                        )

                        PanelTab.SYSTEM -> SystemIntelSection(
                            selectedTarget = state.selectedTarget,
                            sendState = state.sendState,
                            broadcastState = state.broadcastState,
                            bleCount = state.bleCount,
                            peerCount = state.peerCount,
                            localDeviceName = state.localDeviceName,
                            peerReceiverEnabled = state.peerReceiverEnabled,
                            hardwareStatus = state.hardwareStatus,
                            hapticsEnabled = state.hapticsEnabled,
                            incomingMessages = state.incomingMessages,
                            alerts = state.alerts,
                            timeFormatter = timeFormatter,
                            onCloseTarget = { onSelectTarget(null) },
                            onTogglePeerReceiver = onTogglePeerReceiver,
                            onSendVibration = onSendVibration,
                            onSendMessage = onSendMessage,
                            onBroadcastVibration = onBroadcastVibration,
                            onBroadcastMessage = onBroadcastMessage,
                            onClearInbox = onClearInbox,
                            onAlertAction = onAlertAction
                        )
                    }
                }
            }

            ActionDock(
                isScanning = state.isScanning,
                hasTargets = state.targets.isNotEmpty(),
                canManualWifiScan = state.isScanning && state.hardwareStatus.canScanWifi,
                onToggleRadar = onToggleRadar,
                onClearTargets = onClearTargets,
                onManualWifiScan = onManualWifiScan
            )
        }
    }
}

@Composable
private fun PanelHeader(
    isScanning: Boolean,
    hasWarning: Boolean,
    hapticsEnabled: Boolean,
    onToggleHaptics: () -> Unit
) {
    val badgeColor = when {
        isScanning -> RadarGreen
        hasWarning -> RadarAmber
        else -> RadarTextSecondary
    }
    val badgeText = when {
        isScanning -> stringResource(R.string.status_scanning)
        hasWarning -> stringResource(R.string.status_hw_warning)
        else -> stringResource(R.string.status_idle)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isScanning) RadarGreenContainer else RadarSurfaceElevated)
                .border(1.dp, if (isScanning) RadarGreen.copy(alpha = 0.7f) else RadarOutline, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Radar,
                contentDescription = null,
                tint = if (isScanning) RadarGreen else RadarTextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_title_full),
                style = MaterialTheme.typography.titleSmall,
                color = RadarTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.app_subtitle),
                style = MaterialTheme.typography.labelSmall,
                color = RadarTextMuted,
                maxLines = 1
            )
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(badgeColor.copy(alpha = 0.12f))
                .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
                .padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            )
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                maxLines = 1
            )
        }

        IconButton(
            onClick = onToggleHaptics,
            modifier = Modifier.testTag("toggle_haptics_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Vibration,
                contentDescription = stringResource(R.string.action_toggle_haptics),
                tint = if (hapticsEnabled) RadarGreen else RadarTextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun TelemetryRow(
    bleCount: Int,
    wifiCount: Int,
    peakRssi: Int?,
    updatedTime: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StatTile(
            label = stringResource(R.string.stat_ble_label),
            value = bleCount.toString(),
            accent = RadarBleRed,
            modifier = Modifier.weight(0.78f)
        )
        StatTile(
            label = stringResource(R.string.stat_wifi_label),
            value = wifiCount.toString(),
            accent = RadarWifiYellow,
            modifier = Modifier.weight(0.78f)
        )
        StatTile(
            label = stringResource(R.string.stat_peak_label),
            value = peakRssi?.let { "$it dBm" } ?: stringResource(R.string.stat_no_signal),
            accent = RadarGreen,
            modifier = Modifier.weight(1.15f)
        )
        StatTile(
            label = stringResource(R.string.stat_updated_label),
            value = updatedTime,
            accent = RadarCyan,
            modifier = Modifier.weight(1.18f)
        )
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(RadarSurfaceElevated)
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(7.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = RadarTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = RadarTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AlertBanner(
    alert: RadarAlert,
    extraCount: Int,
    onAction: (RadarAlertAction) -> Unit,
    onOpenSystemTab: () -> Unit
) {
    val accent = when (alert.severity) {
        RadarAlertSeverity.ERROR -> RadarError
        RadarAlertSeverity.WARNING -> RadarAmber
        RadarAlertSeverity.INFO -> RadarCyan
    }
    val icon = when (alert.severity) {
        RadarAlertSeverity.ERROR -> Icons.Filled.ErrorOutline
        RadarAlertSeverity.WARNING -> Icons.Filled.WarningAmber
        RadarAlertSeverity.INFO -> Icons.Filled.Info
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.10f))
            .border(1.dp, accent.copy(alpha = 0.48f), RoundedCornerShape(8.dp))
            .clickable(enabled = extraCount > 0, onClick = onOpenSystemTab)
            .padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = if (extraCount > 0) "${alert.message} (+$extraCount)" else alert.message,
            style = MaterialTheme.typography.bodySmall,
            color = RadarTextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp)
        )
        if (alert.action != RadarAlertAction.NONE && alert.actionLabel != null) {
            TextButton(
                onClick = { onAction(alert.action) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("alert_action_button")
            ) {
                Text(
                    text = alert.actionLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )
            }
        }
    }
}

@Composable
private fun TabBar(
    activeTab: PanelTab,
    signalCount: Int,
    inboxCount: Int,
    onSelectTab: (PanelTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(RadarSurfaceElevated)
            .border(1.dp, RadarOutline, RoundedCornerShape(8.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TabSegment(
            label = "${stringResource(R.string.tab_signals)} ($signalCount)",
            selected = activeTab == PanelTab.SIGNALS,
            onClick = { onSelectTab(PanelTab.SIGNALS) },
            modifier = Modifier
                .weight(1f)
                .testTag("tab_signals")
        )
        TabSegment(
            label = if (inboxCount > 0) "${stringResource(R.string.tab_intel)} · $inboxCount MSG" else stringResource(R.string.tab_intel),
            selected = activeTab == PanelTab.SYSTEM,
            onClick = { onSelectTab(PanelTab.SYSTEM) },
            modifier = Modifier
                .weight(1f)
                .testTag("tab_system")
        )
    }
}

@Composable
private fun TabSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) RadarGreenContainer else Color.Transparent,
        animationSpec = tween(180),
        label = "tab_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) RadarGreen else RadarTextSecondary,
        animationSpec = tween(180),
        label = "tab_fg"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(
                width = 1.dp,
                color = if (selected) RadarGreen.copy(alpha = 0.55f) else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.sp),
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun SignalsListSection(
    isScanning: Boolean,
    allCount: Int,
    bleCount: Int,
    peerCount: Int,
    wifiCount: Int,
    filter: SignalFilter,
    targets: List<RadarTarget>,
    selectedTargetId: String?,
    onSelectFilter: (SignalFilter) -> Unit,
    onSelectTarget: (String?) -> Unit,
    onOpenBroadcast: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterPill(
                label = "${stringResource(R.string.filter_all)} $allCount",
                selected = filter == SignalFilter.ALL,
                accent = RadarGreen,
                onClick = { onSelectFilter(SignalFilter.ALL) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("filter_all")
            )
            FilterPill(
                label = "${stringResource(R.string.filter_ble)} $bleCount",
                selected = filter == SignalFilter.BLE,
                accent = RadarBleRed,
                onClick = { onSelectFilter(SignalFilter.BLE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("filter_ble")
            )
            FilterPill(
                label = "${stringResource(R.string.filter_wifi)} $wifiCount",
                selected = filter == SignalFilter.WIFI,
                accent = RadarWifiYellow,
                onClick = { onSelectFilter(SignalFilter.WIFI) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("filter_wifi")
            )
        }

        if (bleCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(7.dp))
                    .background(RadarCyan.copy(alpha = 0.12f))
                    .border(1.dp, RadarCyan.copy(alpha = 0.55f), RoundedCornerShape(7.dp))
                    .clickable(onClick = onOpenBroadcast)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("quick_broadcast_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (peerCount > 0) "BROADCAST ALL · $peerCount PEER(S) READY" else "BROADCAST ALL · $bleCount BLE",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = RadarCyan,
                    maxLines = 1
                )
                Text(
                    text = "MSG / 10s VIB →",
                    style = MaterialTheme.typography.labelSmall,
                    color = RadarGreen
                )
            }
        }

        if (targets.isEmpty()) {
            EmptySignalsCard(
                isScanning = isScanning,
                hasOtherTypes = allCount > 0 && filter != SignalFilter.ALL
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("signals_list"),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                items(items = targets, key = { it.id }) { target ->
                    SignalRowCard(
                        target = target,
                        selected = target.id == selectedTargetId,
                        onClick = { onSelectTarget(target.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) accent.copy(alpha = 0.16f) else RadarSurfaceElevated)
            .border(
                width = 1.dp,
                color = if (selected) accent.copy(alpha = 0.72f) else RadarOutline,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (selected) accent else RadarTextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun SignalRowCard(
    target: RadarTarget,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = if (target.source == SignalSource.BLE) RadarBleRed else RadarWifiYellow
    val container = if (target.source == SignalSource.BLE) RadarBleRedContainer else RadarWifiYellowContainer
    val displayName = when {
        target.rawName.isNotBlank() -> target.rawName
        target.displaySubtitleVendor != null -> "${target.displaySubtitleVendor} Device"
        target.source == SignalSource.BLE -> stringResource(R.string.unnamed_ble)
        else -> stringResource(R.string.hidden_ssid)
    }
    val rawAddress = target.id.substringAfter(":")
    val subLine = buildString {
        append(rawAddress)
        if (target.source == SignalSource.BLE) {
            target.displaySubtitleVendor?.let {
                append(" · ")
                append(it)
            }
        } else {
            append(" · ")
            append(target.bandLabel.substringBefore(" ("))
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("signal_item_${target.source.name.lowercase()}"),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) RadarSurfaceHighlight else RadarSurfaceElevated,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                selected -> accent.copy(alpha = 0.9f)
                target.isRadarPeer -> RadarCyan.copy(alpha = 0.75f)
                else -> RadarOutline
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (target.isRadarPeer) RadarCyan.copy(alpha = 0.16f) else container)
                    .border(
                        1.dp,
                        if (target.isRadarPeer) RadarCyan else accent.copy(alpha = 0.55f),
                        RoundedCornerShape(6.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (target.source == SignalSource.BLE) Icons.Filled.Bluetooth else Icons.Filled.Wifi,
                    contentDescription = target.source.name,
                    tint = if (target.isRadarPeer) RadarCyan else accent,
                    modifier = Modifier.size(16.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (target.isUnnamed && target.displaySubtitleVendor == null) RadarTextSecondary else RadarTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (target.isRadarPeer) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(RadarCyan.copy(alpha = 0.2f))
                                .border(0.8.dp, RadarCyan, RoundedCornerShape(3.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "PEER",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                color = RadarCyan
                            )
                        }
                    }
                }
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = RadarTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "${target.rssi} dBm",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )
                Box(
                    modifier = Modifier
                        .width(46.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(RadarOutline)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(target.signalPercent / 100f)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptySignalsCard(
    isScanning: Boolean,
    hasOtherTypes: Boolean
) {
    val title = when {
        hasOtherTypes -> stringResource(R.string.empty_filter_title)
        isScanning -> stringResource(R.string.empty_signals_scanning_title)
        else -> stringResource(R.string.empty_signals_idle_title)
    }
    val body = when {
        hasOtherTypes -> stringResource(R.string.empty_filter_body)
        isScanning -> stringResource(R.string.empty_signals_scanning_body)
        else -> stringResource(R.string.empty_signals_idle_body)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(10.dp))
            .background(RadarSurfaceElevated.copy(alpha = 0.6f))
            .border(1.dp, RadarOutline, RoundedCornerShape(10.dp))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Radar,
                contentDescription = null,
                tint = if (isScanning) RadarGreen.copy(alpha = 0.75f) else RadarTextMuted,
                modifier = Modifier.size(30.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (isScanning) RadarGreen else RadarTextSecondary
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = RadarTextMuted
            )
        }
    }
}

@Composable
private fun SystemIntelSection(
    selectedTarget: RadarTarget?,
    sendState: SendResultState?,
    broadcastState: BroadcastStatusState,
    bleCount: Int,
    peerCount: Int,
    localDeviceName: String,
    peerReceiverEnabled: Boolean,
    hardwareStatus: HardwareStatus,
    hapticsEnabled: Boolean,
    incomingMessages: List<IncomingRadarMessage>,
    alerts: List<RadarAlert>,
    timeFormatter: SimpleDateFormat,
    onCloseTarget: () -> Unit,
    onTogglePeerReceiver: () -> Unit,
    onSendVibration: (RadarTarget) -> Unit,
    onSendMessage: (RadarTarget, String) -> Unit,
    onBroadcastVibration: () -> Unit,
    onBroadcastMessage: (String) -> Unit,
    onClearInbox: () -> Unit,
    onAlertAction: (RadarAlertAction) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (selectedTarget != null) {
            SelectedTargetCard(
                target = selectedTarget,
                sendState = sendState?.takeIf { it.targetId == selectedTarget.id },
                timeFormatter = timeFormatter,
                onClose = onCloseTarget,
                onSendVibration = { onSendVibration(selectedTarget) },
                onSendMessage = { text -> onSendMessage(selectedTarget, text) }
            )
        }

        // One-message Broadcast All (10s vibration) card
        BroadcastAllCard(
            bleCount = bleCount,
            peerCount = peerCount,
            broadcastState = broadcastState,
            onBroadcastVibration = onBroadcastVibration,
            onBroadcastMessage = onBroadcastMessage
        )

        // Peer Receiver Card (Broadcast this phone's name to receive real messages & vibrations)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = RadarSurfaceElevated,
            border = BorderStroke(
                1.dp,
                if (hardwareStatus.isAdvertisingPeer) RadarCyan.copy(alpha = 0.7f) else RadarOutline
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.peer_receiver_toggle),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (hardwareStatus.isAdvertisingPeer) RadarCyan else RadarTextSecondary
                    )
                    Text(
                        text = "${stringResource(R.string.peer_local_name_label)}: $localDeviceName",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = RadarTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = hardwareStatus.peerAdvertiseError ?: stringResource(R.string.peer_receiver_desc),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hardwareStatus.peerAdvertiseError != null) RadarAmber else RadarTextMuted
                    )
                }
                Switch(
                    checked = peerReceiverEnabled,
                    onCheckedChange = { onTogglePeerReceiver() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = RadarOnGreen,
                        checkedTrackColor = RadarCyan,
                        uncheckedThumbColor = RadarTextSecondary,
                        uncheckedTrackColor = RadarSurfacePanel
                    ),
                    modifier = Modifier.testTag("peer_receiver_switch")
                )
            }
        }

        // Incoming Real Alerts & Messages Inbox
        if (incomingMessages.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = RadarSurfaceElevated,
                border = BorderStroke(1.dp, RadarCyan.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MarkEmailUnread,
                                contentDescription = null,
                                tint = RadarCyan,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "${stringResource(R.string.peer_inbox_header)} (${incomingMessages.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = RadarCyan
                            )
                        }
                        TextButton(
                            onClick = onClearInbox,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "CLEAR",
                                style = MaterialTheme.typography.labelSmall,
                                color = RadarTextSecondary
                            )
                        }
                    }
                    incomingMessages.take(8).forEach { msg ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(RadarSurfacePanel)
                                .border(1.dp, RadarOutline, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = msg.senderName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = RadarGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = timeFormatter.format(Date(msg.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RadarTextMuted
                                )
                            }
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = RadarTextPrimary
                            )
                        }
                    }
                }
            }
        }

        // Hardware Readiness Matrix
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = RadarSurfaceElevated,
            border = BorderStroke(1.dp, RadarOutline)
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.intel_hardware_header),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = RadarGreen
                )
                HardwareStatusRow(
                    icon = Icons.Filled.Bluetooth,
                    label = stringResource(R.string.hw_bluetooth),
                    status = when {
                        !hardwareStatus.isBluetoothSupported -> stringResource(R.string.hw_unsupported)
                        hardwareStatus.isBluetoothEnabled -> stringResource(R.string.hw_ok)
                        else -> stringResource(R.string.hw_off)
                    },
                    ok = hardwareStatus.isBluetoothSupported && hardwareStatus.isBluetoothEnabled
                )
                HardwareStatusRow(
                    icon = Icons.Filled.Vibration,
                    label = stringResource(R.string.hw_advertiser),
                    status = when {
                        hardwareStatus.isAdvertisingPeer -> stringResource(R.string.hw_ok)
                        !hardwareStatus.hasBleAdvertisePermission -> stringResource(R.string.hw_denied)
                        else -> stringResource(R.string.hw_muted)
                    },
                    ok = hardwareStatus.isAdvertisingPeer
                )
                HardwareStatusRow(
                    icon = Icons.Filled.Wifi,
                    label = stringResource(R.string.hw_wifi),
                    status = when {
                        !hardwareStatus.isWifiSupported -> stringResource(R.string.hw_unsupported)
                        hardwareStatus.isWifiEnabled -> stringResource(R.string.hw_ok)
                        else -> stringResource(R.string.hw_off)
                    },
                    ok = hardwareStatus.isWifiSupported && hardwareStatus.isWifiEnabled
                )
                HardwareStatusRow(
                    icon = Icons.Filled.LocationOn,
                    label = stringResource(R.string.hw_location),
                    status = if (hardwareStatus.isLocationEnabled) stringResource(R.string.hw_ok) else stringResource(R.string.hw_off),
                    ok = hardwareStatus.isLocationEnabled
                )
                HardwareStatusRow(
                    icon = Icons.Filled.Security,
                    label = stringResource(R.string.hw_permissions),
                    status = if (hardwareStatus.hasAllCorePermissions) stringResource(R.string.hw_granted) else stringResource(R.string.hw_denied),
                    ok = hardwareStatus.hasAllCorePermissions
                )
                HardwareStatusRow(
                    icon = Icons.Filled.Vibration,
                    label = stringResource(R.string.hw_haptics),
                    status = if (hapticsEnabled) stringResource(R.string.hw_enabled) else stringResource(R.string.hw_muted),
                    ok = hapticsEnabled
                )
            }
        }

        if (alerts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                alerts.forEach { alert ->
                    AlertBanner(
                        alert = alert,
                        extraCount = 0,
                        onAction = onAlertAction,
                        onOpenSystemTab = {}
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = RadarSurfaceElevated.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, RadarOutline)
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.intel_note_header),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = RadarCyan
                )
                Text(
                    text = stringResource(R.string.intel_note_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = RadarTextSecondary
                )
                Text(
                    text = stringResource(R.string.peer_note_compat),
                    style = MaterialTheme.typography.bodySmall,
                    color = RadarTextMuted
                )
            }
        }
    }
}

@Composable
private fun SelectedTargetCard(
    target: RadarTarget,
    sendState: SendResultState?,
    timeFormatter: SimpleDateFormat,
    onClose: () -> Unit,
    onSendVibration: () -> Unit,
    onSendMessage: (String) -> Unit
) {
    val accent = if (target.source == SignalSource.BLE) RadarBleRed else RadarWifiYellow
    val glow = if (target.source == SignalSource.BLE) RadarBleRedGlow else RadarWifiYellowGlow
    val displayName = when {
        target.rawName.isNotBlank() -> target.rawName
        target.displaySubtitleVendor != null -> "${target.displaySubtitleVendor} Device"
        target.source == SignalSource.BLE -> stringResource(R.string.unnamed_ble)
        else -> stringResource(R.string.hidden_ssid)
    }

    var messageDraft by remember(target.id) { mutableStateOf("") }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("selected_target_card"),
        shape = RoundedCornerShape(10.dp),
        color = RadarSurfaceHighlight,
        border = BorderStroke(1.dp, if (target.isRadarPeer) RadarCyan else accent.copy(alpha = 0.78f))
    ) {
        Column(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.intel_selected_header),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = glow
                        )
                        if (target.isRadarPeer) {
                            Text(
                                text = stringResource(R.string.detail_peer_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = RadarCyan
                            )
                        }
                    }
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = RadarTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close_detail),
                        tint = RadarTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            DetailRow(stringResource(R.string.detail_type), if (target.source == SignalSource.BLE) "Bluetooth LE" else "Wi-Fi Access Point")
            DetailRow(
                stringResource(R.string.detail_device_name),
                when {
                    target.rawName.isNotBlank() -> target.rawName
                    target.displaySubtitleVendor != null -> "${target.displaySubtitleVendor} (name hidden)"
                    target.source == SignalSource.BLE -> stringResource(R.string.unnamed_ble)
                    else -> stringResource(R.string.hidden_ssid)
                }
            )
            DetailRow(stringResource(R.string.detail_id), target.id.substringAfter(":"))
            target.displaySubtitleVendor?.let {
                DetailRow(stringResource(R.string.detail_manufacturer), it)
            }
            DetailRow(stringResource(R.string.detail_rssi), "${target.rssi} dBm (${target.signalPercent}%)")
            DetailRow(stringResource(R.string.detail_quality), target.linkTier)
            DetailRow(stringResource(R.string.detail_azimuth), "${target.azimuthDegrees.toInt()}° (hash)")
            DetailRow(stringResource(R.string.detail_band), target.bandLabel)
            target.capabilities?.let {
                DetailRow(stringResource(R.string.detail_security), it)
                if (target.source == SignalSource.WIFI) {
                    Text(
                        text = "Passwords are protected by Android OS and cannot be read by apps.",
                        style = MaterialTheme.typography.labelSmall,
                        color = RadarTextMuted,
                        modifier = Modifier.padding(end = 6.dp, top = 2.dp)
                    )
                }
            }
            target.txPowerDbm?.let {
                DetailRow(stringResource(R.string.detail_tx_power), "$it dBm")
            }
            target.isConnectable?.let {
                DetailRow(stringResource(R.string.detail_connectable), if (it) "YES" else "NO")
            }
            DetailRow(stringResource(R.string.detail_last_seen), timeFormatter.format(Date(target.lastSeenMs)))

            // Real BLE GATT Message & Vibration composer
            if (target.source == SignalSource.BLE) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(RadarSurfacePanel)
                        .border(1.dp, if (target.isRadarPeer) RadarCyan.copy(alpha = 0.6f) else RadarOutline, RoundedCornerShape(8.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.peer_section_header),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (target.isRadarPeer) RadarCyan else RadarGreen
                    )

                    OutlinedTextField(
                        value = messageDraft,
                        onValueChange = { if (it.length <= 120) messageDraft = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.peer_msg_placeholder),
                                style = MaterialTheme.typography.bodySmall,
                                color = RadarTextMuted
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = RadarTextPrimary),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RadarCyan,
                            unfocusedBorderColor = RadarOutline,
                            cursorColor = RadarGreen
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("peer_message_input")
                    )

                    val isSending = sendState?.isSending == true
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = onSendVibration,
                            enabled = !isSending,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RadarAmber,
                                contentColor = RadarOnGreen
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(7.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("send_vibration_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Vibration,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.peer_action_vibrate),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1
                            )
                        }
                        Button(
                            onClick = {
                                onSendMessage(messageDraft)
                                messageDraft = ""
                            },
                            enabled = !isSending && messageDraft.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RadarCyan,
                                contentColor = RadarOnGreen
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(7.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("send_message_button")
                        ) {
                            if (isSending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = RadarOnGreen
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(if (isSending) R.string.peer_sending else R.string.peer_action_send),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1
                            )
                        }
                    }

                    if (sendState?.message != null) {
                        val statusColor = when (sendState.isSuccess) {
                            true -> RadarGreen
                            false -> RadarAmber
                            null -> RadarCyan
                        }
                        Text(
                            text = sendState.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BroadcastAllCard(
    bleCount: Int,
    peerCount: Int,
    broadcastState: BroadcastStatusState,
    onBroadcastVibration: () -> Unit,
    onBroadcastMessage: (String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    val isBusy = broadcastState.isBroadcasting

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("broadcast_all_card"),
        shape = RoundedCornerShape(10.dp),
        color = RadarSurfaceElevated,
        border = BorderStroke(1.dp, if (peerCount > 0) RadarCyan.copy(alpha = 0.72f) else RadarOutline)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.peer_broadcast_header),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = RadarCyan
                )
                Text(
                    text = if (peerCount > 0) "$peerCount PEER · $bleCount BLE" else "$bleCount BLE",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (peerCount > 0) RadarGreen else RadarTextMuted
                )
            }

            OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 120) draft = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.peer_broadcast_placeholder),
                        style = MaterialTheme.typography.bodySmall,
                        color = RadarTextMuted
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = RadarTextPrimary),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = RadarCyan,
                    unfocusedBorderColor = RadarOutline,
                    cursorColor = RadarGreen
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("broadcast_message_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onBroadcastVibration,
                    enabled = !isBusy && bleCount > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RadarAmber,
                        contentColor = RadarOnGreen
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(7.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("broadcast_vibrate_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Vibration,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.peer_broadcast_vibrate),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }

                Button(
                    onClick = {
                        onBroadcastMessage(draft)
                        draft = ""
                    },
                    enabled = !isBusy && bleCount > 0 && draft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RadarGreen,
                        contentColor = RadarOnGreen
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(7.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("broadcast_send_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = RadarOnGreen
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(if (isBusy) R.string.peer_sending else R.string.peer_broadcast_send),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
            }

            if (broadcastState.summary != null) {
                val color = when {
                    broadcastState.isBroadcasting -> RadarCyan
                    broadcastState.deliveredCount > 0 -> RadarGreen
                    else -> RadarAmber
                }
                Text(
                    text = broadcastState.summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = color
                )
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = RadarTextMuted
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = RadarTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HardwareStatusRow(
    icon: ImageVector,
    label: String,
    status: String,
    ok: Boolean
) {
    val color = if (ok) RadarGreen else RadarAmber
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = RadarTextPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = color
        )
    }
}

@Composable
private fun ActionDock(
    isScanning: Boolean,
    hasTargets: Boolean,
    canManualWifiScan: Boolean,
    onToggleRadar: () -> Unit,
    onClearTargets: () -> Unit,
    onManualWifiScan: () -> Unit
) {
    val buttonShape = remember { CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 4.dp, bottomStart = 4.dp) }
    val bgBrush = if (isScanning) {
        Brush.horizontalGradient(listOf(Color(0xFFD61F38), RadarBleRed))
    } else {
        Brush.horizontalGradient(listOf(RadarGreenSoft, RadarGreen))
    }
    val borderColor = if (isScanning) RadarBleRedGlow else Color(0xFF8CFFBA)
    val contentColor = if (isScanning) RadarOnRed else RadarOnGreen

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (canManualWifiScan) {
            Surface(
                modifier = Modifier
                    .size(54.dp)
                    .clickable(onClick = onManualWifiScan)
                    .testTag("manual_wifi_scan_button"),
                shape = RoundedCornerShape(10.dp),
                color = RadarSurfaceElevated,
                border = BorderStroke(1.dp, RadarWifiYellow.copy(alpha = 0.5f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.action_rescan_wifi),
                        tint = RadarWifiYellow,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        if (hasTargets) {
            Surface(
                modifier = Modifier
                    .size(54.dp)
                    .clickable(onClick = onClearTargets)
                    .testTag("clear_targets_button"),
                shape = RoundedCornerShape(10.dp),
                color = RadarSurfaceElevated,
                border = BorderStroke(1.dp, RadarOutline)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = stringResource(R.string.action_clear_targets),
                        tint = RadarTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Button(
            onClick = onToggleRadar,
            shape = buttonShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = contentColor
            ),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .background(bgBrush, buttonShape)
                .border(1.5.dp, borderColor, buttonShape)
                .testTag("radar_toggle_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isScanning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(
                        if (isScanning) R.string.action_stop_radar else R.string.action_start_radar
                    ),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 16.sp,
                        letterSpacing = 2.sp
                    ),
                    color = contentColor
                )
            }
        }
    }
}
