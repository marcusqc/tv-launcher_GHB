package nl.ndat.tvlauncher.util

import android.content.Context
import android.content.Intent
import android.widget.Toast
import nl.ndat.tvlauncher.R
import timber.log.Timber

/**
 * Opens an app, channel program or input. Shows a message instead of crashing when the system
 * refuses (permission reserved to Amazon) or when the app is gone.
 */
fun Context.launchSafely(intentUri: String) {
	try {
		startActivity(Intent.parseUri(intentUri, 0))
	} catch (error: Exception) {
		Timber.w(error, "Unable to open $intentUri")
		Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show()
	}
}
