package com.kynectia.app.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object ThemeManager {
    private const val PREFS_NAME = "kynectia_mobile_theme_prefs"
    private const val KEY_IS_DARK = "is_dark_theme"

    @Volatile
    private var prefs: SharedPreferences? = null

    var isDarkTheme by mutableStateOf(true)
        private set

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = p
                    isDarkTheme = p.getBoolean(KEY_IS_DARK, true)
                }
            }
        }
    }

    fun setDarkTheme(context: Context, dark: Boolean) {
        init(context)
        isDarkTheme = dark
        prefs?.edit()?.putBoolean(KEY_IS_DARK, dark)?.apply()
    }

    fun toggleTheme(context: Context): Boolean {
        val next = !isDarkTheme
        setDarkTheme(context, next)
        return next
    }

    fun getThemeKey(): String = if (isDarkTheme) "dark" else "light"
}
