package com.example.radar

import androidx.compose.runtime.Immutable
import kotlin.math.abs

enum class SignalSource {
    BLE,
    WIFI
}

enum class SignalFilter {
    ALL,
    BLE,
    WIFI
}

enum class PanelTab {
    SIGNALS,
    SYSTEM
}

enum class RadarAlertAction {
    NONE,
    REQUEST_PERMISSIONS,
    OPEN_APP_SETTINGS,
    ENABLE_BLUETOOTH,
    OPEN_WIFI_SETTINGS,
    OPEN_LOCATION_SETTINGS
}

enum class RadarAlertSeverity {
    INFO,
    WARNING,
    ERROR
}

@Immutable
data class RadarAlert(
    val id: String,
    val message: String,
    val severity: RadarAlertSeverity,
    val action: RadarAlertAction = RadarAlertAction.NONE,
    val actionLabel: String? = null
)

@Immutable
data class IncomingRadarMessage(
    val id: String,
    val senderName: String,
    val senderAddress: String,
    val text: String,
    val isVibrationOnly: Boolean,
    val timestampMs: Long,
    val vibrationDurationSec: Int = 10
)

@Immutable
data class SendResultState(
    val targetId: String,
    val isSending: Boolean = false,
    val isSuccess: Boolean? = null,
    val message: String? = null
)

@Immutable
data class BroadcastStatusState(
    val isBroadcasting: Boolean = false,
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val deliveredCount: Int = 0,
    val skippedCount: Int = 0,
    val summary: String? = null
)

@Immutable
data class RadarTarget(
    val id: String,
    val rawName: String,
    val isUnnamed: Boolean,
    val source: SignalSource,
    val rssi: Int,
    val azimuthDegrees: Float,
    val lastSeenMs: Long,
    val frequencyMhz: Int? = null,
    val capabilities: String? = null,
    val txPowerDbm: Int? = null,
    val isConnectable: Boolean? = null,
    val serviceUuidCount: Int = 0,
    val manufacturerName: String? = null,
    val deviceTypeLabel: String? = null,
    val isRadarPeer: Boolean = false,
    val isClassicBt: Boolean = false
) {
    /**
     * Maps real RSSI (dBm) onto radial normalized distance from center (0 = center, 1 = outer ring).
     * Stronger signals appear closer to center; weak signals appear near the outer perimeter.
     */
    val normalizedDistance: Float
        get() {
            val clamped = rssi.coerceIn(-100, -30)
            val fraction = (-30 - clamped).toFloat() / 70f
            return (0.12f + fraction * 0.80f).coerceIn(0.12f, 0.92f)
        }

    val signalPercent: Int
        get() = (((rssi.coerceIn(-100, -35) + 100) / 65f) * 100f).toInt().coerceIn(0, 100)

    val linkTier: String
        get() = when {
            rssi >= -50 -> "EXCELLENT"
            rssi >= -65 -> "STRONG"
            rssi >= -78 -> "MODERATE"
            rssi >= -88 -> "WEAK"
            else -> "FAINT"
        }

    val displaySubtitleVendor: String?
        get() = listOfNotNull(manufacturerName, deviceTypeLabel)
            .distinct()
            .joinToString(" · ")
            .ifBlank { null }

    val bandLabel: String
        get() = when (source) {
            SignalSource.BLE -> if (isClassicBt) "BT Classic + BLE" else "2.4 GHz BLE"
            SignalSource.WIFI -> {
                val freq = frequencyMhz ?: return "WI-FI"
                when {
                    freq in 2400..2500 -> "2.4 GHz ($freq MHz)"
                    freq in 4900..5925 -> "5 GHz ($freq MHz)"
                    freq >= 5925 -> "6 GHz ($freq MHz)"
                    else -> "$freq MHz"
                }
            }
        }
}

@Immutable
data class HardwareStatus(
    val isBluetoothSupported: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val isWifiSupported: Boolean = true,
    val isWifiEnabled: Boolean = false,
    val isLocationEnabled: Boolean = false,
    val hasBleScanPermission: Boolean = false,
    val hasBleConnectPermission: Boolean = false,
    val hasBleAdvertisePermission: Boolean = false,
    val hasWifiScanPermission: Boolean = false,
    val isAdvertisingPeer: Boolean = false,
    val isWifiThrottled: Boolean = false,
    val bluetoothScanError: String? = null,
    val wifiScanError: String? = null,
    val peerAdvertiseError: String? = null
) {
    val hasAllCorePermissions: Boolean
        get() = hasBleScanPermission && hasWifiScanPermission && hasBleConnectPermission

    val canScanBle: Boolean
        get() = isBluetoothSupported && isBluetoothEnabled && hasBleScanPermission

    val canScanWifi: Boolean
        get() = isWifiSupported && isWifiEnabled && hasWifiScanPermission && isLocationEnabled

    val canAdvertisePeer: Boolean
        get() = isBluetoothSupported && isBluetoothEnabled && hasBleAdvertisePermission && hasBleConnectPermission
}

@Immutable
data class RadarUiState(
    val isScanning: Boolean = false,
    val isPausedInBackground: Boolean = false,
    val targets: List<RadarTarget> = emptyList(),
    val selectedTargetId: String? = null,
    val filter: SignalFilter = SignalFilter.ALL,
    val activeTab: PanelTab = PanelTab.SIGNALS,
    val lastScanUpdateMs: Long? = null,
    val lastWifiTriggerMs: Long? = null,
    val hapticsEnabled: Boolean = true,
    val peerReceiverEnabled: Boolean = true,
    val localDeviceName: String = "",
    val latestIncomingAlert: IncomingRadarMessage? = null,
    val incomingMessages: List<IncomingRadarMessage> = emptyList(),
    val sendState: SendResultState? = null,
    val broadcastState: BroadcastStatusState = BroadcastStatusState(),
    val permissionPermanentlyDenied: Boolean = false,
    val hardwareStatus: HardwareStatus = HardwareStatus(),
    val alerts: List<RadarAlert> = emptyList()
) {
    val bleCount: Int
        get() = targets.count { it.source == SignalSource.BLE }

    val peerCount: Int
        get() = targets.count { it.isRadarPeer }

    val wifiCount: Int
        get() = targets.count { it.source == SignalSource.WIFI }

    val peakRssi: Int?
        get() = targets.maxOfOrNull { it.rssi }

    val filteredTargets: List<RadarTarget>
        get() = when (filter) {
            SignalFilter.ALL -> targets
            SignalFilter.BLE -> targets.filter { it.source == SignalSource.BLE }
            SignalFilter.WIFI -> targets.filter { it.source == SignalSource.WIFI }
        }

    val selectedTarget: RadarTarget?
        get() = targets.firstOrNull { it.id == selectedTargetId }
}

/**
 * Computes a deterministic, stable virtual azimuth (0..360 deg) from a hardware address or BSSID.
 * Ensures real targets stay anchored at a consistent bearing instead of jumping randomly.
 */
fun deterministicAzimuth(seed: String): Float {
    var hash = 0x811c9dc5.toInt()
    for (ch in seed) {
        hash = hash xor ch.code
        hash *= 0x01000193
    }
    val positive = abs(hash.toLong())
    return (positive % 3600L) / 10f
}
