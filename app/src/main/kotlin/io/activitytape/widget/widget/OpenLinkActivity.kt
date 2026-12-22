package io.activitytape.widget.widget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import io.activitytape.widget.MainActivity
import io.activitytape.widget.app
import io.activitytape.widget.domain.Ist
import io.activitytape.widget.domain.safeLink
import java.time.LocalDate

/**
 * Widgets cannot fire implicit, mutable intents on modern Android, so commit rows target this invisible activity. Day links
 * stay inside Punctum, a ring marks its commit and shows nothing at all, and only allow-listed HTTPS links reach the browser.
 */
class OpenLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri: Uri? = intent?.data
        when {
            uri?.scheme == "punctum" && uri.host == "day" ->
                startActivity(Intent(this, MainActivity::class.java).setData(uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            uri?.scheme == "punctum" && uri.host == "point" -> mark(uri)
            uri != null && safeLink(uri.toString()) ->
                try { startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) { }
        }
        finish()
    }

    /** Only a commit that Punctum has itself read can be marked, whatever the link says. */
    private fun mark(uri: Uri) {
        val day = runCatching { LocalDate.parse(uri.pathSegments[0]) }.getOrNull() ?: return; val key = uri.pathSegments.getOrNull(1) ?: return
        val app = app()
        Thread {
            val snapshot = app.repository.current() ?: return@Thread
            app.repository.indexed(snapshot, app.settings.hiddenRepos, Ist.today()).day(day).commits.firstOrNull { it.key == key }?.let(app.repository::togglePoint)
        }.start()
    }
}
