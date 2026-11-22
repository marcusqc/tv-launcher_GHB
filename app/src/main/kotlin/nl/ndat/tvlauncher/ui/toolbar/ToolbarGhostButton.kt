package nl.ndat.tvlauncher.ui.toolbar

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import nl.ndat.tvlauncher.R

/** The GHB logo, decoration only. */
@Composable
fun ToolbarGhostButton() {
	Image(
		painter = painterResource(R.drawable.ic_ghost_logo),
		contentDescription = null,
		modifier = Modifier
			.padding(3.dp)
			.size(50.dp),
	)
}
