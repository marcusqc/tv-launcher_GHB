package nl.ndat.tvlauncher.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import nl.ndat.tvlauncher.cast.CastActivity
import nl.ndat.tvlauncher.cast.CastReceiver
import nl.ndat.tvlauncher.cast.net.ConnectionState
import nl.ndat.tvlauncher.data.resume.BootPolicy
import nl.ndat.tvlauncher.data.resume.DestinationKind
import nl.ndat.tvlauncher.data.resume.LastDestination
import nl.ndat.tvlauncher.data.resume.LastDestinationStore
import timber.log.Timber

/**
 * Brings back what was on screen when the TV was turned off, like an old TV does.
 *
 * Only acts when the launcher shows up right after the TV wakes or starts: if the system already
 * brought the app back, nothing happens. Never more than one attempt per wake, and never when the
 * user had already come back to the launcher before turning the TV off.
 *
 * Main thread only.
 */
object ResumeController {
	private enum class Trigger { WAKE, BOOT }

	private val handler = Handler(Looper.getMainLooper())
	private var attached = false
	private var screenOff = false

	private var trigger: Trigger? = null
	private var triggerExpiresAt = 0L

	// The launcher is in front and a restore is being prepared
	private var evaluating = false

	// Restored during the TV startup: the stock home can still start late and cover it, once
	private var bootRestored: LastDestination? = null
	private var bootRestoredAt = 0L

	/** Destination offered to the user after a TV restart. */
	val prompt = mutableStateOf<LastDestination?>(null)

	fun attach(context: Context) {
		if (attached) return
		attached = true
		val app = context.applicationContext
		app.registerReceiver(object : BroadcastReceiver() {
			override fun onReceive(context: Context, intent: Intent) {
				when (intent.action) {
					Intent.ACTION_SCREEN_OFF -> onScreenOff(app)
					Intent.ACTION_SCREEN_ON -> onScreenOn(app)
				}
			}
		}, IntentFilter().apply {
			addAction(Intent.ACTION_SCREEN_OFF)
			addAction(Intent.ACTION_SCREEN_ON)
		})

		val uptime = SystemClock.elapsedRealtime()
		if (uptime < BOOT_WINDOW_MS) arm(Trigger.BOOT, BOOT_WINDOW_MS - uptime)
	}

	private fun onScreenOff(context: Context) {
		bootRestored = null
		disarm("screen off")
		prompt.value = null
		screenOff = true
		Timber.i("Resume: screen off, left=${LastDestinationStore.isLeft(context)}")
	}

	private fun onScreenOn(context: Context) {
		screenOff = false
		Timber.i("Resume: screen on, launcher in front=${HomeOverride.launcherInFront}")
		// The TV can also wake during its startup: keep the boot rules then
		if (trigger != Trigger.BOOT) arm(Trigger.WAKE, WAKE_WINDOW_MS)
		if (HomeOverride.launcherInFront) evaluate(context)
	}

	fun onLauncherResumed(context: Context) {
		val app = context.applicationContext
		// Still the screen turning off or on, not the user coming back
		if (screenOff) return
		if (armedTrigger() != null) return evaluate(app)

		val covered = bootRestored
		bootRestored = null
		if (covered != null && SystemClock.elapsedRealtime() - bootRestoredAt < BOOT_COVERED_MS) {
			Timber.i("Resume: covered by the stock home, opening again")
			// Not right away: HomeOverrideService would think the launcher was covered and bring it back
			handler.postDelayed({
				waitForNetwork(app, covered, Trigger.WAKE, SystemClock.elapsedRealtime() + NETWORK_TIMEOUT_MS)
			}, SETTLE_MS)
		} else {
			LastDestinationStore.markLeft(app)
		}
	}

	/** Something was opened from the launcher, or the user is using it: forget the pending restore. */
	fun onUserAction(context: Context) {
		if (trigger == null || prompt.value != null) return
		disarm("user action")
		LastDestinationStore.markLeft(context)
	}

	fun acceptPrompt(context: Context) {
		val destination = prompt.value ?: return
		prompt.value = null
		waitForNetwork(context.applicationContext, destination, Trigger.BOOT, SystemClock.elapsedRealtime() + NETWORK_TIMEOUT_MS)
	}

	fun dismissPrompt(context: Context) {
		prompt.value = null
		LastDestinationStore.markLeft(context)
	}

	private fun arm(newTrigger: Trigger, windowMs: Long) {
		trigger = newTrigger
		triggerExpiresAt = SystemClock.elapsedRealtime() + windowMs
	}

	private fun disarm(reason: String) {
		if (trigger != null) Timber.i("Resume: $trigger ended ($reason)")
		trigger = null
		evaluating = false
		handler.removeCallbacksAndMessages(null)
	}

	private fun armedTrigger(): Trigger? {
		if (!evaluating && SystemClock.elapsedRealtime() > triggerExpiresAt) trigger = null
		return trigger
	}

	private fun evaluate(context: Context) {
		if (evaluating) return
		val current = armedTrigger() ?: return
		val destination = LastDestinationStore.read(context)
		val refusal = when {
			destination == null -> "nothing to resume"
			LastDestinationStore.isLeft(context) -> "user was on the launcher"
			current == Trigger.WAKE && !LastDestinationStore.isResumeOnWakeEnabled(context) -> "off for wake"
			current == Trigger.BOOT && LastDestinationStore.getBootPolicy(context) == BootPolicy.DISABLED -> "off for restart"
			else -> null
		}
		if (refusal != null || destination == null) {
			disarm(refusal.orEmpty())
			LastDestinationStore.markLeft(context)
			return
		}

		evaluating = true
		// Let the system finish waking up: it can still bring the app back by itself
		handler.postDelayed({
			if (current == Trigger.BOOT && LastDestinationStore.getBootPolicy(context) == BootPolicy.PROMPT) {
				disarm("asking the user")
				prompt.value = destination
			} else {
				waitForNetwork(context, destination, current, SystemClock.elapsedRealtime() + NETWORK_TIMEOUT_MS)
			}
		}, SETTLE_MS)
	}

	/** Streaming apps opened before the Wi-Fi is back can stay stuck on their loading screen. */
	private fun waitForNetwork(context: Context, destination: LastDestination, current: Trigger, deadline: Long) {
		if (!HomeOverride.launcherInFront) {
			// Covered for a moment (stock home) or something else opened: try again if the launcher comes back in time
			evaluating = false
			return
		}
		if (CastActivity.isVisible || CastReceiver.connectionState.value is ConnectionState.Streaming) {
			return disarm("PC screen has priority")
		}
		if (destination.kind == DestinationKind.INPUT || isOnline(context)) {
			disarm("restoring")
			restore(context, destination, current)
			return
		}
		if (SystemClock.elapsedRealtime() > deadline) {
			disarm("no network")
			LastDestinationStore.markLeft(context)
			return
		}
		handler.postDelayed({ waitForNetwork(context, destination, current, deadline) }, NETWORK_CHECK_MS)
	}

	private fun isOnline(context: Context): Boolean {
		val manager = context.getSystemService(ConnectivityManager::class.java)
		val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
		return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
	}

	private fun restore(context: Context, destination: LastDestination, current: Trigger) {
		val saved = runCatching { Intent.parseUri(destination.intentUri, Intent.URI_INTENT_SCHEME) }.getOrNull()
		val app = destination.packageName?.let {
			context.packageManager.getLeanbackLaunchIntentForPackage(it) ?: context.packageManager.getLaunchIntentForPackage(it)
		}
		// A program link goes back to its channel, even if the app forgot it. The app alone is the fallback.
		for (intent in listOfNotNull(saved, app)) {
			try {
				context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
				Timber.i("Resume: opened ${destination.packageName} ($current)")
				if (current == Trigger.BOOT) {
					bootRestored = destination
					bootRestoredAt = SystemClock.elapsedRealtime()
				}
				return
			} catch (error: Exception) {
				Timber.w(error, "Resume: unable to open ${destination.packageName}")
			}
		}
		LastDestinationStore.markLeft(context)
	}

	// Launcher showing up later than this after a wake: the user pressed Home
	private const val WAKE_WINDOW_MS = 8_000L
	private const val BOOT_WINDOW_MS = 3 * 60_000L
	private const val BOOT_COVERED_MS = 30_000L
	private const val SETTLE_MS = 900L
	private const val NETWORK_CHECK_MS = 300L
	private const val NETWORK_TIMEOUT_MS = 20_000L
}
