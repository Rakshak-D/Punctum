package io.activitytape.widget.ui

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import io.activitytape.widget.R
import io.activitytape.widget.widget.Hues
import io.activitytape.widget.widget.Palettes

/** Paper, ink and two accents. Everything in the app is built from these four, plus alpha. */
@Immutable
class PunctumColors(val paper: Color, val ink: Color, val accent: Color, val accent2: Color, val dark: Boolean) {
    /** The masthead's ink and scrim, chosen so it reads over every light of the backdrop. */
    val masthead: Aurora.Masthead by lazy(LazyThreadSafetyMode.NONE) { Aurora.masthead(this) }
    /** Ink for anything printed straight on the backdrop rather than on paper. */
    val onDesk: Color get() = masthead.ink
    val soft = ink.copy(alpha = 0.72f)
    val faint = ink.copy(alpha = 0.16f)
    val hairline = ink.copy(alpha = 0.10f)
}

val LocalColors = staticCompositionLocalOf<PunctumColors> { error("PunctumTheme missing") }
val LocalReduceMotion = staticCompositionLocalOf { false }
val LocalHaptics = staticCompositionLocalOf { true }

private fun Hues.toColors(dark: Boolean) = PunctumColors(Color(paper), Color(ink), Color(accent), Color(accent2), dark)

fun resolveColors(c: Context, palette: String, dark: Boolean): PunctumColors {
    val fixed = Palettes.fixed(palette)
    if (fixed == null && Build.VERSION.SDK_INT >= 31) {
        fun col(id: Int) = Color(c.getColor(id))
        return if (dark) PunctumColors(col(android.R.color.system_neutral1_900), col(android.R.color.system_neutral1_50),
            col(android.R.color.system_accent1_200), col(android.R.color.system_accent3_200), true)
        else PunctumColors(col(android.R.color.system_neutral1_50), col(android.R.color.system_neutral1_900),
            col(android.R.color.system_accent1_600), col(android.R.color.system_accent3_500), false)
    }
    val p = fixed ?: Palettes.EMBER
    return (if (dark) p.dark else p.light).toColors(dark)
}

fun reduceMotion(c: Context): Boolean = Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

@Composable
fun PunctumTheme(palette: String, dark: Boolean, haptics: Boolean, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val colors = remember(palette, dark, config) { resolveColors(ctx, palette, dark) }
    CompositionLocalProvider(LocalColors provides colors, LocalReduceMotion provides reduceMotion(ctx), LocalHaptics provides haptics, content = content)
}

/** Fraunces is a variable serif: weight, optical size and "softness" are axes, so the numerals can change character with size. */
object Type {
    @OptIn(ExperimentalTextApi::class)
    private fun fraunces(weight: Int, opsz: Float) = FontFamily(Font(R.font.fraunces, FontWeight(weight), variationSettings = FontVariation.Settings(
        FontVariation.weight(weight), FontVariation.Setting("opsz", opsz), FontVariation.Setting("SOFT", 100f), FontVariation.Setting("WONK", 0f))))
    @OptIn(ExperimentalTextApi::class)
    private fun mono(weight: Int) = FontFamily(Font(R.font.jetbrains_mono, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight))))
    @OptIn(ExperimentalTextApi::class)
    private fun sans(weight: Int) = FontFamily(Font(R.font.instrument_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("wdth", 100f))))

    private val display144 = fraunces(560, 144f); private val display144Light = fraunces(300, 144f)
    private val display48 = fraunces(520, 48f); private val display24 = fraunces(480, 24f)
    private val monoRegular = mono(400); private val monoMedium = mono(500)
    private val sansRegular = sans(400); private val sansMedium = sans(500); private val sansSemi = sans(600)

    fun numeral(size: TextUnit, light: Boolean = false) = TextStyle(fontFamily = if (light) display144Light else display144, fontSize = size, lineHeight = size, letterSpacing = (-0.02).sp)
    fun headline(size: TextUnit = 28.sp) = TextStyle(fontFamily = display48, fontSize = size, lineHeight = size * 1.12f, letterSpacing = (-0.01).sp)
    fun title(size: TextUnit = 19.sp) = TextStyle(fontFamily = display24, fontSize = size, lineHeight = size * 1.2f)
    fun value(size: TextUnit = 22.sp) = TextStyle(fontFamily = display24, fontSize = size, lineHeight = size * 1.1f)
    fun caps(size: TextUnit = 10.sp) = TextStyle(fontFamily = monoMedium, fontSize = size, lineHeight = size * 1.3f, letterSpacing = 1.1.sp)
    fun data(size: TextUnit = 12.sp) = TextStyle(fontFamily = monoRegular, fontSize = size, lineHeight = size * 1.4f)
    fun body(size: TextUnit = 15.sp) = TextStyle(fontFamily = sansRegular, fontSize = size, lineHeight = size * 1.42f)
    fun bodyMedium(size: TextUnit = 15.sp) = TextStyle(fontFamily = sansMedium, fontSize = size, lineHeight = size * 1.42f)
    fun label(size: TextUnit = 14.sp) = TextStyle(fontFamily = sansSemi, fontSize = size, lineHeight = size * 1.3f)
}

fun Color.toInt(): Int = toArgb()
