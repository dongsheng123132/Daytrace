package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

object LifeEventType {
    const val WAKE_UP = "WAKE_UP"
    const val SLEEP = "SLEEP"
    const val PLACE_CHECKIN = "PLACE_CHECKIN"
    const val MEETING_NOTE = "MEETING_NOTE"
    const val ENERGY_PULSE = "ENERGY_PULSE"
}

@Entity(tableName = "life_events")
data class LifeEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val eventType: String,
    val title: String,
    val detail: String = "",
    val peopleMet: String = "",
    val placeName: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val energyLevel: Int? = null, // 1..5
    val stepsSnapshot: Int? = null
)

@Entity(tableName = "ai_briefings")
data class AiBriefingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAtMs: Long,
    val dateLabel: String,
    val content: String,
    val contextItemCount: Int
)

@Entity(tableName = "location_trails")
data class LocationTrailEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float = 0f,
    val placeName: String = "",
    val source: String = "FUSED_GPS"
)

/**
 * Persistent Speaker Voiceprint ID & Relationship Memory card.
 * Compatible with WhisperX speaker diarization labels (SPEAKER_00, SPEAKER_01...)
 * and cloud multimodal diarization, storing traits/hobbies and follow-up schedules.
 */
@Entity(tableName = "speaker_profiles")
data class SpeakerProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val voiceprintId: String,        // e.g. "VP-001", "VP-002"
    val displayName: String,         // e.g. "杭州王总", "Me (我自己)"
    val roleTag: String = "",        // e.g. "VIP Client", "Sales Lead", "Colleague"
    val traitsAndHobbies: String = "", // e.g. "喜欢越野、露营，关注续航"
    val nextFollowUp: String = "",   // e.g. "下周三下午回访试驾"
    val acousticSignature: String = "", // Compact acoustic envelope/hash reference
    val sampleSegmentId: Long? = null,
    val encounterCount: Int = 1,
    val lastSeenMs: Long = System.currentTimeMillis()
)

/**
 * Timestamped speaker utterance compatible with both Gemini structured output
 * and external WhisperX diarization JSON.
 */
data class DiarizedUtterance(
    val startMs: Long,
    val endMs: Long,
    val speakerId: String,   // e.g. "SPEAKER_01" or "VP-002"
    val speakerName: String, // e.g. "杭州王总" or "Speaker 1"
    val text: String
)

object UtteranceCodec {
    fun encode(utterances: List<DiarizedUtterance>): String {
        if (utterances.isEmpty()) return ""
        val arr = JSONArray()
        utterances.forEach { u ->
            arr.put(
                JSONObject().apply {
                    put("startMs", u.startMs)
                    put("endMs", u.endMs)
                    put("speakerId", u.speakerId)
                    put("speakerName", u.speakerName)
                    put("text", u.text)
                }
            )
        }
        return arr.toString()
    }

    fun decode(json: String): List<DiarizedUtterance> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val startMs = if (obj.has("startMs")) {
                        obj.optLong("startMs", 0L)
                    } else {
                        (obj.optDouble("start", 0.0) * 1000.0).toLong()
                    }
                    val endMs = if (obj.has("endMs")) {
                        obj.optLong("endMs", startMs + 2000L)
                    } else {
                        (obj.optDouble("end", (startMs / 1000.0) + 2.0) * 1000.0).toLong()
                    }
                    val spkId = obj.optString("speakerId")
                        .ifBlank { obj.optString("speaker", "SPEAKER_00") }
                    val spkName = obj.optString("speakerName").ifBlank { spkId }
                    val text = obj.optString("text").trim()
                    if (text.isNotBlank()) {
                        add(
                            DiarizedUtterance(
                                startMs = startMs.coerceAtLeast(0L),
                                endMs = endMs.coerceAtLeast(startMs),
                                speakerId = spkId,
                                speakerName = spkName,
                                text = text
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}
