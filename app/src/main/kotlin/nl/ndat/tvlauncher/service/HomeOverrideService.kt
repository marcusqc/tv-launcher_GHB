package nl.ndat.tvlauncher.service

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.mutableIntStateOf
import nl.ndat.tvlauncher.LauncherActivity
import timber.log.Timber

/**
 * Replaces the stock home screen on devices that don't allow changing the default launcher (Fire OS).
 *
 * When the stock launcher's home activity comes to the front, this launcher is opened on top of it.
 * The stock launcher's other screens (search, details pages, Prime sign-up...) are left alone.
 */
class HomeOverrideService : AccessibilityService() {
	private val handler = Handler(Looper.getMainLooper())
	private var lastLaunch = 0L
	private var homeLongPressed = false

	override fun onServiceConnected() {
		super.onServiceConnected()
		Timber.i("Home override service connected")
		HomeOverride.connected = true
		HomeOverride.stateVersion.intValue++

		// TV startup: the stock home is often already on screen before this service connects,
		// so no "window changed" event will come. Open the launcher once, right after startup.
		if (SystemClock.elapsedRealtime() < BOOT_WINDOW_MS) {
			handler.postDelayed({
				if (HomeOverride.isEnabled(this)) {
					Timber.i("TV just started, opening launcher")
					openLauncher(force = true)
				}
			}, BOOT_OPEN_DELAY_MS)
		}
	}

	override fun onUnbind(intent: Intent?): Boolean {
		HomeOverride.connected = false
		HomeOverride.stateVersion.intValue++
		return super.onUnbind(intent)
	}

	// Home button: let the system handle it (so long press still opens quick settings),
	// then open this launcher on top of the stock home once the button is released
	override fun onKeyEvent(event: KeyEvent): Boolean {
		if (event.keyCode != KeyEvent.KEYCODE_HOME) return false

		when (event.action) {
			KeyEvent.ACTION_DOWN -> if (event.repeatCount > 0) homeLongPressed = true
			KeyEvent.ACTION_UP -> {
				val longPress = homeLongPressed || event.flags and KeyEvent.FLAG_CANCELED_LONG_PRESS != 0
				homeLongPressed = false
				if (!longPress && HomeOverride.isEnabled(this)) {
					Timber.i("Home button pressed, opening launcher")
					handler.postDelayed({ openLauncher(force = true) }, HOME_KEY_DELAY_MS)
				}
			}
		}
		return false
	}

	override fun onAccessibilityEvent(event: AccessibilityEvent?) {
		if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
		if (!HomeOverride.isEnabled(this) || HomeOverride.isPaused()) return

		val packageName = event.packageName?.toString() ?: return
		val className = event.className?.toString() ?: return
		if (!HomeOverride.isStockHome(packageName, className)) return

		Timber.i("Stock home detected ($className), opening launcher")
		openLauncher(force = false)
	}

	private fun openLauncher(force: Boolean) {
		// The stock launcher can send several events in a row, only react once
		val now = SystemClock.elapsedRealtime()
		if (!force && now - lastLaunch < LAUNCH_DEBOUNCE_MS) return
		lastLaunch = now

		val intent = launcherIntent()
		try {
			startActivity(intent)
		} catch (error: Exception) {
			Timber.e(error, "Unable to open launcher")
			return
		}

		// A stock home that is still starting (e.g. killed for memory while an app ran) can come back
		// on top right after, without a new window event: check that the launcher really showed up and stayed
		handler.removeCallbacksAndMessages(VERIFY_TOKEN)
		// Handler runs on uptime, which stops while the TV sleeps, unlike elapsedRealtime
		val uptime = SystemClock.uptimeMillis()
		for (delay in VERIFY_DELAYS_MS) handler.postAtTime({ verifyLauncherShown(now) }, VERIFY_TOKEN, uptime + delay)
	}

	private fun verifyLauncherShown(openedAt: Long) {
		val resumed = HomeOverride.lastLauncherResume
		val paused = HomeOverride.lastLauncherPause
		if (HomeOverride.launcherInFront) return
		// Left after being usable for a moment: the user opened something else
		if (resumed >= openedAt && paused - resumed >= MIN_SHOWN_MS) return
		if (!HomeOverride.isEnabled(this) || HomeOverride.isPaused()) return
		Timber.i("Launcher didn't stay in front, opening it again")
		lastLaunch = SystemClock.elapsedRealtime()
		try {
			startActivity(launcherIntent())
		} catch (error: Exception) {
			Timber.e(error, "Unable to open launcher")
		}
	}

	private fun launcherIntent() = Intent(this, LauncherActivity::class.java)
		.setAction(Intent.ACTION_MAIN)
		.addCategory(Intent.CATEGORY_HOME)
		.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

	override fun onInterrupt() = Unit

	private companion object {
		const val LAUNCH_DEBOUNCE_MS = 750L
		const val HOME_KEY_DELAY_MS = 250L
		val VERIFY_DELAYS_MS = longArrayOf(1_500L, 3_000L, 6_000L)
		val VERIFY_TOKEN = Any()

		// Covered faster than this after showing up: it was the stock home, not the user
		const val MIN_SHOWN_MS = 500L

		// Startup: only when the service connects in the first minutes after the TV starts
		const val BOOT_WINDOW_MS = 3 * 60_000L
		const val BOOT_OPEN_DELAY_MS = 2_000L
	}
}

object HomeOverride {
	private const val PREFERENCES = "home_override"
	private const val KEY_ENABLED = "enabled"

	// Home screens of stock launchers, by package
	private val stockHomes = mapOf(
		// Fire TV
		"com.amazon.tv.launcher" to listOf("com.amazon.tv.launcher.ui.HomeActivity"),
		// Android TV (Leanback)
		"com.google.android.tvlauncher" to listOf("com.google.android.tvlauncher.MainActivity"),
		// Google TV
		"com.google.android.apps.tv.launcherx" to listOf("com.google.android.apps.tv.launcherx.home.HomeActivity"),
	)

	/** Bumped when the service or the setting changes, so the UI can refresh. */
	val stateVersion = mutableIntStateOf(0)

	// Prefix match so variants like HomeActivity_vNext are covered
	fun isStockHome(packageName: String, className: String): Boolean =
		stockHomes[packageName]?.any { className.startsWith(it) } == true

	@Volatile
	var launcherInFront = false

	/** elapsedRealtime of the last time the launcher came to the front. */
	@Volatile
	var lastLauncherResume = 0L

	/** elapsedRealtime of the last time the launcher left the front. */
	@Volatile
	var lastLauncherPause = 0L

	/** True while the system is bound to the service in this process. */
	@Volatile
	var connected = false

	/**
	 * Turns the accessibility service back on when the setting is enabled but the service is off
	 * (Fire OS can drop it, e.g. after a restart). Needs WRITE_SECURE_SETTINGS, granted once with
	 * adb shell pm grant nl.ndat.tvlauncher android.permission.WRITE_SECURE_SETTINGS
	 *
	 * Also handles a service that is listed as enabled but never connects: when the process is
	 * killed while the TV starts (heavy load), Fire OS can keep a dead binding and never rebind.
	 * Removing the service from the list and adding it back makes the system bind it again.
	 */
	fun restoreServiceIfNeeded(context: Context): Boolean {
		if (!isEnabled(context)) return false
		val listed = isServiceEnabled(context)
		if (listed && (connected || !bindLooksStuck())) return true
		if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return listed

		try {
			val resolver = context.contentResolver
			val component = ComponentName(context, HomeOverrideService::class.java)
			val current = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
			val others = current.split(':').filter { it.isNotBlank() && ComponentName.unflattenFromString(it) != component }
			if (listed) {
				// Give the new binding time to connect before trying again
				val now = SystemClock.elapsedRealtime()
				if (now - lastRebind < BIND_GRACE_MS) return true
				lastRebind = now
				Timber.i("Home override service stuck, rebinding")
				Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, others.joinToString(":"))
			}
			val services = others + component.flattenToString()
			Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, services.joinToString(":"))
			Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
			Timber.i("Home override service turned back on")
			stateVersion.intValue++
			return true
		} catch (error: Exception) {
			Timber.e(error, "Unable to turn the home override service back on")
			return false
		}
	}

	// The system binds the service within a few seconds of the process starting; after that,
	// listed but not connected means the binding is dead
	private fun bindLooksStuck(): Boolean =
		SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime() > BIND_GRACE_MS

	private const val BIND_GRACE_MS = 15_000L
	private var lastRebind = 0L

	private var pausedUntil = 0L

	/** Don't redirect for a few seconds, e.g. while a stock screen opens through the stock home. */
	fun pauseBriefly() {
		pausedUntil = SystemClock.elapsedRealtime() + PAUSE_MS
	}

	fun isPaused(): Boolean = SystemClock.elapsedRealtime() < pausedUntil

	private const val PAUSE_MS = 3_000L

	fun isEnabled(context: Context): Boolean =
		context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

	fun setEnabled(context: Context, enabled: Boolean) {
		context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
		stateVersion.intValue++
	}

	fun isServiceEnabled(context: Context): Boolean {
		val component = ComponentName(context, HomeOverrideService::class.java)
		val enabledServices = Settings.Secure.getString(
			context.contentResolver,
			Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
		) ?: return false

		return enabledServices.split(':').any { ComponentName.unflattenFromString(it) == component }
	}

	/** The override is doing its job: service turned on and setting enabled. */
	fun isActive(context: Context): Boolean = isServiceEnabled(context) && connected && isEnabled(context)
}
