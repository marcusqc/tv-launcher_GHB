package nl.ndat.tvlauncher

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.tvprovider.media.tv.TvContractCompat
import kotlinx.coroutines.launch
import nl.ndat.tvlauncher.cast.CastReceiverService
import nl.ndat.tvlauncher.data.repository.AppRepository
import nl.ndat.tvlauncher.data.repository.ChannelRepository
import nl.ndat.tvlauncher.data.repository.InputRepository
import nl.ndat.tvlauncher.data.suggestion.SuggestionRepository
import nl.ndat.tvlauncher.service.HomeOverride
import nl.ndat.tvlauncher.service.PrivateDnsGuard
import nl.ndat.tvlauncher.service.ResumeController
import nl.ndat.tvlauncher.ui.AppBase
import nl.ndat.tvlauncher.util.DefaultLauncherHelper
import org.koin.android.ext.android.inject

@SuppressLint("RestrictedApi")
val PERMISSION_READ_CHANNELS = TvContractCompat.PERMISSION_READ_TV_LISTINGS
val PERMISSIONS = listOf(PERMISSION_READ_CHANNELS)

class LauncherActivity : ComponentActivity() {
	private val defaultLauncherHelper: DefaultLauncherHelper by inject()
	private val appRepository: AppRepository by inject()
	private val inputRepository: InputRepository by inject()
	private val channelRepository: ChannelRepository by inject()
	private val suggestionRepository: SuggestionRepository by inject()

	private val permissionsLauncher =
		registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
			// Refresh channels when permission is granted
			if (permissions[PERMISSION_READ_CHANNELS] == true) lifecycleScope.launch { channelRepository.refreshAllChannels() }
		}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)

		// Opened from the app tile (normal task): send it to the "home" instance instead of
		// keeping a second full launcher in memory. Only when that instance already exists:
		// on Fire OS, a HOME start from here with no home instance (e.g. after a TV restart)
		// brings back the Amazon home instead, so the launcher never shows.
		val isHome = intent.hasCategory(Intent.CATEGORY_HOME)
		if (!isHome && homeInstances > 0) {
			startActivity(
				Intent(this, LauncherActivity::class.java)
					.setAction(Intent.ACTION_MAIN)
					.addCategory(Intent.CATEGORY_HOME)
					.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
			)
			finish()
			@Suppress("DEPRECATION")
			overridePendingTransition(0, 0)
			return
		}

		if (isHome) {
			homeInstances++
			countedAsHome = true
		}

		// A home screen doesn't close on Back. Registered before the content so in-app navigation
		// (e.g. going back from "All apps") still takes priority.
		onBackPressedDispatcher.addCallback(this) { }

		setContent {
			AppBase()
		}

		validateDefaultLauncher()

		lifecycleScope.launch {
			repeatOnLifecycle(Lifecycle.State.RESUMED) {
				// Network, so don't hold up the local refreshes below
				launch { suggestionRepository.refresh() }

				appRepository.refreshAllApplications()
				inputRepository.refreshAllInputs()
				channelRepository.refreshAllChannels()
			}
		}
	}

	override fun onResume() {
		super.onResume()
		HomeOverride.launcherInFront = true
		HomeOverride.lastLauncherResume = SystemClock.elapsedRealtime()
		ResumeController.onLauncherResumed(this)

		PrivateDnsGuard.rememberTime(this)

		// Service listed but dead (killed during TV startup): make the system bind it again
		HomeOverride.restoreServiceIfNeeded(this)

		// Refresh the home override button after returning from the accessibility settings
		HomeOverride.stateVersion.intValue++

		// Relance la réception de l'écran du PC si le système l'a arrêtée
		CastReceiverService.sync(this)

		// Request missing permissions
		val missingPermissions = PERMISSIONS
			.filter { permission -> checkCallingOrSelfPermission(permission) != PackageManager.PERMISSION_GRANTED }
			.toTypedArray()
		if (missingPermissions.isNotEmpty()) permissionsLauncher.launch(missingPermissions)
	}

	override fun onPause() {
		HomeOverride.launcherInFront = false
		HomeOverride.lastLauncherPause = SystemClock.elapsedRealtime()
		super.onPause()
	}

	override fun onDestroy() {
		if (countedAsHome) homeInstances--
		super.onDestroy()
	}

	private var countedAsHome = false

	private companion object {
		// Live "home" instances of this activity (main thread only)
		var homeInstances = 0
	}

	private fun validateDefaultLauncher() {
		// The home override service already replaces the stock home screen (Fire OS ignores the role request,
		// so asking would show the dialog on every Home press)
		if (HomeOverride.isServiceEnabled(this)) return

		if (!defaultLauncherHelper.isDefaultLauncher() && defaultLauncherHelper.canRequestDefaultLauncher()) {
			val intent = defaultLauncherHelper.requestDefaultLauncherIntent()
			@Suppress("DEPRECATION")
			if (intent != null) startActivityForResult(intent, 0)
		}
	}

	// Using the launcher right after the TV wakes: don't take the user elsewhere
	@SuppressLint("RestrictedApi")
	override fun dispatchKeyEvent(event: KeyEvent): Boolean {
		if (event.action == KeyEvent.ACTION_DOWN) ResumeController.onUserAction(this)
		return super.dispatchKeyEvent(event)
	}

	@SuppressLint("RestrictedApi")
	override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
		// Map "menu" key to a long press on the dpad because the compose TV library doesn't do that yet
		if (keyCode == KeyEvent.KEYCODE_MENU) {
			event.startTracking()
			val longPressEvent = KeyEvent(
				SystemClock.uptimeMillis(),
				SystemClock.uptimeMillis(),
				KeyEvent.ACTION_DOWN,
				KeyEvent.KEYCODE_DPAD_CENTER,
				1
			)
			return dispatchKeyEvent(longPressEvent)
		}

		return super.onKeyDown(keyCode, event)
	}
}
