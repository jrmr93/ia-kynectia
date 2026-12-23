package com.kynectia.app.music

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BtAudioDeviceItem(
    val name: String,
    val address: String,
    val isBonded: Boolean,
    val isConnected: Boolean,
    val isAudioDevice: Boolean,
    val isDefault: Boolean,
    val isBonding: Boolean = false
)

data class BluetoothAudioUiState(
    val isSupported: Boolean = true,
    val isEnabled: Boolean = false,
    val hasPermissions: Boolean = false,
    val isScanning: Boolean = false,
    val isConnecting: Boolean = false,
    val connectedDeviceName: String? = null,
    val connectedDeviceAddress: String? = null,
    val defaultDeviceName: String? = null,
    val defaultDeviceAddress: String? = null,
    val pairedDevices: List<BtAudioDeviceItem> = emptyList(),
    val discoveredDevices: List<BtAudioDeviceItem> = emptyList(),
    val statusMessage: String? = null
)

/**
 * Gestor universal de audio Bluetooth para Kynectia Mobile.
 * - Guarda el dispositivo de audio predeterminado en SharedPreferences.
 * - Pulsación corta: fuerza la conexión A2DP/Headset al dispositivo predeterminado.
 * - Pulsación larga: abre el panel para escanear, vincular y elegir predeterminado.
 */
object BluetoothAudioManager {
    private const val PREFS_NAME = "kynectia_bluetooth_audio_prefs"
    private const val KEY_DEFAULT_ADDR = "default_bt_address"
    private const val KEY_DEFAULT_NAME = "default_bt_name"

    private val _state = MutableStateFlow(BluetoothAudioUiState())
    val state: StateFlow<BluetoothAudioUiState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var a2dpProxy: BluetoothA2dp? = null
    @Volatile
    private var headsetProxy: BluetoothHeadset? = null
    @Volatile
    private var receiverRegistered: Boolean = false
    @Volatile
    private var pendingConnectAfterBondAddress: String? = null
    @Volatile
    private var appContextRef: Context? = null

    private val discoveredMap = LinkedHashMap<String, BluetoothDevice>()

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasPermissions(context: Context): Boolean {
        return requiredPermissions().all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun getAdapter(context: Context): BluetoothAdapter? {
        val mgr = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return mgr?.adapter
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getDefaultAddress(context: Context): String? =
        prefs(context).getString(KEY_DEFAULT_ADDR, null)?.takeIf { it.isNotBlank() }

    fun getDefaultName(context: Context): String? =
        prefs(context).getString(KEY_DEFAULT_NAME, null)?.takeIf { it.isNotBlank() }

    fun setDefaultDevice(context: Context, address: String, name: String) {
        prefs(context).edit()
            .putString(KEY_DEFAULT_ADDR, address)
            .putString(KEY_DEFAULT_NAME, name)
            .apply()
        setStatus("Predeterminado: $name")
        refreshState(context)
    }

    fun clearDefaultDevice(context: Context) {
        prefs(context).edit()
            .remove(KEY_DEFAULT_ADDR)
            .remove(KEY_DEFAULT_NAME)
            .apply()
        setStatus("Dispositivo predeterminado eliminado")
        refreshState(context)
    }

    private fun setStatus(msg: String?, autoClearMs: Long = 4500L) {
        _state.value = _state.value.copy(statusMessage = msg)
        if (msg != null && autoClearMs > 0L) {
            scope.launch {
                delay(autoClearMs)
                if (_state.value.statusMessage == msg) {
                    _state.value = _state.value.copy(statusMessage = null)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun isAudioClass(device: BluetoothDevice): Boolean {
        return try {
            val btClass = device.bluetoothClass ?: return false
            val major = btClass.majorDeviceClass
            major == BluetoothClass.Device.Major.AUDIO_VIDEO ||
                btClass.hasService(BluetoothClass.Service.AUDIO) ||
                btClass.hasService(BluetoothClass.Service.RENDER)
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String {
        return try {
            device.name?.takeIf { it.isNotBlank() } ?: device.address
        } catch (_: Exception) {
            try { device.address } catch (_: Exception) { "Dispositivo Bluetooth" }
        }
    }

    private fun ensureReceiverAndProxies(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        val adapter = getAdapter(appCtx) ?: return

        if (!receiverRegistered) {
            try {
                val filter = IntentFilter().apply {
                    addAction(BluetoothDevice.ACTION_FOUND)
                    addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
                    addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                    addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                    addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                    addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                    addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
                }
                ContextCompat.registerReceiver(
                    appCtx,
                    btReceiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                receiverRegistered = true
            } catch (_: Exception) {}
        }

        if (hasPermissions(appCtx) && adapter.isEnabled) {
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastProxyRequestMs >= 30_000L) {
                lastProxyRequestMs = nowMs
                if (a2dpProxy == null && !a2dpProxyRequested) {
                    a2dpProxyRequested = true
                    try {
                        adapter.getProfileProxy(appCtx, profileListener, BluetoothProfile.A2DP)
                    } catch (_: Exception) {
                        a2dpProxyRequested = false
                    }
                }
                if (headsetProxy == null && !headsetProxyRequested) {
                    headsetProxyRequested = true
                    try {
                        adapter.getProfileProxy(appCtx, profileListener, BluetoothProfile.HEADSET)
                    } catch (_: Exception) {
                        headsetProxyRequested = false
                    }
                }
            }
        }
    }

    @Volatile
    private var lastProxyRequestMs: Long = 0L
    @Volatile
    private var a2dpProxyRequested: Boolean = false
    @Volatile
    private var headsetProxyRequested: Boolean = false
    @Volatile
    private var lastConnectedRefreshMs: Long = 0L

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            when (profile) {
                BluetoothProfile.A2DP -> {
                    a2dpProxy = proxy as? BluetoothA2dp
                    a2dpProxyRequested = false
                }
                BluetoothProfile.HEADSET -> {
                    headsetProxy = proxy as? BluetoothHeadset
                    headsetProxyRequested = false
                }
            }
            val now = System.currentTimeMillis()
            if (now - lastConnectedRefreshMs >= 2_000L) {
                lastConnectedRefreshMs = now
                appContextRef?.let { refreshState(it) }
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                BluetoothProfile.A2DP -> {
                    a2dpProxy = null
                    a2dpProxyRequested = false
                }
                BluetoothProfile.HEADSET -> {
                    headsetProxy = null
                    headsetProxyRequested = false
                }
            }
            // NO llamar a refreshState() aquí: evita bucle infinito getProfileProxy <-> onServiceDisconnected en Android 16
        }
    }

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (device != null && hasPermissions(context)) {
                        val addr = try { device.address } catch (_: Exception) { null }
                        if (!addr.isNullOrBlank()) {
                            discoveredMap[addr] = device
                            refreshState(context)
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _state.value = _state.value.copy(isScanning = true)
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _state.value = _state.value.copy(isScanning = false)
                    refreshState(context)
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    if (device != null && bondState == BluetoothDevice.BOND_BONDED) {
                        val addr = try { device.address } catch (_: Exception) { null }
                        val name = safeDeviceName(device)
                        setStatus("Vinculado: $name")
                        if (addr != null && addr == pendingConnectAfterBondAddress) {
                            pendingConnectAfterBondAddress = null
                            if (getDefaultAddress(context) == null) {
                                setDefaultDevice(context, addr, name)
                            }
                            connectToDevice(context, addr, name)
                        }
                    } else if (bondState == BluetoothDevice.BOND_NONE) {
                        pendingConnectAfterBondAddress = null
                    }
                    refreshState(context)
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    refreshState(context)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshState(context: Context) {
        val appCtx = context.applicationContext
        val adapter = getAdapter(appCtx)
        val defaultAddr = getDefaultAddress(appCtx)
        val defaultName = getDefaultName(appCtx)

        if (adapter == null) {
            _state.value = _state.value.copy(
                isSupported = false,
                isEnabled = false,
                hasPermissions = false,
                defaultDeviceAddress = defaultAddr,
                defaultDeviceName = defaultName
            )
            return
        }

        val granted = hasPermissions(appCtx)
        ensureReceiverAndProxies(appCtx)

        val enabled = try { adapter.isEnabled } catch (_: Exception) { false }
        if (!granted || !enabled) {
            _state.value = _state.value.copy(
                isSupported = true,
                isEnabled = enabled,
                hasPermissions = granted,
                isScanning = false,
                defaultDeviceAddress = defaultAddr,
                defaultDeviceName = defaultName,
                connectedDeviceAddress = null,
                connectedDeviceName = null
            )
            return
        }

        val connectedAddrs = mutableSetOf<String>()
        var connectedPrimary: BluetoothDevice? = null
        try {
            a2dpProxy?.connectedDevices?.forEach { dev ->
                connectedAddrs.add(dev.address)
                if (connectedPrimary == null) connectedPrimary = dev
            }
        } catch (_: Exception) {}
        try {
            headsetProxy?.connectedDevices?.forEach { dev ->
                connectedAddrs.add(dev.address)
                if (connectedPrimary == null) connectedPrimary = dev
            }
        } catch (_: Exception) {}

        val bondedList = try {
            adapter.bondedDevices.orEmpty().map { dev ->
                val addr = dev.address
                BtAudioDeviceItem(
                    name = safeDeviceName(dev),
                    address = addr,
                    isBonded = true,
                    isConnected = connectedAddrs.contains(addr),
                    isAudioDevice = isAudioClass(dev),
                    isDefault = addr.equals(defaultAddr, ignoreCase = true)
                )
            }.sortedWith(
                compareByDescending<BtAudioDeviceItem> { it.isConnected }
                    .thenByDescending { it.isDefault }
                    .thenByDescending { it.isAudioDevice }
                    .thenBy { it.name.lowercase() }
            )
        } catch (_: Exception) {
            emptyList()
        }

        val bondedAddresses = bondedList.map { it.address }.toSet()
        val discoveredList = discoveredMap.values
            .filter { dev ->
                val addr = try { dev.address } catch (_: Exception) { "" }
                addr.isNotBlank() && !bondedAddresses.contains(addr)
            }
            .map { dev ->
                val addr = dev.address
                val name = safeDeviceName(dev)
                val bonding = try { dev.bondState == BluetoothDevice.BOND_BONDING } catch (_: Exception) { false }
                BtAudioDeviceItem(
                    name = name,
                    address = addr,
                    isBonded = false,
                    isConnected = false,
                    isAudioDevice = isAudioClass(dev),
                    isDefault = addr.equals(defaultAddr, ignoreCase = true),
                    isBonding = bonding
                )
            }
            .sortedWith(
                compareByDescending<BtAudioDeviceItem> { it.isAudioDevice }
                    .thenByDescending { it.name != it.address }
                    .thenBy { it.name.lowercase() }
            )

        val scanning = try { adapter.isDiscovering } catch (_: Exception) { _state.value.isScanning }

        _state.value = _state.value.copy(
            isSupported = true,
            isEnabled = enabled,
            hasPermissions = true,
            isScanning = scanning,
            connectedDeviceAddress = connectedPrimary?.address,
            connectedDeviceName = connectedPrimary?.let { safeDeviceName(it) },
            defaultDeviceAddress = defaultAddr,
            defaultDeviceName = defaultName,
            pairedDevices = bondedList,
            discoveredDevices = discoveredList
        )
    }

    @SuppressLint("MissingPermission")
    fun startScan(context: Context) {
        val appCtx = context.applicationContext
        val adapter = getAdapter(appCtx) ?: return
        if (!hasPermissions(appCtx)) {
            setStatus("Concede permisos de Bluetooth para escanear")
            return
        }
        if (!adapter.isEnabled) {
            setStatus("Activa el Bluetooth para escanear dispositivos")
            openBluetoothSettings(appCtx)
            return
        }
        ensureReceiverAndProxies(appCtx)
        discoveredMap.clear()
        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            val started = adapter.startDiscovery()
            _state.value = _state.value.copy(isScanning = started)
            if (started) {
                setStatus("Escaneando dispositivos de audio cercanos...", autoClearMs = 6000L)
            } else {
                setStatus("No se pudo iniciar el escaneo Bluetooth")
            }
        } catch (_: Exception) {
            setStatus("Error al iniciar escaneo Bluetooth")
        }
        refreshState(appCtx)
    }

    @SuppressLint("MissingPermission")
    fun stopScan(context: Context) {
        val adapter = getAdapter(context) ?: return
        if (!hasPermissions(context)) return
        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
        } catch (_: Exception) {}
        _state.value = _state.value.copy(isScanning = false)
    }

    @SuppressLint("MissingPermission")
    fun pairAndConnect(context: Context, address: String, name: String) {
        val appCtx = context.applicationContext
        val adapter = getAdapter(appCtx) ?: return
        if (!hasPermissions(appCtx)) return
        stopScan(appCtx)
        try {
            val device = adapter.getRemoteDevice(address)
            if (device.bondState == BluetoothDevice.BOND_BONDED) {
                connectToDevice(appCtx, address, name)
            } else {
                pendingConnectAfterBondAddress = address
                setStatus("Vinculando con $name...")
                device.createBond()
                refreshState(appCtx)
            }
        } catch (_: Exception) {
            setStatus("No se pudo vincular con $name")
        }
    }

    /**
     * Acción de pulsación corta en el botón Bluetooth:
     * Fuerza la conexión al dispositivo guardado como predeterminado.
     * Devuelve `false` si todavía no hay un dispositivo predeterminado (para abrir el panel).
     */
    fun forceConnectDefault(context: Context): Boolean {
        val appCtx = context.applicationContext
        refreshState(appCtx)
        val defaultAddr = getDefaultAddress(appCtx)
        val defaultName = getDefaultName(appCtx) ?: defaultAddr
        if (defaultAddr.isNullOrBlank()) {
            setStatus("Elige primero un dispositivo Bluetooth predeterminado")
            return false
        }
        if (!hasPermissions(appCtx)) {
            setStatus("Concede permisos de Bluetooth para conectar")
            return false
        }
        val adapter = getAdapter(appCtx)
        if (adapter == null || !adapter.isEnabled) {
            setStatus("Activa el Bluetooth en tu dispositivo")
            openBluetoothSettings(appCtx)
            return true
        }
        connectToDevice(appCtx, defaultAddr, defaultName ?: "Audio Bluetooth")
        return true
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(context: Context, address: String, name: String) {
        val appCtx = context.applicationContext
        val adapter = getAdapter(appCtx) ?: return
        if (!hasPermissions(appCtx)) return
        ensureReceiverAndProxies(appCtx)
        stopScan(appCtx)

        val device = try {
            adapter.getRemoteDevice(address)
        } catch (_: Exception) {
            setStatus("Dirección Bluetooth no válida")
            return
        }

        if (device.bondState != BluetoothDevice.BOND_BONDED) {
            pendingConnectAfterBondAddress = address
            setStatus("Vinculando con $name...")
            try { device.createBond() } catch (_: Exception) {}
            return
        }

        _state.value = _state.value.copy(isConnecting = true)
        setStatus("Forzando conexión con $name...", autoClearMs = 6000L)

        scope.launch {
            // Esperar brevemente si los proxies A2DP/Headset acaban de inicializarse
            if (a2dpProxy == null) {
                delay(450)
            }
            val a2dp = a2dpProxy
            val hfp = headsetProxy

            var triggered = false
            // 1. Intentar forzar conexión directa de perfil A2DP (audio multimedia)
            if (a2dp != null) {
                triggered = invokeProfileConnect(a2dp, device) || triggered
                invokeSetActiveDevice(a2dp, device)
            }
            // 2. También intentar perfil Headset (manos libres / auriculares)
            if (hfp != null) {
                triggered = invokeProfileConnect(hfp, device) || triggered
            }

            delay(1800)
            refreshState(appCtx)
            _state.value = _state.value.copy(isConnecting = false)

            val nowConnected = _state.value.connectedDeviceAddress.equals(address, ignoreCase = true)
            if (nowConnected) {
                setStatus("Conectado a $name")
            } else if (triggered) {
                setStatus("Solicitud enviada a $name (asegúrate de que esté encendido)")
            } else {
                setStatus("Abriendo ajustes Bluetooth para conectar $name")
                openBluetoothSettings(appCtx)
            }
        }
    }

    private fun invokeProfileConnect(proxy: BluetoothProfile, device: BluetoothDevice): Boolean {
        return try {
            val method = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
            method.isAccessible = true
            val result = method.invoke(proxy, device)
            (result as? Boolean) ?: true
        } catch (_: Exception) {
            false
        }
    }

    private fun invokeSetActiveDevice(proxy: BluetoothProfile, device: BluetoothDevice) {
        try {
            val method = proxy.javaClass.getMethod("setActiveDevice", BluetoothDevice::class.java)
            method.isAccessible = true
            method.invoke(proxy, device)
        } catch (_: Exception) {}
    }

    fun openBluetoothSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }
}
