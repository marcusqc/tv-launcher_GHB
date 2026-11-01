package nl.ndat.tvlauncher.cast.net

import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import nl.ndat.tvlauncher.cast.util.NetworkInfo
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress

/**
 * Répond à la recherche automatique du script PC (discover-tv.ps1) sur UDP 5002 :
 * "DISCOVER_GEMINI_SCREEN" -> "GEMINI_SCREEN_RESPONSE:<modèle>:<ip>".
 */
class DiscoveryServer(
	private val networkInfo: NetworkInfo,
	private val port: Int = 5002,
) {
	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
	private var job: Job? = null
	@Volatile private var socket: DatagramSocket? = null

	@Synchronized
	fun start() {
		if (job?.isActive == true) return
		job = scope.launch {
			val s = try {
				DatagramSocket(null).apply {
					reuseAddress = true
					broadcast = true
					bind(InetSocketAddress(port))
				}
			} catch (_: Exception) {
				return@launch
			}
			socket = s
			val buffer = ByteArray(1024)
			try {
				while (isActive) {
					val packet = DatagramPacket(buffer, buffer.size)
					s.receive(packet)
					val request = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
					if (request == "DISCOVER_GEMINI_SCREEN") {
						val reply = "GEMINI_SCREEN_RESPONSE:${Build.MODEL}:${networkInfo.ipAddress.value}".toByteArray()
						s.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
					}
				}
			} catch (_: Exception) {
				// Socket fermé par stop(), ou réseau coupé
			} finally {
				s.close()
				if (socket === s) socket = null
			}
		}
	}

	@Synchronized
	fun stop() {
		job?.cancel()
		job = null
		socket?.close()
		socket = null
	}
}
