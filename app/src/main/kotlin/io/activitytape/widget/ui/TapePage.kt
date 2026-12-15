package io.activitytape.widget.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.ui.text.drawText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import io.activitytape.widget.SyncState
import io.activitytape.widget.data.SyncException
import io.activitytape.widget.domain.*
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val DATELINE = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val SHORT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist.ZONE)

private val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetBottom = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)

@Composable
fun TapePage(
    activity: Activity?, sync: SyncState, login: String, selected: LocalDate, arrivals: Int,
    onSelect: (LocalDate) -> Unit, onRetry: () -> Unit, bottomInset: Dp,
) {
    val c = LocalColors.current
    if (activity == null) { EmptySheet(sync, login, onRetry); return }

    var live by remember { mutableStateOf<LocalDate?>(null) }
    var window by rememberSaveable { mutableIntStateOf(30) }
    val day = activity.day(selected)
    val uri = LocalUriHandler.current
    val tick = rememberTick()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item("hero") {
            Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper)) {
                Banner(sync, activity)
                Hero(
                    activity = activity, dayProvider = { live ?: selected }, window = window,
                    onCycleWindow = { window = when (window) { 30 -> 60; 60 -> 90; else -> 30 } },
                    onStep = { delta -> val d = selected.plusDays(delta.toLong()); if (!d.isAfter(activity.today) && !d.isBefore(activity.first)) { tick(); onSelect(d) } },
                )
            }
        }
        item("tape") {
            TapeScrubber(activity, window, selected, onScrub = { live = it }, onSettle = { live = null; onSelect(it) }, arrival = arrivals)
        }
        item("ledger") { Ledger(activity) }
        item("dayhead") {
            Column(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 22.dp, bottom = 6.dp)) {
                val repos = day.commits.map { it.repo }.toSet().size
                Caps(if (day.count == 0) "NOTHING PUNCHED" else "${day.count} ${if (day.count == 1) "COMMIT" else "COMMITS"} · $repos ${if (repos == 1) "REPOSITORY" else "REPOSITORIES"}")
            }
        }
        if (day.commits.isEmpty()) {
            item("quiet") {
                Column(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 6.dp, bottom = 18.dp)) {
                    Txt(if (selected == activity.today) "Nothing punched yet today." else "A quiet day.", Type.headline(26.sp))
                    Spacer(Modifier.height(6.dp))
                    val s = activity.streak
                    Txt(when {
                        selected != activity.today -> "No indexed commits on ${selected.format(SHORT)}."
                        s.current > 0 -> "Your ${s.current}-day streak is alive until midnight IST."
                        else -> "A commit today starts a new streak."
                    }, Type.body(), color = c.soft)
                }
            }
        } else {
            items(day.commits, key = { it.key }) { cm ->
                CommitRow(cm) { uri.openUri(cm.url) }
            }
        }
        item("foot") {
            Column(Modifier.fillMaxWidth().clip(SheetBottom).background(c.paper).padding(24.dp)) {
                Footnote(activity)
            }
        }
    }
}

@Composable
private fun Banner(sync: SyncState, a: Activity) {
    val c = LocalColors.current
    val text = when {
        sync is SyncState.Running -> "SYNCING WITH GITHUB…"
        sync is SyncState.Failed -> (if (sync.kind == SyncException.Kind.OFFLINE) "OFFLINE" else "SYNC FAILED") + " · SHOWING ${HM.format(Instant.ofEpochMilli(a.snapshot.fetchedMs))}"
        a.snapshot.partial -> "RECENT WINDOW INCOMPLETE · COUNTS MAY BE LOW"
        else -> null
    } ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (sync is SyncState.Failed) c.accent else c.soft))
        Spacer(Modifier.width(8.dp))
        Caps(text, color = if (sync is SyncState.Failed) c.accent else c.soft, size = 9.5.sp)
    }
}

/**
 * The date, the big numeral and its caption, drawn in one canvas. The day is read only in the draw phase, so dragging
 * across the tape (which changes it up to sixty times a second) costs a redraw and nothing else: no recomposition, no
 * measure pass. Text layouts are cached by the measurer, so a number is laid out once.
 */
@Composable
private fun Hero(activity: Activity, dayProvider: () -> LocalDate, window: Int, onCycleWindow: () -> Unit, onStep: (Int) -> Unit) {
    val c = LocalColors.current
    val reduce = LocalReduceMotion.current
    val density = LocalDensity.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 96)
    val numSize = with(density) { 132.dp.toSp() }
    val kick = remember { androidx.compose.animation.core.Animatable(1f) }
    var dir by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    val dateStyle = Type.caps().copy(color = c.ink.copy(alpha = 0.75f))
    val capStyle = Type.caps().copy(color = c.ink.copy(alpha = 0.8f))
    val rangeStyle = Type.data(12.sp).copy(color = c.soft)

    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight().drawBehind {
                val t = measurer.measure(dayProvider().format(DATELINE).uppercase(), dateStyle, maxLines = 1)
                drawText(t, topLeft = Offset(0f, (size.height - t.size.height) / 2f))
            })
            Box(Modifier.heightIn(min = 48.dp).pressable(label = "Tape range: $window days. Tap to change.", onClick = onCycleWindow).padding(start = 12.dp), contentAlignment = Alignment.CenterEnd) {
                Caps("${minOf(window, activity.coverageDays)} DAYS ↔", color = c.accent)
            }
        }
        Box(
            Modifier.fillMaxWidth().height(140.dp)
                .pointerInput(activity.today) {
                    var acc = 0f
                    detectHorizontalDragGestures(onDragStart = { acc = 0f }, onDragEnd = { acc = 0f }) { change, dx ->
                        change.consume(); acc += dx
                        val step = 56.dp.toPx()
                        // dragging right brings earlier days, like pulling the tape through
                        val delta = if (acc > step) -1 else if (acc < -step) 1 else 0
                        if (delta != 0) {
                            acc = 0f
                            dir = delta; onStep(delta)
                            if (!reduce) scope.launch { kick.snapTo(0f); kick.animateTo(1f, tween(240)) }
                        }
                    }
                }
                .semantics { val d = dayProvider(); contentDescription = "${d.format(DATELINE)}: ${activity.count(d)} commits. Swipe sideways to change day." }
                .drawBehind {
                    val d = dayProvider(); val n = activity.count(d); val dayData = activity.day(d)
                    val k = kick.value
                    val num = measurer.measure(n.toString(), Type.numeral(numSize, light = n == 0).copy(color = c.ink), maxLines = 1)
                    val slide = dir * (1f - k) * 28.dp.toPx()
                    drawText(num, topLeft = Offset(0f, size.height - num.size.height.toFloat() + slide), alpha = if (k < 1f) 0.25f + 0.75f * k else 1f)
                    val x = num.size.width + 14.dp.toPx()
                    val range = measurer.measure(
                        if (dayData.commits.isEmpty()) "none indexed" else "${HM.format(Instant.ofEpochMilli(dayData.commits.last().epochMs))} – ${HM.format(Instant.ofEpochMilli(dayData.commits.first().epochMs))}", rangeStyle)
                    val cap = measurer.measure(if (d == activity.today) "COMMITS TODAY" else "COMMITS", capStyle)
                    val baseY = size.height - 22.dp.toPx()
                    drawText(range, topLeft = Offset(x, baseY - range.size.height))
                    drawText(cap, topLeft = Offset(x, baseY - range.size.height - 4.dp.toPx() - cap.size.height))
                },
        )
    }
}

@Composable
private fun Ledger(a: Activity) {
    val c = LocalColors.current
    val w = a.week; val s = a.streak; val pr = a.snapshot.pulls
    Row(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LedgerCell("7 DAYS", w.thisWeek.toString(), w.percent?.let { (if (it >= 0) "+" else "−") + abs(it) + "%" } ?: if (w.previous == null) "building" else "new", Modifier.weight(1f))
        LedgerCell(if (a.covers(30)) "30 DAYS" else "${a.coverageDays} DAYS", a.sum(minOf(30, a.coverageDays)).toString(), "${a.activeDays(minOf(30, a.coverageDays))} active", Modifier.weight(1f))
        LedgerCell("STREAK", "${s.current}${if (s.capped && s.current > 0) "+" else ""}", if (s.aliveToday) "alive today" else if (s.current > 0) "ends at midnight" else "best ${s.longest}", Modifier.weight(1f))
        LedgerCell("PRS 30D", if (pr == null || pr.merged30 < 0) "—" else pr.merged30.toString(), if (pr == null || pr.open < 0) "merged" else "${pr.open} open", Modifier.weight(1f))
    }
}

@Composable
private fun LedgerCell(label: String, value: String, sub: String, modifier: Modifier) {
    val c = LocalColors.current
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = "$label: $value, $sub${if (label == "7 DAYS") " versus the previous seven days" else if (label.startsWith("PRS")) " pull requests merged in the last thirty days" else ""}" }) {
        Caps(label, size = 10.sp)
        Spacer(Modifier.height(4.dp))
        Txt(value, Type.value(25.sp), maxLines = 1)
        Txt(sub, Type.data(10.5.sp), color = c.soft, maxLines = 2)
    }
}

@Composable
private fun CommitRow(cm: Commit, onClick: () -> Unit) {
    val c = LocalColors.current
    Row(
        Modifier.fillMaxWidth().background(c.paper).pressable(role = Role.Button, label = "${HM.format(Instant.ofEpochMilli(cm.epochMs))}, ${cm.shortRepo}: ${cm.message}. Opens on GitHub.", onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Txt(HM.format(Instant.ofEpochMilli(cm.epochMs)), Type.data(12.sp), Modifier.width(52.dp).padding(top = 2.dp), color = c.soft)
        Column(Modifier.weight(1f)) {
            Caps(cm.shortRepo, color = c.accent, size = 9.5.sp)
            Spacer(Modifier.height(2.dp))
            Txt(cm.message.ifEmpty { "(no message)" }, Type.body(15.sp), maxLines = 3)
        }
    }
}

@Composable
private fun Footnote(a: Activity) {
    val c = LocalColors.current
    val target = io.activitytape.widget.data.SyncEngine.TARGET_DAYS
    Caps("HOW THESE NUMBERS ARE MADE", size = 8.5.sp)
    Spacer(Modifier.height(6.dp))
    Txt("Commits are authored on default branches of public repositories, as indexed by GitHub search, and grouped by day in Indian Standard Time. They are not the contribution graph on your profile.", Type.data(11.sp), color = c.soft)
    if (a.coverageDays < target) {
        Spacer(Modifier.height(10.dp))
        Txt("History indexed: ${a.coverageDays} of $target days. Older days are added in the background.", Type.data(11.sp), color = c.accent)
    }
}

/** First run, loading and failure without any cached data. */
@Composable
private fun EmptySheet(sync: SyncState, login: String, onRetry: () -> Unit) {
    val c = LocalColors.current
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper).padding(28.dp).padding(top = 8.dp, bottom = 40.dp)) {
            when (sync) {
                is SyncState.Failed -> {
                    Caps(if (sync.kind == SyncException.Kind.OFFLINE) "OFFLINE" else "COULD NOT SYNC", color = c.accent)
                    Spacer(Modifier.height(10.dp))
                    Txt(if (sync.kind == SyncException.Kind.OFFLINE) "No connection to GitHub." else if (sync.kind == SyncException.Kind.RATE_LIMITED) "GitHub asked us to slow down." else sync.message, Type.headline(30.sp))
                    Spacer(Modifier.height(10.dp))
                    Txt(if (sync.kind == SyncException.Kind.NOT_FOUND) "There is no public account called “$login”. Check the spelling in settings." else "Nothing has been cached yet. Punctum reads public GitHub activity only; no sign-in is needed.", Type.body(), color = c.soft)
                    Spacer(Modifier.height(22.dp))
                    PunchButton("TRY AGAIN", onClick = onRetry)
                }
                else -> {
                    Caps("FIRST SYNC", color = c.soft)
                    Spacer(Modifier.height(10.dp))
                    Txt("Feeding the tape…", Type.headline(32.sp))
                    Spacer(Modifier.height(8.dp))
                    Txt("Reading ${login}’s public commits from the last 30 days. Older history follows quietly in the background.", Type.body(), color = c.soft)
                    Spacer(Modifier.height(26.dp))
                    PunchingDots(Modifier.fillMaxWidth(0.6f))
                }
            }
        }
    }
}
