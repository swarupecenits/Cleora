package com.swarupchanda.cleora.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.swarupchanda.cleora.R

/**
 * Manrope as static instances of the variable font. The wght axis of a variable resource font isn't applied
 * reliably at runtime (text fell back to the ExtraLight default), so each weight ships as its own file.
 */
val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = Manrope,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.em,
)

val CleoraTypography = Typography(
    displayLarge = style(52, 58, FontWeight.ExtraBold, -0.03),
    displayMedium = style(44, 50, FontWeight.ExtraBold, -0.03),
    displaySmall = style(36, 42, FontWeight.Bold, -0.025),
    headlineLarge = style(32, 38, FontWeight.Bold, -0.02),
    headlineMedium = style(28, 34, FontWeight.Bold, -0.015),
    headlineSmall = style(24, 30, FontWeight.Bold, -0.01),
    titleLarge = style(20, 26, FontWeight.Bold, -0.005),
    titleMedium = style(16, 22, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 16, FontWeight.Medium),
    labelLarge = style(14, 18, FontWeight.SemiBold, 0.005),
    labelMedium = style(12, 16, FontWeight.SemiBold, 0.01),
    labelSmall = style(11, 14, FontWeight.SemiBold, 0.02),
)

/** Tabular figures so changing numbers do not jitter. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
