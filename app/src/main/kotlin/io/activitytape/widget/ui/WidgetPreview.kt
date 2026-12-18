package io.activitytape.widget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import io.activitytape.widget.SyncState
import io.activitytape.widget.data.Prefs
import io.activitytape.widget.domain.Activity
import io.activitytape.widget.domain.Ist
import io.activitytape.widget.widget.Art
import io.activitytape.widget.widget.Design
import io.activitytape.widget.widget.DiscArt
import io.activitytape.widget.widget.Kind
import io.activitytape.widget.widget.TapeArt
import io.activitytape.widget.widget.WidgetModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Instant

/** The picture a widget design draws, rendered off the main thread with the account's data, font scale and palette. */
@Composable
private fun rememberArt(design: Design, activity: Activity?, prefs: Prefs, sync: SyncState, selected: LocalDate, w: Float, h: Float): Art? {
    val ctx = LocalContext.current
    val display = LocalDensity.current
    val loading = sync is SyncState.Running
    val error = (sync as? SyncState.Failed)?.message.orEmpty()
    val art by key(design, prefs.login, activity, w, h, display) {
        produceState<Art?>(null, selected, sync) {
            val m = WidgetModel(activity, selected, loading, error, activity?.snapshot?.fetchedMs ?: 0L, System.currentTimeMillis(), prefs.login.isEmpty())
            val kind = Kind.of(w, h)
            value = withContext(Dispatchers.Default) {
                if (design == Design.DISC) DiscArt(ctx, display.density, display.fontScale).render(kind, w, h, m)
                else TapeArt(ctx, display.density, display.fontScale).render(kind, w, h, m)
            }
        }
    }
    return art
}

@Composable
private fun ArtCanvas(a: Art, modifier: Modifier) {
    val hues = LocalColors.current
    val papers = remember(a) { Triple(a.paper.asImageBitmap(), a.ink.asImageBitmap(), a.accent.asImageBitmap()) }
    Canvas(modifier) {
        val target = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
        drawImage(papers.first, dstSize = target, colorFilter = ColorFilter.tint(hues.paper))
        drawImage(papers.second, dstSize = target, colorFilter = ColorFilter.tint(hues.ink))
        drawImage(papers.third, dstSize = target, colorFilter = ColorFilter.tint(hues.accent))
    }
}

/**
 * The two widget designs side by side, each drawn from the account's real activity, so choosing one is choosing a picture
 * and not a name. What is chosen here is previewed below and is what "add to home screen" places.
 */
@Composable
fun DesignPicker(activity: Activity?, prefs: Prefs, sync: SyncState, design: Design, onDesign: (Design) -> Unit) {
    val hues = LocalColors.current
    val today = activity?.today ?: Ist.today()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((d, label) in listOf(Design.TAPE to "TAPE", Design.DISC to "DISC")) {
            val on = d == design
            val shape = RoundedCornerShape(22.dp)
            Column(Modifier.weight(1f).semantics { selected = on }.pressable(role = androidx.compose.ui.semantics.Role.RadioButton,
                label = (if (d == Design.DISC) "Disc widget: daily rings with nearby commits joined into slots" else "Tape widget: a column for every day, eight intervals tall") + if (on) ", selected" else "") { onDesign(d) },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(156.dp).clip(shape).aurora(hues) { 0f }.border(if (on) 2.dp else 1.dp, if (on) hues.ink else hues.ink.copy(alpha = 0.22f), shape), contentAlignment = Alignment.Center) {
                    val a = rememberArt(d, activity, prefs, sync, today, 136f, 136f)
                    if (a != null) ArtCanvas(a, Modifier.widthIn(max = 136.dp).fillMaxWidth().aspectRatio(1f))
                }
                Spacer(Modifier.height(6.dp))
                Caps(label, color = if (on) hues.ink else hues.soft, size = 9.sp)
            }
        }
    }
}

/** A size sample of the chosen design, drawn over the same atmosphere the widget will sit on. */
@Composable
fun WidgetPreview(activity: Activity?, prefs: Prefs, sync: SyncState, design: Design) {
    val hues = LocalColors.current
    val today = activity?.today ?: Ist.today()
    var kind by remember { mutableStateOf(Kind.WIDE) }
    var picked by remember(prefs.login, today, kind, design) { mutableStateOf<LocalDate?>(null) }
    val selected = picked ?: today
    val loading = sync is SyncState.Running
    val error = (sync as? SyncState.Failed)?.message.orEmpty()
    val status = when {
        prefs.login.isEmpty() -> "No account"
        loading -> "Syncing"
        error.isNotEmpty() -> error
        activity == null -> "No data"
        activity.snapshot.partial -> "Partial history"
        else -> "Last sync " + Instant.ofEpochMilli(activity.snapshot.fetchedMs).atZone(Ist.ZONE)
            .format(java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm", java.util.Locale.ENGLISH))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.heightIn(min = 48.dp).pressable(label = "Preview size ${kind.name}. Show next layout") {
            kind = Kind.entries[(kind.ordinal + 1) % Kind.entries.size]
        }, contentAlignment = Alignment.Center) { Caps("${kind.name}  ↔", color = hues.accent) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).aurora(hues) { 0f }, contentAlignment = Alignment.Center) {
        val w = (maxWidth.value - 24f).coerceIn(110f, if (kind == Kind.SMALL) 164f else 360f)
        val h = when (kind) { Kind.STRIP -> 72f; Kind.SMALL -> 164f; Kind.WIDE -> 148f; Kind.TALL -> 224f }
        val actual = Kind.of(w, h)
        val a = rememberArt(design, activity, prefs, sync, selected, w, h)
        Box(Modifier.size(w.dp + 24.dp, h.dp + 24.dp), contentAlignment = Alignment.Center) {
            if (a != null) {
                val papers = remember(a) { Triple(a.paper.asImageBitmap(), a.ink.asImageBitmap(), a.accent.asImageBitmap()) }
                val oldest = if (design == Design.DISC) today.minusDays(io.activitytape.widget.widget.WIDGET_HISTORY - 1L) else a.geo.days.first()
                Canvas(Modifier.size(w.dp, h.dp)
                    .semantics {
                        contentDescription = "${design.name.lowercase().replaceFirstChar { it.uppercase() }} widget preview, ${actual.name}. $status. $selected, " +
                            io.activitytape.widget.domain.spokenCount(activity?.countLabel(selected) ?: "—")
                        customActions = listOf(
                            CustomAccessibilityAction("Previous day") { if (selected > oldest) { picked = selected.minusDays(1); true } else false },
                            CustomAccessibilityAction("Next day") { if (selected < today) { picked = selected.plusDays(1); true } else false },
                        )
                    }.onKeyEvent { event ->
                        val next = when (event.key) {
                            Key.DirectionLeft -> selected.minusDays(1)
                            Key.DirectionRight -> selected.plusDays(1)
                            else -> return@onKeyEvent false
                        }
                        if (event.type == KeyEventType.KeyDown && next in oldest..today) picked = next
                        true
                    }.focusMark().focusable().pointerInput(a) {
                        detectTapGestures { p ->
                            if (a.geo.design == Design.DISC) {
                                val g = a.geo
                                when {
                                    g.prev?.contains(p.x, p.y) == true && selected > oldest -> picked = selected.minusDays(1)
                                    g.next?.contains(p.x, p.y) == true && selected < today -> picked = selected.plusDays(1).takeUnless { it == today }
                                    g.home?.contains(p.x, p.y) == true -> picked = null
                                }
                            } else {
                                val t = a.geo.tape
                                if (t.contains(p.x, p.y)) {
                                    val index = ((p.x - t.left) / t.width() * a.geo.days.size).toInt()
                                    picked = a.geo.days[index].takeUnless { it == selected }
                                }
                            }
                        }
                    }) {
                    drawImage(papers.first, colorFilter = ColorFilter.tint(hues.paper))
                    drawImage(papers.second, colorFilter = ColorFilter.tint(hues.ink))
                    drawImage(papers.third, colorFilter = ColorFilter.tint(hues.accent))
                    if (loading) a.geo.sync?.let {
                        drawArc(hues.accent, -70f, 260f, false, Offset(it.left + 12.dp.toPx(), it.top + 10.dp.toPx()),
                            Size(10.dp.toPx(), 10.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    }
                }
            }
        }
    }
}

private val HOLES = floatArrayOf(.9f, .5f, .7f, .3f, 1f, .6f, .4f, .8f, .5f, .9f, .3f, .7f)

/**
 * A card of paper in one appearance, punched with the same hole pattern, so the three choices can be told apart by sight.
 * System is cut on the diagonal: half of each.
 */
@Composable
fun AppearanceCard(id: String, label: String, selected: Boolean, prefs: Prefs, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalColors.current
    val ctx = LocalContext.current
    val light = remember(prefs.palette) { resolveColors(ctx, prefs.palette, false) }
    val dark = remember(prefs.palette) { resolveColors(ctx, prefs.palette, true) }
    val shape = RoundedCornerShape(28.dp)
    Column(modifier.semantics { this.selected = selected }.pressable(role = androidx.compose.ui.semantics.Role.RadioButton, label = label + if (selected) ", selected" else "", onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth().height(64.dp).clip(shape).border(if (selected) 2.dp else 1.dp, if (selected) c.ink else c.ink.copy(alpha = 0.28f), shape)) {
            fun holes(ink: Color) {
                val w = size.width; val h = size.height
                var i = 0
                for (row in 0 until 3) for (col in 0 until 4) {
                    drawCircle(ink, 1.5.dp.toPx() + 3.2.dp.toPx() * HOLES[i++ % HOLES.size], Offset(w * (0.16f + col * 0.23f), h * (0.25f + row * 0.25f)))
                }
            }
            when (id) {
                "light" -> { drawRect(light.paper); holes(light.ink) }
                "dark" -> { drawRect(dark.paper); holes(dark.ink) }
                else -> {
                    drawRect(dark.paper)
                    val w = size.width; val h = size.height
                    val half = androidx.compose.ui.graphics.Path().apply { moveTo(0f, 0f); lineTo(w * 0.62f, 0f); lineTo(w * 0.38f, h); lineTo(0f, h); close() }
                    drawPath(half, light.paper)
                    // the holes follow the diagonal: dark ink on the light half, light ink on the dark half
                    var i = 0
                    for (row in 0 until 3) for (col in 0 until 4) {
                        val cx = w * (0.16f + col * 0.23f); val cy = h * (0.25f + row * 0.25f)
                        val onLight = cx < w * (0.62f - 0.24f * (cy / h))
                        drawCircle(if (onLight) light.ink else dark.ink, 1.5.dp.toPx() + 3.2.dp.toPx() * HOLES[i++ % HOLES.size], Offset(cx, cy))
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Caps(label, color = if (selected) c.ink else c.soft, size = 9.sp)
    }
}
