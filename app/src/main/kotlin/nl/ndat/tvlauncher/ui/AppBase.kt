package nl.ndat.tvlauncher.ui

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Shapes
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import nl.ndat.tvlauncher.ui.screen.launcher.LauncherScreen
import nl.ndat.tvlauncher.ui.theme.GhostBackground
import nl.ndat.tvlauncher.ui.theme.GhostColorScheme
import nl.ndat.tvlauncher.ui.theme.GhostColors
import nl.ndat.tvlauncher.ui.toolbar.ResumePrompt

@Composable
fun AppBase() {
	MaterialTheme(
		colorScheme = GhostColorScheme,
		shapes = Shapes(
			small = RoundedCornerShape(4.dp),
			medium = RoundedCornerShape(4.dp),
			large = RoundedCornerShape(8.dp)
		),
	) {
		CompositionLocalProvider(
			LocalOverscrollFactory provides null
		) {
			Box(modifier = Modifier.fillMaxSize().background(GhostBackground)) {
				Surface(colors = SurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = GhostColors.TextMain)) {
					LauncherScreen()
					ResumePrompt()
				}
			}
		}
	}
}
