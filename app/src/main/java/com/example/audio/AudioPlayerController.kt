package com.example.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackState(
    val segmentId: Long? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorMessage: String? = null
)

class AudioPlayerController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    fun togglePlay(segmentId: Long, filePath: String) {
        val current = _playbackState.value
        if (current.segmentId == segmentId && mediaPlayer != null) {
            if (current.isPlaying) {
                pause()
            } else {
                resume()
            }
            return
        }
        playNew(segmentId, filePath, startPositionMs = 0L)
    }

    fun playAt(segmentId: Long, filePath: String, startPositionMs: Long) {
        val current = _playbackState.value
        if (current.segmentId == segmentId && mediaPlayer != null) {
            seekTo(startPositionMs)
            if (!current.isPlaying) {
                resume()
            }
            return
        }
        playNew(segmentId, filePath, startPositionMs = startPositionMs.coerceAtLeast(0L))
    }

    private fun playNew(segmentId: Long, filePath: String, startPositionMs: Long = 0L) {
        stop()
        val file = File(filePath)
        if (!file.exists()) {
            _playbackState.value = PlaybackState(errorMessage = "Audio file not found on device")
            return
        }
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(filePath)
                prepare()
                val clampedStart = startPositionMs.coerceIn(0L, duration.toLong().coerceAtLeast(0L))
                if (clampedStart > 0L) {
                    seekTo(clampedStart.toInt())
                }
                setOnCompletionListener {
                    progressJob?.cancel()
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = false,
                        positionMs = 0L
                    )
                }
                start()
            }
            mediaPlayer = mp
            val dur = mp.duration.toLong().coerceAtLeast(1L)
            _playbackState.value = PlaybackState(
                segmentId = segmentId,
                isPlaying = true,
                positionMs = startPositionMs.coerceIn(0L, dur),
                durationMs = dur
            )
            startProgressPolling()
        } catch (e: Exception) {
            stop()
            _playbackState.value = PlaybackState(errorMessage = "Playback failed: ${e.localizedMessage ?: "unsupported format"}")
        }
    }

    fun pause() {
        try {
            mediaPlayer?.pause()
        } catch (_: Exception) {
        }
        progressJob?.cancel()
        _playbackState.value = _playbackState.value.copy(isPlaying = false)
    }

    fun resume() {
        try {
            mediaPlayer?.start()
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
            startProgressPolling()
        } catch (_: Exception) {
            stop()
        }
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, mp.duration.toLong().coerceAtLeast(0L))
        try {
            mp.seekTo(clamped.toInt())
            _playbackState.value = _playbackState.value.copy(positionMs = clamped)
        } catch (_: Exception) {
        }
    }

    fun stop() {
        progressJob?.cancel()
        progressJob = null
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        _playbackState.value = PlaybackState()
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && mp.isPlaying) {
                    _playbackState.value = _playbackState.value.copy(
                        positionMs = mp.currentPosition.toLong(),
                        durationMs = mp.duration.toLong().coerceAtLeast(1L)
                    )
                }
                delay(120L)
            }
        }
    }
}
