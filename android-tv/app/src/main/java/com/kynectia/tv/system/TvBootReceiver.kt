package com.kynectia.tv.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.kynectia.tv.music.TvKeepAliveService
import com.kynectia.tv.music.TvMusicControlManager

/**
 * Receptor de arranque en frío / encendido normal de la TV (BOOT_COMPLETED / QUICKBOOT_POWERON).
 * Si el ajuste de auto-inicio está activado:
 * 1. Inicia TvKeepAliveService para dejar armado también el encendido instantáneo (SCREEN_ON).
 * 2. Abre automáticamente Kynectia TV tras una breve espera para que el sistema termine de cargar.
 */
class TvBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Log.i(TAG, "📺 Evento de sistema recibido: $action")

        val autoStartOn = TvAutoStartManager.isEnabled(context)
        val musicAutoResumeOn = TvMusicControlManager.isAutoResumeEnabled(context)
        if (!autoStartOn && !musicAutoResumeOn) {
            Log.d(TAG, "Auto-inicio y auto-música desactivados; ignorando $action")
            return
        }

        // Mantener vivo el servicio en primer plano para capturar futuros encendidos instantáneos (SCREEN_ON)
        TvKeepAliveService.start(context)

        val isBootEvent = action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON" ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED

        if (isBootEvent) {
            val pendingResult = goAsync()
            val appCtx = context.applicationContext
            // Esperar 2.2s para evitar que el Launcher de Google/Android TV cubra a Kynectia al finalizar el boot
            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    if (TvAutoStartManager.isEnabled(appCtx)) {
                        TvAutoStartManager.launchKynectiaApp(appCtx, "boot:$action")
                    }
                    if (TvMusicControlManager.isAutoResumeEnabled(appCtx)) {
                        TvMusicControlManager.onWakeOrColdBoot(appCtx)
                    }
                } finally {
                    try {
                        pendingResult.finish()
                    } catch (_: Exception) {}
                }
            }, 2200L)
        }
    }

    companion object {
        private const val TAG = "TvBootReceiver"
    }
}
