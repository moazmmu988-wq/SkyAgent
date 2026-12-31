package com.skyagent

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * سراب — the colours, in one place.
 *
 * Three, and a fourth that is only ever danger. The names are the palette: ink, brass, milk, rust.
 * If a screen needs a colour that is not here, the screen is wrong before the palette is.
 */
object Sarab {
    /** حِبر — the ground: warm near-black, ink on old paper. */
    val Ink = Color(0xFF12100E)
    val InkRaised = Color(0xFF1B1815)
    val InkLine = Color(0xFF2A251F)

    /** نُحاس — the metal: edges, the mark, the one accent. */
    val Brass = Color(0xFFB08D57)
    val BrassHigh = Color(0xFFD4B07A)
    val BrassLow = Color(0xFF8A6B3F)

    /** لَبَن — the words: parchment, never pure white. */
    val Milk = Color(0xFFE8DCC3)
    val MilkDim = Color(0xFF9A8F7B)

    /** صَدأ — stop, and danger. Never decoration. */
    val Rust = Color(0xFF9B4A2F)
}

/**
 * Two faces, and the rule between them.
 *
 * Naskh carries the name and everything he reads: it is the cut a book would be set in, and it is
 * what makes the app feel old rather than lit. Kufi is only for the small name and the status
 * line, where its flat strokes read as engraved rather than written.
 */
object SarabType {
    val Display = FontFamily(Font(R.font.sarab_naskh_bold, FontWeight.Bold))
    val Body = FontFamily(Font(R.font.sarab_naskh, FontWeight.Normal))
    val Mark = FontFamily(Font(R.font.sarab_kufi, FontWeight.Medium))

    val Name = TextStyle(fontFamily = Display, fontSize = 44.sp, color = Sarab.Milk)
    val Title = TextStyle(fontFamily = Body, fontSize = 24.sp, color = Sarab.Milk)
    val BodyText = TextStyle(fontFamily = Body, fontSize = 16.sp, color = Sarab.Milk)
    val Label = TextStyle(fontFamily = Mark, fontSize = 13.sp, color = Sarab.MilkDim)
    val Control = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Sarab.Milk)
}

private val SarabColors = darkColorScheme(
    primary = Sarab.Brass,
    onPrimary = Sarab.Ink,
    secondary = Sarab.BrassLow,
    onSecondary = Sarab.Milk,
    background = Sarab.Ink,
    onBackground = Sarab.Milk,
    surface = Sarab.InkRaised,
    onSurface = Sarab.Milk,
    surfaceVariant = Sarab.InkLine,
    onSurfaceVariant = Sarab.MilkDim,
    outline = Sarab.BrassLow,
    error = Sarab.Rust,
    onError = Sarab.Milk
)

private fun sarabTypography(): Typography {
    val base = Typography()
    return base.copy(
        displayLarge = SarabType.Name,
        headlineMedium = SarabType.Title,
        titleLarge = SarabType.Title,
        bodyLarge = SarabType.BodyText,
        bodyMedium = SarabType.BodyText,
        labelLarge = SarabType.Control,
        labelMedium = SarabType.Label,
        labelSmall = SarabType.Label
    )
}

/**
 * There is no light mode. The whole identity is ink on paper under a lamp, and a white version of
 * it would be a different app; the phone's setting is respected by not being asked about.
 */
@Composable
fun SarabTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SarabColors, typography = sarabTypography(), content = content)
}
