package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.AudioCryptoUtil
import com.example.data.AppLanguage
import com.example.data.RecorderSettings
import com.example.data.SpeakerProfileEntity
import com.example.data.StorageStats
import com.example.server.LanServerState
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AiIndigo
import com.example.ui.theme.CallCyan
import com.example.ui.theme.GapRose
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VadEmerald
import com.example.ui.theme.VaultGold
import com.example.util.OemKeepAliveGuide
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkbenchScreen(
    settings: RecorderSettings,
    storageStats: StorageStats,
    speakerProfiles: List<SpeakerProfileEntity>,
    lanServerState: LanServerState,
    oemGuide: OemKeepAliveGuide,
    pendingAnalysisCount: Int,
    isAnalyzingBatch: Boolean,
    isImportingCalls: Boolean,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetVadPowerSaver: (Boolean) -> Unit,
    onSetGpsTrailEnabled: (Boolean) -> Unit,
    onSetGpsIntervalSeconds: (Int) -> Unit,
    onAddSpeakerProfile: (name: String, role: String, traits: String, followUp: String) -> Unit,
    onDeleteSpeakerProfile: (Long) -> Unit,
    onToggleLanServer: () -> Unit,
    onLinkCallFolder: () -> Unit,
    onScanCallFolder: () -> Unit,
    onImportSingleCall: () -> Unit,
    onRunBatchAnalysis: (Boolean) -> Unit,
    onSetRollingWindow: (Int) -> Unit,
    onSetSegmentMinutes: (Int) -> Unit,
    onSetAllDayDays: (Int) -> Unit,
    onSetVadThresholdDb: (Int) -> Unit,
    onSetWakeLock: (Boolean) -> Unit,
    onSetAnalyzeOnlyCharging: (Boolean) -> Unit,
    onSetDarkTheme: (Boolean) -> Unit,
    onPurgeBuffer: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onCopyUrlNotice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val clipboard = LocalClipboardManager.current
    var showAddSpeakerDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column {
                    Text(s.hubTitle, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = s.hubSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. Interface Language Switcher (Auto / 简体中文 / English)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, AiIndigo.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Translate, contentDescription = null, tint = AiIndigo)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(s.languageCardTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = s.languageCardDesc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.language == AppLanguage.SYSTEM,
                                onClick = { onSetLanguage(AppLanguage.SYSTEM) },
                                label = { Text(s.langSystem) },
                                modifier = Modifier.testTag("lang_system_chip")
                            )
                            FilterChip(
                                selected = settings.language == AppLanguage.ZH,
                                onClick = { onSetLanguage(AppLanguage.ZH) },
                                label = { Text(s.langZh) },
                                modifier = Modifier.testTag("lang_zh_chip")
                            )
                            FilterChip(
                                selected = settings.language == AppLanguage.EN,
                                onClick = { onSetLanguage(AppLanguage.EN) },
                                label = { Text(s.langEn) },
                                modifier = Modifier.testTag("lang_en_chip")
                            )
                        }
                    }
                }
            }

            // 2. Battery-First Context Engine (Two-Stage VAD Zero-Write + Fused GPS Eco Trail)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VadEmerald.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.BatterySaver, contentDescription = null, tint = VadEmerald)
                            Spacer(Modifier.width(10.dp))
                            Text(s.batteryDesignTitle, style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = s.batteryDesignDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.vadZeroWriteSwitch, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    text = s.vadZeroWriteSub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.vadPowerSaverEnabled,
                                onCheckedChange = onSetVadPowerSaver,
                                modifier = Modifier.testTag("vad_power_saver_switch")
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.gpsTrailSwitch, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    text = s.gpsTrailSub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.gpsTrailEnabled,
                                onCheckedChange = onSetGpsTrailEnabled,
                                modifier = Modifier.testTag("gps_trail_switch")
                            )
                        }

                        if (settings.gpsTrailEnabled) {
                            Text(s.gpsIntervalLabel, style = MaterialTheme.typography.labelLarge)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(60 to "60s", 120 to "2m", 300 to "5m").forEach { (sec, lbl) ->
                                    FilterChip(
                                        selected = settings.gpsIntervalSeconds == sec,
                                        onClick = { onSetGpsIntervalSeconds(sec) },
                                        label = { Text(lbl) },
                                        modifier = Modifier.testTag("gps_interval_$sec")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2.5 Speaker Voiceprint ID Registry & CRM Profiles
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VaultGold.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = VaultGold)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (s.isChinese) "声纹 ID 档案库（${speakerProfiles.size}）" else "Speaker Voiceprint IDs (${speakerProfiles.size})",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = if (s.isChinese) "记录客户/同事声纹 ID、爱好特征与跟进时间，兼容 WhisperX 说话人分离"
                                        else "Persistent VP-xxx speaker IDs, traits & follow-ups (WhisperX compatible)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { showAddSpeakerDialog = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("add_voiceprint_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (s.isChinese) "新建" else "Add", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        if (speakerProfiles.isEmpty()) {
                            Text(
                                text = if (s.isChinese) "暂无声纹档案。使用采集页「语音 Pin 速记」或在录音详情中点击说话人标签即可自动建档。"
                                else "No Voiceprint IDs yet. Use Voice-Pin on Capture or tap any speaker tag in a transcript to bind.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            speakerProfiles.take(10).forEach { spk ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = spk.voiceprintId,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                    color = VaultGold,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = spk.displayName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                if (spk.roleTag.isNotBlank()) {
                                                    Text(
                                                        text = "· ${spk.roleTag}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            if (spk.traitsAndHobbies.isNotBlank()) {
                                                Text(
                                                    text = (if (s.isChinese) "偏好：" else "Traits: ") + spk.traitsAndHobbies,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = VadEmerald
                                                )
                                            }
                                            if (spk.nextFollowUp.isNotBlank()) {
                                                Text(
                                                    text = (if (s.isChinese) "跟进：" else "Follow-up: ") + spk.nextFollowUp,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = VaultGold
                                                )
                                            }
                                            Text(
                                                text = "${spk.acousticSignature} · ${spk.encounterCount}x",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { onDeleteSpeakerProfile(spk.id) }) {
                                            Icon(
                                                imageVector = Icons.Filled.Delete,
                                                contentDescription = "Delete voiceprint",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Samsung / Android Call Recording SAF Integration
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, CallCyan.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = CallCyan)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(s.callSyncTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${s.typicalPathPrefix}${oemGuide.callRecordingPathHint}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CallCyan
                                )
                            }
                        }
                        Text(
                            text = s.callSyncDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onLinkCallFolder,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("workbench_link_call_folder_button")
                            ) {
                                Text(if (settings.callFolderUri.isBlank()) s.linkFolder else s.changeFolder)
                            }
                            Button(
                                onClick = if (settings.callFolderUri.isBlank()) onImportSingleCall else onScanCallFolder,
                                enabled = !isImportingCalls,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("workbench_scan_call_button")
                            ) {
                                if (isImportingCalls) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(if (settings.callFolderUri.isBlank()) s.pickCallFile else s.syncCallsNow)
                            }
                        }
                    }
                }
            }

            // 4. Local LAN Context API Server
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (lanServerState.isRunning) VadEmerald.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Filled.Computer,
                                    contentDescription = null,
                                    tint = if (lanServerState.isRunning) VadEmerald else CallCyan
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(s.lanApiTitle, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = s.lanApiSub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = lanServerState.isRunning,
                                onCheckedChange = { onToggleLanServer() },
                                modifier = Modifier.testTag("lan_server_switch")
                            )
                        }

                        if (lanServerState.isRunning) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = lanServerState.serverUrl,
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = VadEmerald,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "GET /api/context.json · POST /api/segments/{id}/whisperx · ${lanServerState.servedRequests} reqs",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(lanServerState.serverUrl))
                                            onCopyUrlNotice()
                                        },
                                        modifier = Modifier.testTag("copy_lan_url_button")
                                    ) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy LAN URL", tint = VadEmerald)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Device Keep-Alive Guide
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (oemGuide.isBatteryUnrestricted) VadEmerald.copy(alpha = 0.45f)
                        else VaultGold.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = if (oemGuide.isBatteryUnrestricted) VadEmerald else VaultGold
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("${s.keepAliveTitle} · ${oemGuide.brandTitle}", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (oemGuide.isBatteryUnrestricted) s.batteryUnrestricted else s.batteryOptimized,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (oemGuide.isBatteryUnrestricted) VadEmerald else VaultGold
                                )
                            }
                        }

                        oemGuide.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onOpenBatterySettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_battery_settings_button")
                            ) {
                                Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.batterySettingsBtn)
                            }
                            OutlinedButton(
                                onClick = onOpenAppSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_app_details_button")
                            ) {
                                Text(s.appInfoBtn)
                            }
                        }
                    }
                }
            }

            // 6. On-Device VAD & Audio Engine Parameters
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = VaultGold)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(s.vadEngineTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = s.pendingVadScan(pendingAnalysisCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(s.vadThresholdLabel, style = MaterialTheme.typography.bodyMedium)
                                Text("${settings.vadThresholdDb} dB", style = MaterialTheme.typography.labelMedium, color = VaultGold)
                            }
                            Slider(
                                value = settings.vadThresholdDb.toFloat(),
                                onValueChange = { onSetVadThresholdDb(it.roundToInt()) },
                                valueRange = -52f..-18f,
                                modifier = Modifier.testTag("vad_threshold_slider")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.batchVadCharging, style = MaterialTheme.typography.bodyLarge)
                                Text(s.batchVadChargingSub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = settings.analyzeOnlyWhenCharging,
                                onCheckedChange = onSetAnalyzeOnlyCharging,
                                modifier = Modifier.testTag("charging_only_switch")
                            )
                        }

                        OutlinedButton(
                            onClick = { onRunBatchAnalysis(true) },
                            enabled = !isAnalyzingBatch,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("run_batch_vad_button")
                        ) {
                            if (isAnalyzingBatch) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(s.analyzingVad)
                            } else {
                                Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(s.runVadNow)
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(s.retentionTitle, style = MaterialTheme.typography.titleMedium)
                        }

                        Text(s.bufferWindowLabel, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15, 30, 60).forEach { min ->
                                FilterChip(
                                    selected = settings.rollingWindowMinutes == min,
                                    onClick = { onSetRollingWindow(min) },
                                    label = { Text("${min}m") }
                                )
                            }
                        }

                        Text(s.sliceIntervalLabel, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 5, 10, 15).forEach { min ->
                                FilterChip(
                                    selected = settings.segmentDurationMinutes == min,
                                    onClick = { onSetSegmentMinutes(min) },
                                    label = { Text("${min}m") }
                                )
                            }
                        }

                        Text(s.allDayRetentionLabel, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(3, 7, 14, 30).forEach { days ->
                                FilterChip(
                                    selected = settings.allDayRetentionDays == days,
                                    onClick = { onSetAllDayDays(days) },
                                    label = { Text("${days}d") }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.wakeLockTitle, style = MaterialTheme.typography.bodyLarge)
                                Text(s.wakeLockSub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = settings.useWakeLock,
                                onCheckedChange = onSetWakeLock,
                                modifier = Modifier.testTag("wakelock_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.darkThemeTitle, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Switch(
                                checked = settings.darkTheme,
                                onCheckedChange = onSetDarkTheme,
                                modifier = Modifier.testTag("dark_theme_switch")
                            )
                        }
                    }
                }
            }

            // 7. On-Device Storage Summary
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(s.storageTitle, style = MaterialTheme.typography.titleMedium)
                        StorageRow(s.storagePinned, storageStats.pinnedBytes, "${storageStats.pinnedCount}")
                        StorageRow(s.storageBuffer, storageStats.bufferBytes, "${storageStats.totalSegments - storageStats.pinnedCount - storageStats.callCount}")
                        StorageRow(s.storageCalls, storageStats.callImportBytes, "${storageStats.callCount}")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        StorageRow(s.storageTotal, storageStats.totalBytes, "${storageStats.totalSegments}")

                        OutlinedButton(
                            onClick = onPurgeBuffer,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = GapRose),
                            border = BorderStroke(1.dp, GapRose.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("purge_buffer_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.clearBufferBtn)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showAddSpeakerDialog) {
        var name by remember { mutableStateOf("") }
        var role by remember { mutableStateOf(if (s.isChinese) "客户" else "Client") }
        var traits by remember { mutableStateOf("") }
        var followUp by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddSpeakerDialog = false },
            title = { Text(if (s.isChinese) "新建声纹 ID 档案" else "New Speaker Voiceprint ID") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (s.isChinese) "姓名 / 客户称呼（如：杭州王总）" else "Speaker / Client Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = role,
                        onValueChange = { role = it },
                        label = { Text(if (s.isChinese) "身份（如：VIP 客户 / 销售顾问 / 同事）" else "Role (e.g. VIP Client / Sales)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = traits,
                        onValueChange = { traits = it },
                        label = { Text(if (s.isChinese) "爱好与关键偏好" else "Hobbies & Preferences") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = followUp,
                        onValueChange = { followUp = it },
                        label = { Text(if (s.isChinese) "下次跟进计划" else "Next Follow-up") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddSpeakerProfile(name, role, traits, followUp)
                        showAddSpeakerDialog = false
                    },
                    enabled = name.isNotBlank()
                ) {
                    Text(s.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddSpeakerDialog = false }) { Text(s.cancel) }
            }
        )
    }
}

@Composable
private fun StorageRow(label: String, bytes: Long, countText: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = "${AudioCryptoUtil.formatBytes(bytes)} ($countText)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
