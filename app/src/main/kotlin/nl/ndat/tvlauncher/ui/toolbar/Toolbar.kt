package nl.ndat.tvlauncher.ui.toolbar

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import nl.ndat.tvlauncher.R

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Toolbar(
	modifier: Modifier = Modifier,
) {
	val focusRequester = remember { FocusRequester() }
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.focusRestorer(focusRequester)
			.then(modifier),
		horizontalArrangement = Arrangement.spacedBy(10.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Image(
			painter = painterResource(R.drawable.ic_ghost_logo),
			contentDescription = null,
			modifier = Modifier.size(52.dp),
		)
		ToolbarTabs(
			modifier = Modifier
				.focusRequester(focusRequester)
		)
		Spacer(modifier = Modifier.weight(1f))
		ToolbarInputsButton()
		ToolbarScreensaverButton()
		ToolbarHomeOverrideButton()
		ToolbarSettingsButton()
		ToolbarClock()
	}
}
