package com.kynectia.tv.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

data class TvPairedBleScale(
    val macAddress: String,
    val name: String
)

data class TvDiscoveredBleScale(
    val macAddress: String,
    val name: String,
    val rssi: Int,
    val lastWeightKg: Double,
    val lastSeenMs: Long
)

data class TvScaleLiveReading(
    val weightKg: Double,
    val isStable: Boolean,
    val stabilityProgress: Float = 0f,
    val stableSamples: Int = 0,
    val macAddress: String,
    val scaleName: String,
    val timestampMs: Long
)

private data class TvOkokPacket(
    val weightKg: Double,
    val embeddedMac: String?,
    val statusByte: Int?
)

/**
 * Gestor BLE para básculas OKOK International / Chipsea en Android TV.
 * Permite leer peso en tiempo real, emparejar/cambiar/desvincular la báscula por MAC.
 */
object TvOkokScaleBleManager {
    private const val TAG = "TvOkokScaleBle"
    private const val PREFS_NAME = "kynectia_tv_ble_scale_prefs"
    private const val KEY_SCALE_MAC = "paired_scale_mac"
    private const val KEY_SCALE_NAME = "paired_scale_name"

    private val _pairedScale = MutableStateFlow<TvPairedBleScale?>(null)
    val pairedScale: StateFlow<TvPairedBleScale?> = _pairedScale.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveredScales = MutableStateFlow<List<TvDiscoveredBleScale>>(emptyList())
    val discoveredScales: StateFlow<List<TvDiscoveredBleScale>> = _discoveredScales.asStateFlow()

    private val _liveReading = MutableStateFlow<TvScaleLiveReading?>(null)
    val liveReading: StateFlow<TvScaleLiveReading?> = _liveReading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var scanner: BluetoothLeScanner? = null
    private var scanForPairingOnly: Boolean = false
    private val discoveredMap = linkedMapOf<String, TvDiscoveredBleScale>()
    private var stableAnchorWeight: Double? = null
    private var stableSinceMs: Long = 0L
    private var stableCount: Int = 0

    private const val STABLE_TOLERANCE_KG = 0.05
    private const val STABLE_HOLD_MS = 3200L
    private const val MIN_STABLE_SAMPLES = 4

    fun initialize(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mac = prefs.getString(KEY_SCALE_MAC, null)
        val name = prefs.getString(KEY_SCALE_NAME, null)
        _pairedScale.value = if (!mac.isNullOrBlank()) {
            TvPairedBleScale(macAddress = mac, name = name?.takeIf { it.isNotBlank() } ?: "Báscula Bluetooth")
        } else {
            null
        }
    }

    fun pairScale(context: Context, macAddress: String, name: String) {
        val normalizedMac = macAddress.uppercase()
        val displayName = name.trim().ifBlank { "Báscula Bluetooth" }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_SCALE_MAC, normalizedMac)
            .putString(KEY_SCALE_NAME, displayName)
            .apply()
        _pairedScale.value = TvPairedBleScale(macAddress = normalizedMac, name = displayName)
        clearLiveReading()
        _errorMessage.value = null
    }

    fun unpairScale(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_SCALE_MAC).remove(KEY_SCALE_NAME).apply()
        _pairedScale.value = null
        clearLiveReading()
    }

    fun applyRemotePairedScale(context: Context, macAddress: String?, name: String?) {
        val normalizedMac = macAddress?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        val normalizedName = name?.trim()?.takeIf { it.isNotBlank() } ?: "Báscula Bluetooth"
        val cur = _pairedScale.value
        if (normalizedMac == null) {
            if (cur != null) {
                unpairScale(context)
            }
            return
        }
        if (cur?.macAddress.equals(normalizedMac, ignoreCase = true) && cur?.name == normalizedName) {
            return
        }
        pairScale(context, normalizedMac, normalizedName)
    }

    fun clearLiveReading() {
        stableAnchorWeight = null
        stableSinceMs = 0L
        stableCount = 0
        _liveReading.value = null
    }

    fun hasBlePermissions(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan(context: Context, forPairing: Boolean = false) {
        initialize(context)
        _errorMessage.value = null
        if (!hasBlePermissions(context)) {
            _errorMessage.value = "Concede permisos de Bluetooth para leer la báscula."
            return
        }
        val btManager = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _errorMessage.value = "Activa el Bluetooth en la TV para detectar la báscula."
            return
        }
        val bleScanner = adapter.bluetoothLeScanner
        if (bleScanner == null) {
            _errorMessage.value = "Esta TV no dispone de escáner Bluetooth LE."
            return
        }

        stopScan(context)
        scanForPairingOnly = forPairing
        if (forPairing) {
            discoveredMap.clear()
            _discoveredScales.value = emptyList()
        }
        stableAnchorWeight = null
        stableSinceMs = 0L
        stableCount = 0

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanner = bleScanner
        try {
            bleScanner.startScan(null, settings, scanCallback)
            _isScanning.value = true
        } catch (e: Exception) {
            Log.e(TAG, "Error iniciando escaneo BLE en TV: ${e.message}", e)
            _isScanning.value = false
            _errorMessage.value = "No se pudo iniciar el escaneo BLE: ${e.message}"
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan(context: Context? = null) {
        try {
            if (context == null || hasBlePermissions(context)) {
                scanner?.stopScan(scanCallback)
            }
        } catch (_: Exception) {}
        scanner = null
        _isScanning.value = false
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val rawBytes = result.scanRecord?.bytes ?: return
            val parsed = parseOkokPacket(rawBytes) ?: return

            val deviceMac = try {
                result.device?.address?.uppercase()
            } catch (_: Exception) {
                null
            } ?: parsed.embeddedMac ?: return

            val effectiveName = try {
                result.device?.name?.takeIf { it.isNotBlank() }
                    ?: result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            } ?: "Báscula Bluetooth (${deviceMac.takeLast(5)})"

            val nowMs = System.currentTimeMillis()
            discoveredMap[deviceMac] = TvDiscoveredBleScale(
                macAddress = deviceMac,
                name = effectiveName,
                rssi = result.rssi,
                lastWeightKg = parsed.weightKg,
                lastSeenMs = nowMs
            )
            if (scanForPairingOnly) {
                _discoveredScales.value = discoveredMap.values.sortedByDescending { it.rssi }
            }

            val paired = _pairedScale.value
            val matchesPaired = paired == null ||
                paired.macAddress.equals(deviceMac, ignoreCase = true) ||
                (parsed.embeddedMac != null && paired.macAddress.equals(parsed.embeddedMac, ignoreCase = true))

            if (!scanForPairingOnly && matchesPaired) {
                val anchor = stableAnchorWeight
                if (anchor != null && abs(parsed.weightKg - anchor) <= STABLE_TOLERANCE_KG) {
                    stableCount += 1
                } else {
                    stableAnchorWeight = parsed.weightKg
                    stableSinceMs = nowMs
                    stableCount = 1
                }
                val elapsedStableMs = (nowMs - stableSinceMs).coerceAtLeast(0L)
                val progress = (elapsedStableMs.toFloat() / STABLE_HOLD_MS.toFloat()).coerceIn(0f, 1f)
                val isStable = parsed.weightKg >= 0.5 &&
                    stableCount >= MIN_STABLE_SAMPLES &&
                    elapsedStableMs >= STABLE_HOLD_MS
                _liveReading.value = TvScaleLiveReading(
                    weightKg = parsed.weightKg,
                    isStable = isStable,
                    stabilityProgress = if (isStable) 1f else progress,
                    stableSamples = stableCount,
                    macAddress = deviceMac,
                    scaleName = paired?.name ?: effectiveName,
                    timestampMs = nowMs
                )
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanning.value = false
            _errorMessage.value = "Error escaneando Bluetooth en TV (código $errorCode)."
        }
    }

    private fun parseOkokPacket(rawBytes: ByteArray): TvOkokPacket? {
        var idx = 0
        while (idx < rawBytes.size) {
            val len = rawBytes[idx].toInt() and 0xFF
            if (len == 0) break
            val end = idx + len + 1
            if (end > rawBytes.size) break
            if (len >= 9) {
                val type = rawBytes[idx + 1].toInt() and 0xFF
                if (type == 0xFF) {
                    val dataStart = idx + 2
                    val dataLen = len - 1
                    val b0 = rawBytes[dataStart].toInt() and 0xFF
                    if (b0 == 0xC0 && dataLen >= 6) {
                        val wHi = rawBytes[dataStart + 2].toInt() and 0xFF
                        val wLo = rawBytes[dataStart + 3].toInt() and 0xFF
                        val weightKg = ((wHi shl 8) or wLo) / 100.0
                        if (weightKg in 0.5..250.0) {
                            val statusByte = if (dataLen >= 8) rawBytes[dataStart + 7].toInt() and 0xFF else null
                            val embeddedMac = if (dataLen >= 15) {
                                (9..14).joinToString(":") { off ->
                                    String.format("%02X", rawBytes[dataStart + off].toInt() and 0xFF)
                                }
                            } else null
                            return TvOkokPacket(weightKg, embeddedMac, statusByte)
                        }
                    }
                }
            }
            idx = end
        }
        return null
    }
}
