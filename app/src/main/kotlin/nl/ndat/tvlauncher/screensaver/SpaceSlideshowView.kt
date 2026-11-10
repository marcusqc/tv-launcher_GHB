package nl.ndat.tvlauncher.screensaver

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import nl.ndat.tvlauncher.R
import timber.log.Timber

/**
 * Full-screen NASA slideshow: cross-fade between two images with a slow zoom ("Ken Burns"),
 * and the image's title and credit in the bottom-left corner.
 */
class SpaceSlideshowView(context: Context) : FrameLayout(context) {
	private val images = listOf(newImageView(), newImageView())
	private var front = 0

	private val title = newText(26f, Typeface.BOLD)
	private val credit = newText(15f, Typeface.NORMAL).apply { alpha = 0.8f }
	private val caption = LinearLayout(context).apply {
		orientation = LinearLayout.VERTICAL
		setPadding(dp(48), dp(80), dp(48), dp(36))
		background = GradientDrawable(
			GradientDrawable.Orientation.BOTTOM_TOP,
			intArrayOf(Color.argb(170, 0, 0, 0), Color.TRANSPARENT),
		)
		addView(title)
		addView(credit)
		alpha = 0f
	}
	private val status = newText(20f, Typeface.NORMAL).apply {
		gravity = Gravity.CENTER
		alpha = 0.7f
	}

	private var scope: CoroutineScope? = null
	private var job: Job? = null

	init {
		setBackgroundColor(Color.BLACK)
		images.forEach { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
		addView(caption, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
		addView(status, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
	}

	fun start() {
		if (job?.isActive == true) return
		val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
		job = newScope.launch { run() }
	}

	fun stop() {
		scope?.cancel()
		scope = null
		job = null
		images.forEach {
			it.animate().cancel()
			// Let the full screen photos go once the screensaver ends
			it.setImageDrawable(null)
		}
	}

	private suspend fun run() {
		val gallery = ScreensaverSettings.gallery(context)
		val interval = ScreensaverSettings.intervalSeconds(context) * 1000L
		status.text = context.getString(R.string.screensaver_loading, context.getString(gallery.label))
		status.alpha = 0.7f

		var queue = emptyList<SpaceImage>()
		var index = 0
		while (scope?.isActive == true) {
			if (index >= queue.size) {
				queue = ScreensaverImages.fetch(gallery)
				index = 0
				if (queue.isEmpty()) {
					status.text = context.getString(R.string.screensaver_offline)
					status.alpha = 0.7f
					delay(60_000)
					continue
				}
			}

			val image = queue[index++]
			val drawable = load(image.url) ?: load(image.fallbackUrl) ?: continue
			show(drawable, image, interval)
			// Load the next one in the background so the change is instant
			queue.getOrNull(index)?.let { prefetch(it.url) }
			delay(interval)
		}
	}

	private suspend fun load(url: String): Drawable? {
		val request = ImageRequest.Builder(context)
			.data(url)
			.setHeader("User-Agent", CommonsImageSource.USER_AGENT)
			.size(1920, 1080)
			// Full screen photos: keep them on disk, not in RAM
			.memoryCachePolicy(CachePolicy.DISABLED)
			.allowHardware(false)
			.build()
		return when (val result = context.imageLoader.execute(request)) {
			is SuccessResult -> result.drawable
			is ErrorResult -> {
				Timber.d("Image unavailable: $url")
				null
			}
		}
	}

	private fun prefetch(url: String) {
		context.imageLoader.enqueue(ImageRequest.Builder(context)
			.data(url)
			.setHeader("User-Agent", CommonsImageSource.USER_AGENT)
			.size(1920, 1080)
			// Full screen photos: keep them on disk, not in RAM
			.memoryCachePolicy(CachePolicy.DISABLED)
			.build())
	}

	private fun show(drawable: Drawable, image: SpaceImage, intervalMs: Long) {
		status.animate().alpha(0f).setDuration(400).start()
		val next = images[1 - front]
		val previous = images[front]
		front = 1 - front

		next.setImageDrawable(drawable)
		next.bringToFront()
		caption.bringToFront()
		status.bringToFront()

		// Slow zoom across the whole display time, alternating in / out
		val zoomIn = (0..1).random() == 0
		val (from, to) = if (zoomIn) 1.0f to 1.12f else 1.12f to 1.0f
		next.scaleX = from
		next.scaleY = from
		next.alpha = 0f
		next.animate().alpha(1f).setDuration(2_000).start()
		next.animate().scaleX(to).scaleY(to).setDuration(intervalMs + 2_000).start()
		previous.animate().alpha(0f).setDuration(2_000).start()

		title.text = image.title
		credit.text = listOfNotNull(image.credit.ifBlank { null }, image.year).joinToString(" · ")
		caption.alpha = 0f
		caption.animate().alpha(1f).setStartDelay(1_000).setDuration(1_500).start()
	}

	private fun newImageView() = ImageView(context).apply {
		scaleType = ImageView.ScaleType.CENTER_CROP
		alpha = 0f
	}

	private fun newText(sizeSp: Float, style: Int) = TextView(context).apply {
		setTextColor(Color.WHITE)
		setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
		setTypeface(typeface, style)
		setShadowLayer(6f, 0f, 2f, Color.BLACK)
		maxLines = 2
	}

	private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
