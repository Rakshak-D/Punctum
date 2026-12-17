package io.activitytape.widget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.domain.*
import kotlin.math.*

private val DAYS = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
private val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetBottom = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)

@Composable
fun RhythmPage(activity: Activity?, bottomInset: Dp) {
    val c = LocalColors.current
    if (activity == null || activity.total == 0) { Placeholder("RHYTHM", "Your rhythm appears once there is something to read.", "Sync some activity first and this page will show when you tend to work."); return }
    val r = remember(activity) { activity.rhythm() }
    val insights = remember(activity) { activity.insights() }
    val lead = insights.firstOrNull { it.id == "rhythm" }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item {
            TextBlock(Modifier.clip(SheetTop), top = 22.dp, bottom = 8.dp) {
                if (!activity.known(activity.today)) Caps("INCOMPLETE HISTORY", color = c.accent)
                Caps("RHYTHM · LAST ${dayCount(r.days).uppercase()} · IST")
                Spacer(Modifier.height(10.dp))
                Txt(lead?.title ?: "When you work", Type.headline(32.sp))
                if (lead != null) { Spacer(Modifier.height(8.dp)); Txt(lead.body, Type.body(), color = c.soft) }
            }
        }
        item { Section("EVERY HOUR, EVERY WEEKDAY") { PunchCard(r) } }
        item { Section("TIME OF DAY") { StackedHoles(IntArray(TRACKS) { b -> r.hourly[b * 3] + r.hourly[b * 3 + 1] + r.hourly[b * 3 + 2] }, List(TRACKS) { "%02d".format(it * 3) }, "commits per three-hour block", 120.dp) } }
        item { Section("WEEKDAY") { StackedHoles(r.weekday, DAYS.map { it.take(3) }, "commits per weekday", 120.dp, names = DAYS) } }
        if (activity.covers(7)) item { Section("THIS WEEK AGAINST LAST") { WeekCompareRows(activity) } }
        if (insights.isNotEmpty()) {
            item { TextBlock(top = 26.dp, bottom = 6.dp) { Caps("OBSERVATIONS", size = 9.5.sp) } }
            items(insights, key = { it.id }) { i ->
                TextBlock { Spacer(Modifier.height(10.dp)); Txt(i.title, Type.title(20.sp)); Spacer(Modifier.height(2.dp)); Txt(i.body, Type.body(14.sp), color = c.soft); Spacer(Modifier.height(10.dp)) }
            }
        }
        item {
            TextBlock(Modifier.clip(SheetBottom), top = 18.dp, bottom = 24.dp) {
                Txt("These sentences are generated on the phone from your indexed commits with fixed rules. Nothing is sent anywhere and no model is involved.", Type.data(11.sp), color = c.soft)
            }
        }
    }
}

/** A titled block: paper text above, then punched content that draws its own paper across the full width. */
@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        TextBlock(top = 26.dp, bottom = 10.dp) { Caps(title, size = 9.5.sp) }
        content()
    }
}

/** 7 weekdays × 24 hours. Hole area follows commit count; touch or drag reads out a cell. */
@Composable
private fun PunchCard(r: Rhythm) {
    val c = LocalColors.current
    val measurer = rememberTextMeasurer()
    val tick = rememberTick()
    var cell by remember { mutableIntStateOf(-1) }
    val peak = max(1, r.peakGrid)
    fun shift(delta: Int): Boolean {
        cell = if (cell < 0) r.grid.indexOf(r.peakGrid) else (cell + delta + r.grid.size) % r.grid.size
        return true
    }
    val labelW = 34.dp; val labelStyle = Type.caps().copy(color = c.soft, fontSize = 8.5.sp)
    val rowDp = 26.dp
    Column {
        TextBlock(bottom = 8.dp) {
            val readout = if (cell < 0) "Touch to read · peak ${r.peakGrid}" else "${DAYS[cell / 24]} ${"%02d".format(cell % 24)}:00 · ${spokenCount(r.grid[cell].toString())}"
            Caps(readout, color = if (cell < 0) c.soft else c.accent, size = 9.5.sp)
        }
        Box(
            Modifier.fillMaxWidth().height(rowDp * 7 + 26.dp)
                .semantics { contentDescription = "Punch card by weekday and hour. Peak ${spokenCount(r.peakGrid.toString())}."
                    if (cell >= 0) stateDescription = "${DAYS[cell / 24]} ${cell % 24}:00, ${spokenCount(r.grid[cell].toString())}"
                    customActions = listOf(
                        CustomAccessibilityAction("Next hour") { shift(1) },
                        CustomAccessibilityAction("Previous hour") { shift(-1) },
                        CustomAccessibilityAction("Next weekday") { shift(24) },
                    )
                }
                .pointerInput(r) {
                    val inset = Inset.toPx(); val lw = labelW.toPx()
                    fun at(o: Offset): Int { val w = (size.width - 2 * inset - lw) / 24f; val h = rowDp.toPx(); val col = kotlin.math.floor((o.x - inset - lw) / w).toInt(); val row = (o.y / h).toInt(); return if (col in 0..23 && row in 0..6) row * 24 + col else -1 }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var i = at(down.position); if (i != cell) { cell = i; if (i >= 0) tick() }
                        do {
                            val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull() ?: break
                            if (ch.isConsumed) break
                            val drag = ch.position - down.position
                            if (kotlin.math.abs(drag.x) > viewConfiguration.touchSlop && kotlin.math.abs(drag.x) > kotlin.math.abs(drag.y)) ch.consume()
                            i = at(ch.position); if (i != cell) { cell = i; if (i >= 0) tick() }
                        } while (ch.pressed)
                    }
                },
        ) {
            val inset = Inset
            PaperLayer(Modifier.matchParentSize(),
                build = {
                    val ins = inset.toPx(); val lw = labelW.toPx(); val rowH = rowDp.toPx(); val colW = (size.width - 2 * ins - lw) / 24f; val unit = min(colW, rowH)
                    for (row in 0 until 7) {
                        val l = measurer.measure(DAYS[row], labelStyle); drawText(l, topLeft = Offset(ins, row * rowH + (rowH - l.size.height) / 2f))
                        for (col in 0 until 24) {
                            val n = r.grid[row * 24 + col]; val ctr = Offset(ins + lw + colW * (col + 0.5f), rowH * (row + 0.5f))
                            if (n > 0) punch(ctr, unit * (0.12f + 0.36f * sqrt(n / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 0.9.dp.toPx(), ctr)
                        }
                    }
                    for (h in listOf(0, 6, 12, 18)) { val l = measurer.measure("%02d".format(h), labelStyle); drawText(l, topLeft = Offset(ins + lw + colW * h, 7 * rowH + 6.dp.toPx())) }
                },
                overlay = {
                    if (cell >= 0) {
                        val ins = inset.toPx(); val lw = labelW.toPx(); val rowH = rowDp.toPx(); val colW = (size.width - 2 * ins - lw) / 24f
                        drawRoundRect(c.accent, Offset(ins + lw + colW * (cell % 24) + 0.5f, rowH * (cell / 24) + 1f), Size(colW - 1f, rowH - 2f), CornerRadius(colW / 2f), style = Stroke(1.6.dp.toPx()))
                    }
                })
        }
    }
}

/** Columns of holes stacked from the bottom: a histogram made of the same material as everything else. */
@Composable
internal fun StackedHoles(values: IntArray, labels: List<String>, what: String, height: Dp, names: List<String>? = null) {
    val c = LocalColors.current; val measurer = rememberTextMeasurer()
    val max = max(1, values.max())
    val desc = what + ": " + values.indices.joinToString(", ") { "${names?.get(it) ?: labels[it]} ${values[it]}" }
    Box(Modifier.fillMaxWidth().height(height).semantics { contentDescription = desc }) {
        PaperLayer(Modifier.matchParentSize(), build = {
            val ins = Inset.toPx(); val n = values.size; val colW = (size.width - 2 * ins) / n; val labelH = 24.dp.toPx(); val area = size.height - labelH; val rows = 8; val rowH = area / rows; val unit = min(colW * 0.9f, rowH)
            val st = Type.caps().copy(color = c.soft, fontSize = 8.5.sp)
            for (i in 0 until n) {
                val holes = ceil(values[i] * rows.toFloat() / max).toInt().coerceIn(if (values[i] > 0) 1 else 0, rows)
                for (k in 0 until rows) {
                    val ctr = Offset(ins + colW * (i + 0.5f), area - rowH * (k + 0.5f))
                    if (k < holes) punch(ctr, unit * 0.40f) else drawCircle(c.ink.copy(alpha = 0.14f), 0.9.dp.toPx(), ctr)
                }
                val l = measurer.measure(labels[i], st); drawText(l, topLeft = Offset(ins + colW * (i + 0.5f) - l.size.width / 2f, area + 8.dp.toPx()))
            }
        })
    }
}

@Composable
private fun WeekCompareRows(a: Activity) {
    val c = LocalColors.current; val measurer = rememberTextMeasurer()
    val thisWeek = a.counts(7); val last = a.counts(7, a.today.minusDays(7))
    val peak = max(1, max(thisWeek.max(), last.max()))
    val w = a.week
    val rows = listOfNotNull("THIS WEEK" to thisWeek, if (w.previous != null) "LAST WEEK" to last else null)
    Column {
        Box(Modifier.fillMaxWidth().height(40.dp * rows.size).semantics { contentDescription = rows.joinToString(". ") { "${it.first}: ${it.second.joinToString(", ")} commits per day, total ${it.second.sum()}" } }) {
            PaperLayer(Modifier.matchParentSize(), build = {
                val ins = Inset.toPx(); val rowH = 40.dp.toPx(); val labelW = 84.dp.toPx(); val valueW = 44.dp.toPx()
                val colW = (size.width - 2 * ins - labelW - valueW) / 7f
                rows.forEachIndexed { r, (label, v) ->
                    val cy = rowH * (r + 0.5f)
                    val l = measurer.measure(label, Type.caps().copy(color = c.soft, fontSize = 8.5.sp)); drawText(l, topLeft = Offset(ins, cy - l.size.height / 2f))
                    for (i in 0 until 7) { val ctr = Offset(ins + labelW + colW * (i + 0.5f), cy); if (v[i] > 0) punch(ctr, min(colW, rowH) * (0.10f + 0.34f * sqrt(v[i] / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr) }
                    val t = measurer.measure(v.sum().toString(), Type.value(18.sp).copy(color = c.ink)); drawText(t, topLeft = Offset(size.width - ins - t.size.width, cy - t.size.height / 2f))
                }
            }, overlay = {
                val ins = Inset.toPx(); val rowH = 40.dp.toPx(); val labelW = 84.dp.toPx(); val valueW = 44.dp.toPx(); val colW = (size.width - 2 * ins - labelW - valueW) / 7f
                drawRoundRect(c.accent, Offset(ins + labelW + colW * 6 + 2f, 3f), Size(colW - 4f, rowH - 6f), CornerRadius(colW / 2), style = Stroke(1.4.dp.toPx()))
            })
        }
        TextBlock(top = 10.dp) {
            Txt(when {
                w.previous == null -> "Last week is not indexed yet; history is still filling in."
                w.percent == null -> "${w.thisWeek} this week; the week before had none."
                w.percent > 0 -> "Up ${w.percent}% on last week."
                w.percent < 0 -> "Down ${-w.percent}% on last week."
                else -> "Level with last week."
            }, Type.data(11.5.sp), color = c.soft)
        }
    }
}

@Composable
internal fun Placeholder(kicker: String, headline: String, body: String) {
    val c = LocalColors.current
    Column(Modifier.fillMaxSize()) {
        TextBlock(Modifier.clip(SheetTop), top = 28.dp, bottom = 40.dp) {
            Caps(kicker); Spacer(Modifier.height(10.dp)); Txt(headline, Type.headline(28.sp)); Spacer(Modifier.height(8.dp)); Txt(body, Type.body(), color = c.soft)
        }
    }
}
