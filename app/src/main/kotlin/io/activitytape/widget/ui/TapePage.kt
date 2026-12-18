package io.activitytape.widget.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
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
    onSelect: (LocalDate) -> Unit, onRetry: () -> Unit, bottomInset: Dp, onLogin: (String) -> Unit = {}, manual: Boolean = false, hidden: Int = 0,
    pass: Int = 0,
) {
    val c = LocalColors.current
    if (login.isEmpty()) { Welcome(onLogin); return }
    if (activity == null) { EmptySheet(sync, login, manual, onRetry); return }

    var live by remember { mutableStateOf<LocalDate?>(null) }
    var window by rememberSaveable { mutableIntStateOf(30) }
    val length = window.toLong()
    val end = tapeEnd(activity.today, selected, window)
    val start = end.minusDays(length - 1)
    val limit = activity.today.minusDays(179)
    val day = activity.day(selected)
    var unfolded by rememberSaveable(login) { mutableStateOf(false) }
    // The interval being read belongs to one day; moving to another day puts the whole day back.
    var pickedTrack by rememberSaveable(login) { mutableIntStateOf(-1) }
    var pickedFor by rememberSaveable(login) { mutableLongStateOf(Long.MIN_VALUE) }
    val track = if (pickedFor == selected.toEpochDay()) pickedTrack else -1
    fun readTrack(date: LocalDate, t: Int) { pickedTrack = t; pickedFor = date.toEpochDay() }
    val visible = remember(day, track) { if (track < 0) day.commits else day.commits.filter { trackOf(it.hour) == track } }
    val uri = LocalUriHandler.current
    val tick = rememberTick()
    // Read only while drawing, so it must keep one identity: a new lambda per recomposition would rebuild the hero's layouts.
    val settled by rememberUpdatedState(selected)
    val shown = remember { { live ?: settled } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item("hero") {
            Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper)) {
                Banner(sync, activity, hidden)
                Hero(
                    activity = activity, settled = selected, dayProvider = shown, window = window,
                    unfolded = unfolded,
                    onOpen = { tick(); unfolded = !unfolded; readTrack(selected, -1) },
                    onCycleWindow = {
                        window = when (window) { 30 -> 60; 60 -> 90; else -> 30 }
                    },
                    onStep = { delta -> val d = selected.plusDays(delta.toLong()); if (!d.isAfter(activity.today) && d >= limit) { tick(); onSelect(d) } },
                )
            }
        }
        item("tape") {
            TapeScrubber(activity, window, selected, end, onScrub = { live = it }, onSettle = { live = null; onSelect(it) }, arrival = arrivals, pass = pass,
                track = track, onTrack = { d, t -> readTrack(d, t) })
        }
        item("transport") {
            Row(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                @Composable fun stop(title: String, label: String, enabled: Boolean, target: LocalDate) {
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).pressable(enabled, label = label) { tick(); onSelect(target) },
                        contentAlignment = Alignment.Center) {
                        Caps(title, color = if (enabled) c.accent else c.soft, maxLines = 2)
                    }
                }
                stop("← OLDER", "Previous $window days", start > limit && start > activity.earliest, start.minusDays(1))
                if (selected != activity.today) stop("TODAY", "Return to today", true, activity.today)
                else Spacer(Modifier.weight(1f))
                stop("NEWER →", "Next $window days", end < activity.today, end.plusDays(length))
            }
        }
        item("ledger") {
            if (unfolded) DayReader(day, track, activity.known(selected)) {
                tick()
                readTrack(selected, if (track == it) -1 else it)
            } else if (selected == activity.today) Ledger(activity)
            else if (!activity.known(selected) && visible.isNotEmpty()) TextBlock(top = 8.dp) {
                Caps("Incomplete day · indexed rows only", color = c.ink, maxLines = 2)
            }
        }
        item("dayhead") {
            Row(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 14.dp, bottom = 2.dp).heightIn(min = if (track >= 0) 48.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                val repos = remember(visible) { visible.map { it.shortRepo }.distinct() }
                val more = if (activity.known(selected)) "" else "+"
                Caps(when {
                    track >= 0 && visible.isEmpty() && !activity.known(selected) -> "INTERVAL NOT VERIFIED"
                    track >= 0 -> "${"%02d–%02d".format(Locale.ENGLISH, track * 3, track * 3 + 3)} · ${visible.size}$more ${if (visible.size == 1) "COMMIT" else "COMMITS"}"
                    visible.isEmpty() -> ""
                    else -> repos.joinToString(" · ")
                }, Modifier.weight(1f), color = if (track >= 0) c.accent else c.soft, maxLines = 2)
                if (track >= 0) Box(Modifier.heightIn(min = 48.dp).pressable(label = "Show the whole day") { tick(); readTrack(selected, -1) }.padding(start = 16.dp), contentAlignment = Alignment.CenterEnd) {
                    Caps("ALL DAY ✕", color = c.accent)
                }
            }
        }
        if (visible.isEmpty() && (!activity.known(selected) || track >= 0)) {
            item("unread") {
                TextBlock(top = 8.dp, bottom = 12.dp) {
                    Txt(if (!activity.known(selected)) "Not fully read yet." else "Nothing in this interval.", Type.body())
                }
            }
        } else if (visible.isEmpty()) {
            item("quiet") {
                Column(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 6.dp, bottom = 18.dp)) {
                    Txt(if (selected == activity.today) "Nothing punched yet today." else "A quiet day.", Type.headline(26.sp))
                    Spacer(Modifier.height(6.dp))
                    val s = activity.streak
                    val earlier = activity.latestBefore(selected, 1).firstOrNull()?.day
                    if (earlier != null && earlier >= limit) {
                        Box(Modifier.heightIn(min = 48.dp).pressable(label = "Read previous active day $earlier") { onSelect(earlier) },
                            contentAlignment = Alignment.CenterStart) {
                            Caps("← READ ${earlier.format(SHORT)}", color = c.accent)
                        }
                    }
                    if (selected == activity.today) Txt(when {
                        s.current > 0 -> "Your ${s.current}-day streak is alive until midnight IST."
                        else -> "A commit today starts a new streak."
                    }, Type.body(), color = c.soft)
                }
            }
        } else {
            items(visible, key = { it.key }) { cm ->
                CommitRow(cm) { uri.openExternal(cm.url) }
            }
        }
        item("foot") {
            Column(Modifier.fillMaxWidth().clip(SheetBottom).background(c.paper).padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 22.dp)) {
                Progress(activity)
            }
        }
    }
}

@Composable
private fun Banner(sync: SyncState, a: Activity, hidden: Int) {
    val c = LocalColors.current
    val text = when {
        sync is SyncState.Running -> "READING GITHUB"
        sync is SyncState.Failed -> (if (sync.kind == SyncException.Kind.OFFLINE) "OFFLINE" else "SYNC FAILED") + " · ${whenLabel(Ist.day(a.snapshot.fetchedMs), a.today).let { if (it.isEmpty()) "" else "$it " }}${HM.format(Instant.ofEpochMilli(a.snapshot.fetchedMs))}"
        a.snapshot.partial -> "PARTIAL HISTORY"
        !a.known(a.today) -> "TODAY NOT READ YET"
        hidden > 0 -> "$hidden HIDDEN"
        else -> null
    } ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        val warn = sync is SyncState.Failed
        androidx.compose.foundation.Canvas(Modifier.size(10.dp)) {
            if (sync is SyncState.Running) drawCircle(c.accent, size.width / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))))
            else if (warn || a.snapshot.partial || !a.known(a.today)) drawCircle(c.accent, size.width / 2)
            else drawCircle(c.soft, size.width / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
        }
        Spacer(Modifier.width(8.dp))
        Caps(text, color = if (warn) c.accent else c.soft, size = 9.5.sp, maxLines = 2)
    }
}

/**
 * The date, the big numeral and its caption, drawn in one canvas. The day is read only in the draw phase, so dragging
 * across the tape (which changes it up to sixty times a second) costs a redraw and nothing else: no recomposition, no
 * measure pass. Text layouts are cached by the measurer, so a number is laid out once.
 */
@Composable
private fun Hero(activity: Activity, settled: LocalDate, dayProvider: () -> LocalDate, window: Int, unfolded: Boolean, onOpen: () -> Unit, onCycleWindow: () -> Unit, onStep: (Int) -> Unit) {
    val c = LocalColors.current
    val reduce = LocalReduceMotion.current
    val density = LocalDensity.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 96)
    val numSize = with(density) { 132.dp.toSp() }
    val stepDay by rememberUpdatedState(onStep)
    val kick = remember { androidx.compose.animation.core.Animatable(1f) }
    var dir by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    val dateStyle = remember(c) { Type.caps().copy(color = c.ink.copy(alpha = 0.75f)) }
    val capStyle = remember(c) { Type.caps().copy(color = c.ink.copy(alpha = 0.8f)) }
    val rangeStyle = remember(c) { Type.data(12.sp).copy(color = c.soft) }
    // Draw caches are rebuilt only when what they draw changes, not on every recomposition.
    val dateArt = remember(dayProvider, measurer, dateStyle) {
        Modifier.drawWithCache {
            val dates = mutableMapOf<LocalDate, TextLayoutResult>()
            onDrawBehind {
                val date = dayProvider()
                val t = dates.getOrPut(date) {
                    val full = measurer.measure(date.format(DATELINE).uppercase(), dateStyle, maxLines = 1)
                    if (full.size.width <= size.width) full else measurer.measure(date.format(SHORT).uppercase(), dateStyle,
                        maxLines = 1, constraints = Constraints(maxWidth = size.width.toInt()))
                }
                drawText(t, topLeft = Offset(0f, (size.height - t.size.height) / 2f))
            }
        }
    }

    val numberArt = remember(activity, unfolded, c, numSize, measurer, capStyle, rangeStyle, dayProvider, kick) {
        Modifier.drawWithCache {
            // A scrub revisits the same days. Cache within this draw node so a resize,
            // new snapshot, font or palette discards all dependent layouts together.
            class Print(val num: TextLayoutResult, val caption: TextLayoutResult, val range: TextLayoutResult)
            val marks = mutableMapOf<LocalDate, Print>()
            val gap = 14.dp.toPx()
            val chevron = 18.dp.toPx()
            val available = size.width - gap
            val limit = minOf(size.width * 0.57f, available - chevron).coerceAtLeast(1f)
            fun prepare(d: LocalDate): Print {
                val value = activity.countLabel(d)
                val commits = activity.day(d).commits
                fun figure(scale: Float) = measurer.measure(value,
                    Type.numeral(numSize * scale, light = commits.isEmpty()).copy(color = c.ink), maxLines = 1)
                val full = figure(1f)
                val num = if (full.size.width > limit) figure(limit / full.size.width) else full
                val remaining = Constraints(maxWidth = (available - num.size.width).toInt().coerceAtLeast(1))
                fun time(commit: Commit) = HM.format(Instant.ofEpochMilli(commit.epochMs))
                val times = when (commits.size) {
                    0 -> if (activity.known(d)) "none indexed" else "not verified"
                    1 -> time(commits.first())
                    else -> "${time(commits.last())} – ${time(commits.first())}"
                }
                val range = measurer.measure(times, rangeStyle, constraints = remaining, maxLines = 2)
                val caption = if (commits.size == 1) "COMMIT" else "COMMITS"
                val cap = measurer.measure(if (d == activity.today) "$caption TODAY" else caption,
                    capStyle, constraints = remaining, maxLines = 2)
                return Print(num, cap, range)
            }
            onDrawBehind {
                val d = dayProvider()
                val mark = marks.getOrPut(d) { prepare(d) }
                val k = kick.value
                val slide = dir * (1f - k) * 20.dp.toPx()
                drawText(mark.num, topLeft = Offset(0f, size.height - mark.num.size.height + slide), alpha = 0.25f + 0.75f * k)
                val x = mark.num.size.width + gap
                val y = size.height - 30.dp.toPx()
                // The reader opens downwards: the chevron says so and turns over when it is open.
                val cy = y + 14.dp.toPx(); val s = 5.dp.toPx(); val dirn = if (unfolded) -1f else 1f
                drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(x, cy - s * 0.5f * dirn); lineTo(x + s, cy + s * 0.5f * dirn); lineTo(x + 2 * s, cy - s * 0.5f * dirn) }, c.accent,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawText(mark.range, topLeft = Offset(x, y - mark.range.size.height))
                drawText(mark.caption, topLeft = Offset(x, y - mark.range.size.height - 4.dp.toPx() - mark.caption.size.height))
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight().then(dateArt))
            Box(Modifier.heightIn(min = 48.dp).pressable(label = "Tape range: $window days. Tap to change.", onClick = onCycleWindow).padding(start = 12.dp), contentAlignment = Alignment.CenterEnd) {
                Caps("${dayCount(window).uppercase()} ↔", color = c.accent)
            }
        }
        Box(
            Modifier.fillMaxWidth().height(if (density.fontScale > 1.5f) 176.dp else 140.dp)
                .pointerInput(activity.today) {
                    var acc = 0f
                    detectHorizontalDragGestures(onDragStart = { acc = 0f }, onDragEnd = { acc = 0f }) { change, dx ->
                        change.consume(); acc += dx
                        val step = 56.dp.toPx()
                        // dragging right brings earlier days, like pulling the tape through
                        val delta = if (acc > step) -1 else if (acc < -step) 1 else 0
                        if (delta != 0) {
                            acc = 0f
                            dir = delta; stepDay(delta)
                            if (!reduce) scope.launch { kick.snapTo(0f); kick.animateTo(1f, tween(240)) }
                        }
                    }
                }
                .pressable(onClick = onOpen)
                .semantics {
                    val d = settled
                    contentDescription = "${d.format(DATELINE)}: ${spokenCount(activity.countLabel(d))}. " +
                        if (unfolded) "Hide the eight intervals" else "Show the eight intervals of this day"
                }
                .then(numberArt),
        )
    }
}

/** The selected day laid on its side: eight holes, one per three hours. Touch one to read just those commits. */
@Composable
private fun DayReader(day: Day, track: Int, complete: Boolean, onPick: (Int) -> Unit) {
    val c = LocalColors.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val reduce = LocalReduceMotion.current
    fun interval(i: Int) = "%02d–%02d".format(Locale.ENGLISH, i * 3, i * 3 + 3)
    // Each hole is cut a beat after the one before it, left to right, as a punch would.
    val cut = remember(day) { androidx.compose.animation.core.Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(day) { if (!reduce) { cut.snapTo(0f); cut.animateTo(1f, tween(520)) } }
    Box(Modifier.fillMaxWidth().height(86.dp)) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
            val w = size.width / TRACKS
            val st = Type.caps().copy(color = c.soft, fontSize = 9.sp)
            drawRect(c.paper)
            for (i in 0 until TRACKS) {
                val n = day.perTrack[i]
                val ctr = Offset(w * (i + 0.5f), 30.dp.toPx())
                if (n == 0 && !complete) drawLine(c.soft, ctr - Offset(0f, 4.dp.toPx()), ctr + Offset(0f, 4.dp.toPx()), 1.dp.toPx())
                else if (n == 0) drawCircle(c.ink.copy(alpha = 0.16f), 1.6.dp.toPx(), ctr)
                else {
                    val k = ((cut.value * (TRACKS + 2) - i) / 2f).coerceIn(0f, 1f)
                    val r = holeRadius(22.dp.toPx(), n) * (if (k < 1f) 1.25f * k else 1f)
                    drawCircle(androidx.compose.ui.graphics.Color.Black, r, ctr, blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                    if (track == i) drawCircle(c.accent, r, ctr)
                }
                val l = measurer.measure("%02d".format(Locale.ENGLISH, i * 3), if (track == i) st.copy(color = c.accent) else st)
                drawText(l, topLeft = Offset(ctr.x - l.size.width / 2f, 58.dp.toPx()))
            }
            if (track >= 0) with(Reader) { pawls(w * (track + 0.5f), 4.dp.toPx(), 56.dp.toPx(), c.accent, 4.dp, 0.dp) }
        }
        Row(Modifier.matchParentSize()) {
            for (i in 0 until TRACKS) {
                val value = if (complete) "${day.perTrack[i]}" else if (day.perTrack[i] == 0) "—" else "${day.perTrack[i]}+"
                Box(Modifier.weight(1f).fillMaxHeight().semantics { selected = i == track }
                    .pressable(label = "${interval(i)} IST, ${spokenCount(value)}") { onPick(i) })
            }
        }
    }
}

@Composable
private fun Ledger(a: Activity) {
    val c = LocalColors.current
    if (!a.known(a.today)) {
        TextBlock(top = 12.dp) { Txt("Totals will return after a complete sync.", Type.data(), color = c.soft) }
        return
    }
    val w = a.week; val s = a.streak; val pr = a.snapshot.pulls
    val large = LocalDensity.current.fontScale > 1.2f
    FlowRow(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 10.dp),
        maxItemsInEachRow = if (large) 2 else 4,
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LedgerCell("7 DAYS", if (a.covers(7)) w.thisWeek.toString() else "—", w.percent?.let { (if (it >= 0) "+" else "−") + abs(it) + "%" } ?: if (w.previous == null) "building" else "new", Modifier.weight(1f))
        LedgerCell(if (a.covers(30)) "30 DAYS" else dayCount(a.coverageDays).uppercase(), a.sum(minOf(30, a.coverageDays)).toString(), "${a.activeDays(minOf(30, a.coverageDays))} active", Modifier.weight(1f))
        LedgerCell("STREAK", "${s.current}${if (s.capped && s.current > 0) "+" else ""}", if (s.aliveToday) "alive today" else if (s.current > 0) "ends tonight" else "best ${s.longest}${if (s.longestCapped) "+" else ""}", Modifier.weight(1f))
        LedgerCell("PRS 30D", if (pr == null || pr.merged30 < 0) "—" else pr.merged30.toString(), if (a.snapshot.pullsStale) "cached" else if (pr == null || pr.open < 0) "merged" else "${pr.open} open", Modifier.weight(1f))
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
        Txt(HM.format(Instant.ofEpochMilli(cm.epochMs)), Type.data(12.sp), Modifier.widthIn(min = 52.dp).padding(top = 2.dp, end = 8.dp), color = c.soft)
        Column(Modifier.weight(1f)) {
            Caps(cm.shortRepo, color = c.accent, size = 9.5.sp)
            Spacer(Modifier.height(2.dp))
            Txt(cm.message.ifEmpty { "(no message)" }, Type.body(15.sp), maxLines = 3)
        }
    }
}

/** How much of the history has been read, as the tape would show it: a row of holes, the unread part still blank. */
@Composable
private fun Progress(a: Activity) {
    val c = LocalColors.current
    val target = io.activitytape.widget.data.SyncEngine.TARGET_DAYS
    if (a.verifiedDays >= target) return
    val share = a.verifiedDays.toFloat() / target
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "${a.verifiedDays} of $target days read. Older days appear as they are read." },
        verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Canvas(Modifier.weight(1f).height(14.dp)) {
            val n = 30; val gap = size.width / n
            for (i in 0 until n) {
                val on = (i + 0.5f) / n <= share
                if (on) drawCircle(c.ink, gap * 0.26f, Offset(gap * (i + 0.5f), size.height / 2)) else drawCircle(c.ink.copy(alpha = 0.2f), gap * 0.1f, Offset(gap * (i + 0.5f), size.height / 2))
            }
        }
        Spacer(Modifier.width(12.dp))
        Caps("${a.verifiedDays}/$target", color = c.soft, size = 9.5.sp)
    }
}

/** First run: nothing is read until a GitHub account has been named. The paper shows what will happen to it. */
@Composable
private fun Welcome(onLogin: (String) -> Unit) {
    val c = LocalColors.current
    var name by remember { mutableStateOf("") }
    val valid = io.activitytape.widget.data.Settings.validLogin(name)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
        Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper).padding(horizontal = 28.dp).padding(top = 34.dp, bottom = 18.dp)) {
            Txt("Whose commits?", Type.headline(36.sp))
        }
        TapeFeed(Feed.FEEDING, height = 124.dp)
        Column(Modifier.fillMaxWidth().clip(SheetBottom).background(c.paper).padding(horizontal = 28.dp).padding(top = 12.dp, bottom = 32.dp)) {
            Field(name, { name = it.trim() }, "GitHub username", valid || name.isEmpty())
            Spacer(Modifier.height(20.dp))
            PunchButton("START", enabled = valid, filled = valid) { onLogin(name) }
        }
    }
}

/** Loading and failure without any cached data. Each state is told by the paper itself first. */
@Composable
private fun EmptySheet(sync: SyncState, login: String, manual: Boolean, onRetry: () -> Unit) {
    val c = LocalColors.current
    val failed = sync as? SyncState.Failed
    val feed = when {
        failed == null -> if (manual && sync == SyncState.Idle) Feed.BLANK else Feed.FEEDING
        failed.kind == SyncException.Kind.OFFLINE -> Feed.CUT
        failed.kind == SyncException.Kind.RATE_LIMITED -> Feed.PAUSED
        else -> Feed.BLANK
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper).padding(horizontal = 28.dp).padding(top = 34.dp, bottom = 18.dp)) {
            Txt(when {
                failed == null && manual && sync == SyncState.Idle -> "@$login"
                failed == null -> "Reading @$login"
                failed.kind == SyncException.Kind.OFFLINE -> "No connection"
                failed.kind == SyncException.Kind.RATE_LIMITED -> "One moment"
                failed.kind == SyncException.Kind.NOT_FOUND -> "No one called “$login”"
                else -> failed.message
            }, Type.headline(32.sp))
        }
        TapeFeed(feed, height = 124.dp)
        Column(Modifier.fillMaxWidth().clip(SheetBottom).background(c.paper).padding(horizontal = 28.dp).padding(top = 14.dp, bottom = 32.dp)) {
            when {
                failed != null && failed.kind == SyncException.Kind.NOT_FOUND -> Caps("CHECK THE SPELLING IN SETTINGS", color = c.soft, maxLines = 2)
                failed != null -> PunchButton("TRY AGAIN", onClick = onRetry)
                manual && sync == SyncState.Idle -> PunchButton("LOAD", onClick = onRetry)
                else -> Caps("FIRST READ · 30 DAYS", color = c.soft)
            }
        }
    }
}
