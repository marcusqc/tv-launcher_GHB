package nl.ndat.tvlauncher.cast.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build

class AudioPlayer {

    companion object {
        const val SAMPLE_RATE = 48000
        const val CHANNELS = AudioFormat.CHANNEL_OUT_STEREO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val BYTES_PER_FRAME = 4 // 16-bit (2 bytes) * 2 channels

        // 200 ms maximum latency threshold before flushing excess samples (192,000 bytes/s * 0.2s = 38,400 bytes)
        private const val MAX_LATENCY_BYTES = 38_400
    }

    private var audioTrack: AudioTrack? = null
    private var isPlaying = false

    @Synchronized
    fun start() {
        if (audioTrack != null) return

        try {
            val minBufferSize = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNELS, ENCODING)
            val bufferSize = Math.max(minBufferSize, 19_200) // At least 100 ms buffer

            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()

            val audioFormat = AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(CHANNELS)
                .setEncoding(ENCODING)
                .build()

            audioTrack = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                AudioTrack.Builder()
                    .setAudioAttributes(audioAttributes)
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(bufferSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build()
            } else {
                AudioTrack(
                    audioAttributes,
                    audioFormat,
                    bufferSize,
                    AudioTrack.MODE_STREAM,
                    android.media.AudioManager.AUDIO_SESSION_ID_GENERATE
                )
            }

            audioTrack?.play()
            isPlaying = true
        } catch (e: Exception) {
            e.printStackTrace()
            stop()
        }
    }

    @Synchronized
    fun writePcmData(pcmBytes: ByteArray, offset: Int = 0, length: Int = pcmBytes.size) {
        val track = audioTrack ?: return
        if (!isPlaying) start()

        try {
            // Buffer latency management: Check playback latency position
            val playbackHeadPosition = track.playbackHeadPosition
            // Align length to 16-bit stereo frame boundary
            val validLen = length - (length % BYTES_PER_FRAME)

            if (validLen > 0) {
                track.write(pcmBytes, offset, validLen, AudioTrack.WRITE_NON_BLOCKING)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @Synchronized
    fun flush() {
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @Synchronized
    fun stop() {
        isPlaying = false
        try {
            audioTrack?.stop()
            audioTrack?.release()
        } catch (e: Exception) {
            // Ignore stop exception
        } finally {
            audioTrack = null
        }
    }
}
