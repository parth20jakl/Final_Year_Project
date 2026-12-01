package com.sitelog.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.sitelog.app.R

/** Colour tokens from the owner's Figma design. */
object Palette {
    val Canvas = Color(0xFFF6F4EF)
    val Primary = Color(0xFF2F6B5A)
    val PrimarySoft = Color(0xFFDCEBE4)
    val Text = Color(0xFF1F2933)
    val Muted = Color(0xFF66717B)
    val Card = Color(0xFFFFFFFF)
    val Border = Color(0xFFD4D0C8)
    val Neutral = Color(0xFFE9E5DF)
    val Success = Color(0xFF2E7D32)
    val Amber = Color(0xFFA65F00)
    val AmberSoft = Color(0xFFFFF0D8)
    val Error = Color(0xFFB3261E)
    val ErrorSoft = Color(0xFFFBE8E7)
}

@OptIn(ExperimentalTextApi::class)
private fun roboto(weight: Int) = Font(
    R.font.roboto,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Roboto is bundled so that phones with a custom system font still show the design's typeface. */
val Roboto = FontFamily(roboto(400), roboto(500), roboto(700))

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Roboto,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
)

private val AppTypography = Typography(
    displaySmall = style(30, 38, FontWeight.Bold),
    headlineSmall = style(24, 32, FontWeight.Medium),
    titleLarge = style(22, 28, FontWeight.Medium),
    titleMedium = style(20, 28, FontWeight.Medium),
    titleSmall = style(16, 24, FontWeight.Medium),
    bodyLarge = style(16, 24),
    bodyMedium = style(14, 20),
    bodySmall = style(12, 18),
    labelLarge = style(16, 24, FontWeight.Medium),
    labelMedium = style(14, 20, FontWeight.Medium),
    labelSmall = style(12, 16, FontWeight.Medium),
)

private val AppColors = lightColorScheme(
    primary = Palette.Primary,
    onPrimary = Palette.Card,
    primaryContainer = Palette.PrimarySoft,
    onPrimaryContainer = Palette.Primary,
    secondary = Palette.Primary,
    secondaryContainer = Palette.PrimarySoft,
    onSecondaryContainer = Palette.Primary,
    background = Palette.Canvas,
    onBackground = Palette.Text,
    surface = Palette.Card,
    onSurface = Palette.Text,
    surfaceVariant = Palette.Neutral,
    onSurfaceVariant = Palette.Muted,
    surfaceContainer = Palette.Card,
    surfaceContainerHigh = Palette.Card,
    outline = Palette.Border,
    outlineVariant = Palette.Border,
    error = Palette.Error,
    errorContainer = Palette.ErrorSoft,
    onErrorContainer = Palette.Error,
)

@Composable
fun SiteLogTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColors, typography = AppTypography, content = content)
}
