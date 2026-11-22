package nl.ndat.tvlauncher.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import nl.ndat.tvlauncher.data.sqldelight.App
import nl.ndat.tvlauncher.data.web.WebShortcuts

fun App.createDrawable(context: Context): Drawable {
	if (WebShortcuts.isWebApp(this)) {
		val density = context.resources.displayMetrics.density
		return WebShortcuts.createBanner(
			context, this,
			(MAX_IMAGE_WIDTH_DP * density).toInt(),
			(MAX_IMAGE_HEIGHT_DP * density).toInt(),
		)
	}

	val packageManager = context.packageManager
	val intent = Intent.parseUri(launchIntentUriLeanback ?: launchIntentUriDefault, 0)

	val drawable = try {
		packageManager.getActivityBanner(intent) ?: packageManager.getActivityIcon(intent)
	} catch (err: PackageManager.NameNotFoundException) {
		packageManager.defaultActivityIcon
	}
	return drawable.fitTo(context, MAX_IMAGE_WIDTH_DP, MAX_IMAGE_HEIGHT_DP)
}

// Largest app card on screen (16:9 card, 90 dp high, a bit bigger when focused)
private const val MAX_IMAGE_WIDTH_DP = 180
private const val MAX_IMAGE_HEIGHT_DP = 100

/** Some apps ship HD banners (1280x720): keep a copy at display size instead of the original. */
private fun Drawable.fitTo(context: Context, maxWidthDp: Int, maxHeightDp: Int): Drawable {
	val density = context.resources.displayMetrics.density
	val maxWidth = maxWidthDp * density
	val maxHeight = maxHeightDp * density
	if (intrinsicWidth <= 0 || intrinsicHeight <= 0) return this
	val scale = minOf(maxWidth / intrinsicWidth, maxHeight / intrinsicHeight)
	if (scale >= 1f) return this

	val width = (intrinsicWidth * scale).toInt().coerceAtLeast(1)
	val height = (intrinsicHeight * scale).toInt().coerceAtLeast(1)
	return BitmapDrawable(context.resources, toBitmap(width, height))
}
