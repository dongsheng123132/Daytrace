package com.example.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.ShengXiaApp
import com.example.audio.AudioCryptoUtil
import com.example.audio.VadAacSegmentWriter
import com.example.context.PlaceSnapshot
import com.example.data.GapReason
import com.example.data.RecorderSettings
import com.example.data.RecordingMode
import com.example.data.SourceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

private const val TAG = "DaytraceCaptureService"

class RecorderForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "daytrace_capture_channel"
        const val NOTIFICATION_ID = 2026
        const val ACTION_START = "com.example.action.START_RECORDING"
        const val ACTION_STOP = "com.example.action.STOP_RECORDING"
        const val ACTION_PIN_NOW = "com.example.action.SEAL_NOW"

        private const val SAMPLE_RATE = 16000
        private const val BITRATE = 24000
        private const val FRAME_SAMPLES = 1600 // 100ms at 16kHz
        private const val PRE_ROLL_FRAMES = 15 // 1.5s RAM ring buffer
        private const val HANGOVER_FRAMES = 25 // 2.5s post-speech tail

        fun startRecording(context: Context) {
            val intent = Intent(context, RecorderForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopRecording(context: Context) {
            val intent = Intent(context, RecorderForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun pinNow(context: Context) {
            val intent = Intent(context, RecorderForegroundService::class.java).apply {
                action = ACTION_PIN_NOW
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var audioManager: AudioManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private var mediaRecorder: MediaRecorder? = null
    private var currentSegmentFile: File? = null
    private var currentSegmentStartMs: Long = 0L
    private var currentSegmentPlace: PlaceSnapshot? = null
    private var sessionStartMs: Long = 0L
    private var currentSettings: RecorderSettings = RecorderSettings()

    private var meterJob: Job? = null
    private var vadCaptureJob: Job? = null
    private var settingsObserverJob: Job? = null

    private var usingVadZeroWriteEngine = false
    private val pinRequestedInVadLoop = AtomicBoolean(false)

    private val segmentPeaks = ArrayList<Float>(512)
    private var segmentSpeechTicks = 0
    private var segmentTotalTicks = 0
    private var segmentPeakDb = -60f

    private var sessionSilenceSkippedMs = 0L
    private var sessionSpeechWrittenMs = 0L

    private var isInterrupted = false
    private var gapStartMs = 0L
    private var gapReason = GapReason.AUDIO_FOCUS_LOSS

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (RecorderStateHolder.state.value.status == RecorderStatus.RECORDING && !isInterrupted) {
                    handleInterruption(
                        reason = GapReason.AUDIO_FOCUS_LOSS,
                        detail = "Phone call or voice app took audio focus — current slice saved safely"
                    )
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (isInterrupted) {
                    handleAutoResume()
                }
            }
        }
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val anySilenced = configs?.any { it.isClientSilenced } == true
                if (anySilenced && RecorderStateHolder.state.value.status == RecorderStatus.RECORDING && !isInterrupted) {
                    handleInterruption(
                        reason = GapReason.MIC_SILENCED_CALL,
                        detail = "Call or higher-priority mic active — waiting to auto-resume"
                    )
                } else if (!anySilenced && isInterrupted) {
                    handleAutoResume()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        createNotificationChannel()
        audioManager.registerAudioRecordingCallback(recordingCallback, null)

        val app = application as ShengXiaApp
        settingsObserverJob = serviceScope.launch {
            app.userPreferences.settingsFlow.collect { updated ->
                currentSettings = updated
                RecorderStateHolder.update {
                    it.copy(
                        mode = updated.mode,
                        segmentDurationTargetMs = updated.segmentDurationMinutes * 60_000L,
                        vadPowerSaverActive = updated.vadPowerSaverEnabled
                    )
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundSafe(buildNotification(isInterrupted = false))
                serviceScope.launch {
                    val app = application as ShengXiaApp
                    currentSettings = app.userPreferences.settingsFlow.first()
                    startSession()
                }
            }
            ACTION_PIN_NOW -> {
                serviceScope.launch {
                    pinCurrentAndContinue()
                }
            }
            ACTION_STOP -> {
                serviceScope.launch {
                    stopSessionAndSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        meterJob?.cancel()
        vadCaptureJob?.cancel()
        settingsObserverJob?.cancel()
        runCatching { (application as ShengXiaApp).locationManager.stopTrailTracking() }
        runCatching { audioManager.unregisterAudioRecordingCallback(recordingCallback) }
        abandonAudioFocus()
        releaseWakeLock()
        releaseRecorderSilently()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafe(notification: Notification) {
        val app = application as ShengXiaApp
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasLoc = app.locationManager.hasLocationPermission()
            val serviceType = if (hasLoc) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            try {
                startForeground(NOTIFICATION_ID, notification, serviceType)
            } catch (e: SecurityException) {
                Log.w(TAG, "Falling back to microphone-only FGS type", e)
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private suspend fun startSession() {
        if (RecorderStateHolder.state.value.status == RecorderStatus.RECORDING) return
        val app = application as ShengXiaApp
        sessionStartMs = System.currentTimeMillis()
        sessionSilenceSkippedMs = 0L
        sessionSpeechWrittenMs = 0L
        isInterrupted = false
        requestAudioFocus()
        if (currentSettings.useWakeLock) {
            acquireWakeLock()
        }

        // Start battery-aware Play Services Fused GPS Place Trail tracking when enabled & permitted
        var gpsActive = false
        if (currentSettings.gpsTrailEnabled && app.locationManager.hasLocationPermission()) {
            app.locationManager.startTrailTracking(
                intervalSeconds = currentSettings.gpsIntervalSeconds,
                ecoPowerMode = currentSettings.vadPowerSaverEnabled
            ) { location, place ->
                serviceScope.launch {
                    app.repository.logLocationTrail(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        accuracyMeters = location.accuracy,
                        placeName = place.placeName,
                        source = "FUSED_GPS"
                    )
                }
            }
            gpsActive = app.locationManager.isTracking.value
        }

        currentSegmentPlace = app.locationManager.currentPlace.value ?: app.locationManager.fetchCurrentPlace()
        val placeTag = currentSegmentPlace?.placeName?.takeIf { it.isNotBlank() }?.let { " @ $it" } ?: ""

        val started = startCaptureEngine()
        if (!started) {
            app.locationManager.stopTrailTracking()
            stopSelf()
            return
        }

        val engineNote = if (usingVadZeroWriteEngine) "VAD Eco" else "Continuous"
        RecorderStateHolder.update {
            it.copy(
                status = RecorderStatus.RECORDING,
                mode = currentSettings.mode,
                sessionStartMs = sessionStartMs,
                sessionElapsedMs = 0L,
                currentSegmentElapsedMs = 0L,
                segmentDurationTargetMs = currentSettings.segmentDurationMinutes * 60_000L,
                segmentsCompletedInSession = 0,
                interruptionCount = 0,
                vadPowerSaverActive = usingVadZeroWriteEngine,
                isEncodingSpeech = !usingVadZeroWriteEngine,
                silenceSkippedMs = 0L,
                totalSpeechWrittenMs = 0L,
                estimatedPowerSavedPct = 0,
                isGpsTrailActive = gpsActive,
                lastStatusBanner = if (currentSettings.mode == RecordingMode.ROLLING_BUFFER) {
                    "$engineNote · Buffer (${currentSettings.rollingWindowMinutes}m)$placeTag"
                } else {
                    "$engineNote · All-Day (${currentSettings.segmentDurationMinutes}m slice)$placeTag"
                },
                errorMessage = null
            )
        }
        updateNotification(isInterrupted = false)
    }

    private fun startCaptureEngine(): Boolean {
        if (currentSettings.vadPowerSaverEnabled) {
            val vadStarted = startVadZeroWriteLoop()
            if (vadStarted) {
                usingVadZeroWriteEngine = true
                return true
            }
            Log.w(TAG, "VAD Zero-Write AudioRecord unavailable; falling back to MediaRecorder")
        }
        usingVadZeroWriteEngine = false
        val started = beginMediaRecorderSegment()
        if (started) {
            startMediaRecorderMeteringLoop()
        }
        return started
    }

    /**
     * Software Two-Stage VAD Zero-Write Battery Saver:
     * Stage 1: Lightweight 16kHz PCM read in RAM + RMS dB / Zero-Crossing check.
     * Stage 2: During silence, discard PCM in RAM (zero AAC encoding, zero NAND flash I/O).
     *          Only open MediaCodec AAC-LC + MediaMuxer on speech, flushing a 1.5s pre-roll buffer
     *          and holding a 2.5s hangover tail so speech is never clipped.
     */
    @SuppressLint("MissingPermission")
    private fun startVadZeroWriteLoop(): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false

        val audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(minBuf * 2, FRAME_SAMPLES * 4)
            )
        } catch (e: Exception) {
            Log.e(TAG, "AudioRecord creation failed", e)
            return false
        }

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { audioRecord.release() }
            return false
        }

        try {
            audioRecord.startRecording()
        } catch (e: Exception) {
            Log.e(TAG, "AudioRecord.startRecording failed", e)
            runCatching { audioRecord.release() }
            return false
        }

        vadCaptureJob?.cancel()
        pinRequestedInVadLoop.set(false)
        vadCaptureJob = serviceScope.launch(Dispatchers.IO) {
            val app = application as ShengXiaApp
            val pcmShorts = ShortArray(FRAME_SAMPLES)
            val preRollQueue = ArrayDeque<ByteArray>(PRE_ROLL_FRAMES + 2)

            var segStartMs = System.currentTimeMillis()
            var segFile = app.repository.createNewSegmentFile(
                startTimeMs = segStartMs,
                isAllDay = currentSettings.mode == RecordingMode.ALL_DAY
            )
            var writer: VadAacSegmentWriter? = null
            var hangoverFrames = 0
            val peaks = ArrayList<Float>(512)
            var speechTicks = 0
            var totalTicks = 0
            var peakDb = -60f

            suspend fun flushSlice(pinAfterSave: Boolean) {
                val endMs = System.currentTimeMillis()
                val place = app.locationManager.currentPlace.value ?: currentSegmentPlace
                val wroteAudio = writer?.close() == true
                writer = null

                if (wroteAudio && segFile.exists() && segFile.length() >= 256L) {
                    val speechRatio = if (totalTicks > 0) {
                        (speechTicks.toFloat() / totalTicks.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val peaksCsv = AudioCryptoUtil.encodeWaveformPeaks(peaks, 48)
                    val sourceType = if (currentSettings.mode == RecordingMode.ALL_DAY) {
                        SourceType.ALL_DAY
                    } else {
                        SourceType.ROLLING_BUFFER
                    }
                    val saved = app.repository.saveRecordedSegment(
                        file = segFile,
                        sourceType = sourceType,
                        startTimeMs = segStartMs,
                        endTimeMs = endMs,
                        vadSpeechRatio = speechRatio,
                        vadSpeechDurationMs = speechTicks * 100L,
                        peakDb = peakDb,
                        waveformPeaksCsv = peaksCsv,
                        place = place,
                        sampleRateHz = SAMPLE_RATE,
                        bitrateBps = BITRATE
                    )
                    app.repository.pruneExpiredSegments(currentSettings)

                    if (pinAfterSave) {
                        val pinned = if (saved != null) {
                            app.repository.pinMoment(
                                segmentId = saved.id,
                                tag = "Pinned Moment",
                                note = "Pinned live during Daytrace VAD capture"
                            )
                        } else {
                            app.repository.pinLatestSegment(tag = "Pinned Moment")
                        }
                        if (pinned != null) {
                            RecorderStateHolder.update {
                                it.copy(
                                    segmentsCompletedInSession = it.segmentsCompletedInSession + 1,
                                    lastSealedHash = pinned.sha256Hash,
                                    lastStatusBanner = "Moment pinned safely to your Life Stream"
                                )
                            }
                        }
                    } else if (saved != null) {
                        RecorderStateHolder.update {
                            it.copy(
                                segmentsCompletedInSession = it.segmentsCompletedInSession + 1,
                                currentSegmentElapsedMs = 0L,
                                activeSpeechMsInSegment = 0L,
                                lastStatusBanner = "Voice slice saved (silent periods skipped)"
                            )
                        }
                    }
                } else {
                    // 100% silent slice: zero disk writes!
                    runCatching { if (segFile.exists()) segFile.delete() }
                    if (pinAfterSave) {
                        val pinned = app.repository.pinLatestSegment(tag = "Pinned Moment")
                        if (pinned != null) {
                            RecorderStateHolder.update {
                                it.copy(
                                    lastSealedHash = pinned.sha256Hash,
                                    lastStatusBanner = "Latest voice slice pinned safely"
                                )
                            }
                        }
                    } else {
                        RecorderStateHolder.update {
                            it.copy(
                                currentSegmentElapsedMs = 0L,
                                activeSpeechMsInSegment = 0L,
                                lastStatusBanner = "100% silent window skipped — zero disk write"
                            )
                        }
                    }
                }

                // Reset state for next slice
                peaks.clear()
                speechTicks = 0
                totalTicks = 0
                peakDb = -60f
                hangoverFrames = 0
                segStartMs = System.currentTimeMillis()
                currentSegmentPlace = app.locationManager.currentPlace.value ?: currentSegmentPlace
                segFile = app.repository.createNewSegmentFile(
                    startTimeMs = segStartMs,
                    isAllDay = currentSettings.mode == RecordingMode.ALL_DAY
                )
            }

            try {
                while (isActive) {
                    val readCount = audioRecord.read(pcmShorts, 0, FRAME_SAMPLES)
                    if (readCount <= 0) {
                        delay(20L)
                        continue
                    }

                    // Stage 1: Compute RMS dB & Zero-Crossing Rate in RAM
                    var sumSq = 0.0
                    var zeroCrossings = 0
                    var prevSign = pcmShorts[0] >= 0
                    for (i in 0 until readCount) {
                        val s = pcmShorts[i].toDouble()
                        sumSq += s * s
                        val sign = pcmShorts[i] >= 0
                        if (sign != prevSign) {
                            zeroCrossings++
                            prevSign = sign
                        }
                    }
                    val rms = sqrt(sumSq / readCount.toDouble())
                    val db = if (rms <= 1.0) -60f else (20.0 * log10(rms / 32768.0)).toFloat().coerceIn(-60f, 0f)
                    val zcr = zeroCrossings.toFloat() / readCount.toFloat()
                    val normalized = AudioCryptoUtil.dbToNormalized(db)

                    val threshold = currentSettings.vadThresholdDb.toFloat()
                    val isSpeechFrame = db >= threshold && (zcr in 0.01f..0.48f || db >= threshold + 6f)

                    // Convert 16-bit PCM shorts to little-endian ByteArray
                    val frameBytes = ByteArray(readCount * 2)
                    for (i in 0 until readCount) {
                        val v = pcmShorts[i].toInt()
                        frameBytes[i * 2] = (v and 0xFF).toByte()
                        frameBytes[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
                    }

                    val frameMs = (readCount * 1000L) / SAMPLE_RATE
                    totalTicks++
                    if (db > peakDb) peakDb = db
                    peaks.add(normalized)

                    val isEncodingNow: Boolean
                    if (isSpeechFrame) {
                        hangoverFrames = HANGOVER_FRAMES
                        speechTicks++
                        isEncodingNow = true
                    } else if (hangoverFrames > 0) {
                        hangoverFrames--
                        isEncodingNow = true
                    } else {
                        isEncodingNow = false
                    }

                    // Stage 2: Write ONLY on speech + hangover; discard silence in RAM
                    if (isEncodingNow) {
                        val activeWriter = writer ?: VadAacSegmentWriter(segFile, SAMPLE_RATE, BITRATE).also {
                            writer = it
                        }
                        if (preRollQueue.isNotEmpty()) {
                            while (preRollQueue.isNotEmpty()) {
                                val pre = preRollQueue.removeFirst()
                                activeWriter.writePcm(pre, pre.size)
                            }
                        }
                        activeWriter.writePcm(frameBytes, frameBytes.size)
                        sessionSpeechWrittenMs += frameMs
                    } else {
                        if (preRollQueue.size >= PRE_ROLL_FRAMES) {
                            preRollQueue.removeFirst()
                        }
                        preRollQueue.addLast(frameBytes)
                        sessionSilenceSkippedMs += frameMs
                    }

                    val now = System.currentTimeMillis()
                    val segElapsed = max(0L, now - segStartMs)
                    val totalElapsed = max(0L, now - sessionStartMs)
                    val targetMs = currentSettings.segmentDurationMinutes * 60_000L

                    val totalAccountedMs = (sessionSilenceSkippedMs + sessionSpeechWrittenMs).coerceAtLeast(1L)
                    val silenceRatio = sessionSilenceSkippedMs.toFloat() / totalAccountedMs.toFloat()
                    // Skipping AAC encoding + NAND flash I/O cuts ~30-50% of recording overhead in mostly-quiet days
                    val estSavedPct = (silenceRatio * 48f).toInt().coerceIn(0, 50)

                    RecorderStateHolder.update { prev ->
                        val nextWave = prev.liveWaveform.drop(1) + normalized.coerceAtLeast(0.06f)
                        prev.copy(
                            sessionElapsedMs = totalElapsed,
                            currentSegmentElapsedMs = segElapsed,
                            segmentDurationTargetMs = targetMs,
                            currentDb = db,
                            isVoiceActive = isSpeechFrame,
                            activeSpeechMsInSegment = speechTicks * 100L,
                            liveWaveform = nextWave,
                            vadPowerSaverActive = true,
                            isEncodingSpeech = isEncodingNow,
                            silenceSkippedMs = sessionSilenceSkippedMs,
                            totalSpeechWrittenMs = sessionSpeechWrittenMs,
                            estimatedPowerSavedPct = estSavedPct,
                            isGpsTrailActive = app.locationManager.isTracking.value
                        )
                    }

                    if (pinRequestedInVadLoop.compareAndSet(true, false)) {
                        flushSlice(pinAfterSave = true)
                    } else if (segElapsed >= targetMs) {
                        flushSlice(pinAfterSave = false)
                    }
                }
            } finally {
                runCatching { audioRecord.stop() }
                runCatching { audioRecord.release() }
                // Finalize any audio recorded before cancellation/stop
                val endMs = System.currentTimeMillis()
                val place = app.locationManager.currentPlace.value ?: currentSegmentPlace
                val wroteAudio = writer?.close() == true
                writer = null
                if (wroteAudio && segFile.exists() && segFile.length() >= 256L) {
                    val speechRatio = if (totalTicks > 0) {
                        (speechTicks.toFloat() / totalTicks.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val peaksCsv = AudioCryptoUtil.encodeWaveformPeaks(peaks, 48)
                    val sourceType = if (currentSettings.mode == RecordingMode.ALL_DAY) {
                        SourceType.ALL_DAY
                    } else {
                        SourceType.ROLLING_BUFFER
                    }
                    runCatching {
                        app.repository.saveRecordedSegment(
                            file = segFile,
                            sourceType = sourceType,
                            startTimeMs = segStartMs,
                            endTimeMs = endMs,
                            vadSpeechRatio = speechRatio,
                            vadSpeechDurationMs = speechTicks * 100L,
                            peakDb = peakDb,
                            waveformPeaksCsv = peaksCsv,
                            place = place,
                            sampleRateHz = SAMPLE_RATE,
                            bitrateBps = BITRATE
                        )
                        app.repository.pruneExpiredSegments(currentSettings)
                    }
                } else {
                    runCatching { if (segFile.exists()) segFile.delete() }
                }
            }
        }
        return true
    }

    private fun beginMediaRecorderSegment(): Boolean {
        val app = application as ShengXiaApp
        val now = System.currentTimeMillis()
        val file = app.repository.createNewSegmentFile(
            startTimeMs = now,
            isAllDay = currentSettings.mode == RecordingMode.ALL_DAY
        )
        segmentPeaks.clear()
        segmentSpeechTicks = 0
        segmentTotalTicks = 0
        segmentPeakDb = -60f

        return try {
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(SAMPLE_RATE)
            mr.setAudioEncodingBitRate(BITRATE)
            mr.setAudioChannels(1)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()

            mediaRecorder = mr
            currentSegmentFile = file
            currentSegmentStartMs = now
            true
        } catch (e: Exception) {
            releaseRecorderSilently()
            file.delete()
            RecorderStateHolder.update {
                it.copy(
                    status = RecorderStatus.IDLE,
                    errorMessage = "Could not start microphone: ${e.localizedMessage ?: "busy"}"
                )
            }
            false
        }
    }

    private suspend fun finalizeMediaRecorderSegment(): Long? {
        val file = currentSegmentFile ?: return null
        val startMs = currentSegmentStartMs
        val endMs = System.currentTimeMillis()
        val app = application as ShengXiaApp
        val place = app.locationManager.currentPlace.value ?: currentSegmentPlace

        releaseRecorderSilently()
        currentSegmentFile = null

        val speechRatio = if (segmentTotalTicks > 0) {
            (segmentSpeechTicks.toFloat() / segmentTotalTicks.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val speechDurationMs = segmentSpeechTicks * 100L
        val peaksCsv = AudioCryptoUtil.encodeWaveformPeaks(segmentPeaks, 48)
        val sourceType = if (currentSettings.mode == RecordingMode.ALL_DAY) {
            SourceType.ALL_DAY
        } else {
            SourceType.ROLLING_BUFFER
        }

        val saved = app.repository.saveRecordedSegment(
            file = file,
            sourceType = sourceType,
            startTimeMs = startMs,
            endTimeMs = endMs,
            vadSpeechRatio = speechRatio,
            vadSpeechDurationMs = speechDurationMs,
            peakDb = segmentPeakDb,
            waveformPeaksCsv = peaksCsv,
            place = place,
            sampleRateHz = SAMPLE_RATE,
            bitrateBps = BITRATE
        )
        app.repository.pruneExpiredSegments(currentSettings)
        return saved?.id
    }

    private suspend fun pinCurrentAndContinue() {
        val app = application as ShengXiaApp
        val wasRecording = RecorderStateHolder.state.value.status == RecorderStatus.RECORDING
        if (wasRecording && usingVadZeroWriteEngine) {
            pinRequestedInVadLoop.set(true)
            return
        }

        if (wasRecording && currentSegmentFile != null) {
            meterJob?.cancel()
            val savedId = finalizeMediaRecorderSegment()
            val pinned = if (savedId != null) {
                app.repository.pinMoment(
                    segmentId = savedId,
                    tag = "Pinned Moment",
                    note = "Pinned live during Daytrace capture"
                )
            } else {
                app.repository.pinLatestSegment(tag = "Pinned Moment")
            }
            if (pinned != null) {
                RecorderStateHolder.update {
                    it.copy(
                        segmentsCompletedInSession = it.segmentsCompletedInSession + 1,
                        lastSealedHash = pinned.sha256Hash,
                        lastStatusBanner = "Moment pinned safely to your Life Stream"
                    )
                }
            }
            currentSegmentPlace = app.locationManager.currentPlace.value ?: app.locationManager.fetchCurrentPlace()
            if (beginMediaRecorderSegment()) {
                startMediaRecorderMeteringLoop()
            }
        } else {
            val pinned = app.repository.pinLatestSegment(tag = "Pinned Moment")
            if (pinned != null) {
                RecorderStateHolder.update {
                    it.copy(
                        lastSealedHash = pinned.sha256Hash,
                        lastStatusBanner = "Latest voice slice pinned safely"
                    )
                }
            }
        }
    }

    private fun handleInterruption(reason: String, detail: String) {
        serviceScope.launch {
            isInterrupted = true
            gapStartMs = System.currentTimeMillis()
            gapReason = reason
            if (usingVadZeroWriteEngine) {
                vadCaptureJob?.cancelAndJoin()
                vadCaptureJob = null
            } else {
                meterJob?.cancel()
                finalizeMediaRecorderSegment()
            }
            RecorderStateHolder.update {
                it.copy(
                    status = RecorderStatus.INTERRUPTED_WAITING_RESUME,
                    currentDb = -60f,
                    isVoiceActive = false,
                    isEncodingSpeech = false,
                    interruptionCount = it.interruptionCount + 1,
                    lastStatusBanner = detail
                )
            }
            updateNotification(isInterrupted = true)
        }
    }

    private fun handleAutoResume() {
        serviceScope.launch {
            if (!isInterrupted) return@launch
            delay(800L)
            val now = System.currentTimeMillis()
            val app = application as ShengXiaApp
            app.repository.recordGap(
                startTimeMs = gapStartMs,
                endTimeMs = now,
                reason = gapReason,
                detail = "Paused during call/audio focus loss and auto-resumed"
            )
            isInterrupted = false
            currentSegmentPlace = app.locationManager.currentPlace.value ?: app.locationManager.fetchCurrentPlace()
            if (startCaptureEngine()) {
                RecorderStateHolder.update {
                    it.copy(
                        status = RecorderStatus.RECORDING,
                        vadPowerSaverActive = usingVadZeroWriteEngine,
                        lastStatusBanner = "Call ended — auto-resumed capture and logged gap"
                    )
                }
                updateNotification(isInterrupted = false)
            }
        }
    }

    private fun startMediaRecorderMeteringLoop() {
        meterJob?.cancel()
        meterJob = serviceScope.launch {
            val app = application as ShengXiaApp
            while (isActive && RecorderStateHolder.state.value.status == RecorderStatus.RECORDING) {
                val amp = try {
                    mediaRecorder?.maxAmplitude ?: 0
                } catch (_: Exception) {
                    0
                }
                val db = AudioCryptoUtil.amplitudeToDb(amp)
                val normalized = AudioCryptoUtil.dbToNormalized(db)
                val isVoice = db >= currentSettings.vadThresholdDb.toFloat()

                segmentTotalTicks++
                if (isVoice) segmentSpeechTicks++
                if (db > segmentPeakDb) segmentPeakDb = db
                segmentPeaks.add(normalized)

                val now = System.currentTimeMillis()
                val segElapsed = max(0L, now - currentSegmentStartMs)
                val totalElapsed = max(0L, now - sessionStartMs)
                val targetMs = currentSettings.segmentDurationMinutes * 60_000L

                RecorderStateHolder.update { prev ->
                    val nextWave = prev.liveWaveform.drop(1) + normalized.coerceAtLeast(0.06f)
                    prev.copy(
                        sessionElapsedMs = totalElapsed,
                        currentSegmentElapsedMs = segElapsed,
                        segmentDurationTargetMs = targetMs,
                        currentDb = db,
                        isVoiceActive = isVoice,
                        isEncodingSpeech = true,
                        vadPowerSaverActive = false,
                        activeSpeechMsInSegment = segmentSpeechTicks * 100L,
                        liveWaveform = nextWave,
                        isGpsTrailActive = app.locationManager.isTracking.value
                    )
                }

                if (segElapsed >= targetMs) {
                    finalizeMediaRecorderSegment()
                    currentSegmentPlace = app.locationManager.currentPlace.value ?: app.locationManager.fetchCurrentPlace()
                    RecorderStateHolder.update {
                        it.copy(
                            segmentsCompletedInSession = it.segmentsCompletedInSession + 1,
                            currentSegmentElapsedMs = 0L,
                            activeSpeechMsInSegment = 0L,
                            lastStatusBanner = "Slice saved locally — continuing context capture"
                        )
                    }
                    if (!beginMediaRecorderSegment()) {
                        break
                    }
                }
                delay(100L)
            }
        }
    }

    private suspend fun stopSessionAndSelf() {
        val app = application as ShengXiaApp
        meterJob?.cancel()
        if (usingVadZeroWriteEngine) {
            vadCaptureJob?.cancelAndJoin()
            vadCaptureJob = null
        }
        if (isInterrupted && gapStartMs > 0L) {
            app.repository.recordGap(
                startTimeMs = gapStartMs,
                endTimeMs = System.currentTimeMillis(),
                reason = gapReason,
                detail = "Stopped manually while paused for a call"
            )
            isInterrupted = false
        }
        if (!usingVadZeroWriteEngine) {
            finalizeMediaRecorderSegment()
        }
        app.locationManager.stopTrailTracking()
        abandonAudioFocus()
        releaseWakeLock()
        RecorderStateHolder.update {
            it.copy(
                status = RecorderStatus.IDLE,
                currentDb = -60f,
                isVoiceActive = false,
                isEncodingSpeech = false,
                isGpsTrailActive = false,
                currentSegmentElapsedMs = 0L,
                liveWaveform = List(44) { 0.08f },
                lastStatusBanner = "Capture stopped — all audio slices & GPS trails saved on device"
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseRecorderSilently() {
        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaRecorder?.reset()
            mediaRecorder?.release()
        } catch (_: Exception) {
        }
        mediaRecorder = null
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            audioFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusListener)
        }
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Daytrace::CaptureWakeLock").apply {
            setReferenceCounted(false)
            acquire(12 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_recorder_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_recorder_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(isInterrupted: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(isInterrupted))
    }

    private fun buildNotification(isInterrupted: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pinIntent = Intent(this, RecorderForegroundService::class.java).apply {
            action = ACTION_PIN_NOW
        }
        val pinPending = PendingIntent.getService(
            this, 1, pinIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, RecorderForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 2, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isInterrupted) {
            getString(R.string.notif_interrupted_title)
        } else {
            getString(R.string.notif_recording_title)
        }
        val text = if (isInterrupted) {
            getString(R.string.notif_interrupted_desc)
        } else if (currentSettings.mode == RecordingMode.ROLLING_BUFFER) {
            getString(R.string.notif_recording_rolling, currentSettings.rollingWindowMinutes)
        } else {
            getString(R.string.notif_recording_allday)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentPending)
            .addAction(0, getString(R.string.notif_action_pin), pinPending)
            .addAction(0, getString(R.string.notif_action_stop), stopPending)
            .build()
    }
}
