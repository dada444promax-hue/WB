package com.example.radar

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.wifi.ScanResult as WifiScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

interface RadarScannerListener {
    fun onBleTargetDetected(target: RadarTarget)
    fun onWifiResultsUpdated(targets: List<RadarTarget>, isFreshUpdate: Boolean)
    fun onHardwareStateChanged()
    fun onBleError(message: String?)
    fun onWifiError(message: String?)
    fun onWifiThrottleChanged(isThrottled: Boolean)
    fun onWifiScanTriggered(timestampMs: Long)
}

/**
 * Encapsulates real Android BluetoothLeScanner, WifiManager, system state receivers,
 * and subtle tactile vibration alerts. Never generates simulated or mock signals.
 */
class RadarScannerManager(
    context: Context,
    private val listener: RadarScannerListener
) {
    private val appContext = context.applicationContext
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(BluetoothManager::class.java)
    private val wifiManager: WifiManager? =
        appContext.getSystemService(WifiManager::class.java)
    private val locationManager: LocationManager? =
        appContext.getSystemService(LocationManager::class.java)

    private var activeBleScanner: BluetoothLeScanner? = null
    private var isBleScanning = false
    private var isWifiReceiverRegistered = false
    private var isStateReceiverRegistered = false

    private val bleScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleBleResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (result in results) {
                handleBleResult(result)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            isBleScanning = false
            val message = when (errorCode) {
                SCAN_FAILED_ALREADY_STARTED -> "BLE scan already active."
                SCAN_FAILED_APPLICATION_REGISTRATION_FAILED -> "BLE scanner registration failed. Try restarting Bluetooth."
                SCAN_FAILED_INTERNAL_ERROR -> "Internal Bluetooth LE scanner error."
                SCAN_FAILED_FEATURE_UNSUPPORTED -> "Bluetooth LE scanning is unsupported on this device."
                SCAN_FAILED_OUT_OF_HARDWARE_RESOURCES -> "Bluetooth hardware scanner resources exhausted."
                SCAN_FAILED_SCANNING_TOO_FREQUENTLY -> "BLE scan rate limited by Android. Wait a few seconds."
                else -> "BLE scan failed (code $errorCode)."
            }
            listener.onBleError(message)
        }
    }

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) return
            val isUpdated = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
            if (!isUpdated) {
                listener.onWifiThrottleChanged(true)
            } else {
                listener.onWifiThrottleChanged(false)
            }
            readCurrentWifiResults(isFreshUpdate = isUpdated)
        }
    }

    private val hardwareStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED,
                WifiManager.WIFI_STATE_CHANGED_ACTION,
                LocationManager.PROVIDERS_CHANGED_ACTION,
                LocationManager.MODE_CHANGED_ACTION -> listener.onHardwareStateChanged()
            }
        }
    }

    fun registerStateMonitor() {
        if (isStateReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                addAction(LocationManager.MODE_CHANGED_ACTION)
            }
        }
        try {
            ContextCompat.registerReceiver(
                appContext,
                hardwareStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isStateReceiverRegistered = true
        } catch (_: SecurityException) {
            // Safe fallback if system rejects registration
        }
    }

    fun unregisterStateMonitor() {
        if (!isStateReceiverRegistered) return
        try {
            appContext.unregisterReceiver(hardwareStateReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver already unregistered
        } finally {
            isStateReceiverRegistered = false
        }
    }

    fun readHardwareStatus(): HardwareStatus {
        val adapter = bluetoothManager?.adapter
        val isBtSupported = adapter != null
        val isBtEnabled = try {
            adapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }
        val isWifiSupported = wifiManager != null
        val isWifiEnabled = try {
            wifiManager?.isWifiEnabled == true
        } catch (_: SecurityException) {
            false
        }
        val isLocationEnabled = locationManager?.let {
            LocationManagerCompat.isLocationEnabled(it)
        } ?: false

        return HardwareStatus(
            isBluetoothSupported = isBtSupported,
            isBluetoothEnabled = isBtEnabled,
            isWifiSupported = isWifiSupported,
            isWifiEnabled = isWifiEnabled,
            isLocationEnabled = isLocationEnabled,
            hasBleScanPermission = RadarPermissions.hasBleScanPermission(appContext),
            hasBleConnectPermission = RadarPermissions.hasBleConnectPermission(appContext),
            hasWifiScanPermission = RadarPermissions.hasWifiScanPermission(appContext)
        )
    }

    @SuppressLint("MissingPermission")
    fun startBleScan(): Boolean {
        val status = readHardwareStatus()
        if (!status.isBluetoothSupported) {
            listener.onBleError("Bluetooth LE hardware is unavailable on this device.")
            return false
        }
        if (!status.hasBleScanPermission) {
            listener.onBleError("Bluetooth scan permission is required.")
            return false
        }
        if (!status.isBluetoothEnabled) {
            listener.onBleError("Bluetooth is turned off.")
            return false
        }
        if (isBleScanning) return true

        val scanner = try {
            bluetoothManager?.adapter?.bluetoothLeScanner
        } catch (_: SecurityException) {
            listener.onBleError("Missing Bluetooth permission to access BLE scanner.")
            return false
        }

        if (scanner == null) {
            listener.onBleError("BLE scanner unavailable. Ensure Bluetooth is enabled.")
            return false
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setReportDelay(0L)
            .build()

        return try {
            scanner.startScan(null, settings, bleScanCallback)
            activeBleScanner = scanner
            isBleScanning = true
            listener.onBleError(null)
            true
        } catch (se: SecurityException) {
            listener.onBleError("Permission denied while starting BLE scan.")
            false
        } catch (ise: IllegalStateException) {
            listener.onBleError("Bluetooth adapter not ready for scanning.")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stopBleScan() {
        if (!isBleScanning) return
        try {
            if (RadarPermissions.hasBleScanPermission(appContext)) {
                activeBleScanner?.stopScan(bleScanCallback)
            }
        } catch (_: SecurityException) {
            // Ignored when revoking permissions mid-scan
        } catch (_: IllegalStateException) {
            // Ignored if adapter was already disabled
        } finally {
            isBleScanning = false
            activeBleScanner = null
        }
    }

    fun registerWifiReceiver() {
        if (isWifiReceiverRegistered) return
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        try {
            ContextCompat.registerReceiver(
                appContext,
                wifiScanReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isWifiReceiverRegistered = true
        } catch (_: SecurityException) {
            listener.onWifiError("Unable to register Wi-Fi scan receiver.")
        }
    }

    fun unregisterWifiReceiver() {
        if (!isWifiReceiverRegistered) return
        try {
            appContext.unregisterReceiver(wifiScanReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        } finally {
            isWifiReceiverRegistered = false
        }
    }

    @Suppress("DEPRECATION")
    fun triggerWifiScan(): Boolean {
        val status = readHardwareStatus()
        if (!status.isWifiSupported) {
            listener.onWifiError("Wi-Fi hardware is unavailable on this device.")
            return false
        }
        if (!status.hasWifiScanPermission) {
            listener.onWifiError("Wi-Fi/Location permission required for access point discovery.")
            return false
        }
        if (!status.isWifiEnabled) {
            listener.onWifiError("Wi-Fi is turned off.")
            return false
        }
        if (!status.isLocationEnabled) {
            listener.onWifiError("Location services must be enabled for Wi-Fi scan results.")
            return false
        }

        // Always read currently available real OS results immediately
        readCurrentWifiResults(isFreshUpdate = false)

        return try {
            val started = wifiManager?.startScan() ?: false
            listener.onWifiScanTriggered(System.currentTimeMillis())
            if (started) {
                listener.onWifiError(null)
                listener.onWifiThrottleChanged(false)
            } else {
                // Android throttles startScan() to ~4 calls per 2 minutes in foreground
                listener.onWifiThrottleChanged(true)
            }
            started
        } catch (_: SecurityException) {
            listener.onWifiError("Permission denied while initiating Wi-Fi scan.")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun readCurrentWifiResults(isFreshUpdate: Boolean) {
        val status = readHardwareStatus()
        if (!status.isWifiSupported || !status.isWifiEnabled || !status.hasWifiScanPermission || !status.isLocationEnabled) {
            return
        }
        val results: List<WifiScanResult> = try {
            wifiManager?.scanResults ?: emptyList()
        } catch (_: SecurityException) {
            listener.onWifiError("Permission required to read Wi-Fi scan results.")
            return
        }

        val now = System.currentTimeMillis()
        val mapped = results
            .filter { !it.BSSID.isNullOrBlank() }
            .distinctBy { it.BSSID }
            .map { ap ->
                val rawSsid = extractSsid(ap)
                val isUnnamed = rawSsid.isBlank()
                val address = ap.BSSID.uppercase()
                RadarTarget(
                    id = "WIFI:$address",
                    rawName = if (isUnnamed) "" else rawSsid,
                    isUnnamed = isUnnamed,
                    source = SignalSource.WIFI,
                    rssi = ap.level,
                    azimuthDegrees = deterministicAzimuth("WIFI:$address"),
                    lastSeenMs = now,
                    frequencyMhz = ap.frequency,
                    capabilities = formatWifiCapabilities(ap.capabilities)
                )
            }
        listener.onWifiResultsUpdated(mapped, isFreshUpdate)
    }

    @SuppressLint("MissingPermission")
    private fun handleBleResult(result: ScanResult) {
        val device = result.device ?: return
        val address = device.address ?: return
        if (address.isBlank()) return

        val recordName = result.scanRecord?.deviceName?.trim().orEmpty()
        val deviceName = if (RadarPermissions.hasBleConnectPermission(appContext)) {
            try {
                device.name?.trim().orEmpty()
            } catch (_: SecurityException) {
                ""
            }
        } else {
            ""
        }
        val resolvedName = deviceName.ifBlank { recordName }
        val isUnnamed = resolvedName.isBlank()

        val txPower = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && result.txPower != ScanResult.TX_POWER_NOT_PRESENT) {
            result.txPower
        } else {
            result.scanRecord?.txPowerLevel?.takeIf { it != Int.MIN_VALUE }
        }
        val connectable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            result.isConnectable
        } else {
            null
        }
        val serviceCount = result.scanRecord?.serviceUuids?.size ?: 0
        val normalizedAddress = address.uppercase()

        val target = RadarTarget(
            id = "BLE:$normalizedAddress",
            rawName = if (isUnnamed) "" else resolvedName,
            isUnnamed = isUnnamed,
            source = SignalSource.BLE,
            rssi = result.rssi,
            azimuthDegrees = deterministicAzimuth("BLE:$normalizedAddress"),
            lastSeenMs = System.currentTimeMillis(),
            txPowerDbm = txPower,
            isConnectable = connectable,
            serviceUuidCount = serviceCount
        )
        listener.onBleTargetDetected(target)
    }

    @Suppress("DEPRECATION")
    private fun extractSsid(result: WifiScanResult): String {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            result.wifiSsid?.toString().orEmpty()
        } else {
            result.SSID.orEmpty()
        }
        val cleaned = raw.trim().removePrefix("\"").removeSuffix("\"")
        return if (cleaned.equals("<unknown ssid>", ignoreCase = true)) "" else cleaned
    }

    private fun formatWifiCapabilities(raw: String?): String {
        if (raw.isNullOrBlank()) return "OPEN"
        return buildList {
            if (raw.contains("WPA3", ignoreCase = true) || raw.contains("SAE", ignoreCase = true)) add("WPA3")
            if (raw.contains("WPA2", ignoreCase = true) || raw.contains("RSN", ignoreCase = true)) add("WPA2")
            if (raw.contains("WPA-", ignoreCase = true) || raw.contains("[WPA]", ignoreCase = true)) add("WPA")
            if (raw.contains("WEP", ignoreCase = true)) add("WEP")
            if (raw.contains("EAP", ignoreCase = true)) add("EAP")
            if (raw.contains("WPS", ignoreCase = true)) add("WPS")
        }.ifEmpty { listOf("OPEN") }.joinToString(" / ")
    }

    fun pulseDetectionHaptic(strong: Boolean = false) {
        val durationMs = if (strong) 45L else 18L
        val amplitude = if (strong) 180 else 75
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(durationMs, amplitude)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(durationMs)
                }
            }
        } catch (_: SecurityException) {
            // Device policy or missing permission; skip silently
        }
    }

    fun stopAll() {
        stopBleScan()
        unregisterWifiReceiver()
    }

    fun release() {
        stopAll()
        unregisterStateMonitor()
    }
}
