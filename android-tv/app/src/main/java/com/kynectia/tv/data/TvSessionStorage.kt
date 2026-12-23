package com.kynectia.tv.data

import android.content.Context
import android.content.SharedPreferences

data class SavedTvSession(
    val sessionId: String,
    val pinCode: String,
    val qrPayload: String,
    val isPaired: Boolean,
    val athleteName: String?,
    val athleteId: Int? = null
)

object TvSessionStorage {
    private const val PREFS_NAME = "kynectia_tv_session_prefs"
    private const val KEY_SESSION_ID = "saved_session_id"
    private const val KEY_PIN_CODE = "saved_pin_code"
    private const val KEY_QR_PAYLOAD = "saved_qr_payload"
    private const val KEY_IS_PAIRED = "saved_is_paired"
    private const val KEY_ATHLETE_NAME = "saved_athlete_name"
    private const val KEY_ATHLETE_ID = "saved_athlete_id"
    private const val KEY_ATHLETE_AVATAR_URL = "saved_athlete_avatar_url"
    private const val KEY_ATHLETE_IS_DEV = "saved_athlete_is_developer"
    private const val KEY_DISPLAY_MODE = "saved_display_mode"
    private const val KEY_ORIENTATION_MODE = "saved_orientation_mode"
    private const val KEY_LAST_LIVE_WORKOUT_JSON = "saved_last_live_workout_json"
    private const val KEY_LAST_LIVE_WORKOUT_TS = "saved_last_live_workout_ts"

    const val MODE_CATALOG = "catalog"
    const val MODE_MONITOR = "monitor"
    const val MODE_LOCAL = "local"

    private val snapshotJson = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                }
            }
        }
    }

    fun saveSession(
        sessionId: String,
        pinCode: String,
        qrPayload: String,
        isPaired: Boolean = false,
        athleteName: String? = null
    ) {
        prefs?.edit()
            ?.putString(KEY_SESSION_ID, sessionId)
            ?.putString(KEY_PIN_CODE, pinCode)
            ?.putString(KEY_QR_PAYLOAD, qrPayload)
            ?.putBoolean(KEY_IS_PAIRED, isPaired)
            ?.putString(KEY_ATHLETE_NAME, athleteName)
            ?.apply()
        if (!athleteName.isNullOrBlank()) {
            TvOfflineCacheStorage.saveLastConnectedAccount(athleteName)
        }
    }

    fun updatePairedStatus(
        isPaired: Boolean,
        athleteName: String?,
        athleteId: Int? = null,
        sessionId: String? = null,
        pinCode: String? = null,
        qrPayload: String? = null
    ) {
        val editor = prefs?.edit() ?: return
        editor.putBoolean(KEY_IS_PAIRED, isPaired)
        if (!sessionId.isNullOrBlank()) {
            editor.putString(KEY_SESSION_ID, sessionId)
        }
        if (!pinCode.isNullOrBlank()) {
            editor.putString(KEY_PIN_CODE, pinCode)
        }
        if (!qrPayload.isNullOrBlank()) {
            editor.putString(KEY_QR_PAYLOAD, qrPayload)
        }
        if (athleteName != null) {
            editor.putString(KEY_ATHLETE_NAME, athleteName)
            TvOfflineCacheStorage.saveLastConnectedAccount(athleteName)
        }
        if (athleteId != null && athleteId > 0) {
            editor.putInt(KEY_ATHLETE_ID, athleteId)
        }
        editor.apply()
    }

    /**
     * Devuelve el ID del atleta vinculado aunque falte temporalmente KEY_SESSION_ID
     * (evita falsos "Vincula tu cuenta" o fallback erróneo a userId=1).
     */
    fun getAthleteId(): Int? {
        val p = prefs ?: return null
        val isPaired = p.getBoolean(KEY_IS_PAIRED, false)
        val rawId = p.getInt(KEY_ATHLETE_ID, -1)
        return if (isPaired && rawId > 0) rawId else null
    }

    fun getSession(): SavedTvSession? {
        val p = prefs ?: return null
        val sessionId = p.getString(KEY_SESSION_ID, null) ?: return null
        if (sessionId.isBlank()) return null
        val pinCode = p.getString(KEY_PIN_CODE, "") ?: ""
        val qrPayload = p.getString(KEY_QR_PAYLOAD, "") ?: ""
        val isPaired = p.getBoolean(KEY_IS_PAIRED, false)
        val athleteName = p.getString(KEY_ATHLETE_NAME, null)
        val rawId = p.getInt(KEY_ATHLETE_ID, -1)
        val athleteId = if (rawId > 0) rawId else null

        return SavedTvSession(
            sessionId = sessionId,
            pinCode = pinCode,
            qrPayload = qrPayload,
            isPaired = isPaired,
            athleteName = athleteName,
            athleteId = athleteId
        )
    }

    fun saveDisplayMode(mode: String) {
        prefs?.edit()?.putString(KEY_DISPLAY_MODE, mode)?.commit()
    }

    fun getDisplayMode(): String {
        return prefs?.getString(KEY_DISPLAY_MODE, MODE_CATALOG) ?: MODE_CATALOG
    }

    fun saveOrientationMode(orientationName: String) {
        prefs?.edit()?.putString(KEY_ORIENTATION_MODE, orientationName)?.apply()
    }

    fun getOrientationMode(): String? {
        return prefs?.getString(KEY_ORIENTATION_MODE, null)
    }

    fun saveAthleteAvatarUrl(url: String?) {
        val editor = prefs?.edit() ?: return
        if (url.isNullOrBlank()) {
            editor.remove(KEY_ATHLETE_AVATAR_URL).apply()
        } else {
            editor.putString(KEY_ATHLETE_AVATAR_URL, url.trim()).apply()
        }
    }

    fun getAthleteAvatarUrl(): String? {
        return prefs?.getString(KEY_ATHLETE_AVATAR_URL, null)?.takeIf { it.isNotBlank() }
    }

    fun saveAthleteIsDeveloper(isDeveloper: Boolean) {
        prefs?.edit()?.putBoolean(KEY_ATHLETE_IS_DEV, isDeveloper)?.apply()
    }

    fun getAthleteIsDeveloper(): Boolean {
        return prefs?.getBoolean(KEY_ATHLETE_IS_DEV, false) ?: false
    }

    fun saveLastLiveWorkoutSnapshot(state: TvLiveWorkoutState?) {
        val editor = prefs?.edit() ?: return
        if (state == null || state.isFinished) {
            editor.remove(KEY_LAST_LIVE_WORKOUT_JSON).remove(KEY_LAST_LIVE_WORKOUT_TS).apply()
            return
        }
        try {
            val encoded = snapshotJson.encodeToString(TvLiveWorkoutState.serializer(), state)
            editor
                .putString(KEY_LAST_LIVE_WORKOUT_JSON, encoded)
                .putLong(KEY_LAST_LIVE_WORKOUT_TS, System.currentTimeMillis())
                .apply()
        } catch (_: Exception) {}
    }

    fun getRecentLiveWorkoutSnapshot(maxAgeMs: Long = 30 * 60 * 1000L): TvLiveWorkoutState? {
        val p = prefs ?: return null
        val ts = p.getLong(KEY_LAST_LIVE_WORKOUT_TS, 0L)
        if (ts <= 0L || System.currentTimeMillis() - ts > maxAgeMs) return null
        val raw = p.getString(KEY_LAST_LIVE_WORKOUT_JSON, null) ?: return null
        return try {
            snapshotJson.decodeFromString(TvLiveWorkoutState.serializer(), raw)
        } catch (_: Exception) {
            null
        }
    }

    fun clearSession() {
        prefs?.edit()?.clear()?.commit()
    }

    fun hasSavedSession(): Boolean {
        return getSession() != null
    }

    fun isAccountLinked(): Boolean {
        val s = getSession() ?: return false
        return s.isPaired && !s.athleteName.isNullOrBlank()
    }
}
