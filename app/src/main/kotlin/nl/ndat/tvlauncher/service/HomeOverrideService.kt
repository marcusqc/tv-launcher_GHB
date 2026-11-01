package nl.ndat.tvlauncher.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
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
		HomeOverride.stateVersion.intValue++
	}

	override fun onUnbind(intent: Intent?): Boolean {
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

		val intent = Intent(this, LauncherActivity::class.java)
			.setAction(Intent.ACTION_MAIN)
			.addCategory(Intent.CATEGORY_HOME)
			.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
		try {
			startActivity(intent)
		} catch (error: Exception) {
			Timber.e(error, "Unable to open launcher")
		}
	}

	override fun onInterrupt() = Unit

	private companion object {
		const val LAUNCH_DEBOUNCE_MS = 750L
		const val HOME_KEY_DELAY_MS = 250L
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
	fun isActive(context: Context): Boolean = isServiceEnabled(context) && isEnabled(context)
}
