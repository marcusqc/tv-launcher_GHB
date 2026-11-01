package nl.ndat.tvlauncher.screensaver

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import nl.ndat.tvlauncher.R

/**
 * One NASA Image Library search. [center] limits it to the NASA center that publishes the science
 * images (e.g. Goddard and JPL for Hubble), which leaves out press events and hardware photos.
 */
data class NasaSearch(val query: String, val center: String? = null)

/**
 * Image galleries for the screensaver: NASA Image Library searches and/or Wikimedia Commons
 * categories ([commons], searched with their subcategories).
 */
enum class SpaceGallery(
	@StringRes val label: Int,
	val searches: List<NasaSearch>,
	val commons: List<String> = emptyList(),
) {
	HUBBLE(
		R.string.gallery_hubble, listOf(
			NasaSearch("hubble nebula", "GSFC"),
			NasaSearch("hubble nebula", "JPL"),
			NasaSearch("hubble galaxy", "GSFC"),
			NasaSearch("hubble galaxy", "JPL"),
			NasaSearch("hubble star cluster", "GSFC"),
		)
	),

	// The NASA library has few Webb science images: they are mostly published by STScI
	WEBB(
		R.string.gallery_webb, listOf(
			NasaSearch("webb", "STScI"),
			NasaSearch("webb", "STScI (Webb)"),
			NasaSearch("webb image", "JPL"),
			NasaSearch("nircam"),
		)
	),
	ISS(R.string.gallery_iss, listOf(NasaSearch("earth observations", "JSC"))),
	APOLLO(
		R.string.gallery_apollo, listOf(
			NasaSearch("apollo lunar surface", "JSC"),
			NasaSearch("apollo earthrise"),
		)
	),
	MARS(
		R.string.gallery_mars, listOf(
			NasaSearch("mars curiosity panorama", "JPL"),
			NasaSearch("perseverance mars surface", "JPL"),
			NasaSearch("mars rover view", "JPL"),
		)
	),
	EARTH(
		R.string.gallery_earth, listOf(
			NasaSearch("blue marble"),
			NasaSearch("earth from space", "GSFC"),
			NasaSearch("aurora from space"),
		)
	),

	// Street-level night photos of the city, from Wikimedia Commons
	NEW_YORK(
		R.string.gallery_new_york, emptyList(), listOf(
			"Night in New York City",
			"New York City night skylines",
		)
	),
	ALL(R.string.gallery_all, emptyList());

	/** Searches to run for this gallery ("All" mixes every other gallery). */
	val allSearches: List<NasaSearch>
		get() = if (this == ALL) entries.filter { it != ALL }.flatMap { it.searches } else searches

	val allCommonsCategories: List<String>
		get() = if (this == ALL) entries.filter { it != ALL }.flatMap { it.commons } else commons
}

/** Screensaver preferences (gallery choice, delay between images). */
object ScreensaverSettings {
	private const val PREFS = "screensaver"
	private const val KEY_GALLERY = "gallery"
	private const val KEY_INTERVAL = "interval_seconds"

	val intervalChoices = listOf(15, 30, 60)

	fun gallery(context: Context): SpaceGallery {
		val name = prefs(context).getString(KEY_GALLERY, null)
		return SpaceGallery.entries.firstOrNull { it.name == name } ?: SpaceGallery.HUBBLE
	}

	fun setGallery(context: Context, gallery: SpaceGallery) =
		prefs(context).edit { putString(KEY_GALLERY, gallery.name) }

	fun intervalSeconds(context: Context): Int = prefs(context).getInt(KEY_INTERVAL, 30)

	fun setIntervalSeconds(context: Context, seconds: Int) =
		prefs(context).edit { putInt(KEY_INTERVAL, seconds) }

	private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
