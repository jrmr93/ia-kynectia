package com.kynectia.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kynectia.app.BuildConfig
import com.kynectia.app.MainActivity
import com.kynectia.app.R
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.api.SessionManager
import com.kynectia.app.data.model.RegisterFcmTokenRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL

object KynectiaNotificationHelper {
    const val TAG = "KynectiaFCM"

    const val CHANNEL_ROUTINES = "kynectia_routines"
    const val CHANNEL_PROMOTIONS = "kynectia_promotions"
    const val CHANNEL_PLAN_ALERTS = "kynectia_plan_alerts"
    const val CHANNEL_GENERAL = "kynectia_general"

    const val EXTRA_ACTION_TYPE = "kynectia_action_type"
    const val EXTRA_ACTION_TARGET = "kynectia_action_target"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _pendingDeepLink = MutableStateFlow<Pair<String, String>?>(null)
    val pendingDeepLink: StateFlow<Pair<String, String>?> = _pendingDeepLink.asStateFlow()

    fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        val actionType = intent.getStringExtra(EXTRA_ACTION_TYPE)
            ?: intent.getStringExtra("action_type")
            ?: return
        if (actionType.isBlank() || actionType == "none") return
        val actionTarget = intent.getStringExtra(EXTRA_ACTION_TARGET)
            ?: intent.getStringExtra("action_target")
            ?: ""
        _pendingDeepLink.value = actionType to actionTarget
        intent.removeExtra(EXTRA_ACTION_TYPE)
        intent.removeExtra("action_type")
    }

    fun consumeDeepLink(): Pair<String, String>? {
        val current = _pendingDeepLink.value
        _pendingDeepLink.value = null
        return current
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channels = listOf(
            NotificationChannel(
                CHANNEL_ROUTINES,
                "Rutinas y Ejercicios",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Avisos cuando se publican nuevas rutinas o ejercicios."
            },
            NotificationChannel(
                CHANNEL_PROMOTIONS,
                "Promociones y Ofertas",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Descuentos, campañas especiales y novedades de Kynectia."
            },
            NotificationChannel(
                CHANNEL_PLAN_ALERTS,
                "Avisos de tu Plan",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Recordatorios de vigencia, renovación y cambios en tu plan."
            },
            NotificationChannel(
                CHANNEL_GENERAL,
                "Anuncios Generales",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Comunicados generales de la plataforma Kynectia."
            }
        )
        channels.forEach { manager.createNotificationChannel(it) }
    }

    fun channelForCategory(category: String?): String = when (category) {
        "new_routine", "new_exercise" -> CHANNEL_ROUTINES
        "promotion" -> CHANNEL_PROMOTIONS
        "plan_alert" -> CHANNEL_PLAN_ALERTS
        else -> CHANNEL_GENERAL
    }

    fun registerCurrentToken(context: Context) {
        val appCtx = context.applicationContext
        val sm = SessionManager.getInstance(appCtx)
        if (!sm.isLoggedIn) return
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    Log.w(TAG, "No se pudo obtener token FCM: ${task.exception?.message}")
                    return@addOnCompleteListener
                }
                val token = task.result?.takeIf { it.isNotBlank() } ?: return@addOnCompleteListener
                sendTokenToServer(appCtx, token)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error inicializando FCM: ${e.message}")
        }
    }

    fun sendTokenToServer(context: Context, token: String) {
        val appCtx = context.applicationContext
        if (!SessionManager.getInstance(appCtx).isLoggedIn) return
        scope.launch {
            try {
                val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                ApiClient.getService(appCtx).registerFcmToken(
                    RegisterFcmTokenRequest(
                        token = token,
                        platform = "mobile",
                        deviceName = deviceName,
                        appVersion = BuildConfig.VERSION_NAME
                    )
                )
                Log.d(TAG, "Token FCM registrado correctamente en Kynectia.")
            } catch (e: Exception) {
                Log.w(TAG, "Error enviando token FCM al backend: ${e.message}")
            }
        }
    }

    fun unregisterCurrentToken(context: Context) {
        val appCtx = context.applicationContext
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                val token = if (task.isSuccessful) task.result else null
                scope.launch {
                    try {
                        ApiClient.getService(appCtx).removeFcmToken(token)
                    } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}
    }

    fun downloadBitmap(urlStr: String?): Bitmap? {
        if (urlStr.isNullOrBlank()) return null
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                doInput = true
                connect()
            }
            conn.inputStream.use { BitmapFactory.decodeStream(it) }
        } catch (_: Exception) {
            null
        }
    }
}

class KynectiaFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(KynectiaNotificationHelper.TAG, "Token FCM renovado.")
        KynectiaNotificationHelper.sendTokenToServer(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        KynectiaNotificationHelper.ensureChannels(applicationContext)

        val data = message.data
        val title = message.notification?.title ?: data["title"] ?: "Kynectia"
        val body = message.notification?.body ?: data["body"] ?: ""
        val category = data["category"]
        val imageUrl = data["image_url"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.imageUrl?.toString()
        val actionType = data["action_type"] ?: "none"
        val actionTarget = data["action_target"] ?: ""

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(KynectiaNotificationHelper.EXTRA_ACTION_TYPE, actionType)
            putExtra(KynectiaNotificationHelper.EXTRA_ACTION_TARGET, actionTarget)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = KynectiaNotificationHelper.channelForCategory(category)
        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)

        val bigBitmap = KynectiaNotificationHelper.downloadBitmap(imageUrl)
        if (bigBitmap != null) {
            builder.setLargeIcon(bigBitmap)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(bigBitmap)
                    .bigLargeIcon(null as Bitmap?)
            )
        } else if (body.length > 60) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify((System.currentTimeMillis() and 0xFFFFFF).toInt(), builder.build())
    }
}
