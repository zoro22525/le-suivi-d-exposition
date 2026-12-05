package kr.expositions.suivi.ui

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
import kr.expositions.suivi.data.ThemePreference

private val LightColors = lightColorScheme(
    primary = Color(0xFF205A48),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1E9DB),
    onPrimaryContainer = Color(0xFF103B2F),
    inversePrimary = Color(0xFF9DDBC0),
    secondary = Color(0xFF506D58),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EDD8),
    onSecondaryContainer = Color(0xFF294B36),
    tertiary = Color(0xFF815313),
    tertiaryContainer = Color(0xFFFFE9C8),
    onTertiaryContainer = Color(0xFF5C3B0C),
    background = Color(0xFFF7F7F0),
    onBackground = Color(0xFF18211C),
    surface = Color(0xFFFCFCF7),
    onSurface = Color(0xFF18211C),
    inverseSurface = Color(0xFF163B2F),
    inverseOnSurface = Color(0xFFF0F8EC),
    surfaceVariant = Color(0xFFE8ECE2),
    onSurfaceVariant = Color(0xFF47564C),
    outline = Color(0xFF64746A),
    outlineVariant = Color(0xFFD5DED5),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DDBC0),
    onPrimary = Color(0xFF11372B),
    primaryContainer = Color(0xFF224D3D),
    onPrimaryContainer = Color(0xFFC9ECD8),
    inversePrimary = Color(0xFF205A48),
    secondary = Color(0xFFB7D0B4),
    onSecondary = Color(0xFF223922),
    secondaryContainer = Color(0xFF334638),
    onSecondaryContainer = Color(0xFFD5E8D2),
    tertiary = Color(0xFFF2C680),
    tertiaryContainer = Color(0xFF573D19),
    onTertiaryContainer = Color(0xFFFFEAD0),
    background = Color(0xFF121B17),
    onBackground = Color(0xFFE3ECE4),
    surface = Color(0xFF19241E),
    onSurface = Color(0xFFE3ECE4),
    inverseSurface = Color(0xFF234738),
    inverseOnSurface = Color(0xFFECF8EE),
    surfaceVariant = Color(0xFF29392F),
    onSurfaceVariant = Color(0xFFC0CCC3),
    outline = Color(0xFF8E9C90),
    outlineVariant = Color(0xFF3B4A40),
)

private val SuiviTypography = Typography(
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
)

internal val Wordmark = TextStyle(
    fontFamily = FontFamily.Serif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 21.sp,
    lineHeight = 29.sp,
    letterSpacing = (-0.45).sp,
)

@Composable
internal fun prefersDark(preference: ThemePreference): Boolean = when (preference) {
    ThemePreference.SYSTEM -> isSystemInDarkTheme()
    ThemePreference.LIGHT -> false
    ThemePreference.DARK -> true
}

@Composable
internal fun SuiviTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = SuiviTypography,
        content = content,
    )
}
