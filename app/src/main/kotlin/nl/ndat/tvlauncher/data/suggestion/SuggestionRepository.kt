package nl.ndat.tvlauncher.data.suggestion

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

class SuggestionRepository(
	private val pluto: PlutoSource,
	private val tmdb: TmdbSource,
) {
	private val _rows = MutableStateFlow<List<SuggestionRow>>(emptyList())
	val rows: StateFlow<List<SuggestionRow>> = _rows.asStateFlow()

	private val mutex = Mutex()
	private var lastRefresh = 0L

	/** Reloads suggestions, at most once every [REFRESH_INTERVAL_MS]. Failures keep the previous rows. */
	suspend fun refresh() = mutex.withLock {
		val now = SystemClock.elapsedRealtime()
		if (lastRefresh != 0L && now - lastRefresh < REFRESH_INTERVAL_MS) return@withLock
		lastRefresh = now

		coroutineScope {
			val plutoRows = async { safely("Pluto") { pluto.load() } }
			val tmdbRows = async { safely("TMDB") { tmdb.load() } }
			val rows = (plutoRows.await() ?: previous("pluto")) + (tmdbRows.await() ?: previous("tmdb"))
			_rows.value = rows.filter { it.items.isNotEmpty() }
		}
	}

	private fun previous(prefix: String) = _rows.value.filter { it.id.startsWith(prefix) }

	private suspend fun safely(name: String, block: suspend () -> List<SuggestionRow>) = try {
		block()
	} catch (error: CancellationException) {
		// Launcher left the screen mid-load: load again next time it's shown
		lastRefresh = 0L
		throw error
	} catch (error: Exception) {
		Timber.w(error, "$name suggestions failed")
		// Retry sooner next time
		lastRefresh = 0L
		null
	}

	private companion object {
		const val REFRESH_INTERVAL_MS = 30 * 60 * 1000L
	}
}
