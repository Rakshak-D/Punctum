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
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Canvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.domain.*
import kotlin.math.*

private val DAYS = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
private val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetBottom = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)

@Composable
fun RhythmPage(activity: Activity?, bottomInset: Dp, onOpenDay: (java.time.LocalDate) -> Unit = {}) {
    val c = LocalColors.current
    if (activity == null || activity.total == 0) { Placeholder("RHYTHM", "Your rhythm appears once there is something to read.", "Sync some activity first and this page will show when you tend to work."); return }
    val r = remember(activity) { activity.rhythm() }
    val insights = remember(activity) { activity.insights() }
    val lead = insights.firstOrNull { it.id == "rhythm" }
    // The lead sentence and the week comparison are already on this page as charts; what is left are facts nothing else shows.
    val readings = remember(insights) { insights.filter { it.id != "rhythm" && it.id != "week" && it.figure.isNotEmpty() } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item {
            TextBlock(Modifier.clip(SheetTop), top = 22.dp, bottom = 8.dp) {
                if (!activity.covers(r.days)) Caps("PARTIAL · INDEXED COMMITS ONLY", color = c.accent, maxLines = 2)
                Caps("RHYTHM · LAST ${dayCount(r.days).uppercase()} · IST")
                Spacer(Modifier.height(10.dp))
                Txt(lead?.title ?: "When you work", Type.headline(32.sp))
                if (lead != null) { Spacer(Modifier.height(8.dp)); Txt(lead.body, Type.body(), color = c.soft) }
            }
        }
        item { Section("EVERY HOUR, EVERY WEEKDAY") { PunchCard(r) } }
        item {
            val blocks = IntArray(TRACKS) { b -> r.hourly[b * 3] + r.hourly[b * 3 + 1] + r.hourly[b * 3 + 2] }
            Section("TIME OF DAY") { StackedHoles(blocks, List(TRACKS) { "%02d".format(it * 3) }, "commits per three-hour block", 120.dp,
                readouts = List(TRACKS) { "%02d:00–%02d:00 · %d".format(it * 3, (it * 3 + 3) % 24, blocks[it]) }) }
        }
        item { Section("WEEKDAY") { StackedHoles(r.weekday, DAYS.map { it.take(3) }, "commits per weekday", 120.dp, names = DAYS,
            readouts = DAYS.mapIndexed { i, d -> "$d · ${r.weekday[i]}" }) } }
        if (activity.covers(7)) item { Section("THIS WEEK AGAINST LAST") { WeekCompareRows(activity, onOpenDay) } }
        if (readings.isNotEmpty()) {
            item { TextBlock(top = 26.dp, bottom = 6.dp) { Caps("READINGS", size = 9.5.sp) } }
            items(readings, key = { it.id }) { Reading(it, onOpenDay) }
        }
        item {
            TextBlock(Modifier.clip(SheetBottom), top = 18.dp, bottom = 24.dp) {
                Txt("Worked out on this phone. Nothing leaves it.", Type.data(11.sp), color = c.soft)
            }
        }
    }
}

/** One fact as a number with its label, not a sentence. If it names a day, touching it opens that day on the tape. */
@Composable
private fun Reading(i: Insight, onOpenDay: (java.time.LocalDate) -> Unit) {
    val c = LocalColors.current
    val day = i.day
    val open = if (day != null) Modifier.pressable(label = "${i.title}. ${i.body} Open this day.") { onOpenDay(day) } else Modifier.semantics(mergeDescendants = true) { contentDescription = "${i.title}. ${i.body}" }
    TextBlock {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).then(open).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(i.figure, Type.headline(34.sp), Modifier.width(112.dp))
            Column(Modifier.weight(1f)) {
                Caps(i.label, color = c.ink, size = 9.5.sp, maxLines = 2)
                if (i.detail.isNotEmpty()) Caps(i.detail, size = 9.5.sp, maxLines = 2)
            }
            if (day != null) Canvas(Modifier.size(14.dp)) {
                val s = 1.6.dp.toPx(); val path = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.3f, size.height * 0.15f); lineTo(size.width * 0.8f, size.height / 2); lineTo(size.width * 0.3f, size.height * 0.85f) }
                drawPath(path, c.accent, style = Stroke(s, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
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
    val labelW = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 52.dp else 34.dp; val labelStyle = Type.caps().copy(color = c.soft, fontSize = 8.5.sp)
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
                        val ins = inset.toPx(); val lw = labelW.toPx(); val rowH = rowDp.toPx(); val colW = (size.width - 2 * ins - lw) / 24f; val unit = min(colW, rowH)
                        val n = r.grid[cell]; val ctr = Offset(ins + lw + colW * (cell % 24 + 0.5f), rowH * (cell / 24 + 0.5f))
                        with(Reader) {
                            lit(ctr, if (n > 0) unit * (0.12f + 0.36f * sqrt(n / peak.toFloat())) else 1.3.dp.toPx(), c.accent)
                            pawls(ctr.x, rowH * (cell / 24) + 1.dp.toPx(), rowH * (cell / 24 + 1) - 1.dp.toPx(), c.accent, 3.5.dp, 0.dp)
                        }
                    }
                })
        }
    }
}

/**
 * Columns of holes stacked from the bottom: a histogram made of the same material as everything else.
 * With [readouts], touching or dragging reads a column out, in the same way the tape does.
 */
@Composable
internal fun StackedHoles(values: IntArray, labels: List<String>, what: String, height: Dp, names: List<String>? = null, readouts: List<String>? = null) {
    val c = LocalColors.current; val measurer = rememberTextMeasurer(); val tick = rememberTick()
    val max = max(1, values.max())
    var picked by remember(values.contentHashCode()) { mutableIntStateOf(-1) }
    val desc = what + ": " + values.indices.joinToString(", ") { "${names?.get(it) ?: labels[it]} ${values[it]}" }
    Column {
        if (readouts != null) TextBlock(bottom = 6.dp) { Caps(if (picked < 0) "PEAK " + readouts[values.indices.maxBy { values[it] }] else readouts[picked], color = if (picked < 0) c.soft else c.accent, size = 9.5.sp) }
        Box(Modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = desc }
            .then(if (readouts == null) Modifier else Modifier.pointerInput(values.contentHashCode()) {
                val ins = Inset.toPx()
                fun at(x: Float): Int = (((x - ins) / ((size.width - 2 * ins) / values.size)).toInt()).takeIf { x >= ins && it in values.indices } ?: -1
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var i = at(down.position.x); if (i != picked) { picked = i; if (i >= 0) tick() }
                    do {
                        val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull() ?: break
                        if (ch.isConsumed) break
                        val drag = ch.position - down.position
                        if (kotlin.math.abs(drag.x) > viewConfiguration.touchSlop && kotlin.math.abs(drag.x) > kotlin.math.abs(drag.y)) ch.consume()
                        i = at(ch.position.x); if (i != picked) { picked = i; if (i >= 0) tick() }
                    } while (ch.pressed)
                }
            })) {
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
            }, overlay = {
                if (picked >= 0) {
                    val ins = Inset.toPx(); val n = values.size; val colW = (size.width - 2 * ins) / n; val labelH = 24.dp.toPx(); val area = size.height - labelH; val rows = 8; val rowH = area / rows; val unit = min(colW * 0.9f, rowH)
                    val holes = ceil(values[picked] * rows.toFloat() / max).toInt().coerceIn(if (values[picked] > 0) 1 else 0, rows)
                    val x = ins + colW * (picked + 0.5f)
                    for (k in 0 until rows) with(Reader) { lit(Offset(x, area - rowH * (k + 0.5f)), if (k < holes) unit * 0.40f else 1.3.dp.toPx(), c.accent) }
                    with(Reader) { pawls(x, 0f, area, c.accent, 4.dp, 0.dp) }
                }
            })
        }
    }
}

@Composable
private fun WeekCompareRows(a: Activity, onOpenDay: (java.time.LocalDate) -> Unit) {
    val c = LocalColors.current; val measurer = rememberTextMeasurer(); val tick = rememberTick()
    val thisWeek = a.counts(7); val last = a.counts(7, a.today.minusDays(7))
    val peak = max(1, max(thisWeek.max(), last.max()))
    val w = a.week
    val hasLast = w.previous != null
    val rows = listOfNotNull("THIS WEEK" to thisWeek, if (hasLast) "LAST WEEK" to last else null)
    // Column i is the same weekday in both rows, so reading down a column compares like with like.
    val dates = List(7) { a.today.minusDays((6 - it).toLong()) }
    var col by remember(a.today) { mutableIntStateOf(6) }
    val dayFmt = remember { java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH) }
    val rowH = 40.dp; val headH = 32.dp; val footH = 10.dp
    // The row labels set the width of the label column, so large text pushes the dots right instead of running into them.
    val smallStyle = Type.caps().copy(color = c.soft, fontSize = 8.5.sp)
    val labelWpx = remember(smallStyle, rows.size) { rows.maxOf { measurer.measure(it.first, smallStyle).size.width } }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    fun labelW(ins: Float) = maxOf(84f * density, labelWpx + 12f * density)
    Column {
        TextBlock(bottom = 6.dp) {
            val d = dates[col]
            Caps(buildString {
                append(d.format(dayFmt)).append(" · ").append(thisWeek[col])
                if (hasLast) append("   vs   ").append(d.minusDays(7).format(dayFmt)).append(" · ").append(last[col])
            }, color = c.accent, size = 9.5.sp, maxLines = 2)
        }
        Box(Modifier.fillMaxWidth().height(headH + rowH * rows.size + footH)
            .semantics {
                contentDescription = rows.joinToString(". ") { "${it.first}: ${it.second.joinToString(", ")} commits per day, total ${it.second.sum()}" }
                stateDescription = "${dates[col].format(dayFmt)}: ${thisWeek[col]}" + if (hasLast) ", the same day a week earlier ${last[col]}" else ""
                customActions = listOf(
                    CustomAccessibilityAction("Next day") { col = (col + 1).coerceAtMost(6); true },
                    CustomAccessibilityAction("Previous day") { col = (col - 1).coerceAtLeast(0); true },
                )
            }
            .pointerInput(a) {
                val ins = Inset.toPx(); val labelW = labelW(ins); val valueW = 44.dp.toPx()
                fun at(x: Float) = ((x - ins - labelW) / ((size.width - 2 * ins - labelW - valueW) / 7f)).toInt().takeIf { x >= ins + labelW && it in 0..6 } ?: -1
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var i = at(down.position.x); if (i >= 0 && i != col) { col = i; tick() }
                    do {
                        val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull() ?: break
                        if (ch.isConsumed) break
                        val drag = ch.position - down.position
                        if (kotlin.math.abs(drag.x) > viewConfiguration.touchSlop && kotlin.math.abs(drag.x) > kotlin.math.abs(drag.y)) ch.consume()
                        i = at(ch.position.x); if (i >= 0 && i != col) { col = i; tick() }
                    } while (ch.pressed)
                }
            }) {
            PaperLayer(Modifier.matchParentSize(), build = {
                val ins = Inset.toPx(); val rh = rowH.toPx(); val hh = headH.toPx(); val labelW = labelW(ins); val valueW = 44.dp.toPx()
                val colW = (size.width - 2 * ins - labelW - valueW) / 7f
                val small = smallStyle
                val full = dates.map { measurer.measure(it.dayOfWeek.name.take(3), small) }
                val initials = full.maxOf { it.size.width } > colW * 0.92f   // big text: M T W T F S S
                for (i in 0 until 7) {
                    val l = if (initials) measurer.measure(dates[i].dayOfWeek.name.take(1), small) else full[i]
                    drawText(l, topLeft = Offset(ins + labelW + colW * (i + 0.5f) - l.size.width / 2f, hh - l.size.height - 8.dp.toPx()))
                }
                rows.forEachIndexed { r, (label, v) ->
                    val cy = hh + rh * (r + 0.5f)
                    val l = measurer.measure(label, small); drawText(l, topLeft = Offset(ins, cy - l.size.height / 2f))
                    for (i in 0 until 7) { val ctr = Offset(ins + labelW + colW * (i + 0.5f), cy); if (v[i] > 0) punch(ctr, min(colW, rh) * (0.10f + 0.34f * sqrt(v[i] / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr) }
                    val t = measurer.measure(v.sum().toString(), Type.value(18.sp).copy(color = c.ink)); drawText(t, topLeft = Offset(size.width - ins - t.size.width, cy - t.size.height / 2f))
                }
            }, overlay = {
                val ins = Inset.toPx(); val rh = rowH.toPx(); val hh = headH.toPx(); val labelW = labelW(ins); val valueW = 44.dp.toPx(); val colW = (size.width - 2 * ins - labelW - valueW) / 7f
                val x = ins + labelW + colW * (col + 0.5f)
                rows.forEachIndexed { r, (_, v) ->
                    with(Reader) { lit(Offset(x, hh + rh * (r + 0.5f)), if (v[col] > 0) min(colW, rh) * (0.10f + 0.34f * sqrt(v[col] / peak.toFloat())) else 1.3.dp.toPx(), c.accent) }
                }
                with(Reader) { pawls(x, hh, hh + rh * rows.size, c.accent, 4.dp, 1.dp) }
            })
        }
        TextBlock(top = 10.dp) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (date in listOfNotNull(dates[col], if (hasLast) dates[col].minusDays(7) else null)) {
                    Box(Modifier.heightIn(min = 48.dp).pressable(label = "Open $date on tape") { onOpenDay(date) },
                        contentAlignment = Alignment.Center) {
                        Caps("READ ${date.format(dayFmt)} →", color = c.accent)
                    }
                }
            }
            Caps(when {
                w.previous == null -> "Last week is not indexed yet"
                w.percent == null -> "${w.thisWeek} this week · none the week before"
                w.percent > 0 -> "Up ${w.percent}% on last week"
                w.percent < 0 -> "Down ${-w.percent}% on last week"
                else -> "Level with last week"
            }, color = c.ink, size = 9.5.sp)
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
