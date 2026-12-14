package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

object SourceType {
    const val ROLLING_BUFFER = "ROLLING_BUFFER"
    const val ALL_DAY = "ALL_DAY"
    const val CALL_IMPORT = "CALL_IMPORT"
    const val HIGHLIGHT_PINNED = "HIGHLIGHT_PINNED"
}

object TranscriptStatus {
    const val PENDING = "PENDING"
    const val ANALYZED = "ANALYZED"
    const val TRANSCRIBED = "TRANSCRIBED"
}

@Entity(tableName = "audio_segments")
data class AudioSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filePath: String,
    val displayName: String,
    val sourceType: String = SourceType.ROLLING_BUFFER,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val sha256Hash: String,
    val isSealed: Boolean = false,
    val sealedAtMs: Long? = null,
    val evidenceTag: String = "Conversation",
    val note: String = "",
    val transcript: String = "",
    val transcriptStatus: String = TranscriptStatus.PENDING,
    val vadSpeechRatio: Float = 0f,
    val vadSpeechDurationMs: Long = 0L,
    val peakDb: Float = -60f,
    val waveformPeaks: String = "",
    val sampleRateHz: Int = 16000,
    val bitrateBps: Int = 24000,
    // Life-context enrichment fields
    val latitude: Double? = null,
    val longitude: Double? = null,
    val placeName: String = "",
    val peopleMet: String = "",
    val aiSummary: String = "",
    val actionItems: String = "",
    // Universal Speaker Diarization + Voice-Pin CRM fields (WhisperX & Gemini compatible)
    val utterancesJson: String = "",
    val customerInsights: String = "",
    val followUpPlan: String = "",
    val speakerIdsCsv: String = ""
)
