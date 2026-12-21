package com.kynectia.app.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ============================================================
// PALETA ADAPTATIVA KYNECTIA MOBILE (CLÁSICO + CRISTAL)
// ============================================================
val NegroProfundo = Color(0xFF08142C)  // Azul Marino Real Profundo #08142C
val Blanco = Color(0xFFFFFFFF)         // #FFFFFF

// Tokens dedicados del Tema Cristal (vidrio esmerilado oscuro sobre video de fondo)
val CristalBgDeep = Color(0xFF090F15)
val CristalGlassSurface = Color(0xB8141D26)
val CristalGlassSurfaceStrong = Color(0xCC101821)
val CristalGlassTile = Color(0x991E2A36)
val CristalGlassPill = Color(0xA6192430)
val CristalGlassBorder = Color(0x40FFFFFF)
val CristalGlassBorderSoft = Color(0x29FFFFFF)
val CristalEmerald = Color(0xFF00F28B)
val CristalEmeraldDeep = Color(0xFF00C972)
val CristalOnEmerald = Color(0xFF052417)
val CristalCyan = Color(0xFF16D6DF)
val CristalTextPrimary = Color(0xFFF4F8FB)
val CristalTextSecondary = Color(0xFFB7C5D3)
val CristalTextMuted = Color(0xFF8396A8)

val isCristalTheme: Boolean
    get() = ThemeManager.selectedVisualTheme == AppVisualTheme.CRISTAL

// Colores de acento adaptativos
val AzulElectrico: Color
    get() = if (isCristalTheme) {
        if (ThemeManager.isDarkTheme) Color(0xFF00D98B) else Color(0xFF009E6D)
    } else {
        if (ThemeManager.isDarkTheme) Color(0xFF2563EB) else Color(0xFF0062D6)
    }

val CianTech: Color
    get() = if (isCristalTheme) {
        if (ThemeManager.isDarkTheme) CristalCyan else Color(0xFF0891B2)
    } else {
        if (ThemeManager.isDarkTheme) Color(0xFF60A5FA) else Color(0xFF0082B3)
    }

// Gradiente Oficial de Marca
val KynectiaBrandGradient: Brush
    get() = Brush.linearGradient(colors = listOf(CianTech, AzulElectrico))

val KynectiaHorizontalGradient: Brush
    get() = Brush.horizontalGradient(colors = listOf(CianTech, AzulElectrico))

// Superficies adaptativas
val DarkBackground: Color
    get() = if (isCristalTheme) {
        if (ThemeManager.isDarkTheme) CristalBgDeep else Color(0xFFEEF4F7)
    } else {
        if (ThemeManager.isDarkTheme) NegroProfundo else Blanco
    }

val DarkSurface: Color
    get() = if (isCristalTheme) {
        if (ThemeManager.isDarkTheme) Color(0xFF141E28) else Color(0xFFF7FAFC)
    } else {
        if (ThemeManager.isDarkTheme) Color(0xFF102347) else Color(0xFFF4F7FB)
    }

val DarkSurfaceVariant: Color
    get() = if (isCristalTheme) {
        if (ThemeManager.isDarkTheme) Color(0xFF1D2A37) else Color(0xFFE3EDF2)
    } else {
        if (ThemeManager.isDarkTheme) Color(0xFF17305E) else Color(0xFFE7EFF8)
    }

val DarkBorder: Color
    get() = if (isCristalTheme) {
        if (ThemeManager.isDarkTheme) Color(0xFF2D3E4F) else Color(0xFFC3D5E0)
    } else {
        if (ThemeManager.isDarkTheme) Color(0xFF1E3A6E) else Color(0xFFCBD9E8)
    }

val DarkBorderActive: Color
    get() = CianTech.copy(alpha = if (ThemeManager.isDarkTheme) 0.72f else 0.65f)

// Superficies de acento suave (tarjetas destacadas, calendario activo)
val HighlightCardBg: Color
    get() = if (isCristalTheme) {
        if (ThemeManager.isDarkTheme) Color(0xFF122730) else Color(0xFFD9F7F0)
    } else {
        if (ThemeManager.isDarkTheme) Color(0xFF0D2042) else Color(0xFFEBF5FF)
    }

val CalendarActiveDayBg: Color
    get() = if (isCristalTheme) {
        if (ThemeManager.isDarkTheme) Color(0xFF12363B) else Color(0xFFD2F5EE)
    } else {
        if (ThemeManager.isDarkTheme) Color(0xFF163366) else Color(0xFFDCF2FD)
    }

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
