package nl.ndat.tvlauncher.cast.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class DecoderStats(
    val fps: Int = 0,
    val bitrateMbps: Float = 0f,
    val resolution: String = "-",
    val droppedFrames: Int = 0,
    val smoothingMs: Int = 0
)

class H264Decoder {

    private companion object {
        const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
        const val INPUT_TIMEOUT_US = 10_000L      // image normale : on jette si le décodeur est plein
        const val KEYFRAME_TIMEOUT_US = 100_000L  // image clé : on attend plus, sinon 2 s d'écran figé
        const val OUTPUT_TIMEOUT_US = 10_000L     // évite une boucle qui tourne à 100 % du processeur
    }

    @Volatile private var mediaCodec: MediaCodec? = null
    @Volatile private var surface: Surface? = null
    private var drainJob: Job? = null

    private var currentSps: ByteArray? = null
    private var currentPps: ByteArray? = null
    private var isConfigured = false

    @Volatile private var width = 0
    @Volatile private var height = 0

    private val _stats = MutableStateFlow(DecoderStats())
    val stats: StateFlow<DecoderStats> = _stats.asStateFlow()

    private val renderedFrames = AtomicInteger(0)
    private var byteCount = 0L
    private var droppedCount = 0
    private var lastStatsTimestamp = System.currentTimeMillis()

    private val decoderScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val pacer = FramePacer()

    /**
     * Appelé à chaque création / modification / destruction de la SurfaceView.
     * Si la surface change pendant la diffusion, le décodeur est recréé à la prochaine image clé.
     */
    @Synchronized
    fun setSurface(newSurface: Surface?) {
        if (newSurface === surface) return
        surface = newSurface
        if (isConfigured) stopCodec()
    }

    @Synchronized
    fun feedFrame(frame: H264Frame) {
        if (frame.hasSps && frame.spsData != null) currentSps = frame.spsData
        if (frame.hasPps && frame.ppsData != null) currentPps = frame.ppsData

        if (currentSps == null || currentPps == null) return

        if (!isConfigured) {
            // Démarrer uniquement sur une image clé (le PC renvoie SPS+PPS avec chaque IDR)
            if (!frame.isKeyFrame) return
            if (!configureCodec()) return
        }

        decodeFrame(frame)
    }

    private fun configureCodec(): Boolean {
        val targetSurface = surface ?: return false

        try {
            stopCodec()

            // Taille indicative : le vrai format est lu dans le SPS (csd-0) par le décodeur
            val format = MediaFormat.createVideoFormat(MIME, 1920, 1080)
            currentSps?.let { format.setByteBuffer("csd-0", ByteBuffer.wrap(it)) }
            currentPps?.let { format.setByteBuffer("csd-1", ByteBuffer.wrap(it)) }

            val info = findHardwareDecoder()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && info != null) {
                val caps = info.getCapabilitiesForType(MIME)
                if (caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)) {
                    format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                }
            }
            // Clé de faible latence propre aux Fire TV (ignorée ailleurs)
            format.setInteger("vdec-lowlatency", 1)

            val codec = if (info != null) {
                MediaCodec.createByCodecName(info.name)
            } else {
                MediaCodec.createDecoderByType(MIME)
            }
            codec.configure(format, targetSurface, null, 0)
            codec.start()

            mediaCodec = codec
            isConfigured = true
            pacer.reset()
            drainJob = decoderScope.launch { drainOutputLoop(codec) }
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            stopCodec()
            return false
        }
    }

    private fun decodeFrame(frame: H264Frame) {
        val codec = mediaCodec ?: return
        try {
            val timeout = if (frame.isKeyFrame) KEYFRAME_TIMEOUT_US else INPUT_TIMEOUT_US
            val inputIndex = codec.dequeueInputBuffer(timeout)
            if (inputIndex < 0) {
                // Décodeur saturé : jeter l'image pour ne pas accumuler de retard
                droppedCount++
                if (frame.isKeyFrame) stopCodec() // sans cette IDR, la suite est inutilisable : on repart à la suivante
                return
            }
            val buffer = codec.getInputBuffer(inputIndex) ?: return
            buffer.clear()
            if (frame.data.size > buffer.capacity()) {
                // Image plus grande que le tampon du décodeur : on la jette
                codec.queueInputBuffer(inputIndex, 0, 0, 0, 0)
                droppedCount++
                return
            }
            buffer.put(frame.data)

            val flags = if (frame.isKeyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            codec.queueInputBuffer(inputIndex, 0, frame.data.size, System.nanoTime() / 1000L, flags)

            byteCount += frame.data.size
            updateStats()
        } catch (e: Exception) {
            e.printStackTrace()
            stopCodec() // on repartira à la prochaine image clé
        }
    }

    private fun drainOutputLoop(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (decoderScope.isActive && mediaCodec === codec) {
            try {
                val index = codec.dequeueOutputBuffer(info, OUTPUT_TIMEOUT_US)
                when {
                    index >= 0 -> {
                        // presentationTimeUs = heure d'arrivée de l'image (voir decodeFrame) :
                        // on l'affiche à intervalle régulier plutôt qu'au rythme des à-coups du Wi-Fi
                        val slot = pacer.schedule(info.presentationTimeUs * 1000L)
                        if (slot < 0) {
                            codec.releaseOutputBuffer(index, false) // trop de retard : image sautée
                            droppedCount++
                        } else {
                            codec.releaseOutputBuffer(index, maxOf(slot, System.nanoTime()))
                            renderedFrames.incrementAndGet()
                        }
                    }
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> readOutputSize(codec.outputFormat)
                }
            } catch (_: Exception) {
                break // codec arrêté depuis un autre thread
            }
        }
    }

    private fun readOutputSize(format: MediaFormat) {
        try {
            val hasCrop = format.containsKey("crop-right") && format.containsKey("crop-bottom")
            width = if (hasCrop) format.getInteger("crop-right") - format.getInteger("crop-left") + 1
            else format.getInteger(MediaFormat.KEY_WIDTH)
            height = if (hasCrop) format.getInteger("crop-bottom") - format.getInteger("crop-top") + 1
            else format.getInteger(MediaFormat.KEY_HEIGHT)
        } catch (_: Exception) {
        }
    }

    private fun findHardwareDecoder(): MediaCodecInfo? {
        return MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { info ->
            !info.isEncoder &&
                info.supportedTypes.any { it.equals(MIME, ignoreCase = true) } &&
                !info.name.startsWith("OMX.google.", ignoreCase = true) &&
                !info.name.startsWith("c2.android.", ignoreCase = true) &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || info.isHardwareAccelerated)
        }
    }

    private fun updateStats() {
        val now = System.currentTimeMillis()
        val elapsed = now - lastStatsTimestamp
        if (elapsed >= 1000) {
            val fps = (renderedFrames.getAndSet(0) * 1000f / elapsed).toInt()
            val mbps = byteCount * 8f / (elapsed * 1000f)
            _stats.value = DecoderStats(
                fps = fps,
                bitrateMbps = String.format(Locale.US, "%.2f", mbps).toFloat(),
                resolution = if (width > 0) "${width}x${height}" else "-",
                droppedFrames = droppedCount,
                smoothingMs = pacer.averageDelayMs.toInt()
            )
            byteCount = 0L
            lastStatsTimestamp = now
        }
    }

    @Synchronized
    fun resetCodec() {
        stopCodec()
    }

    private fun stopCodec() {
        val codec = mediaCodec
        mediaCodec = null
        isConfigured = false
        drainJob?.cancel()
        drainJob = null
        try {
            codec?.stop()
        } catch (_: Exception) {
        }
        try {
            codec?.release()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun release() {
        stopCodec()
        surface = null
    }
}
