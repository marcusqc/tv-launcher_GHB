package nl.ndat.tvlauncher.ui.component.card

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import coil.compose.AsyncImage
import nl.ndat.tvlauncher.ui.theme.GhostCard
import nl.ndat.tvlauncher.data.sqldelight.ChannelProgram
import nl.ndat.tvlauncher.data.resume.DestinationKind
import nl.ndat.tvlauncher.util.launchSafely

@Composable
fun ChannelProgramCard(
	program: ChannelProgram,
	modifier: Modifier = Modifier,
	baseHeight: Dp = 100.dp,
) {
	val context = LocalContext.current

	Card(
		modifier = modifier
			.height(baseHeight)
			.aspectRatio(program.posterArtAspectRatio?.floatValue ?: 1f),
		border = GhostCard.border(),
		glow = GhostCard.glow(),
		onClick = {
			if (program.intentUri != null) {
				context.launchSafely(program.intentUri, DestinationKind.PROGRAM, program.title)
			}
		},
	) {
		AsyncImage(
			modifier = Modifier.fillMaxSize(),
			model = program.posterArtUri,
			contentDescription = null,
			contentScale = ContentScale.Crop,
		)
	}
}
