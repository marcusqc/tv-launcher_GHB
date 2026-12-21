package nl.ndat.tvlauncher.ui.toolbar

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.BorderStroke
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ListItemDefaults
import nl.ndat.tvlauncher.ui.theme.GhostColors
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.DenseListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.RadioButton
import androidx.tv.material3.Text
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.screensaver.ScreensaverSettings
import nl.ndat.tvlauncher.screensaver.SpaceDreamService
import nl.ndat.tvlauncher.screensaver.SpaceGallery
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

@Composable
fun ToolbarScreensaverButton() = Box {
	var open by remember { mutableStateOf(false) }

	IconButton(onClick = { open = true }) {
		Icon(
			imageVector = Icons.Outlined.Star,
			contentDescription = stringResource(id = R.string.screensaver),
		)
	}

	if (open) ScreensaverDialog(onDismiss = { open = false })
}

@Composable
private fun ScreensaverDialog(onDismiss: () -> Unit) = Dialog(
	onDismissRequest = onDismiss,
	properties = DialogProperties(usePlatformDefaultWidth = false),
) {
	val context = LocalContext.current
	var gallery by remember { mutableStateOf(ScreensaverSettings.gallery(context)) }
	var interval by remember { mutableStateOf(ScreensaverSettings.intervalSeconds(context)) }
	var inUse by remember { mutableStateOf(SpaceDreamService.isSelected(context)) }
	// Focus the current gallery once when the window opens (not on every layout pass)
	val selectedFocus = remember { FocusRequester() }
	LaunchedEffect(Unit) { runCatching { selectedFocus.requestFocus() } }

	Column(
		modifier = Modifier
			.width(820.dp)
			.background(Color(0xFF1C1B1F), RoundedCornerShape(20.dp))
			.padding(24.dp),
		verticalArrangement = Arrangement.spacedBy(4.dp),
	) {
		Text(stringResource(R.string.screensaver), style = MaterialTheme.typography.headlineSmall, color = Color.White)
		Text(
			text = stringResource(R.string.screensaver_name) + if (inUse) " · " + stringResource(R.string.screensaver_in_use) else "",
			style = MaterialTheme.typography.bodyMedium,
			color = Color(0xFFB0B0B0),
		)
		Spacer(Modifier.height(8.dp))

		Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
			// Left: gallery choice
			Column(modifier = Modifier.weight(1f)) {
				SectionTitle(stringResource(R.string.screensaver_gallery))
				SpaceGallery.entries.forEachIndexed { i, entry ->
					DenseListItem(
						modifier = if (entry == gallery) Modifier.focusRequester(selectedFocus) else Modifier,
						colors = focusColors(),
						border = focusBorder(),
						selected = entry == gallery,
						onClick = {
							gallery = entry
							ScreensaverSettings.setGallery(context, entry)
						},
						leadingContent = { RadioButton(selected = entry == gallery, onClick = null) },
						headlineContent = { Text(stringResource(entry.label)) },
					)
				}
			}

			// Right: time per image and actions
			Column(modifier = Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
				SectionTitle(stringResource(R.string.screensaver_interval))
				ScreensaverSettings.intervalChoices.forEach { seconds ->
					DenseListItem(
						colors = focusColors(),
						border = focusBorder(),
						selected = seconds == interval,
						onClick = {
							interval = seconds
							ScreensaverSettings.setIntervalSeconds(context, seconds)
						},
						leadingContent = { RadioButton(selected = seconds == interval, onClick = null) },
						headlineContent = { Text(stringResource(R.string.screensaver_interval_value, seconds)) },
					)
				}

				Spacer(Modifier.height(12.dp))
				Button(modifier = Modifier.fillMaxWidth(), onClick = { SpaceDreamService.openPreview(context) }) {
					Text(stringResource(R.string.screensaver_preview))
				}
				if (!inUse) {
					Button(modifier = Modifier.fillMaxWidth(), onClick = {
						if (SpaceDreamService.select(context)) {
							inUse = true
							Toast.makeText(context, R.string.screensaver_selected, Toast.LENGTH_SHORT).show()
						} else {
							Toast.makeText(context, R.string.screensaver_need_permission, Toast.LENGTH_LONG).show()
						}
					}) {
						Text(stringResource(R.string.screensaver_use))
					}
				}
				Button(modifier = Modifier.fillMaxWidth(), onClick = onDismiss) {
					Text(stringResource(R.string.screensaver_close))
				}
			}
		}
	}
}

// Focused rows stay dark with a green outline, so the green radio button remains visible
@Composable
internal fun focusColors() = ListItemDefaults.colors(
	focusedContainerColor = GhostColors.EctoDeep,
	focusedContentColor = GhostColors.Ecto,
	focusedSelectedContainerColor = GhostColors.EctoDeep,
	focusedSelectedContentColor = GhostColors.Ecto,
)

@Composable
internal fun focusBorder() = ListItemDefaults.border(
	focusedBorder = Border(BorderStroke(2.dp, GhostColors.Ecto)),
	focusedSelectedBorder = Border(BorderStroke(2.dp, GhostColors.Ecto)),
)

@Composable
internal fun SectionTitle(text: String) = Text(
	text = text,
	style = MaterialTheme.typography.titleMedium,
	color = Color.White,
	modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
)
