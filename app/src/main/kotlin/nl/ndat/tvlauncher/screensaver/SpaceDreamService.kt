package nl.ndat.tvlauncher.screensaver

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.service.dreams.DreamService
import android.view.KeyEvent
import android.view.WindowManager

/** System screensaver ("Dream") showing the chosen NASA gallery. */
class SpaceDreamService : DreamService() {
	private var slideshow: SpaceSlideshowView? = null

	override fun onAttachedToWindow() {
		super.onAttachedToWindow()
		isInteractive = false
		isFullscreen = true
		isScreenBright = true
		slideshow = SpaceSlideshowView(this).also { setContentView(it) }
	}

	override fun onDreamingStarted() {
		super.onDreamingStarted()
		slideshow?.start()
	}

	override fun onDreamingStopped() {
		slideshow?.stop()
		super.onDreamingStopped()
	}

	override fun onDetachedFromWindow() {
		slideshow?.stop()
		slideshow = null
		super.onDetachedFromWindow()
	}

	companion object {
		private const val KEY_COMPONENTS = "screensaver_components"
		private const val KEY_DEFAULT = "screensaver_default_component"
		private const val KEY_ENABLED = "screensaver_enabled"

		fun component(context: Context) = ComponentName(context, SpaceDreamService::class.java)

		fun isSelected(context: Context): Boolean =
			Settings.Secure.getString(context.contentResolver, KEY_COMPONENTS)
				?.contains(component(context).flattenToString()) == true

		/** Writing the system screensaver needs WRITE_SECURE_SETTINGS (granted once over ADB). */
		fun canSelect(context: Context): Boolean =
			context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

		/** Makes this the system screensaver. Returns false if the permission is missing. */
		fun select(context: Context): Boolean {
			if (!canSelect(context)) return false
			val value = component(context).flattenToString()
			return try {
				Settings.Secure.putString(context.contentResolver, KEY_COMPONENTS, value)
				Settings.Secure.putString(context.contentResolver, KEY_DEFAULT, value)
				Settings.Secure.putInt(context.contentResolver, KEY_ENABLED, 1)
				true
			} catch (_: SecurityException) {
				false
			}
		}

		fun openPreview(context: Context) {
			try {
				context.startActivity(
					Intent(context, ScreensaverPreviewActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
				)
			} catch (_: ActivityNotFoundException) {
			}
		}
	}
}

/** Full-screen preview of the slideshow; any key closes it. */
class ScreensaverPreviewActivity : Activity() {
	private lateinit var slideshow: SpaceSlideshowView

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
		slideshow = SpaceSlideshowView(this)
		setContentView(slideshow)
	}

	override fun onStart() {
		super.onStart()
		slideshow.start()
	}

	override fun onStop() {
		slideshow.stop()
		super.onStop()
	}

	override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
		finish()
		return true
	}
}
