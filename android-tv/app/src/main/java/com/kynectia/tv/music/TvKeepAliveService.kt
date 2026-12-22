package com.kynectia.tv.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.kynectia.tv.MainActivity
import com.kynectia.tv.R
import com.kynectia.tv.system.TvAutoStartManager

/**
 * Servicio ligero en primer plano para Android TV:
 * 1. Mantiene vivo el proceso de Kynectia TV cuando el usuario abre Spotify TV / YouTube Music TV.
 * 2. Escucha dinámicamente los eventos de Encendido Instantáneo (SCREEN_OFF -> SCREEN_ON y
 *    DREAMING_STOPPED) para abrir Kynectia TV automáticamente al despertar la pantalla si el
 *    usuario activó el ajuste de Auto-inicio.
 */
class TvKeepAliveService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var wasScreenOff = false

    @Volatile
    private var lastAutoLaunchElapsedMs = 0L

    @Volatile
    private var receiverRegistered = false

    private val screenWakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_SCREEN_OFF,
                Intent.ACTION_DREAMING_STARTED,
                Intent.ACTION_SHUTDOWN -> {
                    wasScreenOff = true
                    TvMusicControlManager.onScreenTurnedOff(applicationContext)
                    Log.i(TAG, "🌙 Pantalla TV apagada / standby ($action) — música pausada y encendido instantáneo armado")
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT,
                Intent.ACTION_DREAMING_STOPPED -> {
                    val shouldLaunch = wasScreenOff ||
                        action == Intent.ACTION_DREAMING_STOPPED ||
                        action == Intent.ACTION_USER_PRESENT
                    wasScreenOff = false
                    if (!shouldLaunch) return

                    // Reanudar reproducción musical automáticamente al despertar la pantalla (con reintentos por Wi-Fi)
                    TvMusicControlManager.onScreenTurnedOn(applicationContext)

                    if (!TvAutoStartManager.isEnabled(context)) return

                    val now = SystemClock.elapsedRealtime()
                    if (now - lastAutoLaunchElapsedMs < 2500L) return
                    lastAutoLaunchElapsedMs = now

                    Log.i(TAG, "⚡ Encendido instantáneo detectado ($action): abriendo Kynectia TV...")
                    mainHandler.postDelayed({
                        if (TvAutoStartManager.isEnabled(applicationContext)) {
                            TvAutoStartManager.launchKynectiaApp(applicationContext, "instant_wake:$action")
                        }
                    }, 650L)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        TvAutoStartManager.init(applicationContext)
        registerWakeReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        registerWakeReceiver()
        ensureChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {}
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterWakeReceiver()
        super.onDestroy()
    }

    private fun registerWakeReceiver() {
        if (receiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_DREAMING_STARTED)
                addAction(Intent.ACTION_SHUTDOWN)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_DREAMING_STOPPED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenWakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(screenWakeReceiver, filter)
            }
            receiverRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo registrar screenWakeReceiver: ${e.message}")
        }
    }

    private fun unregisterWakeReceiver() {
        if (!receiverRegistered) return
        try {
            unregisterReceiver(screenWakeReceiver)
        } catch (_: Exception) {}
        receiverRegistered = false
    }

    private fun stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {}
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Kynectia TV Activa",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Mantiene activa Kynectia TV y el inicio automático al encender la pantalla"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        val returnIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val pendingReturn = PendingIntent.getActivity(
            this,
            2001,
            returnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val autoStartOn = TvAutoStartManager.isEnabled(applicationContext)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(
                if (autoStartOn) "Kynectia TV • Auto-inicio activo"
                else "Kynectia TV • Entrenamiento en curso"
            )
            .setContentText(
                if (autoStartOn) "Kynectia se abrirá automáticamente al encender la TV"
                else "Pulsa Atrás o selecciona Kynectia TV para regresar al entrenamiento"
            )
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingReturn)
            .build()
    }

    companion object {
        private const val TAG = "TvKeepAliveService"
        private const val CHANNEL_ID = "kynectia_tv_keep_alive"
        private const val NOTIFICATION_ID = 4202
        private const val ACTION_STOP = "com.kynectia.tv.action.STOP_KEEP_ALIVE"

        fun start(context: Context) {
            try {
                val appCtx = context.applicationContext
                val intent = Intent(appCtx, TvKeepAliveService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(intent)
                } else {
                    appCtx.startService(intent)
                }
            } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            try {
                val appCtx = context.applicationContext
                val intent = Intent(appCtx, TvKeepAliveService::class.java).apply {
                    action = ACTION_STOP
                }
                appCtx.startService(intent)
            } catch (_: Exception) {}
        }
    }
}
