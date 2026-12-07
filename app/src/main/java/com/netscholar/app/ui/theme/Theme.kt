package com.netscholar.app.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val Navy = Color(0xFF0F1E4A)
    val Indigo = Color(0xFF1A2F6E)
    val RoyalBlue = Color(0xFF2563EB)
    val Gold = Color(0xFFD4AF37)
    val Amber = Color(0xFFF59E0B)
    val Ivory = Color(0xFFF8FAFC)
    val Night = Color(0xFF0B1120)
}

private val LightColors = lightColorScheme(
    primary = Palette.Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Palette.Navy,
    secondary = Palette.Gold,
    onSecondary = Palette.Navy,
    tertiary = Palette.RoyalBlue,
    background = Palette.Ivory,
    onBackground = Palette.Navy,
    surface = Color.White,
    onSurface = Palette.Navy,
    surfaceVariant = Color(0xFFE8ECF6),
    onSurfaceVariant = Color(0xFF3B4A75),
    outline = Color(0xFFC9D2EA)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6B9BFF),
    onPrimary = Palette.Night,
    primaryContainer = Palette.Indigo,
    onPrimaryContainer = Palette.Ivory,
    secondary = Palette.Gold,
    onSecondary = Palette.Navy,
    tertiary = Palette.RoyalBlue,
    background = Palette.Night,
    onBackground = Palette.Ivory,
    surface = Color(0xFF111A33),
    onSurface = Palette.Ivory,
    surfaceVariant = Color(0xFF1A2540),
    onSurfaceVariant = Color(0xFFB6C2E6),
    outline = Color(0xFF2B3A66)
)

enum class ThemeMode { System, Light, Dark }

object ThemePrefs {
    private const val FILE = "netscholar_prefs"
    private const val KEY = "theme"

    fun get(ctx: Context): ThemeMode =
        runCatching { ThemeMode.valueOf(ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "System")!!) }
            .getOrDefault(ThemeMode.System)

    fun set(ctx: Context, mode: ThemeMode) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
    }
}

@Composable
fun NetScholarTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
