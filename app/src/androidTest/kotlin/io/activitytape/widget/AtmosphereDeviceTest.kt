package io.activitytape.widget

import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.activitytape.widget.ui.Aurora
import io.activitytape.widget.ui.PunctumColors
import io.activitytape.widget.widget.Palettes
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The palette colours are parsed by the framework, so this runs on a device rather than the JVM. */
@RunWith(AndroidJUnit4::class)
class AtmosphereDeviceTest {
    private fun every() = Palettes.ALL.flatMap { p -> listOf(false, true).map { dark ->
        val h = if (dark) p.dark else p.light
        "${p.id}/${if (dark) "dark" else "light"}" to PunctumColors(Color(h.paper), Color(h.ink), Color(h.accent), Color(h.accent2), dark)
    } }

    @Test fun theMastheadReadsOverEveryLightOfTheBackdropInEveryPalette() {
        for ((name, c) in every()) {
            val m = Aurora.masthead(c)
            assertTrue("$name: masthead contrast ${m.contrast}", m.contrast >= 4.5f)
            assertTrue("$name: scrim stays a veil, not a wall", m.scrim in 0f..0.8f)
        }
    }

    @Test fun theBackdropIsColourfulNotAFlatFill() {
        for ((name, c) in every()) {
            // Below the masthead, where the paper sits over the field: the lights must still be visibly different from the ground.
            var spread = 0f
            for (i in 0..10) for (j in 0..10) {
                val p = Aurora.colourAt(c, i / 10f, 0.35f + 0.6f * j / 10f, 2.2f)
                val g = Aurora.base(c)
                spread = maxOf(spread, kotlin.math.abs(p.red - g.red), kotlin.math.abs(p.green - g.green), kotlin.math.abs(p.blue - g.blue))
            }
            assertTrue("$name: the backdrop is not a flat fill ($spread)", spread > 0.12f)
        }
    }

}
