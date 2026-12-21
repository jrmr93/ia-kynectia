package com.kynectia.app.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.api.SessionManager
import com.kynectia.app.data.model.UpdateUserThemeRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Catálogo extensible de Temas Visuales de Kynectia (solo cambian apariencia, estilos y colores;
 * nunca modifican funcionalidades). Los futuros temas se agregan directamente aquí.
 */
enum class AppVisualTheme(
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
    ),
    CRISTAL(
        id = "cristal",
        displayName = "Cristal",
        subtitle = "Paneles translúcidos tipo vidrio sobre video de fondo (esmeralda y cian)",
        isDefault = false,
        previewPrimary = Color(0xFF00F28B),
        previewAccent = Color(0xFF16D6DF),
        previewSurface = Color(0xFF101820)
    );

    companion object {
        fun fromId(raw: String?): AppVisualTheme {
            val clean = raw?.trim()?.lowercase() ?: return DEFAULT
            return entries.firstOrNull { it.id == clean } ?: DEFAULT
        }
    }
}

object ThemeManager {
    private const val PREFS_NAME = "kynectia_mobile_theme_prefs"
    private const val KEY_IS_DARK = "is_dark_theme"
    private const val KEY_UI_THEME = "selected_ui_theme"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var prefs: SharedPreferences? = null

    var isDarkTheme by mutableStateOf(true)
        private set

    var selectedVisualTheme by mutableStateOf(AppVisualTheme.DEFAULT)
        private set

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = p
                    isDarkTheme = p.getBoolean(KEY_IS_DARK, true)
                    selectedVisualTheme = AppVisualTheme.fromId(p.getString(KEY_UI_THEME, AppVisualTheme.DEFAULT.id))
                }
            }
        }
    }

    fun setDarkTheme(context: Context, dark: Boolean, syncToAccount: Boolean = true) {
        init(context)
        isDarkTheme = dark
        prefs?.edit()?.putBoolean(KEY_IS_DARK, dark)?.apply()
        if (syncToAccount) {
            syncAccountThemeToServer(context)
        }
    }

    fun setVisualTheme(context: Context, theme: AppVisualTheme, syncToAccount: Boolean = true) {
        init(context)
        selectedVisualTheme = theme
        prefs?.edit()?.putString(KEY_UI_THEME, theme.id)?.apply()
        if (syncToAccount) {
            syncAccountThemeToServer(context)
        }
    }

    fun applyRemoteAccountTheme(context: Context, uiThemeId: String?, themeMode: String?) {
        init(context)
        if (!uiThemeId.isNullOrBlank()) {
            val resolved = AppVisualTheme.fromId(uiThemeId)
            if (resolved != selectedVisualTheme) {
                setVisualTheme(context, resolved, syncToAccount = false)
            }
        }
        when (themeMode?.trim()?.lowercase()) {
            "light" -> if (isDarkTheme) setDarkTheme(context, false, syncToAccount = false)
            "dark" -> if (!isDarkTheme) setDarkTheme(context, true, syncToAccount = false)
        }
    }

    fun syncAccountThemeToServer(context: Context) {
        val appCtx = context.applicationContext
        val sm = SessionManager.getInstance(appCtx)
        if (!sm.isLoggedIn) return
        val userId = sm.getUserProfile().id
        if (userId <= 0) return
        val uiTheme = selectedVisualTheme.id
        val mode = getThemeKey()
        scope.launch {
            try {
                ApiClient.getService(appCtx).updateUserTheme(
                    UpdateUserThemeRequest(
                        userId = userId,
                        uiTheme = uiTheme,
                        themeMode = mode
                    )
                )
            } catch (_: Exception) {}
        }
    }

    fun toggleTheme(context: Context): Boolean {
        val next = !isDarkTheme
        setDarkTheme(context, next)
        return next
    }

    fun getThemeKey(): String = if (isDarkTheme) "dark" else "light"
    fun getVisualThemeId(): String = selectedVisualTheme.id
}
