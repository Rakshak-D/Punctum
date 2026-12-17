package io.activitytape.widget.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import io.activitytape.widget.app
import io.activitytape.widget.domain.Activity
import io.activitytape.widget.domain.Commit
import io.activitytape.widget.domain.Ist
import io.activitytape.widget.domain.whenLabel

/** Collection adapter for Android 8–11. Android 12+ pushes the rows directly and never binds this service. */
class CommitListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        return object : RemoteViewsFactory {
            private var rows: List<Commit> = emptyList()
            private var earlierFrom: Activity? = null
            override fun onCreate() {}
            override fun onDataSetChanged() {
                val snap = applicationContext.app().repository.current()
                val today = Ist.today()
                val a = snap?.let { applicationContext.app().repository.indexed(it, applicationContext.app().settings.hiddenRepos, today) }
                val shown = PunctumWidget.listFor(a, PunctumWidget.selectedDay(applicationContext, id, today))
                rows = shown.commits; earlierFrom = if (shown.earlier) a else null
            }
            override fun onDestroy() { rows = emptyList(); earlierFrom = null }
            override fun getCount() = rows.size
            override fun getViewAt(position: Int): RemoteViews? = rows.getOrNull(position)?.let { CommitRows.row(applicationContext, it, earlierFrom?.let { a -> whenLabel(it.day, a.today) }.orEmpty()) }
            override fun getLoadingView(): RemoteViews? = null
            override fun getViewTypeCount() = 1
            override fun getItemId(position: Int) = rows.getOrNull(position)?.let { it.epochMs xor it.key.hashCode().toLong() } ?: position.toLong()
            override fun hasStableIds() = true
        }
    }
}
