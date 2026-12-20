package com.kynectia.tv.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TvDarkColorScheme = darkColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Blanco,
    primaryContainer = Color(0xFF17305E),
    onPrimaryContainer = Color(0xFF60A5FA),

    secondary = Color(0xFF60A5FA),
    onSecondary = Color(0xFF08142C),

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

private val TvLightColorScheme = lightColorScheme(
    primary = Color(0xFF0062D6),
    onPrimary = Blanco,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF003B82),

    secondary = Color(0xFF0082B3),
    onSecondary = Blanco,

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

@Composable
fun KynectiaTvTheme(
    darkTheme: Boolean = TvThemeManager.isDarkTheme,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) TvDarkColorScheme else TvLightColorScheme,
        typography = TvTypography,
        content = content
    )
}
