package com.example.radar

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import java.util.UUID

object RadarGattContract {
    val RADAR_SERVICE_UUID: UUID = UUID.fromString("e7a10001-4b2f-4e9d-9a11-7d5c0b2e9f01")
    val RADAR_MESSAGE_CHAR_UUID: UUID = UUID.fromString("e7a10002-4b2f-4e9d-9a11-7d5c0b2e9f02")
    val RADAR_SERVICE_PARCEL_UUID: ParcelUuid = ParcelUuid(RADAR_SERVICE_UUID)

    // Standard Bluetooth SIG Immediate Alert Service (used by compatible BLE trackers/tags)
    val IMMEDIATE_ALERT_SERVICE_UUID: UUID = UUID.fromString("00001802-0000-1000-8000-00805f9b34fb")
    val ALERT_LEVEL_CHAR_UUID: UUID = UUID.fromString("00002a06-0000-1000-8000-00805f9b34fb")
}

interface BlePeerListener {
    fun onIncomingMessage(message: IncomingRadarMessage)
    fun onAdvertiseStateChanged(isAdvertising: Boolean, errorMessage: String?)
    fun onSendResult(targetId: String, success: Boolean, message: String)
}

/**
 * Handles real Bluetooth LE peer-to-peer advertising, GATT server hosting for incoming
 * messages/vibration pings, and GATT client connections for sending real payloads to
 * Nearby Vibration Radar peers or Immediate Alert compatible BLE devices.
 */
class BlePeerManager(
    context: Context,
    private val listener: BlePeerListener
) {
    private val appContext = context.applicationContext
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(BluetoothManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var advertiser: BluetoothLeAdvertiser? = null
    private var gattServer: BluetoothGattServer? = null
    private var isAdvertising = false

    private var activeClientGatt: BluetoothGatt? = null
    private var timeoutRunnable: Runnable? = null

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            isAdvertising = true
            listener.onAdvertiseStateChanged(true, null)
        }

        override fun onStartFailure(errorCode: Int) {
            isAdvertising = false
            val reason = when (errorCode) {
                ADVERTISE_FAILED_DATA_TOO_LARGE -> "BLE advertise payload too large."
                ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "No free BLE advertising slots on device."
                ADVERTISE_FAILED_ALREADY_STARTED -> "BLE peer advertising already active."
                ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "BLE peripheral advertising unsupported on this phone."
                else -> "BLE peer advertising failed (code $errorCode)."
            }
            listener.onAdvertiseStateChanged(false, reason)
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            if (responseNeeded) {
                try {
                    if (RadarPermissions.hasBleConnectPermission(appContext)) {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                    }
                } catch (_: SecurityException) {
                    // Ignored if revoked mid-request
                }
            }

            if (characteristic.uuid != RadarGattContract.RADAR_MESSAGE_CHAR_UUID || value == null || value.isEmpty()) {
                return
            }

            val rawPayload = String(value, Charsets.UTF_8).trim()
            val address = device.address?.uppercase().orEmpty()
            val btName = safeDeviceName(device)

            val incoming = parseIncomingPayload(
                rawPayload = rawPayload,
                fallbackName = btName,
                address = address
            )
            listener.onIncomingMessage(incoming)
        }
    }

    @SuppressLint("MissingPermission")
    fun getLocalPhoneName(): String {
        val model = Build.MODEL?.trim().orEmpty()
        val adapterName = if (RadarPermissions.hasBleConnectPermission(appContext)) {
            try {
                bluetoothManager?.adapter?.name?.trim().orEmpty()
            } catch (_: SecurityException) {
                ""
            }
        } else {
            ""
        }
        return adapterName.ifBlank { model }.ifBlank { "Android Phone" }
    }

    @SuppressLint("MissingPermission")
    fun startPeerReceiver(): Boolean {
        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            listener.onAdvertiseStateChanged(false, "Bluetooth is disabled.")
            return false
        }
        if (!RadarPermissions.hasBleAdvertisePermission(appContext) ||
            !RadarPermissions.hasBleConnectPermission(appContext)
        ) {
            listener.onAdvertiseStateChanged(false, "Bluetooth advertise/connect permission required.")
            return false
        }

        // Open GATT Server to accept real incoming messages & vibration pings
        if (gattServer == null) {
            try {
                val server = bluetoothManager.openGattServer(appContext, gattServerCallback)
                if (server != null) {
                    val service = BluetoothGattService(
                        RadarGattContract.RADAR_SERVICE_UUID,
                        BluetoothGattService.SERVICE_TYPE_PRIMARY
                    )
                    val char = BluetoothGattCharacteristic(
                        RadarGattContract.RADAR_MESSAGE_CHAR_UUID,
                        BluetoothGattCharacteristic.PROPERTY_WRITE or
                            BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                        BluetoothGattCharacteristic.PERMISSION_WRITE
                    )
                    service.addCharacteristic(char)
                    server.addService(service)
                    gattServer = server
                }
            } catch (_: SecurityException) {
                listener.onAdvertiseStateChanged(false, "Permission denied opening BLE GATT server.")
                return false
            }
        }

        if (isAdvertising) return true

        val bleAdvertiser = try {
            adapter.bluetoothLeAdvertiser
        } catch (_: SecurityException) {
            null
        }
        if (bleAdvertiser == null) {
            listener.onAdvertiseStateChanged(false, "This phone does not support BLE advertising.")
            return false
        }

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .build()

        // Keep Service UUID in primary packet and real phone name in scan response to stay under 31 bytes
        val advertiseData = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(RadarGattContract.RADAR_SERVICE_PARCEL_UUID)
            .build()

        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()

        return try {
            bleAdvertiser.startAdvertising(settings, advertiseData, scanResponse, advertiseCallback)
            advertiser = bleAdvertiser
            true
        } catch (_: SecurityException) {
            listener.onAdvertiseStateChanged(false, "Permission denied while starting BLE advertising.")
            false
        } catch (_: IllegalArgumentException) {
            // Fallback without scan response device name if name exceeds 29 bytes
            try {
                bleAdvertiser.startAdvertising(settings, advertiseData, advertiseCallback)
                advertiser = bleAdvertiser
                true
            } catch (_: Exception) {
                listener.onAdvertiseStateChanged(false, "Unable to advertise this device's name over BLE.")
                false
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopPeerReceiver() {
        if (isAdvertising) {
            try {
                if (RadarPermissions.hasBleAdvertisePermission(appContext)) {
                    advertiser?.stopAdvertising(advertiseCallback)
                }
            } catch (_: Exception) {
                // Ignored if adapter already stopped
            } finally {
                isAdvertising = false
                advertiser = null
            }
        }
        try {
            if (RadarPermissions.hasBleConnectPermission(appContext)) {
                gattServer?.close()
            }
        } catch (_: Exception) {
            // Ignored
        } finally {
            gattServer = null
        }
        listener.onAdvertiseStateChanged(false, null)
    }

    @SuppressLint("MissingPermission")
    fun sendPayload(
        targetId: String,
        address: String,
        messageText: String?,
        isVibrationOnly: Boolean
    ) {
        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            listener.onSendResult(targetId, false, "Bluetooth is disabled.")
            return
        }
        if (!RadarPermissions.hasBleConnectPermission(appContext)) {
            listener.onSendResult(targetId, false, "Bluetooth Connect permission is required.")
            return
        }

        val device = try {
            adapter.getRemoteDevice(address)
        } catch (_: IllegalArgumentException) {
            listener.onSendResult(targetId, false, "Invalid Bluetooth address.")
            return
        }

        closeActiveClient()

        val sender = getLocalPhoneName().replace(":", " ").take(24)
        val cleanText = messageText?.trim().orEmpty().take(120)
        val payloadString = if (isVibrationOnly || cleanText.isBlank()) {
            "VIB10:$sender"
        } else {
            "MSG10:$sender:$cleanText"
        }
        val payloadBytes = payloadString.toByteArray(Charsets.UTF_8)

        val timeout = Runnable {
            closeActiveClient()
            listener.onSendResult(
                targetId,
                false,
                "Connection timed out. Ensure target is nearby with Nearby Radar open and Peer Receiver ON."
            )
        }
        timeoutRunnable = timeout
        mainHandler.postDelayed(timeout, 9_000L)

        val callback = object : BluetoothGattCallback() {
            private var wrote = false

            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    try {
                        gatt.requestMtu(247)
                    } catch (_: SecurityException) {
                        finishClient(targetId, false, "Permission revoked during GATT connection.")
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!wrote) {
                        finishClient(
                            targetId,
                            false,
                            "Device disconnected (code $status). Ordinary phones cannot receive alerts without Nearby Radar open."
                        )
                    } else {
                        closeActiveClient()
                    }
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                try {
                    gatt.discoverServices()
                } catch (_: SecurityException) {
                    finishClient(targetId, false, "Permission revoked before discovering services.")
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    finishClient(targetId, false, "Failed to discover Bluetooth services (code $status).")
                    return
                }

                val radarChar = gatt.getService(RadarGattContract.RADAR_SERVICE_UUID)
                    ?.getCharacteristic(RadarGattContract.RADAR_MESSAGE_CHAR_UUID)

                if (radarChar != null) {
                    val ok = writeCharacteristicCompat(
                        gatt = gatt,
                        characteristic = radarChar,
                        bytes = payloadBytes
                    )
                    if (!ok) {
                        finishClient(targetId, false, "Could not start message transfer to peer.")
                    }
                    return
                }

                // Fallback: Check standard Bluetooth SIG Immediate Alert Service (e.g., BLE tags)
                val alertChar = gatt.getService(RadarGattContract.IMMEDIATE_ALERT_SERVICE_UUID)
                    ?.getCharacteristic(RadarGattContract.ALERT_LEVEL_CHAR_UUID)

                if (alertChar != null && isVibrationOnly) {
                    val ok = writeCharacteristicCompat(
                        gatt = gatt,
                        characteristic = alertChar,
                        bytes = byteArrayOf(0x02) // High Alert
                    )
                    if (!ok) {
                        finishClient(targetId, false, "Immediate Alert write failed on target device.")
                    }
                    return
                }

                finishClient(
                    targetId,
                    false,
                    "Target does not support Nearby Radar messaging. Install Nearby Radar on the other phone with Peer Receiver ON."
                )
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                wrote = status == BluetoothGatt.GATT_SUCCESS
                if (wrote) {
                    val confirmation = if (characteristic.uuid == RadarGattContract.ALERT_LEVEL_CHAR_UUID) {
                        "High-alert ping sent via Bluetooth Immediate Alert service."
                    } else if (isVibrationOnly || cleanText.isBlank()) {
                        "10s vibration ping delivered to peer!"
                    } else {
                        "Message & 10s vibration delivered to peer!"
                    }
                    finishClient(targetId, true, confirmation)
                } else {
                    finishClient(targetId, false, "Target rejected write (GATT status $status).")
                }
            }
        }

        try {
            activeClientGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(appContext, false, callback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(appContext, false, callback)
            }
            if (activeClientGatt == null) {
                finishClient(targetId, false, "Unable to initiate Bluetooth connection.")
            }
        } catch (_: SecurityException) {
            finishClient(targetId, false, "Bluetooth Connect permission denied.")
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        bytes: ByteArray
    ): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val res = gatt.writeCharacteristic(
                    characteristic,
                    bytes,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                )
                res == BluetoothGatt.GATT_SUCCESS || res == 0
            } else {
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                characteristic.value = bytes
                gatt.writeCharacteristic(characteristic)
            }
        } catch (_: SecurityException) {
            false
        }
    }

    private fun finishClient(targetId: String, success: Boolean, message: String) {
        closeActiveClient()
        listener.onSendResult(targetId, success, message)
    }

    @SuppressLint("MissingPermission")
    fun closeActiveClient() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        val gatt = activeClientGatt
        activeClientGatt = null
        if (gatt != null) {
            try {
                if (RadarPermissions.hasBleConnectPermission(appContext)) {
                    gatt.disconnect()
                    gatt.close()
                }
            } catch (_: Exception) {
                // Safe ignore on teardown
            }
        }
    }

    private fun parseIncomingPayload(
        rawPayload: String,
        fallbackName: String,
        address: String
    ): IncomingRadarMessage {
        val now = System.currentTimeMillis()
        val id = "$address-$now"
        return when {
            rawPayload.startsWith("MSG10:") || rawPayload.startsWith("MSG:") -> {
                val rest = rawPayload.removePrefix("MSG10:").removePrefix("MSG:")
                val sep = rest.indexOf(':')
                if (sep > 0) {
                    val sender = rest.substring(0, sep).trim().ifBlank { fallbackName }
                    val body = rest.substring(sep + 1).trim()
                    IncomingRadarMessage(
                        id = id,
                        senderName = sender,
                        senderAddress = address,
                        text = body.ifBlank { "10s Vibration Alert" },
                        isVibrationOnly = body.isBlank(),
                        timestampMs = now,
                        vibrationDurationSec = 10
                    )
                } else {
                    IncomingRadarMessage(
                        id = id,
                        senderName = fallbackName,
                        senderAddress = address,
                        text = rest.ifBlank { "10s Vibration Alert" },
                        isVibrationOnly = false,
                        timestampMs = now,
                        vibrationDurationSec = 10
                    )
                }
            }
            rawPayload.startsWith("VIB10:") || rawPayload.startsWith("VIB:") -> {
                val sender = rawPayload.removePrefix("VIB10:").removePrefix("VIB:").trim().ifBlank { fallbackName }
                IncomingRadarMessage(
                    id = id,
                    senderName = sender,
                    senderAddress = address,
                    text = "10-second vibration ping received",
                    isVibrationOnly = true,
                    timestampMs = now,
                    vibrationDurationSec = 10
                )
            }
            else -> IncomingRadarMessage(
                id = id,
                senderName = fallbackName,
                senderAddress = address,
                text = rawPayload.ifBlank { "10-second vibration ping received" },
                isVibrationOnly = false,
                timestampMs = now,
                vibrationDurationSec = 10
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String {
        val name = if (RadarPermissions.hasBleConnectPermission(appContext)) {
            try {
                device.name?.trim().orEmpty()
            } catch (_: SecurityException) {
                ""
            }
        } else {
            ""
        }
        return name.ifBlank { device.address ?: "Nearby Peer" }
    }

    fun release() {
        closeActiveClient()
        stopPeerReceiver()
    }
}
