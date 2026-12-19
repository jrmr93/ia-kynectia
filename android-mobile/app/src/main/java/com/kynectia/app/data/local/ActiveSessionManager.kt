package com.kynectia.app.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveSessionInfo(
    val backendSessionId: Int? = null,
    val routineId: Int,
    val routineName: String,
    val startedAt: Long = System.currentTimeMillis()
)

object ActiveSessionManager {
    private const val PREFS_NAME = "kynectia_active_workout_prefs"
    private const val KEY_ACTIVE_SESSION_ID = "active_session_id"
    private const val KEY_ACTIVE_ROUTINE_ID = "active_routine_id"
    private const val KEY_ACTIVE_ROUTINE_NAME = "active_routine_name"
    private const val KEY_ACTIVE_STARTED_AT = "active_started_at"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _activeSession = MutableStateFlow<ActiveSessionInfo?>(null)
    val activeSession: StateFlow<ActiveSessionInfo?> = _activeSession.asStateFlow()

    fun initialize(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = p
                    val routineId = p.getInt(KEY_ACTIVE_ROUTINE_ID, -1)
                    val routineName = p.getString(KEY_ACTIVE_ROUTINE_NAME, null)
                    val sessionId = if (p.contains(KEY_ACTIVE_SESSION_ID)) p.getInt(KEY_ACTIVE_SESSION_ID, 0) else null
                    val startedAt = p.getLong(KEY_ACTIVE_STARTED_AT, 0L)

                    if (routineId != -1 && !routineName.isNullOrBlank()) {
                        _activeSession.value = ActiveSessionInfo(
                            backendSessionId = sessionId,
                            routineId = routineId,
                            routineName = routineName,
                            startedAt = if (startedAt > 0L) startedAt else System.currentTimeMillis()
                        )
                    }
                }
            }
        }
    }

    fun startSession(routineId: Int, routineName: String, backendSessionId: Int? = null) {
        val started = System.currentTimeMillis()
        val info = ActiveSessionInfo(
            backendSessionId = backendSessionId,
            routineId = routineId,
            routineName = routineName,
            startedAt = started
        )
        _activeSession.value = info
        prefs?.edit()
            ?.putInt(KEY_ACTIVE_ROUTINE_ID, routineId)
            ?.putString(KEY_ACTIVE_ROUTINE_NAME, routineName)
            ?.putLong(KEY_ACTIVE_STARTED_AT, started)
            ?.apply {
                if (backendSessionId != null) {
                    putInt(KEY_ACTIVE_SESSION_ID, backendSessionId)
                } else {
                    remove(KEY_ACTIVE_SESSION_ID)
                }
            }
            ?.apply()
    }

    fun updateBackendSessionId(id: Int) {
        val current = _activeSession.value ?: return
        _activeSession.value = current.copy(backendSessionId = id)
        prefs?.edit()?.putInt(KEY_ACTIVE_SESSION_ID, id)?.apply()
    }

    fun clearSession() {
        _activeSession.value = null
        prefs?.edit()?.clear()?.apply()
    }

    fun hasActiveSession(): Boolean {
        return _activeSession.value != null
    }

    fun getActiveRoutineId(): Int? {
        return _activeSession.value?.routineId
    }

    fun getActiveRoutineName(): String? {
        return _activeSession.value?.routineName
    }
}
