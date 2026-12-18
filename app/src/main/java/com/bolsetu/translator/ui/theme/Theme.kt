package com.bolsetu.translator.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.bolsetu.translator.domain.model.AppThemeMode

private val TealPrimaryLight = Color(0xFF0F5C6E)
private val TealOnPrimaryLight = Color(0xFFFFFFFF)
private val TealContainerLight = Color(0xFFCDE9F0)
private val TealOnContainerLight = Color(0xFF062E38)

private val SlateSecondaryLight = Color(0xFF4A6268)
private val SlateContainerLight = Color(0xFFD6E5E8)
private val AmberTertiaryLight = Color(0xFF9A5B13)
private val AmberContainerLight = Color(0xFFFFE5C7)

private val LightBackground = Color(0xFFF6F9FA)
private val LightSurface = Color(0xFFFFFFFF)
private val LightSurfaceVariant = Color(0xFFE7EFF1)
private val LightOutline = Color(0xFFBCC8CB)

private val TealPrimaryDark = Color(0xFF6BC7DC)
private val TealOnPrimaryDark = Color(0xFF003542)
private val TealContainerDark = Color(0xFF0D4A58)
private val TealOnContainerDark = Color(0xFFCDE9F0)

private val SlateSecondaryDark = Color(0xFFB3CBD0)
private val SlateContainerDark = Color(0xFF334A4F)
private val AmberTertiaryDark = Color(0xFFF6B76B)
private val AmberContainerDark = Color(0xFF5D3604)

private val DarkBackground = Color(0xFF0D1416)
private val DarkSurface = Color(0xFF141D20)
private val DarkSurfaceVariant = Color(0xFF1F2B2F)
private val DarkOutline = Color(0xFF3B4B50)

private val LightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = TealOnPrimaryLight,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = TealOnContainerLight,
    secondary = SlateSecondaryLight,
    secondaryContainer = SlateContainerLight,
    tertiary = AmberTertiaryLight,
    tertiaryContainer = AmberContainerLight,
    background = LightBackground,
    surface = LightSurface,
    surfaceVariant = LightSurfaceVariant,
    outline = LightOutline,
    outlineVariant = Color(0xFFDDE6E8)
)

private val DarkColorScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = TealOnPrimaryDark,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = TealOnContainerDark,
    secondary = SlateSecondaryDark,
    secondaryContainer = SlateContainerDark,
    tertiary = AmberTertiaryDark,
    tertiaryContainer = AmberContainerDark,
    background = DarkBackground,
    surface = DarkSurface,
    surfaceVariant = DarkSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = Color(0xFF283539)
)

private val BolSetuTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun BolSetuTheme(
    themeMode: AppThemeMode,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (useDark) DarkColorScheme else LightColorScheme,
        typography = BolSetuTypography,
        content = content
    )
}
