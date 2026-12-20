package com.kynectia.tv.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ============================================================
// PALETA OFICIAL KYNECTIA TV (AZUL MARINO REAL OSCURO + CLARO)
// ============================================================
val NegroProfundo = Color(0xFF08142C)  // Azul Marino Real Profundo #08142C
val Blanco = Color(0xFFFFFFFF)         // #FFFFFF

// Colores de acento adaptativos (Cobalto + Celeste + Ámbar en Oscuro)
val AzulElectrico: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF2563EB) else Color(0xFF0062D6)

val CianTech: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF60A5FA) else Color(0xFF0082B3)

// Gradiente Oficial de Marca
val KynectiaBrandGradient: Brush
    get() = Brush.linearGradient(colors = listOf(CianTech, AzulElectrico))

val KynectiaHorizontalGradient: Brush
    get() = Brush.horizontalGradient(colors = listOf(CianTech, AzulElectrico))

// Superficies adaptativas (Modo Oscuro Azul Marino Real / Modo Claro con fondo blanco puro)
val DarkBackground: Color
    get() = if (TvThemeManager.isDarkTheme) NegroProfundo else Blanco

val DarkSurface: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF102347) else Color(0xFFF4F7FB)

val DarkSurfaceVariant: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF17305E) else Color(0xFFE7EFF8)

val DarkBorder: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF1E3A6E) else Color(0xFFCBD9E8)

val DarkBorderActive: Color
    get() = CianTech.copy(alpha = if (TvThemeManager.isDarkTheme) 0.65f else 0.7f)

// Tokens auxiliares para tarjetas, tiras y celdas del calendario
val TopOrientationStripBg: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF060F22) else Color(0xFFEEF3F9)

val IconBadgeBg: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF142B54) else Color(0xFFE0F2FE)

val SubtleTileBg: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF132952) else Color(0xFFEBF2FA)

val CalendarCellBg: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF0D1D3B) else Blanco

val CalendarActiveDayBg: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF163366) else Color(0xFFDCF2FD)

val RestCardBg: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF0B2248) else Color(0xFFE0F2FE)

// Textos adaptativos
val TextPrimary: Color
    get() = if (TvThemeManager.isDarkTheme) Blanco else Color(0xFF0F172A)

val TextSecondary: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFFCBD5E1) else Color(0xFF475569)

val TextMuted: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF94A3B8) else Color(0xFF64748B)

// Acentos de Rendimiento / Estado (Ámbar deportivo en Oscuro)
val CalorieOrange: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFFF59E0B) else Color(0xFFEA580C)

val SuccessGreen: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF10B981) else Color(0xFF059669)

val WarningAmber: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFFF59E0B) else Color(0xFFD97706)

val ErrorRed: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFFEF4444) else Color(0xFFDC2626)

// Compatibilidad retroactiva
val KynectiaBlue: Color
    get() = AzulElectrico

val KynectiaBlueLight: Color
    get() = if (TvThemeManager.isDarkTheme) Color(0xFF60A5FA) else Color(0xFF0284C7)

val KynectiaBlueDark: Color
    get() = Color(0xFF1D4ED8)

val KynectiaCyan: Color
    get() = CianTech

val KynectiaLime: Color
    get() = AzulElectrico

val KynectiaLimeDark: Color
    get() = Color(0xFF1D4ED8)

val KynectiaOrange: Color
    get() = CalorieOrange
