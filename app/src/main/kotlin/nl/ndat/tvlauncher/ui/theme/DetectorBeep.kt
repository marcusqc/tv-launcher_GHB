package nl.ndat.tvlauncher.ui.theme

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.core.content.edit
import timber.log.Timber
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Short "ghost detector" chirp played when switching tabs. Synthesized on the fly (two rising
 * blips), so there is no sound file. Can be switched off with the ghost logo in the toolbar.
 */
object DetectorBeep {
	private const val PREFS = "ghb_theme"
	private const val KEY_ENABLED = "tab_beep"
	private const val SAMPLE_RATE = 22_050
	private const val VOLUME = 0.22

	private val samples: ShortArray by lazy { synthesize() }
	private var track: AudioTrack? = null

	fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, true)

	fun setEnabled(context: Context, enabled: Boolean) = prefs(context).edit { putBoolean(KEY_ENABLED, enabled) }

	fun playIfEnabled(context: Context) {
		if (isEnabled(context)) play()
	}

	@Synchronized
	fun play() {
		try {
			val audio = track ?: AudioTrack.Builder()
				.setAudioAttributes(
					AudioAttributes.Builder()
						.setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
						.setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
						.build()
				)
				.setAudioFormat(
					AudioFormat.Builder()
						.setEncoding(AudioFormat.ENCODING_PCM_16BIT)
						.setSampleRate(SAMPLE_RATE)
						.setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
						.build()
				)
				.setTransferMode(AudioTrack.MODE_STATIC)
				.setBufferSizeInBytes(samples.size * 2)
				.build()
				.also {
					it.write(samples, 0, samples.size)
					track = it
				}

			audio.stop()
			audio.reloadStaticData()
			audio.play()
		} catch (error: Exception) {
			Timber.w(error, "Detector beep failed")
		}
	}

	/** Two quick rising blips: 1.5 → 2.4 kHz, then 2.0 → 3.0 kHz, with soft edges. */
	private fun synthesize(): ShortArray {
		fun blip(fromHz: Double, toHz: Double, ms: Int): List<Short> {
			val count = SAMPLE_RATE * ms / 1000
			val fade = SAMPLE_RATE * 6 / 1000
			var phase = 0.0
			return List(count) { i ->
				val t = i.toDouble() / count
				phase += 2 * PI * (fromHz + (toHz - fromHz) * t) / SAMPLE_RATE
				val envelope = min(1.0, min(i, count - 1 - i).toDouble() / fade)
				(sin(phase) * envelope * VOLUME * Short.MAX_VALUE).toInt().toShort()
			}
		}

		val gap = List(SAMPLE_RATE * 35 / 1000) { 0.toShort() }
		return (blip(1500.0, 2400.0, 55) + gap + blip(2000.0, 3000.0, 45)).toShortArray()
	}

	private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
