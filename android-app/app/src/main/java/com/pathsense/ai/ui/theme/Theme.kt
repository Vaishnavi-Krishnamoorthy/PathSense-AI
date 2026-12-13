package com.pathsense.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object PathSenseColors {
    val CharcoalBg = Color(0xFF0B0F14)
    val CharcoalSurface = Color(0xFF141B23)
    val CharcoalCard = Color(0xFF1C2530)
    val PureBlackBg = Color(0xFF000000)
    val PureBlackCard = Color(0xFF0A0A0A)

    val AmberPrimary = Color(0xFFFFD54F)
    val YellowUltra = Color(0xFFFFEA00)
    val CyanAccent = Color(0xFF4DD0E1)
    val GreenSafe = Color(0xFF69F0AE)
    val DangerRed = Color(0xFFFF5252)
    val WarningOrange = Color(0xFFFFAB40)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFD0D7E2)
    val BorderMuted = Color(0xFF334155)
    val BorderUltra = Color(0xFFFFEA00)
}

private val StandardHighContrastScheme = darkColorScheme(
    primary = PathSenseColors.AmberPrimary,
    onPrimary = Color(0xFF0B0F14),
    secondary = PathSenseColors.CyanAccent,
    onSecondary = Color(0xFF0B0F14),
    tertiary = PathSenseColors.GreenSafe,
    background = PathSenseColors.CharcoalBg,
    onBackground = PathSenseColors.TextPrimary,
    surface = PathSenseColors.CharcoalSurface,
    onSurface = PathSenseColors.TextPrimary,
    surfaceVariant = PathSenseColors.CharcoalCard,
    onSurfaceVariant = PathSenseColors.TextSecondary,
    error = PathSenseColors.DangerRed,
    onError = Color(0xFF0B0F14),
    outline = PathSenseColors.BorderMuted
)

private val UltraHighContrastScheme = darkColorScheme(
    primary = PathSenseColors.YellowUltra,
    onPrimary = Color(0xFF000000),
    secondary = Color(0xFF00E5FF),
    onSecondary = Color(0xFF000000),
    tertiary = Color(0xFF00FF80),
    background = PathSenseColors.PureBlackBg,
    onBackground = PathSenseColors.YellowUltra,
    surface = PathSenseColors.PureBlackCard,
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF121212),
    onSurfaceVariant = Color(0xFFFFF59D),
    error = Color(0xFFFF3D00),
    onError = Color(0xFF000000),
    outline = PathSenseColors.BorderUltra
)

private fun buildTypography(largeTextBoost: Boolean): Typography {
    val scale = if (largeTextBoost) 1.18f else 1.0f
    return Typography(
        headlineMedium = TextStyle(
            fontSize = (26f * scale).sp,
            fontWeight = FontWeight.Bold,
            lineHeight = (32f * scale).sp
        ),
        titleLarge = TextStyle(
            fontSize = (22f * scale).sp,
            fontWeight = FontWeight.Bold,
            lineHeight = (28f * scale).sp
        ),
        titleMedium = TextStyle(
            fontSize = (18f * scale).sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = (24f * scale).sp
        ),
        bodyLarge = TextStyle(
            fontSize = (17f * scale).sp,
            fontWeight = FontWeight.Normal,
            lineHeight = (24f * scale).sp
        ),
        bodyMedium = TextStyle(
            fontSize = (15f * scale).sp,
            fontWeight = FontWeight.Normal,
            lineHeight = (21f * scale).sp
        ),
        labelLarge = TextStyle(
            fontSize = (16f * scale).sp,
            fontWeight = FontWeight.Bold,
            lineHeight = (20f * scale).sp
        )
    )
}

@Composable
fun PathSenseTheme(
    ultraHighContrast: Boolean,
    largeTextBoost: Boolean,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (ultraHighContrast) UltraHighContrastScheme else StandardHighContrastScheme,
        typography = buildTypography(largeTextBoost),
        content = content
    )
}
