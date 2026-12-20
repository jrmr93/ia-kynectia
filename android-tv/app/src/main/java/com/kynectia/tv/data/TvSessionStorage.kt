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
    private const val KEY_DISPLAY_MODE = "saved_display_mode"

    const val MODE_CATALOG = "catalog"
    const val MODE_MONITOR = "monitor"
    const val MODE_LOCAL = "local"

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

    fun updatePairedStatus(isPaired: Boolean, athleteName: String?, athleteId: Int? = null) {
        val editor = prefs?.edit() ?: return
        editor.putBoolean(KEY_IS_PAIRED, isPaired)
        if (athleteName != null) {
            editor.putString(KEY_ATHLETE_NAME, athleteName)
            TvOfflineCacheStorage.saveLastConnectedAccount(athleteName)
        }
        if (athleteId != null && athleteId > 0) {
            editor.putInt(KEY_ATHLETE_ID, athleteId)
        }
        editor.apply()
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
