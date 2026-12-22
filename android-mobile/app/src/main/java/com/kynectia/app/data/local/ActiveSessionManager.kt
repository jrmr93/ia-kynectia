package com.kynectia.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.kynectia.app.data.model.ActiveWorkoutSessionData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveSessionInfo(
    val backendSessionId: Int? = null,
    val routineId: Int,
    val routineName: String,
    val source: String? = "mobile",
    val startedAt: Long = System.currentTimeMillis()
)

object ActiveSessionManager {
    private const val PREFS_NAME = "kynectia_active_workout_prefs"
    private const val KEY_ACTIVE_SESSION_ID = "active_session_id"
    private const val KEY_ACTIVE_ROUTINE_ID = "active_routine_id"
    private const val KEY_ACTIVE_ROUTINE_NAME = "active_routine_name"
    private const val KEY_ACTIVE_SOURCE = "active_source"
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
                    val source = p.getString(KEY_ACTIVE_SOURCE, "mobile")
                    val startedAt = p.getLong(KEY_ACTIVE_STARTED_AT, 0L)

                    if (routineId != -1 && !routineName.isNullOrBlank()) {
                        _activeSession.value = ActiveSessionInfo(
                            backendSessionId = sessionId,
                            routineId = routineId,
                            routineName = routineName,
                            source = source,
                            startedAt = if (startedAt > 0L) startedAt else System.currentTimeMillis()
                        )
                    }
                }
            }
        }
    }

    fun startSession(
        routineId: Int,
        routineName: String,
        backendSessionId: Int? = null,
        source: String? = "mobile"
    ) {
        val started = System.currentTimeMillis()
        val info = ActiveSessionInfo(
            backendSessionId = backendSessionId,
            routineId = routineId,
            routineName = routineName,
            source = source,
            startedAt = started
        )
        _activeSession.value = info
        prefs?.edit()
            ?.putInt(KEY_ACTIVE_ROUTINE_ID, routineId)
            ?.putString(KEY_ACTIVE_ROUTINE_NAME, routineName)
            ?.putString(KEY_ACTIVE_SOURCE, source ?: "mobile")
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

    /**
     * Sincroniza el estado local del banner "Entrenamiento en curso" con la sesión activa
     * real reportada por el backend (creada en TV o en móvil).
     */
    fun syncFromBackend(session: ActiveWorkoutSessionData?) {
        val current = _activeSession.value
        if (session == null) {
            if (current == null) return
            // Si el móvil acaba de iniciar una sesión offline/en vuelo hace pocos segundos, no parpadear
            val isFreshLocalPending = current.backendSessionId == null &&
                current.source != "tv" &&
                (System.currentTimeMillis() - current.startedAt) < 15_000L
            if (!isFreshLocalPending) {
                clearSession()
            }
            return
        }

        val routineId = session.routine_id ?: -1
        val isSame = current != null &&
            current.backendSessionId == session.id &&
            current.routineId == routineId &&
            current.routineName == session.routine_name &&
            current.source == (session.source ?: "mobile")
        if (isSame) return

        val started = current?.takeIf { it.backendSessionId == session.id }?.startedAt
            ?: parseIsoMillis(session.started_at)
            ?: System.currentTimeMillis()

        val info = ActiveSessionInfo(
            backendSessionId = session.id,
            routineId = routineId,
            routineName = session.routine_name,
            source = session.source ?: "mobile",
            startedAt = started
        )
        _activeSession.value = info
        prefs?.edit()
            ?.putInt(KEY_ACTIVE_SESSION_ID, session.id)
            ?.putInt(KEY_ACTIVE_ROUTINE_ID, routineId)
            ?.putString(KEY_ACTIVE_ROUTINE_NAME, session.routine_name)
            ?.putString(KEY_ACTIVE_SOURCE, info.source)
            ?.putLong(KEY_ACTIVE_STARTED_AT, started)
            ?.apply()
    }

    private fun parseIsoMillis(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        return try {
            java.time.Instant.parse(raw).toEpochMilli()
        } catch (_: Exception) {
            null
        }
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
