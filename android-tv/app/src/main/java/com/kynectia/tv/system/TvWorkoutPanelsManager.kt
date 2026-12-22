package com.kynectia.tv.system

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Gestiona el estado de visibilidad de los paneles flotantes (modals) durante el entrenamiento
 * en Android TV y la tecla de atajo configurable del control remoto para ocultarlos/mostrarlos
 * (misma experiencia de captura y pulsación larga que el Modo Mouse).
 */
object TvWorkoutPanelsManager {
    private const val PREFS_NAME = "kynectia_tv_panels_prefs"
    private const val KEY_TOGGLE_KEY_CODE = "panels_toggle_key_code"
    private const val KEY_TOGGLE_SCAN_CODE = "panels_toggle_scan_code"
    private const val KEY_TOGGLE_KEY_LABEL = "panels_toggle_key_label"
    private const val TOGGLE_LONG_PRESS_MS = 500L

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

    private val mainHandler = Handler(Looper.getMainLooper())
    private var toggleKeyIsDown = false
    private var toggleLongPressTriggered = false
    private var savedToggleDownEvent: KeyEvent? = null

    private val toggleLongPressRunnable = Runnable {
        if (toggleKeyIsDown && !toggleLongPressTriggered) {
            toggleLongPressTriggered = true
            togglePanelsHidden(showFeedback = true)
        }
    }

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
        cancelToggleKeyPending()
        TvMouseModeManager.cancelKeyCapture()
        _captureError.value = null
        _isCapturingToggleKey.value = true
    }

    fun cancelKeyCapture() {
        _isCapturingToggleKey.value = false
        _captureError.value = null
    }

    fun clearToggleKey(context: Context) {
        init(context)
        cancelToggleKeyPending()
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
            message = "Tecla guardada: $label (mantén pulsada en entrenamiento)",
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

        if (keyCode <= 0 && scanCode <= 0) {
            _captureError.value = "No se pudo identificar esa tecla. Intenta con otro botón del control."
            return true
        }

        val label = TvMouseModeManager.formatKeyLabel(keyCode, scanCode)
        saveToggleKey(context, if (keyCode > 0) keyCode else -1, scanCode, label)
        return true
    }

    /**
     * Intercepta la tecla rápida asignada cuando la TV está en entrenamiento:
     * - Pulsación larga (~500 ms o FLAG_LONG_PRESS): oculta o muestra los paneles flotantes.
     * - Pulsación corta: reenvía el par DOWN/UP normal mediante [replayShortPress].
     */
    fun handleToggleShortcutKeyEvent(
        event: KeyEvent,
        isInWorkout: Boolean,
        replayShortPress: (downEvent: KeyEvent, upEvent: KeyEvent) -> Unit
    ): Boolean {
        if (!isInWorkout) return false
        if (!matchesKey(event.keyCode, event.scanCode)) return false

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if ((event.flags and KeyEvent.FLAG_LONG_PRESS) != 0 && !toggleLongPressTriggered) {
                    toggleLongPressTriggered = true
                    toggleKeyIsDown = true
                    mainHandler.removeCallbacks(toggleLongPressRunnable)
                    togglePanelsHidden(showFeedback = true)
                    return true
                }
                if (event.repeatCount > 0 || toggleKeyIsDown) {
                    return true
                }
                toggleKeyIsDown = true
                toggleLongPressTriggered = false
                savedToggleDownEvent = KeyEvent(event)
                mainHandler.removeCallbacks(toggleLongPressRunnable)
                mainHandler.postDelayed(toggleLongPressRunnable, TOGGLE_LONG_PRESS_MS)
                return true
            }
            KeyEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(toggleLongPressRunnable)
                val wasDown = toggleKeyIsDown
                val didToggle = toggleLongPressTriggered
                val downCopy = savedToggleDownEvent
                toggleKeyIsDown = false
                toggleLongPressTriggered = false
                savedToggleDownEvent = null

                if (wasDown && !didToggle && downCopy != null) {
                    val canceled = (event.flags and KeyEvent.FLAG_CANCELED) != 0
                    if (!canceled) {
                        replayShortPress(downCopy, KeyEvent(event))
                    }
                }
                return true
            }
        }
        return true
    }

    fun cancelToggleKeyPending() {
        mainHandler.removeCallbacks(toggleLongPressRunnable)
        toggleKeyIsDown = false
        toggleLongPressTriggered = false
        savedToggleDownEvent = null
    }
}
