package com.mijian.keepass.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Neutral, low-contrast palette with a single blue accent, in the spirit of
 * 1Password's desktop client.
 */
object MijianColors {
    val Accent = Color(0xFF0572EC)
    val AccentSoft = Color(0xFFE8F1FE)
    val Background = Color(0xFFF4F6F9)
    val Surface = Color(0xFFFFFFFF)
    val Sidebar = Color(0xFFF0F2F6)
    val TextPrimary = Color(0xFF15181D)
    val TextSecondary = Color(0xFF6B7280)
    val Divider = Color(0xFFE4E7EC)
    val Danger = Color(0xFFD92D20)
    val IconTile = Color(0xFFEDF2F9)
}

object MijianDimens {
    val Card = 14.dp
    val Control = 10.dp
    val Row = 34.dp
}

private val MijianLightScheme = lightColorScheme(
    primary = MijianColors.Accent,
    onPrimary = Color.White,
    primaryContainer = MijianColors.AccentSoft,
    onPrimaryContainer = MijianColors.Accent,
    secondaryContainer = MijianColors.AccentSoft,
    onSecondaryContainer = MijianColors.Accent,
    background = MijianColors.Background,
    onBackground = MijianColors.TextPrimary,
    surface = MijianColors.Surface,
    onSurface = MijianColors.TextPrimary,
    surfaceVariant = MijianColors.Sidebar,
    onSurfaceVariant = MijianColors.TextSecondary,
    outline = MijianColors.Divider,
    outlineVariant = MijianColors.Divider,
    error = MijianColors.Danger
)

@Composable
fun MijianTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MijianLightScheme,
        content = content
    )
}
