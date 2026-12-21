package com.kynectia.tv.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvSessionStorage
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.data.TvUpdateUserThemeRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Catálogo extensible de Temas Visuales de Kynectia TV (solo cambian apariencia, estilos y colores;
 * nunca modifican funcionalidades). Los futuros temas se agregan directamente aquí.
 */
enum class TvVisualTheme(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val isDefault: Boolean = false,
    val previewPrimary: Color,
    val previewAccent: Color,
    val previewSurface: Color
) {
    DEFAULT(
        id = "default",
        displayName = "Kynectia Clásico",
        subtitle = "Apariencia actual por defecto (azul eléctrico y cian tecnológico)",
        isDefault = true,
        previewPrimary = Color(0xFF2563EB),
        previewAccent = Color(0xFF38BDF8),
        previewSurface = Color(0xFF0B1C3D)
    );

    companion object {
        fun fromId(raw: String?): TvVisualTheme {
            val clean = raw?.trim()?.lowercase() ?: return DEFAULT
            return entries.firstOrNull { it.id == clean } ?: DEFAULT
        }
    }
}

object TvThemeManager {
    private const val PREFS_NAME = "kynectia_tv_theme_prefs"
    private const val KEY_IS_DARK = "tv_is_dark_theme"
    private const val KEY_UI_THEME = "tv_selected_ui_theme"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var prefs: SharedPreferences? = null

    var isDarkTheme by mutableStateOf(true)
        private set

    var selectedVisualTheme by mutableStateOf(TvVisualTheme.DEFAULT)
        private set

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = p
                    isDarkTheme = p.getBoolean(KEY_IS_DARK, true)
                    selectedVisualTheme = TvVisualTheme.fromId(p.getString(KEY_UI_THEME, TvVisualTheme.DEFAULT.id))
                }
            }
        }
    }

    fun setDarkTheme(context: Context, dark: Boolean, syncToAccount: Boolean = false) {
        init(context)
        isDarkTheme = dark
        prefs?.edit()?.putBoolean(KEY_IS_DARK, dark)?.apply()
        if (syncToAccount) {
            syncAccountThemeToServer()
        }
    }

    fun setVisualTheme(context: Context, theme: TvVisualTheme, syncToAccount: Boolean = true) {
        init(context)
        selectedVisualTheme = theme
        prefs?.edit()?.putString(KEY_UI_THEME, theme.id)?.apply()
        if (syncToAccount) {
            syncAccountThemeToServer()
        }
    }

    fun toggleTheme(context: Context): Boolean {
        val next = !isDarkTheme
        setDarkTheme(context, next, syncToAccount = true)
        return next
    }

    fun applyThemeModeKey(context: Context, mode: String?) {
        val normalized = mode?.trim()?.lowercase() ?: return
        when (normalized) {
            "light" -> if (isDarkTheme) setDarkTheme(context, false, syncToAccount = false)
            "dark" -> if (!isDarkTheme) setDarkTheme(context, true, syncToAccount = false)
        }
    }

    fun applyVisualThemeKey(context: Context, uiThemeId: String?) {
        if (uiThemeId.isNullOrBlank()) return
        val resolved = TvVisualTheme.fromId(uiThemeId)
        if (resolved != selectedVisualTheme) {
            setVisualTheme(context, resolved, syncToAccount = false)
        }
    }

    fun syncAccountThemeToServer() {
        if (TvTrainingRepository.isLocalOnlyMode.value) return
        val userId = TvSessionStorage.getSession()?.athleteId ?: return
        if (userId <= 0) return
        val uiTheme = selectedVisualTheme.id
        val mode = getThemeKey()
        scope.launch {
            try {
                TvApiClient.getService().updateUserTheme(
                    TvUpdateUserThemeRequest(
                        userId = userId,
                        uiTheme = uiTheme,
                        themeMode = mode
                    )
                )
            } catch (_: Exception) {}
        }
    }

    fun getThemeKey(): String = if (isDarkTheme) "dark" else "light"
    fun getVisualThemeId(): String = selectedVisualTheme.id
}
