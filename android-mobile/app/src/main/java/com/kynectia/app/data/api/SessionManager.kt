package com.kynectia.app.data.api

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.kynectia.app.BuildConfig
import com.kynectia.app.data.model.UserProfile
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SessionManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("kynectia_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_USE_INTERNET = "use_internet_connection"
        private const val KEY_IS_DEVELOPER = "is_developer_user"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_USER_PROFILE = "user_profile"

        const val INTERNET_URL = "https://kynectia.maldo.uk/api/v1/"
        const val HOST_LAN_URL = "http://192.168.20.8:4000/api/v1/"
        const val ADB_REVERSE_URL = "http://localhost:4000/api/v1/"
        const val EMULATOR_URL = "https://kynectia.maldo.uk/api/v1/"

        @Volatile
        private var instance: SessionManager? = null

        fun getInstance(context: Context): SessionManager {
            return instance ?: synchronized(this) {
                instance ?: SessionManager(context.applicationContext).also { instance = it }
            }
        }
    }

    val isEmulator: Boolean
        get() = Build.FINGERPRINT.startsWith("generic")
                || Build.FINGERPRINT.startsWith("unknown")
                || Build.MODEL.contains("google_sdk")
                || Build.MODEL.contains("Emulator")
                || Build.MODEL.contains("Android SDK built for x86")

    var isInternetMode: Boolean
        get() = prefs.getBoolean(KEY_USE_INTERNET, true)
        set(value) {
            val targetUrl = if (value) INTERNET_URL else HOST_LAN_URL
            prefs.edit()
                .putBoolean(KEY_USE_INTERNET, value)
                .putString(KEY_BASE_URL, targetUrl)
                .apply()
            ApiClient.reset()
        }

    var baseUrl: String
        get() {
            val hasExplicitNetPref = prefs.contains(KEY_USE_INTERNET)
            val useInternet = prefs.getBoolean(KEY_USE_INTERNET, true)
            val saved = prefs.getString(KEY_BASE_URL, null)
            return if (!saved.isNullOrBlank()) {
                // Auto-migrar URLs antiguas (local/emulador/PC anterior o LAN previa sin preferencia explícita)
                if (saved.contains("10.0.2.2") || saved.contains("localhost") || saved.contains("127.0.0.1") || saved.contains("192.168.0.24")) {
                    if (useInternet) INTERNET_URL else HOST_LAN_URL
                } else if (!hasExplicitNetPref && saved == HOST_LAN_URL) {
                    INTERNET_URL
                } else {
                    saved
                }
            } else {
                if (useInternet) INTERNET_URL else HOST_LAN_URL
            }
        }
        set(value) {
            val normalized = if (value.endsWith("/")) value else "$value/"
            val detectedInternet = normalized.startsWith("https://", ignoreCase = true) ||
                normalized.contains("kynectia.maldo.uk", ignoreCase = true)
            prefs.edit()
                .putString(KEY_BASE_URL, normalized)
                .putBoolean(KEY_USE_INTERNET, detectedInternet)
                .apply()
            ApiClient.reset()
        }

    var isDeveloper: Boolean
        get() = prefs.getBoolean(KEY_IS_DEVELOPER, getUserProfile().let { it.isDeveloper || it.userType.equals("desarrollador", ignoreCase = true) })
        set(value) {
            prefs.edit().putBoolean(KEY_IS_DEVELOPER, value).apply()
        }

    var authToken: String?
        get() = prefs.getString(KEY_AUTH_TOKEN, null)
        set(value) {
            prefs.edit().putString(KEY_AUTH_TOKEN, value).apply()
        }

    val isLoggedIn: Boolean
        get() = !authToken.isNullOrBlank()

    fun saveUserProfile(profile: UserProfile) {
        val serialized = json.encodeToString(profile)
        prefs.edit().putString(KEY_USER_PROFILE, serialized).apply()
    }

    fun getUserProfile(): UserProfile {
        val serialized = prefs.getString(KEY_USER_PROFILE, null)
        return if (serialized != null) {
            try {
                json.decodeFromString<UserProfile>(serialized)
            } catch (e: Exception) {
                UserProfile()
            }
        } else {
            UserProfile()
        }
    }

    fun clearSession() {
        prefs.edit().remove(KEY_AUTH_TOKEN).remove(KEY_USER_PROFILE).remove(KEY_IS_DEVELOPER).apply()
    }
}
