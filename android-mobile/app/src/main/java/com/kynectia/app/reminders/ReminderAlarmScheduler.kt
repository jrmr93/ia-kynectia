package com.kynectia.app.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.kynectia.app.MainActivity
import com.kynectia.app.R
import com.kynectia.app.data.model.ReminderItem
import com.kynectia.app.notifications.KynectiaNotificationHelper
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object ReminderAlarmScheduler {
    private const val TAG = "KynectiaReminders"
    private const val PREFS_NAME = "kynectia_reminders_cache"
    private const val KEY_ITEMS = "items_json"

    const val CHANNEL_REMINDER_NORMAL = "kynectia_reminder_normal"
    const val CHANNEL_REMINDER_ALARM = "kynectia_reminder_alarm"

    const val ACTION_FIRE = "com.kynectia.app.REMINDER_FIRE"
    const val ACTION_SNOOZE = "com.kynectia.app.REMINDER_SNOOZE"
    const val ACTION_DONE = "com.kynectia.app.REMINDER_DONE"

    const val EXTRA_REMINDER_ID = "reminder_id"
    const val EXTRA_NOTIF_ID = "notif_id"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val normalChannel = NotificationChannel(
            CHANNEL_REMINDER_NORMAL,
            "Recordatorios Kynectia",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Recordatorios de pesaje, agua, comidas y entrenamiento."
            enableVibration(true)
        }

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val alarmChannel = NotificationChannel(
            CHANNEL_REMINDER_ALARM,
            "Alarmas de Recordatorios",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alarmas sonoras exactas para tus recordatorios programados."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 300, 500, 300, 700)
            setSound(alarmSound, alarmAttrs)
        }

        nm.createNotificationChannel(normalChannel)
        nm.createNotificationChannel(alarmChannel)
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return am.canScheduleExactAlarms()
    }

    fun loadCached(context: Context): List<ReminderItem> {
        return try {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ITEMS, null) ?: return emptyList()
            json.decodeFromString<List<ReminderItem>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAndRescheduleAll(context: Context, items: List<ReminderItem>) {
        val appCtx = context.applicationContext
        val previous = loadCached(appCtx)
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // Cancelar todas las alarmas anteriores
        previous.forEach { cancelAlarm(appCtx, am, it.id) }

        try {
            val encoded = json.encodeToString(items)
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ITEMS, encoded)
                .apply()
        } catch (_: Exception) {}

        ensureChannels(appCtx)
        items.filter { it.is_enabled }.forEach { scheduleNext(appCtx, it) }
    }

    fun cancelReminder(context: Context, reminderId: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelAlarm(context, am, reminderId)
    }

    private fun cancelAlarm(context: Context, am: AlarmManager, reminderId: Int) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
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

    fun scheduleNext(context: Context, item: ReminderItem) {
        if (!item.is_enabled) {
            cancelReminder(context, item.id)
            return
        }
        val nextAtMs = computeNextTriggerMillis(item, System.currentTimeMillis()) ?: return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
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
            val amClock = am
            if (item.is_alarm_style && canScheduleExactAlarms(context)) {
                val showIntent = Intent(context, MainActivity::class.java)
                val showPi = PendingIntent.getActivity(
                    context,
                    item.id + 200_000,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                amClock.setAlarmClock(AlarmManager.AlarmClockInfo(nextAtMs, showPi), pi)
            } else if (canScheduleExactAlarms(context)) {
                amClock.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAtMs, pi)
            } else {
                amClock.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAtMs, pi)
            }
            Log.d(TAG, "Alarma programada #${item.id} (${item.title}) alarmClock=${item.is_alarm_style} para ${java.util.Date(nextAtMs)}")
        } catch (se: SecurityException) {
            Log.w(TAG, "Sin permiso exacto; usando respaldo: ${se.message}")
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAtMs, pi)
        }
    }

    fun scheduleSnooze(context: Context, reminderId: Int, minutes: Int = 10) {
        val triggerAtMs = System.currentTimeMillis() + minutes * 60_000L
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reminderId + 100_000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (canScheduleExactAlarms(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        } catch (_: Exception) {}
    }

    fun computeNextTriggerMillis(item: ReminderItem, nowMs: Long = System.currentTimeMillis()): Long? {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        val allowedDays: Set<Int> = item.days_of_week.filter { it in 1..7 }.toSet()
        val startTime = LocalTime.of(item.hour.coerceIn(0, 23), item.minute.coerceIn(0, 59))
        val intervalMin = item.interval_minutes?.takeIf { it >= 15 }
        val endTime = if (intervalMin != null && item.end_hour != null && item.end_minute != null) {
            LocalTime.of(item.end_hour.coerceIn(0, 23), item.end_minute.coerceIn(0, 59))
        } else null

        val searchDays = if (allowedDays.isEmpty()) 2 else 8
        for (dayOffset in 0 until searchDays) {
            val date: LocalDate = now.toLocalDate().plusDays(dayOffset.toLong())
            val isoDay = date.dayOfWeek.value // 1=Lun .. 7=Dom
            if (allowedDays.isNotEmpty() && isoDay !in allowedDays) continue

            if (intervalMin != null && endTime != null && endTime.isAfter(startTime)) {
                var t = startTime
                while (!t.isAfter(endTime)) {
                    val candidate = LocalDateTime.of(date, t)
                    if (candidate.isAfter(now.plusSeconds(1))) {
                        return candidate.atZone(zone).toInstant().toEpochMilli()
                    }
                    val nextMinutes = t.toSecondOfDay() / 60 + intervalMin
                    if (nextMinutes >= 24 * 60) break
                    t = LocalTime.of(nextMinutes / 60, nextMinutes % 60)
                }
            } else {
                val candidate = LocalDateTime.of(date, startTime)
                if (candidate.isAfter(now.plusSeconds(1))) {
                    return candidate.atZone(zone).toInstant().toEpochMilli()
                }
            }
        }
        return null
    }

    fun formatNextLabel(item: ReminderItem): String {
        if (!item.is_enabled) return "Desactivado"
        val nextMs = computeNextTriggerMillis(item) ?: return "Sin próxima ejecución"
        val zone = ZoneId.systemDefault()
        val nextDt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nextMs), zone)
        val today = LocalDate.now(zone)
        val timeStr = nextDt.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
        return when (nextDt.toLocalDate()) {
            today -> "Hoy a las $timeStr"
            today.plusDays(1) -> "Mañana a las $timeStr"
            else -> {
                val dayLabel = when (nextDt.dayOfWeek) {
                    DayOfWeek.MONDAY -> "Lun"
                    DayOfWeek.TUESDAY -> "Mar"
                    DayOfWeek.WEDNESDAY -> "Mié"
                    DayOfWeek.THURSDAY -> "Jue"
                    DayOfWeek.FRIDAY -> "Vie"
                    DayOfWeek.SATURDAY -> "Sáb"
                    DayOfWeek.SUNDAY -> "Dom"
                    else -> ""
                }
                "$dayLabel $timeStr"
            }
        }
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getIntExtra(ReminderAlarmScheduler.EXTRA_REMINDER_ID, -1)
        if (reminderId <= 0) return

        val items = ReminderAlarmScheduler.loadCached(context)
        val item = items.firstOrNull { it.id == reminderId } ?: return
        if (!item.is_enabled) return

        ReminderAlarmScheduler.ensureChannels(context)

        val (actionType, actionTarget) = when {
            item.category == "workout" && item.linked_routine_id != null && item.linked_routine_id > 0 ->
                "routine" to item.linked_routine_id.toString()
            item.category == "weight" -> "progress" to ""
            item.category == "workout" -> "workouts" to ""
            else -> "none" to ""
        }

        val notifId = reminderId * 100 + ((System.currentTimeMillis() / 1000L) % 90).toInt()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(KynectiaNotificationHelper.EXTRA_ACTION_TYPE, actionType)
            putExtra(KynectiaNotificationHelper.EXTRA_ACTION_TARGET, actionTarget)
        }
        val openPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = ReminderAlarmScheduler.ACTION_SNOOZE
            putExtra(ReminderAlarmScheduler.EXTRA_REMINDER_ID, reminderId)
            putExtra(ReminderAlarmScheduler.EXTRA_NOTIF_ID, notifId)
        }
        val snoozePi = PendingIntent.getBroadcast(
            context,
            notifId + 1,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = ReminderAlarmScheduler.ACTION_DONE
            putExtra(ReminderAlarmScheduler.EXTRA_REMINDER_ID, reminderId)
            putExtra(ReminderAlarmScheduler.EXTRA_NOTIF_ID, notifId)
        }
        val donePi = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = if (item.is_alarm_style && item.sound_enabled) {
            ReminderAlarmScheduler.CHANNEL_REMINDER_ALARM
        } else {
            ReminderAlarmScheduler.CHANNEL_REMINDER_NORMAL
        }

        val contentText = item.description?.takeIf { it.isNotBlank() } ?: when (item.category) {
            "weight" -> "Es hora de registrar tu peso corporal."
            "water" -> "Mantente hidratado: toma un vaso de agua."
            "workout" -> "¡Es momento de entrenar!"
            "nutrition" -> "Hora de tu comida programada."
            "supplement" -> "No olvides tu suplemento."
            else -> "Recordatorio programado de Kynectia."
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(item.title)
            .setContentText(contentText)
            .setCategory(if (item.is_alarm_style) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, "Posponer 10 min", snoozePi)
            .addAction(0, if (item.is_alarm_style) "Detener / Hecho" else "Hecho", donePi)

        if (!item.sound_enabled) {
            builder.setSilent(true)
        }
        val notification = builder.build()
        if (item.is_alarm_style && item.sound_enabled) {
            // Hace que la alarma siga sonando en bucle hasta que el usuario la detenga o posponga
            notification.flags = notification.flags or android.app.Notification.FLAG_INSISTENT
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notifId, notification)

        // Si es alarma sonora fuerte, también reproducir sonido breve de respaldo con USAGE_ALARM
        // por si el OEM (ej. Xiaomi HyperOS) atenúa el tono del canal en segundo plano.
        if (item.is_alarm_style && item.sound_enabled) {
            ReminderSoundPlayer.startAlarm(context.applicationContext, notifId)
        }

        // Reprogramar automáticamente la siguiente ocurrencia (si tiene días o intervalo)
        if (item.days_of_week.isNotEmpty() || item.interval_minutes != null) {
            ReminderAlarmScheduler.scheduleNext(context, item)
        }
    }
}

object ReminderSoundPlayer {
    private var mediaPlayer: android.media.MediaPlayer? = null
    private var stopHandler: android.os.Handler? = null
    private var activeNotifId: Int = -1

    @Synchronized
    fun startAlarm(context: Context, notifId: Int) {
        stop()
        activeNotifId = notifId
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: return
            val mp = android.media.MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = mp
            // Seguridad: detener automáticamente tras 45 s si nadie la apaga
            val h = android.os.Handler(android.os.Looper.getMainLooper())
            stopHandler = h
            h.postDelayed({ stop() }, 45_000L)
        } catch (e: Exception) {
            Log.w("KynectiaReminders", "No se pudo reproducir sonido de alarma: ${e.message}")
        }
    }

    @Synchronized
    fun stop(notifId: Int = -1) {
        if (notifId > 0 && activeNotifId != notifId) return
        stopHandler?.removeCallbacksAndMessages(null)
        stopHandler = null
        try {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {}
        mediaPlayer = null
        activeNotifId = -1
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getIntExtra(ReminderAlarmScheduler.EXTRA_REMINDER_ID, -1)
        val notifId = intent.getIntExtra(ReminderAlarmScheduler.EXTRA_NOTIF_ID, -1)
        ReminderSoundPlayer.stop(notifId)
        if (notifId > 0) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(notifId)
        }
        if (intent.action == ReminderAlarmScheduler.ACTION_SNOOZE && reminderId > 0) {
            ReminderAlarmScheduler.scheduleSnooze(context, reminderId, 10)
        }
    }
}

class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val items = ReminderAlarmScheduler.loadCached(context)
            ReminderAlarmScheduler.ensureChannels(context)
            items.filter { it.is_enabled }.forEach {
                ReminderAlarmScheduler.scheduleNext(context, it)
            }
        }
    }
}
