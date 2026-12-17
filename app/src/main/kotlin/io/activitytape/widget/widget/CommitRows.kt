package io.activitytape.widget.widget

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import io.activitytape.widget.R
import io.activitytape.widget.app
import io.activitytape.widget.domain.Commit
import io.activitytape.widget.domain.Ist
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

object CommitRows {
    private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist.ZONE)

    private fun template(c: Context): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_row)
        val scale = c.resources.displayMetrics.density * c.resources.configuration.fontScale.coerceAtMost(1.3f)
        for (id in intArrayOf(R.id.row_time, R.id.row_repo, R.id.row_msg)) {
            v.setTextViewTextSize(id, android.util.TypedValue.COMPLEX_UNIT_PX, scale * if (id == R.id.row_msg) 13 else 11)
        }
        val p = Palettes.fixed(c.app().settings.palette)
        if (Build.VERSION.SDK_INT < 31) {
            val fallback = p ?: Palettes.EMBER
            val mode = c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
            val hues = if (mode == android.content.res.Configuration.UI_MODE_NIGHT_YES) fallback.dark else fallback.light
            v.setTextColor(R.id.row_time, hues.ink)
            v.setTextColor(R.id.row_repo, hues.accent)
            v.setTextColor(R.id.row_msg, hues.ink)
        } else if (p == null) {
            v.setColor(R.id.row_time, "setTextColor", R.color.pt_ink_soft)
            v.setColor(R.id.row_repo, "setTextColor", R.color.pt_accent)
            v.setColor(R.id.row_msg, "setTextColor", R.color.pt_ink)
        } else {
            v.setColorInt(R.id.row_time, "setTextColor", p.light.ink, p.dark.ink)
            v.setColorInt(R.id.row_repo, "setTextColor", p.light.accent, p.dark.accent)
            v.setColorInt(R.id.row_msg, "setTextColor", p.light.ink, p.dark.ink)
        }
        return v
    }

    /** Stands in for the rows a very busy day has beyond what one widget update can carry. */
    fun more(c: Context, count: Int, day: java.time.LocalDate): RemoteViews {
        val v = template(c)
        val label = "$count more · open Punctum"
        v.setViewVisibility(R.id.row_repo, View.GONE)
        v.setTextViewText(R.id.row_time, "")
        v.setTextViewText(R.id.row_msg, label)
        v.setContentDescription(R.id.row, label)
        v.setOnClickFillInIntent(R.id.row, Intent().setData("punctum://day/$day".toUri()))
        return v
    }

    fun row(c: Context, commit: Commit): RemoteViews {
        val v = template(c)
        v.setViewVisibility(R.id.row_repo, View.VISIBLE)
        v.setTextViewText(R.id.row_time, HM.format(Instant.ofEpochMilli(commit.epochMs)))
        v.setTextViewText(R.id.row_repo, commit.shortRepo.uppercase(Locale.ENGLISH))
        v.setTextViewText(R.id.row_msg, commit.message.ifEmpty { "(no message)" })
        v.setContentDescription(R.id.row, "${HM.format(Instant.ofEpochMilli(commit.epochMs))}, ${commit.shortRepo}: ${commit.message}. Opens on GitHub.")
        v.setOnClickFillInIntent(R.id.row, Intent().setData(commit.url.toUri()))
        return v
    }
}
