package nl.ndat.tvlauncher.ui.toolbar

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.service.HomeOverride

@Composable
fun ToolbarSettingsButton() = Box {
	val context = LocalContext.current

	IconButton(
		onClick = { openSystemSettings(context) }
	) {
		Icon(
			imageVector = Icons.Outlined.Settings,
			contentDescription = stringResource(id = R.string.settings),
		)
	}
}

// On Fire OS, ACTION_SETTINGS goes through the stock home screen first, which the home override would
// bounce back to this launcher. Open the Fire TV settings screen directly instead.
private val fireTvSettings = Intent("amazon.intent.action.MAINSETTINGS")
	.addCategory("android.intent.category.MAINSETTINGS")
	.setClassName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.MainSettingsActivity")

private fun openSystemSettings(context: Context) {
	HomeOverride.pauseBriefly()
	for (intent in listOf(fireTvSettings, Intent(Settings.ACTION_SETTINGS))) {
		try {
			context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
			return
		} catch (_: ActivityNotFoundException) {
		} catch (_: SecurityException) {
		}
	}
}
