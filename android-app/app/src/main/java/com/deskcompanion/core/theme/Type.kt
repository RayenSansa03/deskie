package com.deskcompanion.core.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.deskcompanion.R

/** Atkinson Hyperlegible Next (OFL, see android-app/licenses): drawn to stay readable at a distance. */
@OptIn(ExperimentalTextApi::class)
private fun atkinson(weight: FontWeight) = Font(
    R.font.atkinson_hyperlegible_next,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val Atkinson = FontFamily(atkinson(FontWeight.Normal), atkinson(FontWeight.Bold))

/** Four sizes only, large enough to read from about 60 cm. */
private val Display = TextStyle(fontFamily = Atkinson, fontSize = 64.sp, lineHeight = 72.sp, fontWeight = FontWeight.Bold)
private val Title = TextStyle(fontFamily = Atkinson, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
private val Body = TextStyle(fontFamily = Atkinson, fontSize = 20.sp, lineHeight = 24.sp)
private val Label = TextStyle(fontFamily = Atkinson, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)

/** Every Material style maps onto one of the four, so components cannot introduce a fifth. */
val DeskTypography = Typography(
    displayLarge = Display, displayMedium = Display, displaySmall = Display,
    headlineLarge = Title, headlineMedium = Title, headlineSmall = Title,
    titleLarge = Title, titleMedium = Body, titleSmall = Label,
    bodyLarge = Body, bodyMedium = Label.copy(fontWeight = FontWeight.Normal), bodySmall = Label.copy(fontWeight = FontWeight.Normal),
    labelLarge = Label, labelMedium = Label, labelSmall = Label,
)
