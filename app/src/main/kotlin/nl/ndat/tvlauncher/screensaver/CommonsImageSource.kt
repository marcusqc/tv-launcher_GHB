package nl.ndat.tvlauncher.screensaver

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import nl.ndat.tvlauncher.data.suggestion.Http
import nl.ndat.tvlauncher.data.suggestion.arr
import nl.ndat.tvlauncher.data.suggestion.num
import nl.ndat.tvlauncher.data.suggestion.obj
import nl.ndat.tvlauncher.data.suggestion.str
import timber.log.Timber
import java.net.URLEncoder

/**
 * Wikimedia Commons (free licences: CC BY, CC BY-SA, CC0...). Each picture is shown with its
 * author and licence, which those licences require.
 */
object CommonsImageSource {
	private const val API = "https://commons.wikimedia.org/w/api.php"
	private const val PAGE_SIZE = 50
	// Wikimedia asks every client to identify itself
	const val USER_AGENT = "TVLauncherGHB/3.7 (Android TV launcher screensaver)"

	private val tags = Regex("<[^>]+>")
	private val leadingDate = Regex("^\\d{4}-\\d{2}-\\d{2}[-_ ]*")
	private val trailingCode = Regex("[-_ ]+(L?\\d{3,}|IMG\\S*|DSC\\S*)$", RegexOption.IGNORE_CASE)
	private val yearInText = Regex("\\b(19|20)\\d{2}\\b")
	// Old Panoramio imports end in " - panoramio" or " - panoramio (3)"
	private val panoramio = Regex("\\s*-\\s*panoramio(\\s*\\(\\d+\\))?$", RegexOption.IGNORE_CASE)

	suspend fun fetch(categories: List<String>): List<SpaceImage> = coroutineScope {
		categories
			.map { category ->
				async {
					runCatching { search(category) }
						.onFailure { Timber.w(it, "Commons search failed: $category") }
						.getOrDefault(emptyList())
				}
			}
			.awaitAll()
			.flatten()
	}

	private suspend fun search(category: String): List<SpaceImage> {
		// A random page so the slideshow changes from one night to the next; page 1 if that one is empty
		val offset = (0..4).random() * PAGE_SIZE
		return query(category, offset).ifEmpty { if (offset > 0) query(category, 0) else emptyList() }
	}

	private suspend fun query(category: String, offset: Int): List<SpaceImage> {
		val params = mapOf(
			"action" to "query",
			"format" to "json",
			"generator" to "search",
			"gsrsearch" to "deepcategory:\"$category\" filetype:bitmap",
			"gsrnamespace" to "6",
			"gsrlimit" to "$PAGE_SIZE",
			"gsroffset" to "$offset",
			"prop" to "imageinfo",
			"iiprop" to "url|size|extmetadata",
			"iiurlwidth" to "1920",
			"iiextmetadatafilter" to "Artist|LicenseShortName|ObjectName|DateTimeOriginal",
		).entries.joinToString("&") { (key, value) -> "$key=" + URLEncoder.encode(value, "UTF-8") }

		val json = Http.getJson("$API?$params", mapOf("User-Agent" to USER_AGENT))
		val pages = json.obj("query").obj("pages") ?: return emptyList()
		return pages.values.mapNotNull { page -> parse(page as? JsonObject ?: return@mapNotNull null) }
	}

	private fun parse(page: JsonObject): SpaceImage? {
		val info = page.arr("imageinfo").firstOrNull() ?: return null
		val width = info.num("width") ?: return null
		val height = info.num("height") ?: return null
		// Landscape pictures only, sharp enough for the TV (very wide panoramas crop badly)
		if (width < 1600 || width / height !in 1.3..2.4) return null
		val thumb = info.str("thumburl") ?: return null

		val meta = info.obj("extmetadata")
		fun meta(key: String) = meta.obj(key).str("value")?.replace(tags, "")?.trim()?.ifBlank { null }

		val fileName = page.str("title").orEmpty().removePrefix("File:").substringBeforeLast('.')
		val title = (meta("ObjectName") ?: fileName)
			.replace('_', ' ')
			.replace(leadingDate, "")
			.replace(panoramio, "")
			.replace(trailingCode, "")
			.trim()
		val author = meta("Artist")?.lineSequence()?.first()?.take(50)
		val credit = listOfNotNull(author, meta("LicenseShortName")).joinToString(" · ")
		val year = (meta("DateTimeOriginal") ?: fileName).let { yearInText.find(it)?.value }

		return SpaceImage(
			title = title.ifBlank { fileName },
			url = thumb,
			fallbackUrl = thumb.replace("/1920px-", "/1280px-"),
			credit = credit,
			year = year,
		)
	}
}

/** All the pictures of a gallery: NASA searches and Commons categories, mixed. */
object ScreensaverImages {
	suspend fun fetch(gallery: SpaceGallery): List<SpaceImage> = coroutineScope {
		val nasa = async { NasaImageSource.fetch(gallery) }
		val commons = async { CommonsImageSource.fetch(gallery.allCommonsCategories) }
		(nasa.await() + commons.await()).distinctBy { it.url }.shuffled()
	}
}
