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

    /** Stands in for the rows a very busy day has beyond what one widget update can carry. */
    fun more(c: Context, count: Int): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_row)
        v.setViewVisibility(R.id.row_repo, View.GONE)
        v.setTextViewText(R.id.row_msg, "$count more. Tap the big number to see them all.")
        Palettes.fixed(c.app().settings.palette)?.let { p -> if (Build.VERSION.SDK_INT >= 31) v.setColorInt(R.id.row_msg, "setTextColor", p.light.ink, p.dark.ink) }
        return v
    }

    fun row(c: Context, commit: Commit): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_row)
        v.setTextViewText(R.id.row_time, HM.format(Instant.ofEpochMilli(commit.epochMs)))
        v.setTextViewText(R.id.row_repo, commit.shortRepo.uppercase(Locale.ENGLISH))
        v.setTextViewText(R.id.row_msg, commit.message.ifEmpty { "(no message)" })
        Palettes.fixed(c.app().settings.palette)?.let { p ->
            if (Build.VERSION.SDK_INT >= 31) {
                v.setColorInt(R.id.row_time, "setTextColor", (p.light.ink and 0xFFFFFF) or 0x99000000.toInt(), (p.dark.ink and 0xFFFFFF) or 0x99000000.toInt())
                v.setColorInt(R.id.row_repo, "setTextColor", p.light.accent, p.dark.accent)
                v.setColorInt(R.id.row_msg, "setTextColor", p.light.ink, p.dark.ink)
            }
        }
        v.setContentDescription(R.id.row, "${HM.format(Instant.ofEpochMilli(commit.epochMs))}, ${commit.shortRepo}: ${commit.message}. Opens on GitHub.")
        v.setOnClickFillInIntent(R.id.row, Intent().setData(commit.url.toUri()))
        return v
    }
}
