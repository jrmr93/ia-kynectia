package com.kynectia.tv.data

import kotlinx.serialization.Serializable

@Serializable
data class TvReminderItem(
    val id: Int = 0,
    val user_id: Int = 0,
    val title: String = "",
    val description: String? = null,
    val category: String = "custom",
    val hour: Int = 8,
    val minute: Int = 0,
    val days_of_week: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val interval_minutes: Int? = null,
    val end_hour: Int? = null,
    val end_minute: Int? = null,
    val sound_enabled: Boolean = true,
    val vibration_enabled: Boolean = true,
    val is_alarm_style: Boolean = false,
    val notify_on_tv: Boolean = false,
    val linked_routine_id: Int? = null,
    val linked_routine_name: String? = null,
    val is_enabled: Boolean = true
)

@Serializable
data class TvRemindersResponse(
    val items: List<TvReminderItem> = emptyList(),
    val reminders_version: Long = 0L,
    val allow_reminders: Boolean = true,
    val max_reminders: Int? = null
)

@Serializable
data class TvSaveReminderRequest(
    val user_id: Int,
    val title: String,
    val description: String? = null,
    val category: String = "custom",
    val hour: Int,
    val minute: Int,
    val days_of_week: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val interval_minutes: Int? = null,
    val end_hour: Int? = null,
    val end_minute: Int? = null,
    val sound_enabled: Boolean = true,
    val vibration_enabled: Boolean = true,
    val is_alarm_style: Boolean = false,
    val notify_on_tv: Boolean = false,
    val linked_routine_id: Int? = null,
    val is_enabled: Boolean = true
)

@Serializable
data class TvToggleReminderRequest(
    val user_id: Int,
    val is_enabled: Boolean
)
