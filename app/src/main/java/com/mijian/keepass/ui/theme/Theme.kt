package com.mijian.keepass.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val BrandBlue = Color(0xFF3D6BFF)
val BrandIndigo = Color(0xFF5A6CFF)
val BrandPurple = Color(0xFF7B5CFF)
val BrandMint = Color(0xFF00C2A8)
val BrandPink = Color(0xFFFF6B9A)
val BrandOrange = Color(0xFFFF9F43)

val BrandGradient = listOf(BrandIndigo, BrandPurple)
val BrandGradientBlue = listOf(Color(0xFF4E8CFF), Color(0xFF6A5CFF))
val MintGradient = listOf(Color(0xFF00D2B4), Color(0xFF00A8E8))
val WarmGradient = listOf(Color(0xFFFFB35C), Color(0xFFFF6B9A))

private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5ECFF),
    onPrimaryContainer = Color(0xFF0A2A73),
    secondary = BrandPurple,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE8FF),
    onSecondaryContainer = Color(0xFF2A1B66),
    tertiary = BrandMint,
    onTertiary = Color.White,
    background = Color(0xFFF5F7FC),
    onBackground = Color(0xFF131A2A),
    surface = Color.White,
    onSurface = Color(0xFF131A2A),
    surfaceVariant = Color(0xFFEEF1F8),
    onSurfaceVariant = Color(0xFF5D667C),
    outline = Color(0xFFE1E5F0),
    outlineVariant = Color(0xFFECEEF6),
    error = Color(0xFFE5484D)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8AA7FF),
    onPrimary = Color(0xFF0A1A45),
    primaryContainer = Color(0xFF1C2B55),
    onPrimaryContainer = Color(0xFFD9E3FF),
    secondary = Color(0xFFB9A6FF),
    onSecondary = Color(0xFF241452),
    secondaryContainer = Color(0xFF2C2450),
    onSecondaryContainer = Color(0xFFE6DEFF),
    tertiary = Color(0xFF4FE0C8),
    onTertiary = Color(0xFF003129),
    background = Color(0xFF0B0F1A),
    onBackground = Color(0xFFEDF0F8),
    surface = Color(0xFF141A29),
    onSurface = Color(0xFFEDF0F8),
    surfaceVariant = Color(0xFF1C2436),
    onSurfaceVariant = Color(0xFF9AA3B8),
    outline = Color(0xFF2A3448),
    outlineVariant = Color(0xFF212A3D),
    error = Color(0xFFFF7A7E)
)

private val MijianTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp)
)

@Composable
fun MijianTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = MijianTypography
    ) {
        // MaterialTheme 本身不会设置默认内容色，未显式指定颜色的文字/图标
        // 会退回 LocalContentColor 的默认黑色，导致夜间模式黑字不可读。
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            content = content
        )
    }
}

@Composable
fun backgroundBrush(): Brush {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (dark) {
        Brush.verticalGradient(
            listOf(
                Color(0xFF0D1220),
                Color(0xFF0B0F1A),
                Color(0xFF0B0F1A)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color(0xFFEDF2FF),
                Color(0xFFF5F7FC),
                Color(0xFFF7F8FC)
            )
        )
    }
}

private fun Color.luminance(): Float {
    return 0.299f * red + 0.587f * green + 0.114f * blue
}
