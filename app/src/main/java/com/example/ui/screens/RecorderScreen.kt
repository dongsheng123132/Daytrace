package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioCryptoUtil
import com.example.context.PlaceSnapshot
import com.example.data.LifeEventType
import com.example.data.RecorderSettings
import com.example.data.RecordingMode
import com.example.data.StorageStats
import com.example.service.LiveRecorderState
import com.example.service.RecorderStatus
import com.example.ui.DictationUiState
import com.example.ui.components.LiveAcousticOscilloscope
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AiIndigo
import com.example.ui.theme.GapRose
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RecordCrimson
import com.example.ui.theme.RecordCrimsonDim
import com.example.ui.theme.VadEmerald
import com.example.ui.theme.VaultGold
import java.util.Locale

@Composable
fun RecorderScreen(
    liveState: LiveRecorderState,
    settings: RecorderSettings,
    storageStats: StorageStats,
    currentPlace: PlaceSnapshot?,
    gpsTrailCount: Int,
    speakerCount: Int,
    sessionSteps: Int,
    lifeEventCount: Int,
    hasMicPermission: Boolean,
    hasLocationPermission: Boolean,
    dictationState: DictationUiState,
    isProcessingVoicePin: Boolean,
    onRequestPermissions: () -> Unit,
    onToggleRecording: () -> Unit,
    onPinNow: () -> Unit,
    onSubmitVoicePin: (String) -> Unit,
    onStartDictation: ((String) -> Unit) -> Unit,
    onStopDictation: () -> Unit,
    onSelectMode: (RecordingMode) -> Unit,
    onQuickRhythm: (eventType: String, title: String, energyLevel: Int?) -> Unit,
    onSubmitCheckIn: (title: String, people: String, place: String, energy: Int, detail: String) -> Unit,
    onOpenSecretary: () -> Unit,
    onToggleLanguage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val isRecording = liveState.status == RecorderStatus.RECORDING
    val isInterrupted = liveState.status == RecorderStatus.INTERRUPTED_WAITING_RESUME
    val isActive = isRecording || isInterrupted
    var showCheckInDialog by remember { mutableStateOf(false) }
    var showVoicePinDialog by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val dialBorderColor by animateColorAsState(
        targetValue = when {
            isInterrupted -> GapRose
            isRecording && liveState.isVoiceActive -> VadEmerald
            isRecording && liveState.vadPowerSaverActive && !liveState.isEncodingSpeech -> AiIndigo
            isRecording -> RecordCrimson
            else -> MaterialTheme.colorScheme.outline
        },
        label = "dial_border"
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Brand Header + Quick 中/EN Switch + AI Briefing Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = s.appTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = s.appSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onToggleLanguage,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.testTag("capture_language_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Translate,
                                contentDescription = "Switch Language",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (s.isChinese) "EN" else "中文",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenSecretary,
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, AiIndigo.copy(alpha = 0.55f)),
                        modifier = Modifier.testTag("capture_open_ai_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = AiIndigo,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = s.aiBriefingChip,
                                style = MaterialTheme.typography.labelLarge,
                                color = AiIndigo
                            )
                        }
                    }
                }
            }

            // Live Ambient Context Strip (Fused GPS Place Trail + Steps)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { if (!hasLocationPermission) onRequestPermissions() else showCheckInDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (liveState.isGpsTrailActive) VadEmerald.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1.35f)
                        .testTag("live_place_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = null,
                            tint = VadEmerald,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = currentPlace?.placeName?.ifBlank { s.gpsReady }
                                ?: if (hasLocationPermission) s.gpsLocating else s.enableGpsPlace,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.weight(0.85f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DirectionsWalk,
                            contentDescription = null,
                            tint = VaultGold,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "$sessionSteps ${s.stepsUnit}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            // Capture Mode Selector
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ModeTogglePill(
                        title = s.modeBufferTitle,
                        subtitle = s.modeBufferSub(settings.rollingWindowMinutes),
                        selected = settings.mode == RecordingMode.ROLLING_BUFFER,
                        accent = VaultGold,
                        onClick = { onSelectMode(RecordingMode.ROLLING_BUFFER) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_rolling_button")
                    )
                    ModeTogglePill(
                        title = s.modeAllDayTitle,
                        subtitle = s.modeAllDaySub(settings.allDayRetentionDays),
                        selected = settings.mode == RecordingMode.ALL_DAY,
                        accent = VadEmerald,
                        onClick = { onSelectMode(RecordingMode.ALL_DAY) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_allday_button")
                    )
                }
            }

            if (!hasMicPermission) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = RecordCrimsonDim,
                    border = BorderStroke(1.dp, RecordCrimson.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = RecordCrimson)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = s.permTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                        }
                        Text(
                            text = s.permDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Button(
                            onClick = onRequestPermissions,
                            colors = ButtonDefaults.buttonColors(containerColor = RecordCrimson),
                            modifier = Modifier.testTag("grant_mic_permission_button")
                        ) {
                            Text(s.permButton)
                        }
                    }
                }
            }

            if (isInterrupted) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, GapRose.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.PhoneInTalk, contentDescription = null, tint = GapRose, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = s.pausedForCallTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = s.pausedForCallDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            // Main Voice Context Telemetry Deck
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, dialBorderColor.copy(alpha = 0.55f)),
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(dialBorderColor.copy(alpha = 0.08f), Color.Transparent)
                            )
                        )
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isInterrupted -> GapRose
                                            isRecording && liveState.isVoiceActive -> VadEmerald
                                            isRecording && liveState.vadPowerSaverActive && !liveState.isEncodingSpeech -> AiIndigo
                                            isRecording -> RecordCrimson
                                            else -> MaterialTheme.colorScheme.outline
                                        }
                                    )
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isInterrupted -> s.statusPausedCall
                                    isRecording && liveState.isVoiceActive -> s.statusVoiceActive
                                    isRecording && liveState.vadPowerSaverActive && !liveState.isEncodingSpeech -> s.statusVadEcoIdle
                                    isRecording -> s.statusListeningQuiet
                                    else -> s.statusReady
                                },
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = when {
                                    isInterrupted -> GapRose
                                    isRecording && liveState.isVoiceActive -> VadEmerald
                                    isRecording && liveState.vadPowerSaverActive && !liveState.isEncodingSpeech -> AiIndigo
                                    isRecording -> RecordCrimson
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Text(
                            text = if (settings.vadPowerSaverEnabled) "16kHz · VAD Eco" else "16kHz · AAC",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = AudioCryptoUtil.formatDuration(liveState.sessionElapsedMs),
                        style = MaterialTheme.typography.displayMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        TelemetryReadout(
                            label = s.labelLevel,
                            value = String.format(Locale.US, "%.1f dB", liveState.currentDb),
                            accent = if (liveState.isVoiceActive) VadEmerald else MaterialTheme.colorScheme.onSurface
                        )
                        TelemetryReadout(
                            label = if (settings.vadPowerSaverEnabled) s.labelSilenceSkipped else s.labelActiveSpeech,
                            value = AudioCryptoUtil.formatDuration(
                                if (settings.vadPowerSaverEnabled) liveState.silenceSkippedMs
                                else liveState.activeSpeechMsInSegment
                            ),
                            accent = VadEmerald
                        )
                        TelemetryReadout(
                            label = s.labelMemoriesLogs,
                            value = "${storageStats.totalSegments} / ${gpsTrailCount + lifeEventCount}",
                            accent = AiIndigo
                        )
                    }

                    // Live VAD Zero-Write Battery Saver Telemetry Pill
                    if (settings.vadPowerSaverEnabled) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = VadEmerald.copy(alpha = 0.11f),
                            border = BorderStroke(1.dp, VadEmerald.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vad_power_saver_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BatterySaver,
                                    contentDescription = null,
                                    tint = VadEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isRecording && liveState.estimatedPowerSavedPct > 0) {
                                        s.powerSaverActiveBadge(liveState.estimatedPowerSavedPct)
                                    } else {
                                        s.powerSaverTitle
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VadEmerald,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2
                                )
                            }
                        }
                    }

                    LiveAcousticOscilloscope(
                        amplitudes = liveState.liveWaveform,
                        vadThresholdDb = settings.vadThresholdDb,
                        isRecording = isRecording,
                        isInterrupted = isInterrupted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(74.dp)
                    )

                    val segProgress = if (liveState.segmentDurationTargetMs > 0L) {
                        (liveState.currentSegmentElapsedMs.toFloat() / liveState.segmentDurationTargetMs.toFloat())
                            .coerceIn(0f, 1f)
                    } else 0f
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = s.sliceProgressLabel(settings.segmentDurationMinutes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${AudioCryptoUtil.formatDuration(liveState.currentSegmentElapsedMs)} / ${settings.segmentDurationMinutes}:00",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        LinearProgressIndicator(
                            progress = { segProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = if (settings.mode == RecordingMode.ROLLING_BUFFER) VaultGold else VadEmerald,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }

            // Primary Capture Controls: Record/Stop Dial + Pin Moment CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(90.dp)
                ) {
                    if (isRecording) {
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(RecordCrimson.copy(alpha = 0.22f))
                        )
                    }
                    Surface(
                        onClick = { if (hasMicPermission) onToggleRecording() else onRequestPermissions() },
                        shape = CircleShape,
                        color = if (isActive) RecordCrimson else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(2.dp, if (isActive) RecordCrimson else VadEmerald),
                        modifier = Modifier
                            .size(74.dp)
                            .testTag("record_toggle_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isActive) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = stringResource(R.string.cd_record_toggle),
                                tint = if (isActive) Color.White else VadEmerald,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }

                Surface(
                    onClick = onPinNow,
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.5.dp, VaultGold),
                    modifier = Modifier
                        .weight(1f)
                        .height(76.dp)
                        .testTag("pin_moment_now_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.pinMomentTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = VaultGold,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = s.pinMomentSub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(VaultGold),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = stringResource(R.string.cd_pin_moment),
                                tint = MaterialTheme.colorScheme.onTertiary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Hands-Free Voice-Pin ("说一句客户特征/跟进计划，直接 Pin，不用打字")
            Surface(
                onClick = { showVoicePinDialog = true },
                shape = RoundedCornerShape(18.dp),
                color = AiIndigo.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, AiIndigo.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_pin_crm_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = AiIndigo,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (s.isChinese) "语音 Pin 速记（免打字提取客户与跟进）" else "Hands-Free Voice-Pin (Auto CRM & Follow-up)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (s.isChinese) {
                                    "说一句「杭州王总喜欢露营，下周三回访」自动建声纹档案（已存 $speakerCount 位）"
                                } else {
                                    "Speak \"Met Alex, loves golf, follow up Wed\" → auto-links Voiceprint ($speakerCount saved)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (isProcessingVoicePin) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = AiIndigo
                        )
                    }
                }
            }

            // Quick Life Rhythm & GPS Check-In Deck (Wake / Sleep / Place & People)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = s.quickRhythmTitle,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickRhythmButton(
                            icon = Icons.Filled.WbSunny,
                            label = s.wokeUp,
                            tint = VaultGold,
                            onClick = { onQuickRhythm(LifeEventType.WAKE_UP, s.wokeUp, 4) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_wake_button")
                        )
                        QuickRhythmButton(
                            icon = Icons.Filled.AddLocationAlt,
                            label = s.placeMet,
                            tint = VadEmerald,
                            onClick = { showCheckInDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_checkin_button")
                        )
                        QuickRhythmButton(
                            icon = Icons.Filled.Bedtime,
                            label = s.sleep,
                            tint = AiIndigo,
                            onClick = { onQuickRhythm(LifeEventType.SLEEP, s.sleep, 2) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_sleep_button")
                        )
                    }
                }
            }

            if (liveState.lastStatusBanner.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = VadEmerald, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = liveState.lastStatusBanner,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }

    if (showCheckInDialog) {
        ContextCheckInDialog(
            defaultPlace = currentPlace?.placeName.orEmpty(),
            onDismiss = { showCheckInDialog = false },
            onSave = { title, people, place, energy, detail ->
                onSubmitCheckIn(title, people, place, energy, detail)
                showCheckInDialog = false
            }
        )
    }

    if (showVoicePinDialog) {
        VoicePinMemoDialog(
            dictationState = dictationState,
            isRecordingAmbient = isRecording,
            onStartDictation = onStartDictation,
            onStopDictation = onStopDictation,
            onDismiss = {
                onStopDictation()
                showVoicePinDialog = false
            },
            onSubmit = { memo ->
                onStopDictation()
                onSubmitVoicePin(memo)
                showVoicePinDialog = false
            }
        )
    }
}

@Composable
private fun VoicePinMemoDialog(
    dictationState: DictationUiState,
    isRecordingAmbient: Boolean,
    onStartDictation: ((String) -> Unit) -> Unit,
    onStopDictation: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    val s = LocalAppStrings.current
    var memoText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (s.isChinese) "语音 Pin 速记（自动归档声纹与跟进）" else "Hands-Free Voice-Pin CRM")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (s.isChinese) {
                        "示例：「这是我和杭州王总聊新能源试驾，他喜欢越野和露营，下周三下午提醒我回访他」"
                    } else {
                        "Example: \"This was Alex from Hangzhou, loves off-roading & camping, follow up next Wednesday afternoon\""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = {
                        if (dictationState.isListening) {
                            onStopDictation()
                        } else {
                            onStartDictation { spoken ->
                                memoText = if (memoText.isBlank()) spoken else "$memoText $spoken"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (dictationState.isListening) GapRose else AiIndigo
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voice_pin_dictate_button")
                ) {
                    Icon(
                        imageVector = if (dictationState.isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (dictationState.isListening) {
                            if (s.isChinese) "停止语音输入" else "Stop Listening"
                        } else {
                            if (s.isChinese) "点击口述备注（免打字）" else "Tap & Speak Memo"
                        }
                    )
                }

                if (isRecordingAmbient) {
                    Text(
                        text = if (s.isChinese) "提示：环境录制进行中可先口述进主录音，或暂停后用此语音速记自动拆解。"
                        else "Tip: While ambient capture is active, you can also speak directly into the recording or type a quick note below.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VaultGold
                    )
                }

                if (dictationState.isListening && dictationState.partialText.isNotBlank()) {
                    Text(dictationState.partialText, style = MaterialTheme.typography.bodySmall, color = VadEmerald)
                }

                OutlinedTextField(
                    value = memoText,
                    onValueChange = { memoText = it },
                    label = { Text(if (s.isChinese) "口述内容 / 快速补充" else "Spoken Voice-Pin Note") },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voice_pin_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(memoText) },
                enabled = memoText.isNotBlank(),
                modifier = Modifier.testTag("voice_pin_confirm_button")
            ) {
                Text(if (s.isChinese) "Pin 并 AI 归档" else "Pin & AI Extract")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun QuickRhythmButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = modifier.height(54.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ContextCheckInDialog(
    defaultPlace: String,
    onDismiss: () -> Unit,
    onSave: (title: String, people: String, place: String, energy: Int, detail: String) -> Unit
) {
    val s = LocalAppStrings.current
    var title by remember { mutableStateOf("") }
    var people by remember { mutableStateOf("") }
    var place by remember { mutableStateOf(defaultPlace) }
    var detail by remember { mutableStateOf("") }
    var energy by remember { mutableIntStateOf(4) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.checkInDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(s.checkInWhatHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = people,
                    onValueChange = { people = it },
                    label = { Text(s.checkInPeopleHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = place,
                    onValueChange = { place = it },
                    label = { Text(s.checkInPlaceHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(s.checkInEnergyLabel(energy), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { lvl ->
                        FilterChip(
                            selected = energy == lvl,
                            onClick = { energy = lvl },
                            label = { Text("$lvl") }
                        )
                    }
                }
                OutlinedTextField(
                    value = detail,
                    onValueChange = { detail = it },
                    label = { Text(s.checkInNoteHint) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, people, place, energy, detail) },
                modifier = Modifier.testTag("confirm_checkin_button")
            ) {
                Text(s.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun ModeTogglePill(
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) accent.copy(alpha = 0.16f) else Color.Transparent
    val border = if (selected) accent.copy(alpha = 0.7f) else Color.Transparent
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TelemetryReadout(
    label: String,
    value: String,
    accent: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
            color = accent,
            fontWeight = FontWeight.SemiBold
        )
    }
}
