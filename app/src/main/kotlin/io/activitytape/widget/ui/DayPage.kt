package io.activitytape.widget.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.Repository
import io.activitytape.widget.SyncState
import io.activitytape.widget.data.SyncException
import io.activitytape.widget.domain.*
import io.activitytape.widget.sound.MusicBox
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val LONG: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val LONGER = DateTimeFormatter.ofPattern("EEE d MMMM yyyy", Locale.ENGLISH)
internal fun titleOf(d: LocalDate, today: LocalDate): String = d.format(if (d.year == today.year) LONG else LONGER)
/** "today", "yesterday", "Tuesday", "2 December": how a day is named inside a sentence. */
internal fun nameOf(d: LocalDate, today: LocalDate): String = when (today.toEpochDay() - d.toEpochDay()) {
    0L -> "today"; 1L -> "yesterday"; in 2L..6L -> d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
    else -> "${d.dayOfMonth} ${d.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)}"
}

class DayActions(val onPoint: (Commit) -> Unit, val onReason: (LocalDate, String) -> Unit, val onSync: () -> Unit, val onSettings: () -> Unit)

@Composable
fun DayPage(a: Activity, points: Map<LocalDate, Point>, dial: Dial, now: Float, sync: SyncState, music: MusicBox, sound: Boolean, actions: DayActions) {
    val today = a.today; val date = dial.date(today)
    val day = remember(a, date) { a.day(date) }
    val point = points[date]
    val scope = rememberCoroutineScope(); val reduce = LocalReduceMotion.current
    val tick = rememberTick(); val punch = rememberPunch()
    val list = rememberLazyListState()
    var turning by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val present by rememberUpdatedState(now); val activity by rememberUpdatedState(a)

    fun quiet() { job?.cancel(); job = null; music.stop() }
    DisposableEffect(Unit) { onDispose { quiet(); if (dial.playing) dial.rest(dial.date(activity.today), activity.today) } }

    fun step(by: Int) {
        val from = dial.date(today); val to = from.plusDays(by.toLong())
        if (to > today || to < a.earliest) return
        quiet(); tick()
        val start = dial.under(today, present); val rest = dial.restOf(to, today, present)
        if (reduce) { dial.rest(to, today); return }
        // The next day's disc is already turning when it arrives, and it comes round to where it rests.
        var end = rest
        if (by < 0) while (end > start - 240) end -= DAY_MINUTES else while (end < start + 240) end += DAY_MINUTES
        job = scope.launch { try { glide(start, end, 560) { dial.hold(to, today, it) } } finally { dial.rest(to, today) } }
    }

    fun seek(c: Commit) { quiet(); dial.hold(c.day, today, Ist.minuteOfDay(c.epochMs).toFloat()); dial.strike(c); if (sound && music.audible()) music.pluck(Watch.pitch(Ist.minuteOfDay(c.epochMs))) }

    fun play() {
        if (dial.playing) { quiet(); dial.rest(date, today); return }
        quiet()
        val score = Scores.day(day.commits.map { Ist.minuteOfDay(it.epochMs) }, dial.restOf(date, today, present))
        if (score.notes.isEmpty()) return
        job = scope.launch {
            dial.heard = null; dial.playing = true
            try {
                var last = score.beats.first().minute
                // Wound back against the ratchet first, as a music box is.
                if (!reduce) { var click = 0; glide(dial.under(today, present), last, 640) { dial.hold(date, today, it); val k = (it / 90).toInt(); if (k != click) { click = k; tick() } } }
                music.play(score, aloud = sound && music.audible())
                while (true) {
                    val ms = withFrameMillis { music.position() }
                    if (ms < 0) break
                    val m = Scores.at(score, ms).minute
                    Dial.passed(a, date, last, date, m).also { if (it.isNotEmpty()) tick() }.forEach(dial::strike)
                    if (!reduce) dial.hold(date, today, m)
                    last = m
                }
            } finally { music.stop(); if (dial.playing) dial.rest(date, today) }
        }
    }

    val reading = when { dial.playing -> dial.heard; dial.resting -> null; turning -> dial.heard ?: nearest(day, dial.minute); else -> nearest(day, dial.minute) }

    val disc: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier, Alignment.Center) {
            Disc(day, point, dial, today, now, a.known(date), a.countLabel(date), Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                onTurn = { by ->
                    if (!turning) { quiet(); dial.playing = false; dial.heard = null; turning = true }
                    val before = dial.date(today)
                    val hit = dial.turn(by, activity, activity.earliest, present)
                    hit.takeLast(5).forEach(dial::strike)
                    if (hit.isNotEmpty() || dial.date(today) != before) tick()
                    if (sound && hit.isNotEmpty() && music.audible()) hit.takeLast(3).forEach { music.pluck(Watch.pitch(Ist.minuteOfDay(it.epochMs)), if (hit.size > 1) 0.5f else 0.8f) }
                },
                onHold = { quiet(); if (dial.playing) dial.hold(date, today, dial.under(today, present)); dial.playing = false },
                onRelease = { turning = false; val d = dial.date(today); if (kotlin.math.abs(dial.minute - dial.restOf(d, today, present)) < 4f) dial.rest(d, today) },
                onHub = ::play, onStep = ::step, onSeek = ::seek)
            GlyphButton(if (dial.playing) Glyph.STOP else Glyph.PLAY, if (dial.playing) "Stop" else "Play the day", Modifier.align(Alignment.TopStart).padding(start = 6.dp), enabled = day.count > 0, onClick = ::play)
            if (date == today && dial.resting) {
                val running = sync is SyncState.Running
                val spin = if (running && !reduce) rememberInfiniteTransition(label = "sync").animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "sync").value else 0f
                GlyphButton(Glyph.REFRESH, if (running) "Reading GitHub" else "Read GitHub again. Last read ${lastRead(a)}.", Modifier.align(Alignment.TopEnd).padding(end = 6.dp), enabled = !running, turn = spin, onClick = actions.onSync)
            } else GlyphButton(Glyph.NOW, "Back to today", Modifier.align(Alignment.TopEnd).padding(end = 6.dp)) { quiet(); tick(); dial.rest(today, today) }
            GlyphButton(Glyph.BACK, "Previous day", Modifier.align(Alignment.BottomStart).padding(start = 6.dp), enabled = date > a.earliest) { step(-1) }
            GlyphButton(Glyph.FORTH, "Next day", Modifier.align(Alignment.BottomEnd).padding(end = 6.dp), enabled = date < today) { step(1) }
        }
    }
    val words: LazyListScope.() -> Unit = {
        item("voice") {
            Voice(a, date, day, point, reading, Modifier.fillMaxWidth().padding(horizontal = Inset).padding(top = 10.dp, bottom = 8.dp),
                onPoint = { punch(); actions.onPoint(it) }, onReason = { actions.onReason(date, it) }, open = leftOpen(a, points).takeIf { date == today && day.count == 0 }) { step(-1) }
        }
        items(day.commits, key = { it.key }) { c -> CommitRow(c, clock(c.epochMs), marked = c.key == point?.key, lit = c.key == reading?.key) { punch(); actions.onPoint(c) } }
        if (a.isQuiet(date) || (date == today && day.count == 0)) {
            val earlier = a.latestBefore(date, 6)
            if (earlier.isNotEmpty()) item("before") { Txt("Before that", Type.title(19.sp), Modifier.fillMaxWidth().padding(horizontal = Inset).padding(top = 12.dp, bottom = 4.dp).semantics { heading() }) }
            items(earlier, key = { "e" + it.key }) { c -> CommitRow(c, "${whenLabel(c.day, today)}, ${clock(c.epochMs)}", marked = false, lit = false, onPoint = null) }
        }
        item("end") { Spacer(Modifier.height(20.dp)) }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight * 1.05f) Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Title(titleOf(date, today), notice(a, sync), actions.onSettings)
                disc(Modifier.weight(1f).aspectRatio(1f, matchHeightConstraintsFirst = true).align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), list, content = words)
        } else {
            // On a short screen the disc gives up some of its width, so the question is never below the fold.
            val wide = minOf(maxWidth, maxHeight * 0.60f, 520.dp)
            LazyColumn(Modifier.fillMaxSize(), list, horizontalAlignment = Alignment.CenterHorizontally) {
                item("title") { Title(titleOf(date, today), notice(a, sync), actions.onSettings) }
                item("disc") { disc(Modifier.width(wide)) }
                words()
            }
        }
    }
}

@Composable
internal fun Title(text: String, notice: String?, onSettings: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(start = Inset, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(text, Type.title(23.sp), Modifier.semantics { heading() }, maxLines = 2)
            if (notice != null) Txt(notice, Type.label(), Modifier.padding(top = 2.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = LocalPrint.current.soft)
        }
        if (onSettings != null) GlyphButton(Glyph.TUNE, "Settings", onClick = onSettings)
    }
}

private fun lastRead(a: Activity): String {
    val at = a.snapshot.fetchedMs; val label = whenLabel(Ist.day(at), a.today)
    return (if (label.isEmpty()) "" else "${if (label == "Yesterday") "yesterday" else label}, ") + clock(at)
}

/** Said only when what is on screen may not be the whole truth. */
private fun notice(a: Activity, sync: SyncState): String? = when {
    sync is SyncState.Failed && sync.kind == SyncException.Kind.OFFLINE -> "No connection. Last read ${lastRead(a)}."
    sync is SyncState.Failed && sync.kind == SyncException.Kind.RATE_LIMITED -> "GitHub asked for a pause. Last read ${lastRead(a)}."
    sync is SyncState.Failed -> "${sync.message}. Last read ${lastRead(a)}."
    sync is SyncState.Running -> null
    Ist.day(a.snapshot.fetchedMs) != a.today -> "Last read ${lastRead(a)}."
    a.snapshot.partial -> "GitHub did not return everything. Some days are incomplete."
    else -> null
}

/**
 * The words under the disc. They ask the day's one question; once it has an answer they are the answer; and while the disc is
 * being turned or played they read out whatever is passing the comb.
 */
@Composable
private fun Voice(a: Activity, date: LocalDate, day: Day, point: Point?, reading: Commit?, modifier: Modifier, onPoint: (Commit) -> Unit, onReason: (String) -> Unit, open: LocalDate?, onOpen: () -> Unit) {
    val c = LocalPrint.current; val today = a.today; val name = nameOf(date, today)
    Column(modifier.heightIn(min = 104.dp)) {
        when {
            reading != null -> Row {
                Column(Modifier.weight(1f)) {
                    Txt("${clock(reading.epochMs)}  ${reading.shortRepo}", Type.code(), color = c.soft, maxLines = 1)
                    Spacer(Modifier.height(3.dp))
                    Txt(reading.message.ifEmpty { "(no message)" }, Type.title(), maxLines = 3)
                    if (reading.key == point?.key) Reason(point, onReason)
                }
                PointMark(reading.key == point?.key, if (reading.key == point?.key) "Not the point of $name" else "Make this the point of $name", Modifier.offset(x = Inset - 8.dp)) { onPoint(reading) }
            }
            point != null -> {
                Txt("The point of $name", Type.label(15.sp), color = c.soft)
                Spacer(Modifier.height(3.dp))
                Txt(point.message.ifEmpty { "(no message)" }, Type.voice(26.sp), Modifier.semantics { heading() }, maxLines = 5)
                Reason(point, onReason)
            }
            day.count > 0 -> {
                Txt("What was the point of $name?", Type.voice(), Modifier.semantics { heading() })
                Spacer(Modifier.height(6.dp))
                Txt(if (a.known(date)) "Fill the ring beside one commit." else "Fill the ring beside one commit. This day may still be missing some.", Type.body(), color = c.soft)
            }
            !a.known(date) -> {
                Txt("Not read yet", Type.voice()); Spacer(Modifier.height(6.dp))
                Txt(if (date == today) "Punctum has not looked at today." else "Punctum has not seen this day, so it cannot say whether it was quiet.", Type.body(), color = c.soft)
            }
            date == today -> {
                Txt("Nothing yet today", Type.voice()); Spacer(Modifier.height(6.dp))
                val run = a.streak
                Txt(if (run.current > 1) "${run.current}${if (run.capped) "+" else ""} days in a row up to yesterday." else "The disc is blank until the first commit.", Type.body(), color = c.soft)
            }
            else -> { Txt("A rest", Type.voice()); Spacer(Modifier.height(6.dp)); Txt("No commits on ${date.format(LONG)}. Music needs those too.", Type.body(), color = c.soft) }
        }
        // A day often ends after midnight, and the question should not leave with it.
        if (open != null && reading == null) Box(Modifier.heightIn(min = 48.dp).pressable(onClick = onOpen), Alignment.CenterStart) {
            Txt("What was the point of ${nameOf(open, today)}?", Type.strong(16.sp).copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
        }
    }
}

/** A sentence of why, if there is one to give. */
@Composable
private fun Reason(point: Point, onReason: (String) -> Unit) {
    val c = LocalPrint.current
    var editing by rememberSaveable(point.key) { mutableStateOf(false) }
    var text by rememberSaveable(point.key) { mutableStateOf(point.note) }
    if (editing) {
        val focus = remember { FocusRequester() }; val whole = remember { BringIntoViewRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        // The keyboard rises over the page; the buttons go with the words, not under it.
        val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
        LaunchedEffect(keyboard, text) { whole.bringIntoView() }
        fun save() { onReason(text); editing = false }
        Column(Modifier.bringIntoViewRequester(whole).padding(bottom = 8.dp)) {
            Field(text, { text = it.take(Repository.REASON) }, "Why did it matter?", Modifier.focusRequester(focus), prose = true, onDone = ::save)
            Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { PillButton("Keep", onClick = ::save); PillButton("Cancel", filled = false) { text = point.note; editing = false } }
        }
    } else Box(Modifier.heightIn(min = 48.dp).pressable(label = if (point.note.isEmpty()) "Say why it mattered" else "Why: ${point.note}. Edit.") { text = point.note; editing = true }, Alignment.CenterStart) {
        if (point.note.isEmpty()) Txt("Say why it mattered", Type.strong(16.sp).copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline), color = c.ink)
        else Txt(point.note, Type.body(17.sp), color = c.ink)
    }
}

@Composable
internal fun CommitRow(c: Commit, time: String, marked: Boolean, lit: Boolean, onPoint: (() -> Unit)?) {
    val p = LocalPrint.current; val uri = LocalUriHandler.current
    Row(Modifier.fillMaxWidth().padding(start = Inset, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).heightIn(min = 56.dp).pressable(label = "$time, ${c.shortRepo}: ${c.message}", action = "Open on GitHub") { uri.openExternal(c.url) }.padding(vertical = 7.dp)) {
            Txt("$time  ${c.shortRepo}", Type.code(13.5.sp), color = if (lit) p.ink else p.soft, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Txt(c.message.ifEmpty { "(no message)" }, if (lit || marked) Type.title(17.sp) else Type.strong(), maxLines = 3)
        }
        if (onPoint != null) PointMark(marked, if (marked) "The point of the day. Take the mark back." else "Make this the point of the day", onClick = onPoint) else Spacer(Modifier.width(12.dp))
    }
}
