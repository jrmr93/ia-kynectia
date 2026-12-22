package com.kynectia.tv.system

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.kynectia.tv.ui.TvDisplayOrientation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

data class TvMouseToggleKeyBinding(
    val keyCode: Int = -1,
    val scanCode: Int = 0,
    val label: String = ""
) {
    val isAssigned: Boolean get() = keyCode > 0 || scanCode > 0
}

enum class TvOverlayToastKind {
    MOUSE,
    PANELS
}

data class TvMouseToast(
    val id: Long = 0L,
    val message: String = "",
    val isAccent: Boolean = true,
    val kind: TvOverlayToastKind = TvOverlayToastKind.MOUSE
)

data class TvMouseCursorState(
    val x: Float = 0f,
    val y: Float = 0f,
    val isPressed: Boolean = false,
    val isHolding: Boolean = false,
    val clickPulseId: Long = 0L,
    val isInitialized: Boolean = false
)

/**
 * Gestiona el Modo Mouse de Kynectia TV:
 * - Persiste el estado (on/off) y la tecla de acceso rápido en SharedPreferences.
 * - Mueve el puntero con las teclas de dirección del control remoto (con aceleración suave a 60 fps).
 * - El botón central / OK realiza clic (ACTION_DOWN + ACTION_UP) y la pulsación larga
 *   mantiene pulsado (permite activar onLongClick y arrastrar/hacer scroll con D-Pad mientras se mantiene).
 * - Permite asignar una tecla del control remoto para conmutar el Modo Mouse al mantenerla pulsada.
 * - Compatible con todas las orientaciones de pantalla (0°, 90°, 180°, 270° y Vertical Completa).
 */
object TvMouseModeManager {
    private const val PREFS_NAME = "kynectia_tv_mouse_prefs"
    private const val KEY_MOUSE_MODE_ENABLED = "mouse_mode_enabled"
    private const val KEY_TOGGLE_KEY_CODE = "mouse_toggle_key_code"
    private const val KEY_TOGGLE_SCAN_CODE = "mouse_toggle_scan_code"
    private const val KEY_TOGGLE_KEY_LABEL = "mouse_toggle_key_label"
    private const val TOGGLE_LONG_PRESS_MS = 500L

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _isEnabled = MutableStateFlow(false)
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _cursorState = MutableStateFlow(TvMouseCursorState())
    val cursorState: StateFlow<TvMouseCursorState> = _cursorState.asStateFlow()

    private val _toggleKeyBinding = MutableStateFlow(TvMouseToggleKeyBinding())
    val toggleKeyBinding: StateFlow<TvMouseToggleKeyBinding> = _toggleKeyBinding.asStateFlow()

    private val _isCapturingToggleKey = MutableStateFlow(false)
    val isCapturingToggleKey: StateFlow<Boolean> = _isCapturingToggleKey.asStateFlow()

    private val _captureError = MutableStateFlow<String?>(null)
    val captureError: StateFlow<String?> = _captureError.asStateFlow()

    private val _toastMessage = MutableStateFlow<TvMouseToast?>(null)
    val toastMessage: StateFlow<TvMouseToast?> = _toastMessage.asStateFlow()

    private var toastSeq = 0L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var choreographer: Choreographer? = null
    private var isLoopScheduled = false
    private var lastFrameTimeNanos = 0L
    private var moveStartUptimeMs = 0L

    private val pressedDirections = mutableSetOf<Int>()

    private var orientation: TvDisplayOrientation = TvDisplayOrientation.HORIZONTAL
    private var physWidth = 0f
    private var physHeight = 0f
    private var contentWidth = 0f
    private var contentHeight = 0f
    private var windowOffsetX = 0f
    private var windowOffsetY = 0f
    private var density = 1.5f

    private var downTimeMs = 0L
    private var isPointerDown = false
    private var isDispatchingTouch = false
    private var holdThresholdMs = 450L
    private var touchDispatcher: ((MotionEvent) -> Unit)? = null

    // Estado de pulsación larga de la tecla de acceso rápido
    private var appContextRef: Context? = null
    private var toggleKeyIsDown = false
    private var toggleLongPressTriggered = false
    private var savedToggleDownEvent: KeyEvent? = null

    private val toggleLongPressRunnable = Runnable {
        val ctx = appContextRef ?: return@Runnable
        if (toggleKeyIsDown && !toggleLongPressTriggered) {
            toggleLongPressTriggered = true
            toggleEnabled(ctx)
        }
    }

    private val holdIndicatorRunnable = Runnable {
        if (isPointerDown && _isEnabled.value) {
            _cursorState.value = _cursorState.value.copy(isHolding = true)
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            isLoopScheduled = false
            if (!_isEnabled.value || pressedDirections.isEmpty()) {
                lastFrameTimeNanos = 0L
                return
            }

            val dt = if (lastFrameTimeNanos == 0L) {
                1f / 60f
            } else {
                ((frameTimeNanos - lastFrameTimeNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            }
            lastFrameTimeNanos = frameTimeNanos

            val (dirX, dirY) = computeDirectionVector()
            if (dirX != 0f || dirY != 0f) {
                val heldSec = ((SystemClock.uptimeMillis() - moveStartUptimeMs).coerceAtLeast(0L)) / 1000f
                val speed = computeCursorSpeedPxPerSec(heldSec)
                moveCursorBy(dirX * speed * dt, dirY * speed * dt)
            }

            scheduleNextFrame()
        }
    }

    fun init(context: Context) {
        appContextRef = context.applicationContext
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val appCtx = context.applicationContext
                    val p = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = p
                    holdThresholdMs = ViewConfiguration.getLongPressTimeout().toLong().coerceIn(380L, 650L)

                    val enabled = p.getBoolean(KEY_MOUSE_MODE_ENABLED, false)
                    _isEnabled.value = enabled

                    val savedKeyCode = p.getInt(KEY_TOGGLE_KEY_CODE, -1)
                    val savedScanCode = p.getInt(KEY_TOGGLE_SCAN_CODE, 0)
                    val savedLabel = p.getString(KEY_TOGGLE_KEY_LABEL, "") ?: ""
                    if (savedKeyCode > 0 || savedScanCode > 0) {
                        _toggleKeyBinding.value = TvMouseToggleKeyBinding(
                            keyCode = savedKeyCode,
                            scanCode = savedScanCode,
                            label = savedLabel.ifBlank { formatKeyLabel(savedKeyCode, savedScanCode) }
                        )
                    }

                    if (enabled) {
                        showToast("Modo mouse activo  •  D-Pad: mover  •  OK: clic / mantener pulsado", isAccent = true)
                    }
                }
            }
        }
    }

    fun attachTouchDispatcher(dispatcher: ((MotionEvent) -> Unit)?) {
        touchDispatcher = dispatcher
    }

    fun showToast(
        message: String,
        isAccent: Boolean = true,
        kind: TvOverlayToastKind = TvOverlayToastKind.MOUSE
    ) {
        toastSeq += 1L
        _toastMessage.value = TvMouseToast(
            id = toastSeq,
            message = message,
            isAccent = isAccent,
            kind = kind
        )
    }

    fun toggleEnabled(context: Context) {
        setEnabled(context, !_isEnabled.value)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        init(context)
        val wasEnabled = _isEnabled.value
        if (wasEnabled == enabled) return

        _isEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_MOUSE_MODE_ENABLED, enabled)?.apply()

        if (enabled) {
            val current = _cursorState.value
            val startX = if (contentWidth > 0f) {
                if (current.isInitialized) current.x.coerceIn(0f, (contentWidth - 1f).coerceAtLeast(0f)) else contentWidth / 2f
            } else current.x
            val startY = if (contentHeight > 0f) {
                if (current.isInitialized) current.y.coerceIn(0f, (contentHeight - 1f).coerceAtLeast(0f)) else contentHeight / 2f
            } else current.y

            _cursorState.value = current.copy(
                x = startX,
                y = startY,
                isPressed = false,
                isHolding = false,
                isInitialized = contentWidth > 0f && contentHeight > 0f
            )
            showToast("Modo mouse activado  •  D-Pad: mover  •  OK: clic / mantener", isAccent = true)
        } else {
            resetTransientInput(dispatchCancelIfDown = !isDispatchingTouch)
            showToast("Modo mouse desactivado", isAccent = false)
        }
    }

    // --- Configuración de tecla de acceso rápido ---

    fun startKeyCapture() {
        cancelToggleKeyPending()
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
        showToast("Tecla rápida del modo mouse eliminada", isAccent = false)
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
        showToast("Tecla guardada: $label (mantén pulsada para conmutar)", isAccent = true)
    }

    fun isReservedKey(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN -> true
            else -> false
        }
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

        // Atrás / Escape cancelan la captura sin guardar cambios
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            cancelKeyCapture()
            return true
        }

        if (isReservedKey(keyCode)) {
            _captureError.value = "Esa tecla está reservada para la navegación o el sistema. Prueba otra (p. ej. Menú, Info, Play/Pausa, Mute o un botón de color)."
            return true
        }

        if (TvWorkoutPanelsManager.matchesKey(keyCode, scanCode)) {
            _captureError.value = "Esa tecla ya está asignada para ocultar/mostrar paneles. Elige otra tecla del control."
            return true
        }

        if (keyCode <= 0 && scanCode <= 0) {
            _captureError.value = "No se pudo identificar esa tecla. Intenta con otro botón del control."
            return true
        }

        val label = formatKeyLabel(keyCode, scanCode)
        saveToggleKey(context, if (keyCode > 0) keyCode else -1, scanCode, label)
        return true
    }

    /**
     * Intercepta la tecla rápida asignada:
     * - Si se mantiene pulsada (~650 ms), conmuta el estado del Modo Mouse.
     * - Si se pulsa brevemente, reenvía el par DOWN/UP mediante [replayShortPress] para no
     *   romper la función normal de esa tecla.
     */
    fun handleToggleShortcutKeyEvent(
        context: Context,
        event: KeyEvent,
        replayShortPress: (downEvent: KeyEvent, upEvent: KeyEvent) -> Unit
    ): Boolean {
        val binding = _toggleKeyBinding.value
        if (!binding.isAssigned) return false

        val matches = if (binding.keyCode > 0) {
            event.keyCode == binding.keyCode
        } else {
            event.scanCode == binding.scanCode
        }
        if (!matches) return false

        appContextRef = context.applicationContext
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if ((event.flags and KeyEvent.FLAG_LONG_PRESS) != 0 && !toggleLongPressTriggered) {
                    toggleLongPressTriggered = true
                    toggleKeyIsDown = true
                    mainHandler.removeCallbacks(toggleLongPressRunnable)
                    toggleEnabled(context)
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

    fun matchesKey(keyCode: Int, scanCode: Int): Boolean {
        val binding = _toggleKeyBinding.value
        if (!binding.isAssigned) return false
        return if (binding.keyCode > 0) keyCode == binding.keyCode else scanCode == binding.scanCode
    }

    fun formatKeyLabel(keyCode: Int, scanCode: Int): String = when (keyCode) {
        KeyEvent.KEYCODE_MENU -> "Menú / Opciones"
        KeyEvent.KEYCODE_INFO -> "Info"
        KeyEvent.KEYCODE_SETTINGS -> "Ajustes"
        KeyEvent.KEYCODE_GUIDE -> "Guía"
        KeyEvent.KEYCODE_BOOKMARK -> "Favoritos"
        KeyEvent.KEYCODE_CAPTIONS -> "Subtítulos"
        KeyEvent.KEYCODE_PROG_RED -> "Botón Rojo"
        KeyEvent.KEYCODE_PROG_GREEN -> "Botón Verde"
        KeyEvent.KEYCODE_PROG_YELLOW -> "Botón Amarillo"
        KeyEvent.KEYCODE_PROG_BLUE -> "Botón Azul"
        KeyEvent.KEYCODE_CHANNEL_UP -> "Canal +"
        KeyEvent.KEYCODE_CHANNEL_DOWN -> "Canal -"
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "Play / Pausa"
        KeyEvent.KEYCODE_MEDIA_PLAY -> "Play"
        KeyEvent.KEYCODE_MEDIA_PAUSE -> "Pausa"
        KeyEvent.KEYCODE_MEDIA_STOP -> "Detener"
        KeyEvent.KEYCODE_MEDIA_NEXT -> "Siguiente"
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Anterior"
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "Avanzar"
        KeyEvent.KEYCODE_MEDIA_REWIND -> "Retroceder"
        KeyEvent.KEYCODE_VOLUME_MUTE -> "Silencio (Mute)"
        KeyEvent.KEYCODE_TV_INPUT -> "Entrada TV"
        KeyEvent.KEYCODE_TV -> "TV"
        KeyEvent.KEYCODE_SEARCH -> "Buscar"
        KeyEvent.KEYCODE_DVR -> "DVR"
        KeyEvent.KEYCODE_LAST_CHANNEL -> "Último canal"
        KeyEvent.KEYCODE_UNKNOWN, -1 -> "Tecla (cód. $scanCode)"
        else -> {
            val raw = KeyEvent.keyCodeToString(keyCode)
                .removePrefix("KEYCODE_")
                .replace("_", " ")
                .lowercase()
                .replaceFirstChar { it.uppercase() }
            raw.ifBlank { "Tecla $keyCode" }
        }
    }

    // --- Viewport y rotación ---

    fun updateViewport(
        orientation: TvDisplayOrientation,
        physicalWidth: Float,
        physicalHeight: Float,
        density: Float,
        windowOffsetX: Float = 0f,
        windowOffsetY: Float = 0f
    ) {
        if (physicalWidth <= 0f || physicalHeight <= 0f) return

        val orientationChanged = this.orientation != orientation
        this.orientation = orientation
        this.physWidth = physicalWidth
        this.physHeight = physicalHeight
        this.density = density.coerceAtLeast(1f)
        this.windowOffsetX = windowOffsetX
        this.windowOffsetY = windowOffsetY

        val isRotated90 = orientation == TvDisplayOrientation.VERTICAL_90 ||
            orientation == TvDisplayOrientation.VERTICAL_270
        val newContentW = if (isRotated90) physicalHeight else physicalWidth
        val newContentH = if (isRotated90) physicalWidth else physicalHeight

        val prev = _cursorState.value
        val nextX: Float
        val nextY: Float
        if (!prev.isInitialized || orientationChanged || contentWidth <= 0f || contentHeight <= 0f) {
            nextX = newContentW / 2f
            nextY = newContentH / 2f
        } else {
            nextX = prev.x.coerceIn(0f, (newContentW - 1f).coerceAtLeast(0f))
            nextY = prev.y.coerceIn(0f, (newContentH - 1f).coerceAtLeast(0f))
        }

        contentWidth = newContentW
        contentHeight = newContentH

        if (nextX != prev.x || nextY != prev.y || !prev.isInitialized) {
            _cursorState.value = prev.copy(
                x = nextX,
                y = nextY,
                isInitialized = true
            )
        }
    }

    fun cancelActiveInput() {
        resetTransientInput(dispatchCancelIfDown = !isDispatchingTouch)
    }

    /**
     * Procesa eventos ORIGINALES (sin remapeo de foco) del control remoto desde MainActivity.dispatchKeyEvent.
     * El puntero y el overlay viven dentro del contenedor rotado de la UI, por lo que Arriba/Abajo/Izquierda/Derecha
     * del control coinciden siempre con la dirección visual en cualquier orientación (0°, 90°, 180°, 270° y Vertical Completa),
     * y [logicalToPhysical] transforma las coordenadas al toque físico exacto en la ventana.
     * Devuelve true si el evento fue consumido por el Modo Mouse.
     */
    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (!_isEnabled.value) return false

        val keyCode = event.keyCode
        val isDirection = keyCode == KeyEvent.KEYCODE_DPAD_UP ||
            keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
            keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
            keyCode == KeyEvent.KEYCODE_DPAD_RIGHT

        val isCenter = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == KeyEvent.KEYCODE_ENTER ||
            keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER

        if (!isDirection && !isCenter) return false

        // Asegurar que el puntero esté inicializado dentro del viewport actual
        if (!_cursorState.value.isInitialized && contentWidth > 0f && contentHeight > 0f) {
            _cursorState.value = _cursorState.value.copy(
                x = contentWidth / 2f,
                y = contentHeight / 2f,
                isInitialized = true
            )
        }

        if (isDirection) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    val wasEmpty = pressedDirections.isEmpty()
                    val added = pressedDirections.add(keyCode)
                    if (event.repeatCount == 0 && added) {
                        if (wasEmpty) {
                            moveStartUptimeMs = SystemClock.uptimeMillis()
                            lastFrameTimeNanos = 0L
                        }
                        // Paso inicial inmediato para pulsaciones rápidas y precisas
                        val initialStep = 10f * density
                        val (dx, dy) = singleDirectionVector(keyCode)
                        moveCursorBy(dx * initialStep, dy * initialStep)
                    }
                    scheduleNextFrame()
                }
                KeyEvent.ACTION_UP -> {
                    pressedDirections.remove(keyCode)
                    if (pressedDirections.isEmpty()) {
                        stopMovementLoop()
                    }
                }
            }
            return true
        }

        // Botón central / OK: clic en pulsación corta, mantener pulsado en pulsación larga
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount > 0 || isPointerDown) {
                    return true
                }
                val now = SystemClock.uptimeMillis()
                downTimeMs = now
                isPointerDown = true
                val prev = _cursorState.value
                _cursorState.value = prev.copy(
                    isPressed = true,
                    isHolding = false,
                    clickPulseId = prev.clickPulseId + 1L
                )
                mainHandler.removeCallbacks(holdIndicatorRunnable)
                mainHandler.postDelayed(holdIndicatorRunnable, holdThresholdMs)
                dispatchTouch(MotionEvent.ACTION_DOWN, now)
                return true
            }
            KeyEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(holdIndicatorRunnable)
                if (isPointerDown) {
                    val canceled = (event.flags and KeyEvent.FLAG_CANCELED) != 0
                    val action = if (canceled) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP
                    val now = maxOf(downTimeMs + 1L, SystemClock.uptimeMillis())
                    isPointerDown = false
                    _cursorState.value = _cursorState.value.copy(
                        isPressed = false,
                        isHolding = false
                    )
                    dispatchTouch(action, now)
                }
                return true
            }
        }
        return true
    }

    private fun resetTransientInput(dispatchCancelIfDown: Boolean) {
        pressedDirections.clear()
        stopMovementLoop()
        mainHandler.removeCallbacks(holdIndicatorRunnable)
        val wasDown = isPointerDown
        isPointerDown = false
        _cursorState.value = _cursorState.value.copy(
            isPressed = false,
            isHolding = false
        )
        if (wasDown && dispatchCancelIfDown) {
            val now = maxOf(downTimeMs + 1L, SystemClock.uptimeMillis())
            dispatchTouch(MotionEvent.ACTION_CANCEL, now)
        }
    }

    private fun scheduleNextFrame() {
        if (isLoopScheduled || !_isEnabled.value || pressedDirections.isEmpty()) return
        val c = choreographer ?: Choreographer.getInstance().also { choreographer = it }
        isLoopScheduled = true
        c.postFrameCallback(frameCallback)
    }

    private fun stopMovementLoop() {
        if (isLoopScheduled) {
            choreographer?.removeFrameCallback(frameCallback)
            isLoopScheduled = false
        }
        lastFrameTimeNanos = 0L
    }

    private fun computeCursorSpeedPxPerSec(heldSeconds: Float): Float {
        // Comienza lento y preciso, y acelera suavemente para cruzar la TV con rapidez
        val minSpeed = 230f * density
        val maxSpeed = 820f * density
        val rampProgress = ((heldSeconds - 0.12f) / 0.78f).coerceIn(0f, 1f)
        val eased = rampProgress * rampProgress * (3f - 2f * rampProgress)
        return minSpeed + (maxSpeed - minSpeed) * eased
    }

    private fun singleDirectionVector(keyCode: Int): Pair<Float, Float> = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> 0f to -1f
        KeyEvent.KEYCODE_DPAD_DOWN -> 0f to 1f
        KeyEvent.KEYCODE_DPAD_LEFT -> -1f to 0f
        KeyEvent.KEYCODE_DPAD_RIGHT -> 1f to 0f
        else -> 0f to 0f
    }

    private fun computeDirectionVector(): Pair<Float, Float> {
        var dx = 0f
        var dy = 0f
        if (KeyEvent.KEYCODE_DPAD_LEFT in pressedDirections) dx -= 1f
        if (KeyEvent.KEYCODE_DPAD_RIGHT in pressedDirections) dx += 1f
        if (KeyEvent.KEYCODE_DPAD_UP in pressedDirections) dy -= 1f
        if (KeyEvent.KEYCODE_DPAD_DOWN in pressedDirections) dy += 1f

        if (dx != 0f && dy != 0f) {
            val inv = 1f / sqrt(2f)
            dx *= inv
            dy *= inv
        }
        return dx to dy
    }

    private fun moveCursorBy(dx: Float, dy: Float) {
        if (contentWidth <= 0f || contentHeight <= 0f) return
        val prev = _cursorState.value
        val maxX = (contentWidth - 1f).coerceAtLeast(0f)
        val maxY = (contentHeight - 1f).coerceAtLeast(0f)
        val nextX = (prev.x + dx).coerceIn(0f, maxX)
        val nextY = (prev.y + dy).coerceIn(0f, maxY)
        if (nextX == prev.x && nextY == prev.y) return

        _cursorState.value = prev.copy(
            x = nextX,
            y = nextY,
            isInitialized = true
        )

        if (isPointerDown) {
            val now = maxOf(downTimeMs + 1L, SystemClock.uptimeMillis())
            dispatchTouch(MotionEvent.ACTION_MOVE, now)
        }
    }

    private fun logicalToPhysical(logicalX: Float, logicalY: Float): Pair<Float, Float> {
        val cx = physWidth / 2f
        val cy = physHeight / 2f
        val dx = logicalX - contentWidth / 2f
        val dy = logicalY - contentHeight / 2f

        val (rawX, rawY) = when (orientation) {
            TvDisplayOrientation.HORIZONTAL_REVERSE -> (cx - dx) to (cy - dy)
            TvDisplayOrientation.VERTICAL_90 -> (cx - dy) to (cy + dx)
            TvDisplayOrientation.VERTICAL_270 -> (cx + dy) to (cy - dx)
            else -> logicalX to logicalY
        }

        val clampedX = rawX.coerceIn(0f, (physWidth - 1f).coerceAtLeast(0f)) + windowOffsetX
        val clampedY = rawY.coerceIn(0f, (physHeight - 1f).coerceAtLeast(0f)) + windowOffsetY
        return clampedX to clampedY
    }

    private fun dispatchTouch(action: Int, eventTimeMs: Long) {
        val dispatcher = touchDispatcher ?: return
        if (physWidth <= 0f || physHeight <= 0f) return

        val cursor = _cursorState.value
        val (physX, physY) = logicalToPhysical(cursor.x, cursor.y)

        val motionEvent = MotionEvent.obtain(
            downTimeMs,
            eventTimeMs,
            action,
            physX,
            physY,
            0
        ).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }

        isDispatchingTouch = true
        try {
            dispatcher(motionEvent)
        } finally {
            isDispatchingTouch = false
            motionEvent.recycle()
        }
    }
}
