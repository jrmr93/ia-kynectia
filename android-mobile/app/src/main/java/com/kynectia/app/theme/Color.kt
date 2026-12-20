package com.kynectia.app.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ============================================================
// PALETA OFICIAL KYNECTIA (AZUL MARINO REAL OSCURO + CLARO)
// ============================================================
val NegroProfundo = Color(0xFF08142C)  // Azul Marino Real Profundo #08142C
val Blanco = Color(0xFFFFFFFF)         // #FFFFFF

// Colores de acento adaptativos (Cobalto + Celeste + Ámbar en Oscuro / Alta legibilidad en Claro)
val AzulElectrico: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF2563EB) else Color(0xFF0062D6)

val CianTech: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF60A5FA) else Color(0xFF0082B3)

// Gradiente Oficial de Marca
val KynectiaBrandGradient: Brush
    get() = Brush.linearGradient(colors = listOf(CianTech, AzulElectrico))

val KynectiaHorizontalGradient: Brush
    get() = Brush.horizontalGradient(colors = listOf(CianTech, AzulElectrico))

// Superficies adaptativas (Modo Oscuro Azul Marino Real / Modo Claro con fondo blanco puro)
val DarkBackground: Color
    get() = if (ThemeManager.isDarkTheme) NegroProfundo else Blanco

val DarkSurface: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF102347) else Color(0xFFF4F7FB)

val DarkSurfaceVariant: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF17305E) else Color(0xFFE7EFF8)

val DarkBorder: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF1E3A6E) else Color(0xFFCBD9E8)

val DarkBorderActive: Color
    get() = CianTech.copy(alpha = if (ThemeManager.isDarkTheme) 0.65f else 0.65f)

// Superficies de acento suave (tarjetas destacadas, calendario activo)
val HighlightCardBg: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF0D2042) else Color(0xFFEBF5FF)

val CalendarActiveDayBg: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF163366) else Color(0xFFDCF2FD)

// Textos adaptativos
val TextPrimary: Color
    get() = if (ThemeManager.isDarkTheme) Blanco else Color(0xFF0F172A)

val TextSecondary: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFFCBD5E1) else Color(0xFF475569)

val TextMuted: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF94A3B8) else Color(0xFF64748B)

// Acentos de Rendimiento / Fitness (Ámbar deportivo en Oscuro)
val CalorieOrange: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFFF59E0B) else Color(0xFFEA580C)

val SuccessGreen: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF10B981) else Color(0xFF059669)

val WarningAmber: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFFF59E0B) else Color(0xFFD97706)

val ErrorRed: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFFEF4444) else Color(0xFFDC2626)

// Compatibilidad retroactiva: mapeados a la identidad adaptativa de marca
val KynectiaBlue: Color
    get() = AzulElectrico

val KynectiaBlueLight: Color
    get() = if (ThemeManager.isDarkTheme) Color(0xFF60A5FA) else Color(0xFF0284C7)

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
