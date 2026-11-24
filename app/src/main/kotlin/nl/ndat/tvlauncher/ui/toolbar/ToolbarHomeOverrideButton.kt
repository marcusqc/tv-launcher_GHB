package nl.ndat.tvlauncher.ui.toolbar

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Home
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.service.HomeOverride

@Composable
fun ToolbarHomeOverrideButton() = Box {
	val context = LocalContext.current
	val version = HomeOverride.stateVersion.intValue
	val active = remember(version) { HomeOverride.isActive(context) }

	IconButton(
		onClick = {
			when {
				// Service is off or not running: turn it on directly when allowed (WRITE_SECURE_SETTINGS),
				// otherwise send the user to the accessibility settings
				!HomeOverride.isServiceEnabled(context) || !HomeOverride.connected -> {
					HomeOverride.setEnabled(context, true)
					if (HomeOverride.restoreServiceIfNeeded(context)) {
						Toast.makeText(context, R.string.home_override_on, Toast.LENGTH_SHORT).show()
						return@IconButton
					}
					try {
						context.startActivity(
							Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
						)
						Toast.makeText(context, R.string.home_override_enable_service, Toast.LENGTH_LONG).show()
					} catch (_: ActivityNotFoundException) {
						Toast.makeText(context, R.string.home_override_no_settings, Toast.LENGTH_LONG).show()
					}
				}

				// Service is on: toggle the setting
				else -> {
					val enable = !HomeOverride.isEnabled(context)
					HomeOverride.setEnabled(context, enable)
					Toast.makeText(
						context,
						if (enable) R.string.home_override_on else R.string.home_override_off,
						Toast.LENGTH_SHORT
					).show()
				}
			}
		}
	) {
		Icon(
			imageVector = if (active) Icons.Filled.Home else Icons.Outlined.Home,
			contentDescription = stringResource(id = R.string.home_override),
		)
	}
}
