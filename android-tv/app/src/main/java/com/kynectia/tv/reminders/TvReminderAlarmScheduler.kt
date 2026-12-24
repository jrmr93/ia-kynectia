package com.kynectia.tv.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.kynectia.tv.MainActivity
import com.kynectia.tv.R
import com.kynectia.tv.data.TvReminderItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object TvReminderAlarmScheduler {
    private const val TAG = "KynectiaTvReminders"
    private const val PREFS_NAME = "kynectia_tv_reminders_cache"
    private const val KEY_ITEMS = "items_json"
    const val CHANNEL_ID = "kynectia_tv_reminders_alarm"
    const val ACTION_FIRE = "com.kynectia.tv.REMINDER_FIRE"
    const val EXTRA_REMINDER_ID = "reminder_id"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val ch = NotificationChannel(
            CHANNEL_ID,
            "Alarmas de Recordatorios TV",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alertas y alarmas de recordatorios en Android TV."
            setSound(sound, attrs)
        }
        nm.createNotificationChannel(ch)
    }

    fun loadCached(context: Context): List<TvReminderItem> = try {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, null) ?: return emptyList()
        json.decodeFromString<List<TvReminderItem>>(raw)
    } catch (_: Exception) {
        emptyList()
    }

    fun saveAndRescheduleAll(context: Context, items: List<TvReminderItem>) {
        val appCtx = context.applicationContext
        val previous = loadCached(appCtx)
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        previous.forEach { cancelAlarm(appCtx, am, it.id) }
        try {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ITEMS, json.encodeToString(items))
                .apply()
        } catch (_: Exception) {}
        ensureChannel(appCtx)
        items.filter { it.is_enabled && it.notify_on_tv }.forEach { scheduleNext(appCtx, it) }
    }

    private fun cancelAlarm(context: Context, am: AlarmManager, reminderId: Int) {
        val intent = Intent(context, TvReminderAlarmReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reminderId,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            am.cancel(pi)
            pi.cancel()
        }
    }

    fun scheduleNext(context: Context, item: TvReminderItem) {
        if (!item.is_enabled || !item.notify_on_tv) return
        val nextAtMs = computeNextTriggerMillis(item) ?: return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, TvReminderAlarmReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra(EXTRA_REMINDER_ID, item.id)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            item.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAtMs, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAtMs, pi)
            }
            Log.d(TAG, "Alarma TV #${item.id} (${item.title}) para ${java.util.Date(nextAtMs)}")
        } catch (se: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAtMs, pi)
        }
    }

    private fun computeNextTriggerMillis(item: TvReminderItem, nowMs: Long = System.currentTimeMillis()): Long? {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        val allowedDays = item.days_of_week.filter { it in 1..7 }.toSet()
        val startTime = LocalTime.of(item.hour.coerceIn(0, 23), item.minute.coerceIn(0, 59))
        val interval = item.interval_minutes?.takeIf { it >= 15 }
        val endTime = if (interval != null && item.end_hour != null && item.end_minute != null) {
            LocalTime.of(item.end_hour.coerceIn(0, 23), item.end_minute.coerceIn(0, 59))
        } else null

        val searchDays = if (allowedDays.isEmpty()) 2 else 8
        for (dayOffset in 0 until searchDays) {
            val date: LocalDate = now.toLocalDate().plusDays(dayOffset.toLong())
            if (allowedDays.isNotEmpty() && date.dayOfWeek.value !in allowedDays) continue
            if (interval != null && endTime != null && endTime.isAfter(startTime)) {
                var t = startTime
                while (!t.isAfter(endTime)) {
                    val c = LocalDateTime.of(date, t)
                    if (c.isAfter(now.plusSeconds(1))) return c.atZone(zone).toInstant().toEpochMilli()
                    val nextMin = t.toSecondOfDay() / 60 + interval
                    if (nextMin >= 24 * 60) break
                    t = LocalTime.of(nextMin / 60, nextMin % 60)
                }
            } else {
                val c = LocalDateTime.of(date, startTime)
                if (c.isAfter(now.plusSeconds(1))) return c.atZone(zone).toInstant().toEpochMilli()
            }
        }
        return null
    }
}

object TvReminderSoundPlayer {
    private var mediaPlayer: MediaPlayer? = null
    private var stopHandler: Handler? = null

    @Synchronized
    fun play(context: Context, isAlarm: Boolean) {
        stop()
        try {
            val uri = if (isAlarm) {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            } ?: return
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = isAlarm
                prepare()
                start()
            }
            mediaPlayer = mp
            val h = Handler(Looper.getMainLooper())
            stopHandler = h
            h.postDelayed({ stop() }, if (isAlarm) 20_000L else 5_000L)
        } catch (e: Exception) {
            Log.w("KynectiaTvReminders", "Error sonido alarma TV: ${e.message}")
        }
    }

    @Synchronized
    fun stop() {
        stopHandler?.removeCallbacksAndMessages(null)
        stopHandler = null
        try {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {}
        mediaPlayer = null
    }
}

class TvReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(TvReminderAlarmScheduler.EXTRA_REMINDER_ID, -1)
        if (id <= 0) return
        val item = TvReminderAlarmScheduler.loadCached(context).firstOrNull { it.id == id } ?: return
        if (!item.is_enabled || !item.notify_on_tv) return

        TvReminderAlarmScheduler.ensureChannel(context)
        if (item.sound_enabled) {
            TvReminderSoundPlayer.play(context.applicationContext, item.is_alarm_style)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, TvReminderAlarmScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(item.title)
            .setContentText(item.description?.takeIf { it.isNotBlank() } ?: "Recordatorio programado en Kynectia TV")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        if (item.is_alarm_style) {
            notif.flags = notif.flags or Notification.FLAG_INSISTENT
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(5000 + id, notif)

        if (item.days_of_week.isNotEmpty() || item.interval_minutes != null) {
            TvReminderAlarmScheduler.scheduleNext(context, item)
        }
    }
}

class TvReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            TvReminderAlarmScheduler.ensureChannel(context)
            TvReminderAlarmScheduler.loadCached(context)
                .filter { it.is_enabled && it.notify_on_tv }
                .forEach { TvReminderAlarmScheduler.scheduleNext(context, it) }
        }
    }
}
