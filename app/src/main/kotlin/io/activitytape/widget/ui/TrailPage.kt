package io.activitytape.widget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.domain.*
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetBottom = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
private val DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).withZone(Ist.ZONE)

/** The three difficulties are three hole sizes, whatever the file calls them. Anything unrecognised is read as medium. */
internal fun difficultyRank(d: String): Int = when (d.lowercase()) { "easy" -> 0; "hard" -> 2; else -> 1 }

/**
 * Progress read from the account's public Deep-ML repository (`progress.json`). Reached only when that file was found.
 *
 * Every solved problem is one hole in a punched card: a row for each topic, a hole for each problem, its size the problem's
 * difficulty. Progress is a pattern you can see fill up, and a hole read with a finger names the problem.
 */
@Composable
fun TrailPage(learning: Learning, today: java.time.LocalDate, bottomInset: Dp, stale: Boolean) {
    val c = LocalColors.current
    val stats = remember(learning, today) { LearningStats(learning, today) }
    val uri = LocalUriHandler.current
    val last30 = remember(stats) { stats.lastDays(30) }
    var kind by rememberSaveable(learning.repo) { mutableStateOf<String?>(null) }
    val tick = rememberTick()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper).padding(horizontal = 24.dp).padding(top = 22.dp, bottom = 8.dp)) {
                Caps(if (stale) "CACHED · ${learning.repo.uppercase()}" else learning.repo.uppercase(), color = if (stale) c.accent else c.soft)
                Row(verticalAlignment = Alignment.Bottom) {
                    Txt(stats.total.toString(), Type.numeral(with(LocalDensity.current) { (if (stats.total >= 1000) 58.dp else if (stats.total >= 100) 84.dp else 120.dp).toSp() }))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.padding(bottom = 20.dp)) {
                        Caps("SOLVED", color = c.ink.copy(alpha = 0.8f))
                        Spacer(Modifier.height(4.dp))
                        Txt("%.1f a day".format(Locale.ENGLISH, stats.pace), Type.data(11.5.sp), color = c.soft)
                    }
                }
            }
        }
        item {
            // Momentum: the last thirty days, with the streak as a number only when there is one.
            Section("") {
                MiniTape(last30)
                if (stats.streak > 0) TextBlock(top = 8.dp) { Caps("${stats.streak}-DAY STREAK", color = c.accent) }
            }
        }
        if (stats.byKind.size > 1) item {
            TextBlock(top = 18.dp, bottom = 4.dp) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice("ALL", kind == null) { tick(); kind = null }
                    stats.byKind.keys.forEach { k -> Choice(k.uppercase(), kind == k) { tick(); kind = if (kind == k) null else k } }
                }
            }
        }
        item { Card(stats, kind) { url -> uri.openExternal(url, learning = true) } }
        item { TextBlock(top = 22.dp, bottom = 4.dp) { Caps("RECENT", size = 9.5.sp) } }
        items(stats.items.take(8)) { it ->
            Row(Modifier.fillMaxWidth().background(c.paper).pressable(enabled = safeLink(it.url, learning = true), label = "${it.title}, ${it.difficulty}. Opens on Deep-ML.") { uri.openExternal(it.url, learning = true) }.padding(horizontal = 24.dp, vertical = 11.dp), verticalAlignment = Alignment.Top) {
                Txt(DATE.format(Instant.ofEpochMilli(it.solvedMs)), Type.data(12.sp), Modifier.widthIn(min = 52.dp).padding(top = 2.dp, end = 8.dp), color = c.soft)
                Column(Modifier.weight(1f)) {
                    Caps("${it.category} · ${it.difficulty}", color = c.accent, size = 9.sp)
                    Spacer(Modifier.height(2.dp)); Txt(it.title, Type.body(15.sp), maxLines = 2)
                }
            }
        }
        item { TextBlock(Modifier.clip(SheetBottom), top = 24.dp) {} }
    }
}

@Composable
private fun MiniTape(values: IntArray) {
    val c = LocalColors.current; val peak = max(1, values.max())
    Box(Modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = "Problems solved per day over the last ${values.size} days: ${values.joinToString(", ")}" }) {
        PaperLayer(Modifier.matchParentSize(), build = {
            val ins = Inset.toPx(); val colW = (size.width - 2 * ins) / values.size
            values.forEachIndexed { i, n ->
                val ctr = Offset(ins + colW * (i + 0.5f), size.height / 2)
                if (n > 0) punch(ctr, min(colW, size.height) * (0.14f + 0.34f * sqrt(n / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr)
            }
        })
    }
}

/** One line of the card: the items it holds, and whether it begins its topic (and so carries the topic's name). */
private class Line(val topic: String, val first: Boolean, val items: List<LearningItem>, val top: Float)

private class Layout(val lines: List<Line>, val height: Float, val perLine: Int)

private fun layoutCard(items: List<LearningItem>, perLine: Int, lineH: Float, gap: Float): Layout {
    val byTopic = items.groupBy { it.category }.entries.sortedWith(compareByDescending<Map.Entry<String, List<LearningItem>>> { it.value.size }.thenBy { it.key })
    var y = 0f
    val lines = ArrayList<Line>()
    for ((topic, list) in byTopic) {
        val sorted = list.sortedBy { it.solvedMs }
        sorted.chunked(perLine).forEachIndexed { i, chunk -> lines += Line(topic, i == 0, chunk, y); y += lineH }
        y += gap
    }
    return Layout(lines, y, perLine)
}

@Composable
private fun Card(stats: LearningStats, kind: String?, onOpen: (String) -> Unit) {
    val c = LocalColors.current
    val measurer = rememberTextMeasurer()
    val tick = rememberTick()
    val items = remember(stats, kind) { if (kind == null) stats.items else stats.items.filter { it.kind == kind } }
    var picked by remember(items) { mutableStateOf<LearningItem?>(null) }
    val d = LocalDensity.current
    val lineH = with(d) { 22.dp.toPx() }; val gap = with(d) { 12.dp.toPx() }
    val labelW = with(d) { 108.dp.toPx() * fontScale.coerceIn(1f, 1.6f) }; val ins = with(d) { Inset.toPx() }
    val slot = with(d) { 11.dp.toPx() }
    var width by remember { mutableFloatStateOf(0f) }
    val perLine = if (width <= 0f) 12 else ((width - 2 * ins - labelW) / slot).toInt().coerceIn(6, 40)
    val layout = remember(items, perLine) { layoutCard(items, perLine, lineH, gap) }
    fun at(o: Offset): LearningItem? {
        val line = layout.lines.lastOrNull { it.top <= o.y } ?: return null
        if (o.y > line.top + lineH) return null
        val i = ((o.x - ins - labelW) / slot).toInt()
        return line.items.getOrNull(i)?.takeIf { o.x >= ins + labelW }
    }
    Column {
        TextBlock(top = 18.dp, bottom = 8.dp) {
            // The default reading is the key to the card: three hole sizes. A touched hole replaces it with the problem.
            val p = picked
            if (p == null) Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Canvas(Modifier.width(150.dp).height(22.dp).semantics { contentDescription = "Hole size shows difficulty: small is easy, medium, large is hard." }) {
                    val u = 9.dp.toPx()
                    for (k in 0..2) {
                        val cx = 12.dp.toPx() + k * 44.dp.toPx()
                        drawCircle(c.ink, u * (0.2f + 0.12f * k) * 1.5f, Offset(cx, size.height / 2))
                    }
                }
                Caps("EASY · MEDIUM · HARD", color = c.soft, size = 8.5.sp, maxLines = 2)
            } else Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).pressable(enabled = safeLink(p.url, learning = true), label = "${p.title}. Opens on Deep-ML.") { onOpen(p.url) }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Caps("${p.category} · ${p.difficulty} · ${DATE.format(Instant.ofEpochMilli(p.solvedMs))}", color = c.accent, size = 9.sp, maxLines = 1)
                    Spacer(Modifier.height(2.dp)); Txt(p.title, Type.body(14.sp), maxLines = 2)
                }
                Caps("OPEN →", color = c.accent)
            }
        }
        Box(Modifier.fillMaxWidth().height(with(d) { (layout.height).toDp() })
            .onSizeChanged { width = it.width.toFloat() }
            .semantics { contentDescription = "Solved problems by topic: ${layout.lines.filter { it.first }.joinToString(", ") { l -> "${l.topic} ${items.count { it.category == l.topic }}" }}" }
            .pointerInput(layout) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var cur = at(down.position); if (cur != null && cur != picked) { picked = cur; tick() }
                    do {
                        val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull() ?: break
                        if (ch.isConsumed) break
                        val drag = ch.position - down.position
                        if (abs(drag.x) > viewConfiguration.touchSlop && abs(drag.x) > abs(drag.y)) ch.consume()
                        cur = at(ch.position); if (cur != null && cur != picked) { picked = cur; tick() }
                    } while (ch.pressed)
                }
            }) {
            PaperLayer(Modifier.matchParentSize(), build = {
                val st = Type.bodyMedium(13.sp).copy(color = c.ink)
                val countStyle = Type.caps().copy(color = c.soft, fontSize = 9.sp)
                val u = min(slot, lineH)
                for (line in layout.lines) {
                    val cy = line.top + lineH / 2
                    if (line.first) {
                        val l = measurer.measure(line.topic, st, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
                            constraints = androidx.compose.ui.unit.Constraints(maxWidth = (labelW - 8.dp.toPx()).toInt().coerceAtLeast(1)))
                        drawText(l, topLeft = Offset(ins, cy - l.size.height / 2f))
                    }
                    line.items.forEachIndexed { i, it ->
                        punch(Offset(ins + labelW + slot * (i + 0.5f), cy), u * (0.2f + 0.12f * difficultyRank(it.difficulty)))
                    }
                    // the slots the topic has not filled yet stay as faint dimples
                    for (i in line.items.size until layout.perLine) drawCircle(c.ink.copy(alpha = 0.10f), 0.8.dp.toPx(), Offset(ins + labelW + slot * (i + 0.5f), cy))
                }
                // each topic's count sits at the end of its first line
                for (line in layout.lines) if (line.first) {
                    val n = items.count { it.category == line.topic }
                    val l = measurer.measure(n.toString(), countStyle)
                    drawText(l, topLeft = Offset(size.width - ins - l.size.width, line.top + lineH / 2 - l.size.height / 2f))
                }
            }, overlay = {
                val p = picked
                if (p != null) for (line in layout.lines) {
                    val i = line.items.indexOf(p); if (i < 0) continue
                    val x = ins + labelW + slot * (i + 0.5f); val cy = line.top + lineH / 2
                    with(Reader) { lit(Offset(x, cy), min(slot, lineH) * (0.2f + 0.12f * difficultyRank(p.difficulty)), c.accent); pawls(x, line.top + 1.dp.toPx(), line.top + lineH - 1.dp.toPx(), c.accent, 3.dp, 0.dp) }
                }
            })
        }
    }
}
