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
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Ajuste persistente de escala, posición y modo de ajuste del video de fondo del tema Cristal.
 * Se guarda por separado para Horizontal y Vertical.
 */
data class CristalVideoFraming(
    val scale: Float = 1.0f,
    val offsetX: Float = 0.0f,
    val offsetY: Float = 0.0f,
    val fillScreen: Boolean = true
) {
    val isDefault: Boolean
        get() = abs(scale - 1.0f) < 0.005f &&
            abs(offsetX) < 0.005f &&
            abs(offsetY) < 0.005f &&
            fillScreen

    val isTransformed: Boolean
        get() = abs(scale - 1.0f) >= 0.005f ||
            abs(offsetX) >= 0.005f ||
            abs(offsetY) >= 0.005f

    val zoomPercent: Int
        get() = (scale * 100f).roundToInt()

    val offsetXPercent: Int
        get() = (offsetX * 100f).roundToInt()

    val offsetYPercent: Int
        get() = (offsetY * 100f).roundToInt()
}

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
    private const val KEY_CRISTAL_H_SCALE = "cristal_h_video_scale"
    private const val KEY_CRISTAL_H_OFFSET_X = "cristal_h_video_offset_x"
    private const val KEY_CRISTAL_H_OFFSET_Y = "cristal_h_video_offset_y"
    private const val KEY_CRISTAL_H_FILL = "cristal_h_video_fill"
    private const val KEY_CRISTAL_V_SCALE = "cristal_v_video_scale"
    private const val KEY_CRISTAL_V_OFFSET_X = "cristal_v_video_offset_x"
    private const val KEY_CRISTAL_V_OFFSET_Y = "cristal_v_video_offset_y"
    private const val KEY_CRISTAL_V_FILL = "cristal_v_video_fill"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var prefs: SharedPreferences? = null

    var isDarkTheme by mutableStateOf(true)
        private set

    var selectedVisualTheme by mutableStateOf(TvVisualTheme.DEFAULT)
        private set

    var cristalHorizontalVideoFraming by mutableStateOf(CristalVideoFraming())
        private set

    var cristalVerticalVideoFraming by mutableStateOf(CristalVideoFraming())
        private set

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = p
                    isDarkTheme = p.getBoolean(KEY_IS_DARK, true)
                    selectedVisualTheme = TvVisualTheme.fromId(p.getString(KEY_UI_THEME, TvVisualTheme.DEFAULT.id))
                    cristalHorizontalVideoFraming = CristalVideoFraming(
                        scale = p.getFloat(KEY_CRISTAL_H_SCALE, 1.0f).coerceIn(0.45f, 2.50f),
                        offsetX = p.getFloat(KEY_CRISTAL_H_OFFSET_X, 0.0f).coerceIn(-0.60f, 0.60f),
                        offsetY = p.getFloat(KEY_CRISTAL_H_OFFSET_Y, 0.0f).coerceIn(-0.60f, 0.60f),
                        fillScreen = p.getBoolean(KEY_CRISTAL_H_FILL, true)
                    )
                    cristalVerticalVideoFraming = CristalVideoFraming(
                        scale = p.getFloat(KEY_CRISTAL_V_SCALE, 1.0f).coerceIn(0.45f, 2.50f),
                        offsetX = p.getFloat(KEY_CRISTAL_V_OFFSET_X, 0.0f).coerceIn(-0.60f, 0.60f),
                        offsetY = p.getFloat(KEY_CRISTAL_V_OFFSET_Y, 0.0f).coerceIn(-0.60f, 0.60f),
                        fillScreen = p.getBoolean(KEY_CRISTAL_V_FILL, true)
                    )
                }
            }
        }
    }

    fun getCristalVideoFraming(isVertical: Boolean): CristalVideoFraming {
        return if (isVertical) cristalVerticalVideoFraming else cristalHorizontalVideoFraming
    }

    private fun saveCristalVideoFraming(context: Context, isVertical: Boolean, framing: CristalVideoFraming) {
        init(context)
        val clamped = CristalVideoFraming(
            scale = (framing.scale.coerceIn(0.45f, 2.50f) * 100f).roundToInt() / 100f,
            offsetX = (framing.offsetX.coerceIn(-0.60f, 0.60f) * 100f).roundToInt() / 100f,
            offsetY = (framing.offsetY.coerceIn(-0.60f, 0.60f) * 100f).roundToInt() / 100f,
            fillScreen = framing.fillScreen
        )
        if (isVertical) {
            cristalVerticalVideoFraming = clamped
            prefs?.edit()
                ?.putFloat(KEY_CRISTAL_V_SCALE, clamped.scale)
                ?.putFloat(KEY_CRISTAL_V_OFFSET_X, clamped.offsetX)
                ?.putFloat(KEY_CRISTAL_V_OFFSET_Y, clamped.offsetY)
                ?.putBoolean(KEY_CRISTAL_V_FILL, clamped.fillScreen)
                ?.apply()
        } else {
            cristalHorizontalVideoFraming = clamped
            prefs?.edit()
                ?.putFloat(KEY_CRISTAL_H_SCALE, clamped.scale)
                ?.putFloat(KEY_CRISTAL_H_OFFSET_X, clamped.offsetX)
                ?.putFloat(KEY_CRISTAL_H_OFFSET_Y, clamped.offsetY)
                ?.putBoolean(KEY_CRISTAL_H_FILL, clamped.fillScreen)
                ?.apply()
        }
    }

    fun adjustCristalVideoZoom(context: Context, isVertical: Boolean, delta: Float) {
        val current = getCristalVideoFraming(isVertical)
        saveCristalVideoFraming(context, isVertical, current.copy(scale = current.scale + delta))
    }

    fun moveCristalVideo(context: Context, isVertical: Boolean, deltaX: Float, deltaY: Float) {
        val current = getCristalVideoFraming(isVertical)
        saveCristalVideoFraming(
            context,
            isVertical,
            current.copy(
                offsetX = current.offsetX + deltaX,
                offsetY = current.offsetY + deltaY
            )
        )
    }

    fun toggleCristalVideoFillMode(context: Context, isVertical: Boolean) {
        val current = getCristalVideoFraming(isVertical)
        saveCristalVideoFraming(context, isVertical, current.copy(fillScreen = !current.fillScreen))
    }

    fun resetCristalVideoFraming(context: Context, isVertical: Boolean) {
        saveCristalVideoFraming(context, isVertical, CristalVideoFraming())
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
