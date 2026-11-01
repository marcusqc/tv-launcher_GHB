package nl.ndat.tvlauncher.data.suggestion

import android.content.Context
import android.content.Intent
import android.net.Uri
import nl.ndat.tvlauncher.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Live channels from Pluto TV, with what is playing right now.
 * Uses the same (unofficial) endpoints as the Pluto apps, so this may break if Pluto changes them.
 */
class PlutoSource(private val context: Context) {
	suspend fun load(): List<SuggestionRow> {
		if (!isInstalled(context, PACKAGE)) return emptyList()

		val boot = Http.getJson(
			"https://boot.pluto.tv/v4/start?appName=androidtv&appVersion=5.0.0&deviceVersion=11" +
				"&deviceModel=AFT&deviceMake=amazon&deviceType=android&clientID=${clientId()}" +
				"&clientModelNumber=1.0&serverSideAds=false"
		)
		val token = boot.str("sessionToken") ?: error("Pluto: no session token")
		val channelsServer = boot.obj("servers").str("channels") ?: "https://service-channels.clusters.pluto.tv"
		val auth = mapOf("Authorization" to "Bearer $token")

		val channels = Http.getJson("$channelsServer/v2/guide/channels?channelIds=&offset=0&limit=1000&sort=number:asc", auth)
			.arr("data")
		val featured = channels
			.filter { it.bool("featured") }
			.sortedBy { it.num("featuredOrder") ?: Double.MAX_VALUE }
			.take(MAX_ITEMS)
		if (featured.isEmpty()) return emptyList()

		// What's on now, for the card image and title
		val now = isoFormat.format(Date())
		val ids = featured.mapNotNull { it.str("id") }.joinToString(",")
		val timelines = Http.getJson("$channelsServer/v2/guide/timelines?start=$now&channelIds=$ids&duration=240", auth)
			.arr("data")
			.associate { entry ->
				val current = entry.arr("timelines").firstOrNull { (it.str("stop") ?: "") > now }
				entry.str("channelId") to current
			}

		val items = featured.mapNotNull { channel ->
			val id = channel.str("id") ?: return@mapNotNull null
			val slug = channel.str("slug") ?: return@mapNotNull null
			val name = channel.str("name") ?: slug
			val program = timelines[id]
			val episode = program.obj("episode")
			val series = episode.obj("series")
			val programImages = listOf(
				episode.obj("poster16_9"),
				episode.obj("featuredImage"),
				series.obj("featuredImage"),
				series.obj("poster16_9"),
			).mapNotNull { it.str("path") }
			val channelImage = channel.arr("images").firstOrNull { it.str("type") == "featuredImage" }.str("url")
			val image = programImages.firstOrNull(::isRealImage) ?: channelImage ?: programImages.firstOrNull()

			Suggestion(
				id = "pluto-$id",
				title = program.str("title") ?: name,
				subtitle = name,
				imageUrl = image,
				intent = Intent(Intent.ACTION_VIEW, Uri.parse("plutotv://live-tv/$slug")).setPackage(PACKAGE),
			)
		}

		return listOf(SuggestionRow("pluto-live", context.getString(R.string.suggestions_pluto_live), items))
	}

	// Uploaded artwork has a timestamp in its name (featuredImage_1792529648895.jpg);
	// names without one, or under /default/, show the generic Pluto placeholder
	private fun isRealImage(url: String): Boolean {
		val name = url.substringBefore('?').substringAfterLast('/')
		return "/default/" !in url && Regex("_\\d+\\.\\w+$").containsMatchIn(name)
	}

	// Pluto wants a stable device id; keep a random one
	private fun clientId(): String {
		val prefs = context.getSharedPreferences("suggestions", Context.MODE_PRIVATE)
		return prefs.getString("pluto_client_id", null) ?: UUID.randomUUID().toString().also {
			prefs.edit().putString("pluto_client_id", it).apply()
		}
	}

	private companion object {
		const val PACKAGE = "tv.pluto.android"
		const val MAX_ITEMS = 20

		val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
			timeZone = TimeZone.getTimeZone("UTC")
		}
	}
}

internal fun isInstalled(context: Context, packageName: String): Boolean = try {
	context.packageManager.getApplicationInfo(packageName, 0).enabled
} catch (_: Exception) {
	false
}
