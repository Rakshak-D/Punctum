package io.activitytape.widget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.BuildConfig

/**
 * Everything that explains Punctum, kept out of the way of the pictures: how to read the tape as a key drawn in its own
 * language, where the numbers come from, what leaves the phone (nothing but requests to GitHub) and what it is made from.
 */
@Composable
fun AboutScreen(onClose: () -> Unit, topInset: androidx.compose.ui.unit.Dp, bottomInset: androidx.compose.ui.unit.Dp) {
    val c = LocalColors.current
    Column(Modifier.fillMaxSize().padding(top = topInset).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(c.paper)) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics { heading() }) {
                Txt("About", Type.headline(30.sp))
                Caps("PUNCTUM ${BuildConfig.VERSION_NAME}", color = c.soft)
            }
            Box(Modifier.size(48.dp).pressable(label = "Close about", onClick = onClose), contentAlignment = Alignment.Center) { CloseGlyph() }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = bottomInset + 36.dp)) {
            Heading("Reading the tape", first = true)
            Key("Each hole is a three-hour interval with commits. One commit cuts a small hole; four or more cut the largest.") { holeSizes() }
            Key("A column is a day. Eight rows run from midnight at the top to the evening at the bottom, in Indian Standard Time.") { tracks(c.ink) }
            Key("Round marks above the tape show weekends. A notch marks each Monday.") { weekend(c.ink) }
            Key("A faint dot is a quiet interval. A dashed strip is a day that has not been read yet, which is not the same as quiet.") { unread(c.ink) }
            Key("Two small pawls close on the day being read. Touch a hole to read just its commits.") { reader(c.accent) }
            Key("A number followed by + counts what is indexed so far. A dash means nothing is known.") { plus(c.ink) }

            Heading("Reading the Disc")
            Para("The newest visible day runs around the outside. Read clockwise from midnight, with noon at the bottom. Close punches form a slot. The number counts every indexed commit on the highlighted ring.")

            Heading("Where the numbers come from")
            Para("Commits on the default branch of public repositories, authored by the account, as GitHub’s commit search indexes them. Days are cut at midnight in Indian Standard Time (UTC+05:30), not your local time.")
            Para("This is not the green contribution graph on a GitHub profile, which needs a sign-in and also counts private work, issues and reviews.")
            Para("Search can lag by a few minutes and returns at most 1,000 results per query, so Punctum reads 30 days first and then deepens the history to 180 days in small windows. It never turns a gap into a zero: a day that could not be read stays unknown.")
            Para("A streak is a run of IST days with a commit that ends today, or yesterday while today is still empty.")

            Heading("Privacy")
            Para("Punctum asks api.github.com and raw.githubusercontent.com for public data, without credentials, and nothing else. There is no Punctum account, server, analytics or advertising. What it reads stays on this phone, and Android backup is switched off. Private repositories are invisible by design.")

            Heading("Made with")
            Para("Punctum is free software under the MIT licence. The typefaces Fraunces, JetBrains Mono and Instrument Sans are used under the SIL Open Font License 1.1; their licence texts ship inside the app.")
        }
    }
}

@Composable
private fun Heading(text: String, first: Boolean = false) {
    Spacer(Modifier.height(if (first) 22.dp else 34.dp))
    Box(Modifier.semantics { heading() }) { Caps(text, color = LocalColors.current.ink) }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Para(text: String) {
    Txt(text, Type.body(14.sp), color = LocalColors.current.soft)
    Spacer(Modifier.height(10.dp))
}

/** One line of the key: a drawing, then the plain sentence it stands for. */
@Composable
private fun Key(text: String, art: DrawScope.() -> Unit) {
    val c = LocalColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // The sample is a scrap of the real paper laid over a scrap of the dusk, so its holes show colour exactly as the tape's do.
        Box(Modifier.size(width = 112.dp, height = 56.dp).clearAndSetSemantics { }) {
            Canvas(Modifier.matchParentSize()) {
                drawRoundRect(Brush.linearGradient(listOf(c.accent, c.accent2), Offset.Zero, Offset(size.width, size.height)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
            }
            Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                drawRoundRect(c.paper, cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
                art()
            }
        }
        Spacer(Modifier.width(16.dp))
        Txt(text, Type.body(14.sp), Modifier.weight(1f), color = c.ink)
    }
}

private fun DrawScope.cut(at: Offset, r: Float) = drawCircle(Color.Black, r, at, blendMode = BlendMode.Clear)

private fun DrawScope.holeSizes() {
    for (n in 1..4) cut(Offset(size.width * (0.14f + 0.24f * (n - 1)) , size.height / 2), holeRadius(15.dp.toPx(), n))
}

private fun DrawScope.tracks(ink: Color) {
    for (t in 0 until 8) for (i in 0 until 3) {
        val on = (t * 5 + i * 3) % 4 != 0
        val at = Offset(size.width * (0.28f + 0.22f * i), size.height * (0.1f + 0.115f * t))
        if (on) cut(at, 2.6.dp.toPx()) else drawCircle(ink.copy(alpha = 0.18f), 0.9.dp.toPx(), at)
    }
}

private fun DrawScope.weekend(ink: Color) {
    for (i in 1..2) drawCircle(ink.copy(alpha = 0.45f), 1.dp.toPx(), Offset(size.width * (0.14f + 0.14f * i), 4.dp.toPx()))
    for (i in 0 until 6) for (t in 0 until 3) cut(Offset(size.width * (0.14f + 0.14f * i), size.height * (0.3f + 0.2f * t)), if ((i + t) % 3 == 0) 0.9.dp.toPx() else 2.4.dp.toPx())
    drawLine(ink.copy(alpha = 0.45f), Offset(size.width * 0.5f, 2.dp.toPx()), Offset(size.width * 0.5f, 6.dp.toPx()), 1.dp.toPx())
}

private fun DrawScope.unread(ink: Color) {
    for (t in 0 until 3) drawCircle(ink.copy(alpha = 0.18f), 1.4.dp.toPx(), Offset(size.width * 0.22f, size.height * (0.25f + 0.25f * t)))
    drawLine(ink.copy(alpha = 0.3f), Offset(size.width * 0.62f, 10.dp.toPx()), Offset(size.width * 0.62f, size.height - 10.dp.toPx()), 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
}

private fun DrawScope.reader(accent: Color) {
    val x = size.width / 2
    for (t in 0 until 4) drawCircle(accent, holeRadius(14.dp.toPx(), 1 + t % 3), Offset(x, size.height * (0.2f + 0.2f * t)))
    with(Reader) { pawls(x, 6.dp.toPx(), size.height - 6.dp.toPx(), accent, 4.dp, 0.dp) }
}

private fun DrawScope.plus(ink: Color) {
    for (i in 0..1) cut(Offset(size.width * (0.2f + 0.3f * i), size.height * 0.5f), 4.2.dp.toPx())
    drawLine(ink.copy(alpha = 0.55f), Offset(size.width * 0.72f, size.height * 0.5f), Offset(size.width * 0.88f, size.height * 0.5f), 2.dp.toPx(), StrokeCap.Round)
}

@Composable
internal fun CloseGlyph() {
    val c = LocalColors.current
    Canvas(Modifier.size(18.dp)) {
        val s = 1.8.dp.toPx()
        drawLine(c.ink, Offset(0f, 0f), Offset(size.width, size.height), s, StrokeCap.Round)
        drawLine(c.ink, Offset(size.width, 0f), Offset(0f, size.height), s, StrokeCap.Round)
    }
}
