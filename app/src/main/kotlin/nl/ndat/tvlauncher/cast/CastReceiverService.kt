package nl.ndat.tvlauncher.cast

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.cast.net.ConnectionState
import timber.log.Timber

/**
 * Garde le récepteur d'écran PC à l'écoute en arrière-plan, même quand une autre app est ouverte.
 * Dès que le PC envoie l'image, l'écran vidéo ([CastActivity]) s'ouvre par-dessus.
 */
class CastReceiverService : Service() {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

	override fun onCreate() {
		super.onCreate()
		startInForeground()
		CastReceiver.start(this)

		scope.launch {
			CastReceiver.connectionState.collect { state ->
				if (state is ConnectionState.Streaming && !CastActivity.isVisible) openCastScreen()
			}
		}
	}

	override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

	override fun onDestroy() {
		scope.cancel()
		CastReceiver.stop()
		super.onDestroy()
	}

	override fun onBind(intent: Intent?): IBinder? = null

	private fun openCastScreen() {
		try {
			startActivity(Intent(this, CastActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
		} catch (error: Exception) {
			Timber.e(error, "Unable to open the cast screen")
		}
	}

	private fun startInForeground() {
		val manager = getSystemService(NotificationManager::class.java)
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			manager.createNotificationChannel(
				NotificationChannel(CHANNEL_ID, getString(R.string.cast_receiver), NotificationManager.IMPORTANCE_MIN)
			)
		}
		val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
			.setSmallIcon(android.R.drawable.ic_media_play)
			.setContentTitle(getString(R.string.cast_receiver))
			.setContentText(getString(R.string.cast_notification))
			.setPriority(NotificationCompat.PRIORITY_MIN)
			.setOngoing(true)
			.build()

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
		} else {
			startForeground(NOTIFICATION_ID, notification)
		}
	}

	companion object {
		private const val CHANNEL_ID = "cast_receiver"
		private const val NOTIFICATION_ID = 5000

		/** Démarre ou arrête le service selon le réglage On/Off. Sans effet s'il est déjà dans le bon état. */
		fun sync(context: Context) {
			val intent = Intent(context, CastReceiverService::class.java)
			try {
				if (CastSettings.isEnabled(context)) ContextCompat.startForegroundService(context, intent)
				else context.stopService(intent)
			} catch (error: Exception) {
				// Android 12+ peut refuser un démarrage depuis l'arrière-plan : on réessaiera au prochain affichage du launcher
				Timber.w(error, "Unable to sync the cast receiver service")
			}
		}
	}
}
