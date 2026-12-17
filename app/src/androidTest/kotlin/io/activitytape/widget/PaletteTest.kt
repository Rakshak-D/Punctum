package io.activitytape.widget

import androidx.core.graphics.ColorUtils
import io.activitytape.widget.widget.Hues
import io.activitytape.widget.widget.Palettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Every palette has to stay legible in both appearances, whatever colours it chooses. */
@RunWith(AndroidJUnit4::class)
class PaletteTest {
    private fun contrast(a: Int, b: Int) = ColorUtils.calculateContrast(a, b)
    private fun each(f: (String, Hues) -> Unit) = Palettes.ALL.forEach { f("${it.id} light", it.light); f("${it.id} dark", it.dark) }

    @Test fun inkReadsOnPaper() = each { n, h -> assertTrue("$n ink ${contrast(h.ink, h.paper)}", contrast(h.ink, h.paper) >= 12.0) }
    @Test fun accentReadsOnPaper() = each { n, h -> assertTrue("$n accent ${contrast(h.accent, h.paper)}", contrast(h.accent, h.paper) >= 4.5) }
    @Test fun secondAccentIsStillVisible() = each { n, h -> assertTrue("$n accent2 ${contrast(h.accent2, h.paper)}", contrast(h.accent2, h.paper) >= 3.0) }
    @Test fun lightIsLightAndDarkIsDark() = Palettes.ALL.forEach {
        assertTrue("${it.id} light paper", ColorUtils.calculateLuminance(it.light.paper) > 0.6)
        assertTrue("${it.id} dark paper", ColorUtils.calculateLuminance(it.dark.paper) < 0.05)
    }
    @Test fun idsAreUniqueAndResolve() {
        assertEquals(Palettes.ALL.size, Palettes.ALL.map { it.id }.toSet().size)
        Palettes.ALL.forEach { assertEquals(it, Palettes.fixed(it.id)) }
        assertEquals(null, Palettes.fixed(Palettes.WALLPAPER))
    }
}
