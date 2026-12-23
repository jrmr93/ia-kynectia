package com.kynectia.tv.system

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent
import com.kynectia.tv.music.TvMusicControlManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TvVolumeKeyAction { UP, DOWN }

/**
 * Gestiona las teclas rápidas configurables del control remoto para subir y bajar
 * el volumen del modo actual de reproducción (API Spotify, Audio TV o Bluetooth),
 * usando exactamente el mismo flujo de captura que Modo Mouse y Ocultar Paneles.
 */
object TvVolumeKeysManager {
    private const val PREFS_NAME = "kynectia_tv_volume_keys_prefs"
    private const val KEY_UP_CODE = "vol_up_key_code"
    private const val KEY_UP_SCAN = "vol_up_scan_code"
    private const val KEY_UP_LABEL = "vol_up_key_label"
    private const val KEY_DOWN_CODE = "vol_down_key_code"
    private const val KEY_DOWN_SCAN = "vol_down_scan_code"
    private const val KEY_DOWN_LABEL = "vol_down_key_label"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _volumeUpBinding = MutableStateFlow(TvMouseToggleKeyBinding())
    val volumeUpBinding: StateFlow<TvMouseToggleKeyBinding> = _volumeUpBinding.asStateFlow()

    private val _volumeDownBinding = MutableStateFlow(TvMouseToggleKeyBinding())
    val volumeDownBinding: StateFlow<TvMouseToggleKeyBinding> = _volumeDownBinding.asStateFlow()

    private val _capturingAction = MutableStateFlow<TvVolumeKeyAction?>(null)
    val capturingAction: StateFlow<TvVolumeKeyAction?> = _capturingAction.asStateFlow()

    private val _captureError = MutableStateFlow<String?>(null)
    val captureError: StateFlow<String?> = _captureError.asStateFlow()

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = p
                    _volumeUpBinding.value = loadBinding(p, KEY_UP_CODE, KEY_UP_SCAN, KEY_UP_LABEL)
                    _volumeDownBinding.value = loadBinding(p, KEY_DOWN_CODE, KEY_DOWN_SCAN, KEY_DOWN_LABEL)
                }
            }
        }
    }

    private fun loadBinding(
        p: SharedPreferences,
        codeKey: String,
        scanKey: String,
        labelKey: String
    ): TvMouseToggleKeyBinding {
        val code = p.getInt(codeKey, -1)
        val scan = p.getInt(scanKey, 0)
        val label = p.getString(labelKey, "") ?: ""
        return if (code > 0 || scan > 0) {
            TvMouseToggleKeyBinding(
                keyCode = code,
                scanCode = scan,
                label = label.ifBlank { TvMouseModeManager.formatKeyLabel(code, scan) }
            )
        } else {
            TvMouseToggleKeyBinding()
        }
    }

    private fun matchesBinding(binding: TvMouseToggleKeyBinding, keyCode: Int, scanCode: Int): Boolean {
        if (!binding.isAssigned) return false
        return if (binding.keyCode > 0) keyCode == binding.keyCode else scanCode == binding.scanCode
    }

    fun matchesVolumeUp(keyCode: Int, scanCode: Int): Boolean =
        matchesBinding(_volumeUpBinding.value, keyCode, scanCode)

    fun matchesVolumeDown(keyCode: Int, scanCode: Int): Boolean =
        matchesBinding(_volumeDownBinding.value, keyCode, scanCode)

    fun startKeyCapture(action: TvVolumeKeyAction) {
        TvMouseModeManager.cancelKeyCapture()
        TvWorkoutPanelsManager.cancelKeyCapture()
        _captureError.value = null
        _capturingAction.value = action
    }

    fun cancelKeyCapture() {
        _capturingAction.value = null
        _captureError.value = null
    }

    fun clearKey(context: Context, action: TvVolumeKeyAction) {
        init(context)
        val p = prefs ?: return
        when (action) {
            TvVolumeKeyAction.UP -> {
                _volumeUpBinding.value = TvMouseToggleKeyBinding()
                p.edit().remove(KEY_UP_CODE).remove(KEY_UP_SCAN).remove(KEY_UP_LABEL).apply()
                TvMouseModeManager.showToast("Tecla para subir volumen eliminada", isAccent = false)
            }
            TvVolumeKeyAction.DOWN -> {
                _volumeDownBinding.value = TvMouseToggleKeyBinding()
                p.edit().remove(KEY_DOWN_CODE).remove(KEY_DOWN_SCAN).remove(KEY_DOWN_LABEL).apply()
                TvMouseModeManager.showToast("Tecla para bajar volumen eliminada", isAccent = false)
            }
        }
    }

    private fun saveKey(
        context: Context,
        action: TvVolumeKeyAction,
        keyCode: Int,
        scanCode: Int,
        label: String
    ) {
        init(context)
        val binding = TvMouseToggleKeyBinding(keyCode = keyCode, scanCode = scanCode, label = label)
        val p = prefs ?: return
        when (action) {
            TvVolumeKeyAction.UP -> {
                _volumeUpBinding.value = binding
                p.edit()
                    .putInt(KEY_UP_CODE, keyCode)
                    .putInt(KEY_UP_SCAN, scanCode)
                    .putString(KEY_UP_LABEL, label)
                    .apply()
                TvMouseModeManager.showToast("Subir volumen asignado: $label", isAccent = true)
            }
            TvVolumeKeyAction.DOWN -> {
                _volumeDownBinding.value = binding
                p.edit()
                    .putInt(KEY_DOWN_CODE, keyCode)
                    .putInt(KEY_DOWN_SCAN, scanCode)
                    .putString(KEY_DOWN_LABEL, label)
                    .apply()
                TvMouseModeManager.showToast("Bajar volumen asignado: $label", isAccent = true)
            }
        }
        _capturingAction.value = null
        _captureError.value = null
    }

    fun handleCaptureKeyEvent(context: Context, event: KeyEvent): Boolean {
        val action = _capturingAction.value ?: return false
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) {
            return true
        }

        val keyCode = event.keyCode
        val scanCode = event.scanCode

        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            cancelKeyCapture()
            return true
        }

        if (TvMouseModeManager.isReservedKey(keyCode)) {
            _captureError.value = "Esa tecla está reservada para navegación o sistema. Elige otra (p. ej. Canal+/Canal-, botones de color, Avance/Retroceso, Info o Menú)."
            return true
        }

        if (TvMouseModeManager.matchesKey(keyCode, scanCode)) {
            _captureError.value = "Esa tecla ya está asignada al Modo Mouse. Elige otra tecla."
            return true
        }

        if (TvWorkoutPanelsManager.matchesKey(keyCode, scanCode)) {
            _captureError.value = "Esa tecla ya está asignada para ocultar paneles. Elige otra tecla."
            return true
        }

        val conflictOther = when (action) {
            TvVolumeKeyAction.UP -> matchesVolumeDown(keyCode, scanCode)
            TvVolumeKeyAction.DOWN -> matchesVolumeUp(keyCode, scanCode)
        }
        if (conflictOther) {
            _captureError.value = if (action == TvVolumeKeyAction.UP) {
                "Esa tecla ya está asignada para bajar volumen. Elige otra distinta."
            } else {
                "Esa tecla ya está asignada para subir volumen. Elige otra distinta."
            }
            return true
        }

        if (keyCode <= 0 && scanCode <= 0) {
            _captureError.value = "No se pudo identificar esa tecla. Intenta con otro botón del control."
            return true
        }

        val label = TvMouseModeManager.formatKeyLabel(keyCode, scanCode)
        saveKey(context, action, if (keyCode > 0) keyCode else -1, scanCode, label)
        return true
    }

    /**
     * Intercepta la tecla asignada de volumen y ajusta inmediatamente (también al mantener pulsado)
     * el volumen del modo actual de reproducción de la cuenta.
     */
    fun handleVolumeShortcutKeyEvent(context: Context, event: KeyEvent): Boolean {
        val isUp = matchesVolumeUp(event.keyCode, event.scanCode)
        val isDown = !isUp && matchesVolumeDown(event.keyCode, event.scanCode)
        if (!isUp && !isDown) return false

        if (event.action == KeyEvent.ACTION_DOWN) {
            TvMusicControlManager.adjustCurrentPlaybackVolume(context, isUp = isUp)
        }
        return true
    }
}
