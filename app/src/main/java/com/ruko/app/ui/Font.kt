package com.ruko.app.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ruko.app.R

/**
 * Anek Devanagari, the font of the design. It covers Devanagari and Latin letters, so all three
 * languages use it. One variable font file gives every weight. Licence: assets/licenses.
 */
@OptIn(ExperimentalTextApi::class)
val Anek = FontFamily(
    listOf(400, 500, 600, 700, 800).map { weight ->
        Font(
            resId = R.font.anek_devanagari,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight))
        )
    }
)

// No fixed line height: large Devanagari text needs the font's own spacing.
private val base = TextStyle(fontFamily = Anek, fontSize = 16.sp)

val RukoTypography = Typography(
    bodyLarge = base,
    bodyMedium = base,
    labelLarge = base
)
