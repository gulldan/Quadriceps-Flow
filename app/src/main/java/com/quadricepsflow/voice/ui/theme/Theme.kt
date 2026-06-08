package com.quadricepsflow.voice.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Violet is an accent only (bubble, actions). Backgrounds stay clean, no surfaces behind.
val FlowViolet = Color(0xFF6D5EF6)
val FlowVioletLight = Color(0xFF8B7FFF)
val FlowVioletDeep = Color(0xFF5240E8)
val FlowAmber = Color(0xFFFFB94E)
val FlowGreen = Color(0xFF34C77B)

// Neutral bubble (floats over any app): a light-gray translucent surface + a dark
// icon — visible everywhere without being distracting.
val BubbleSurface = Color(0xF2F4F4F7)
val BubbleOnSurface = Color(0xFF36363C)

private val LightColors = lightColorScheme(
    primary = FlowViolet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEAE6FF),
    onPrimaryContainer = Color(0xFF241A6E),
    secondaryContainer = Color(0xFFF1EEF9),
    onSecondaryContainer = Color(0xFF3A3651),
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1922),
    surfaceVariant = Color(0xFFF4F2FA),
    onSurfaceVariant = Color(0xFF787486),
    surfaceContainerHigh = Color(0xFFF6F4FB),
    surfaceContainerHighest = Color(0xFFF0EDF8),
    outlineVariant = Color(0xFFE8E5F0),
)

private val DarkColors = darkColorScheme(
    primary = FlowVioletLight,
    onPrimary = Color(0xFF22118F),
    primaryContainer = Color(0xFF39296B),
    onPrimaryContainer = Color(0xFFE6E1FF),
    secondaryContainer = Color(0xFF211F2B),
    onSecondaryContainer = Color(0xFFCBC7DA),
    background = Color(0xFF0F0E13),
    surface = Color(0xFF0F0E13),
    onSurface = Color(0xFFEAE7F2),
    surfaceVariant = Color(0xFF1B1922),
    onSurfaceVariant = Color(0xFF8E8A9C),
    surfaceContainerHigh = Color(0xFF1A1821),
    surfaceContainerHighest = Color(0xFF211F2A),
    outlineVariant = Color(0xFF2A2733),
)

// Restrained typography: large light headlines, calm labels.
private val FlowTypography = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 30.sp,
            letterSpacing = (-0.5).sp,
        ),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Medium),
        bodyLarge = bodyLarge.copy(lineHeight = 26.sp),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.Medium),
        labelMedium = labelMedium.copy(letterSpacing = 0.2.sp),
    )
}

@Composable
fun QuadricepsFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = FlowTypography,
        content = content,
    )
}
