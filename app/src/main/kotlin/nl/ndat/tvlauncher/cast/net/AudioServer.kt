package nl.ndat.tvlauncher.cast.net

import nl.ndat.tvlauncher.cast.audio.AudioPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Socket

/** Reçoit le son du PC (PCM 16 bits stéréo 48 kHz brut) sur le port 5001. */
class AudioServer(
    private val audioPlayer: AudioPlayer,
    port: Int = 5001
) {
    private val _isAudioConnected = MutableStateFlow(false)
    val isAudioConnected: StateFlow<Boolean> = _isAudioConnected.asStateFlow()

    private val receiver = TcpReceiver(
        port = port,
        readTimeoutMs = 5_000,
        receiveBufferBytes = 64 * 1024,
        onServerError = { _isAudioConnected.value = false },
        onClient = ::handleClientSession
    )

    fun start() = receiver.start()

    fun stop() {
        receiver.stop()
        audioPlayer.stop()
        _isAudioConnected.value = false
    }

    fun disconnectClient() = receiver.kickClient()

    fun release() {
        receiver.release()
        audioPlayer.stop()
    }

    private fun handleClientSession(socket: Socket) {
        val input = socket.getInputStream()
        val buffer = ByteArray(4096) // ~21 ms de son à 48 kHz stéréo
        audioPlayer.start()
        _isAudioConnected.value = true
        try {
            while (true) {
                val bytesRead = input.read(buffer)
                if (bytesRead == -1) break
                audioPlayer.writePcmData(buffer, 0, bytesRead)
            }
        } finally {
            audioPlayer.stop()
            _isAudioConnected.value = false
        }
    }
}
