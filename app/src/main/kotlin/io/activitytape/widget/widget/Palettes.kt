package io.activitytape.widget.widget

import androidx.core.graphics.toColorInt

/** The four colours every Punctum surface is built from. */
data class Hues(val paper: Int, val ink: Int, val accent: Int, val accent2: Int)

data class PaletteDef(val id: String, val name: String, val light: Hues, val dark: Hues)

object Palettes {
    private fun h(p: String, i: String, a: String, b: String) = Hues(p.toColorInt(), i.toColorInt(), a.toColorInt(), b.toColorInt())

    /** Ember doubles as the fallback "wallpaper" palette below Android 12, which has no dynamic colour. */
    val EMBER = PaletteDef("ember", "Ember", h("#F4EEE3", "#1C1A16", "#B73717", "#8C5A1E"), h("#181612", "#F1EBDF", "#FF7A4A", "#D9B26A"))
    val SIGNAL = PaletteDef("signal", "Signal", h("#EEF0F4", "#12151F", "#2F4BFF", "#7A3FE0"), h("#11131A", "#E9ECF5", "#8FA2FF", "#C3A2FF"))
    val MOSS = PaletteDef("moss", "Moss", h("#EDEFE4", "#17201A", "#2F7A4B", "#9A6A12"), h("#12170F", "#E7EBDD", "#9BD08A", "#E3C26B"))
    val ORCHID = PaletteDef("orchid", "Orchid", h("#F3ECF1", "#211620", "#A02C86", "#2C6AA0"), h("#18111A", "#F2E8F1", "#E27ACB", "#7AB2E2"))
    val TIDE = PaletteDef("tide", "Tide", h("#E8F0EF", "#0F1F1E", "#0A736E", "#A85F18"), h("#0E1918", "#E2EEEC", "#5CD6CC", "#E8A860"))
    /** Printed in one ink: no accent colour at all, the highlight is only a darker grey. */
    val SLATE = PaletteDef("slate", "Slate", h("#EEEEEC", "#141414", "#4A4F57", "#767B83"), h("#131313", "#ECECEA", "#A9AEB6", "#8A8F97"))
    val ALL = listOf(EMBER, SIGNAL, MOSS, ORCHID, TIDE, SLATE)
    const val WALLPAPER = "wallpaper"

    fun fixed(id: String): PaletteDef? = ALL.firstOrNull { it.id == id }
}
