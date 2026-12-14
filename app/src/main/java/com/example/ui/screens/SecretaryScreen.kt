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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AiBriefingEntity
import com.example.ui.AiBriefingUiState
import com.example.ui.SecretaryChatMessage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AiIndigo
import com.example.ui.theme.GapRose
import com.example.ui.theme.VadEmerald
import com.example.ui.theme.VaultGold

@Composable
fun SecretaryScreen(
    briefingState: AiBriefingUiState,
    pastBriefings: List<AiBriefingEntity>,
    chatMessages: List<SecretaryChatMessage>,
    voiceCount: Int,
    lifeEventCount: Int,
    gpsTrailCount: Int,
    speakerCount: Int,
    sessionSteps: Int,
    aiLookbackDays: Int,
    onSetLookbackDays: (Int) -> Unit,
    onGenerateBriefing: () -> Unit,
    onAskQuestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    var questionInput by rememberSaveable { mutableStateOf("") }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // AI Secretary Hero Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, AiIndigo.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(195.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(R.drawable.img_daytrace_ai_hero_1795499261419),
                            contentDescription = stringResource(R.string.cd_ai_hero),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Black.copy(alpha = 0.25f),
                                            Color(0xFF0B0F17).copy(alpha = 0.92f)
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = AiIndigo, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = s.secretaryTitle,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = s.secretaryStats(voiceCount, lifeEventCount, gpsTrailCount, sessionSteps) +
                                    if (s.isChinese) " · $speakerCount 位声纹" else " · $speakerCount voiceprints",
                                style = MaterialTheme.typography.labelMedium,
                                color = VadEmerald
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = onGenerateBriefing,
                                    enabled = briefingState !is AiBriefingUiState.Loading && briefingState !is AiBriefingUiState.Streaming,
                                    colors = ButtonDefaults.buttonColors(containerColor = AiIndigo),
                                    modifier = Modifier.testTag("generate_briefing_button")
                                ) {
                                    if (briefingState is AiBriefingUiState.Loading || briefingState is AiBriefingUiState.Streaming) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(s.synthesizingDay)
                                    } else {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(s.generateBriefing, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                Surface(
                                    onClick = { onSetLookbackDays(if (aiLookbackDays == 7) 30 else 7) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.White.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, VaultGold.copy(alpha = 0.7f)),
                                    modifier = Modifier.testTag("ai_lookback_toggle")
                                ) {
                                    Text(
                                        text = if (s.isChinese) "近 ${aiLookbackDays} 天" else "${aiLookbackDays}d",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = VaultGold,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Active Streaming / Result / Error Briefing Output
            when (briefingState) {
                AiBriefingUiState.Idle -> Unit
                AiBriefingUiState.Loading -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, AiIndigo.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = AiIndigo)
                                Spacer(Modifier.width(12.dp))
                                Text(s.loadingBriefing)
                            }
                        }
                    }
                }
                is AiBriefingUiState.Streaming -> {
                    item {
                        BriefingResultCard(
                            title = s.liveBriefingTitle,
                            badge = s.streamingBadge,
                            body = briefingState.text
                        )
                    }
                }
                is AiBriefingUiState.Success -> {
                    item {
                        BriefingResultCard(
                            title = s.savedBriefingTitle,
                            badge = s.savedLocallyBadge,
                            body = briefingState.text
                        )
                    }
                }
                is AiBriefingUiState.Error -> {
                    item {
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
                                Icon(Icons.Filled.Warning, contentDescription = null, tint = GapRose)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = briefingState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // Interactive Ask-My-Day Chat Section
            item {
                Text(s.askContextTitle, style = MaterialTheme.typography.titleLarge)
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(s.quickPrompts) { prompt ->
                        AssistChip(
                            onClick = { onAskQuestion(prompt) },
                            label = { Text(prompt) }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = questionInput,
                        onValueChange = { questionInput = it },
                        placeholder = { Text(s.askPlaceholder) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("secretary_chat_input")
                    )
                    IconButton(
                        onClick = {
                            if (questionInput.isNotBlank()) {
                                onAskQuestion(questionInput)
                                questionInput = ""
                            }
                        },
                        modifier = Modifier
                            .size(50.dp)
                            .background(AiIndigo, RoundedCornerShape(14.dp))
                            .testTag("secretary_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send to AI Secretary",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }

            // Chat messages
            items(chatMessages, key = { it.id }) { msg ->
                val bg = when {
                    msg.isError -> MaterialTheme.colorScheme.errorContainer
                    msg.isUser -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surface
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = bg,
                    border = BorderStroke(
                        1.dp,
                        if (msg.isUser) AiIndigo.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (msg.isUser) s.youLabel else s.aiLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (msg.isUser) AiIndigo else VadEmerald,
                            fontWeight = FontWeight.Bold
                        )
                        if (msg.text.isBlank() && msg.isStreaming) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AiIndigo)
                        } else {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (msg.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Saved Past Briefings
            if (pastBriefings.isNotEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = VaultGold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.pastBriefingsTitle, style = MaterialTheme.typography.titleMedium)
                    }
                }
                items(pastBriefings.take(5), key = { it.id }) { briefing ->
                    BriefingResultCard(
                        title = briefing.dateLabel,
                        badge = "${briefing.contextItemCount}",
                        body = briefing.content
                    )
                }
            }
        }
    }
}

@Composable
private fun BriefingResultCard(
    title: String,
    badge: String,
    body: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, AiIndigo.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = AiIndigo)
                Surface(shape = RoundedCornerShape(8.dp), color = AiIndigo.copy(alpha = 0.16f)) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = AiIndigo,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(text = body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
