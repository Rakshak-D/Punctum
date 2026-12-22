package io.activitytape.widget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.art.Stocks
import io.activitytape.widget.domain.*
import io.activitytape.widget.sound.MusicBox
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private val GutterL = 46.dp
private val GutterR = 48.dp
/** Where the search and the repositories stand in the list, after the words and the comb. */
private const val FILTERS = 2
/** How many days "play" runs through. */
private const val PLAYED = 30

private fun number(n: Int) = "%,d".format(Locale.ENGLISH, n)
private fun commits(n: Int) = if (n == 1) "1 commit" else "${number(n)} commits"

@Composable
fun RollPage(a: Activity, points: Map<LocalDate, Point>, learning: Learning?, monthly: Boolean, hidden: Set<String>, music: MusicBox, sound: Boolean, onHide: (String) -> Unit, onShowAll: () -> Unit, onOpen: (LocalDate) -> Unit) {
    val c = LocalPrint.current; val press = LocalPress.current; val reduce = LocalReduceMotion.current
    val tick = rememberTick(); val scope = rememberCoroutineScope(); val list = rememberLazyListState()
    var repo by rememberSaveable { mutableStateOf<String?>(null) }
    var watch by rememberSaveable { mutableStateOf<Int?>(null) }
    var words by rememberSaveable { mutableStateOf("") }
    var seeking by rememberSaveable { mutableStateOf(false) }
    var solving by rememberSaveable { mutableStateOf(false) }
    val solves = solving && learning != null
    val solved = remember(learning) { learning?.let(Roll::solved).orEmpty() }
    val byDay = remember(solved) { solved.groupBy { it.day } }
    val search = remember(repo, words, watch, seeking) { Search(repo, if (seeking) words else "", watch) }
    val listing = search.hasWords || solves
    val rows = remember(a, search, solves, byDay) { if (solves) Roll.rows(a, search, { byDay[it].orEmpty() }, onlyAnswers = true) else Roll.rows(a, search) }
    val pool = remember(a, solves, solved) { if (solves) solved else a.allCommits }

    // ---------- listening to the last month ----------
    var playing by remember { mutableStateOf<LocalDate?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun quiet() { job?.cancel(); job = null; music.stop(); playing = null }
    DisposableEffect(Unit) { onDispose { quiet() } }
    val heads = 4     // items above the first month
    val index = remember(rows, listing) { var i = heads; var month = -1; buildMap { for (r in rows) { val m = r.date.year * 12 + r.date.monthValue; if (m != month) { month = m; i++ }; put(r.date, i); i += 1 + if (listing) r.lit.size else 0 } } }
    fun play() {
        if (playing != null) { quiet(); return }
        quiet()
        val days = (PLAYED - 1 downTo 0).map { a.today.minusDays(it.toLong()) }.dropWhile { it < a.earliest }
        val lit = rows.associate { it.date to it.lit }
        val score = Scores.days(days.map { d -> lit[d].orEmpty().map { Ist.minuteOfDay(it.epochMs) } })
        job = scope.launch {
            try {
                music.play(score, aloud = sound && music.audible())
                while (true) {
                    val ms = withFrameMillis { music.position() }; if (ms < 0) break
                    val d = days[Scores.at(score, ms).day]
                    if (d != playing) {
                        playing = d; if (!lit[d].isNullOrEmpty()) tick()
                        index[d]?.let { i -> launch { val lift = -list.layoutInfo.viewportSize.height / 3; if (reduce) list.scrollToItem(i, lift) else list.animateScrollToItem(i, lift) } }
                    }
                }
            } finally { music.stop(); playing = null }
        }
    }

    fun only(r: String?) { quiet(); tick(); repo = r }

    // Someone looking for words needs the answers in sight, so the field goes to the top and stays clear of the keyboard.
    LaunchedEffect(seeking) { if (seeking) { if (reduce) list.scrollToItem(FILTERS) else list.animateScrollToItem(FILTERS) } }

    LazyColumn(Modifier.fillMaxSize(), list) {
        item("head") {
            Column(Modifier.fillMaxWidth().padding(horizontal = Inset).padding(top = 14.dp)) {
                Txt(remember(a, solves) { if (solves) solvedHeadline(solved.size) else headline(a) }, Type.voice(), Modifier.semantics { heading() })
                Spacer(Modifier.height(6.dp))
                Txt(remember(a, solves, learning) { if (solves) solvedStory(learning, a.today) else story(a) }, Type.body(), color = c.soft)
            }
        }
        item("comb") {
            CombChart(pool, watch, Modifier.padding(top = 14.dp)) { w ->
                quiet(); tick(); watch = if (w == watch) null else w
                // The comb answers with the scale of the watch that was touched.
                if (watch != null && sound && music.audible()) music.play(Score((0 until TINES).map { Note(it * 130, Watch.pitch(w * WATCH_MINUTES + it * WATCH_MINUTES / TINES + 1), 0.8f) }, listOf(Beat(0, 0, 0f)), 2600), aloud = true)
            }
        }
        item("filters") {
            Column {
                if (seeking) Row(Modifier.fillMaxWidth().padding(start = Inset, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { if (words.isEmpty()) focus.requestFocus() }
                    Field(words, { words = it.take(60) }, "Words in a commit", Modifier.weight(1f).focusRequester(focus), prose = true)
                    GlyphButton(Glyph.CLOSE, "Close search") { seeking = false; words = "" }
                }
                val repos = remember(a, solves, solved) { if (solves) solved.groupingBy { it.repo }.eachCount().toList().sortedByDescending { it.second } else a.repos(a.rollDays).map { it.repo to it.count } }
                LazyRow(Modifier.fillMaxWidth().padding(top = 10.dp), contentPadding = PaddingValues(horizontal = Inset), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!seeking) item("search") { GlyphButton(Glyph.SEARCH, "Search commits", Modifier.offset(x = (-12).dp)) { quiet(); seeking = true } }
                    item("all") { Choice("Everything", repo == null) { only(null) } }
                    if (learning != null) item("solved") { Choice("Deep-ML", solves, detail = "${solved.size}", role = Role.Checkbox) { quiet(); tick(); solving = !solving; repo = null } }
                    items(repos, key = { it.first }) { (name, n) -> Choice(name.substringAfter('/'), repo == name, detail = "$n") { only(if (repo == name) null else name) } }
                }
            }
        }
        item("about") {
            Column(Modifier.fillMaxWidth().padding(horizontal = Inset).padding(top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp)) {
                val answers = rows.sumOf { it.lit.size }
                watch?.let { w -> val n = pool.count { trackOf(it.hour) == w }; Txt("${Watch.entries[w].hours}, the watch of ${Watch.entries[w].raga}: ${if (solves) "$n solved" else commits(n)}, ${percent(n, pool.size)}.", Type.strong(16.sp)) }
                val r = repo
                if (search.hasWords) Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(if (answers == 0) "Nothing has those words in the ${dayCount(a.coverageDays)} read so far." else "${if (solves) "$answers solved" else commits(answers)} with those words.", Type.strong(16.sp), Modifier.weight(1f))
                    if (answers > 0) GlyphButton(if (playing != null) Glyph.STOP else Glyph.PLAY, if (playing != null) "Stop" else "Play these over 30 days", Modifier.offset(x = 13.dp), onClick = ::play)
                } else {
                    if (r != null && !solves) AboutRepo(a, r) { quiet(); onHide(r); repo = null }
                    PillButton(if (playing != null) "Stop" else if (search.active) "Play these over 30 days" else "Play the last 30 days", glyph = if (playing != null) Glyph.STOP else Glyph.PLAY, onClick = ::play)
                }
                if (hidden.isNotEmpty()) Box(Modifier.heightIn(min = 48.dp).pressable(onClick = onShowAll), Alignment.CenterStart) {
                    Txt("${hidden.size} ${if (hidden.size == 1) "repository is" else "repositories are"} hidden. Show ${if (hidden.size == 1) "it" else "them"}.", Type.strong(16.sp).copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
                }
            }
        }
        var month = -1
        for (r in rows) {
            val m = r.date.year * 12 + r.date.monthValue; val print = press[r.date.monthValue]
            if (m != month) {
                month = m
                val inMonth = rows.filter { it.date.year == r.date.year && it.date.monthValue == r.date.monthValue }.sumOf { it.lit.size }
                item("m$m") { MonthHead(r.date, a.today, print, "${if (solves) "$inMonth solved" else commits(inMonth)}${if (monthly) " on ${Stocks.of(r.date.monthValue).title} paper" else ""}") }
            }
            item(r.date.toEpochDay()) { DayStrip(a, r, points[r.date], print, solves, search.active, playing == r.date) { quiet(); onOpen(r.date) } }
            if (listing) items(r.lit, key = { "${r.date}/${it.key}" }) { hit -> Answer(hit, print, solves, learning) }
        }
        item("end") {
            Txt("The roll begins here, ${a.earliest.format(LONG)}.", Type.body(15.sp), Modifier.fillMaxWidth().background(press[a.earliest.monthValue].strip).padding(horizontal = Inset, vertical = 22.dp), color = press[a.earliest.monthValue].hole)
        }
    }
}

private fun percent(n: Int, of: Int) = "${(n * 100.0 / of.coerceAtLeast(1)).roundToInt()}%"

/** When the work happens, said the way a person would. */
internal fun headline(a: Activity): String {
    val r = a.rhythm(); if (r.total == 0) return "Nothing on the roll yet"
    val (block, n) = r.peakBlock(); val share = n.toDouble() / r.total
    return when { r.total < 10 || share < 0.2 -> "At all hours"; share >= 0.34 -> "Mostly ${Watch.entries[block].phrase}"; else -> "Most often ${Watch.entries[block].phrase}" }
}

internal fun story(a: Activity): String = buildString {
    append(commits(a.total)).append(" in ").append(dayCount(a.coverageDays)).append('.')
    val s = a.streak
    if (s.current > 1) { append(" ").append(s.current).append(if (s.capped) "+" else "").append(" days in a row"); if (s.longest > s.current) append(", ").append(s.longest).append(if (s.longestCapped) "+" else "").append(" at the longest"); append('.') }
    else if (s.longest > 1) append(" The longest run was ").append(s.longest).append(if (s.longestCapped) "+" else "").append(" days.")
    val w = a.week
    if (a.covers(7)) { append(' ').append(number(w.thisWeek)).append(" in the last seven"); w.percent?.let { append(if (it > 0) ", up $it% on the seven before" else if (it < 0) ", down ${-it}% on the seven before" else ", the same as the seven before") }; append('.') }
    a.busiestDay()?.let { append(" The fullest day lately was ").append(it.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)).append(' ').append(it.date.dayOfMonth).append(if (it.date.month == a.today.month) "" else " " + it.date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)).append(", with ").append(it.count).append('.') }
    a.snapshot.pulls?.let { p -> if (p.merged30 >= 0) append(" ").append(p.merged30).append(if (p.merged30 == 1) " pull request" else " pull requests").append(" merged in 30 days").append(if (p.open > 0) ", ${p.open} still open." else ".") }
}

private fun solvedHeadline(n: Int) = if (n == 1) "1 problem solved" else "${number(n)} problems solved"
private fun solvedStory(l: Learning, today: LocalDate): String {
    val s = LearningStats(l, today); val run = s.streak
    return "On Deep-ML, over ${dayCount(s.activeDays)}." + (if (run > 1) " $run days in a row." else "") + s.byCategory.take(3).joinToString(prefix = " Most in ", postfix = ".") { "${it.first} (${it.second})" }
}

/** Twenty-four teeth, one for each hour, hanging over the same hours of the roll below. Each touch takes a watch of three. */
@Composable
private fun CombChart(pool: List<Commit>, watch: Int?, modifier: Modifier, onWatch: (Int) -> Unit) {
    val c = LocalPrint.current; val measurer = rememberTextMeasurer(); val density = LocalDensity.current
    val hours = remember(pool) { IntArray(24).also { h -> pool.forEach { h[it.hour]++ } } }
    val labels = remember(measurer, density) { List(5) { measurer.measure("%02d".format(it * 6), Type.code(12.sp)) } }
    val labelH = with(density) { labels.maxOf { it.size.height }.toDp() }
    val pick by rememberUpdatedState(onWatch)
    Box(modifier.fillMaxWidth().height(74.dp + labelH)) {
        Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures { p -> val l = GutterL.toPx(); val w = size.width - l - GutterR.toPx(); val i = ((p.x - l) / w * 8).toInt(); if (p.x >= l && i in 0..7) pick(i) }
        }) {
            val l = GutterL.toPx(); val w = size.width - l - GutterR.toPx(); val step = w / 24; val most = max(1, hours.max())
            val top = 5.dp.toPx(); val room = 62.dp.toPx()
            drawRect(c.ink, Offset(l, 0f), Size(w, top))
            for (h in 0 until 24) {
                val tall = 3.dp.toPx() + room * hours[h] / most
                val on = watch == null || h / 3 == watch
                drawRoundRect(c.ink.copy(alpha = if (on) 1f else 0.32f), Offset(l + step * h + step * 0.2f, 0f), Size(step * 0.6f, top + tall), CornerRadius(step * 0.12f))
            }
            labels.forEachIndexed { i, t -> drawText(t, c.soft, Offset(l + w * i / 4 - t.size.width / 2f, size.height - t.size.height)) }
        }
        // Eight targets a finger can hit, and a screen reader can name.
        Row(Modifier.fillMaxSize().padding(start = GutterL, end = GutterR)) {
            for (w in 0 until 8) {
                val n = hours[w * 3] + hours[w * 3 + 1] + hours[w * 3 + 2]
                Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "${Watch.entries[w].hours}: ${commits(n)}"; selected = watch == w; role = Role.RadioButton; onClick("Show only this watch") { pick(w); true } })
            }
        }
    }
}

@Composable
private fun AboutRepo(a: Activity, repo: String, onHide: () -> Unit) {
    val c = LocalPrint.current; val uri = LocalUriHandler.current
    val stat = remember(a, repo) { a.repos(a.rollDays).firstOrNull { it.repo == repo } } ?: return
    val meta = remember(a, repo) { a.snapshot.repos.firstOrNull { it.fullName.equals(repo, true) } }
    Column(Modifier.fillMaxWidth()) {
        Txt(stat.short, Type.title())
        if (!meta?.description.isNullOrBlank()) { Spacer(Modifier.height(2.dp)); Txt(meta.description, Type.body(), maxLines = 3) }
        val last = Ist.day(stat.lastMs)
        Txt(listOfNotNull(stat.language.ifBlank { null }, "${commits(stat.count)} on ${dayCount(stat.activeDays)}", "last ${nameOf(last, a.today)}").joinToString(", ") + ".", Type.body(15.sp), Modifier.padding(top = 4.dp), color = c.soft)
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
            PillButton("On GitHub", filled = false, glyph = Glyph.OUT) { uri.openExternal("https://github.com/$repo") }
            PillButton("Leave it out", filled = false, onClick = onHide)
        }
    }
}

@Composable
internal fun MonthHead(date: LocalDate, today: LocalDate, p: Print, detail: String) =
    Column(Modifier.fillMaxWidth().background(p.strip).padding(horizontal = Inset).padding(top = 18.dp, bottom = 8.dp).semantics(mergeDescendants = true) { heading() }) {
        Txt(date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + if (date.year == today.year) "" else " ${date.year}", Type.voice(26.sp), color = p.hole)
        if (detail.isNotEmpty()) Txt(detail, Type.body(15.sp), color = p.rolled)
    }

/** One day of the roll: midnight to midnight, a hole for each commit at its own minute. */
@Composable
private fun DayStrip(a: Activity, r: RollRow, point: Point?, p: Print, solves: Boolean, searching: Boolean, playing: Boolean, onOpen: () -> Unit) {
    val measurer = rememberTextMeasurer(16); val density = LocalDensity.current
    val sunday = r.date.dayOfWeek == DayOfWeek.SUNDAY
    val known = a.known(r.date)
    val count = when { solves || searching -> if (r.lit.isEmpty()) "" else "${r.lit.size}"; !known -> a.countLabel(r.date); r.lit.isEmpty() -> ""; else -> "${r.lit.size}" }
    val day = remember(r.date, density) { measurer.measure("${r.date.dayOfMonth}", Type.code(13.sp).let { if (sunday) it.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) else it }) }
    val total = remember(count, density) { measurer.measure(count, Type.code(13.sp)) }
    val tall: Dp = with(density) { max(27.dp.toPx(), day.size.height * 1.35f).toDp() }
    val said = "${r.date.format(LONG)}, " + (if (solves) "${r.lit.size} solved" else if (searching) "${r.lit.size} of ${a.day(r.date).count} commits" else spokenCount(a.countLabel(r.date))) + (point?.let { ". The point: ${it.message}" } ?: "")
    Box(Modifier.fillMaxWidth().height(tall).background(p.strip).pressable(label = said, action = "Open this day", onClick = onOpen).drawBehind {
        if (playing) drawRect(p.hole.copy(alpha = 0.16f))
        strip(r, point, p, known, playing)
        val y = size.height / 2
        drawText(day, if (sunday) p.hole else p.rolled, Offset(GutterL.toPx() - 14.dp.toPx() - day.size.width, y - day.size.height / 2f))
        drawText(total, p.rolled, Offset(size.width - Inset.toPx() - total.size.width, y - total.size.height / 2f))
    })
}

private fun DrawScope.strip(r: RollRow, point: Point?, p: Print, known: Boolean, playing: Boolean) {
    val l = GutterL.toPx(); val w = size.width - l - GutterR.toPx(); val y = size.height / 2; val hole = 4.1.dp.toPx()
    fun x(c: Commit) = l + w * Ist.minuteOfDay(c.epochMs) / DAY_MINUTES
    if (!known && r.lit.isEmpty() && r.rest.isEmpty()) {
        drawLine(p.hole.copy(alpha = 0.45f), Offset(l, y), Offset(l + w, y), 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))); return
    }
    for (t in 0..8) drawCircle(p.hole.copy(alpha = 0.34f), 0.9.dp.toPx(), Offset(l + w * t / 8, y))
    for (c in r.rest) drawCircle(p.hole.copy(alpha = 0.42f), hole * 0.42f, Offset(x(c), y))
    for (c in r.lit) if (c.key != point?.key) { val at = Offset(x(c), y); val size = if (playing) hole * 1.2f else hole; if (!playing) drawCircle(p.strip, size + 0.9.dp.toPx(), at); drawCircle(p.hole, size, at) }
    (r.lit + r.rest).firstOrNull { it.key == point?.key }?.let { c -> val at = Offset(x(c), y); drawCircle(p.strip, hole * 1.95f, at); drawCircle(p.hole, hole * 1.6f, at); drawCircle(p.spot, hole * 0.88f, at) }
}

/** A commit, or a solved problem, that answers what was looked for. */
@Composable
private fun Answer(c: Commit, p: Print, solves: Boolean, learning: Learning?) {
    val uri = LocalUriHandler.current
    val level = remember(c, learning) { if (solves) learning?.items?.getOrNull(c.sha.toIntOrNull() ?: -1)?.difficulty.orEmpty() else "" }
    Column(Modifier.fillMaxWidth().background(p.strip).pressable(action = if (solves) "Open the problem" else "Open on GitHub") { uri.openExternal(c.url, learning = solves) }
        .padding(start = GutterL, end = Inset, top = 3.dp, bottom = 9.dp)) {
        Txt("${clock(c.epochMs)}  ${c.shortRepo}${if (level.isNotEmpty()) ", $level" else ""}", Type.code(13.sp), color = p.rolled, maxLines = 1)
        Txt(c.message.ifEmpty { "(no message)" }, Type.strong(16.sp), color = p.hole, maxLines = 3)
    }
}
