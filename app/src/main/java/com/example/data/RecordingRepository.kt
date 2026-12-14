package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.audio.AudioCryptoUtil
import com.example.audio.SegmentAcousticAnalyzer
import com.example.context.PlaceSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StorageStats(
    val totalBytes: Long,
    val bufferBytes: Long,
    val pinnedBytes: Long,
    val callImportBytes: Long,
    val totalSegments: Int,
    val pinnedCount: Int,
    val callCount: Int
)

class RecordingRepository(
    private val context: Context,
    private val dao: RecordingDao
) {
    val allSegments: Flow<List<AudioSegmentEntity>> = dao.observeAllSegments()
    val pinnedMoments: Flow<List<AudioSegmentEntity>> = dao.observeSealedEvidence()
    val allGaps: Flow<List<TimelineGapEntity>> = dao.observeAllGaps()
    val allLifeEvents: Flow<List<LifeEventEntity>> = dao.observeAllLifeEvents()
    val allBriefings: Flow<List<AiBriefingEntity>> = dao.observeAllBriefings()
    val allLocationTrails: Flow<List<LocationTrailEntity>> = dao.observeAllLocationTrails()
    val allSpeakerProfiles: Flow<List<SpeakerProfileEntity>> = dao.observeAllSpeakerProfiles()

    val recordingsDir: File
        get() = File(context.filesDir, "recordings").apply { mkdirs() }

    val pinnedDir: File
        get() = File(context.filesDir, "evidence").apply { mkdirs() }

    val callsDir: File
        get() = File(context.filesDir, "calls").apply { mkdirs() }

    val exportsDir: File
        get() = File(context.cacheDir, "exports").apply { mkdirs() }

    fun createNewSegmentFile(startTimeMs: Long, isAllDay: Boolean): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(startTimeMs))
        val prefix = if (isAllDay) "DT_DAY" else "DT_BUF"
        return File(recordingsDir, "${prefix}_$stamp.m4a")
    }

    suspend fun saveRecordedSegment(
        file: File,
        sourceType: String,
        startTimeMs: Long,
        endTimeMs: Long,
        vadSpeechRatio: Float,
        vadSpeechDurationMs: Long,
        peakDb: Float,
        waveformPeaksCsv: String,
        place: PlaceSnapshot? = null,
        sampleRateHz: Int = 16000,
        bitrateBps: Int = 24000
    ): AudioSegmentEntity? = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 256L) {
            file.delete()
            return@withContext null
        }
        val measuredDuration = AudioCryptoUtil.readAudioDurationMs(file.absolutePath)
        val durationMs = if (measuredDuration > 0L) measuredDuration else (endTimeMs - startTimeMs).coerceAtLeast(1000L)
        val hash = AudioCryptoUtil.computeSha256(file)
        val labelPrefix = if (sourceType == SourceType.ALL_DAY) "Voice Memory" else "Highlight Buffer"
        val placeSuffix = place?.placeName?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
        val displayName = "$labelPrefix ${AudioCryptoUtil.formatTimeOfDay(startTimeMs)}$placeSuffix"
        val entity = AudioSegmentEntity(
            filePath = file.absolutePath,
            displayName = displayName,
            sourceType = sourceType,
            startTimeMs = startTimeMs,
            endTimeMs = endTimeMs,
            durationMs = durationMs,
            fileSizeBytes = file.length(),
            sha256Hash = hash,
            isSealed = false,
            evidenceTag = "Conversation",
            transcriptStatus = if (waveformPeaksCsv.isNotBlank()) TranscriptStatus.ANALYZED else TranscriptStatus.PENDING,
            vadSpeechRatio = vadSpeechRatio,
            vadSpeechDurationMs = vadSpeechDurationMs,
            peakDb = peakDb,
            waveformPeaks = waveformPeaksCsv,
            sampleRateHz = sampleRateHz,
            bitrateBps = bitrateBps,
            latitude = place?.latitude,
            longitude = place?.longitude,
            placeName = place?.placeName.orEmpty()
        )
        val id = dao.insertSegment(entity)
        entity.copy(id = id)
    }

    suspend fun pinMoment(
        segmentId: Long,
        tag: String = "Pinned Moment",
        note: String = ""
    ): AudioSegmentEntity? = withContext(Dispatchers.IO) {
        val existing = dao.getSegmentById(segmentId) ?: return@withContext null
        val srcFile = File(existing.filePath)
        if (!srcFile.exists()) return@withContext null

        val pinnedAt = System.currentTimeMillis()
        val destFile = if (existing.isSealed && srcFile.parentFile == pinnedDir) {
            srcFile
        } else {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(pinnedAt))
            val ext = srcFile.extension.ifBlank { "m4a" }
            val target = File(pinnedDir, "PIN_${stamp}_${segmentId}.$ext")
            srcFile.copyTo(target, overwrite = true)
            target
        }

        val sha256 = AudioCryptoUtil.computeSha256(destFile)
        val updated = existing.copy(
            filePath = destFile.absolutePath,
            fileSizeBytes = destFile.length(),
            sha256Hash = sha256,
            isSealed = true,
            sealedAtMs = existing.sealedAtMs ?: pinnedAt,
            evidenceTag = tag.ifBlank { existing.evidenceTag },
            note = note.ifBlank { existing.note }
        )
        dao.updateSegment(updated)
        updated
    }

    suspend fun pinLatestSegment(
        tag: String = "Pinned Moment",
        note: String = ""
    ): AudioSegmentEntity? = withContext(Dispatchers.IO) {
        val latest = dao.getLatestSegment() ?: return@withContext null
        pinMoment(latest.id, tag, note)
    }

    suspend fun updateSegmentAiAnalysis(
        segmentId: Long,
        title: String,
        transcript: String,
        peopleMentioned: String,
        summary: String,
        actionItems: String,
        customerInsights: String = "",
        followUpPlan: String = "",
        utterances: List<DiarizedUtterance> = emptyList()
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getSegmentById(segmentId) ?: return@withContext
        val mergedPeople = when {
            existing.peopleMet.isBlank() -> peopleMentioned
            peopleMentioned.isBlank() -> existing.peopleMet
            existing.peopleMet.contains(peopleMentioned, ignoreCase = true) -> existing.peopleMet
            else -> "${existing.peopleMet}, $peopleMentioned"
        }
        val encodedUtterances = if (utterances.isNotEmpty()) UtteranceCodec.encode(utterances) else existing.utterancesJson
        val speakerIds = utterances.map { it.speakerId }.distinct().joinToString(",")
        dao.updateSegment(
            existing.copy(
                displayName = title.ifBlank { existing.displayName },
                transcript = transcript.ifBlank { existing.transcript },
                peopleMet = mergedPeople,
                aiSummary = summary.ifBlank { existing.aiSummary },
                actionItems = actionItems.ifBlank { existing.actionItems },
                customerInsights = customerInsights.ifBlank { existing.customerInsights },
                followUpPlan = followUpPlan.ifBlank { existing.followUpPlan },
                utterancesJson = encodedUtterances,
                speakerIdsCsv = speakerIds.ifBlank { existing.speakerIdsCsv },
                transcriptStatus = TranscriptStatus.TRANSCRIBED
            )
        )
    }

    /**
     * Upserts a persistent Speaker Voiceprint ID profile (e.g., VP-001 杭州王总) with hobbies & follow-ups.
     */
    suspend fun upsertSpeakerProfile(
        displayName: String,
        roleTag: String = "",
        traitsAndHobbies: String = "",
        nextFollowUp: String = "",
        sampleSegmentId: Long? = null,
        acousticSignature: String = ""
    ): SpeakerProfileEntity = withContext(Dispatchers.IO) {
        val cleanName = displayName.trim().ifBlank { "Unnamed Speaker" }
        val existing = dao.findSpeakerByName(cleanName)
        val now = System.currentTimeMillis()
        if (existing != null) {
            val mergedTraits = mergeTextField(existing.traitsAndHobbies, traitsAndHobbies)
            val updated = existing.copy(
                roleTag = roleTag.ifBlank { existing.roleTag },
                traitsAndHobbies = mergedTraits,
                nextFollowUp = nextFollowUp.ifBlank { existing.nextFollowUp },
                acousticSignature = acousticSignature.ifBlank { existing.acousticSignature },
                sampleSegmentId = sampleSegmentId ?: existing.sampleSegmentId,
                encounterCount = existing.encounterCount + 1,
                lastSeenMs = now
            )
            dao.updateSpeakerProfile(updated)
            updated
        } else {
            val nextIdx = dao.countSpeakerProfiles() + 1
            val vpId = String.format(Locale.US, "VP-%03d", nextIdx)
            val sig = acousticSignature.ifBlank {
                "SIG-${(cleanName.hashCode().toLong() and 0xFFFFFL).toString(16).uppercase(Locale.US)}"
            }
            val entity = SpeakerProfileEntity(
                voiceprintId = vpId,
                displayName = cleanName,
                roleTag = roleTag,
                traitsAndHobbies = traitsAndHobbies,
                nextFollowUp = nextFollowUp,
                acousticSignature = sig,
                sampleSegmentId = sampleSegmentId,
                encounterCount = 1,
                lastSeenMs = now
            )
            val id = dao.insertSpeakerProfile(entity)
            entity.copy(id = id)
        }
    }

    suspend fun deleteSpeakerProfile(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteSpeakerProfileById(id)
    }

    suspend fun getAllSpeakerProfilesSnapshot(): List<SpeakerProfileEntity> = withContext(Dispatchers.IO) {
        dao.getAllSpeakerProfilesSnapshot()
    }

    /**
     * Binds an anonymous diarized label (e.g. SPEAKER_01) in a segment to a persistent
     * Speaker Voiceprint ID (e.g. VP-002 杭州王总), updating all utterances & segment metadata.
     */
    suspend fun bindSpeakerInSegment(
        segmentId: Long,
        rawSpeakerId: String,
        profile: SpeakerProfileEntity
    ): Boolean = withContext(Dispatchers.IO) {
        val seg = dao.getSegmentById(segmentId) ?: return@withContext false
        val utterances = UtteranceCodec.decode(seg.utterancesJson)
        val updatedUtterances = utterances.map { u ->
            if (u.speakerId == rawSpeakerId) {
                u.copy(speakerId = profile.voiceprintId, speakerName = profile.displayName)
            } else u
        }
        val updatedPeople = mergeTextField(seg.peopleMet, profile.displayName)
        val updatedSpeakerIds = updatedUtterances.map { it.speakerId }.distinct().joinToString(",")
        val rebuiltTranscript = if (updatedUtterances.isNotEmpty()) {
            updatedUtterances.joinToString("\n") { u ->
                "[${AudioCryptoUtil.formatDuration(u.startMs)}] ${u.speakerName}: ${u.text}"
            }
        } else seg.transcript

        dao.updateSegment(
            seg.copy(
                peopleMet = updatedPeople,
                utterancesJson = UtteranceCodec.encode(updatedUtterances),
                speakerIdsCsv = updatedSpeakerIds,
                transcript = rebuiltTranscript
            )
        )
        // Compute a compact acoustic reference from the segment's SHA-256 + waveform if missing
        val sig = if (profile.acousticSignature.startsWith("SIG-") || profile.acousticSignature.isBlank()) {
            "AF-${seg.sha256Hash.take(8).uppercase(Locale.US)}"
        } else profile.acousticSignature
        dao.updateSpeakerProfile(
            profile.copy(
                acousticSignature = sig,
                sampleSegmentId = segmentId,
                encounterCount = profile.encounterCount + 1,
                lastSeenMs = System.currentTimeMillis()
            )
        )
        true
    }

    /**
     * Ingests external WhisperX diarization JSON posted to POST /api/segments/{id}/whisperx.
     * Supports standard WhisperX output: {"segments": [{"start": 1.2, "end": 4.5, "speaker": "SPEAKER_01", "text": "..."}]}
     */
    suspend fun applyWhisperXDiarizationJson(segmentId: Long, rawJson: String): Boolean = withContext(Dispatchers.IO) {
        val seg = dao.getSegmentById(segmentId) ?: return@withContext false
        val root = runCatching { org.json.JSONObject(rawJson) }.getOrNull() ?: return@withContext false
        val arr = root.optJSONArray("segments") ?: root.optJSONArray("utterances") ?: return@withContext false

        val profilesByVp = dao.getAllSpeakerProfilesSnapshot().associateBy { it.voiceprintId }
        val utterances = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val startMs = if (item.has("startMs")) {
                    item.optLong("startMs", 0L)
                } else {
                    (item.optDouble("start", 0.0) * 1000.0).toLong()
                }
                val endMs = if (item.has("endMs")) {
                    item.optLong("endMs", startMs + 2000L)
                } else {
                    (item.optDouble("end", (startMs / 1000.0) + 2.0) * 1000.0).toLong()
                }
                val spkId = item.optString("speaker")
                    .ifBlank { item.optString("speakerId", "SPEAKER_00") }
                val matchedProfile = profilesByVp[spkId]
                val spkName = item.optString("speakerName")
                    .ifBlank { matchedProfile?.displayName ?: spkId }
                val text = item.optString("text").trim()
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
        if (utterances.isEmpty()) return@withContext false

        val fullTranscript = utterances.joinToString("\n") { u ->
            "[${AudioCryptoUtil.formatDuration(u.startMs)}] ${u.speakerName}: ${u.text}"
        }
        val summary = root.optString("summary").trim()
        val insights = root.optString("customerInsights").trim()
        val followUp = root.optString("followUpPlan").trim()
        val speakersCsv = utterances.map { it.speakerId }.distinct().joinToString(",")

        dao.updateSegment(
            seg.copy(
                transcript = fullTranscript,
                utterancesJson = UtteranceCodec.encode(utterances),
                speakerIdsCsv = speakersCsv,
                aiSummary = summary.ifBlank { seg.aiSummary },
                customerInsights = insights.ifBlank { seg.customerInsights },
                followUpPlan = followUp.ifBlank { seg.followUpPlan },
                transcriptStatus = TranscriptStatus.TRANSCRIBED
            )
        )
        true
    }

    /**
     * Attaches hands-free Voice-Pin CRM tags to a pinned segment without typing.
     */
    suspend fun applyVoicePinMetadata(
        segmentId: Long,
        speakerName: String,
        placeName: String,
        customerInsights: String,
        followUpPlan: String,
        note: String,
        voiceprintId: String
    ) = withContext(Dispatchers.IO) {
        val seg = dao.getSegmentById(segmentId) ?: return@withContext
        val mergedPeople = mergeTextField(seg.peopleMet, speakerName)
        val mergedInsights = mergeTextField(seg.customerInsights, customerInsights)
        val mergedNote = mergeTextField(seg.note, note)
        val mergedSpeakers = mergeTextField(seg.speakerIdsCsv, voiceprintId)
        dao.updateSegment(
            seg.copy(
                peopleMet = mergedPeople,
                placeName = placeName.ifBlank { seg.placeName },
                customerInsights = mergedInsights,
                followUpPlan = followUpPlan.ifBlank { seg.followUpPlan },
                note = mergedNote,
                speakerIdsCsv = mergedSpeakers,
                evidenceTag = if (followUpPlan.isNotBlank() || customerInsights.isNotBlank()) "Voice-Pin CRM" else seg.evidenceTag
            )
        )
    }

    private fun mergeTextField(existing: String, incoming: String): String {
        val clean = incoming.trim()
        if (clean.isBlank()) return existing
        if (existing.isBlank()) return clean
        if (existing.contains(clean, ignoreCase = true)) return existing
        return "$existing, $clean"
    }

    suspend fun updateSegmentDetails(
        segmentId: Long,
        displayName: String,
        tag: String,
        peopleMet: String,
        placeName: String,
        note: String,
        transcript: String
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getSegmentById(segmentId) ?: return@withContext
        val updated = existing.copy(
            displayName = displayName.ifBlank { existing.displayName },
            evidenceTag = tag.ifBlank { existing.evidenceTag },
            peopleMet = peopleMet,
            placeName = placeName,
            note = note,
            transcript = transcript,
            transcriptStatus = if (transcript.isNotBlank()) TranscriptStatus.TRANSCRIBED else existing.transcriptStatus
        )
        dao.updateSegment(updated)
    }

    suspend fun deleteSegment(segmentId: Long) = withContext(Dispatchers.IO) {
        val existing = dao.getSegmentById(segmentId) ?: return@withContext
        runCatching { File(existing.filePath).delete() }
        dao.deleteSegmentById(segmentId)
    }

    suspend fun recordGap(startTimeMs: Long, endTimeMs: Long, reason: String, detail: String) =
        withContext(Dispatchers.IO) {
            if (endTimeMs <= startTimeMs) return@withContext
            dao.insertGap(
                TimelineGapEntity(
                    startTimeMs = startTimeMs,
                    endTimeMs = endTimeMs,
                    reason = reason,
                    detail = detail
                )
            )
        }

    suspend fun logLifeEvent(
        eventType: String,
        title: String,
        detail: String = "",
        peopleMet: String = "",
        place: PlaceSnapshot? = null,
        customPlaceName: String = "",
        energyLevel: Int? = null,
        stepsSnapshot: Int? = null
    ): Long = withContext(Dispatchers.IO) {
        dao.insertLifeEvent(
            LifeEventEntity(
                timestampMs = System.currentTimeMillis(),
                eventType = eventType,
                title = title,
                detail = detail,
                peopleMet = peopleMet,
                placeName = customPlaceName.ifBlank { place?.placeName.orEmpty() },
                latitude = place?.latitude,
                longitude = place?.longitude,
                energyLevel = energyLevel,
                stepsSnapshot = stepsSnapshot
            )
        )
    }

    suspend fun deleteLifeEvent(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteLifeEventById(id)
    }

    suspend fun logLocationTrail(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float = 0f,
        placeName: String = "",
        source: String = "FUSED_GPS"
    ): Long = withContext(Dispatchers.IO) {
        dao.insertLocationTrail(
            LocationTrailEntity(
                timestampMs = System.currentTimeMillis(),
                latitude = latitude,
                longitude = longitude,
                accuracyMeters = accuracyMeters,
                placeName = placeName,
                source = source
            )
        )
    }

    suspend fun deleteLocationTrail(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteLocationTrailById(id)
    }

    suspend fun getAllLocationTrailsSnapshot(): List<LocationTrailEntity> = withContext(Dispatchers.IO) {
        dao.getAllLocationTrailsSnapshot()
    }

    suspend fun saveAiBriefing(content: String, contextItemCount: Int): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val label = SimpleDateFormat("EEE, MMM d · HH:mm", Locale.US).format(Date(now))
        dao.insertBriefing(
            AiBriefingEntity(
                createdAtMs = now,
                dateLabel = label,
                content = content,
                contextItemCount = contextItemCount
            )
        )
    }

    /**
     * Builds a structured chronological snapshot of the user's multi-day context (7d or 30d)
     * including Speaker Voiceprint ID profiles, timestamped speaker transcripts, follow-ups,
     * GPS place trails, and sleep/steps rhythm to feed into the Gemini AI Secretary.
     */
    suspend fun buildDailyContextSnapshot(
        currentSteps: Int,
        lookbackDays: Int = 7
    ): Pair<String, Int> = withContext(Dispatchers.IO) {
        val sinceMs = System.currentTimeMillis() - lookbackDays.coerceIn(1, 30) * 24L * 3600_000L
        val segments = dao.getSegmentsSince(sinceMs).take(35)
        val events = dao.getLifeEventsSince(sinceMs).take(35)
        val trails = dao.getLocationTrailsSince(sinceMs).take(50)
        val speakers = dao.getAllSpeakerProfilesSnapshot().take(30)
        val totalItems = segments.size + events.size + trails.size

        val sb = StringBuilder()
        sb.appendLine("Current Local Time: ${AudioCryptoUtil.formatDateTimeLocal(System.currentTimeMillis())}")
        sb.appendLine("Context Lookback Window: Last $lookbackDays days")
        sb.appendLine("Live Hardware Steps Today (session): $currentSteps")
        sb.appendLine()

        if (speakers.isNotEmpty()) {
            sb.appendLine("=== SAVED SPEAKER VOICEPRINT DIRECTORY & CRM MEMORY ===")
            speakers.forEach { spk ->
                sb.append("[${spk.voiceprintId}] ${spk.displayName}")
                if (spk.roleTag.isNotBlank()) sb.append(" (${spk.roleTag})")
                sb.append(" | Encounters: ${spk.encounterCount}")
                if (spk.traitsAndHobbies.isNotBlank()) sb.append(" | Traits/Hobbies: ${spk.traitsAndHobbies}")
                if (spk.nextFollowUp.isNotBlank()) sb.append(" | Follow-up: ${spk.nextFollowUp}")
                sb.appendLine()
            }
            sb.appendLine()
        }

        if (trails.isNotEmpty()) {
            sb.appendLine("=== GPS PLACE TRAIL (FUSED LOCATION) ===")
            trails.reversed().forEach { pt ->
                val time = AudioCryptoUtil.formatDateTimeLocal(pt.timestampMs)
                val coords = String.format(Locale.US, "%.4f, %.4f", pt.latitude, pt.longitude)
                val label = pt.placeName.ifBlank { coords }
                sb.appendLine("[$time] $label ($coords, ±${pt.accuracyMeters.toInt()}m, ${pt.source})")
            }
            sb.appendLine()
        }

        if (events.isNotEmpty()) {
            sb.appendLine("=== DAILY RHYTHM, HEALTH & CHECK-INS ===")
            events.reversed().forEach { ev ->
                val time = AudioCryptoUtil.formatDateTimeLocal(ev.timestampMs)
                sb.append("[$time] (${ev.eventType}) ${ev.title}")
                if (ev.placeName.isNotBlank()) sb.append(" @ ${ev.placeName}")
                if (ev.peopleMet.isNotBlank()) sb.append(" | People: ${ev.peopleMet}")
                if (ev.energyLevel != null) sb.append(" | Energy: ${ev.energyLevel}/5")
                if (ev.stepsSnapshot != null && ev.stepsSnapshot > 0) sb.append(" | Steps: ${ev.stepsSnapshot}")
                if (ev.detail.isNotBlank()) sb.append(" — ${ev.detail}")
                sb.appendLine()
            }
            sb.appendLine()
        }

        if (segments.isNotEmpty()) {
            sb.appendLine("=== VOICE CONVERSATIONS & PHONE CALLS (TIMESTAMPED) ===")
            segments.reversed().forEach { seg ->
                val start = AudioCryptoUtil.formatDateTimeLocal(seg.startTimeMs)
                val dur = AudioCryptoUtil.formatDuration(seg.durationMs)
                val speechPct = (seg.vadSpeechRatio * 100f).toInt()
                sb.append("[$start | $dur | ${seg.sourceType}")
                if (seg.isSealed) sb.append(" | PINNED")
                sb.append("] ${seg.displayName}")
                if (seg.placeName.isNotBlank()) sb.append(" @ ${seg.placeName}")
                if (seg.peopleMet.isNotBlank()) sb.append(" | People: ${seg.peopleMet}")
                if (seg.speakerIdsCsv.isNotBlank()) sb.append(" | Voiceprints: ${seg.speakerIdsCsv}")
                sb.appendLine(" (Voice activity: $speechPct%)")
                if (seg.aiSummary.isNotBlank()) sb.appendLine("  Summary: ${seg.aiSummary}")
                if (seg.customerInsights.isNotBlank()) sb.appendLine("  Customer Traits/Hobbies: ${seg.customerInsights}")
                if (seg.followUpPlan.isNotBlank()) sb.appendLine("  Follow-up Plan: ${seg.followUpPlan}")
                if (seg.actionItems.isNotBlank()) sb.appendLine("  Action Items:\n${seg.actionItems}")
                if (seg.note.isNotBlank()) sb.appendLine("  Note: ${seg.note}")
                val utterances = UtteranceCodec.decode(seg.utterancesJson)
                if (utterances.isNotEmpty()) {
                    sb.appendLine("  Speaker-Timestamped Lines:")
                    utterances.take(20).forEach { u ->
                        val clock = AudioCryptoUtil.formatTimeOfDay(seg.startTimeMs + u.startMs)
                        sb.appendLine("    [$clock | ${u.speakerId} ${u.speakerName}] ${u.text}")
                    }
                } else if (seg.transcript.isNotBlank()) {
                    sb.appendLine("  Transcript: ${seg.transcript.take(1200)}")
                }
            }
        }

        if (totalItems == 0) {
            sb.appendLine("No voice moments or daily rhythm check-ins logged yet in the last $lookbackDays days.")
        }
        sb.toString() to totalItems
    }

    suspend fun pruneExpiredSegments(settings: RecorderSettings): Int = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        var deletedCount = 0

        val rollingCutoff = now - settings.rollingWindowMinutes * 60_000L
        val expiredRolling = dao.getExpiredUnsealedSegments(SourceType.ROLLING_BUFFER, rollingCutoff)
        for (seg in expiredRolling) {
            runCatching { File(seg.filePath).delete() }
            dao.deleteSegmentById(seg.id)
            deletedCount++
        }

        val allDayCutoff = now - settings.allDayRetentionDays * 24L * 3600_000L
        val expiredAllDay = dao.getExpiredUnsealedSegments(SourceType.ALL_DAY, allDayCutoff)
        for (seg in expiredAllDay) {
            runCatching { File(seg.filePath).delete() }
            dao.deleteSegmentById(seg.id)
            deletedCount++
        }
        deletedCount
    }

    suspend fun purgeUnpinnedBuffer(): Int = withContext(Dispatchers.IO) {
        val purgeable = dao.getAllPurgeableBufferSegments()
        for (seg in purgeable) {
            runCatching { File(seg.filePath).delete() }
            dao.deleteSegmentById(seg.id)
        }
        purgeable.size
    }

    /**
     * Compliant zero-permission Storage Access Framework import of Samsung/Android call recordings.
     */
    suspend fun importCallAudioUri(uri: Uri, vadThresholdDb: Int = -36): AudioSegmentEntity? =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            var originalName = "PhoneCall_${System.currentTimeMillis()}.m4a"
            var lastModified = System.currentTimeMillis()

            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) {
                        originalName = cursor.getString(nameIndex) ?: originalName
                    }
                    val modIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    if (modIndex >= 0 && !cursor.isNull(modIndex)) {
                        val lm = cursor.getLong(modIndex)
                        if (lm > 0L) lastModified = lm
                    }
                }
            }

            val ext = originalName.substringAfterLast('.', "m4a").lowercase(Locale.US)
            val safeName = "CALL_${System.currentTimeMillis()}_${originalName.hashCode()}.$ext"
            val destFile = File(callsDir, safeName)

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            if (!destFile.exists() || destFile.length() == 0L) {
                destFile.delete()
                return@withContext null
            }

            val hash = AudioCryptoUtil.computeSha256(destFile)
            val duplicate = dao.getSegmentByHash(hash)
            if (duplicate != null) {
                destFile.delete()
                return@withContext duplicate
            }

            val analysis = SegmentAcousticAnalyzer.analyzeAudioFile(destFile, vadThresholdDb)
            val durationMs = analysis.durationMs.coerceAtLeast(1000L)
            val startTimeMs = (lastModified - durationMs).coerceAtLeast(0L)

            val entity = AudioSegmentEntity(
                filePath = destFile.absolutePath,
                displayName = "Call · ${originalName.substringBeforeLast('.')}",
                sourceType = SourceType.CALL_IMPORT,
                startTimeMs = startTimeMs,
                endTimeMs = lastModified,
                durationMs = durationMs,
                fileSizeBytes = destFile.length(),
                sha256Hash = hash,
                isSealed = false,
                evidenceTag = "Phone Call",
                note = "Imported via Android SAF ($originalName)",
                transcriptStatus = TranscriptStatus.ANALYZED,
                vadSpeechRatio = analysis.vadSpeechRatio,
                vadSpeechDurationMs = analysis.vadSpeechDurationMs,
                peakDb = analysis.peakDb,
                waveformPeaks = analysis.waveformPeaksCsv
            )
            val id = dao.insertSegment(entity)
            entity.copy(id = id)
        }

    suspend fun scanLinkedCallFolder(treeUriString: String, vadThresholdDb: Int = -36): Int =
        withContext(Dispatchers.IO) {
            if (treeUriString.isBlank()) return@withContext 0
            val treeUri = Uri.parse(treeUriString)
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            val audioExtensions = setOf("m4a", "mp3", "wav", "amr", "ogg", "opus", "aac", "3gp", "flac")
            var importedCount = 0

            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val childDocId = cursor.getString(0) ?: continue
                    val displayName = cursor.getString(1) ?: ""
                    val mimeType = cursor.getString(2) ?: ""
                    val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                    if (mimeType.startsWith("audio/") || ext in audioExtensions) {
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId)
                        val beforeCount = dao.getAllSegmentsSnapshot().size
                        importCallAudioUri(childUri, vadThresholdDb)
                        val afterCount = dao.getAllSegmentsSnapshot().size
                        if (afterCount > beforeCount) {
                            importedCount++
                        }
                    }
                }
            }
            importedCount
        }

    suspend fun runBatchAcousticAnalysis(vadThresholdDb: Int): Int = withContext(Dispatchers.IO) {
        val pending = dao.getPendingAnalysisSegments()
        var analyzed = 0
        for (segment in pending) {
            val file = File(segment.filePath)
            if (!file.exists()) continue
            val result = SegmentAcousticAnalyzer.analyzeAudioFile(file, vadThresholdDb)
            val updated = segment.copy(
                vadSpeechRatio = result.vadSpeechRatio,
                vadSpeechDurationMs = result.vadSpeechDurationMs,
                peakDb = result.peakDb,
                waveformPeaks = result.waveformPeaksCsv.ifBlank { segment.waveformPeaks },
                transcriptStatus = if (segment.transcript.isNotBlank()) {
                    TranscriptStatus.TRANSCRIBED
                } else {
                    TranscriptStatus.ANALYZED
                }
            )
            dao.updateSegment(updated)
            analyzed++
        }
        analyzed
    }

    suspend fun getAllSegmentsSnapshot(): List<AudioSegmentEntity> = withContext(Dispatchers.IO) {
        dao.getAllSegmentsSnapshot()
    }

    suspend fun getAllLifeEventsSnapshot(): List<LifeEventEntity> = withContext(Dispatchers.IO) {
        dao.getAllLifeEventsSnapshot()
    }

    suspend fun getSegmentById(id: Long): AudioSegmentEntity? = withContext(Dispatchers.IO) {
        dao.getSegmentById(id)
    }

    fun buildMomentMarkdownExport(segment: AudioSegmentEntity): String {
        val vadPct = (segment.vadSpeechRatio * 100f).toInt()
        return buildString {
            appendLine("# Daytrace Memory: ${segment.displayName}")
            appendLine("- **Category**: ${segment.evidenceTag} (${segment.sourceType})")
            appendLine("- **Time**: ${AudioCryptoUtil.formatDateTimeLocal(segment.startTimeMs)} – ${AudioCryptoUtil.formatTimeOfDay(segment.endTimeMs)}")
            appendLine("- **Duration**: ${AudioCryptoUtil.formatDuration(segment.durationMs)} (Voice activity: $vadPct%)")
            if (segment.placeName.isNotBlank()) appendLine("- **Place**: ${segment.placeName}")
            if (segment.peopleMet.isNotBlank()) appendLine("- **People**: ${segment.peopleMet}")
            if (segment.aiSummary.isNotBlank()) {
                appendLine()
                appendLine("## AI Takeaway")
                appendLine(segment.aiSummary)
            }
            if (segment.actionItems.isNotBlank()) {
                appendLine()
                appendLine("## Action Items")
                appendLine(segment.actionItems)
            }
            if (segment.note.isNotBlank()) {
                appendLine()
                appendLine("## Personal Note")
                appendLine(segment.note)
            }
            if (segment.transcript.isNotBlank()) {
                appendLine()
                appendLine("## Transcript")
                appendLine(segment.transcript)
            }
        }
    }

    suspend fun createShareIntentForMoment(segment: AudioSegmentEntity): Intent? = withContext(Dispatchers.IO) {
        val audioFile = File(segment.filePath)
        if (!audioFile.exists()) return@withContext null

        val mdText = buildMomentMarkdownExport(segment)
        val mdFile = File(exportsDir, "daytrace_moment_${segment.id}.md")
        mdFile.writeText(mdText, Charsets.UTF_8)

        val authority = "${context.packageName}.fileprovider"
        val audioUri = FileProvider.getUriForFile(context, authority, audioFile)
        val mdUri = FileProvider.getUriForFile(context, authority, mdFile)

        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(audioUri, mdUri))
            putExtra(Intent.EXTRA_SUBJECT, "Daytrace Context: ${segment.displayName}")
            putExtra(Intent.EXTRA_TEXT, mdText)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun computeStorageStats(segments: List<AudioSegmentEntity>): StorageStats {
        var bufferBytes = 0L
        var pinnedBytes = 0L
        var callBytes = 0L
        var pinnedCount = 0
        var callCount = 0
        for (s in segments) {
            when {
                s.isSealed -> {
                    pinnedBytes += s.fileSizeBytes
                    pinnedCount++
                }
                s.sourceType == SourceType.CALL_IMPORT -> {
                    callBytes += s.fileSizeBytes
                    callCount++
                }
                else -> {
                    bufferBytes += s.fileSizeBytes
                }
            }
        }
        return StorageStats(
            totalBytes = bufferBytes + pinnedBytes + callBytes,
            bufferBytes = bufferBytes,
            pinnedBytes = pinnedBytes,
            callImportBytes = callBytes,
            totalSegments = segments.size,
            pinnedCount = pinnedCount,
            callCount = callCount
        )
    }
}
