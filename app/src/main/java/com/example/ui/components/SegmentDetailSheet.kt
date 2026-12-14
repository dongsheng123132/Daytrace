package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioCryptoUtil
import com.example.audio.PlaybackState
import com.example.data.AudioSegmentEntity
import com.example.data.SpeakerProfileEntity
import com.example.data.UtteranceCodec
import com.example.ui.DictationUiState
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AiIndigo
import com.example.ui.theme.CallCyan
import com.example.ui.theme.GapRose
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VadEmerald
import com.example.ui.theme.VaultGold

private val MOMENT_TAGS_EN = listOf("Conversation", "Meeting", "Phone Call", "Voice-Pin CRM", "Idea", "Pinned Moment")
private val MOMENT_TAGS_ZH = listOf("日常对话", "客户沟通", "通话记录", "Voice-Pin CRM", "灵感速记", "重要标记")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SegmentDetailSheet(
    segment: AudioSegmentEntity,
    speakerProfiles: List<SpeakerProfileEntity>,
    playbackState: PlaybackState,
    isTranscribingAi: Boolean,
    dictationState: DictationUiState,
    onDismiss: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onPlayAt: (Long) -> Unit,
    onPin: (String) -> Unit,
    onTranscribeWithAi: () -> Unit,
    onBindSpeaker: (rawSpeakerId: String, name: String, role: String, traits: String, followUp: String) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onStartDictation: ((String) -> Unit) -> Unit,
    onStopDictation: () -> Unit,
    onSaveDetails: (
        displayName: String,
        tag: String,
        peopleMet: String,
        placeName: String,
        note: String,
        transcript: String
    ) -> Unit
) {
    val s = LocalAppStrings.current
    val tags = if (s.isChinese) MOMENT_TAGS_ZH else MOMENT_TAGS_EN
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var titleText by remember(segment.id) { mutableStateOf(segment.displayName) }
    var selectedTag by remember(segment.id) { mutableStateOf(segment.evidenceTag) }
    var peopleText by remember(segment.id) { mutableStateOf(segment.peopleMet) }
    var placeText by remember(segment.id) { mutableStateOf(segment.placeName) }
    var noteText by remember(segment.id) { mutableStateOf(segment.note) }
    var transcriptText by remember(segment.id) { mutableStateOf(segment.transcript) }

    var speakerToBind by remember { mutableStateOf<Pair<String, String>?>(null) }

    val utterances = remember(segment.utterancesJson) {
        UtteranceCodec.decode(segment.utterancesJson)
    }

    LaunchedEffect(segment.displayName, segment.transcript, segment.peopleMet) {
        if (segment.transcript.isNotBlank() && transcriptText != segment.transcript) {
            transcriptText = segment.transcript
        }
        if (segment.displayName.isNotBlank() && titleText != segment.displayName) {
            titleText = segment.displayName
        }
        if (segment.peopleMet.isNotBlank() && peopleText != segment.peopleMet) {
            peopleText = segment.peopleMet
        }
    }

    val isThisPlaying = playbackState.segmentId == segment.id && playbackState.isPlaying
    val currentPos = if (playbackState.segmentId == segment.id) playbackState.positionMs else 0L
    val totalDur = (if (playbackState.segmentId == segment.id && playbackState.durationMs > 0) {
        playbackState.durationMs
    } else {
        segment.durationMs
    }).coerceAtLeast(1L)
    val progress = (currentPos.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (segment.isSealed) s.pinnedMemory else s.voiceContext,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (segment.isSealed) VaultGold else VadEmerald
                    )
                    Text(
                        text = AudioCryptoUtil.formatDateTimeLocal(segment.startTimeMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!segment.isSealed) {
                    OutlinedButton(
                        onClick = { onPin(selectedTag) },
                        modifier = Modifier.testTag("detail_pin_button")
                    ) {
                        Icon(Icons.Filled.PushPin, contentDescription = null, modifier = Modifier.size(16.dp), tint = VaultGold)
                        Spacer(Modifier.width(6.dp))
                        Text(s.pinAction)
                    }
                }
            }

            // Playback deck
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onTogglePlay,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (segment.isSealed) VaultGold else VadEmerald)
                            .testTag("detail_play_button")
                    ) {
                        Icon(
                            imageVector = if (isThisPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                            tint = MaterialTheme.colorScheme.onSecondary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        PlaybackWaveformBar(
                            peaksCsv = segment.waveformPeaks,
                            progressFraction = progress,
                            accentColor = if (segment.isSealed) VaultGold else VadEmerald,
                            onSeekFraction = { frac -> onSeek((frac * totalDur).toLong()) }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = AudioCryptoUtil.formatDuration(currentPos),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val speechWord = if (s.isChinese) "人声" else "Speech"
                            Text(
                                text = "$speechWord ${(segment.vadSpeechRatio * 100).toInt()}% · ${AudioCryptoUtil.formatBytes(segment.fileSizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VadEmerald
                            )
                            Text(
                                text = AudioCryptoUtil.formatDuration(totalDur),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Prominent Gemini AI Speaker-Diarized Audio Transcription Button
            Button(
                onClick = onTranscribeWithAi,
                enabled = !isTranscribingAi,
                colors = ButtonDefaults.buttonColors(containerColor = AiIndigo),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("detail_ai_transcribe_button")
            ) {
                if (isTranscribingAi) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(s.aiListening)
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (segment.transcript.isBlank()) s.aiTranscribeBtn else s.aiReanalyzeBtn,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // AI Takeaway + Customer Insights + Follow-up Plan Card
            if (segment.aiSummary.isNotBlank() || segment.actionItems.isNotBlank() ||
                segment.customerInsights.isNotBlank() || segment.followUpPlan.isNotBlank()
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, AiIndigo.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = AiIndigo, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.aiTakeawayTitle, style = MaterialTheme.typography.labelLarge, color = AiIndigo)
                        }
                        if (segment.aiSummary.isNotBlank()) {
                            Text(segment.aiSummary, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (segment.customerInsights.isNotBlank()) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = VadEmerald, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = (if (s.isChinese) "客户画像/偏好：" else "Traits/Hobbies: ") + segment.customerInsights,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VadEmerald
                                )
                            }
                        }
                        if (segment.followUpPlan.isNotBlank()) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Filled.Event, contentDescription = null, tint = VaultGold, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = (if (s.isChinese) "跟进计划：" else "Follow-up: ") + segment.followUpPlan,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VaultGold,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (segment.actionItems.isNotBlank()) {
                            Text(
                                text = segment.actionItems,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Interactive Timestamped Speaker Playback List ("几点几分说了什么 · 点击跳播 · 点击声纹绑定")
            if (utterances.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, CallCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = CallCyan, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (s.isChinese) "分角色时间戳回放（点哪句跳哪秒）" else "Timestamped Speaker Playback (Tap to Seek)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CallCyan
                                )
                            }
                        }

                        utterances.forEachIndexed { idx, utt ->
                            val isActiveLine = isThisPlaying &&
                                currentPos >= utt.startMs &&
                                currentPos <= (utt.endMs + 800L)
                            val clockStr = AudioCryptoUtil.formatTimeOfDay(segment.startTimeMs + utt.startMs)
                            val offsetStr = AudioCryptoUtil.formatDuration(utt.startMs)
                            val isBoundVp = utt.speakerId.startsWith("VP-")

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isActiveLine) VadEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isActiveLine) VadEmerald else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayAt(utt.startMs) }
                                    .testTag("utterance_row_$idx")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            onClick = { speakerToBind = utt.speakerId to utt.speakerName },
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isBoundVp) VadEmerald.copy(alpha = 0.18f) else AiIndigo.copy(alpha = 0.16f),
                                            modifier = Modifier.testTag("bind_speaker_chip_$idx")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Fingerprint,
                                                    contentDescription = null,
                                                    tint = if (isBoundVp) VadEmerald else AiIndigo,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = if (isBoundVp) "${utt.speakerId} · ${utt.speakerName}"
                                                    else "${utt.speakerName} (${if (s.isChinese) "点此绑声纹" else "Bind ID"})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isBoundVp) VadEmerald else AiIndigo,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                        Text(
                                            text = "$clockStr  (+$offsetStr)",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = if (isActiveLine) VadEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = utt.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                tags.forEach { tag ->
                    FilterChip(
                        selected = selectedTag == tag,
                        onClick = { selectedTag = tag },
                        label = { Text(tag) }
                    )
                }
            }

            OutlinedTextField(
                value = titleText,
                onValueChange = { titleText = it },
                label = { Text(s.memoryTitleLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = peopleText,
                    onValueChange = { peopleText = it },
                    label = { Text(s.whoMetLabel) },
                    leadingIcon = { Icon(Icons.Filled.People, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = placeText,
                    onValueChange = { placeText = it },
                    label = { Text(s.placeLabel) },
                    leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text(s.personalNoteLabel) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(s.transcriptLabel, style = MaterialTheme.typography.labelLarge)
                OutlinedButton(
                    onClick = {
                        if (dictationState.isListening) {
                            onStopDictation()
                        } else {
                            onStartDictation { spoken ->
                                transcriptText = if (transcriptText.isBlank()) spoken else "$transcriptText\n$spoken"
                            }
                        }
                    },
                    modifier = Modifier.testTag("detail_dictation_button")
                ) {
                    Icon(
                        imageVector = if (dictationState.isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = null,
                        tint = if (dictationState.isListening) GapRose else VadEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (dictationState.isListening) s.stopDictate else s.dictateNote)
                }
            }

            if (dictationState.isListening && dictationState.partialText.isNotBlank()) {
                Text(dictationState.partialText, style = MaterialTheme.typography.bodyMedium, color = VadEmerald)
            }

            OutlinedTextField(
                value = transcriptText,
                onValueChange = { transcriptText = it },
                placeholder = { Text(s.transcriptPlaceholder) },
                minLines = 3,
                maxLines = 7,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onExport,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("detail_export_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.exportBtn)
                }
                Button(
                    onClick = {
                        onSaveDetails(titleText, selectedTag, peopleText, placeText, noteText, transcriptText)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("detail_save_button")
                ) {
                    Text(s.saveContextBtn, fontWeight = FontWeight.SemiBold)
                }
            }

            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = GapRose),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .testTag("detail_delete_button")
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(s.deleteRecordingBtn)
            }
        }
    }

    speakerToBind?.let { (rawId, currentName) ->
        BindSpeakerVoiceprintDialog(
            rawSpeakerId = rawId,
            suggestedName = if (currentName.startsWith("SPEAKER_")) "" else currentName,
            existingProfiles = speakerProfiles,
            onDismiss = { speakerToBind = null },
            onConfirm = { name, role, traits, followUp ->
                onBindSpeaker(rawId, name, role, traits, followUp)
                speakerToBind = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BindSpeakerVoiceprintDialog(
    rawSpeakerId: String,
    suggestedName: String,
    existingProfiles: List<SpeakerProfileEntity>,
    onDismiss: () -> Unit,
    onConfirm: (name: String, role: String, traits: String, followUp: String) -> Unit
) {
    val s = LocalAppStrings.current
    var name by remember { mutableStateOf(suggestedName) }
    var role by remember { mutableStateOf(if (s.isChinese) "客户 / 联系人" else "Client / Contact") }
    var traits by remember { mutableStateOf("") }
    var followUp by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (s.isChinese) "绑定声纹 ID（$rawSpeakerId）" else "Bind Speaker Voiceprint ($rawSpeakerId)")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (existingProfiles.isNotEmpty()) {
                    Text(
                        text = if (s.isChinese) "快速选择已有声纹档案：" else "Pick an existing Voiceprint ID:",
                        style = MaterialTheme.typography.labelMedium
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        existingProfiles.take(6).forEach { prof ->
                            FilterChip(
                                selected = name == prof.displayName,
                                onClick = {
                                    name = prof.displayName
                                    role = prof.roleTag
                                    traits = prof.traitsAndHobbies
                                    followUp = prof.nextFollowUp
                                },
                                label = { Text("${prof.voiceprintId} ${prof.displayName}") }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (s.isChinese) "姓名 / 称呼（如：杭州王总、我自己）" else "Speaker Name (e.g. Alex, Me)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = role,
                    onValueChange = { role = it },
                    label = { Text(if (s.isChinese) "身份标签（如：4S 试驾客户 / 销售）" else "Role Tag (e.g. VIP Client / Team)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = traits,
                    onValueChange = { traits = it },
                    label = { Text(if (s.isChinese) "爱好与关键偏好（如：喜欢露营越野）" else "Hobbies / Preferences") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = followUp,
                    onValueChange = { followUp = it },
                    label = { Text(if (s.isChinese) "下次跟进时间/事项" else "Next Follow-Up Plan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, role, traits, followUp) },
                enabled = name.isNotBlank()
            ) {
                Text(if (s.isChinese) "绑定并更新声纹" else "Bind Voiceprint")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}
