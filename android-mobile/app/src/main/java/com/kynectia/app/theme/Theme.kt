package com.kynectia.app.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val KynectiaDarkColorScheme = darkColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Blanco,
    primaryContainer = Color(0xFF17305E),
    onPrimaryContainer = Color(0xFF60A5FA),

    secondary = Color(0xFF60A5FA),
    onSecondary = Color(0xFF08142C),
    secondaryContainer = Color(0xFF163366),
    onSecondaryContainer = Color(0xFF93C5FD),

    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF08142C),

    background = Color(0xFF08142C),
    onBackground = Blanco,

    surface = Color(0xFF102347),
    onSurface = Blanco,
    surfaceVariant = Color(0xFF17305E),
    onSurfaceVariant = Color(0xFFCBD5E1),

    outline = Color(0xFF1E3A6E),
    outlineVariant = Color(0xA660A5FA),

    error = Color(0xFFEF4444),
    onError = Color.White
)

private val KynectiaLightColorScheme = lightColorScheme(
    primary = Color(0xFF0062D6),
    onPrimary = Blanco,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF003B82),

    secondary = Color(0xFF0082B3),
    onSecondary = Blanco,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF035373),

    tertiary = Color(0xFF0284C7),
    onTertiary = Blanco,

    background = Blanco,
    onBackground = Color(0xFF0F172A),

    surface = Color(0xFFF4F7FB),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE7EFF8),
    onSurfaceVariant = Color(0xFF475569),

    outline = Color(0xFFCBD9E8),
    outlineVariant = Color(0xFF93C5FD),

    error = Color(0xFFDC2626),
    onError = Blanco
)

private val KynectiaCristalDarkColorScheme = darkColorScheme(
    primary = Color(0xFF00F28B),
    onPrimary = Color(0xFF052417),
    primaryContainer = Color(0xFF142B2C),
    onPrimaryContainer = Color(0xFF16D6DF),

    secondary = Color(0xFF16D6DF),
    onSecondary = Color(0xFF071B20),
    secondaryContainer = Color(0xFF12363B),
    onSecondaryContainer = Color(0xFF67E8F9),

    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF090F15),

    background = Color(0xFF090F15),
    onBackground = Color(0xFFF4F8FB),

    surface = Color(0xFF141E28),
    onSurface = Color(0xFFF4F8FB),
    surfaceVariant = Color(0xFF1D2A37),
    onSurfaceVariant = Color(0xFFB7C5D3),

    outline = Color(0xFF2D3E4F),
    outlineVariant = Color(0x55FFFFFF),

    error = Color(0xFFEF4444),
    onError = Color.White
)

private val KynectiaCristalLightColorScheme = lightColorScheme(
    primary = Color(0xFF009E6D),
    onPrimary = Blanco,
    primaryContainer = Color(0xFFD2F5EE),
    onPrimaryContainer = Color(0xFF044230),

    secondary = Color(0xFF0891B2),
    onSecondary = Blanco,
    secondaryContainer = Color(0xFFD8F5F3),
    onSecondaryContainer = Color(0xFF084C5E),

    tertiary = Color(0xFF00C972),
    onTertiary = Blanco,

    background = Color(0xFFEEF4F7),
    onBackground = Color(0xFF0F172A),

    surface = Color(0xFFF7FAFC),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE3EDF2),
    onSurfaceVariant = Color(0xFF475569),

    outline = Color(0xFFC3D5E0),
    outlineVariant = Color(0xFF67E8F9),

    error = Color(0xFFDC2626),
    onError = Blanco
)

@Composable
fun KynectiaTheme(
    darkTheme: Boolean = ThemeManager.isDarkTheme,
    visualTheme: AppVisualTheme = ThemeManager.selectedVisualTheme,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    val scheme = when (visualTheme) {
        AppVisualTheme.CRISTAL -> if (darkTheme) KynectiaCristalDarkColorScheme else KynectiaCristalLightColorScheme
        AppVisualTheme.DEFAULT -> if (darkTheme) KynectiaDarkColorScheme else KynectiaLightColorScheme
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = Typography,
        content = content
    )
}
