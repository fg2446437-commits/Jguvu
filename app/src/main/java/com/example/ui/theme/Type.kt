package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val CairoFontFamily = FontFamily(
    Font(R.font.cairo, FontWeight.Normal),
    Font(R.font.cairo, FontWeight.Medium),
    Font(R.font.cairo, FontWeight.SemiBold),
    Font(R.font.cairo, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium)
)

fun buildAppTypography(
    fontSize: String = "normal",
    isBoldFont: Boolean = false
): Typography {
    val scale = when (fontSize) {
        "small" -> 0.88f
        "large" -> 1.16f
        else -> 1.0f
    }
    fun weight(base: FontWeight): FontWeight {
        if (!isBoldFont) return base
        return when (base) {
            FontWeight.Normal -> FontWeight.SemiBold
            FontWeight.Medium -> FontWeight.Bold
            FontWeight.SemiBold -> FontWeight.Bold
            else -> FontWeight.ExtraBold
        }
    }
    return Typography(
        displaySmall = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.Bold),
            fontSize = (28f * scale).sp,
            lineHeight = (36f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        headlineSmall = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.Bold),
            fontSize = (22f * scale).sp,
            lineHeight = (30f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        titleLarge = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.Bold),
            fontSize = (20f * scale).sp,
            lineHeight = (28f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        titleMedium = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.SemiBold),
            fontSize = (16f * scale).sp,
            lineHeight = (24f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        titleSmall = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.SemiBold),
            fontSize = (14f * scale).sp,
            lineHeight = (20f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        bodyLarge = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.Normal),
            fontSize = (16f * scale).sp,
            lineHeight = (25f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        bodyMedium = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.Normal),
            fontSize = (14f * scale).sp,
            lineHeight = (21f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        bodySmall = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.Normal),
            fontSize = (12f * scale).sp,
            lineHeight = (18f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        labelLarge = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.SemiBold),
            fontSize = (14f * scale).sp,
            lineHeight = (20f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        labelMedium = TextStyle(
            fontFamily = CairoFontFamily,
            fontWeight = weight(FontWeight.Medium),
            fontSize = (12f * scale).sp,
            lineHeight = (16f * scale).sp,
            fontFeatureSettings = "tnum"
        ),
        labelSmall = TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = weight(FontWeight.Medium),
            fontSize = (11f * scale).sp,
            lineHeight = (16f * scale).sp,
            letterSpacing = 0.25.sp,
            fontFeatureSettings = "tnum"
        )
    )
}

val AppTypography = buildAppTypography()
