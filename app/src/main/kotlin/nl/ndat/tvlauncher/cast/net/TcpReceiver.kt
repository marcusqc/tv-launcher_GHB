package nl.ndat.tvlauncher.cast.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.Closeable
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Serveur TCP à un seul client, partagé par la vidéo (5000) et l'audio (5001).
 * Un nouveau client remplace celui en cours.
 *
 * - Le port est lié avec reuseAddress AVANT bind, pour pouvoir relancer l'app tout de suite.
 * - Délai de lecture : le PC envoie en continu, donc une connexion muette (Wi-Fi coupé,
 *   PC éteint) est fermée après [readTimeoutMs] au lieu de bloquer le serveur pour toujours.
 * - [stop] puis [start] ne se marchent pas dessus : l'ancienne boucle ne ferme que son propre socket.
 */
class TcpReceiver(
    private val port: Int,
    private val readTimeoutMs: Int,
    private val receiveBufferBytes: Int,
    private val onServerError: (String) -> Unit,
    private val onClient: (Socket) -> Unit
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var job: Job? = null

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var activeSocket: Socket? = null
    private val sessionLock = Any()

    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            val ss = try {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
            } catch (e: Exception) {
                onServerError("Port $port indisponible : ${e.localizedMessage}")
                return@launch
            }
            serverSocket = ss
            try {
                while (isActive) {
                    val socket = ss.accept()
                    try {
                        socket.tcpNoDelay = true
                        socket.receiveBufferSize = receiveBufferBytes
                        socket.soTimeout = readTimeoutMs
                    } catch (_: Exception) {
                    }
                    // Le dernier PC connecté remplace le précédent (sinon il attendrait derrière lui
                    // sans être lu, par exemple derrière un émetteur resté ouvert par erreur)
                    val previous = activeSocket
                    activeSocket = socket
                    previous?.let { closeQuietly(it) }
                    scope.launch { runSession(socket) }
                }
            } catch (e: Exception) {
                if (isActive && serverSocket === ss) {
                    onServerError("Erreur serveur (port $port) : ${e.localizedMessage}")
                }
            } finally {
                closeQuietly(ss)
                if (serverSocket === ss) serverSocket = null
            }
        }
    }

    private fun runSession(socket: Socket) {
        // Une seule session à la fois (parseur et décodeur partagés) : attendre que la précédente,
        // dont le socket vient d'être fermé, ait fini de se terminer
        synchronized(sessionLock) {
            if (activeSocket !== socket) {
                closeQuietly(socket) // déjà remplacée par une connexion plus récente
                return
            }
            try {
                onClient(socket)
            } catch (_: Exception) {
                // Client déconnecté, remplacé, délai dépassé ou flux invalide
            } finally {
                closeQuietly(socket)
                if (activeSocket === socket) activeSocket = null
            }
        }
    }

    /** Ferme la connexion en cours sans arrêter le serveur. */
    fun kickClient() {
        activeSocket?.let { closeQuietly(it) }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        kickClient()
        serverSocket?.let { closeQuietly(it) }
        serverSocket = null
    }

    fun release() {
        stop()
        scope.cancel()
    }

    private fun closeQuietly(c: Closeable) {
        try {
            c.close()
        } catch (_: Exception) {
        }
    }
}
