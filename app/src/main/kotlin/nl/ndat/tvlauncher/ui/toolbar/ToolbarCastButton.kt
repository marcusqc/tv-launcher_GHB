package nl.ndat.tvlauncher.ui.toolbar

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.cast.CastReceiverService
import nl.ndat.tvlauncher.cast.CastSettings
import nl.ndat.tvlauncher.cast.util.NetworkInfo

/** Bouton On/Off de la réception de l'écran du PC (activée par défaut). */
@Composable
fun ToolbarCastButton() = Box {
	val context = LocalContext.current
	val version = CastSettings.stateVersion.intValue
	val enabled = remember(version) { CastSettings.isEnabled(context) }

	IconButton(
		onClick = {
			val enable = !CastSettings.isEnabled(context)
			CastSettings.setEnabled(context, enable)
			CastReceiverService.sync(context)
			val message = if (enable) {
				context.getString(R.string.cast_on, NetworkInfo(context).ipAddress.value)
			} else {
				context.getString(R.string.cast_off)
			}
			Toast.makeText(context, message, Toast.LENGTH_LONG).show()
		}
	) {
		Icon(
			imageVector = if (enabled) CastConnectedIcon else CastIcon,
			contentDescription = stringResource(id = R.string.cast_receiver),
		)
	}
}

// Icônes Material « cast » / « cast_connected » (absentes du jeu d'icônes de base)
private const val CAST_PATH =
	"M21,3H3c-1.1,0 -2,0.9 -2,2v3h2V5h18v14h-7v2h7c1.1,0 2,-0.9 2,-2V5C23,3.9 22.1,3 21,3z" +
		"M1,18v3h3c0,-1.66 -1.34,-3 -3,-3z" +
		"M1,14v2c2.76,0 5,2.24 5,5h2c0,-3.87 -3.13,-7 -7,-7z" +
		"M1,10v2c4.97,0 9,4.03 9,9h2c0,-6.08 -4.93,-11 -11,-11z"
private const val CAST_SCREEN_PATH = "M19,7H5v1.63c3.96,1.28 7.09,4.41 8.37,8.37H19V7z"

private fun castVector(name: String, vararg paths: String): ImageVector =
	ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
		.apply { paths.forEach { addPath(pathData = addPathNodes(it), fill = SolidColor(Color.Black)) } }
		.build()

private val CastIcon = castVector("Cast", CAST_PATH)
private val CastConnectedIcon = castVector("CastConnected", CAST_PATH, CAST_SCREEN_PATH)
