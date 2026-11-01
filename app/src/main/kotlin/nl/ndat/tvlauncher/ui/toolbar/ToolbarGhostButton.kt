package nl.ndat.tvlauncher.ui.toolbar

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.IconButton
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.ui.theme.DetectorBeep

/** The GHB logo. Pressing it switches the detector beep (played when changing tabs) on or off. */
@Composable
fun ToolbarGhostButton() {
	val context = LocalContext.current

	IconButton(
		modifier = Modifier.size(56.dp),
		onClick = {
			val enabled = !DetectorBeep.isEnabled(context)
			DetectorBeep.setEnabled(context, enabled)
			if (enabled) DetectorBeep.play()
			val message = if (enabled) R.string.ghb_beep_on else R.string.ghb_beep_off
			Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
		},
	) {
		Image(
			painter = painterResource(R.drawable.ic_ghost_logo),
			contentDescription = stringResource(R.string.ghb_beep),
			modifier = Modifier.size(50.dp),
		)
	}
}
