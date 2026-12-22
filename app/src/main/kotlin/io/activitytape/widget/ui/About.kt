package io.activitytape.widget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.BuildConfig
import io.activitytape.widget.art.Rosette
import io.activitytape.widget.domain.Watch

/** How to read it, why it sounds as it does, where the numbers come from, and what leaves the phone. */
@Composable
fun AboutScreen(onClose: () -> Unit) = Sheet("Punctum", onClose) {
    val c = LocalPrint.current
    Para("A punctum is the small hole made by a point. In the Middle Ages it was also a quarter of an hour, and the plainest single note of a chant. This app is all three.")

    Section("Reading the disc")
    Key("Each hole is a commit, at its own minute. The hour runs clockwise from midnight.") { body(c); val r = small(); for (m in listOf(575f, 640f, 1290f, 1350f)) drawCircle(c.lit, 3.4.dp.toPx(), Offset(r.x(m), r.y(m))) }
    Key("The day has eight watches of three hours. In each, holes start by the hub and climb to the rim, so a full day draws eight arms.") { body(c); val r = small(); for (q in Rosette.QUARTERS) drawCircle(c.lit, 0.9.dp.toPx(), Offset(r.x(q), r.y(q))) }
    Key("The small pricks are quarter hours. The ones not there yet have not happened.") { body(c); val r = small(); for (q in Rosette.QUARTERS) if (q < 800f) drawCircle(c.lit, 1.dp.toPx(), Offset(r.x(q), r.y(q))) }
    Key("The point of the day: the one commit you chose.") { body(c); val r = small(); val at = Offset(r.x(1290f), r.y(1290f)); drawCircle(c.spot, 7.dp.toPx(), at, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx())); drawCircle(c.spot, 4.dp.toPx(), at) }
    Key("A dashed line is a day that has not been read. That is not the same as a quiet one, and Punctum never shows it as zero. A + means there may be more.") { drawLine(c.ink, Offset(0f, center.y), Offset(size.width, center.y), 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx()))) }

    Section("Turning and playing it")
    Para("Drag the edge of the disc to turn it. Whatever passes the comb at the top is read out below, and you can keep turning into other days. Touch the number to hear the whole day.")
    Para("The disc is a music box. The time in a watch picks the note, later is higher, and long gaps are folded so an empty afternoon is a rest and not a silence.")
    Para("The eight watches are the eight pahar of the Indian day, and Hindustani music has ragas for the hours. Teachers do not all agree on which belongs where. Punctum uses one common reading:")
    for (w in Watch.entries) Row(Modifier.padding(vertical = 3.dp)) { Txt(w.hours, Type.code(15.sp), Modifier.width(76.dp)); Txt(w.raga, Type.strong(16.sp)) }
    Spacer(Modifier.height(8.dp))
    Para("Only the scale of each raga is used. A raga is far more than its scale, so think of this as a nod to one. Every sound is worked out on the phone, from how a steel tine rings; nothing is recorded.")

    Section("Where the numbers come from")
    Para("Commits on the default branch of public repositories, written by the account, as GitHub’s commit search has them. Days are cut at midnight in Indian Standard Time, wherever the phone is.")
    Para("This is not the green graph on a GitHub profile. That needs a sign-in, and counts private work, issues and reviews.")
    Para("Search can lag by a few minutes and returns at most 1,000 results at a time. Punctum reads 30 days first, then works back to 180.")

    Section("What leaves the phone")
    Para("Requests for public data to api.github.com and raw.githubusercontent.com, without credentials. Nothing else: no account, server, analytics or advertising. Your points and your reasons stay here, and Android backup is off.")

    Section("Made with")
    Para("Punctum is free software under the MIT licence. Its letters are Atkinson Hyperlegible Next and Mono, made for the Braille Institute, who know about reading points. They are under the SIL Open Font License 1.1, and the licence is inside the app. The numbers are not a font: they are pricked, hole by hole.")
    Txt("Version ${BuildConfig.VERSION_NAME}", Type.code(), color = c.soft)
}

@Composable private fun Para(text: String) = Txt(text, Type.body(), Modifier.padding(bottom = 10.dp))

/** One line of the key: a drawing, then the plain sentence it stands for. */
@Composable
private fun Key(text: String, art: DrawScope.() -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Canvas(Modifier.size(84.dp).clearAndSetSemantics { }) { art() }
    Txt(text, Type.body(), Modifier.weight(1f))
}

private fun DrawScope.small() = Rosette(center.x, center.y, size.minDimension / 2)
private fun DrawScope.body(c: Print) = drawCircle(c.body)
