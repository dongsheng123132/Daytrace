package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ShengXiaApp
import com.example.audio.OfflineDictationController
import com.example.audio.PlaybackState
import com.example.context.PlaceSnapshot
import com.example.data.AiBriefingEntity
import com.example.data.AppLanguage
import com.example.data.AudioSegmentEntity
import com.example.data.LifeEventEntity
import com.example.data.LifeEventType
import com.example.data.LocationTrailEntity
import com.example.data.RecorderSettings
import com.example.data.RecordingMode
import com.example.data.SourceType
import com.example.data.SpeakerProfileEntity
import com.example.data.StorageStats
import com.example.data.TimelineGapEntity
import com.example.data.TranscriptStatus
import com.example.server.LanServerState
import com.example.service.LiveRecorderState
import com.example.service.RecorderForegroundService
import com.example.service.RecorderStateHolder
import com.example.service.RecorderStatus
import com.example.util.OemKeepAliveGuide
import com.example.util.OemKeepAliveHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "DaytraceViewModel"

sealed interface TimelineEntry {
    val sortTimestampMs: Long

    data class Segment(val entity: AudioSegmentEntity) : TimelineEntry {
        override val sortTimestampMs: Long get() = entity.startTimeMs
    }

    data class Event(val entity: LifeEventEntity) : TimelineEntry {
        override val sortTimestampMs: Long get() = entity.timestampMs
    }

    data class TrailPoint(val entity: LocationTrailEntity) : TimelineEntry {
        override val sortTimestampMs: Long get() = entity.timestampMs
    }

    data class Gap(val entity: TimelineGapEntity) : TimelineEntry {
        override val sortTimestampMs: Long get() = entity.startTimeMs
    }
}

enum class TimelineFilter {
    ALL,
    VOICE,
    CALLS,
    GPS,
    LIFE,
    PINNED,
    GAPS
}

sealed interface AiBriefingUiState {
    data object Idle : AiBriefingUiState
    data object Loading : AiBriefingUiState
    data class Streaming(val text: String) : AiBriefingUiState
    data class Success(val text: String) : AiBriefingUiState
    data class Error(val message: String) : AiBriefingUiState
}

data class SecretaryChatMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)

data class DictationUiState(
    val isListening: Boolean = false,
    val partialText: String = "",
    val error: String? = null
)

private data class TimelineRawData(
    val segments: List<AudioSegmentEntity>,
    val events: List<LifeEventEntity>,
    val trails: List<LocationTrailEntity>,
    val gaps: List<TimelineGapEntity>
)

class ShengXiaViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ShengXiaApp
    private val repository = app.repository
    private val preferences = app.userPreferences
    private val audioPlayer = app.audioPlayer
    private val lanServer = app.lanSyncServer
    private val aiSecretary = app.aiSecretary
    private val stepCounter = app.stepCounter
    private val locationManager = app.locationManager
    private val dictationController = OfflineDictationController(application)

    val liveRecorder: StateFlow<LiveRecorderState> = RecorderStateHolder.state
    val playbackState: StateFlow<PlaybackState> = audioPlayer.playbackState
    val lanServerState: StateFlow<LanServerState> = lanServer.state
    val sessionSteps: StateFlow<Int> = stepCounter.sessionSteps
    val currentPlace: StateFlow<PlaceSnapshot?> = locationManager.currentPlace
    val isGpsTrailTracking: StateFlow<Boolean> = locationManager.isTracking

    val settings: StateFlow<RecorderSettings> = preferences.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = RecorderSettings()
    )

    val allSegments: StateFlow<List<AudioSegmentEntity>> = repository.allSegments.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allLifeEvents: StateFlow<List<LifeEventEntity>> = repository.allLifeEvents.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allLocationTrails: StateFlow<List<LocationTrailEntity>> = repository.allLocationTrails.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allGaps: StateFlow<List<TimelineGapEntity>> = repository.allGaps.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val pastBriefings: StateFlow<List<AiBriefingEntity>> = repository.allBriefings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allSpeakerProfiles: StateFlow<List<SpeakerProfileEntity>> = repository.allSpeakerProfiles.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _aiLookbackDays = MutableStateFlow(7)
    val aiLookbackDays: StateFlow<Int> = _aiLookbackDays.asStateFlow()

    private val _isProcessingVoicePin = MutableStateFlow(false)
    val isProcessingVoicePin: StateFlow<Boolean> = _isProcessingVoicePin.asStateFlow()

    val storageStats: StateFlow<StorageStats> = allSegments.combine(allGaps) { segments, _ ->
        repository.computeStorageStats(segments)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StorageStats(0, 0, 0, 0, 0, 0, 0)
    )

    val pendingAnalysisCount: StateFlow<Int> = allSegments.combine(settings) { segments, _ ->
        segments.count { it.transcriptStatus == TranscriptStatus.PENDING }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    private val _timelineFilter = MutableStateFlow(TimelineFilter.ALL)
    val timelineFilter: StateFlow<TimelineFilter> = _timelineFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val rawTimelineData = combine(
        allSegments,
        allLifeEvents,
        allLocationTrails,
        allGaps
    ) { segments, events, trails, gaps ->
        TimelineRawData(segments, events, trails, gaps)
    }

    val filteredTimeline: StateFlow<List<TimelineEntry>> = combine(
        rawTimelineData,
        _timelineFilter,
        _searchQuery
    ) { raw, filter, query ->
        val q = query.trim().lowercase()

        val matchingSegments = raw.segments.filter { seg ->
            val filterOk = when (filter) {
                TimelineFilter.ALL -> true
                TimelineFilter.VOICE -> seg.sourceType == SourceType.ROLLING_BUFFER || seg.sourceType == SourceType.ALL_DAY
                TimelineFilter.CALLS -> seg.sourceType == SourceType.CALL_IMPORT
                TimelineFilter.PINNED -> seg.isSealed
                TimelineFilter.GPS, TimelineFilter.LIFE, TimelineFilter.GAPS -> false
            }
            val queryOk = q.isEmpty() ||
                seg.displayName.lowercase().contains(q) ||
                seg.placeName.lowercase().contains(q) ||
                seg.peopleMet.lowercase().contains(q) ||
                seg.aiSummary.lowercase().contains(q) ||
                seg.actionItems.lowercase().contains(q) ||
                seg.note.lowercase().contains(q) ||
                seg.transcript.lowercase().contains(q)
            filterOk && queryOk
        }.map { TimelineEntry.Segment(it) }

        val matchingEvents = if (filter == TimelineFilter.ALL || filter == TimelineFilter.LIFE) {
            raw.events.filter { ev ->
                q.isEmpty() ||
                    ev.title.lowercase().contains(q) ||
                    ev.detail.lowercase().contains(q) ||
                    ev.placeName.lowercase().contains(q) ||
                    ev.peopleMet.lowercase().contains(q)
            }.map { TimelineEntry.Event(it) }
        } else emptyList()

        val matchingTrails = if (filter == TimelineFilter.ALL || filter == TimelineFilter.GPS) {
            raw.trails.filter { pt ->
                q.isEmpty() ||
                    pt.placeName.lowercase().contains(q) ||
                    pt.source.lowercase().contains(q)
            }.map { TimelineEntry.TrailPoint(it) }
        } else emptyList()

        val matchingGaps = if (filter == TimelineFilter.ALL || filter == TimelineFilter.GAPS) {
            raw.gaps.filter { gap ->
                q.isEmpty() || gap.detail.lowercase().contains(q)
            }.map { TimelineEntry.Gap(it) }
        } else emptyList()

        (matchingSegments + matchingEvents + matchingTrails + matchingGaps)
            .sortedByDescending { it.sortTimestampMs }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _selectedSegmentId = MutableStateFlow<Long?>(null)
    val selectedSegment: StateFlow<AudioSegmentEntity?> = combine(
        allSegments,
        _selectedSegmentId
    ) { segments, id ->
        if (id == null) null else segments.firstOrNull { it.id == id }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    private val _briefingState = MutableStateFlow<AiBriefingUiState>(AiBriefingUiState.Idle)
    val briefingState: StateFlow<AiBriefingUiState> = _briefingState.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<SecretaryChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<SecretaryChatMessage>> = _chatMessages.asStateFlow()

    private val _transcribingSegmentId = MutableStateFlow<Long?>(null)
    val transcribingSegmentId: StateFlow<Long?> = _transcribingSegmentId.asStateFlow()

    private val _isAnalyzingBatch = MutableStateFlow(false)
    val isAnalyzingBatch: StateFlow<Boolean> = _isAnalyzingBatch.asStateFlow()

    private val _isImportingCalls = MutableStateFlow(false)
    val isImportingCalls: StateFlow<Boolean> = _isImportingCalls.asStateFlow()

    private val _dictationState = MutableStateFlow(DictationUiState())
    val dictationState: StateFlow<DictationUiState> = _dictationState.asStateFlow()

    private val _oemRefreshTick = MutableStateFlow(0)
    val oemGuide: StateFlow<OemKeepAliveGuide> = combine(settings, _oemRefreshTick) { s, _ ->
        OemKeepAliveHelper.getOemGuide(app, isChinese = s.language.resolveIsChinese())
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = OemKeepAliveHelper.getOemGuide(application, isChinese = AppLanguage.SYSTEM.resolveIsChinese())
    )

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val _shareIntentEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 4)
    val shareIntentEvents: SharedFlow<Intent> = _shareIntentEvents.asSharedFlow()

    private fun isZh(): Boolean = settings.value.language.resolveIsChinese()

    fun refreshDeviceContext() {
        _oemRefreshTick.update { it + 1 }
        stepCounter.start()
        viewModelScope.launch {
            locationManager.fetchCurrentPlace()
        }
    }

    // Voice capture controls
    fun startOrStopRecording() {
        val status = liveRecorder.value.status
        if (status == RecorderStatus.IDLE) {
            audioPlayer.stop()
            RecorderForegroundService.startRecording(app)
        } else {
            RecorderForegroundService.stopRecording(app)
        }
    }

    fun pinMomentNow() {
        val status = liveRecorder.value.status
        if (status != RecorderStatus.IDLE) {
            RecorderForegroundService.pinNow(app)
            emitSnackbar(if (isZh()) "正在将当前语音片段标记保存至轨迹流…" else "Pinning current voice moment to your Life Stream…")
        } else {
            viewModelScope.launch {
                val pinned = repository.pinLatestSegment(tag = "Pinned Moment")
                if (pinned != null) {
                    emitSnackbar(
                        if (isZh()) "已永久标记「${pinned.displayName}」"
                        else "Pinned \"${pinned.displayName}\" permanently"
                    )
                } else {
                    emitSnackbar(
                        if (isZh()) "暂无语音片段，点击下方麦克风开始采集"
                        else "No voice slices yet — tap the mic to start capturing"
                    )
                }
            }
        }
    }

    fun pinSpecificSegment(segmentId: Long, tag: String = "Pinned Moment") {
        viewModelScope.launch {
            val pinned = repository.pinMoment(segmentId, tag = tag)
            if (pinned != null) {
                emitSnackbar(
                    if (isZh()) "已标记保存至轨迹流（免自动清理）"
                    else "Pinned to Life Stream (exempt from auto-cleanup)"
                )
            } else {
                emitSnackbar(if (isZh()) "标记保存失败" else "Could not pin audio file")
            }
        }
    }

    // Play Services Fused GPS Place Trail manual waypoint
    fun logCurrentGpsWaypoint() {
        viewModelScope.launch {
            if (!locationManager.hasLocationPermission()) {
                emitSnackbar(
                    if (isZh()) "请先授予位置权限以记录 GPS 地点轨迹"
                    else "Grant location permission first to log GPS place trails"
                )
                return@launch
            }
            val place = locationManager.fetchCurrentPlace()
            if (place != null) {
                repository.logLocationTrail(
                    latitude = place.latitude,
                    longitude = place.longitude,
                    accuracyMeters = 0f,
                    placeName = place.placeName,
                    source = "MANUAL_PIN"
                )
                emitSnackbar(
                    if (isZh()) "已记录 GPS 位置节点：${place.placeName}"
                    else "Pinned GPS waypoint: ${place.placeName}"
                )
            } else {
                emitSnackbar(
                    if (isZh()) "暂未获取到 GPS 定位信号，请稍后重试"
                    else "Could not acquire GPS fix yet — try again in a moment"
                )
            }
        }
    }

    fun deleteLocationTrail(id: Long) {
        viewModelScope.launch {
            repository.deleteLocationTrail(id)
            emitSnackbar(if (isZh()) "已移除该 GPS 轨迹点" else "Removed GPS waypoint")
        }
    }

    // Life Rhythm, GPS Place & Health logging
    fun logQuickRhythm(eventType: String, title: String, energyLevel: Int? = null) {
        viewModelScope.launch {
            val place = locationManager.fetchCurrentPlace()
            repository.logLifeEvent(
                eventType = eventType,
                title = title,
                place = place,
                energyLevel = energyLevel,
                stepsSnapshot = sessionSteps.value.takeIf { it > 0 }
            )
            if (place != null) {
                repository.logLocationTrail(
                    latitude = place.latitude,
                    longitude = place.longitude,
                    accuracyMeters = 0f,
                    placeName = place.placeName,
                    source = "CHECK_IN"
                )
            }
            val locSuffix = place?.placeName?.takeIf { it.isNotBlank() }?.let { " @ $it" } ?: ""
            emitSnackbar(if (isZh()) "已记录「$title」$locSuffix" else "Logged \"$title\"$locSuffix")
        }
    }

    fun logCustomCheckIn(
        title: String,
        peopleMet: String,
        placeName: String,
        energyLevel: Int,
        detail: String
    ) {
        viewModelScope.launch {
            val place = locationManager.fetchCurrentPlace()
            val fallbackTitle = if (isZh()) {
                if (peopleMet.isNotBlank()) "见了 $peopleMet" else "地点打卡"
            } else {
                if (peopleMet.isNotBlank()) "Met $peopleMet" else "Place Check-In"
            }
            repository.logLifeEvent(
                eventType = if (peopleMet.isNotBlank()) LifeEventType.MEETING_NOTE else LifeEventType.PLACE_CHECKIN,
                title = title.ifBlank { fallbackTitle },
                detail = detail,
                peopleMet = peopleMet,
                place = place,
                customPlaceName = placeName,
                energyLevel = energyLevel,
                stepsSnapshot = sessionSteps.value.takeIf { it > 0 }
            )
            if (place != null) {
                repository.logLocationTrail(
                    latitude = place.latitude,
                    longitude = place.longitude,
                    accuracyMeters = 0f,
                    placeName = placeName.ifBlank { place.placeName },
                    source = "CHECK_IN"
                )
            }
            emitSnackbar(if (isZh()) "已添加至人生轨迹流" else "Added context check-in to your Life Stream")
        }
    }

    fun deleteLifeEvent(id: Long) {
        viewModelScope.launch {
            repository.deleteLifeEvent(id)
            emitSnackbar(if (isZh()) "已删除该条打卡记录" else "Removed check-in from Life Stream")
        }
    }

    // Gemini AI Secretary: 1) Audio Transcription, Speaker Diarization & CRM Extraction
    fun transcribeSegmentWithAi(segmentId: Long) {
        if (_transcribingSegmentId.value != null) {
            emitSnackbar(
                if (isZh()) "AI 秘书正在转写另一段音频，请稍候…"
                else "AI Secretary is already transcribing another clip…"
            )
            return
        }
        viewModelScope.launch {
            val seg = repository.getSegmentById(segmentId) ?: return@launch
            _transcribingSegmentId.value = segmentId
            try {
                val result = aiSecretary.transcribeAndAnalyzeAudio(
                    audioFile = File(seg.filePath),
                    placeHint = seg.placeName,
                    peopleHint = seg.peopleMet,
                    knownSpeakers = allSpeakerProfiles.value
                )
                repository.updateSegmentAiAnalysis(
                    segmentId = segmentId,
                    title = result.title,
                    transcript = result.transcript,
                    peopleMentioned = result.peopleMentioned,
                    summary = result.summary,
                    actionItems = result.actionItems,
                    customerInsights = result.customerInsights,
                    followUpPlan = result.followUpPlan,
                    utterances = result.utterances
                )
                // If AI found a named contact with hobbies or follow-up, auto-save/enrich Voiceprint ID
                val firstPerson = result.peopleMentioned.split(",", "、", ";").firstOrNull()?.trim().orEmpty()
                if (firstPerson.isNotBlank() && (result.customerInsights.isNotBlank() || result.followUpPlan.isNotBlank())) {
                    repository.upsertSpeakerProfile(
                        displayName = firstPerson,
                        traitsAndHobbies = result.customerInsights,
                        nextFollowUp = result.followUpPlan,
                        sampleSegmentId = segmentId,
                        acousticSignature = "AF-${seg.sha256Hash.take(8).uppercase()}"
                    )
                }
                emitSnackbar(
                    if (isZh()) "已完成带时间戳说话人转写：「${result.title}」(${result.utterances.size} 段对话)"
                    else "Transcribed \"${result.title}\" with ${result.utterances.size} timestamped speaker turns"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI transcription failed", e)
                emitSnackbar(
                    if (isZh()) "AI 转写失败：${e.localizedMessage ?: "请检查网络后重试"}"
                    else "AI transcription failed: ${e.localizedMessage ?: "Please check network & try again"}"
                )
            } finally {
                _transcribingSegmentId.value = null
            }
        }
    }

    /**
     * Hands-free Voice-Pin: User speaks a quick instruction (no typing!) like
     * "这是我和杭州王总聊的，他喜欢越野露营，下周三下午回访",
     * pins the current/latest recording, extracts CRM traits & follow-up via AI,
     * and creates/updates the persistent Speaker Voiceprint ID card.
     */
    fun submitVoicePinMemo(spokenMemo: String) {
        val clean = spokenMemo.trim()
        if (clean.isBlank() || _isProcessingVoicePin.value) return

        viewModelScope.launch {
            _isProcessingVoicePin.value = true
            try {
                // Pin active or latest recording first
                if (liveRecorder.value.status != RecorderStatus.IDLE) {
                    RecorderForegroundService.pinNow(app)
                }
                val place = locationManager.currentPlace.value ?: locationManager.fetchCurrentPlace()
                val extracted = aiSecretary.extractVoicePinMemo(
                    spokenMemo = clean,
                    currentPlace = place?.placeName.orEmpty()
                )
                val speakerName = extracted.speakerName.ifBlank {
                    if (isZh()) "未命名客户" else "Tagged Contact"
                }
                val profile = repository.upsertSpeakerProfile(
                    displayName = speakerName,
                    roleTag = extracted.roleTag.ifBlank { if (isZh()) "客户 / 联系人" else "Contact" },
                    traitsAndHobbies = extracted.traitsAndHobbies,
                    nextFollowUp = extracted.followUpPlan
                )

                val pinned = repository.pinLatestSegment(tag = "Voice-Pin CRM", note = extracted.summaryNote)
                if (pinned != null) {
                    repository.applyVoicePinMetadata(
                        segmentId = pinned.id,
                        speakerName = profile.displayName,
                        placeName = extracted.placeName,
                        customerInsights = extracted.traitsAndHobbies,
                        followUpPlan = extracted.followUpPlan,
                        note = extracted.summaryNote,
                        voiceprintId = profile.voiceprintId
                    )
                } else {
                    // Even if no audio slice exists yet, save as a structured meeting check-in
                    repository.logLifeEvent(
                        eventType = LifeEventType.MEETING_NOTE,
                        title = "${profile.voiceprintId} · ${profile.displayName}",
                        detail = buildString {
                            append(extracted.summaryNote)
                            if (extracted.traitsAndHobbies.isNotBlank()) append(" | 偏好：${extracted.traitsAndHobbies}")
                            if (extracted.followUpPlan.isNotBlank()) append(" | 跟进：${extracted.followUpPlan}")
                        },
                        peopleMet = profile.displayName,
                        place = place,
                        customPlaceName = extracted.placeName,
                        stepsSnapshot = sessionSteps.value.takeIf { it > 0 }
                    )
                }

                emitSnackbar(
                    if (isZh()) "语音 Pin 完成！已关联声纹 ${profile.voiceprintId}（${profile.displayName}）并记下跟进计划"
                    else "Voice-Pin saved! Linked ${profile.voiceprintId} (${profile.displayName}) & follow-up plan"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice-Pin extraction failed", e)
                emitSnackbar(
                    if (isZh()) "语音 Pin 解析失败：${e.localizedMessage ?: "请重试"}"
                    else "Voice-Pin failed: ${e.localizedMessage ?: "Please retry"}"
                )
            } finally {
                _isProcessingVoicePin.value = false
            }
        }
    }

    fun upsertSpeakerProfile(
        displayName: String,
        roleTag: String,
        traitsAndHobbies: String,
        nextFollowUp: String
    ) {
        viewModelScope.launch {
            val saved = repository.upsertSpeakerProfile(
                displayName = displayName,
                roleTag = roleTag,
                traitsAndHobbies = traitsAndHobbies,
                nextFollowUp = nextFollowUp
            )
            emitSnackbar(
                if (isZh()) "已保存声纹档案 ${saved.voiceprintId} · ${saved.displayName}"
                else "Saved Voiceprint ${saved.voiceprintId} · ${saved.displayName}"
            )
        }
    }

    fun deleteSpeakerProfile(id: Long) {
        viewModelScope.launch {
            repository.deleteSpeakerProfile(id)
            emitSnackbar(if (isZh()) "已删除该声纹档案" else "Removed voiceprint profile")
        }
    }

    fun bindSpeakerToVoiceprint(
        segmentId: Long,
        rawSpeakerId: String,
        displayName: String,
        roleTag: String,
        traitsAndHobbies: String,
        nextFollowUp: String
    ) {
        viewModelScope.launch {
            val profile = repository.upsertSpeakerProfile(
                displayName = displayName,
                roleTag = roleTag,
                traitsAndHobbies = traitsAndHobbies,
                nextFollowUp = nextFollowUp,
                sampleSegmentId = segmentId
            )
            repository.bindSpeakerInSegment(segmentId, rawSpeakerId, profile)
            emitSnackbar(
                if (isZh()) "已将 $rawSpeakerId 绑定为 ${profile.voiceprintId}（${profile.displayName}）"
                else "Bound $rawSpeakerId to ${profile.voiceprintId} (${profile.displayName})"
            )
        }
    }

    fun setAiLookbackDays(days: Int) {
        _aiLookbackDays.value = if (days >= 30) 30 else 7
    }

    // Gemini AI Secretary: 2) Multi-day Executive Briefing (7d / 30d Streaming, bilingual)
    fun generateDailyBriefing() {
        viewModelScope.launch {
            _briefingState.value = AiBriefingUiState.Loading
            try {
                val days = _aiLookbackDays.value
                val (snapshot, count) = repository.buildDailyContextSnapshot(sessionSteps.value, lookbackDays = days)
                var finalText = ""
                aiSecretary.generateDailyBriefingStream(
                    contextSnapshot = snapshot,
                    lookbackDays = days,
                    preferChinese = isZh()
                ).collect { streamed ->
                    finalText = streamed
                    _briefingState.value = AiBriefingUiState.Streaming(streamed)
                }
                if (finalText.isNotBlank()) {
                    repository.saveAiBriefing(finalText, count)
                    _briefingState.value = AiBriefingUiState.Success(finalText)
                } else {
                    _briefingState.value = AiBriefingUiState.Error(
                        if (isZh()) "AI 秘书返回内容为空，请重试。" else "AI Secretary returned an empty briefing."
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Briefing timed out", e)
                _briefingState.value = AiBriefingUiState.Error(
                    if (isZh()) "生成超时（60秒），请重试。" else "Briefing timed out after 60s. Please retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Briefing failed", e)
                _briefingState.value = AiBriefingUiState.Error(
                    e.localizedMessage ?: if (isZh()) "生成简报失败" else "Failed to generate briefing."
                )
            }
        }
    }

    // Gemini AI Secretary: 3) Interactive Ask-My-Context Chat (7d / 30d Streaming)
    fun askSecretary(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        val userMsgId = System.currentTimeMillis()
        val aiMsgId = userMsgId + 1
        _chatMessages.update {
            it + SecretaryChatMessage(userMsgId, isUser = true, text = trimmed) +
                SecretaryChatMessage(aiMsgId, isUser = false, text = "", isStreaming = true)
        }

        viewModelScope.launch {
            try {
                val days = _aiLookbackDays.value
                val (snapshot, _) = repository.buildDailyContextSnapshot(sessionSteps.value, lookbackDays = days)
                aiSecretary.askSecretaryStream(trimmed, snapshot, lookbackDays = days).collect { streamed ->
                    _chatMessages.update { list ->
                        list.map { msg ->
                            if (msg.id == aiMsgId) msg.copy(text = streamed, isStreaming = true) else msg
                        }
                    }
                }
                _chatMessages.update { list ->
                    list.map { msg ->
                        if (msg.id == aiMsgId) msg.copy(isStreaming = false) else msg
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Secretary chat timed out", e)
                updateChatError(aiMsgId, if (isZh()) "响应超时（60秒），请重试。" else "Request timed out after 60s. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Secretary chat failed", e)
                updateChatError(aiMsgId, e.localizedMessage ?: if (isZh()) "暂时无法连接 AI 秘书" else "Unable to reach AI Secretary.")
            }
        }
    }

    private fun updateChatError(aiMsgId: Long, errorMessage: String) {
        _chatMessages.update { list ->
            list.map { msg ->
                if (msg.id == aiMsgId) {
                    msg.copy(text = errorMessage, isStreaming = false, isError = true)
                } else msg
            }
        }
    }

    // Audio playback & timestamped utterance jump-play
    fun togglePlayback(segment: AudioSegmentEntity) {
        audioPlayer.togglePlay(segment.id, segment.filePath)
    }

    fun playSegmentAt(segment: AudioSegmentEntity, positionMs: Long) {
        audioPlayer.playAt(segment.id, segment.filePath, positionMs)
    }

    fun seekPlayback(positionMs: Long) {
        audioPlayer.seekTo(positionMs)
    }

    fun openSegmentDetail(segmentId: Long) {
        _selectedSegmentId.value = segmentId
    }

    fun closeSegmentDetail() {
        stopDictation()
        _selectedSegmentId.value = null
    }

    fun saveSegmentDetails(
        segmentId: Long,
        displayName: String,
        tag: String,
        peopleMet: String,
        placeName: String,
        note: String,
        transcript: String
    ) {
        viewModelScope.launch {
            repository.updateSegmentDetails(segmentId, displayName, tag, peopleMet, placeName, note, transcript)
            emitSnackbar(if (isZh()) "已保存记忆上下文" else "Saved memory context")
        }
    }

    fun deleteSegment(segmentId: Long) {
        viewModelScope.launch {
            if (playbackState.value.segmentId == segmentId) {
                audioPlayer.stop()
            }
            repository.deleteSegment(segmentId)
            if (_selectedSegmentId.value == segmentId) {
                _selectedSegmentId.value = null
            }
            emitSnackbar(if (isZh()) "已从本机删除该录音" else "Deleted recording from device")
        }
    }

    fun exportMoment(segment: AudioSegmentEntity) {
        viewModelScope.launch {
            val intent = repository.createShareIntentForMoment(segment)
            if (intent != null) {
                _shareIntentEvents.tryEmit(intent)
            } else {
                emitSnackbar(if (isZh()) "导出失败：未找到本地音频文件" else "Export failed: audio file not found")
            }
        }
    }

    fun setTimelineFilter(filter: TimelineFilter) {
        _timelineFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    // Settings & Battery-First Engine
    fun setRecordingMode(mode: RecordingMode) {
        viewModelScope.launch {
            preferences.setMode(mode)
            emitSnackbar(
                if (isZh()) {
                    if (mode == RecordingMode.ROLLING_BUFFER) "已切换为高亮缓冲模式（保留最近 ${settings.value.rollingWindowMinutes} 分钟）"
                    else "已切换为全天记忆模式（本机保留 ${settings.value.allDayRetentionDays} 天）"
                } else {
                    if (mode == RecordingMode.ROLLING_BUFFER) "Switched to Highlight Buffer (keeps last ${settings.value.rollingWindowMinutes} min)"
                    else "Switched to All-Day Memory (keeps ${settings.value.allDayRetentionDays} days on device)"
                }
            )
        }
    }

    fun setVadPowerSaverEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setVadPowerSaverEnabled(enabled)
            emitSnackbar(
                if (isZh()) {
                    if (enabled) "已开启 VAD 静音零写入省电模式（下次录制生效）"
                    else "已切换为持续编码录制模式（下次录制生效）"
                } else {
                    if (enabled) "VAD Zero-Write Battery Saver enabled (active on next session)"
                    else "Switched to continuous recording (active on next session)"
                }
            )
        }
    }

    fun setGpsTrailEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setGpsTrailEnabled(enabled)
            emitSnackbar(
                if (isZh()) {
                    if (enabled) "已开启融合 GPS 地点轨迹记录" else "已关闭自动 GPS 轨迹记录"
                } else {
                    if (enabled) "Fused GPS Place Trail tracking enabled" else "Automatic GPS trail paused"
                }
            )
        }
    }

    fun setGpsIntervalSeconds(seconds: Int) {
        viewModelScope.launch { preferences.setGpsIntervalSeconds(seconds) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { preferences.setLanguage(language) }
    }

    fun cycleLanguage() {
        val next = if (settings.value.language.resolveIsChinese()) AppLanguage.EN else AppLanguage.ZH
        setLanguage(next)
    }

    fun setRollingWindowMinutes(minutes: Int) {
        viewModelScope.launch { preferences.setRollingWindowMinutes(minutes) }
    }

    fun setSegmentDurationMinutes(minutes: Int) {
        viewModelScope.launch { preferences.setSegmentDurationMinutes(minutes) }
    }

    fun setAllDayRetentionDays(days: Int) {
        viewModelScope.launch { preferences.setAllDayRetentionDays(days) }
    }

    fun setVadThresholdDb(db: Int) {
        viewModelScope.launch { preferences.setVadThresholdDb(db) }
    }

    fun setUseWakeLock(enabled: Boolean) {
        viewModelScope.launch { preferences.setUseWakeLock(enabled) }
    }

    fun setAnalyzeOnlyWhenCharging(enabled: Boolean) {
        viewModelScope.launch { preferences.setAnalyzeOnlyWhenCharging(enabled) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { preferences.setDarkTheme(enabled) }
    }

    // SAF Call Recording Import
    fun importSingleCallFile(uri: Uri) {
        viewModelScope.launch {
            _isImportingCalls.value = true
            try {
                val imported = repository.importCallAudioUri(uri, settings.value.vadThresholdDb)
                if (imported != null) {
                    emitSnackbar(
                        if (isZh()) "已导入通话至轨迹流（人声占比 ${(imported.vadSpeechRatio * 100).toInt()}%）"
                        else "Imported call to Life Stream (${(imported.vadSpeechRatio * 100).toInt()}% speech)"
                    )
                } else {
                    emitSnackbar(if (isZh()) "无法读取所选音频文件" else "Unable to read selected audio file")
                }
            } finally {
                _isImportingCalls.value = false
            }
        }
    }

    fun linkAndScanCallFolder(treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            preferences.setCallFolderUri(treeUri.toString())
            scanLinkedCallFolder()
        }
    }

    fun scanLinkedCallFolder() {
        val uriStr = settings.value.callFolderUri
        if (uriStr.isBlank()) {
            emitSnackbar(
                if (isZh()) "请先绑定手机的系统通话录音文件夹（如 Recordings/Call）"
                else "Link your phone's Recordings/Call folder first"
            )
            return
        }
        viewModelScope.launch {
            _isImportingCalls.value = true
            try {
                val count = repository.scanLinkedCallFolder(uriStr, settings.value.vadThresholdDb)
                if (count > 0) {
                    emitSnackbar(
                        if (isZh()) "已同步 $count 条新通话录音至轨迹流"
                        else "Synced $count new call recording(s) into Life Stream"
                    )
                } else {
                    emitSnackbar(
                        if (isZh()) "已是最新，暂无新的系统通话录音"
                        else "Up to date — no new call recordings found"
                    )
                }
            } catch (_: Exception) {
                emitSnackbar(
                    if (isZh()) "目录权限已失效，请重新绑定系统通话录音目录"
                    else "Folder access expired — please re-link Recordings/Call"
                )
            } finally {
                _isImportingCalls.value = false
            }
        }
    }

    fun runBatchVadAnalysis(forceEvenIfUnplugged: Boolean = false) {
        if (_isAnalyzingBatch.value) return
        if (settings.value.analyzeOnlyWhenCharging && !forceEvenIfUnplugged && !OemKeepAliveHelper.isDeviceCharging(app)) {
            emitSnackbar(
                if (isZh()) "接入充电器将自动执行批量 VAD 分析，或点击立即分析"
                else "Plug in to run automatic batch VAD analysis, or tap Run Now"
            )
            return
        }
        viewModelScope.launch {
            _isAnalyzingBatch.value = true
            try {
                val count = repository.runBatchAcousticAnalysis(settings.value.vadThresholdDb)
                emitSnackbar(
                    if (count > 0) {
                        if (isZh()) "已完成 $count 个音频切片的端侧 VAD 分析" else "Analyzed VAD speech envelope for $count audio slice(s)"
                    } else {
                        if (isZh()) "所有本机音频切片均已完成分析" else "All local audio slices already analyzed"
                    }
                )
            } finally {
                _isAnalyzingBatch.value = false
            }
        }
    }

    fun purgeUnpinnedBuffer() {
        viewModelScope.launch {
            val count = repository.purgeUnpinnedBuffer()
            emitSnackbar(
                if (isZh()) "已清理 $count 个未标记缓冲切片（保留标记与通话）"
                else "Cleared $count unpinned buffer slice(s); pinned memories & calls kept"
            )
        }
    }

    fun toggleLanSyncServer() {
        lanServer.toggle(settings.value.lanServerPort)
        val st = lanServer.state.value
        if (st.isRunning) {
            emitSnackbar(if (isZh()) "局域网上下文 API 已启动：${st.serverUrl}" else "Local Context API live at ${st.serverUrl}")
        } else if (st.errorMessage != null) {
            emitSnackbar(st.errorMessage)
        } else {
            emitSnackbar(if (isZh()) "局域网上下文 API 已停止" else "Local Context API stopped")
        }
    }

    fun startOfflineDictation(onAppendText: (String) -> Unit) {
        if (liveRecorder.value.status == RecorderStatus.RECORDING) {
            emitSnackbar(
                if (isZh()) "请先暂停环境采集，再使用语音速记"
                else "Pause ambient capture first to use voice note dictation"
            )
            return
        }
        _dictationState.value = DictationUiState(
            isListening = true,
            partialText = if (isZh()) "正在聆听本机语音…" else "Listening on-device…"
        )
        dictationController.startListening(
            onPartialResult = { partial -> _dictationState.update { it.copy(partialText = partial) } },
            onFinalResult = { finalText ->
                _dictationState.value = DictationUiState(isListening = false)
                if (finalText.isNotBlank()) onAppendText(finalText)
            },
            onError = { err ->
                _dictationState.value = DictationUiState(isListening = false, error = err)
                emitSnackbar(err)
            }
        )
    }

    fun stopDictation() {
        dictationController.stop()
        _dictationState.value = DictationUiState(isListening = false)
    }

    fun notifyMessage(msg: String) {
        emitSnackbar(msg)
    }

    private fun emitSnackbar(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    override fun onCleared() {
        stopDictation()
        stepCounter.stop()
        super.onCleared()
    }
}
