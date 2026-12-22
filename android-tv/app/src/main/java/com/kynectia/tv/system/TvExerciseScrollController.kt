package com.kynectia.tv.system

import android.view.KeyEvent

/**
 * Permite que los modales de detalle de ejercicio en Android TV se desplacen
 * siempre con las teclas FÍSICAS Arriba/Abajo del control remoto (antes del
 * remapeo por rotación de pantalla), y nunca con Izquierda/Derecha.
 */
object TvExerciseScrollController {
    @Volatile
    private var activeHandler: ((deltaPx: Int) -> Boolean)? = null

    fun register(handler: (deltaPx: Int) -> Boolean) {
        activeHandler = handler
    }

    fun unregister(handler: (deltaPx: Int) -> Boolean) {
        if (activeHandler === handler) {
            activeHandler = null
        }
    }

    fun handleRawKeyEvent(event: KeyEvent): Boolean {
        val handler = activeHandler ?: return false
        if (event.action != KeyEvent.ACTION_DOWN) return false
        return when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> handler(180)
            KeyEvent.KEYCODE_DPAD_UP -> handler(-180)
            else -> false
        }
    }
}
