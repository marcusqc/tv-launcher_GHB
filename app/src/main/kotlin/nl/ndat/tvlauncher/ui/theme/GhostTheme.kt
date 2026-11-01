package nl.ndat.tvlauncher.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.darkColorScheme

/** "GHB" theme: ectoplasm green, containment-unit red, night black. */
object GhostColors {
	val Ecto = Color(0xFF7CFC00)
	val EctoDim = Color(0xFF3D7A12)
	val EctoDeep = Color(0xFF14290A)
	val Red = Color(0xFFE4252B)
	val Night = Color(0xFF050805)
	val TextMain = Color(0xFFEAF7E4)
	val TextDim = Color(0xFF93AD8C)
}

val GhostColorScheme = darkColorScheme(
	primary = GhostColors.Ecto,
	onPrimary = Color.Black,
	secondary = GhostColors.Ecto,
	onSecondary = Color.Black,
	secondaryContainer = GhostColors.EctoDeep,
	onSecondaryContainer = GhostColors.Ecto,
	tertiary = GhostColors.Red,
	background = GhostColors.Night,
	onBackground = GhostColors.TextMain,
	surface = GhostColors.Night,
	onSurface = GhostColors.TextMain,
	surfaceVariant = GhostColors.EctoDeep,
	onSurfaceVariant = GhostColors.TextDim,
	inverseSurface = GhostColors.Ecto,
	inverseOnSurface = Color.Black,
	border = GhostColors.Ecto,
	borderVariant = GhostColors.EctoDim,
	error = GhostColors.Red,
)

/** Faint green haze at the top of the screen, fading into the night. */
val GhostBackground = Brush.verticalGradient(
	0f to Color(0xFF0D2208),
	0.45f to GhostColors.Night,
	1f to Color.Black,
)

/** Focused cards get an ectoplasm outline and a green glow. */
object GhostCard {
	@Composable
	fun border() = CardDefaults.border(
		focusedBorder = Border(border = BorderStroke(3.dp, GhostColors.Ecto)),
	)

	@Composable
	fun glow() = CardDefaults.glow(
		focusedGlow = Glow(elevationColor = GhostColors.Ecto.copy(alpha = 0.7f), elevation = 12.dp),
	)
}
