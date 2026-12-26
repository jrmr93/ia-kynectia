package com.kynectia.app.bluetooth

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

data class PairedBleScale(
    val macAddress: String,
    val name: String
)

data class DiscoveredBleScale(
    val macAddress: String,
    val name: String,
    val rssi: Int,
    val lastWeightKg: Double,
    val isOkokProtocol: Boolean,
    val lastSeenMs: Long
)

data class ScaleLiveReading(
    val weightKg: Double,
    val isStable: Boolean,
    val stabilityProgress: Float = 0f,
    val stableSamples: Int = 0,
    val macAddress: String,
    val scaleName: String,
    val rawHex: String,
    val timestampMs: Long
)

data class OkokParsedPacket(
    val weightKg: Double,
    val embeddedMac: String?,
    val rawHex: String,
    val statusByte: Int?
)

/**
 * Escáner y decodificador BLE para básculas compatibles con OKOK International / Chipsea.
 * Soporta la trama validada `0x10 FF C0 0F [wHi wLo] ...` (`weight_kg = uint16_BE / 100.0`)
 * y permite emparejar/cambiar/desvincular la báscula guardando su dirección MAC y nombre.
 */
object OkokScaleBleManager {
    private const val TAG = "OkokScaleBle"
    private const val PREFS_NAME = "kynectia_ble_scale_prefs"
    private const val KEY_SCALE_MAC = "paired_scale_mac"
    private const val KEY_SCALE_NAME = "paired_scale_name"

    private val _pairedScale = MutableStateFlow<PairedBleScale?>(null)
    val pairedScale: StateFlow<PairedBleScale?> = _pairedScale.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveredScales = MutableStateFlow<List<DiscoveredBleScale>>(emptyList())
    val discoveredScales: StateFlow<List<DiscoveredBleScale>> = _discoveredScales.asStateFlow()

    private val _liveReading = MutableStateFlow<ScaleLiveReading?>(null)
    val liveReading: StateFlow<ScaleLiveReading?> = _liveReading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var scanner: BluetoothLeScanner? = null
    private var scanForPairingOnly: Boolean = false
    private val discoveredMap = linkedMapOf<String, DiscoveredBleScale>()
    private var lastDiscoveredEmitMs: Long = 0L
    private var stableAnchorWeight: Double? = null
    private var stableSinceMs: Long = 0L
    private var stableCount: Int = 0
    private var lastLoggedHex: String? = null

    private const val STABLE_TOLERANCE_KG = 0.05
    private const val STABLE_HOLD_MS = 3200L
    private const val MIN_STABLE_SAMPLES = 4

    fun initialize(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mac = prefs.getString(KEY_SCALE_MAC, null)
        val name = prefs.getString(KEY_SCALE_NAME, null)
        _pairedScale.value = if (!mac.isNullOrBlank()) {
            PairedBleScale(macAddress = mac, name = name?.takeIf { it.isNotBlank() } ?: "Báscula Bluetooth")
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
        _pairedScale.value = PairedBleScale(macAddress = normalizedMac, name = displayName)
        resetStability()
        _liveReading.value = null
        _errorMessage.value = null
    }

    fun unpairScale(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_SCALE_MAC).remove(KEY_SCALE_NAME).apply()
        _pairedScale.value = null
        resetStability()
        _liveReading.value = null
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

    private fun resetStability() {
        stableAnchorWeight = null
        stableSinceMs = 0L
        stableCount = 0
        lastLoggedHex = null
    }

    fun clearLiveReading() {
        resetStability()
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

    fun isBluetoothEnabled(context: Context): Boolean {
        val btManager = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return btManager?.adapter?.isEnabled == true
    }

    @SuppressLint("MissingPermission")
    fun startScan(context: Context, forPairing: Boolean = false) {
        initialize(context)
        _errorMessage.value = null
        if (!hasBlePermissions(context)) {
            _errorMessage.value = "Se requieren permisos de Bluetooth para leer la báscula."
            return
        }
        val btManager = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _errorMessage.value = "Activa el Bluetooth del dispositivo para detectar la báscula."
            return
        }
        val bleScanner = adapter.bluetoothLeScanner
        if (bleScanner == null) {
            _errorMessage.value = "Este dispositivo no dispone de escáner Bluetooth LE."
            return
        }

        stopScan(context)
        scanForPairingOnly = forPairing
        if (forPairing) {
            discoveredMap.clear()
            _discoveredScales.value = emptyList()
        }
        resetStability()

        val settings = ScanSettings.Builder()
            .setScanMode(if (forPairing) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_BALANCED)
            .build()

        scanner = bleScanner
        try {
            bleScanner.startScan(null, settings, scanCallback)
            _isScanning.value = true
        } catch (e: Exception) {
            Log.e(TAG, "Error iniciando escaneo BLE: ${e.message}", e)
            _isScanning.value = false
            _errorMessage.value = "No se pudo iniciar el escaneo Bluetooth: ${e.message}"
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

            val discovered = DiscoveredBleScale(
                macAddress = deviceMac,
                name = effectiveName,
                rssi = result.rssi,
                lastWeightKg = parsed.weightKg,
                isOkokProtocol = true,
                lastSeenMs = System.currentTimeMillis()
            )
            discoveredMap[deviceMac] = discovered
            val nowMs = System.currentTimeMillis()
            if (scanForPairingOnly && (nowMs - lastDiscoveredEmitMs >= 350L || discoveredMap.size <= 1)) {
                lastDiscoveredEmitMs = nowMs
                _discoveredScales.value = discoveredMap.values.sortedByDescending { it.rssi }
            }

            // Si estamos emparejando mostramos todas; en lectura normal filtramos por la báscula vinculada si existe
            val paired = _pairedScale.value
            val matchesPaired = paired == null ||
                paired.macAddress.equals(deviceMac, ignoreCase = true) ||
                (parsed.embeddedMac != null && paired.macAddress.equals(parsed.embeddedMac, ignoreCase = true))

            if (!scanForPairingOnly && matchesPaired) {
                if (parsed.rawHex != lastLoggedHex) {
                    lastLoggedHex = parsed.rawHex
                    Log.d(TAG, "Trama BLE: ${parsed.weightKg} kg status=${parsed.statusByte} hex=${parsed.rawHex}")
                }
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
                _liveReading.value = ScaleLiveReading(
                    weightKg = parsed.weightKg,
                    isStable = isStable,
                    stabilityProgress = if (isStable) 1f else progress,
                    stableSamples = stableCount,
                    macAddress = deviceMac,
                    scaleName = paired?.name ?: effectiveName,
                    rawHex = parsed.rawHex,
                    timestampMs = nowMs
                )
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanning.value = false
            _errorMessage.value = "Error en escaneo Bluetooth (código $errorCode)."
        }
    }

    /**
     * Recorre las estructuras AD del ScanRecord buscando Manufacturer Data (0xFF)
     * con firma OKOK/Chipsea (`0xC0 ...`), p. ej. `10 FF C0 0F 03 FC 17 70 0A 01 25 D8 E7 2F 5B C8 E1` -> `10.20 kg`.
     */
    fun parseOkokPacket(rawBytes: ByteArray): OkokParsedPacket? {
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
                        val rawWeight = (wHi shl 8) or wLo
                        val weightKg = rawWeight / 100.0
                        if (weightKg in 0.5..250.0) {
                            val statusByte = if (dataLen >= 8) rawBytes[dataStart + 7].toInt() and 0xFF else null
                            val embeddedMac = if (dataLen >= 15) {
                                (9..14).joinToString(":") { off ->
                                    String.format("%02X", rawBytes[dataStart + off].toInt() and 0xFF)
                                }
                            } else {
                                null
                            }
                            val rawHex = (idx until end).joinToString("") { p ->
                                String.format("%02X", rawBytes[p].toInt() and 0xFF)
                            }
                            return OkokParsedPacket(
                                weightKg = weightKg,
                                embeddedMac = embeddedMac,
                                rawHex = rawHex,
                                statusByte = statusByte
                            )
                        }
                    }
                }
            }
            idx = end
        }
        return null
    }
}
