package com.example.radar

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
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
 * Encapsulates real Android BluetoothLeScanner, Classic Bluetooth name discovery, WifiManager,
 * system state receivers, and tactile vibration alerts. Never generates simulated signals.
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
    private var isClassicReceiverRegistered = false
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

    /**
     * Captures real Bluetooth phone/device names via Classic Bluetooth discovery (ACTION_FOUND).
     */
    private val classicBtReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothDevice.ACTION_FOUND) return
            val device: BluetoothDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            } ?: return

            val address = device.address?.uppercase().orEmpty()
            if (address.isBlank()) return

            val extraName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)?.trim().orEmpty()
            val devName = if (RadarPermissions.hasBleConnectPermission(appContext)) {
                try {
                    device.name?.trim().orEmpty()
                } catch (_: SecurityException) {
                    ""
                }
            } else {
                ""
            }
            val resolvedName = extraName.ifBlank { devName }
            val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, (-85).toShort()).toInt()
            val category = if (RadarPermissions.hasBleConnectPermission(appContext)) {
                try {
                    deviceClassLabel(device.bluetoothClass)
                } catch (_: SecurityException) {
                    null
                }
            } else {
                null
            }

            listener.onBleTargetDetected(
                RadarTarget(
                    id = "BLE:$address",
                    rawName = resolvedName,
                    isUnnamed = resolvedName.isBlank(),
                    source = SignalSource.BLE,
                    rssi = rssi,
                    azimuthDegrees = deterministicAzimuth("BLE:$address"),
                    lastSeenMs = System.currentTimeMillis(),
                    deviceTypeLabel = category,
                    isClassicBt = true
                )
            )
        }
    }

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) return
            val isUpdated = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
            listener.onWifiThrottleChanged(!isUpdated)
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
            // Safe fallback
        }
    }

    fun unregisterStateMonitor() {
        if (!isStateReceiverRegistered) return
        try {
            appContext.unregisterReceiver(hardwareStateReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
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
            hasBleAdvertisePermission = RadarPermissions.hasBleAdvertisePermission(appContext),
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
        if (!isBleScanning) {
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

            try {
                scanner.startScan(null, settings, bleScanCallback)
                activeBleScanner = scanner
                isBleScanning = true
                listener.onBleError(null)
            } catch (_: SecurityException) {
                listener.onBleError("Permission denied while starting BLE scan.")
                return false
            } catch (_: IllegalStateException) {
                listener.onBleError("Bluetooth adapter not ready for scanning.")
                return false
            }
        }

        // Also run Classic BT discovery gently to retrieve discoverable phone names
        startClassicNameDiscovery()
        return true
    }

    @SuppressLint("MissingPermission")
    fun startClassicNameDiscovery() {
        if (!RadarPermissions.hasBleScanPermission(appContext)) return
        if (!isClassicReceiverRegistered) {
            try {
                ContextCompat.registerReceiver(
                    appContext,
                    classicBtReceiver,
                    IntentFilter(BluetoothDevice.ACTION_FOUND),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                isClassicReceiverRegistered = true
            } catch (_: SecurityException) {
                return
            }
        }
        try {
            val adapter = bluetoothManager?.adapter ?: return
            if (adapter.isEnabled && !adapter.isDiscovering) {
                adapter.startDiscovery()
            }
        } catch (_: SecurityException) {
            // Optional enhancement
        }
    }

    @SuppressLint("MissingPermission")
    fun stopClassicNameDiscovery() {
        try {
            if (RadarPermissions.hasBleScanPermission(appContext)) {
                val adapter = bluetoothManager?.adapter
                if (adapter?.isDiscovering == true) {
                    adapter.cancelDiscovery()
                }
            }
        } catch (_: SecurityException) {
            // Ignored
        }
        if (isClassicReceiverRegistered) {
            try {
                appContext.unregisterReceiver(classicBtReceiver)
            } catch (_: IllegalArgumentException) {
                // Already unregistered
            } finally {
                isClassicReceiverRegistered = false
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopBleScan() {
        stopClassicNameDiscovery()
        if (!isBleScanning) return
        try {
            if (RadarPermissions.hasBleScanPermission(appContext)) {
                activeBleScanner?.stopScan(bleScanCallback)
            }
        } catch (_: SecurityException) {
            // Ignored
        } catch (_: IllegalStateException) {
            // Ignored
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

        readCurrentWifiResults(isFreshUpdate = false)

        return try {
            val started = wifiManager?.startScan() ?: false
            listener.onWifiScanTriggered(System.currentTimeMillis())
            if (started) {
                listener.onWifiError(null)
                listener.onWifiThrottleChanged(false)
            } else {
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

        val record = result.scanRecord
        val recordName = record?.deviceName?.trim().orEmpty()
        val rawAdName = parseLocalNameFromBytes(record?.bytes)
        val deviceName = if (RadarPermissions.hasBleConnectPermission(appContext)) {
            try {
                device.name?.trim().orEmpty()
            } catch (_: SecurityException) {
                ""
            }
        } else {
            ""
        }
        val resolvedName = deviceName.ifBlank { recordName }.ifBlank { rawAdName }
        val isUnnamed = resolvedName.isBlank()

        val vendorName = resolveManufacturerName(record)
        val deviceCategory = if (RadarPermissions.hasBleConnectPermission(appContext)) {
            try {
                deviceClassLabel(device.bluetoothClass)
            } catch (_: SecurityException) {
                null
            }
        } else {
            null
        }

        val serviceUuids = record?.serviceUuids.orEmpty()
        val isRadarPeer = serviceUuids.any { it.uuid == RadarGattContract.RADAR_SERVICE_UUID }

        val txPower = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && result.txPower != ScanResult.TX_POWER_NOT_PRESENT) {
            result.txPower
        } else {
            record?.txPowerLevel?.takeIf { it != Int.MIN_VALUE }
        }
        val connectable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            result.isConnectable
        } else {
            null
        }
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
            serviceUuidCount = serviceUuids.size,
            manufacturerName = vendorName,
            deviceTypeLabel = deviceCategory,
            isRadarPeer = isRadarPeer
        )
        listener.onBleTargetDetected(target)
    }

    /**
     * Parses Complete (0x09) or Shortened (0x08) Local Name AD structures directly from BLE payload.
     */
    private fun parseLocalNameFromBytes(bytes: ByteArray?): String {
        if (bytes == null || bytes.isEmpty()) return ""
        var index = 0
        var fallbackShortName = ""
        while (index < bytes.size) {
            val length = bytes[index].toInt() and 0xFF
            if (length == 0) break
            val typeIndex = index + 1
            if (typeIndex >= bytes.size || index + length >= bytes.size) break
            val adType = bytes[typeIndex].toInt() and 0xFF
            val dataLen = length - 1
            if (dataLen > 0) {
                if (adType == 0x09) {
                    return String(bytes, typeIndex + 1, dataLen, Charsets.UTF_8).trim()
                } else if (adType == 0x08 && fallbackShortName.isBlank()) {
                    fallbackShortName = String(bytes, typeIndex + 1, dataLen, Charsets.UTF_8).trim()
                }
            }
            index += length + 1
        }
        return fallbackShortName
    }

    private fun resolveManufacturerName(record: android.bluetooth.le.ScanRecord?): String? {
        val data = record?.manufacturerSpecificData ?: return null
        if (data.size() == 0) return null
        val companyId = data.keyAt(0)
        return KNOWN_BLE_VENDORS[companyId]
    }

    private fun deviceClassLabel(btClass: BluetoothClass?): String? {
        val major = btClass?.majorDeviceClass ?: return null
        return when (major) {
            BluetoothClass.Device.Major.PHONE -> "Phone"
            BluetoothClass.Device.Major.COMPUTER -> "Computer"
            BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio / Headset"
            BluetoothClass.Device.Major.WEARABLE -> "Wearable / Watch"
            BluetoothClass.Device.Major.HEALTH -> "Health Device"
            BluetoothClass.Device.Major.TOY -> "Toy"
            BluetoothClass.Device.Major.PERIPHERAL -> "Peripheral"
            else -> null
        }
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
        vibrateOneShot(durationMs, amplitude)
    }

    fun pulseIncomingMessageHaptic(isVibrationOnly: Boolean) {
        // Build a pulsing ~10-second vibration waveform (10,000 ms total duration)
        val onMs = if (isVibrationOnly) 600L else 500L
        val offMs = if (isVibrationOnly) 200L else 200L
        val cycleMs = onMs + offMs
        val cycles = (10_000L / cycleMs).toInt().coerceAtLeast(1)
        val pattern = LongArray(1 + cycles * 2)
        pattern[0] = 0L
        for (i in 0 until cycles) {
            pattern[1 + i * 2] = onMs
            pattern[2 + i * 2] = offMs
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(pattern, -1)
                }
            }
        } catch (_: SecurityException) {
            // Safe ignore
        }
    }

    fun cancelVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator?.cancel()
            } else {
                @Suppress("DEPRECATION")
                val vibrator = appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vibrator?.cancel()
            }
        } catch (_: SecurityException) {
            // Safe ignore
        }
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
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
            // Safe ignore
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

    private companion object {
        val KNOWN_BLE_VENDORS = mapOf(
            0x004C to "Apple",
            0x0075 to "Samsung",
            0x00E0 to "Google",
            0x038F to "Xiaomi",
            0x02D5 to "Huawei",
            0x0006 to "Microsoft",
            0x004F to "Sony",
            0x000A to "Qualcomm",
            0x0157 to "Huami / Amazfit",
            0x0087 to "Garmin",
            0x009E to "Bose",
            0x022B to "Tesla",
            0x0310 to "Tile",
            0x0059 to "Nordic",
            0x00D2 to "Dialog",
            0x012D to "Sony Audio",
            0x079A to "Oppo / OnePlus",
            0x08A9 to "Vivo",
            0x0969 to "Realme"
        )
    }
}
