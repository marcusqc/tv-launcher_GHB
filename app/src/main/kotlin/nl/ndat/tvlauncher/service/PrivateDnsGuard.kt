package nl.ndat.tvlauncher.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean

/**
 * After a power cut the clock can restart in the past. The private DNS certificate is then refused,
 * which blocks all internet access, including the time sync that would fix the clock.
 *
 * When the clock is wrong, private DNS is made optional until the time is synced (60 s at most),
 * then the ad blocking DNS is turned back on. Needs WRITE_SECURE_SETTINGS.
 */
@SuppressLint("ApplySharedPref") // The state must be on disk before the setting changes
object PrivateDnsGuard {
	private const val MODE = "private_dns_mode"
	private const val SPECIFIER = "private_dns_specifier"
	private const val MODE_STRICT = "hostname"
	private const val MODE_OPTIONAL = "opportunistic"

	private const val PREFERENCES = "private_dns_guard"
	private const val KEY_LAST_TIME = "last_time"
	private const val KEY_RESTORE = "restore"

	private const val MIN_YEAR = 2026
	private const val CHECK_MS = 2_000L
	private const val TIMEOUT_MS = 60_000L

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private val running = AtomicBoolean(false)

	/** Checks the clock on every network connection: after a power cut the router can start after the TV. */
	fun start(context: Context) {
		val app = context.applicationContext
		if (app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return

		try {
			// The process was killed before it could turn the ad blocking DNS back on
			restore(app)
			app.getSystemService(ConnectivityManager::class.java)
				.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
					override fun onAvailable(network: Network) {
						scope.launch { check(app) }
					}
				})
		} catch (error: Exception) {
			Timber.e(error, "Unable to start the private DNS guard")
		}
	}

	/** Remembers the current time, to notice later that the clock went back. */
	fun rememberTime(context: Context) {
		if (running.get() || isClockWrong(context)) return
		preferences(context).edit().putLong(KEY_LAST_TIME, System.currentTimeMillis()).apply()
	}

	private suspend fun check(context: Context) {
		if (!running.compareAndSet(false, true)) return
		try {
			if (!isClockWrong(context)) return
			val resolver = context.contentResolver
			if (Settings.Global.getString(resolver, MODE) != MODE_STRICT) return
			if (Settings.Global.getString(resolver, SPECIFIER).isNullOrBlank()) return

			Timber.w("Clock is wrong, private DNS made optional until the time is synced")
			preferences(context).edit().putBoolean(KEY_RESTORE, true).commit()
			try {
				Settings.Global.putString(resolver, MODE, MODE_OPTIONAL)
				// elapsedRealtime doesn't move when the clock is corrected
				val end = SystemClock.elapsedRealtime() + TIMEOUT_MS
				while (isClockWrong(context) && SystemClock.elapsedRealtime() < end) delay(CHECK_MS)

				if (isClockWrong(context)) {
					Timber.w("Time not synced after 60 s")
					// In case the remembered time itself was wrong (clock once set in the future)
					preferences(context).edit().remove(KEY_LAST_TIME).commit()
				} else {
					Timber.i("Time synced")
				}
			} finally {
				restore(context)
			}
		} catch (error: Exception) {
			Timber.e(error, "Private DNS guard failed")
		} finally {
			running.set(false)
			rememberTime(context)
		}
	}

	private fun restore(context: Context) {
		if (!preferences(context).getBoolean(KEY_RESTORE, false)) return
		// Leave it alone if the setting was changed by hand in the meantime
		if (Settings.Global.getString(context.contentResolver, MODE) == MODE_OPTIONAL) {
			Settings.Global.putString(context.contentResolver, MODE, MODE_STRICT)
			Timber.i("Private DNS turned back on")
		}
		preferences(context).edit().remove(KEY_RESTORE).commit()
	}

	/**
	 * The year alone isn't enough: Android moves a lost clock up to the firmware date (July 2026 on
	 * this TV). So also compare with the last known time and the installation of this version.
	 */
	private fun isClockWrong(context: Context): Boolean {
		if (Calendar.getInstance().get(Calendar.YEAR) < MIN_YEAR) return true
		val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
		val lastTime = preferences(context).getLong(KEY_LAST_TIME, 0L)
		return System.currentTimeMillis() < maxOf(installed, lastTime)
	}

	private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
