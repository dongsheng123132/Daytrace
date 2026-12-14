package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioCryptoUtil
import com.example.audio.PlaybackState
import com.example.data.AudioSegmentEntity
import com.example.data.LifeEventEntity
import com.example.data.LifeEventType
import com.example.data.LocationTrailEntity
import com.example.data.SourceType
import com.example.data.TimelineGapEntity
import com.example.ui.TimelineEntry
import com.example.ui.TimelineFilter
import com.example.ui.components.HonestDailyCoverageStrip
import com.example.ui.components.PlaybackWaveformBar
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AiIndigo
import com.example.ui.theme.CallCyan
import com.example.ui.theme.GapRose
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VadEmerald
import com.example.ui.theme.VaultGold
import java.util.Locale

@Composable
fun TimelineScreen(
    entries: List<TimelineEntry>,
    allSegments: List<AudioSegmentEntity>,
    allLocationTrails: List<LocationTrailEntity>,
    allGaps: List<TimelineGapEntity>,
    selectedFilter: TimelineFilter,
    searchQuery: String,
    playbackState: PlaybackState,
    transcribingSegmentId: Long?,
    isImportingCalls: Boolean,
    hasLinkedCallFolder: Boolean,
    onFilterChange: (TimelineFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onImportSingleCall: () -> Unit,
    onScanOrLinkCallFolder: () -> Unit,
    onLogGpsNow: () -> Unit,
    onTogglePlay: (AudioSegmentEntity) -> Unit,
    onSeek: (Long) -> Unit,
    onOpenDetail: (Long) -> Unit,
    onTranscribeWithAi: (Long) -> Unit,
    onDeleteLifeEvent: (Long) -> Unit,
    onDeleteLocationTrail: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.streamTitle, style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = s.streamSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onImportSingleCall,
                        enabled = !isImportingCalls,
                        modifier = Modifier.testTag("timeline_import_call_button")
                    ) {
                        if (isImportingCalls) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(16.dp), tint = CallCyan)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(s.importCall)
                    }
                }
            }

            // 24h Honest Coverage Ruler
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.coverageTitle, style = MaterialTheme.typography.titleMedium)
                            Text(s.coverageHint, style = MaterialTheme.typography.labelSmall, color = GapRose)
                        }
                        HonestDailyCoverageStrip(
                            segments = allSegments,
                            gaps = allGaps,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach { tick ->
                                Text(tick, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            LegendDot(s.legendVoice, VadEmerald)
                            LegendDot(s.legendPinned, VaultGold)
                            LegendDot(s.legendCalls, CallCyan)
                            LegendDot(s.legendGps, AiIndigo)
                            LegendDot(s.legendGaps, GapRose)
                        }
                    }
                }
            }

            // Today's Play Services Fused GPS Place Trail Summary Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = VadEmerald.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, VadEmerald.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gps_trail_summary_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Route, contentDescription = null, tint = VadEmerald, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(s.gpsTrailCardTitle, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = s.gpsTrailPointsCount(allLocationTrails.size),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VadEmerald
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onLogGpsNow,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("timeline_pin_gps_button")
                            ) {
                                Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(15.dp), tint = VadEmerald)
                                Spacer(Modifier.width(5.dp))
                                Text(s.logGpsNow, style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        if (allLocationTrails.isEmpty()) {
                            Text(
                                text = s.gpsTrailEmpty,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val trailChain = allLocationTrails
                                .take(6)
                                .reversed()
                                .map { pt ->
                                    val label = pt.placeName.ifBlank {
                                        String.format(Locale.US, "%.3f, %.3f", pt.latitude, pt.longitude)
                                    }
                                    "${AudioCryptoUtil.formatTimeOfDay(pt.timestampMs)} $label"
                                }
                                .joinToString("  →  ")
                            Text(
                                text = trailChain,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Samsung / Android Call Folder SAF Banner
            item {
                Surface(
                    onClick = onScanOrLinkCallFolder,
                    shape = RoundedCornerShape(14.dp),
                    color = CallCyan.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, CallCyan.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("timeline_scan_call_folder_card")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (hasLinkedCallFolder) Icons.Filled.Sync else Icons.Filled.FolderOpen,
                            contentDescription = stringResource(R.string.cd_import_call),
                            tint = CallCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasLinkedCallFolder) s.syncCallFolderTitle else s.linkCallFolderTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = s.syncCallFolderDesc,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text(s.searchPlaceholder) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("timeline_search_input")
                )
            }

            // Filters
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TimelineFilter.entries) { filter ->
                        val label = when (filter) {
                            TimelineFilter.ALL -> s.filterAll
                            TimelineFilter.VOICE -> s.filterVoice
                            TimelineFilter.CALLS -> s.filterCalls
                            TimelineFilter.GPS -> s.filterGps
                            TimelineFilter.LIFE -> s.filterLife
                            TimelineFilter.PINNED -> s.filterPinned
                            TimelineFilter.GAPS -> s.filterGaps
                        }
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { onFilterChange(filter) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            if (entries.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_timeline_empty_1795497101382),
                                contentDescription = stringResource(R.string.cd_timeline_empty),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(144.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Text(s.emptyStreamTitle, style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = s.emptyStreamDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(
                    items = entries,
                    key = { entry ->
                        when (entry) {
                            is TimelineEntry.Segment -> "seg_${entry.entity.id}"
                            is TimelineEntry.Event -> "ev_${entry.entity.id}"
                            is TimelineEntry.TrailPoint -> "gps_${entry.entity.id}"
                            is TimelineEntry.Gap -> "gap_${entry.entity.id}"
                        }
                    }
                ) { entry ->
                    when (entry) {
                        is TimelineEntry.Segment -> {
                            SegmentTimelineCard(
                                segment = entry.entity,
                                playbackState = playbackState,
                                isTranscribing = transcribingSegmentId == entry.entity.id,
                                onTogglePlay = { onTogglePlay(entry.entity) },
                                onSeek = onSeek,
                                onOpenDetail = { onOpenDetail(entry.entity.id) },
                                onTranscribeWithAi = { onTranscribeWithAi(entry.entity.id) }
                            )
                        }
                        is TimelineEntry.Event -> {
                            LifeEventCard(
                                event = entry.entity,
                                onDelete = { onDeleteLifeEvent(entry.entity.id) }
                            )
                        }
                        is TimelineEntry.TrailPoint -> {
                            LocationTrailCard(
                                trail = entry.entity,
                                onDelete = { onDeleteLocationTrail(entry.entity.id) }
                            )
                        }
                        is TimelineEntry.Gap -> {
                            GapTimelineCard(gap = entry.entity)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocationTrailCard(
    trail: LocationTrailEntity,
    onDelete: () -> Unit
) {
    val s = LocalAppStrings.current
    val coords = String.format(Locale.US, "%.4f, %.4f", trail.latitude, trail.longitude)
    val placeTitle = trail.placeName.ifBlank { coords }
    val sourceBadge = when (trail.source) {
        "MANUAL_PIN" -> if (s.isChinese) "手动定位" else "Pinned GPS"
        "CHECK_IN" -> if (s.isChinese) "打卡定位" else "Check-In GPS"
        else -> if (s.isChinese) "融合 GPS 轨迹" else "Fused GPS Trail"
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VadEmerald.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, VadEmerald.copy(alpha = 0.34f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gps_trail_card_${trail.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(VadEmerald.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.LocationOn, contentDescription = null, tint = VadEmerald, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = placeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = AudioCryptoUtil.formatTimeOfDay(trail.timestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = sourceBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = VadEmerald,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = coords + if (trail.accuracyMeters > 0f) " (±${trail.accuracyMeters.toInt()}m)" else "",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete GPS point",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SegmentTimelineCard(
    segment: AudioSegmentEntity,
    playbackState: PlaybackState,
    isTranscribing: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenDetail: () -> Unit,
    onTranscribeWithAi: () -> Unit
) {
    val s = LocalAppStrings.current
    val accent = when {
        segment.isSealed -> VaultGold
        segment.sourceType == SourceType.CALL_IMPORT -> CallCyan
        else -> VadEmerald
    }
    val typeLabel = when {
        segment.isSealed -> if (s.isChinese) "已标记 · ${segment.evidenceTag}" else "Pinned · ${segment.evidenceTag}"
        segment.sourceType == SourceType.CALL_IMPORT -> if (s.isChinese) "系统通话" else "Phone Call"
        segment.sourceType == SourceType.ALL_DAY -> if (s.isChinese) "全天语音" else "All-Day Voice"
        else -> if (s.isChinese) "语音切片" else "Voice Slice"
    }
    val isThisPlaying = playbackState.segmentId == segment.id && playbackState.isPlaying
    val isThisLoaded = playbackState.segmentId == segment.id
    val totalDur = (if (isThisLoaded && playbackState.durationMs > 0) playbackState.durationMs else segment.durationMs)
        .coerceAtLeast(1L)
    val progress = if (isThisLoaded) (playbackState.positionMs.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f) else 0f

    Surface(
        onClick = onOpenDetail,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (segment.isSealed) 1.5.dp else 1.dp,
            color = if (segment.isSealed) VaultGold.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timeline_segment_card_${segment.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(shape = RoundedCornerShape(6.dp), color = accent.copy(alpha = 0.16f)) {
                            Text(
                                text = typeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "${AudioCryptoUtil.formatTimeOfDay(segment.startTimeMs)} – ${AudioCryptoUtil.formatTimeOfDay(segment.endTimeMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = segment.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = onTranscribeWithAi,
                    enabled = !isTranscribing,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = AiIndigo
                    ),
                    modifier = Modifier.testTag("quick_ai_transcribe_${segment.id}")
                ) {
                    if (isTranscribing) {
                        CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = AiIndigo)
                    } else {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (segment.transcript.isBlank()) (if (s.isChinese) "AI 转写" else "AI") else (if (s.isChinese) "重分析" else "Re-AI"),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            if (segment.placeName.isNotBlank() || segment.peopleMet.isNotBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (segment.placeName.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = VadEmerald, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = segment.placeName,
                                style = MaterialTheme.typography.labelSmall,
                                color = VadEmerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (segment.peopleMet.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.People, contentDescription = null, tint = AiIndigo, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = segment.peopleMet,
                                style = MaterialTheme.typography.labelSmall,
                                color = AiIndigo,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f))
                        .testTag("play_segment_${segment.id}")
                ) {
                    Icon(
                        imageVector = if (isThisPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_pause),
                        tint = accent
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    PlaybackWaveformBar(
                        peaksCsv = segment.waveformPeaks,
                        progressFraction = progress,
                        accentColor = accent,
                        onSeekFraction = if (isThisLoaded) { frac -> onSeek((frac * totalDur).toLong()) } else null,
                        height = 28.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val speechWord = if (s.isChinese) "人声" else "Speech"
                        Text(
                            text = "${AudioCryptoUtil.formatDuration(segment.durationMs)} · $speechWord ${(segment.vadSpeechRatio * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = AudioCryptoUtil.formatBytes(segment.fileSizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val preview = segment.aiSummary.ifBlank { segment.transcript.ifBlank { segment.note } }
            if (preview.isNotBlank()) {
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LifeEventCard(
    event: LifeEventEntity,
    onDelete: () -> Unit
) {
    val s = LocalAppStrings.current
    val (icon, tint) = when (event.eventType) {
        LifeEventType.WAKE_UP -> Icons.Filled.WbSunny to VaultGold
        LifeEventType.SLEEP -> Icons.Filled.Bedtime to AiIndigo
        LifeEventType.MEETING_NOTE -> Icons.Filled.People to AiIndigo
        else -> Icons.Filled.LocationOn to VadEmerald
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tint.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.32f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("life_event_card_${event.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(event.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        text = AudioCryptoUtil.formatTimeOfDay(event.timestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val meta = buildList {
                    if (event.placeName.isNotBlank()) add("@ ${event.placeName}")
                    if (event.peopleMet.isNotBlank()) add(if (s.isChinese) "人物：${event.peopleMet}" else "With ${event.peopleMet}")
                    if (event.energyLevel != null) add(if (s.isChinese) "精力 ${event.energyLevel}/5" else "Energy ${event.energyLevel}/5")
                    if (event.stepsSnapshot != null && event.stepsSnapshot > 0) add("${event.stepsSnapshot} ${s.stepsUnit}")
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = tint)
                }
                if (event.detail.isNotBlank()) {
                    Text(event.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Remove check-in", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun GapTimelineCard(gap: TimelineGapEntity) {
    val s = LocalAppStrings.current
    val gapDuration = (gap.endTimeMs - gap.startTimeMs).coerceAtLeast(1000L)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, GapRose.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timeline_gap_card_${gap.id}")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = GapRose, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(s.gapTitle, style = MaterialTheme.typography.labelLarge, color = GapRose)
                    Text(AudioCryptoUtil.formatDuration(gapDuration), style = MaterialTheme.typography.labelSmall, color = GapRose)
                }
                Text(
                    text = "${AudioCryptoUtil.formatTimeOfDay(gap.startTimeMs)} – ${AudioCryptoUtil.formatTimeOfDay(gap.endTimeMs)} · ${gap.detail}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
