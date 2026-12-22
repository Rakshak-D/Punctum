package io.activitytape.widget.widget

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.widget.RemoteViews
import io.activitytape.widget.R
import io.activitytape.widget.app
import io.activitytape.widget.art.Stocks
import io.activitytape.widget.art.Tones

/** What a colour is for, independent of the paper and appearance that decide its value. */
enum class Role { SHEET, BODY, INK, LIT, SPOT }

/**
 * The one place that decides what colour a widget surface gets, from the month of the day it shows.
 *
 * The app's Light / Dark choice applies to the widget too. Only "System" leaves it to the launcher, which on Android 12+
 * picks between a pair of values by its own night mode. Wallpaper colours point at system tone resources so they stay
 * live when the wallpaper changes; stocks are plain integers.
 */
class WidgetColours(private val c: Context, private val month: Int) {
    private val mode = c.app().settings.theme
    private val setting = c.app().settings.stock
    private fun pick(t: Tones, role: Role) = when (role) { Role.SHEET -> t.sheet; Role.BODY -> t.body; Role.INK -> t.ink; Role.LIT -> t.lit; Role.SPOT -> t.spot }

    private fun wallpaper(role: Role): Int = when (mode) {
        "light" -> when (role) { Role.SHEET -> R.color.pt_l_sheet; Role.BODY -> R.color.pt_l_body; Role.INK -> R.color.pt_l_ink; Role.LIT -> R.color.pt_l_lit; Role.SPOT -> R.color.pt_l_spot }
        "dark" -> when (role) { Role.SHEET -> R.color.pt_d_sheet; Role.BODY -> R.color.pt_d_body; Role.INK -> R.color.pt_d_ink; Role.LIT -> R.color.pt_d_lit; Role.SPOT -> R.color.pt_d_spot }
        else -> when (role) { Role.SHEET -> R.color.pt_sheet; Role.BODY -> R.color.pt_body; Role.INK -> R.color.pt_ink; Role.LIT -> R.color.pt_lit; Role.SPOT -> R.color.pt_spot }
    }

    private fun night() = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private inline fun apply(role: Role, live: (Int) -> Unit, pair: (Int, Int) -> Unit, single: (Int) -> Unit) {
        val stock = Stocks.pick(setting, month)
        if (Build.VERSION.SDK_INT >= 31 && stock == null) { live(wallpaper(role)); return }
        val s = stock ?: Stocks.of(month); val day = pick(Stocks.tones(s, false), role); val dark = pick(Stocks.tones(s, true), role)
        if (Build.VERSION.SDK_INT >= 31) pair(if (mode == "dark") dark else day, if (mode == "light") day else dark)
        else single(if (mode == "dark" || (mode != "light" && night())) dark else day)
    }

    fun filter(rv: RemoteViews, id: Int, role: Role) = apply(role,
        { rv.setColor(id, "setColorFilter", it) }, { l, d -> rv.setColorInt(id, "setColorFilter", l, d) }, { rv.setInt(id, "setColorFilter", it) })

    fun text(rv: RemoteViews, id: Int, role: Role) = apply(role,
        { rv.setColor(id, "setTextColor", it) }, { l, d -> rv.setColorInt(id, "setTextColor", l, d) }, { rv.setTextColor(id, it) })

    fun background(rv: RemoteViews, id: Int, role: Role) = apply(role,
        { rv.setColor(id, "setBackgroundColor", it) }, { l, d -> rv.setColorInt(id, "setBackgroundColor", l, d) }, { rv.setInt(id, "setBackgroundColor", it) })

    fun spinner(rv: RemoteViews, id: Int, role: Role) = apply(role,
        { rv.setColorStateList(id, "setIndeterminateTintList", it) },
        { l, d -> rv.setColorStateList(id, "setIndeterminateTintList", ColorStateList.valueOf(l), ColorStateList.valueOf(d)) }, { })
}
