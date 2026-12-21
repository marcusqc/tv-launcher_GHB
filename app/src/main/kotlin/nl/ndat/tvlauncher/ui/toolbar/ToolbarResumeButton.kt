package nl.ndat.tvlauncher.ui.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.DenseListItem
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.RadioButton
import androidx.tv.material3.Text
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.data.resume.BootPolicy
import nl.ndat.tvlauncher.data.resume.LastDestinationStore
import nl.ndat.tvlauncher.service.ResumeController

@Composable
fun ToolbarResumeButton() = Box {
	var open by remember { mutableStateOf(false) }

	IconButton(onClick = { open = true }) {
		Icon(
			imageVector = Icons.Outlined.PlayArrow,
			contentDescription = stringResource(R.string.resume_settings),
		)
	}

	if (open) ResumeDialog(onDismiss = { open = false })
}

@Composable
private fun ResumeDialog(onDismiss: () -> Unit) = Dialog(
	onDismissRequest = onDismiss,
	properties = DialogProperties(usePlatformDefaultWidth = false),
) {
	val context = LocalContext.current
	var onWake by remember { mutableStateOf(LastDestinationStore.isResumeOnWakeEnabled(context)) }
	var bootPolicy by remember { mutableStateOf(LastDestinationStore.getBootPolicy(context)) }
	val firstFocus = remember { FocusRequester() }
	LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

	Column(
		modifier = Modifier
			.width(520.dp)
			.background(Color(0xFF1C1B1F), RoundedCornerShape(20.dp))
			.padding(24.dp),
		verticalArrangement = Arrangement.spacedBy(4.dp),
	) {
		Text(stringResource(R.string.resume_settings), style = MaterialTheme.typography.headlineSmall, color = Color.White)
		Spacer(Modifier.height(8.dp))

		SectionTitle(stringResource(R.string.resume_wake))
		listOf(true to R.string.resume_wake_on, false to R.string.resume_wake_off).forEachIndexed { index, (value, label) ->
			DenseListItem(
				modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
				colors = focusColors(),
				border = focusBorder(),
				selected = onWake == value,
				onClick = {
					onWake = value
					LastDestinationStore.setResumeOnWakeEnabled(context, value)
				},
				leadingContent = { RadioButton(selected = onWake == value, onClick = null) },
				headlineContent = { Text(stringResource(label)) },
			)
		}

		Spacer(Modifier.height(8.dp))
		SectionTitle(stringResource(R.string.resume_boot))
		listOf(
			BootPolicy.PROMPT to R.string.resume_boot_prompt,
			BootPolicy.AUTO to R.string.resume_boot_auto,
			BootPolicy.DISABLED to R.string.resume_boot_off,
		).forEach { (value, label) ->
			DenseListItem(
				colors = focusColors(),
				border = focusBorder(),
				selected = bootPolicy == value,
				onClick = {
					bootPolicy = value
					LastDestinationStore.setBootPolicy(context, value)
				},
				leadingContent = { RadioButton(selected = bootPolicy == value, onClick = null) },
				headlineContent = { Text(stringResource(label)) },
			)
		}

		Spacer(Modifier.height(12.dp))
		Button(modifier = Modifier.fillMaxWidth(), onClick = onDismiss) {
			Text(stringResource(R.string.screensaver_close))
		}
	}
}

/** After a TV restart: offers to reopen what was on screen. */
@Composable
fun ResumePrompt() {
	val destination = ResumeController.prompt.value ?: return
	val context = LocalContext.current
	val acceptFocus = remember { FocusRequester() }

	Dialog(onDismissRequest = { ResumeController.dismissPrompt(context) }) {
		LaunchedEffect(Unit) { runCatching { acceptFocus.requestFocus() } }
		Column(
			modifier = Modifier
				.background(Color(0xFF1C1B1F), RoundedCornerShape(20.dp))
				.padding(24.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp),
		) {
			Text(
				text = stringResource(R.string.resume_prompt, destination.label ?: destination.packageName.orEmpty()),
				style = MaterialTheme.typography.headlineSmall,
				color = Color.White,
			)
			Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
				Button(modifier = Modifier.focusRequester(acceptFocus), onClick = { ResumeController.acceptPrompt(context) }) {
					Text(stringResource(R.string.resume_prompt_yes))
				}
				Button(onClick = { ResumeController.dismissPrompt(context) }) {
					Text(stringResource(R.string.resume_prompt_no))
				}
			}
		}
	}
}
