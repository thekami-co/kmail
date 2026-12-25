package com.kmail.thekami.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.luminance

enum class ThemeMode { System, Light, Dark }
enum class AccentPalette { BLUE, TEAL, INDIGO, DYNAMIC }

@Composable
fun KmailTheme(
    themeMode: ThemeMode = ThemeMode.System,
    amoled: Boolean = false,
    palette: AccentPalette = AccentPalette.BLUE,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val useDynamic = palette == AccentPalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val context = LocalContext.current

    val base = if (useDynamic) {
        if (dark) dynamicDarkColorScheme(context).withNeutralSurfaces() else dynamicLightColorScheme(context).withNeutralSurfaces()
    } else paletteColors(dark, if (palette == AccentPalette.DYNAMIC) AccentPalette.BLUE else palette)
    val colors = if (dark && amoled) base.toAmoled() else base

    CompositionLocalProvider(LocalReducedMotion provides systemReducedMotion()) {
        MaterialTheme(
            colorScheme = colors,
            typography = KmailTypography,
            shapes = KmailShapes,
            content = content,
        )
    }
}

private fun androidx.compose.material3.ColorScheme.withNeutralSurfaces() = copy(
    background = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF111214) else androidx.compose.ui.graphics.Color(0xFFFAFAFB),
    surface = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF111214) else androidx.compose.ui.graphics.Color(0xFFFAFAFB),
    surfaceContainerLowest = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF0C0D0F) else androidx.compose.ui.graphics.Color.White,
    surfaceContainerLow = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF18191C) else androidx.compose.ui.graphics.Color(0xFFF4F5F7),
    surfaceContainer = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF1C1D20) else androidx.compose.ui.graphics.Color(0xFFEEF0F2),
    surfaceContainerHigh = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF26272B) else androidx.compose.ui.graphics.Color(0xFFE8EAED),
    surfaceContainerHighest = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF313236) else androidx.compose.ui.graphics.Color(0xFFE2E4E7),
    onSurface = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFFE3E3E6) else androidx.compose.ui.graphics.Color(0xFF1A1C1E),
    onSurfaceVariant = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFFA9ACB3) else androidx.compose.ui.graphics.Color(0xFF5D6066),
    outline = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF44474D) else androidx.compose.ui.graphics.Color(0xFFC4C7CC),
    outlineVariant = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF2E3034) else androidx.compose.ui.graphics.Color(0xFFE1E3E6),
    tertiary = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFFE8A33D) else androidx.compose.ui.graphics.Color(0xFFB26B00),
    tertiaryContainer = if (background.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF653E00) else androidx.compose.ui.graphics.Color(0xFFFFDDB3),
)
