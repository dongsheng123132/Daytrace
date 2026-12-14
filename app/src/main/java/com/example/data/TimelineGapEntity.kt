package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

object GapReason {
    const val AUDIO_FOCUS_LOSS = "AUDIO_FOCUS_LOSS"
    const val MIC_SILENCED_CALL = "MIC_SILENCED_CALL"
    const val SYSTEM_RECOVERY = "SYSTEM_RECOVERY"
    const val USER_STOPPED = "USER_STOPPED"
}

@Entity(tableName = "timeline_gaps")
data class TimelineGapEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val reason: String,
    val detail: String
)
