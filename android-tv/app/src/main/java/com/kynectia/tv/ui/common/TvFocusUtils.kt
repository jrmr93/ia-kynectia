package com.kynectia.tv.ui.common

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.kynectia.tv.ui.TvDisplayOrientation

enum class TvLogicalDir { UP, DOWN, LEFT, RIGHT }

/**
 * Convierte el keyCode ya remapeado por MainActivity a la dirección visual lógica
 * (Arriba / Abajo / Izquierda / Derecha) según la orientación actual de la TV.
 */
fun mapKeyToLogicalDir(keyCode: Int, orientation: TvDisplayOrientation): TvLogicalDir? =
    when (orientation) {
        TvDisplayOrientation.HORIZONTAL_REVERSE -> when (keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> TvLogicalDir.UP
            KeyEvent.KEYCODE_DPAD_UP -> TvLogicalDir.DOWN
            KeyEvent.KEYCODE_DPAD_RIGHT -> TvLogicalDir.LEFT
            KeyEvent.KEYCODE_DPAD_LEFT -> TvLogicalDir.RIGHT
            else -> null
        }
        TvDisplayOrientation.VERTICAL_90 -> when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> TvLogicalDir.UP
            KeyEvent.KEYCODE_DPAD_LEFT -> TvLogicalDir.DOWN
            KeyEvent.KEYCODE_DPAD_UP -> TvLogicalDir.LEFT
            KeyEvent.KEYCODE_DPAD_DOWN -> TvLogicalDir.RIGHT
            else -> null
        }
        TvDisplayOrientation.VERTICAL_270 -> when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> TvLogicalDir.UP
            KeyEvent.KEYCODE_DPAD_RIGHT -> TvLogicalDir.DOWN
            KeyEvent.KEYCODE_DPAD_DOWN -> TvLogicalDir.LEFT
            KeyEvent.KEYCODE_DPAD_UP -> TvLogicalDir.RIGHT
            else -> null
        }
        else -> when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> TvLogicalDir.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> TvLogicalDir.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> TvLogicalDir.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> TvLogicalDir.RIGHT
            else -> null
        }
    }

/**
 * Solicita foco sin lanzar excepción si el nodo aún no está adjunto o fue reciclado por un LazyList.
 */
fun FocusRequester.safeRequestFocus(): Boolean = try {
    requestFocus()
    true
} catch (_: Exception) {
    false
}

/**
 * Intercepta teclas direccionales lógicas (ya remapeadas por MainActivity según orientación)
 * para saltos de foco deterministas entre secciones (filtros, vista previa y explorador).
 */
@Composable
fun Modifier.tvDirKeyJump(
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    onLeft: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null
): Modifier {
    val orientation = LocalTvOrientation.current
    return this.onPreviewKeyEvent { ev ->
        val native = ev.nativeKeyEvent
        val dir = mapKeyToLogicalDir(native.keyCode, orientation) ?: return@onPreviewKeyEvent false
        val handler = when (dir) {
            TvLogicalDir.UP -> onUp
            TvLogicalDir.DOWN -> onDown
            TvLogicalDir.LEFT -> onLeft
            TvLogicalDir.RIGHT -> onRight
        } ?: return@onPreviewKeyEvent false

        when (native.action) {
            KeyEvent.ACTION_DOWN -> {
                handler()
                true
            }
            KeyEvent.ACTION_UP -> true
            else -> false
        }
    }
}

/**
 * Mapea direcciones lógicas visuales (Arriba / Abajo / Izquierda / Derecha) al remapeo físico
 * de KeyEvents que aplica MainActivity según la orientación de la pantalla TV
 * (Horizontal 0°, Horizontal 180°, Vertical Completa, Vertical 90° y Vertical 270°).
 */
@Composable
fun Modifier.tvDirFocus(
    up: FocusRequester? = null,
    down: FocusRequester? = null,
    left: FocusRequester? = null,
    right: FocusRequester? = null
): Modifier {
    val orientation = LocalTvOrientation.current
    return this.focusProperties {
        when (orientation) {
            TvDisplayOrientation.HORIZONTAL_REVERSE -> {
                if (up != null) this.down = up
                if (down != null) this.up = down
                if (left != null) this.right = left
                if (right != null) this.left = right
            }
            TvDisplayOrientation.VERTICAL_90 -> {
                if (up != null) this.right = up
                if (down != null) this.left = down
                if (left != null) this.up = left
                if (right != null) this.down = right
            }
            TvDisplayOrientation.VERTICAL_270 -> {
                if (up != null) this.left = up
                if (down != null) this.right = down
                if (left != null) this.down = left
                if (right != null) this.up = right
            }
            else -> {
                if (up != null) this.up = up
                if (down != null) this.down = down
                if (left != null) this.left = left
                if (right != null) this.right = right
            }
        }
    }
}
