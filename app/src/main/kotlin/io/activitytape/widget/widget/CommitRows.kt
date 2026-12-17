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
        WidgetColours.text(c, v, R.id.row_time, Role.SOFT)
        WidgetColours.text(c, v, R.id.row_repo, Role.ACCENT)
        WidgetColours.text(c, v, R.id.row_msg, Role.INK)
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

    /** [dayLabel] replaces the clock time on rows that come from an earlier day (see [io.activitytape.widget.domain.whenLabel]). */
    fun row(c: Context, commit: Commit, dayLabel: String = ""): RemoteViews {
        val v = template(c)
        v.setViewVisibility(R.id.row_repo, View.VISIBLE)
        val spoken = if (dayLabel.isEmpty()) HM.format(Instant.ofEpochMilli(commit.epochMs)) else "${Ist.day(commit.epochMs).format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH))}, ${HM.format(Instant.ofEpochMilli(commit.epochMs))}"
        v.setTextViewText(R.id.row_time, dayLabel.ifEmpty { HM.format(Instant.ofEpochMilli(commit.epochMs)) })
        v.setTextViewText(R.id.row_repo, commit.shortRepo.uppercase(Locale.ENGLISH))
        v.setTextViewText(R.id.row_msg, commit.message.ifEmpty { "(no message)" })
        v.setContentDescription(R.id.row, "$spoken, ${commit.shortRepo}: ${commit.message}. Opens on GitHub.")
        v.setOnClickFillInIntent(R.id.row, Intent().setData(commit.url.toUri()))
        return v
    }
}
