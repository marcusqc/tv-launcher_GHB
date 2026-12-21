package nl.ndat.tvlauncher.data.suggestion

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import nl.ndat.tvlauncher.BuildConfig
import nl.ndat.tvlauncher.R
import timber.log.Timber

/**
 * Popular titles on the streaming apps installed on this TV, from TMDB (data by JustWatch).
 * Needs a free TMDB key in local.properties: tmdb.apiKey=...
 */
class TmdbSource(private val context: Context) {
	// TMDB provider name (lowercase, partial) -> app package on this TV
	internal val providerApps = listOf(
		"amazon prime video" to "com.amazon.firebat",
		"tubi" to "com.tubitv.ott",
		"pluto" to "tv.pluto.android",
		"crave" to "ca.bellmedia.cravetv",
		"tou.tv" to "tv.toutv.androidtv",
		"illico" to "com.videotron.clubillico",
		"cbc gem" to "ca.cbc.android.cbctv",
		"télé-québec" to "com.brightcove.telequebec",
		"plex" to "com.plexapp.android",
		"netflix" to "com.netflix.ninja",
		"disney plus" to "com.disney.disneyplus",
	)

	private val apiKey = BuildConfig.TMDB_API_KEY

	val isConfigured get() = apiKey.isNotBlank()

	suspend fun load(): List<SuggestionRow> = coroutineScope {
		if (!isConfigured) return@coroutineScope emptyList()

		// Providers available in this region, matched to installed apps
		val providers = listOf("tv", "movie")
			.map { type -> async { get("/watch/providers/$type?watch_region=$REGION").arr("results") } }
			.awaitAll()
			.flatten()
			.mapNotNull { provider ->
				val id = provider.num("provider_id")?.toInt() ?: return@mapNotNull null
				val name = provider.str("provider_name") ?: return@mapNotNull null
				val app = providerApps.firstOrNull { (key, _) -> name.lowercase().contains(key) }?.second
					?: return@mapNotNull null
				if (!isInstalled(context, app)) return@mapNotNull null
				Triple(id, name, app)
			}
			// Prefer "Crave" over "Crave Amazon Channel", "Amazon Prime Video" over "... with Ads"
			.sortedBy { (_, name, _) -> name.length }
			.distinctBy { (_, _, app) -> app }

		providers
			.map { (id, name, app) -> async { loadRow(id, name, app) } }
			.awaitAll()
			.filterNotNull()
	}

	private suspend fun loadRow(providerId: Int, providerName: String, app: String): SuggestionRow? = try {
		coroutineScope {
			val query = "watch_region=$REGION&with_watch_providers=$providerId&sort_by=popularity.desc" +
				"&language=$LANGUAGE&page=1"
			val results = listOf("tv", "movie")
				.map { type -> async { type to get("/discover/$type?$query").arr("results") } }
				.awaitAll()
				.flatMap { (type, items) -> items.map { type to it } }
				.sortedByDescending { (_, item) -> item.num("popularity") ?: 0.0 }
				.take(MAX_ITEMS)

			val launchIntent = context.packageManager.getLeanbackLaunchIntentForPackage(app)
				?: context.packageManager.getLaunchIntentForPackage(app)
				?: return@coroutineScope null

			val items = results.mapNotNull { (type, item) ->
				val id = item.num("id")?.toLong() ?: return@mapNotNull null
				val title = item.str("title") ?: item.str("name") ?: return@mapNotNull null
				val image = item.str("backdrop_path") ?: item.str("poster_path")
				val year = (item.str("release_date") ?: item.str("first_air_date"))?.take(4)

				Suggestion(
					id = "tmdb-$app-$type-$id",
					title = title,
					subtitle = listOfNotNull(providerName, year).joinToString(" · "),
					imageUrl = image?.let { "https://image.tmdb.org/t/p/w300$it" },
					intent = Intent(launchIntent),
				)
			}

			SuggestionRow("tmdb-$app", context.getString(R.string.suggestions_popular_on, providerName), items)
		}
	} catch (error: Exception) {
		Timber.w(error, "TMDB: unable to load $providerName")
		null
	}

	// v3 keys are short and go in the URL, v4 read tokens are long and go in a header
	internal suspend fun get(path: String) =
		if (apiKey.length > 40) Http.getJson("$BASE$path", mapOf("Authorization" to "Bearer $apiKey"))
		else Http.getJson("$BASE$path&api_key=$apiKey")

	private companion object {
		const val BASE = "https://api.themoviedb.org/3"
		const val REGION = "CA"
		const val LANGUAGE = "fr-CA"
		const val MAX_ITEMS = 20
	}
}
