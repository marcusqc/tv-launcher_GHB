package nl.ndat.tvlauncher.data.web

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import nl.ndat.tvlauncher.data.sqldelight.App

/**
 * Websites shown as app cards. They open in Brave (or the default browser if Brave is missing),
 * and each site reuses its own tab instead of opening a new one on every click.
 */
object WebShortcuts {
	const val ID_PREFIX = "web:"
	const val BROWSER_PACKAGE = "com.brave.browser"

	// Chromium reuses the tab that was opened with the same application id
	private const val EXTRA_APPLICATION_ID = "com.android.browser.application_id"

	data class Site(val name: String, val url: String, val color: Int)

	val sites = listOf(
		Site(name = "WatchSeries", url = "https://watchseries.bar", color = 0xFF1B2A1B.toInt()),
	)

	fun isWebApp(app: App) = app.id.startsWith(ID_PREFIX)

	fun toApps(context: Context): List<App> {
		val browserInstalled = try {
			context.packageManager.getApplicationInfo(BROWSER_PACKAGE, 0).enabled
		} catch (_: Exception) {
			false
		}

		return sites.map { site ->
			val host = Uri.parse(site.url).host ?: site.url
			val intent = Intent(Intent.ACTION_VIEW, Uri.parse(site.url))
				.addCategory(Intent.CATEGORY_BROWSABLE)
				.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
				.putExtra(EXTRA_APPLICATION_ID, "tvlauncher:$host")
			if (browserInstalled) intent.setPackage(BROWSER_PACKAGE)

			App(
				id = "$ID_PREFIX$host",
				displayName = site.name,
				// Not a real package: keeps web cards apart from the Brave app itself
				packageName = "$ID_PREFIX$host",
				launchIntentUriDefault = intent.toUri(0),
				launchIntentUriLeanback = null,
				favoriteOrder = null,
			)
		}
	}

	/** 16:9 banner: site color, browser icon on the left, site name. */
	fun createBanner(context: Context, app: App, widthPx: Int, heightPx: Int): Drawable {
		val site = sites.firstOrNull { "$ID_PREFIX${Uri.parse(it.url).host}" == app.id }
		val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
		val canvas = Canvas(bitmap)
		canvas.drawColor(site?.color ?: Color.DKGRAY)

		val iconSize = (heightPx * 0.42f).toInt()
		val margin = (heightPx * 0.12f)
		val browserIcon = try {
			context.packageManager.getApplicationIcon(BROWSER_PACKAGE)
		} catch (_: Exception) {
			null
		}
		browserIcon?.toBitmap(iconSize, iconSize)?.let { icon ->
			canvas.drawBitmap(icon, margin, (heightPx - iconSize) / 2f, null)
		}

		val textLeft = if (browserIcon != null) margin * 2 + iconSize else margin
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			color = Color.WHITE
			typeface = Typeface.DEFAULT_BOLD
			textSize = heightPx * 0.2f
		}
		val maxTextWidth = widthPx - textLeft - margin
		while (paint.measureText(app.displayName) > maxTextWidth && paint.textSize > 8f) paint.textSize -= 1f
		val baseline = heightPx / 2f - (paint.descent() + paint.ascent()) / 2f
		canvas.drawText(app.displayName, textLeft, baseline, paint)

		return BitmapDrawable(context.resources, bitmap)
	}
}
