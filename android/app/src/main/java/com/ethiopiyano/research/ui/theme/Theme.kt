package com.ethiopiyano.research.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ethiopiyano.research.data.local.ThemeMode

val NavyPrimary = Color(0xFF132238)
val NavyLight = Color(0xFF1E3454)
val GoldAccent = Color(0xFFC9A24B)
val GoldSoft = Color(0xFFE7D3A1)
val WarmOffWhite = Color(0xFFFAF8F5)
val WarmSurface = Color(0xFFFFFFFF)
val WarmSurfaceVariant = Color(0xFFF0EDE7)
val NeutralText = Color(0xFF1A1F26)
val SecondaryGrey = Color(0xFF666F7B)

val CharcoalBg = Color(0xFF11161F)
val CharcoalSurface = Color(0xFF18202C)
val CharcoalSurfaceVariant = Color(0xFF222C3B)
val DarkText = Color(0xFFECEFF4)
val DarkSecondaryGrey = Color(0xFF9AA4B2)

private val LightColors = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE4F0),
    onPrimaryContainer = NavyPrimary,
    secondary = NavyLight,
    onSecondary = Color.White,
    tertiary = GoldAccent,
    onTertiary = Color(0xFF241A04),
    tertiaryContainer = Color(0xFFF5EBD2),
    onTertiaryContainer = Color(0xFF3E2E08),
    background = WarmOffWhite,
    onBackground = NeutralText,
    surface = WarmSurface,
    onSurface = NeutralText,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = SecondaryGrey,
    outline = Color(0xFFD6D1C7)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF93B4E2),
    onPrimary = Color(0xFF0A1628),
    primaryContainer = NavyLight,
    onPrimaryContainer = Color(0xFFDCE7F7),
    secondary = Color(0xFFB4C6DF),
    onSecondary = Color(0xFF132238),
    tertiary = GoldAccent,
    onTertiary = Color(0xFF241A04),
    tertiaryContainer = Color(0xFF473712),
    onTertiaryContainer = GoldSoft,
    background = CharcoalBg,
    onBackground = DarkText,
    surface = CharcoalSurface,
    onSurface = DarkText,
    surfaceVariant = CharcoalSurfaceVariant,
    onSurfaceVariant = DarkSecondaryGrey,
    outline = Color(0xFF2F3B4D)
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun EthiopiyanoTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}

