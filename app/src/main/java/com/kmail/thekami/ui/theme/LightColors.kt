package com.kmail.thekami.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal val KmailLightColors = paletteColors(dark = false, palette = AccentPalette.BLUE)

internal fun paletteColors(dark: Boolean, palette: AccentPalette): ColorScheme {
    if (palette == AccentPalette.DYNAMIC) return if (dark) KmailDarkColors else KmailNeutralLight
    val tones = when (palette) {
        AccentPalette.BLUE -> if (!dark) listOf(0xFF1F6FEB, 0xFFFFFFFF, 0xFFD8E6FC, 0xFF0B4A9E, 0xFF536987, 0xFFDCE5F1) else listOf(0xFFA8C7FA, 0xFF062E6F, 0xFF0B4A9E, 0xFFD8E6FC, 0xFFB7C7DF, 0xFF34465F)
        AccentPalette.TEAL -> if (!dark) listOf(0xFF00696B, 0xFFFFFFFF, 0xFFD6EEEC, 0xFF004F4B, 0xFF536967, 0xFFDCE8E6) else listOf(0xFF6FD3CF, 0xFF003735, 0xFF004F4B, 0xFFD6EEEC, 0xFFB4CECB, 0xFF344B49)
        AccentPalette.INDIGO -> if (!dark) listOf(0xFF4F46C8, 0xFFFFFFFF, 0xFFE2E0FF, 0xFF2F2A8C, 0xFF62618A, 0xFFE3E2F3) else listOf(0xFFC3C0FF, 0xFF1E1A6B, 0xFF2F2A8C, 0xFFE2E0FF, 0xFFC5C3E1, 0xFF41405F)
        AccentPalette.DYNAMIC -> error("Handled above")
    }
    val p = tones[0]
    val op = tones[1]
    val pc = tones[2]
    val opc = tones[3]
    val secondary = tones[4]
    val secondaryContainer = tones[5]
    val c: (Long) -> Color = { Color(it) }
    return if (!dark) lightColorScheme(
        primary=c(p), onPrimary=c(op), primaryContainer=c(pc), onPrimaryContainer=c(opc), secondary=c(secondary), onSecondary=Color.White,
        secondaryContainer=c(secondaryContainer), onSecondaryContainer=c(opc), tertiary=Color(0xFFB26B00), onTertiary=Color.White,
        tertiaryContainer=Color(0xFFFFDDB3), onTertiaryContainer=Color(0xFF382000), background=Color(0xFFFAFAFB), onBackground=Color(0xFF1A1C1E),
        surface=Color(0xFFFAFAFB), onSurface=Color(0xFF1A1C1E), surfaceVariant=Color(0xFFE1E3E6), onSurfaceVariant=Color(0xFF5D6066),
        outline=Color(0xFFC4C7CC), outlineVariant=Color(0xFFE1E3E6), error=Color(0xFFBA1A1A), onError=Color.White,
        errorContainer=Color(0xFFFFDAD6), onErrorContainer=Color(0xFF410002), inverseSurface=Color(0xFF2F3033), inverseOnSurface=Color(0xFFF1F0F4), inversePrimary=c(p),
        surfaceContainerLowest=Color.White, surfaceContainerLow=Color(0xFFF4F5F7), surfaceContainer=Color(0xFFEEF0F2), surfaceContainerHigh=Color(0xFFE8EAED), surfaceContainerHighest=Color(0xFFE2E4E7),
    ) else androidx.compose.material3.darkColorScheme(
        primary=c(p), onPrimary=c(op), primaryContainer=c(pc), onPrimaryContainer=c(opc), secondary=c(secondary), onSecondary=Color(0xFF17202A),
        secondaryContainer=c(secondaryContainer), onSecondaryContainer=c(opc), tertiary=Color(0xFFE8A33D), onTertiary=Color(0xFF402600),
        tertiaryContainer=Color(0xFF653E00), onTertiaryContainer=Color(0xFFFFDDB3), background=Color(0xFF111214), onBackground=Color(0xFFE3E3E6),
        surface=Color(0xFF111214), onSurface=Color(0xFFE3E3E6), surfaceVariant=Color(0xFF2E3034), onSurfaceVariant=Color(0xFFA9ACB3),
        outline=Color(0xFF44474D), outlineVariant=Color(0xFF2E3034), error=Color(0xFFFFB4AB), onError=Color(0xFF690005),
        errorContainer=Color(0xFF93000A), onErrorContainer=Color(0xFFFFDAD6), inverseSurface=Color(0xFFE3E3E6), inverseOnSurface=Color(0xFF2E3034), inversePrimary=c(p),
        surfaceContainerLowest=Color(0xFF0C0D0F), surfaceContainerLow=Color(0xFF18191C), surfaceContainer=Color(0xFF1C1D20), surfaceContainerHigh=Color(0xFF26272B), surfaceContainerHighest=Color(0xFF313236),
    )
}

private val KmailNeutralLight = paletteColors(dark = false, palette = AccentPalette.BLUE)
