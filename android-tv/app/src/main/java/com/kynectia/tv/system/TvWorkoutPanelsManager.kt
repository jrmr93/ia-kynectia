package com.kynectia.tv.system

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Gestiona el estado de visibilidad de los paneles flotantes (modals) durante el entrenamiento
 * en Android TV y la tecla de atajo configurable del control remoto para ocultarlos/mostrarlos
 * con respuesta inmediata (mismo comportamiento que el botón superior en pantalla).
 */
object TvWorkoutPanelsManager {
    private const val PREFS_NAME = "kynectia_tv_panels_prefs"
    private const val KEY_TOGGLE_KEY_CODE = "panels_toggle_key_code"
    private const val KEY_TOGGLE_SCAN_CODE = "panels_toggle_scan_code"
    private const val KEY_TOGGLE_KEY_LABEL = "panels_toggle_key_label"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _isPanelsHidden = MutableStateFlow(false)
    val isPanelsHidden: StateFlow<Boolean> = _isPanelsHidden.asStateFlow()

    private val _toggleKeyBinding = MutableStateFlow(TvMouseToggleKeyBinding())
    val toggleKeyBinding: StateFlow<TvMouseToggleKeyBinding> = _toggleKeyBinding.asStateFlow()

    private val _isCapturingToggleKey = MutableStateFlow(false)
    val isCapturingToggleKey: StateFlow<Boolean> = _isCapturingToggleKey.asStateFlow()

    private val _captureError = MutableStateFlow<String?>(null)
    val captureError: StateFlow<String?> = _captureError.asStateFlow()

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = p
                    val savedKeyCode = p.getInt(KEY_TOGGLE_KEY_CODE, -1)
                    val savedScanCode = p.getInt(KEY_TOGGLE_SCAN_CODE, 0)
                    val savedLabel = p.getString(KEY_TOGGLE_KEY_LABEL, "") ?: ""
                    if (savedKeyCode > 0 || savedScanCode > 0) {
                        _toggleKeyBinding.value = TvMouseToggleKeyBinding(
                            keyCode = savedKeyCode,
                            scanCode = savedScanCode,
                            label = savedLabel.ifBlank { TvMouseModeManager.formatKeyLabel(savedKeyCode, savedScanCode) }
                        )
                    }
                }
            }
        }
    }

    fun setPanelsHidden(hidden: Boolean, showFeedback: Boolean = false) {
        val changed = _isPanelsHidden.value != hidden
        _isPanelsHidden.value = hidden
        if (showFeedback && changed) {
            TvMouseModeManager.showToast(
                message = if (hidden) "Paneles ocultos" else "Paneles visibles",
                isAccent = !hidden,
                kind = TvOverlayToastKind.PANELS
            )
        }
    }

    fun togglePanelsHidden(showFeedback: Boolean = false) {
        setPanelsHidden(!_isPanelsHidden.value, showFeedback = showFeedback)
    }

    fun matchesKey(keyCode: Int, scanCode: Int): Boolean {
        val binding = _toggleKeyBinding.value
        if (!binding.isAssigned) return false
        return if (binding.keyCode > 0) keyCode == binding.keyCode else scanCode == binding.scanCode
    }

    fun startKeyCapture() {
        TvMouseModeManager.cancelKeyCapture()
        TvVolumeKeysManager.cancelKeyCapture()
        _captureError.value = null
        _isCapturingToggleKey.value = true
    }

    fun cancelKeyCapture() {
        _isCapturingToggleKey.value = false
        _captureError.value = null
    }

    fun clearToggleKey(context: Context) {
        init(context)
        _toggleKeyBinding.value = TvMouseToggleKeyBinding()
        prefs?.edit()
            ?.remove(KEY_TOGGLE_KEY_CODE)
            ?.remove(KEY_TOGGLE_SCAN_CODE)
            ?.remove(KEY_TOGGLE_KEY_LABEL)
            ?.apply()
        TvMouseModeManager.showToast(
            message = "Tecla para ocultar paneles eliminada",
            isAccent = false,
            kind = TvOverlayToastKind.PANELS
        )
    }

    private fun saveToggleKey(context: Context, keyCode: Int, scanCode: Int, label: String) {
        init(context)
        val binding = TvMouseToggleKeyBinding(keyCode = keyCode, scanCode = scanCode, label = label)
        _toggleKeyBinding.value = binding
        prefs?.edit()
            ?.putInt(KEY_TOGGLE_KEY_CODE, keyCode)
            ?.putInt(KEY_TOGGLE_SCAN_CODE, scanCode)
            ?.putString(KEY_TOGGLE_KEY_LABEL, label)
            ?.apply()
        _isCapturingToggleKey.value = false
        _captureError.value = null
        TvMouseModeManager.showToast(
            message = "Tecla guardada: $label (pulsa en entrenamiento para ocultar/mostrar paneles)",
            isAccent = true,
            kind = TvOverlayToastKind.PANELS
        )
    }

    /**
     * Captura la tecla pulsada por el usuario en el modal de asignación.
     * Consume todos los eventos mientras la captura está activa.
     */
    fun handleCaptureKeyEvent(context: Context, event: KeyEvent): Boolean {
        if (!_isCapturingToggleKey.value) return false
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
            _captureError.value = "Esa tecla está reservada para la navegación o el sistema. Prueba otra (p. ej. Menú, Info, Play/Pausa, Mute o un botón de color)."
            return true
        }

        if (TvMouseModeManager.matchesKey(keyCode, scanCode)) {
            _captureError.value = "Esa tecla ya está asignada al Modo Mouse. Elige otra tecla del control."
            return true
        }

        if (TvVolumeKeysManager.matchesVolumeUp(keyCode, scanCode)) {
            _captureError.value = "Esa tecla ya está asignada para subir volumen. Elige otra tecla del control."
            return true
        }

        if (TvVolumeKeysManager.matchesVolumeDown(keyCode, scanCode)) {
            _captureError.value = "Esa tecla ya está asignada para bajar volumen. Elige otra tecla del control."
            return true
        }

        if (keyCode <= 0 && scanCode <= 0) {
            _captureError.value = "No se pudo identificar esa tecla. Intenta con otro botón del control."
            return true
        }

        val label = TvMouseModeManager.formatKeyLabel(keyCode, scanCode)
        saveToggleKey(context, if (keyCode > 0) keyCode else -1, scanCode, label)
        return true
    }

    /**
     * Intercepta la tecla rápida asignada cuando la TV está en entrenamiento y
     * alterna la visibilidad de los paneles de inmediato al pulsarla (igual que
     * presionar el botón superior en pantalla).
     */
    fun handleToggleShortcutKeyEvent(
        event: KeyEvent,
        isInWorkout: Boolean
    ): Boolean {
        if (!isInWorkout) return false
        if (!matchesKey(event.keyCode, event.scanCode)) return false

        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            togglePanelsHidden(showFeedback = true)
        }
        return true
    }

    fun cancelToggleKeyPending() {
        // Sin temporizador pendiente: la tecla responde de inmediato en ACTION_DOWN.
    }
}
