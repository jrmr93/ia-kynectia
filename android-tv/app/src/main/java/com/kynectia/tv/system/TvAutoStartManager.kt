package com.kynectia.tv.system

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.kynectia.tv.MainActivity
import com.kynectia.tv.music.TvKeepAliveService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Gestiona la configuración de inicio automático de Kynectia TV tanto en:
 * - Encendido normal (BOOT_COMPLETED / QUICKBOOT_POWERON)
 * - Encendido instantáneo / salir de standby (SCREEN_OFF -> SCREEN_ON / DREAMING_STOPPED)
 */
object TvAutoStartManager {
    private const val TAG = "TvAutoStartManager"
    private const val PREFS_NAME = "kynectia_tv_autostart_prefs"
    private const val KEY_AUTO_START_ENABLED = "auto_start_on_power_on"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _isAutoStartEnabled = MutableStateFlow(false)
    val isAutoStartEnabled: StateFlow<Boolean> = _isAutoStartEnabled.asStateFlow()

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = p
                    _isAutoStartEnabled.value = p.getBoolean(KEY_AUTO_START_ENABLED, false)
                }
            }
        }
    }

    fun isEnabled(context: Context): Boolean {
        init(context)
        return _isAutoStartEnabled.value
    }

    fun setAutoStartEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        init(appCtx)
        _isAutoStartEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_AUTO_START_ENABLED, enabled)?.apply()
        if (enabled) {
            TvKeepAliveService.start(appCtx)
        } else {
            TvKeepAliveService.stop(appCtx)
        }
        Log.i(TAG, "Auto-inicio al encender TV: ${if (enabled) "ACTIVADO" else "DESACTIVADO"}")
    }

    fun canDrawOverlays(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context.applicationContext)
        } else {
            true
        }
    }

    fun openOverlayPermissionSettings(context: Context) {
        val appCtx = context.applicationContext
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${appCtx.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appCtx.startActivity(intent)
                return
            }
        } catch (_: Exception) {}

        try {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${appCtx.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appCtx.startActivity(fallback)
        } catch (_: Exception) {}
    }

    fun launchKynectiaApp(context: Context, reason: String) {
        val appCtx = context.applicationContext
        Log.i(TAG, "🚀 Abriendo Kynectia TV automáticamente ($reason), canDrawOverlays=${canDrawOverlays(appCtx)}")
        try {
            val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra("auto_started_reason", reason)
            }
            appCtx.startActivity(launchIntent)
        } catch (e: Exception) {
            Log.e(TAG, "❌ No se pudo lanzar Kynectia TV ($reason): ${e.message}")
        }
    }
}
