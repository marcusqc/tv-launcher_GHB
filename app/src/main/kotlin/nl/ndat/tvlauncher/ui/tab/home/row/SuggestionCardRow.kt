package nl.ndat.tvlauncher.ui.tab.home.row

import nl.ndat.tvlauncher.ui.theme.GhostCard
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import nl.ndat.tvlauncher.data.resume.DestinationKind
import nl.ndat.tvlauncher.data.suggestion.Suggestion
import nl.ndat.tvlauncher.data.suggestion.SuggestionRow
import nl.ndat.tvlauncher.util.launchSafely
import nl.ndat.tvlauncher.util.modifier.ifElse

@Composable
fun SuggestionCardRow(
	row: SuggestionRow,
	modifier: Modifier = Modifier,
) {
	if (row.items.isEmpty()) return

	var focused by remember { mutableStateOf<Suggestion?>(null) }

	CardRow(
		title = row.title,
		modifier = modifier,
	) { childFocusRequester ->
		itemsIndexed(
			items = row.items,
			key = { _, item -> item.id },
		) { index, item ->
			SuggestionCard(
				suggestion = item,
				modifier = Modifier
					.ifElse(
						condition = index == 0,
						positiveModifier = Modifier.focusRequester(childFocusRequester)
					)
					.onFocusChanged { state ->
						if (state.hasFocus) focused = item
						else if (focused == item) focused = null
					},
			)
		}
	}

	// Title of the focused card under the row
	focused?.let { item ->
		Column(modifier = Modifier.padding(horizontal = 48.dp)) {
			Text(text = item.title, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
			if (item.subtitle != null) {
				Text(
					text = item.subtitle,
					fontSize = 14.sp,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					maxLines = 1,
				)
			}
		}
	}
}

@Composable
private fun SuggestionCard(
	suggestion: Suggestion,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current

	Card(
		modifier = modifier
			.height(100.dp)
			.aspectRatio(16f / 9f),
		border = GhostCard.border(),
		glow = GhostCard.glow(),
		onClick = {
			val intent = Intent(suggestion.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
			context.launchSafely(intent, DestinationKind.PROGRAM, suggestion.title)
		},
	) {
		Box(modifier = Modifier.fillMaxSize()) {
			// Title shows until (or if) the image loads
			Text(
				text = suggestion.title,
				fontSize = 12.sp,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier
					.align(Alignment.Center)
					.padding(8.dp),
			)
			AsyncImage(
				model = suggestion.imageUrl,
				contentDescription = suggestion.title,
				contentScale = ContentScale.Crop,
				modifier = Modifier.fillMaxSize(),
			)
		}
	}
}
