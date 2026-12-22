package com.ujwal.colai.core.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalContrastLevel = staticCompositionLocalOf { "relaxed" }

@Composable
fun ColAITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    lightStatusBarIcons: Boolean = !darkTheme,
    contrastLevel: String = "relaxed",
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val isHighContrast = contrastLevel == "high"

    val baseColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> ColAIDarkColorScheme
        else -> ColAILightColorScheme
    }

    val colorScheme = if (isHighContrast) {
        if (darkTheme) {
            baseColorScheme.copy(
                background = Color(0xFF000000), // Pure OLED black
                surface = Color(0xFF0E1014),
                surfaceVariant = Color(0xFF16171D),
                outline = Color(0x66FFFFFF),
                outlineVariant = Color(0x38FFFFFF),
                onBackground = Color.White,
                onSurface = Color.White,
                onSurfaceVariant = Color(0xFFC7C7CC)
            )
        } else {
            baseColorScheme.copy(
                background = Color(0xFFFFFFFF), // Crisp pure white
                surface = Color(0xFFF8F6F0),
                surfaceVariant = Color(0xFFEBE7DD),
                outline = Color(0x4D000000),
                outlineVariant = Color(0x2A000000),
                onBackground = Color.Black,
                onSurface = Color.Black,
                onSurfaceVariant = Color(0xFF3A3A3C)
            )
        }
    } else {
        baseColorScheme
    }

    val baseGlass = if (darkTheme) DarkGlassColors else LightGlassColors
    val glassColors = if (isHighContrast) {
        if (darkTheme) {
            baseGlass.copy(
                surface = Color(0xFF0E1014),
                surfaceElevated = Color(0xFF16171D),
                borderStart = Color(0x66FFFFFF),
                borderEnd = Color(0x33FFFFFF),
                highlight = Color(0x40FFFFFF)
            )
        } else {
            baseGlass.copy(
                surface = Color(0xFFFFFFFF),
                surfaceElevated = Color(0xFFF8F6F0),
                borderStart = Color(0x45000000),
                borderEnd = Color(0x26000000),
                highlight = Color(0x60FFFFFF)
            )
        }
    } else {
        baseGlass
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                insetsController.isAppearanceLightStatusBars = lightStatusBarIcons
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalGlassColors provides glassColors,
        LocalContrastLevel provides contrastLevel
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = ColAIShapes,
            typography = ColAITypography,
            content = content
        )
    }
}

object ColAITheme {
    val glassColors: GlassColors
        @Composable
        @ReadOnlyComposable
        get() = LocalGlassColors.current

    val contrastLevel: String
        @Composable
        @ReadOnlyComposable
        get() = LocalContrastLevel.current

    val isHighContrast: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalContrastLevel.current == "high"

    val colorScheme: ColorScheme
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.colorScheme

    val typography: Typography
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography

    val shapes: Shapes
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.shapes

    @Composable
    @ReadOnlyComposable
    fun screenBackground(isDark: Boolean): Color {
        return if (isDark) {
            if (isHighContrast) Color.Black else Color(0xFF111215)
        } else {
            if (isHighContrast) Color.White else Color(0xFFF4F1EA)
        }
    }

    @Composable
    @ReadOnlyComposable
    fun cardSurface(isDark: Boolean): Color {
        return if (isDark) {
            if (isHighContrast) Color(0xFF0E1014) else Color(0xFF16171B)
        } else {
            if (isHighContrast) Color(0xFFF8F6F0) else Color.White
        }
    }

    @Composable
    @ReadOnlyComposable
    fun cardBorderColor(isDark: Boolean): Color {
        return if (isDark) {
            if (isHighContrast) Color(0x6EFFFFFF) else Color(0x1CFFFFFF)
        } else {
            if (isHighContrast) Color(0x45000000) else Color(0x14000000)
        }
    }

    @Composable
    @ReadOnlyComposable
    fun secondaryTextColor(isDark: Boolean): Color {
        return if (isHighContrast) {
            if (isDark) Color(0xFFC7C7CC) else Color(0xFF3A3A3C)
        } else {
            if (isDark) Color(0xFF9899A2) else Color(0xFF6E6D68)
        }
    }

    @Composable
    @ReadOnlyComposable
    fun dividerColor(isDark: Boolean): Color {
        return if (isDark) {
            if (isHighContrast) Color(0x38FFFFFF) else Color(0x14FFFFFF)
        } else {
            if (isHighContrast) Color(0x2A000000) else Color(0x12000000)
        }
    }
}
