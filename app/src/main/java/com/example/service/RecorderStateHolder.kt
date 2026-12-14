package com.example.service

import com.example.data.RecordingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class RecorderStatus {
    IDLE,
    RECORDING,
    INTERRUPTED_WAITING_RESUME
}

data class LiveRecorderState(
    val status: RecorderStatus = RecorderStatus.IDLE,
    val mode: RecordingMode = RecordingMode.ROLLING_BUFFER,
    val sessionStartMs: Long = 0L,
    val sessionElapsedMs: Long = 0L,
    val currentSegmentElapsedMs: Long = 0L,
    val segmentDurationTargetMs: Long = 5 * 60_000L,
    val currentDb: Float = -60f,
    val isVoiceActive: Boolean = false,
    val activeSpeechMsInSegment: Long = 0L,
    val liveWaveform: List<Float> = List(44) { 0.08f },
    val segmentsCompletedInSession: Int = 0,
    val interruptionCount: Int = 0,
    val lastStatusBanner: String = "",
    val lastSealedHash: String? = null,
    val errorMessage: String? = null,
    // Battery-First Two-Stage VAD & Fused GPS telemetry
    val vadPowerSaverActive: Boolean = true,
    val isEncodingSpeech: Boolean = false,
    val silenceSkippedMs: Long = 0L,
    val totalSpeechWrittenMs: Long = 0L,
    val estimatedPowerSavedPct: Int = 0,
    val isGpsTrailActive: Boolean = false
)

object RecorderStateHolder {
    private val _state = MutableStateFlow(LiveRecorderState())
    val state: StateFlow<LiveRecorderState> = _state.asStateFlow()

    fun update(transform: (LiveRecorderState) -> LiveRecorderState) {
        _state.update(transform)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun clearLastSealedHash() {
        _state.update { it.copy(lastSealedHash = null) }
    }
}
