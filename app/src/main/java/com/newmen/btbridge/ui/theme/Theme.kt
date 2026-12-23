package com.newmen.btbridge.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Dark gaming palette.
val Bg = Color(0xFF05070B)
val BgGlow = Color(0xFF081120)
val Surface1 = Color(0xFF0D1420)
val Surface2 = Color(0xFF131D2C)
val Surface3 = Color(0xFF1A2739)
val Outline1 = Color(0xFF1D2A3C)
val OutlineAccent = Color(0xFF2B405A)
val Mint = Color(0xFF3DF5B0)
val MintDark = Color(0xFF0B3B2C)
val Cyan = Color(0xFF46CBFF)
val Pink = Color(0xFFFF4D8D)
val Amber = Color(0xFFFFB547)
val Red = Color(0xFFFF5C6C)
val Violet = Color(0xFF9C7BFF)
val TextPrimary = Color(0xFFE9F0F9)
val TextSecondary = Color(0xFF94A6BC)
val TextMuted = Color(0xFF62748C)
val Ink = Color(0xFF03130D)

private val Scheme = darkColorScheme(
    primary = Mint,
    onPrimary = Ink,
    primaryContainer = MintDark,
    onPrimaryContainer = Mint,
    secondary = Cyan,
    onSecondary = Color(0xFF00202E),
    tertiary = Pink,
    onTertiary = Color(0xFF33000F),
    background = Bg,
    onBackground = TextPrimary,
    surface = Surface1,
    onSurface = TextPrimary,
    surfaceVariant = Surface2,
    onSurfaceVariant = TextSecondary,
    outline = Outline1,
    outlineVariant = OutlineAccent,
    error = Red,
    onError = Color(0xFF2A0004)
)

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black,
        fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 20.sp, lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 13.sp, lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 13.sp, letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 11.sp, letterSpacing = 1.2.sp
    )
)

@Composable
fun NewmenTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppTypography, content = content)
}
