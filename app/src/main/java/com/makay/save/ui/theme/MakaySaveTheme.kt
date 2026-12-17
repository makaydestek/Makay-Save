package com.makay.save.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** MakaySave paleti: koyu amoled zemin + neonatal mavi/yeşil/turuncu vurgular (MakayCleaner ile uyumlu). */
val MakayPrimary = Color(0xFF3F8CFF)
val MakaySecondary = Color(0xFF2EB050)
val MakayTertiary = Color(0xFFFF9F0A)
val MakayError = Color(0xFFFF453A)
val MakayBackgroundLight = Color(0xFFF5F5F7)
val MakaySurfaceLight = Color(0xFFFFFFFF)
val MakayAmoled = Color(0xFF000000)
val MakayCardDark = Color(0xFF1C1C1E)
val MakayCardDarkElevated = Color(0xFF2C2C2E)
val MakayTextDim = Color(0xFF8E8E93)

private val LightColors = lightColorScheme(
    primary = MakayPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF0A2A66),
    secondary = MakaySecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC8F0D4),
    onSecondaryContainer = Color(0xFF0A3D1A),
    tertiary = MakayTertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE4C2),
    onTertiaryContainer = Color(0xFF5C3500),
    background = MakayBackgroundLight,
    onBackground = Color(0xFF111111),
    surface = MakaySurfaceLight,
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFE8E8ED),
    onSurfaceVariant = Color(0xFF3A3A3C),
    error = MakayError,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = MakayPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1A3A7A),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = MakaySecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1A4A2A),
    onSecondaryContainer = Color(0xFFC8F0D4),
    tertiary = MakayTertiary,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF5C3500),
    onTertiaryContainer = Color(0xFFFFE4C2),
    background = Color(0xFF0B1220),
    onBackground = Color.White,
    surface = MakayCardDark,
    onSurface = Color.White,
    surfaceVariant = MakayCardDarkElevated,
    onSurfaceVariant = Color(0xFFAEAEB2),
    error = MakayError,
    onError = Color.White
)

@Composable
fun MakaySaveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
