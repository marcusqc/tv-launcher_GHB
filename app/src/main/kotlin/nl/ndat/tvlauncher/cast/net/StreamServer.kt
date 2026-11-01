package nl.ndat.tvlauncher.cast.net

import nl.ndat.tvlauncher.cast.video.AnnexBParser
import nl.ndat.tvlauncher.cast.video.H264Decoder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Socket

sealed class ConnectionState {
    object Waiting : ConnectionState()
    /** Un PC s'est connecté mais n'a encore rien envoyé (ex. test de connexion du script). */
    data class Connected(val clientAddress: String) : ConnectionState()
    data class Streaming(val clientAddress: String) : ConnectionState()
    data class Error(val message: String) : ConnectionState()
}

/** Reçoit le flux H.264 Annex-B du PC sur le port 5000 et le passe au décodeur. */
class StreamServer(
    private val h264Decoder: H264Decoder,
    port: Int = 5000
) {
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Waiting)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val parser = AnnexBParser()

    private val receiver = TcpReceiver(
        port = port,
        readTimeoutMs = 5_000,
        receiveBufferBytes = 512 * 1024,
        onServerError = { _connectionState.value = ConnectionState.Error(it) },
        onClient = ::handleClientSession
    )

    fun start() {
        _connectionState.value = ConnectionState.Waiting
        receiver.start()
    }

    fun stop() {
        receiver.stop()
        _connectionState.value = ConnectionState.Waiting
    }

    /** Ferme la connexion du PC en cours ; le serveur reste à l'écoute. */
    fun disconnectClient() = receiver.kickClient()

    fun release() = receiver.release()

    private fun handleClientSession(socket: Socket) {
        val client = socket.inetAddress?.hostAddress ?: "PC"
        _connectionState.value = ConnectionState.Connected(client)
        parser.reset()
        h264Decoder.resetCodec()

        val input = socket.getInputStream()
        val buffer = ByteArray(64 * 1024)
        try {
            var receiving = false
            while (true) {
                val bytesRead = input.read(buffer)
                if (bytesRead == -1) break
                if (!receiving) {
                    receiving = true
                    _connectionState.value = ConnectionState.Streaming(client)
                }
                for (frame in parser.parse(buffer, 0, bytesRead)) {
                    h264Decoder.feedFrame(frame)
                }
            }
        } finally {
            h264Decoder.resetCodec()
            parser.reset()
            _connectionState.value = ConnectionState.Waiting
        }
    }
}
