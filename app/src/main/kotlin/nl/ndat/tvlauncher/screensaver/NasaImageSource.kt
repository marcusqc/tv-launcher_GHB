package nl.ndat.tvlauncher.screensaver

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import nl.ndat.tvlauncher.data.suggestion.Http
import nl.ndat.tvlauncher.data.suggestion.arr
import nl.ndat.tvlauncher.data.suggestion.num
import nl.ndat.tvlauncher.data.suggestion.obj
import nl.ndat.tvlauncher.data.suggestion.str
import timber.log.Timber
import java.net.URLEncoder
import kotlin.math.ceil

data class SpaceImage(
	val title: String,
	/** Large version (~1920 px); [fallbackUrl] is the medium one, used if the large file is missing. */
	val url: String,
	val fallbackUrl: String,
	val credit: String,
	val year: String?,
)

/**
 * NASA Image and Video Library (images-api.nasa.gov): free, no API key.
 * NASA images are generally not copyrighted; each one is shown with its credit.
 */
object NasaImageSource {
	private const val API = "https://images-api.nasa.gov/search"
	private const val MAX_PAGES = 5

	// Results that are about the program rather than pictures of space (press events, logos, staff...)
	private val excludedWords = listOf(
		"press", "conference", "briefing", "emblem", "insignia", "patch", "logo", "portrait",
		"meeting", "engineer", "technician", "install", "ceremony", "award", "visit", "interview",
		"model", "mockup", "diagram", "infographic", "chart", "graphic", "artist", "illustration",
		"rendering", "launch control", "panel discussion", "mirror", "test", "packing", "spectrum",
		"cryocooler", "rollout", "prelaunch", "deployment", "clean room", "cleanroom", "worker",
		"inflight", "crew portrait", "training", "anniversary", "revealed",
		// Red/blue 3D pictures, videos and lab shots look bad full screen
		"stereo", "3-d", "3d", "anaglyph", "animation", "simulation", "sample", "celebrates",
		"instrument", "component",
	)
	// Matches at the start of a word only: "test" excludes "Tests" but not "Latest"
	private val excludedTitle = Regex(
		excludedWords.joinToString("|", prefix = "\\b(", postfix = ")") { Regex.escape(it) },
		RegexOption.IGNORE_CASE,
	)
	private val excludedDescription = listOf("artist's concept", "artist concept", "technicians", "engineers", "clean room")

	suspend fun fetch(gallery: SpaceGallery): List<SpaceImage> = coroutineScope {
		gallery.allSearches
			.map { search ->
				async {
					runCatching { search(search) }
						.onFailure { Timber.w(it, "NASA search failed: $search") }
						.getOrDefault(emptyList())
				}
			}
			.awaitAll()
			.flatten()
			.distinctBy { it.url }
			.shuffled()
	}

	private suspend fun search(search: NasaSearch): List<SpaceImage> {
		val params = buildString {
			append("q=").append(URLEncoder.encode(search.query, "UTF-8"))
			search.center?.let { append("&center=").append(URLEncoder.encode(it, "UTF-8")) }
			append("&media_type=image")
		}
		val first = Http.getJson("$API?$params&page=1")
		val hits = first.obj("collection").obj("metadata").num("total_hits") ?: 0.0
		val pages = ceil(hits / 100.0).toInt().coerceIn(1, MAX_PAGES)
		// A random page so the slideshow changes from one night to the next
		val page = (1..pages).random()
		val json = if (page == 1) first else Http.getJson("$API?$params&page=$page")
		return parse(json.obj("collection").arr("items"))
	}

	private fun parse(items: JsonArray): List<SpaceImage> = items.mapNotNull { item ->
		val data = item.arr("data").firstOrNull() ?: return@mapNotNull null
		val title = data.str("title")?.trim().orEmpty()
		val description = data.str("description").orEmpty()
		val preview = item.arr("links").firstOrNull()?.str("href") ?: return@mapNotNull null
		val nasaId = data.str("nasa_id") ?: return@mapNotNull null
		// Titles without spaces are file codes ("KSC-08pd2557", "Webb_first_deep_field"), not real captions
		if (title.isEmpty() || ' ' !in title || '_' in title) return@mapNotNull null
		if (excludedTitle.containsMatchIn(title)) return@mapNotNull null
		if (excludedDescription.any { description.contains(it, ignoreCase = true) }) return@mapNotNull null

		// Preview links end in ~thumb / ~small / ~medium; the same folder has a ~large version
		val base = preview.substringBeforeLast('/') + "/" + nasaId
		val ext = preview.substringAfterLast('.', "jpg")
		SpaceImage(
			title = title,
			url = "$base~large.$ext",
			fallbackUrl = "$base~medium.$ext",
			credit = data.str("secondary_creator") ?: data.str("photographer") ?: "NASA ${data.str("center").orEmpty()}".trim(),
			year = data.str("date_created")?.take(4),
		)
	}
}
