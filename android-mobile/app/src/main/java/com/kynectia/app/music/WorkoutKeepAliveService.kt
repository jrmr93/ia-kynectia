package com.kynectia.app.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.kynectia.app.MainActivity
import com.kynectia.app.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveWorkoutPipState(
    val isWorkoutActive: Boolean = false,
    val routineName: String = "Kynectia",
    val exerciseName: String = "",
    val elapsedSeconds: Int = 0,
    val currentSetNumber: Int = 1,
    val totalSets: Int = 1,
    val isResting: Boolean = false,
    val restRemainingSeconds: Int = 0,
    val restTotalSeconds: Int = 60,
    val isPaused: Boolean = false
)

/**
 * Servicio ligero en primer plano para mantener vivo el proceso de Kynectia Mobile
 * (cronómetro, descanso y conexión SSE con TV) cuando el usuario abre Spotify / YouTube Music /
 * Apple Music desde la carátula, ofreciendo además una notificación fija para volver con 1 toque.
 */
class WorkoutKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        ensureNotificationChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Si el dispositivo restringe inicio de FGS en segundo plano, nunca romper la app
        }
        return START_STICKY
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

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Entrenamiento activo Kynectia",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Mantiene activa tu sesión de entrenamiento mientras cambias de música"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        val pip = _pipState.value
        val returnIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val pendingReturn = PendingIntent.getActivity(
            this,
            1001,
            returnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (pip.isWorkoutActive) {
            "Kynectia • ${pip.routineName}"
        } else {
            "Kynectia activa en segundo plano"
        }
        val text = when {
            pip.isWorkoutActive && pip.isResting ->
                "Descanso activo (${pip.restRemainingSeconds}s) • Toca para volver"
            pip.isWorkoutActive ->
                "${pip.exerciseName.ifBlank { "Entrenando" }} • Serie ${pip.currentSetNumber}/${pip.totalSets} • Toca para volver"
            else -> "Toca aquí para regresar a Kynectia"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingReturn)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "kynectia_workout_keep_alive"
        private const val NOTIFICATION_ID = 4102
        private const val ACTION_STOP = "com.kynectia.app.action.STOP_KEEP_ALIVE"

        private val _pipState = MutableStateFlow(ActiveWorkoutPipState())
        val pipState: StateFlow<ActiveWorkoutPipState> = _pipState.asStateFlow()

        @Volatile
        private var pendingPipUntilMs: Long = 0L

        fun updatePipState(state: ActiveWorkoutPipState) {
            _pipState.value = state
        }

        fun clearWorkoutPipState() {
            _pipState.value = ActiveWorkoutPipState(isWorkoutActive = false)
        }

        fun requestPipOnLeave(windowMs: Long = 4000L) {
            pendingPipUntilMs = System.currentTimeMillis() + windowMs
        }

        fun consumePendingPipRequest(): Boolean {
            val now = System.currentTimeMillis()
            val shouldEnter = now <= pendingPipUntilMs
            pendingPipUntilMs = 0L
            return shouldEnter
        }

        fun start(context: Context) {
            try {
                val appCtx = context.applicationContext
                val intent = Intent(appCtx, WorkoutKeepAliveService::class.java)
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
                val intent = Intent(appCtx, WorkoutKeepAliveService::class.java).apply {
                    action = ACTION_STOP
                }
                appCtx.startService(intent)
            } catch (_: Exception) {}
        }
    }
}
