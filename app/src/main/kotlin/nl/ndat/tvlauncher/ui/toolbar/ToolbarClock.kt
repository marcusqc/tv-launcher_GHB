package nl.ndat.tvlauncher.ui.toolbar

import android.content.Intent
import android.content.IntentFilter
import android.icu.text.DateTimePatternGenerator
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import androidx.tv.material3.Text
import nl.ndat.tvlauncher.ui.theme.GhostColors
import nl.ndat.tvlauncher.util.composable.SystemBroadcastReceiver
import java.util.Calendar

@Composable
fun ToolbarClock() {
	val context = LocalContext.current
	val pattern = remember(context) {
		val locale = requireNotNull(ConfigurationCompat.getLocales(context.resources.configuration)[0])
		val is24HourFormat = DateFormat.is24HourFormat(context)
		val pattern = when {
			is24HourFormat -> "Hm"
			else -> "hm"
		}

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
			DateTimePatternGenerator.getInstance(locale).getBestPattern(pattern)
		} else {
			pattern
		}
	}

	fun getTime() = DateFormat.format(pattern, Calendar.getInstance()).toString()
	var time by remember(pattern) { mutableStateOf(getTime()) }

	SystemBroadcastReceiver(IntentFilter().apply {
		addAction(Intent.ACTION_TIME_CHANGED)
		addAction(Intent.ACTION_TIMEZONE_CHANGED)
		addAction(Intent.ACTION_TIME_TICK)
	}) { _, _ -> time = getTime() }

	// Green digital readout, like a ghost detector display
	Text(
		text = time,
		style = TextStyle(
			fontSize = 22.sp,
			fontFamily = FontFamily.Monospace,
			fontWeight = FontWeight.Bold,
			color = GhostColors.Ecto,
			shadow = Shadow(color = GhostColors.Ecto.copy(alpha = 0.8f), blurRadius = 14f),
		),
		modifier = Modifier
			.background(Color.Black, RoundedCornerShape(8.dp))
			.border(1.dp, GhostColors.EctoDim, RoundedCornerShape(8.dp))
			.padding(horizontal = 14.dp, vertical = 6.dp),
	)
}
