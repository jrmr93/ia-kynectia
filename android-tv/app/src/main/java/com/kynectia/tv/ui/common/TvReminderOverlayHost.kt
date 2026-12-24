package com.kynectia.tv.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvReminderItem
import com.kynectia.tv.data.TvSessionStorage
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

private fun matchesTvReminderNow(item: TvReminderItem, now: LocalDateTime): Boolean {
    if (!item.is_enabled || !item.notify_on_tv) return false
    val isoDay = now.dayOfWeek.value // 1=Lun .. 7=Dom
    if (item.days_of_week.isNotEmpty() && isoDay !in item.days_of_week) return false

    val nowMinutes = now.hour * 60 + now.minute
    val startMinutes = item.hour * 60 + item.minute
    val interval = item.interval_minutes?.takeIf { it >= 15 }
    if (interval != null && item.end_hour != null && item.end_minute != null) {
        val endMinutes = item.end_hour * 60 + item.end_minute
        if (endMinutes <= startMinutes) return false
        if (nowMinutes < startMinutes || nowMinutes > endMinutes) return false
        return (nowMinutes - startMinutes) % interval == 0
    }
    return nowMinutes == startMinutes
}

/**
 * Host global de alertas de Recordatorios en Android TV.
 * Solo dispara avisos de recordatorios con `notify_on_tv = true`, respetando la orientación
 * de pantalla (0°/90°/180°/270°) y navegación completa con control remoto D-Pad.
 */
@Composable
fun TvReminderAlertHost(
    uiState: TvUiState,
    isUserDeactivated: Boolean
) {
    val refreshTrigger by TvTrainingRepository.remindersRefreshTrigger.collectAsState()
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val isLocalOnly by TvTrainingRepository.isLocalOnlyMode.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val allowReminders = isLocalOnly || subscription.features.allowReminders

    var reminders by remember { mutableStateOf<List<TvReminderItem>>(emptyList()) }
    var activeAlert by remember { mutableStateOf<TvReminderItem?>(null) }
    val firedMinuteKeys = remember { mutableSetOf<String>() }
    val snoozedUntilMs = remember { mutableMapOf<Int, Long>() }

    val isEligible = uiState !is TvUiState.Loading &&
        uiState !is TvUiState.Pairing &&
        uiState !is TvUiState.Error &&
        !isUserDeactivated &&
        allowReminders

    LaunchedEffect(isEligible, refreshTrigger) {
        if (!isEligible) {
            reminders = emptyList()
            activeAlert = null
            return@LaunchedEffect
        }
        val uid = TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId ?: 0
        if (uid <= 0) return@LaunchedEffect
        try {
            val res = withContext(Dispatchers.IO) {
                TvApiClient.getService().getReminders(uid)
            }
            if (res.success && res.data != null) {
                reminders = res.data.items
                com.kynectia.tv.reminders.TvReminderAlarmScheduler.saveAndRescheduleAll(context, res.data.items)
            }
        } catch (_: Exception) {}
    }

    LaunchedEffect(isEligible, reminders) {
        if (!isEligible) return@LaunchedEffect
        while (true) {
            val nowMs = System.currentTimeMillis()
            val now = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
            val minuteStamp = "${now.toLocalDate()}_${now.hour}_${now.minute}"

            if (activeAlert == null) {
                // Primero revisar pospuestos
                val dueSnooze = snoozedUntilMs.entries.firstOrNull { nowMs >= it.value }
                if (dueSnooze != null) {
                    snoozedUntilMs.remove(dueSnooze.key)
                    reminders.firstOrNull { it.id == dueSnooze.key && it.is_enabled }?.let {
                        activeAlert = it
                    }
                } else {
                    val due = reminders.firstOrNull { item ->
                        val key = "${item.id}_$minuteStamp"
                        key !in firedMinuteKeys && matchesTvReminderNow(item, now)
                    }
                    if (due != null) {
                        firedMinuteKeys.add("${due.id}_$minuteStamp")
                        if (firedMinuteKeys.size > 200) firedMinuteKeys.clear()
                        activeAlert = due
                    }
                }
            }
            delay(15_000L)
        }
    }

    val alert = activeAlert ?: return
    val doneFocus = remember(alert.id) { FocusRequester() }
    var doneFocused by remember { mutableStateOf(false) }
    var snoozeFocused by remember { mutableStateOf(false) }

    TvOrientedDialog(
        onDismissRequest = { activeAlert = null },
        dismissOnClickOutside = false
    ) {
    LaunchedEffect(alert.id) {
        if (alert.sound_enabled) {
            com.kynectia.tv.reminders.TvReminderSoundPlayer.play(context, alert.is_alarm_style)
        }
        for (attempt in 1..6) {
            delay(if (attempt == 1) 80L else 100L)
            if (doneFocus.safeRequestFocus()) break
        }
    }
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(2.dp, KynectiaLime.copy(alpha = 0.8f)),
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = KynectiaLime.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.55f)),
                    modifier = Modifier.size(62.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(30.dp))
                    }
                }
                Text("RECORDATORIO • ${String.format(Locale.US, "%02d:%02d", alert.hour, alert.minute)}", color = CianTech, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Text(alert.title, color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                Text(
                    alert.description?.takeIf { it.isNotBlank() } ?: "Es momento de cumplir tu recordatorio programado en Kynectia.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            com.kynectia.tv.reminders.TvReminderSoundPlayer.stop()
                            snoozedUntilMs[alert.id] = System.currentTimeMillis() + 10 * 60_000L
                            activeAlert = null
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = if (snoozeFocused) BorderStroke(2.dp, Color.White) else BorderStroke(1.dp, DarkBorder),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (snoozeFocused) KynectiaBlue else DarkSurfaceVariant,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .onFocusChanged { snoozeFocused = it.isFocused }
                    ) {
                        Text("Posponer 10 min", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            com.kynectia.tv.reminders.TvReminderSoundPlayer.stop()
                            activeAlert = null
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = if (doneFocused) BorderStroke(2.dp, Color.White) else null,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (doneFocused) CianTech else KynectiaLime,
                            contentColor = if (doneFocused) DarkBackground else Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .focusRequester(doneFocus)
                            .onFocusChanged { doneFocused = it.isFocused }
                    ) {
                        Text("Hecho", fontWeight = FontWeight.Black, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
