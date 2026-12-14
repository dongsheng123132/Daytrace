package com.example.audio

import android.media.MediaMetadataRetriever
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt

object AudioCryptoUtil {

    fun computeSha256(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buffer = ByteArray(8192)
            var bytesRead = fis.read(buffer)
            while (bytesRead != -1) {
                digest.update(buffer, 0, bytesRead)
                bytesRead = fis.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun shortHash(hash: String): String {
        if (hash.length <= 16) return hash.ifBlank { "待计算" }
        return "${hash.take(8)}…${hash.takeLast(8)}"
    }

    fun readAudioDurationMs(filePath: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun amplitudeToDb(maxAmplitude: Int): Float {
        if (maxAmplitude <= 1) return -60f
        val db = (20.0 * log10(maxAmplitude.toDouble() / 32767.0)).toFloat()
        return db.coerceIn(-60f, 0f)
    }

    fun dbToNormalized(db: Float): Float {
        return ((db + 60f) / 60f).coerceIn(0f, 1f)
    }

    fun encodeWaveformPeaks(peaks: List<Float>, targetBars: Int = 48): String {
        if (peaks.isEmpty()) return ""
        val sampled = if (peaks.size <= targetBars) {
            peaks
        } else {
            val step = peaks.size.toFloat() / targetBars
            List(targetBars) { idx ->
                val start = (idx * step).toInt().coerceIn(0, peaks.lastIndex)
                val end = (((idx + 1) * step).toInt()).coerceIn(start + 1, peaks.size)
                peaks.subList(start, end).maxOrNull() ?: 0f
            }
        }
        return sampled.joinToString(",") { (it.coerceIn(0f, 1f) * 100f).roundToInt().toString() }
    }

    fun decodeWaveformPeaks(csv: String): List<Float> {
        if (csv.isBlank()) return emptyList()
        return csv.split(",").mapNotNull { token ->
            token.trim().toFloatOrNull()?.let { (it / 100f).coerceIn(0.05f, 1f) }
        }
    }

    fun formatDuration(durationMs: Long): String {
        val totalSeconds = max(0L, durationMs / 1000L)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatTimeOfDay(timestampMs: Long): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(timestampMs))
    }

    fun formatDateTimeLocal(timestampMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(timestampMs))
    }

    fun formatDateTimeUtc(timestampMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(timestampMs))
    }

    fun formatDateHeading(timestampMs: Long): String {
        val sdf = SimpleDateFormat("MM月dd日 EEEE", Locale.CHINA)
        return sdf.format(Date(timestampMs))
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }
}
