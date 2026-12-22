package io.activitytape.widget.widget

import android.content.Context
import android.content.Intent
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import io.activitytape.widget.R
import io.activitytape.widget.domain.Commit
import io.activitytape.widget.domain.Ist
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The rows of a tall widget: a commit to open, and a ring that makes it the point of its day without opening anything. */
object CommitRows {
    private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist.ZONE)
    private val LONG = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

    private fun template(c: Context, colours: WidgetColours): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_row)
        val scale = c.resources.displayMetrics.density * c.resources.configuration.fontScale.coerceAtMost(1.3f)
        v.setTextViewTextSize(R.id.row_meta, TypedValue.COMPLEX_UNIT_PX, scale * 12); v.setTextViewTextSize(R.id.row_msg, TypedValue.COMPLEX_UNIT_PX, scale * 14.5f)
        for (id in intArrayOf(R.id.row_meta, R.id.row_msg)) colours.text(v, id, Role.INK)
        colours.filter(v, R.id.row_ring, Role.INK); colours.filter(v, R.id.row_spot, Role.SPOT)
        return v
    }

    /** Stands in for the rows a very busy day has beyond what one widget update can carry. */
    fun more(c: Context, colours: WidgetColours, count: Int, day: LocalDate): RemoteViews {
        val v = template(c, colours); val label = "$count more in Punctum"
        v.setViewVisibility(R.id.row_meta, View.GONE); v.setViewVisibility(R.id.row_point, View.GONE)
        v.setTextViewText(R.id.row_msg, label); v.setContentDescription(R.id.row_text, label)
        v.setOnClickFillInIntent(R.id.row_text, Intent().setData("punctum://day/$day".toUri()))
        return v
    }

    /** [dayLabel] goes before the time on rows that come from an earlier day, and those have no ring: this is not their day. */
    fun row(c: Context, colours: WidgetColours, commit: Commit, dayLabel: String = "", marked: Boolean = false): RemoteViews {
        val v = template(c, colours); val time = HM.format(Instant.ofEpochMilli(commit.epochMs))
        v.setViewVisibility(R.id.row_meta, View.VISIBLE)
        v.setTextViewText(R.id.row_meta, "${if (dayLabel.isEmpty()) "" else "$dayLabel, "}$time  ${commit.shortRepo}")
        v.setTextViewText(R.id.row_msg, commit.message.ifEmpty { "(no message)" })
        v.setContentDescription(R.id.row_text, "${if (dayLabel.isEmpty()) "" else "${commit.day.format(LONG)}, "}$time, ${commit.shortRepo}: ${commit.message}. Opens on GitHub.")
        v.setOnClickFillInIntent(R.id.row_text, Intent().setData(commit.url.toUri()))
        v.setViewVisibility(R.id.row_point, if (dayLabel.isEmpty()) View.VISIBLE else View.GONE)
        v.setImageViewResource(R.id.row_ring, if (marked) R.drawable.mark_full else R.drawable.mark_ring)
        v.setViewVisibility(R.id.row_spot, if (marked) View.VISIBLE else View.GONE)
        v.setContentDescription(R.id.row_point, if (marked) "The point of the day. Take the mark back." else "Make this the point of the day")
        v.setOnClickFillInIntent(R.id.row_point, Intent().setData("punctum://point/".toUri().buildUpon().appendPath(commit.day.toString()).appendPath(commit.key).build()))
        return v
    }
}
