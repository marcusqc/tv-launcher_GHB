package nl.ndat.tvlauncher.util

import android.content.Context
import android.content.Intent
import android.widget.Toast
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.data.resume.DestinationKind
import nl.ndat.tvlauncher.data.resume.LastDestinationStore
import nl.ndat.tvlauncher.service.ResumeController
import timber.log.Timber

/**
 * Opens an app, channel program or input and remembers it, to bring it back when the TV wakes.
 * Shows a message instead of crashing when the system refuses (permission reserved to Amazon) or
 * when the app is gone.
 */
fun Context.launchSafely(intentUri: String, kind: DestinationKind, label: String?) {
	val intent = try {
		Intent.parseUri(intentUri, 0)
	} catch (error: Exception) {
		Timber.w(error, "Unable to read $intentUri")
		Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show()
		return
	}
	launchSafely(intent, kind, label)
}

fun Context.launchSafely(intent: Intent, kind: DestinationKind, label: String?) {
	try {
		startActivity(intent)
	} catch (error: Exception) {
		Timber.w(error, "Unable to open $label")
		Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show()
		return
	}
	ResumeController.onUserAction(this)
	LastDestinationStore.record(this, kind, intent, label)
}
