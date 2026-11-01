package nl.ndat.tvlauncher.data.suggestion

import android.content.Intent

/** Something to watch, shown as a card on the home tab. */
data class Suggestion(
	val id: String,
	val title: String,
	val subtitle: String?,
	val imageUrl: String?,
	val intent: Intent,
)

data class SuggestionRow(
	val id: String,
	val title: String,
	val items: List<Suggestion>,
)
