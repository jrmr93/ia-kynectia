package com.kynectia.tv.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ============================================================
// PALETA ADAPTATIVA KYNECTIA TV (CLÁSICO + CRISTAL)
// ============================================================
val NegroProfundo = Color(0xFF08142C)  // Azul Marino Real Profundo #08142C
val Blanco = Color(0xFFFFFFFF)         // #FFFFFF

// Tokens dedicados del Tema Cristal (vidrio esmerilado oscuro sobre video de fondo)
val CristalBgDeep = Color(0xFF090F15)
val CristalGlassSurface = Color(0xB8141D26)        // Vidrio oscuro translúcido principal
val CristalGlassSurfaceStrong = Color(0xCC101821)  // Consola inferior / cabecera
val CristalGlassTile = Color(0x991E2A36)           // Tarjetas internas (REPS / CARGA / DESCANSO)
val CristalGlassPill = Color(0xA6192430)           // Botones y píldoras flotantes
val CristalGlassBorder = Color(0x40FFFFFF)         // Borde cristalino sutil
val CristalGlassBorderSoft = Color(0x29FFFFFF)     // Borde interno suave
val CristalEmerald = Color(0xFF00F28B)             // Verde esmeralda neón (CTA Registrar / Serie Activa)
val CristalEmeraldDeep = Color(0xFF00C972)         // Esmeralda profundo para gradiente
val CristalOnEmerald = Color(0xFF052417)           // Texto oscuro de alto contraste sobre esmeralda
val CristalCyan = Color(0xFF16D6DF)                // Cian cristalino (Logo K, anillo, estado activo)
val CristalTextPrimary = Color(0xFFF4F8FB)
val CristalTextSecondary = Color(0xFFB7C5D3)
val CristalTextMuted = Color(0xFF8396A8)

val isCristalTheme: Boolean
    get() = TvThemeManager.selectedVisualTheme == TvVisualTheme.CRISTAL

// Colores de acento adaptativos
val AzulElectrico: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF00D98B) else Color(0xFF009E6D)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF2563EB) else Color(0xFF0062D6)
    }

val CianTech: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) CristalCyan else Color(0xFF0891B2)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF60A5FA) else Color(0xFF0082B3)
    }

// Gradiente Oficial de Marca
val KynectiaBrandGradient: Brush
    get() = Brush.linearGradient(colors = listOf(CianTech, AzulElectrico))

val KynectiaHorizontalGradient: Brush
    get() = Brush.horizontalGradient(colors = listOf(CianTech, AzulElectrico))

// Superficies adaptativas
val DarkBackground: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) CristalBgDeep else Color(0xFFEEF4F7)
    } else {
        if (TvThemeManager.isDarkTheme) NegroProfundo else Blanco
    }

val DarkSurface: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF141E28) else Color(0xFFF7FAFC)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF102347) else Color(0xFFF4F7FB)
    }

val DarkSurfaceVariant: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF1D2A37) else Color(0xFFE3EDF2)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF17305E) else Color(0xFFE7EFF8)
    }

val DarkBorder: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF2D3E4F) else Color(0xFFC3D5E0)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF1E3A6E) else Color(0xFFCBD9E8)
    }

val DarkBorderActive: Color
    get() = CianTech.copy(alpha = if (TvThemeManager.isDarkTheme) 0.72f else 0.7f)

// Tokens auxiliares para tarjetas, tiras y celdas del calendario
val TopOrientationStripBg: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF070C11) else Color(0xFFE3ECF2)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF060F22) else Color(0xFFEEF3F9)
    }

val IconBadgeBg: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF172734) else Color(0xFFD8F5F3)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF142B54) else Color(0xFFE0F2FE)
    }

val SubtleTileBg: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF1A2734) else Color(0xFFE6F0F5)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF132952) else Color(0xFFEBF2FA)
    }

val CalendarCellBg: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF101922) else Blanco
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF0D1D3B) else Blanco
    }

val CalendarActiveDayBg: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF12363B) else Color(0xFFD2F5EE)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF163366) else Color(0xFFDCF2FD)
    }

val RestCardBg: Color
    get() = if (isCristalTheme) {
        if (TvThemeManager.isDarkTheme) Color(0xFF0F262C) else Color(0xFFD9F7F0)
    } else {
        if (TvThemeManager.isDarkTheme) Color(0xFF0B2248) else Color(0xFFE0F2FE)
    }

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
