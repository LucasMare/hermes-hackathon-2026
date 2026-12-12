package com.cliperoo.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object CliperooColors {
    val DeskBackground = Color(0xFFF5F2E9)
    val DeskSurface = Color(0xFFFBF7EE)
    val DeskSurfaceElevated = Color(0xFFFFFDF7)
    val DeskBorder = Color(0xFFE2D7C3)

    val ForestInk = Color(0xFF262925)
    val MutedInk = Color(0xFF545951)
    val SubtleInk = Color(0xFF60665D)

    val SagePrimary = Color(0xFF4F654B)
    val SageSoft = Color(0xFFDCE8D8)
    val SageDeep = Color(0xFF2C4D3E)

    val Terracotta = Color(0xFF914D40)
    val TerracottaWash = Color(0xFFF5E6DB)

    val PaperCream = Color(0xFFFFFDF7)
    val PaperCreamEdge = Color(0xFFE7DEC9)
    val PaperSage = Color(0xFFE2EDE0)
    val PaperSageEdge = Color(0xFFC4D6C0)
    val PaperRose = Color(0xFFF5DFD9)
    val PaperRoseEdge = Color(0xFFDFBFB7)

    val CreaseShadow = Color(0xFF7B6C54)
    val CreasePatina = Color(0xFFD2C7B4)
    val VignetteTint = Color(0xFF423931)

    val MoodHappyGlow = Color(0xFFF8E5B3)
    val MoodRestlessGlow = Color(0xFFE3DFEC)
    val MoodFrustratedGlow = Color(0xFFF0D5C8)
    val MoodExhaustedGlow = Color(0xFFD8D5CF)
}

private val CliperooColorScheme = lightColorScheme(
    primary = CliperooColors.SagePrimary,
    onPrimary = Color(0xFFFFFDF8),
    primaryContainer = CliperooColors.SageSoft,
    onPrimaryContainer = CliperooColors.ForestInk,
    secondary = CliperooColors.Terracotta,
    onSecondary = Color(0xFFFFFDF8),
    secondaryContainer = CliperooColors.TerracottaWash,
    onSecondaryContainer = CliperooColors.ForestInk,
    background = CliperooColors.DeskBackground,
    onBackground = CliperooColors.ForestInk,
    surface = CliperooColors.DeskSurface,
    onSurface = CliperooColors.ForestInk,
    surfaceVariant = Color(0xFFEDE4D3),
    onSurfaceVariant = CliperooColors.MutedInk,
    outline = CliperooColors.DeskBorder,
    outlineVariant = Color(0xFFEAE1CF)
)

private val CliperooTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp
    )
)

val HandwrittenNoteStyle = TextStyle(
    fontFamily = FontFamily.Serif,
    fontStyle = FontStyle.Italic,
    fontWeight = FontWeight.Normal,
    fontSize = 15.sp,
    lineHeight = 22.sp
)

private val CliperooShapes = Shapes(
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp)
)

@Composable
fun CliperooTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CliperooColorScheme,
        typography = CliperooTypography,
        shapes = CliperooShapes,
        content = content
    )
}

fun paperStyleLabel(style: String): String = when (style) {
    "sage" -> "Pressed Sage"
    "rose" -> "Dusty Rose"
    "notebook" -> "Notebook"
    "grid" -> "Grid"
    "dotted" -> "Dotted"
    "vintage" -> "Vintage"
    "blueprint" -> "Blueprint"
    else -> "Classic"
}

fun stickerLabel(id: String): String = when (id) {
    "photo" -> "Photo"
    "moon" -> "Crescent Moon"
    "star" -> "Lucky Star"
    "coffee" -> "Warm Cup"
    "cat" -> "Desk Cat"
    "music" -> "Melody"
    "flower" -> "Sunflower"
    "heart" -> "Sage Heart"
    "book" -> "Field Notes"
    else -> id.replaceFirstChar { it.uppercase() }
}

fun stickerShortName(id: String): String = when (id) {
    "moon" -> "Moon"
    "star" -> "Star"
    "coffee" -> "Coffee"
    "cat" -> "Cat"
    "music" -> "Music"
    "flower" -> "Flower"
    "heart" -> "Heart"
    "book" -> "Book"
    else -> id.replaceFirstChar { it.uppercase() }
}
