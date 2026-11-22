package nl.ndat.tvlauncher.cast

import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.cast.net.ConnectionState

/** Écran plein écran qui affiche l'image du PC. S'ouvre tout seul et se ferme quand le PC arrête. */
class CastActivity : ComponentActivity() {
	private val showStats = mutableStateOf(false)
	private var lastBackPress = 0L

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

		// Retour : 1er appui = avertissement, 2e appui en moins de 2 s = couper le PC
		onBackPressedDispatcher.addCallback(this) {
			val now = SystemClock.elapsedRealtime()
			if (now - lastBackPress < 2000) {
				CastReceiver.disconnectClient()
				finish()
			} else {
				lastBackPress = now
				showStats.value = true
				Toast.makeText(this@CastActivity, R.string.cast_back_again, Toast.LENGTH_SHORT).show()
			}
		}

		setContent { CastScreen(showStats = showStats.value, onHideStats = { showStats.value = false }) }

		// Après setContent : sur Fire OS (Android 11), la fenêtre doit exister avant de masquer les barres
		val controller = WindowCompat.getInsetsController(window, window.decorView)
		controller.hide(WindowInsetsCompat.Type.systemBars())
		controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

		// Se fermer quand le PC arrête d'envoyer (ou si rien n'arrive peu après l'ouverture)
		lifecycleScope.launch {
			repeatOnLifecycle(Lifecycle.State.STARTED) {
				var sawStream = false
				launch {
					delay(OPEN_TIMEOUT_MS)
					if (!sawStream) finish()
				}
				CastReceiver.connectionState.collect { state ->
					when (state) {
						is ConnectionState.Streaming -> sawStream = true
						is ConnectionState.Waiting, is ConnectionState.Error -> if (sawStream) finish()
						is ConnectionState.Connected -> Unit
					}
				}
			}
		}
	}

	override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
		if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
			showStats.value = !showStats.value
			return true
		}
		return super.onKeyDown(keyCode, event)
	}

	override fun onStart() {
		super.onStart()
		isVisible = true
	}

	override fun onStop() {
		isVisible = false
		super.onStop()
	}

	companion object {
		private const val OPEN_TIMEOUT_MS = 8_000L

		/** Évite de rouvrir l'écran s'il est déjà affiché. */
		@Volatile
		var isVisible = false
			private set
	}
}

@Composable
private fun CastScreen(showStats: Boolean, onHideStats: () -> Unit) {
	val state by CastReceiver.connectionState.collectAsState()
	val stats by CastReceiver.stats.collectAsState()
	val audio by CastReceiver.isAudioConnected.collectAsState()

	LaunchedEffect(showStats) {
		if (showStats) {
			delay(5000)
			onHideStats()
		}
	}

	Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
		// Le décodeur dessine directement dans cette surface
		AndroidView(
			modifier = Modifier.fillMaxSize(),
			factory = { context ->
				SurfaceView(context).apply {
					holder.addCallback(object : SurfaceHolder.Callback {
						override fun surfaceCreated(holder: SurfaceHolder) = CastReceiver.decoder.setSurface(holder.surface)
						override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
							CastReceiver.decoder.setSurface(holder.surface)
						override fun surfaceDestroyed(holder: SurfaceHolder) = CastReceiver.decoder.setSurface(null)
					})
				}
			},
		)

		AnimatedVisibility(
			visible = showStats,
			enter = fadeIn(),
			exit = fadeOut(),
			modifier = Modifier.align(Alignment.TopStart).padding(24.dp),
		) {
			Column(
				modifier = Modifier
					.background(Color(0xCC0F172A), RoundedCornerShape(12.dp))
					.border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(12.dp))
					.padding(16.dp)
			) {
				Text(stringResource(R.string.cast_live), color = Color(0xFF10B981), fontWeight = FontWeight.Bold, fontSize = 16.sp)
				Spacer(Modifier.height(4.dp))
				Text("${stats.resolution} @ ${stats.fps} i/s · ${stats.bitrateMbps} Mbit/s", color = Color.White, fontSize = 14.sp)
				Text(
					stringResource(if (audio) R.string.cast_audio_on else R.string.cast_audio_off),
					color = if (audio) Color(0xFFA7F3D0) else Color(0xFF94A3B8),
					fontSize = 13.sp,
				)
				Text(stringResource(R.string.cast_dropped, stats.droppedFrames), color = Color.LightGray, fontSize = 13.sp)
				Text(stringResource(R.string.cast_smoothing, stats.smoothingMs), color = Color.LightGray, fontSize = 13.sp)
				(state as? ConnectionState.Streaming)?.let {
					Text("PC : ${it.clientAddress}", color = Color(0xFF38BDF8), fontSize = 13.sp)
				}
				Spacer(Modifier.height(6.dp))
				Text(stringResource(R.string.cast_back_hint), color = Color(0xFF94A3B8), fontSize = 12.sp)
			}
		}
	}
}
