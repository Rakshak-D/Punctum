package io.activitytape.widget.widget

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.widget.RemoteViews
import io.activitytape.widget.R
import io.activitytape.widget.app

/** What a colour is for, independent of the palette and appearance that decide its value. */
enum class Role { PAPER, INK, SOFT, ACCENT }

/**
 * The one place that decides what colour a widget surface gets.
 *
 * The app's Light / Dark choice applies to the widget too. Only "System" leaves it to the launcher, which on Android 12+
 * picks between a pair of values by its own night mode. Wallpaper colours point at system tone resources so they stay
 * live when the wallpaper changes; fixed palettes are plain integers.
 */
object WidgetColours {
    private fun pick(h: Hues, role: Role) = when (role) { Role.PAPER -> h.paper; Role.ACCENT -> h.accent; else -> h.ink }

    private fun wallpaperRes(mode: String, role: Role): Int = when (mode) {
        "light" -> when (role) { Role.PAPER -> R.color.pt_l_paper; Role.INK -> R.color.pt_l_ink; Role.SOFT -> R.color.pt_l_ink_soft; Role.ACCENT -> R.color.pt_l_accent }
        "dark" -> when (role) { Role.PAPER -> R.color.pt_d_paper; Role.INK -> R.color.pt_d_ink; Role.SOFT -> R.color.pt_d_ink_soft; Role.ACCENT -> R.color.pt_d_accent }
        else -> when (role) { Role.PAPER -> R.color.pt_paper; Role.INK -> R.color.pt_ink; Role.SOFT -> R.color.pt_ink_soft; Role.ACCENT -> R.color.pt_accent }
    }

    private fun night(c: Context) = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private inline fun apply(c: Context, role: Role, wallpaper: (Int) -> Unit, pair: (Int, Int) -> Unit, single: (Int) -> Unit) {
        val settings = c.app().settings
        val mode = settings.theme
        val fixed = Palettes.fixed(settings.palette)
        if (Build.VERSION.SDK_INT >= 31) {
            if (fixed == null) wallpaper(wallpaperRes(mode, role))
            else pair(pick(if (mode == "dark") fixed.dark else fixed.light, role), pick(if (mode == "light") fixed.light else fixed.dark, role))
        } else {
            val p = fixed ?: Palettes.EMBER
            single(pick(if (mode == "dark" || (mode != "light" && night(c))) p.dark else p.light, role))
        }
    }

    fun filter(c: Context, rv: RemoteViews, id: Int, role: Role) = apply(c, role,
        { rv.setColor(id, "setColorFilter", it) }, { l, d -> rv.setColorInt(id, "setColorFilter", l, d) }, { rv.setInt(id, "setColorFilter", it) })

    fun text(c: Context, rv: RemoteViews, id: Int, role: Role) = apply(c, role,
        { rv.setColor(id, "setTextColor", it) }, { l, d -> rv.setColorInt(id, "setTextColor", l, d) }, { rv.setTextColor(id, it) })

    fun spinner(c: Context, rv: RemoteViews, id: Int) = apply(c, Role.ACCENT,
        { rv.setColorStateList(id, "setIndeterminateTintList", it) },
        { l, d -> rv.setColorStateList(id, "setIndeterminateTintList", ColorStateList.valueOf(l), ColorStateList.valueOf(d)) }, { })
}
