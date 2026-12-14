package com.example.audio

import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

data class AcousticAnalysisResult(
    val vadSpeechRatio: Float,
    val vadSpeechDurationMs: Long,
    val peakDb: Float,
    val waveformPeaksCsv: String,
    val durationMs: Long
)

object SegmentAcousticAnalyzer {

    /**
     * Pure offline Android MediaExtractor + MediaCodec PCM analyzer.
     * Computes real energy-based VAD speech ratio, peak dB, and 48-bar waveform envelope
     * for any local .m4a / .mp3 / .wav / .amr recording or imported call audio.
     */
    suspend fun analyzeAudioFile(
        file: File,
        vadThresholdDb: Int = -36
    ): AcousticAnalysisResult = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() == 0L) {
            return@withContext AcousticAnalysisResult(0f, 0L, -60f, "", 0L)
        }
        val durationMs = AudioCryptoUtil.readAudioDurationMs(file.absolutePath)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) {
                return@withContext AcousticAnalysisResult(0f, 0L, -60f, "", durationMs)
            }
            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext AcousticAnalysisResult(
                0f, 0L, -60f, "", durationMs
            )
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var isInputDone = false
            var isOutputDone = false

            val frameEnergies = ArrayList<Float>(256)
            var speechFrames = 0
            var totalFrames = 0
            var maxPeakDb = -60f

            // Cap decode frames to keep UI snappy even on 1-hour call recordings
            val maxProcessedBuffers = 6000
            var processedBuffers = 0

            while (!isOutputDone && processedBuffers < maxProcessedBuffers) {
                if (!isInputDone) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        if (inputBuffer != null) {
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                isInputDone = true
                            } else {
                                codec.queueInputBuffer(
                                    inputIndex, 0, sampleSize, extractor.sampleTime, 0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                if (outputIndex >= 0) {
                    processedBuffers++
                    val outputBuffer = codec.getOutputBuffer(outputIndex)
                    if (outputBuffer != null && bufferInfo.size > 1) {
                        outputBuffer.position(bufferInfo.offset)
                        outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        val shortBuffer = outputBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val count = shortBuffer.remaining()
                        if (count > 0) {
                            var sumSquares = 0.0
                            var maxAbs = 0
                            // Sample every 2nd sample for fast RMS estimation
                            var idx = 0
                            var samples = 0
                            while (idx < count) {
                                val s = shortBuffer.get(idx).toInt()
                                val a = abs(s)
                                if (a > maxAbs) maxAbs = a
                                sumSquares += s.toDouble() * s.toDouble()
                                idx += 2
                                samples++
                            }
                            if (samples > 0) {
                                val rms = sqrt(sumSquares / samples)
                                val rmsDb = if (rms <= 1.0) -60f else (20.0 * log10(rms / 32767.0)).toFloat()
                                    .coerceIn(-60f, 0f)
                                val peakFrameDb = AudioCryptoUtil.amplitudeToDb(maxAbs)
                                if (peakFrameDb > maxPeakDb) maxPeakDb = peakFrameDb
                                totalFrames++
                                if (rmsDb >= vadThresholdDb.toFloat()) {
                                    speechFrames++
                                }
                                frameEnergies.add(AudioCryptoUtil.dbToNormalized(rmsDb))
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        isOutputDone = true
                    }
                }
            }

            val speechRatio = if (totalFrames > 0) {
                (speechFrames.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val speechDurationMs = (durationMs * speechRatio).toLong()
            val peaksCsv = AudioCryptoUtil.encodeWaveformPeaks(frameEnergies, 48)
            AcousticAnalysisResult(
                vadSpeechRatio = speechRatio,
                vadSpeechDurationMs = speechDurationMs,
                peakDb = maxPeakDb,
                waveformPeaksCsv = peaksCsv,
                durationMs = max(durationMs, 0L)
            )
        } catch (_: Exception) {
            AcousticAnalysisResult(0f, 0L, -60f, "", durationMs)
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }
}

/**
 * Wrapper around Android's on-device SpeechRecognizer (prefers createOnDeviceSpeechRecognizer on API 31+
 * with EXTRA_PREFER_OFFLINE=true) for offline voice-note dictation on evidence records.
 */
class OfflineDictationController(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ||
                SpeechRecognizer.isRecognitionAvailable(context)
        } else {
            SpeechRecognizer.isRecognitionAvailable(context)
        }
    }

    fun startListening(
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        stop()
        val sr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        ) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            onError("当前设备未安装系统离线语音识别引擎，您可以直接手动编辑转写文字。")
            return
        }
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "未识别到清晰语音，请靠近麦克风重试"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "语音输入超时"
                    SpeechRecognizer.ERROR_AUDIO -> "麦克风被占用，请先暂停守护录音再口述速记"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "缺少麦克风权限"
                    else -> "本机离线语音识别暂不可用（错误码 $error），可手动编辑文本"
                }
                onError(msg)
            }

            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                onFinalResult(text)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (text.isNotBlank()) onPartialResult(text)
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        try {
            sr.startListening(intent)
        } catch (e: Exception) {
            onError("无法启动本机语音识别：${e.localizedMessage ?: "未知错误"}")
        }
    }

    fun stop() {
        try {
            recognizer?.stopListening()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }
}
