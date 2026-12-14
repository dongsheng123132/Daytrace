package com.example.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File

private const val TAG = "VadAacSegmentWriter"

/**
 * Software Two-Stage VAD Zero-Write AAC Encoder:
 * - Lazily opens MediaCodec (AAC-LC) + MediaMuxer ONLY when actual human voice is detected.
 * - During silence, zero bytes are encoded and zero NAND flash writes happen.
 * - If an entire time slice is silent, the file is never written and [close] returns false.
 */
class VadAacSegmentWriter(
    private val outputFile: File,
    private val sampleRate: Int = 16000,
    private val bitrateBps: Int = 24000
) {
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex: Int = -1
    private var muxerStarted: Boolean = false
    private var initialized: Boolean = false
    private var failed: Boolean = false

    private var totalSamplesQueued: Long = 0L
    private var lastOutputPtsUs: Long = -1L

    val hasWrittenAudio: Boolean
        get() = initialized && muxerStarted && totalSamplesQueued > 0L

    private fun ensureInitialized(): Boolean {
        if (initialized) return true
        if (failed) return false

        return try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                sampleRate,
                1
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }

            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            val mp4Muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            codec = encoder
            muxer = mp4Muxer
            initialized = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize lazy AAC encoder", e)
            failed = true
            releaseResourcesSilently()
            runCatching { outputFile.delete() }
            false
        }
    }

    /**
     * Encodes 16-bit PCM mono little-endian bytes into AAC-LC and muxes into MP4 (.m4a).
     */
    fun writePcm(pcmBytes: ByteArray, byteLength: Int = pcmBytes.size): Boolean {
        if (byteLength <= 0) return true
        if (!ensureInitialized()) return false
        val encoder = codec ?: return false

        var offset = 0
        while (offset < byteLength) {
            val inputIndex = encoder.dequeueInputBuffer(10_000L)
            if (inputIndex >= 0) {
                val inputBuffer = encoder.getInputBuffer(inputIndex) ?: break
                inputBuffer.clear()
                val chunkSize = minOf(inputBuffer.remaining(), byteLength - offset)
                inputBuffer.put(pcmBytes, offset, chunkSize)

                val ptsUs = (totalSamplesQueued * 1_000_000L) / sampleRate
                encoder.queueInputBuffer(inputIndex, 0, chunkSize, ptsUs, 0)

                val samplesInChunk = chunkSize / 2
                totalSamplesQueued += samplesInChunk
                offset += chunkSize
            }
            drainOutput(endOfStream = false)
        }
        return true
    }

    /**
     * Flushes the AAC encoder & finalizes the MP4 muxer.
     * Returns true if valid audio was written, false if the slice was 100% silent or failed.
     */
    fun close(): Boolean {
        if (!initialized) {
            runCatching { if (outputFile.exists()) outputFile.delete() }
            return false
        }

        val encoder = codec
        if (encoder != null) {
            runCatching {
                val inputIndex = encoder.dequeueInputBuffer(20_000L)
                if (inputIndex >= 0) {
                    val ptsUs = (totalSamplesQueued * 1_000_000L) / sampleRate
                    encoder.queueInputBuffer(
                        inputIndex,
                        0,
                        0,
                        ptsUs,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                    )
                }
                drainOutput(endOfStream = true)
            }
        }

        releaseResourcesSilently()

        val valid = muxerStarted && outputFile.exists() && outputFile.length() >= 256L
        if (!valid) {
            runCatching { outputFile.delete() }
        }
        return valid
    }

    private fun drainOutput(endOfStream: Boolean) {
        val encoder = codec ?: return
        val mp4Muxer = muxer ?: return
        val bufferInfo = MediaCodec.BufferInfo()
        val timeoutUs = if (endOfStream) 15_000L else 0L
        var loops = 0

        while (loops < 80) {
            loops++
            val outputIndex = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    if (loops > 15) break
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = mp4Muxer.addTrack(encoder.outputFormat)
                        mp4Muxer.start()
                        muxerStarted = true
                    }
                }
                outputIndex >= 0 -> {
                    val outBuf = encoder.getOutputBuffer(outputIndex)
                    val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (!isCodecConfig && muxerStarted && trackIndex >= 0 && outBuf != null && bufferInfo.size > 0) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        if (bufferInfo.presentationTimeUs <= lastOutputPtsUs) {
                            bufferInfo.presentationTimeUs = lastOutputPtsUs + 1L
                        }
                        lastOutputPtsUs = bufferInfo.presentationTimeUs
                        mp4Muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                    }
                    encoder.releaseOutputBuffer(outputIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
                else -> break
            }
        }
    }

    private fun releaseResourcesSilently() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null

        if (muxerStarted) {
            runCatching { muxer?.stop() }
        }
        runCatching { muxer?.release() }
        muxer = null
        initialized = false
    }
}
