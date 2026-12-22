package io.activitytape.widget.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.domain.*
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun PointsPage(a: Activity, points: Map<LocalDate, Point>, onOpen: (LocalDate) -> Unit) {
    val c = LocalPrint.current; val press = LocalPress.current; val today = a.today; val uri = LocalUriHandler.current
    val all = remember(points) { points.values.sortedByDescending { it.day } }
    var span by rememberSaveable { mutableStateOf<Span?>(null) }
    LazyColumn(Modifier.fillMaxSize()) {
        item("head") {
            Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Txt(when (all.size) { 0 -> "One commit a day"; 1 -> "1 point so far"; else -> "${all.size} points so far" }, Type.voice(), Modifier.padding(horizontal = Inset).semantics { heading() })
                Spacer(Modifier.height(6.dp))
                Txt(if (all.isEmpty()) "At the end of a day, mark the one commit that was the point of it. They gather here, and they stay after the history behind them has gone." else "Kept on this phone, even after the history behind them has gone.",
                    Type.body(), Modifier.padding(horizontal = Inset), color = c.soft)
                Week(a, points, onOpen)
            }
        }
        item("tell") {
            Column(Modifier.fillMaxWidth().padding(horizontal = Inset).padding(top = 20.dp, bottom = 24.dp)) {
                Txt("Tell someone what you did", Type.title(20.sp), Modifier.semantics { heading() })
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in Span.entries) Choice(if (s == Span.MONTH) today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) else s.title, span == s) { span = if (span == s) null else s }
                }
                span?.let { s -> Recapped(remember(a, points, s) { Recap.text(a, points, s) }) }
            }
        }
        var month = -1
        for (p in all) {
            val m = p.day.year * 12 + p.day.monthValue; val print = press[p.day.monthValue]
            if (m != month) { month = m; item("m$m") { MonthHead(p.day, today, print, "") } }
            item(p.day.toEpochDay()) { Slip(p, print) { if (p.day >= a.earliest) onOpen(p.day) else uri.openExternal(p.url) } }
        }
    }
}

/** The last seven days: which have an answer, which are still asking, and which were rests. */
@Composable
private fun Week(a: Activity, points: Map<LocalDate, Point>, onOpen: (LocalDate) -> Unit) {
    val c = LocalPrint.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(top = 14.dp)) {
        for (ago in 6 downTo 0) {
            val d = a.today.minusDays(ago.toLong()); val n = a.count(d); val marked = points[d] != null; val known = a.known(d)
            val said = "${d.format(LONG)}: ${if (marked) "has its point" else if (n > 0) "${spokenCount(a.countLabel(d))}, no point yet" else if (known) "a rest" else "not read yet"}"
            Column(Modifier.weight(1f).heightIn(min = 64.dp).pressable(enabled = d >= a.earliest, label = said, action = "Open this day") { onOpen(d) }, Arrangement.Center, Alignment.CenterHorizontally) {
                Canvas(Modifier.size(26.dp)) {
                    val r = 9.5.dp.toPx()
                    when {
                        marked -> punctum(center, r, 1f, c.ink, c.spot)
                        n > 0 -> punctum(center, r, 0f, c.ink, c.spot)
                        known -> drawCircle(c.ink, 1.8.dp.toPx())
                        else -> drawCircle(c.ink, r, style = Stroke(1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx()))))
                    }
                }
                Txt(if (ago == 0) "Today" else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), Type.label(13.sp), Modifier.padding(top = 3.dp), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Recapped(text: String) {
    val context = LocalContext.current; val c = LocalPrint.current
    var copied by remember(text) { mutableStateOf(false) }
    SelectionContainer { Txt(text, Type.body(), Modifier.fillMaxWidth().padding(top = 16.dp)) }
    Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
        PillButton(if (copied) "Copied" else "Copy", glyph = Glyph.COPY) {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Punctum", text)); copied = true
        }
        PillButton("Share", filled = false, glyph = Glyph.SHARE) { shareText(context, text) }
    }
    Spacer(Modifier.height(2.dp)); Txt("Written from your commit messages, word for word.", Type.label(13.sp), Modifier.padding(top = 8.dp), color = c.soft)
}

internal fun shareText(context: Context, text: String) {
    try { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) } catch (_: android.content.ActivityNotFoundException) { }
}

@Composable
private fun Slip(p: Point, print: Print, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(print.strip).pressable(action = "Open this day", onClick = onOpen).semantics { contentDescription = "${p.day.format(LONG)}: ${p.message}. ${p.note} ${p.shortRepo}" }
        .padding(horizontal = Inset, vertical = 14.dp), Arrangement.spacedBy(18.dp)) {
        Box(Modifier.width(66.dp).padding(top = 4.dp), Alignment.TopStart) { PrickedNumber("${p.day.dayOfMonth}", 44.dp, color = print.hole) }
        Column(Modifier.weight(1f)) {
            Txt(p.message.ifEmpty { "(no message)" }, Type.title(20.sp), color = print.hole, maxLines = 4)
            if (p.note.isNotEmpty()) Txt(p.note, Type.body(), Modifier.padding(top = 3.dp), color = print.hole)
            Txt(p.shortRepo, Type.code(13.5.sp), Modifier.padding(top = 4.dp), color = print.rolled, maxLines = 1)
        }
    }
}
