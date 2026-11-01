package nl.ndat.tvlauncher.cast.video

import java.io.ByteArrayOutputStream

data class H264Frame(
    val data: ByteArray,
    val isKeyFrame: Boolean,
    val hasSps: Boolean,
    val hasPps: Boolean,
    val spsData: ByteArray? = null,
    val ppsData: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as H264Frame
        return data.contentEquals(other.data)
    }

    override fun hashCode(): Int = data.contentHashCode()
}

class AnnexBParser {

    private val buffer = ByteArrayOutputStream(256 * 1024)

    /**
     * Feed incoming byte chunk into parser and return completed H.264 Access Units (Frames).
     * Filters out Filler NAL units (Type 12) sent by NVENC in CBR mode before delivering to MediaCodec.
     */
    @Synchronized
    fun parse(inputBytes: ByteArray, offset: Int = 0, length: Int = inputBytes.size): List<H264Frame> {
        buffer.write(inputBytes, offset, length)
        val data = buffer.toByteArray()
        val nals = findNalUnits(data)

        if (nals.isEmpty()) return emptyList()

        val frames = mutableListOf<H264Frame>()
        var currentFrameNalStarts = mutableListOf<Int>()
        var currentFrameNalLengths = mutableListOf<Int>()

        for (i in nals.indices) {
            val nal = nals[i]
            val nalType = nal.type

            // Strip out Filler Data NAL units (Type 12) sent by NVENC in CBR mode
            if (nalType == 12) {
                continue
            }

            if (nalType == 9 && currentFrameNalStarts.isNotEmpty()) { // AUD NAL type 9
                // Emit previous complete frame
                val frameData = extractFrameData(data, currentFrameNalStarts, currentFrameNalLengths)
                val frameInfo = analyzeFrame(data, currentFrameNalStarts, currentFrameNalLengths)
                frames.add(
                    H264Frame(
                        data = frameData,
                        isKeyFrame = frameInfo.isKeyFrame,
                        hasSps = frameInfo.hasSps,
                        hasPps = frameInfo.hasPps,
                        spsData = frameInfo.spsData,
                        ppsData = frameInfo.ppsData
                    )
                )

                currentFrameNalStarts = mutableListOf()
                currentFrameNalLengths = mutableListOf()
            }

            currentFrameNalStarts.add(nal.startOffset)
            currentFrameNalLengths.add(nal.length)
        }

        // Keep unparsed remaining buffer data for next packet
        if (frames.isNotEmpty() && currentFrameNalStarts.isNotEmpty()) {
            val remainingStart = currentFrameNalStarts.first()
            buffer.reset()
            buffer.write(data, remainingStart, data.size - remainingStart)
        } else if (frames.isNotEmpty()) {
            buffer.reset()
        }

        return frames
    }

    @Synchronized
    fun reset() {
        buffer.reset()
    }

    private data class NalInfo(
        val startOffset: Int,
        val payloadOffset: Int,
        val length: Int,
        val type: Int
    )

    private fun findNalUnits(data: ByteArray): List<NalInfo> {
        val nals = mutableListOf<NalInfo>()
        var i = 0
        var prevStart = -1
        var prevPayload = -1
        var prevType = -1

        while (i <= data.size - 4) {
            val startCodeLen = when {
                data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> 4
                data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 1.toByte() -> 3
                else -> 0
            }

            if (startCodeLen > 0) {
                val payloadOffset = i + startCodeLen
                // Code de début coupé en fin de bloc reçu : on attend la suite du flux
                // (sinon data[payloadOffset] sort du tableau et coupe la connexion)
                if (payloadOffset >= data.size) break
                val nalType = (data[payloadOffset].toInt() and 0x1F)

                if (prevStart != -1) {
                    nals.add(
                        NalInfo(
                            startOffset = prevStart,
                            payloadOffset = prevPayload,
                            length = i - prevStart,
                            type = prevType
                        )
                    )
                }

                prevStart = i
                prevPayload = payloadOffset
                prevType = nalType
                i += startCodeLen
            } else {
                i++
            }
        }

        if (prevStart != -1) {
            nals.add(
                NalInfo(
                    startOffset = prevStart,
                    payloadOffset = prevPayload,
                    length = data.size - prevStart,
                    type = prevType
                )
            )
        }

        return nals
    }

    private fun extractFrameData(
        fullData: ByteArray,
        nalStarts: List<Int>,
        nalLengths: List<Int>
    ): ByteArray {
        val totalLen = nalLengths.sum()
        val result = ByteArray(totalLen)
        var destPos = 0
        for (idx in nalStarts.indices) {
            val start = nalStarts[idx]
            val len = nalLengths[idx]
            System.arraycopy(fullData, start, result, destPos, len)
            destPos += len
        }
        return result
    }

    private data class FrameAnalysisResult(
        val isKeyFrame: Boolean,
        val hasSps: Boolean,
        val hasPps: Boolean,
        val spsData: ByteArray?,
        val ppsData: ByteArray?
    )

    private fun analyzeFrame(
        fullData: ByteArray,
        nalStarts: List<Int>,
        nalLengths: List<Int>
    ): FrameAnalysisResult {
        var isKeyFrame = false
        var hasSps = false
        var hasPps = false
        var spsData: ByteArray? = null
        var ppsData: ByteArray? = null

        for (idx in nalStarts.indices) {
            val start = nalStarts[idx]
            val len = nalLengths[idx]
            val startCodeLen = if (fullData[start + 2] == 1.toByte()) 3 else 4
            val nalType = (fullData[start + startCodeLen].toInt() and 0x1F)

            when (nalType) {
                5 -> isKeyFrame = true
                7 -> {
                    hasSps = true
                    spsData = ByteArray(len).apply {
                        System.arraycopy(fullData, start, this, 0, len)
                    }
                }
                8 -> {
                    hasPps = true
                    ppsData = ByteArray(len).apply {
                        System.arraycopy(fullData, start, this, 0, len)
                    }
                }
            }
        }

        return FrameAnalysisResult(isKeyFrame, hasSps, hasPps, spsData, ppsData)
    }
}
