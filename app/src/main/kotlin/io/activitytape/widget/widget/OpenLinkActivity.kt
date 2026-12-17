package io.activitytape.widget.widget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Widgets cannot fire implicit, mutable intents on modern Android, so commit rows target this invisible
 * activity. Day links stay inside Punctum. Only allow-listed HTTPS links reach the browser.
 */
class OpenLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri: Uri? = intent?.data
        if (uri?.scheme == "punctum" && uri.host == "day") {
            startActivity(Intent(this, io.activitytape.widget.MainActivity::class.java)
                .setData(uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } else if (uri != null && io.activitytape.widget.domain.safeLink(uri.toString())) {
            try { startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) { }
        }
        finish()
    }
}
