package io.activitytape.widget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import io.activitytape.widget.data.Prefs
import io.activitytape.widget.domain.Activity
import io.activitytape.widget.domain.Ist
import io.activitytape.widget.widget.Art
import io.activitytape.widget.widget.Kind
import io.activitytape.widget.widget.TapeArt
import io.activitytape.widget.widget.WidgetModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** The colours the home-screen widget will actually wear for these settings. */
@Composable
fun widgetHues(prefs: Prefs): PunctumColors {
    val ctx = LocalContext.current
    val dark = when (prefs.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    return remember(prefs.palette, dark) { resolveColors(ctx, prefs.palette, dark) }
}

/**
 * The widget itself, drawn by the same renderer and tinted with the colours the launcher will apply, over a stand-in
 * wallpaper. Changing appearance or colour changes it at once, and tapping a column selects that day just as on the home screen.
 */
@Composable
fun WidgetPreview(activity: Activity?, prefs: Prefs, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val hues = widgetHues(prefs)
    val today = activity?.today ?: Ist.today()
    var picked by remember(prefs.login) { mutableStateOf<LocalDate?>(null) }
    val selected = picked?.takeIf { it <= today } ?: today
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wDp = (maxWidth.value - 20f).coerceIn(250f, 360f)
        val hDp = 150f
        val art by produceState<Art?>(null, activity, selected, wDp, density) {
            val m = WidgetModel(activity, selected, loading = false, error = "", fetchedMs = System.currentTimeMillis(), nowMs = System.currentTimeMillis())
            value = withContext(Dispatchers.Default) { TapeArt(ctx, density, 1f).render(Kind.of(wDp, hDp), wDp, hDp, m) }
        }
        val a = art
        val sky = Brush.linearGradient(listOf(hues.accent2.copy(alpha = 0.85f), hues.accent.copy(alpha = 0.85f)))
        Box(Modifier.fillMaxWidth().height((hDp + 20f).dp).clip(RoundedCornerShape(28.dp)).background(sky), contentAlignment = Alignment.Center) {
            if (a != null) {
                val papers = remember(a) { Triple(a.paper.asImageBitmap(), a.ink.asImageBitmap(), a.accent.asImageBitmap()) }
                Canvas(
                    Modifier.size((a.paper.width / density).dp, (a.paper.height / density).dp)
                        .semantics {
                            contentDescription = "Widget preview, ${selected.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.ENGLISH))}: ${io.activitytape.widget.domain.spokenCount(activity?.countLabel(selected) ?: "—")}"
                            customActions = listOf(
                                CustomAccessibilityAction("Previous day") { if (activity == null || selected > activity.first) { picked = selected.minusDays(1); true } else false },
                                CustomAccessibilityAction("Next day") { if (selected < today) { picked = selected.plusDays(1); true } else false },
                            )
                        }
                        .pointerInput(a) {
                            detectTapGestures { p ->
                                val t = a.geo.tape
                                if (p.y in t.top..t.bottom && p.x in t.left..t.right) {
                                    val d = a.geo.days[((p.x - t.left) / t.width() * a.geo.days.size).toInt().coerceIn(0, a.geo.days.size - 1)]
                                    picked = d.takeUnless { it == selected && it != today } ?: today
                                }
                            }
                        },
                ) {
                    drawImage(papers.first, colorFilter = ColorFilter.tint(hues.paper))
                    drawImage(papers.second, colorFilter = ColorFilter.tint(hues.ink))
                    drawImage(papers.third, colorFilter = ColorFilter.tint(hues.accent))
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
    val shape = RoundedCornerShape(20.dp)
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
