package nl.ndat.tvlauncher.data.search

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import nl.ndat.tvlauncher.data.suggestion.PlutoSource
import nl.ndat.tvlauncher.data.suggestion.Suggestion
import nl.ndat.tvlauncher.data.suggestion.TmdbSource
import nl.ndat.tvlauncher.data.suggestion.arr
import nl.ndat.tvlauncher.data.suggestion.isInstalled
import nl.ndat.tvlauncher.data.suggestion.num
import nl.ndat.tvlauncher.data.suggestion.obj
import nl.ndat.tvlauncher.data.suggestion.str
import timber.log.Timber
import java.net.URLEncoder

/** An installed app where a title can be watched. */
data class WatchOption(
	val packageName: String,
	val appName: String,
	val intent: Intent,
	// Opens the app's own search for the title instead of its home screen
	val searches: Boolean,
)

data class TitleResult(
	val id: String,
	val title: String,
	val subtitle: String,
	val imageUrl: String?,
	val options: List<WatchOption>,
)

data class SearchResults(
	val query: String,
	val titles: List<TitleResult>,
	val channels: List<Suggestion>,
	// Apps that can search their own catalog (Pluto, Jellyfin…)
	val searchInApps: List<WatchOption>,
	val failed: Boolean,
)

/**
 * Finds where a movie or series can be watched among the apps on this TV, like the Amazon search:
 * TMDB (data by JustWatch) for the catalogs, Pluto for its live channels.
 */
class SearchRepository(
	private val context: Context,
	private val tmdb: TmdbSource,
	private val pluto: PlutoSource,
) {
	suspend fun search(query: String): SearchResults = coroutineScope {
		val titles = async { runCatching { searchTitles(query) }.onFailure { Timber.w(it, "Search: TMDB failed") } }
		val channels = async { runCatching { pluto.searchChannels(query) }.onFailure { Timber.w(it, "Search: Pluto failed") } }
		val titleResult = titles.await()
		val channelResult = channels.await()
		SearchResults(
			query = query,
			titles = titleResult.getOrDefault(emptyList()),
			channels = channelResult.getOrDefault(emptyList()),
			searchInApps = searchableApps().map { it.copy(intent = searchIntent(it.packageName, query)) },
			failed = titleResult.isFailure && channelResult.isFailure,
		)
	}

	private suspend fun searchTitles(query: String): List<TitleResult> = coroutineScope {
		if (!tmdb.isConfigured) return@coroutineScope emptyList()
		val encoded = URLEncoder.encode(query, "UTF-8")
		val found = tmdb.get("/search/multi?query=$encoded&language=$LANGUAGE&region=$REGION&include_adult=false")
			.arr("results")
			.filter { it.str("media_type") == "movie" || it.str("media_type") == "tv" }
			.take(MAX_TITLES)
		val searchable = searchableApps().map { it.packageName }.toSet()

		found.map { item ->
			async {
				val type = item.str("media_type") ?: return@async null
				val id = item.num("id")?.toLong() ?: return@async null
				val title = item.str("title") ?: item.str("name") ?: return@async null
				val originalTitle = item.str("original_title") ?: item.str("original_name")
				val year = (item.str("release_date") ?: item.str("first_air_date"))?.take(4)?.takeIf { it.isNotBlank() }
				val providers = runCatching { tmdb.get("/$type/$id/watch/providers?x=1").obj("results").obj(REGION) }
					.getOrNull()
				// Included in a subscription, free or with ads: not rentals or purchases
				val names = listOf("flatrate", "free", "ads").flatMap { kind -> providers.arr(kind).mapNotNull { it.str("provider_name") } }

				val options = names
					// "MGM Amazon Channel", "Crave Amazon Channel": add-ons sold through Prime, not the app itself
					.filterNot { "channel" in it.lowercase() }
					.mapNotNull { name -> tmdb.providerApps.firstOrNull { (key, _) -> key in name.lowercase() }?.second }
					.distinct()
					.filter { isInstalled(context, it) }
					.mapNotNull { pkg ->
						val canSearch = pkg in searchable
						// Apps like Pluto have English catalogs: the original title finds "Stargate SG-1",
						// not "La Porte des étoiles"
						val intent = if (canSearch) searchIntent(pkg, originalTitle ?: title) else launchIntent(pkg) ?: return@mapNotNull null
						WatchOption(pkg, appName(pkg), intent, canSearch)
					}

				val kind = context.getString(if (type == "tv") nl.ndat.tvlauncher.R.string.search_series else nl.ndat.tvlauncher.R.string.search_movie)
				TitleResult(
					id = "$type-$id",
					title = title,
					subtitle = listOfNotNull(kind, year).joinToString(" · "),
					imageUrl = (item.str("poster_path"))?.let { "https://image.tmdb.org/t/p/w185$it" },
					options = options,
				) to (item.num("popularity") ?: 0.0)
			}
		}.awaitAll()
			.filterNotNull()
			// Titles available in an app first, then by popularity
			.sortedWith(compareBy<Pair<TitleResult, Double>> { it.first.options.isEmpty() }.thenByDescending { it.second })
			.map { it.first }
	}

	/** Installed apps that accept a search request from another app. */
	private fun searchableApps(): List<WatchOption> {
		val pm = context.packageManager
		// Not MATCH_DEFAULT_ONLY: Pluto and Jellyfin declare the search action without the default category
		return pm.queryIntentActivities(Intent(Intent.ACTION_SEARCH), 0)
			.map { it.activityInfo.packageName }
			.distinct()
			.filter { it !in IGNORED_SEARCH_APPS && it != context.packageName && launchIntent(it) != null }
			.map { WatchOption(it, appName(it), Intent(), true) }
			.sortedBy { it.appName.lowercase() }
	}

	// Explicit activity: without the default category, an implicit intent would not reach Pluto or Jellyfin
	private fun searchIntent(pkg: String, query: String): Intent {
		val activity = context.packageManager.queryIntentActivities(Intent(Intent.ACTION_SEARCH).setPackage(pkg), 0)
			.firstOrNull()?.activityInfo
		return Intent(Intent.ACTION_SEARCH)
			.apply { if (activity != null) setClassName(activity.packageName, activity.name) else setPackage(pkg) }
			.putExtra(SearchManager.QUERY, query)
			.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
	}

	private fun launchIntent(pkg: String): Intent? =
		(context.packageManager.getLeanbackLaunchIntentForPackage(pkg) ?: context.packageManager.getLaunchIntentForPackage(pkg))
			?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

	private fun appName(pkg: String): String = runCatching {
		val pm = context.packageManager
		pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
	}.getOrDefault(pkg)

	private companion object {
		const val REGION = "CA"
		const val LANGUAGE = "fr-CA"
		const val MAX_TITLES = 12

		// Browsers and system shims also answer the search action. Pluto declares it but always
		// opens its home screen, whatever the query (search links too, tested 2026-12-21)
		val IGNORED_SEARCH_APPS = setOf(
			"tv.pluto.android",
			"com.amazon.cloud9",
			"com.brave.browser",
			"com.android.cts.priv.ctsshim",
			"com.android.cts.ctsshim",
		)
	}
}
