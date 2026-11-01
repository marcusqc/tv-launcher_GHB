package nl.ndat.tvlauncher.cast

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.flow.StateFlow
import nl.ndat.tvlauncher.cast.audio.AudioPlayer
import nl.ndat.tvlauncher.cast.net.AudioServer
import nl.ndat.tvlauncher.cast.net.ConnectionState
import nl.ndat.tvlauncher.cast.net.DiscoveryServer
import nl.ndat.tvlauncher.cast.net.NsdAdvertiser
import nl.ndat.tvlauncher.cast.net.StreamServer
import nl.ndat.tvlauncher.cast.util.NetworkInfo
import nl.ndat.tvlauncher.cast.video.DecoderStats
import nl.ndat.tvlauncher.cast.video.H264Decoder

/**
 * Récepteur d'écran PC (ex-app Gemini Screen), intégré au launcher.
 *
 * Vidéo H.264 sur TCP 5000, son PCM sur TCP 5001, recherche automatique sur UDP 5002.
 * Démarré et arrêté par [CastReceiverService] ; l'écran vidéo est [CastActivity].
 */
object CastReceiver {
	val decoder = H264Decoder()
	private val audioPlayer = AudioPlayer()
	private val streamServer = StreamServer(decoder)
	private val audioServer = AudioServer(audioPlayer)

	private var networkInfo: NetworkInfo? = null
	private var nsd: NsdAdvertiser? = null
	private var discovery: DiscoveryServer? = null
	private var running = false

	val connectionState: StateFlow<ConnectionState> = streamServer.connectionState
	val isAudioConnected: StateFlow<Boolean> = audioServer.isAudioConnected
	val stats: StateFlow<DecoderStats> = decoder.stats

	/** Adresse IP de la TV, ou null si le récepteur est arrêté. */
	val ipAddress: String? get() = networkInfo?.ipAddress?.value

	@Synchronized
	fun start(context: Context) {
		if (running) return
		val app = context.applicationContext
		val info = NetworkInfo(app).also { it.startListening() }
		networkInfo = info
		nsd = NsdAdvertiser(app).also { it.startAdvertising(port = 5000) }
		discovery = DiscoveryServer(info).also { it.start() }
		streamServer.start()
		audioServer.start()
		running = true
	}

	@Synchronized
	fun stop() {
		if (!running) return
		streamServer.stop()
		audioServer.stop()
		discovery?.stop()
		nsd?.stopAdvertising()
		networkInfo?.stopListening()
		decoder.resetCodec()
		discovery = null
		nsd = null
		networkInfo = null
		running = false
	}

	/** Coupe le PC connecté ; le récepteur reste à l'écoute. */
	fun disconnectClient() {
		streamServer.disconnectClient()
		audioServer.disconnectClient()
	}
}

/** Réglage On/Off du récepteur, activé par défaut. */
object CastSettings {
	private const val PREFERENCES = "cast_receiver"
	private const val KEY_ENABLED = "enabled"

	/** Incrémenté à chaque changement, pour rafraîchir le bouton de la barre du haut. */
	val stateVersion = mutableIntStateOf(0)

	fun isEnabled(context: Context): Boolean =
		context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

	fun setEnabled(context: Context, enabled: Boolean) {
		context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
		stateVersion.intValue++
	}
}
