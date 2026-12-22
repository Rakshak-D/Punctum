package io.activitytape.widget.ui

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import io.activitytape.widget.R
import io.activitytape.widget.art.Stocks
import io.activitytape.widget.art.Tones

/** One sheet's colours: a paper, its ink, the disc and what shines through it, and the spot kept for a day's point. */
@Immutable
data class Print(val sheet: Color, val ink: Color, val body: Color, val lit: Color, val strip: Color, val hole: Color, val spot: Color, val dark: Boolean) {
    /** Secondary words. Mid-toned papers leave little room below full ink, so this stays at 4.5:1 or more on all of them. */
    val soft = ink.copy(alpha = Stocks.soft(dark))
    /** Words printed on the roll. */
    val rolled = hole.copy(alpha = Stocks.rolled(dark))
    val faint = ink.copy(alpha = 0.26f)
}

val LocalPrint = compositionLocalOf<Print> { error("PunctumTheme missing") }
val LocalReduceMotion = staticCompositionLocalOf { false }
val LocalHaptics = staticCompositionLocalOf { true }

private fun Tones.print() = Print(Color(sheet), Color(ink), Color(body), Color(lit), Color(strip), Color(hole), Color(spot), dark)

/** The print for [month] under the chosen stock [setting]. Below Android 12 there are no wallpaper colours, so the month's stand in. */
fun printOf(c: Context, setting: String, month: Int, dark: Boolean): Print {
    val stock = Stocks.pick(setting, month)
    if (stock == null && Build.VERSION.SDK_INT >= 31) {
        fun col(id: Int) = Color(c.getColor(id))
        val pale = col(android.R.color.system_accent1_200); val deep = col(android.R.color.system_accent1_900); val spot = col(android.R.color.system_accent3_100)
        return if (dark) Print(col(android.R.color.system_neutral1_900), col(android.R.color.system_accent1_100), col(android.R.color.system_accent1_800), pale, col(android.R.color.system_accent1_900), pale, spot, true)
        else Print(pale, deep, deep, pale, pale, deep, spot, false)
    }
    return Stocks.tones(stock ?: Stocks.of(month), dark).print()
}

fun reduceMotion(c: Context): Boolean = Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** What a page needs to print any month: the roll and the points show several at once. */
class Press(private val context: Context, private val setting: String, val dark: Boolean) {
    private val made = arrayOfNulls<Print>(13)
    operator fun get(month: Int): Print = made[month] ?: printOf(context, setting, month, dark).also { made[month] = it }
}
val LocalPress = staticCompositionLocalOf<Press> { error("PunctumTheme missing") }

@Composable
fun PunctumTheme(stock: String, dark: Boolean, haptics: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current; val config = LocalConfiguration.current
    val press = remember(stock, dark, config) { Press(context, stock, dark) }
    CompositionLocalProvider(LocalPress provides press, LocalReduceMotion provides reduceMotion(context), LocalHaptics provides haptics, content = content)
}

/** Prints [content] in [month]'s colours, and changes paper smoothly when the month does. */
@Composable
fun Printed(month: Int, content: @Composable () -> Unit) {
    val target = LocalPress.current[month]
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    var turn by remember { mutableIntStateOf(0) }
    val spec = if (LocalReduceMotion.current) snap<Float>() else tween(420, easing = FastOutSlowInEasing)
    val t by animateFloatAsState(turn.toFloat(), spec, label = "paper")
    fun now(): Print { val f = (t - (turn - 1)).coerceIn(0f, 1f); return if (f >= 1f || from == to) to else mix(from, to, f) }
    if (to != target) { from = now(); to = target; turn++ }
    CompositionLocalProvider(LocalPrint provides now(), content = content)
}

private fun mix(a: Print, b: Print, t: Float) = Print(lerp(a.sheet, b.sheet, t), lerp(a.ink, b.ink, t), lerp(a.body, b.body, t), lerp(a.lit, b.lit, t),
    lerp(a.strip, b.strip, t), lerp(a.hole, b.hole, t), lerp(a.spot, b.spot, t), b.dark)

/**
 * Atkinson Hyperlegible, drawn for the Braille Institute so that no two letters can be mistaken for each other. An app made of
 * raised and missing dots borrows its letters from the people who read them by touch. Mono is only for times and names of code.
 */
object Type {
    @OptIn(ExperimentalTextApi::class)
    private fun next(weight: Int) = FontFamily(Font(R.font.atkinson_next, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight))))
    @OptIn(ExperimentalTextApi::class)
    private fun mono(weight: Int) = FontFamily(Font(R.font.atkinson_mono, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight))))
    private val regular = next(440); private val medium = next(560); private val bold = next(720); private val heavy = next(780)
    private val code = mono(480)

    /** The question, and whatever answers it. */
    fun voice(size: TextUnit = 28.sp) = TextStyle(fontFamily = heavy, fontSize = size, lineHeight = size * 1.12f, letterSpacing = (-0.3).sp)
    fun title(size: TextUnit = 22.sp) = TextStyle(fontFamily = bold, fontSize = size, lineHeight = size * 1.18f, letterSpacing = (-0.1).sp)
    fun strong(size: TextUnit = 17.sp) = TextStyle(fontFamily = medium, fontSize = size, lineHeight = size * 1.3f)
    fun body(size: TextUnit = 16.sp) = TextStyle(fontFamily = regular, fontSize = size, lineHeight = size * 1.42f)
    fun label(size: TextUnit = 14.sp) = TextStyle(fontFamily = medium, fontSize = size, lineHeight = size * 1.3f)
    fun code(size: TextUnit = 14.sp) = TextStyle(fontFamily = code, fontSize = size, lineHeight = size * 1.35f)
}
