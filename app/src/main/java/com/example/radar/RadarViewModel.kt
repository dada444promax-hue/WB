package com.example.radar

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RadarViewModel(application: Application) : AndroidViewModel(application), RadarScannerListener {

    private companion object {
        const val WIFI_SCAN_INTERVAL_MS = 30_000L
        const val PRUNE_INTERVAL_MS = 5_000L
        const val BLE_STALE_MS = 35_000L
        const val WIFI_STALE_MS = 120_000L
        const val HAPTIC_COOLDOWN_MS = 900L
    }

    private val _uiState = MutableStateFlow(RadarUiState())
    val uiState: StateFlow<RadarUiState> = _uiState.asStateFlow()

    private val targetMap = linkedMapOf<String, RadarTarget>()
    private val scanner = RadarScannerManager(application, this)

    private var wifiLoopJob: Job? = null
    private var pruneJob: Job? = null
    private var userWantsScanning = false
    private var lastHapticMs = 0L

    init {
        scanner.registerStateMonitor()
        refreshHardwareStatus()
    }

    fun refreshHardwareStatus() {
        val status = scanner.readHardwareStatus()
        _uiState.update { current ->
            val merged = status.copy(
                isWifiThrottled = current.hardwareStatus.isWifiThrottled,
                bluetoothScanError = current.hardwareStatus.bluetoothScanError,
                wifiScanError = current.hardwareStatus.wifiScanError
            )
            current.copy(
                hardwareStatus = merged,
                alerts = buildAlerts(merged, current.permissionPermanentlyDenied)
            )
        }
        // If user already pressed START and just enabled a radio or permission, bring it online
        if (userWantsScanning && !_uiState.value.isPausedInBackground) {
            syncActiveScanners()
        }
    }

    fun onPermissionsResult(grantedAll: Boolean, permanentlyDenied: Boolean) {
        _uiState.update { it.copy(permissionPermanentlyDenied = permanentlyDenied) }
        refreshHardwareStatus()
        if (userWantsScanning || grantedAll) {
            if (_uiState.value.hardwareStatus.hasAllCorePermissions ||
                _uiState.value.hardwareStatus.hasBleScanPermission ||
                _uiState.value.hardwareStatus.hasWifiScanPermission
            ) {
                startRadar()
            }
        }
    }

    fun startRadar() {
        userWantsScanning = true
        val status = scanner.readHardwareStatus()
        _uiState.update { current ->
            val updatedHw = status.copy(
                bluetoothScanError = null,
                wifiScanError = null
            )
            current.copy(
                isScanning = updatedHw.hasBleScanPermission || updatedHw.hasWifiScanPermission,
                isPausedInBackground = false,
                hardwareStatus = updatedHw,
                alerts = buildAlerts(updatedHw, current.permissionPermanentlyDenied)
            )
        }
        if (_uiState.value.hapticsEnabled) {
            scanner.pulseDetectionHaptic(strong = true)
        }
        syncActiveScanners()
    }

    fun stopRadar() {
        userWantsScanning = false
        wifiLoopJob?.cancel()
        wifiLoopJob = null
        pruneJob?.cancel()
        pruneJob = null
        scanner.stopAll()
        _uiState.update { current ->
            val cleanedHw = scanner.readHardwareStatus().copy(
                isWifiThrottled = false,
                bluetoothScanError = null,
                wifiScanError = null
            )
            current.copy(
                isScanning = false,
                isPausedInBackground = false,
                hardwareStatus = cleanedHw,
                alerts = buildAlerts(cleanedHw, current.permissionPermanentlyDenied)
            )
        }
        if (_uiState.value.hapticsEnabled) {
            scanner.pulseDetectionHaptic(strong = false)
        }
    }

    /**
     * Stops radio scanning when the app leaves the foreground to conserve battery.
     */
    fun onAppBackground() {
        if (!userWantsScanning) return
        wifiLoopJob?.cancel()
        wifiLoopJob = null
        pruneJob?.cancel()
        pruneJob = null
        scanner.stopAll()
        _uiState.update { it.copy(isScanning = false, isPausedInBackground = true) }
    }

    /**
     * Resumes active scanning when returning to foreground if user left radar armed.
     */
    fun onAppForeground() {
        refreshHardwareStatus()
        if (userWantsScanning) {
            _uiState.update { it.copy(isScanning = true, isPausedInBackground = false) }
            syncActiveScanners()
        }
    }

    fun triggerManualWifiScan() {
        if (!userWantsScanning) return
        scanner.triggerWifiScan()
    }

    fun setFilter(filter: SignalFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun setTab(tab: PanelTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectTarget(targetId: String?) {
        _uiState.update { current ->
            val nextId = if (targetId != null && targetId == current.selectedTargetId) null else targetId
            current.copy(
                selectedTargetId = nextId,
                activeTab = if (nextId != null) PanelTab.SYSTEM else current.activeTab
            )
        }
        if (targetId != null && _uiState.value.hapticsEnabled) {
            scanner.pulseDetectionHaptic(strong = false)
        }
    }

    fun clearTargets() {
        synchronized(targetMap) {
            targetMap.clear()
        }
        _uiState.update {
            it.copy(
                targets = emptyList(),
                selectedTargetId = null,
                lastScanUpdateMs = null
            )
        }
    }

    fun toggleHaptics() {
        val next = !_uiState.value.hapticsEnabled
        _uiState.update { it.copy(hapticsEnabled = next) }
        if (next) {
            scanner.pulseDetectionHaptic(strong = false)
        }
    }

    private fun syncActiveScanners() {
        val status = scanner.readHardwareStatus()
        if (status.canScanBle) {
            scanner.startBleScan()
        } else {
            scanner.stopBleScan()
        }

        if (status.canScanWifi) {
            scanner.registerWifiReceiver()
            startWifiLoop()
        } else {
            wifiLoopJob?.cancel()
            wifiLoopJob = null
            scanner.unregisterWifiReceiver()
        }

        startPruneLoop()
        _uiState.update { current ->
            val activeAny = status.canScanBle || status.canScanWifi
            current.copy(
                isScanning = activeAny || (userWantsScanning && status.hasAllCorePermissions),
                hardwareStatus = status.copy(
                    isWifiThrottled = current.hardwareStatus.isWifiThrottled,
                    bluetoothScanError = current.hardwareStatus.bluetoothScanError,
                    wifiScanError = current.hardwareStatus.wifiScanError
                ),
                alerts = buildAlerts(
                    status.copy(
                        isWifiThrottled = current.hardwareStatus.isWifiThrottled,
                        bluetoothScanError = current.hardwareStatus.bluetoothScanError,
                        wifiScanError = current.hardwareStatus.wifiScanError
                    ),
                    current.permissionPermanentlyDenied
                )
            )
        }
    }

    private fun startWifiLoop() {
        if (wifiLoopJob?.isActive == true) return
        wifiLoopJob = viewModelScope.launch {
            while (isActive && userWantsScanning) {
                scanner.triggerWifiScan()
                delay(WIFI_SCAN_INTERVAL_MS)
            }
        }
    }

    private fun startPruneLoop() {
        if (pruneJob?.isActive == true) return
        pruneJob = viewModelScope.launch {
            while (isActive && userWantsScanning) {
                delay(PRUNE_INTERVAL_MS)
                val now = System.currentTimeMillis()
                var changed = false
                synchronized(targetMap) {
                    val iterator = targetMap.entries.iterator()
                    while (iterator.hasNext()) {
                        val target = iterator.next().value
                        val maxAge = if (target.source == SignalSource.BLE) BLE_STALE_MS else WIFI_STALE_MS
                        if (now - target.lastSeenMs > maxAge) {
                            iterator.remove()
                            changed = true
                        }
                    }
                }
                if (changed) {
                    publishTargets(now)
                }
            }
        }
    }

    override fun onBleTargetDetected(target: RadarTarget) {
        val isNew: Boolean
        synchronized(targetMap) {
            val existing = targetMap[target.id]
            isNew = existing == null
            val mergedName = if (target.rawName.isNotBlank()) target.rawName else existing?.rawName.orEmpty()
            val updated = target.copy(
                rawName = mergedName,
                isUnnamed = mergedName.isBlank()
            )
            targetMap[target.id] = updated
        }
        if (isNew) {
            maybePulseNewTarget()
        }
        publishTargets(target.lastSeenMs)
    }

    override fun onWifiResultsUpdated(targets: List<RadarTarget>, isFreshUpdate: Boolean) {
        var foundNew = false
        val now = System.currentTimeMillis()
        synchronized(targetMap) {
            for (ap in targets) {
                if (!targetMap.containsKey(ap.id)) {
                    foundNew = true
                }
                targetMap[ap.id] = ap
            }
        }
        if (foundNew && isFreshUpdate) {
            maybePulseNewTarget()
        }
        if (targets.isNotEmpty() || isFreshUpdate) {
            publishTargets(now)
        }
    }

    override fun onHardwareStateChanged() {
        refreshHardwareStatus()
    }

    override fun onBleError(message: String?) {
        _uiState.update { current ->
            val hw = current.hardwareStatus.copy(bluetoothScanError = message)
            current.copy(
                hardwareStatus = hw,
                alerts = buildAlerts(hw, current.permissionPermanentlyDenied)
            )
        }
    }

    override fun onWifiError(message: String?) {
        _uiState.update { current ->
            val hw = current.hardwareStatus.copy(wifiScanError = message)
            current.copy(
                hardwareStatus = hw,
                alerts = buildAlerts(hw, current.permissionPermanentlyDenied)
            )
        }
    }

    override fun onWifiThrottleChanged(isThrottled: Boolean) {
        _uiState.update { current ->
            val hw = current.hardwareStatus.copy(isWifiThrottled = isThrottled)
            current.copy(
                hardwareStatus = hw,
                alerts = buildAlerts(hw, current.permissionPermanentlyDenied)
            )
        }
    }

    override fun onWifiScanTriggered(timestampMs: Long) {
        _uiState.update { it.copy(lastWifiTriggerMs = timestampMs) }
    }

    private fun maybePulseNewTarget() {
        if (!_uiState.value.hapticsEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastHapticMs >= HAPTIC_COOLDOWN_MS) {
            lastHapticMs = now
            scanner.pulseDetectionHaptic(strong = false)
        }
    }

    private fun publishTargets(timestampMs: Long) {
        val sorted = synchronized(targetMap) {
            targetMap.values.sortedWith(
                compareByDescending<RadarTarget> { it.rssi }
                    .thenBy { it.source.ordinal }
                    .thenBy { it.id }
            )
        }
        _uiState.update { current ->
            val selectedStillExists = current.selectedTargetId != null &&
                sorted.any { it.id == current.selectedTargetId }
            current.copy(
                targets = sorted,
                selectedTargetId = if (selectedStillExists) current.selectedTargetId else null,
                lastScanUpdateMs = timestampMs
            )
        }
    }

    private fun buildAlerts(
        hw: HardwareStatus,
        permanentlyDenied: Boolean
    ): List<RadarAlert> {
        val list = mutableListOf<RadarAlert>()

        if (!hw.hasBleScanPermission || !hw.hasWifiScanPermission) {
            list += RadarAlert(
                id = "perm",
                message = if (permanentlyDenied) {
                    "Permissions permanently denied. Enable Bluetooth, Wi-Fi, and Location in App Settings."
                } else {
                    "Grant Bluetooth, Wi-Fi, and Location access to scan real nearby signals."
                },
                severity = RadarAlertSeverity.WARNING,
                action = if (permanentlyDenied) RadarAlertAction.OPEN_APP_SETTINGS else RadarAlertAction.REQUEST_PERMISSIONS,
                actionLabel = if (permanentlyDenied) "SETTINGS" else "GRANT"
            )
        }

        if (!hw.isBluetoothSupported) {
            list += RadarAlert(
                id = "bt_unsup",
                message = "Bluetooth LE hardware unavailable on this device.",
                severity = RadarAlertSeverity.ERROR
            )
        } else if (!hw.isBluetoothEnabled) {
            list += RadarAlert(
                id = "bt_off",
                message = "Bluetooth is disabled. Enable it to detect BLE devices.",
                severity = RadarAlertSeverity.ERROR,
                action = RadarAlertAction.ENABLE_BLUETOOTH,
                actionLabel = "ENABLE BT"
            )
        }

        if (!hw.isWifiSupported) {
            list += RadarAlert(
                id = "wifi_unsup",
                message = "Wi-Fi hardware unavailable on this device.",
                severity = RadarAlertSeverity.ERROR
            )
        } else if (!hw.isWifiEnabled) {
            list += RadarAlert(
                id = "wifi_off",
                message = "Wi-Fi is disabled. Turn it on to detect access points.",
                severity = RadarAlertSeverity.WARNING,
                action = RadarAlertAction.OPEN_WIFI_SETTINGS,
                actionLabel = "WI-FI"
            )
        } else if (!hw.isLocationEnabled && hw.hasWifiScanPermission) {
            list += RadarAlert(
                id = "loc_off",
                message = "Location is off. Android requires it for Wi-Fi scan results.",
                severity = RadarAlertSeverity.WARNING,
                action = RadarAlertAction.OPEN_LOCATION_SETTINGS,
                actionLabel = "LOCATION"
            )
        }

        if (hw.bluetoothScanError != null) {
            list += RadarAlert(
                id = "bt_err",
                message = hw.bluetoothScanError,
                severity = RadarAlertSeverity.ERROR
            )
        }

        if (hw.isWifiThrottled && userWantsScanning && hw.canScanWifi) {
            list += RadarAlert(
                id = "wifi_throttle",
                message = "Wi-Fi active scan throttled by Android · Showing latest cached APs.",
                severity = RadarAlertSeverity.INFO
            )
        } else if (hw.wifiScanError != null && hw.canScanWifi) {
            list += RadarAlert(
                id = "wifi_err",
                message = hw.wifiScanError,
                severity = RadarAlertSeverity.WARNING
            )
        }

        return list
    }

    override fun onCleared() {
        wifiLoopJob?.cancel()
        pruneJob?.cancel()
        scanner.release()
        super.onCleared()
    }
}
