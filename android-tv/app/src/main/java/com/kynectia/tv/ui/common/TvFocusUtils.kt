package com.kynectia.tv.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import com.kynectia.tv.ui.TvDisplayOrientation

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
