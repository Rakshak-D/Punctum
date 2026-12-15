package io.activitytape.widget.widget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Widgets cannot fire implicit, mutable intents on modern Android, so commit rows target this invisible
 * activity, which only ever forwards https://github.com links to the browser.
 */
class OpenLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri: Uri? = intent?.data
        if (uri != null && uri.scheme == "https" && uri.host.equals("github.com", true)) {
            try { startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) { }
        }
        finish()
    }
}
