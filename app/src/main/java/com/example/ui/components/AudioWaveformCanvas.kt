package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.audio.AudioCryptoUtil
import com.example.data.AudioSegmentEntity
import com.example.data.SourceType
import com.example.data.TimelineGapEntity
import com.example.ui.theme.CallCyan
import com.example.ui.theme.GapRose
import com.example.ui.theme.RecordCrimson
import com.example.ui.theme.SubtleOutline
import com.example.ui.theme.VadEmerald
import com.example.ui.theme.VaultGold
import java.util.Calendar

@Composable
fun LiveAcousticOscilloscope(
    amplitudes: List<Float>,
    vadThresholdDb: Int,
    isRecording: Boolean,
    isInterrupted: Boolean,
    modifier: Modifier = Modifier
) {
    val thresholdNormalized = AudioCryptoUtil.dbToNormalized(vadThresholdDb.toFloat())
    Canvas(modifier = modifier) {
        val barCount = amplitudes.size.coerceAtLeast(1)
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(2.dp.toPx())
        val centerY = size.height / 2f

        // Center baseline
        drawLine(
            color = SubtleOutline.copy(alpha = 0.5f),
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = 1.dp.toPx()
        )

        // VAD threshold reference line (mirrored top/bottom)
        val threshHalfHeight = (size.height * 0.44f) * thresholdNormalized
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
        drawLine(
            color = VaultGold.copy(alpha = 0.45f),
            start = Offset(0f, centerY - threshHalfHeight),
            end = Offset(size.width, centerY - threshHalfHeight),
            strokeWidth = 1.dp.toPx(),
            pathEffect = dashEffect
        )

        amplitudes.forEachIndexed { index, rawAmp ->
            val amp = rawAmp.coerceIn(0.05f, 1f)
            val barHalfHeight = (size.height * 0.45f) * amp
            val x = index * (barWidth + gap)
            val barColor = when {
                isInterrupted -> GapRose.copy(alpha = 0.45f)
                !isRecording -> SubtleOutline.copy(alpha = 0.55f)
                amp >= thresholdNormalized -> VadEmerald
                else -> RecordCrimson.copy(alpha = 0.55f)
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, centerY - barHalfHeight),
                size = Size(barWidth, (barHalfHeight * 2f).coerceAtLeast(3.dp.toPx())),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun PlaybackWaveformBar(
    peaksCsv: String,
    progressFraction: Float,
    accentColor: Color,
    onSeekFraction: ((Float) -> Unit)? = null,
    height: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val peaks = AudioCryptoUtil.decodeWaveformPeaks(peaksCsv).ifEmpty {
        List(36) { idx ->
            val wave = kotlin.math.sin(idx * 0.55).toFloat()
            (0.25f + kotlin.math.abs(wave) * 0.45f).coerceIn(0.15f, 0.85f)
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(
                if (onSeekFraction != null) {
                    Modifier.pointerInput(peaksCsv) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            onSeekFraction(frac)
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val count = peaks.size.coerceAtLeast(1)
        val gap = 2.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2.dp.toPx())
        val centerY = size.height / 2f

        peaks.forEachIndexed { i, amp ->
            val barFraction = i.toFloat() / count.toFloat()
            val played = barFraction <= progressFraction
            val barHeight = (size.height * 0.88f * amp.coerceIn(0.12f, 1f)).coerceAtLeast(3.dp.toPx())
            val x = i * (barWidth + gap)
            drawRoundRect(
                color = if (played) accentColor else SubtleOutline.copy(alpha = 0.65f),
                topLeft = Offset(x, centerY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

/**
 * 24-hour honest coverage strip: renders today's recorded buffers, sealed evidence, call imports,
 * and explicit interruption gaps on a 00:00–24:00 precision ruler.
 */
@Composable
fun HonestDailyCoverageStrip(
    segments: List<AudioSegmentEntity>,
    gaps: List<TimelineGapEntity>,
    modifier: Modifier = Modifier
) {
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val dayStartMs = cal.timeInMillis
    val dayDurationMs = 24L * 3600_000L
    val dayEndMs = dayStartMs + dayDurationMs
    val nowFraction = ((System.currentTimeMillis() - dayStartMs).toFloat() / dayDurationMs.toFloat())
        .coerceIn(0f, 1f)

    Canvas(modifier = modifier) {
        val trackHeight = 18.dp.toPx()
        val trackTop = 4.dp.toPx()

        // Background track
        drawRoundRect(
            color = SubtleOutline.copy(alpha = 0.35f),
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackHeight),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )

        // Hour ticks (0, 6, 12, 18, 24)
        for (h in 0..24 step 6) {
            val x = size.width * (h / 24f)
            drawLine(
                color = SubtleOutline.copy(alpha = 0.65f),
                start = Offset(x, trackTop + trackHeight + 2.dp.toPx()),
                end = Offset(x, trackTop + trackHeight + 7.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Draw today's audio segments
        segments.forEach { seg ->
            if (seg.endTimeMs >= dayStartMs && seg.startTimeMs <= dayEndMs) {
                val startFrac = ((seg.startTimeMs - dayStartMs).coerceAtLeast(0L).toFloat() / dayDurationMs)
                val endFrac = ((seg.endTimeMs - dayStartMs).coerceAtMost(dayDurationMs).toFloat() / dayDurationMs)
                val x = startFrac * size.width
                val w = ((endFrac - startFrac) * size.width).coerceAtLeast(3.dp.toPx())
                val color = when {
                    seg.isSealed -> VaultGold
                    seg.sourceType == SourceType.CALL_IMPORT -> CallCyan
                    else -> VadEmerald
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, trackTop),
                    size = Size(w, trackHeight),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
            }
        }

        // Draw explicit interruption gaps in crimson/rose so missing periods are always transparent
        gaps.forEach { gap ->
            if (gap.endTimeMs >= dayStartMs && gap.startTimeMs <= dayEndMs) {
                val startFrac = ((gap.startTimeMs - dayStartMs).coerceAtLeast(0L).toFloat() / dayDurationMs)
                val endFrac = ((gap.endTimeMs - dayStartMs).coerceAtMost(dayDurationMs).toFloat() / dayDurationMs)
                val x = startFrac * size.width
                val w = ((endFrac - startFrac) * size.width).coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    color = GapRose,
                    topLeft = Offset(x, trackTop),
                    size = Size(w, trackHeight),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }

        // Current time marker needle
        val nowX = nowFraction * size.width
        drawLine(
            color = Color.White,
            start = Offset(nowX, 0f),
            end = Offset(nowX, trackTop + trackHeight + 4.dp.toPx()),
            strokeWidth = 2.dp.toPx()
        )
    }
}
