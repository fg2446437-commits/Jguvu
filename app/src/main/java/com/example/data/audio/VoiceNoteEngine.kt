package com.example.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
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

class VoiceNoteRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    val voiceNotesDir: File
        get() = File(context.filesDir, "voice_notes").apply { mkdirs() }

    @Synchronized
    fun startRecording(): Boolean {
        cancelRecording()
        val file = File(voiceNotesDir, "voice_${System.currentTimeMillis()}.m4a")
        return runCatching {
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44_100)
                setAudioEncodingBitRate(64_000)
                setAudioChannels(1)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            outputFile = file
            startedAtMs = System.currentTimeMillis()
            true
        }.getOrElse { err ->
            Log.e(TAG, "Failed to start MediaRecorder: ${err.message}")
            runCatching { file.delete() }
            recorder = null
            outputFile = null
            false
        }
    }

    @Synchronized
    fun getNormalizedAmplitude(): Float {
        val mr = recorder ?: return 0f
        return runCatching {
            (mr.maxAmplitude / 18_000f).coerceIn(0f, 1f)
        }.getOrDefault(0f)
    }

    @Synchronized
    fun stopRecording(): Pair<File, Long>? {
        val mr = recorder ?: return null
        val file = outputFile
        val elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
        recorder = null
        outputFile = null

        val stoppedCleanly = runCatching {
            mr.stop()
            true
        }.getOrElse {
            Log.w(TAG, "MediaRecorder stop exception: ${it.message}")
            false
        }
        runCatching { mr.release() }

        if (!stoppedCleanly || file == null || !file.exists() || file.length() < 256L || elapsedMs < 450L) {
            runCatching { file?.delete() }
            return null
        }

        val verifiedDuration = extractAudioDurationMs(file).takeIf { it > 0L } ?: elapsedMs
        return file to verifiedDuration
    }

    @Synchronized
    fun cancelRecording() {
        val mr = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        if (mr != null) {
            runCatching { mr.stop() }
            runCatching { mr.release() }
        }
        if (file != null && file.exists()) {
            runCatching { file.delete() }
        }
    }

    companion object {
        private const val TAG = "VoiceNoteRecorder"
    }
}

class VoiceNotePlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _playingMessageId = MutableStateFlow<String?>(null)
    val playingMessageId: StateFlow<String?> = _playingMessageId.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    fun togglePlay(messageId: String, filePath: String, fallbackDurationMs: Long = 0L) {
        if (_playingMessageId.value == messageId && mediaPlayer != null) {
            val mp = mediaPlayer ?: return
            if (mp.isPlaying) {
                runCatching { mp.pause() }
                _isPlaying.value = false
                progressJob?.cancel()
            } else {
                runCatching { mp.start() }
                _isPlaying.value = true
                startProgressTicker()
            }
            return
        }

        stop()

        val file = File(filePath)
        if (!file.exists() || !file.isFile) return

        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    progressJob?.cancel()
                    _isPlaying.value = false
                    _positionMs.value = 0L
                    _playingMessageId.value = null
                    runCatching { release() }
                    if (mediaPlayer === this) {
                        mediaPlayer = null
                    }
                }
            }
            mediaPlayer = mp
            _playingMessageId.value = messageId
            val dur = mp.duration.toLong().takeIf { it > 0L } ?: fallbackDurationMs
            _durationMs.value = dur
            _positionMs.value = 0L
            mp.start()
            _isPlaying.value = true
            startProgressTicker()
        }.onFailure { err ->
            Log.e(TAG, "MediaPlayer failed on ${file.name}: ${err.message}")
            stop()
        }
    }

    fun seekTo(messageId: String, fraction: Float) {
        val mp = mediaPlayer ?: return
        if (_playingMessageId.value != messageId) return
        val dur = _durationMs.value
        if (dur <= 0L) return
        val targetMs = (fraction.coerceIn(0f, 1f) * dur).toInt()
        runCatching {
            mp.seekTo(targetMs)
            _positionMs.value = targetMs.toLong()
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && _isPlaying.value) {
                    runCatching {
                        _positionMs.value = mp.currentPosition.toLong().coerceAtLeast(0L)
                    }
                } else {
                    break
                }
                delay(60L)
            }
        }
    }

    fun stop() {
        progressJob?.cancel()
        progressJob = null
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.release() }
        }
        _playingMessageId.value = null
        _isPlaying.value = false
        _positionMs.value = 0L
        _durationMs.value = 0L
    }

    fun release() {
        stop()
    }

    companion object {
        private const val TAG = "VoiceNotePlayer"
    }
}

fun formatDurationMillis(durationMs: Long): String {
    val totalSec = ((durationMs + 400L) / 1000L).coerceAtLeast(1L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "$mins:${secs.toString().padStart(2, '0')}"
}

fun parseDurationMillis(formatted: String): Long {
    val parts = formatted.trim().split(":")
    if (parts.size != 2) return 0L
    val mins = parts[0].toLongOrNull() ?: return 0L
    val secs = parts[1].toLongOrNull() ?: return 0L
    return (mins * 60L + secs) * 1000L
}

fun extractAudioDurationMs(file: File): Long {
    if (!file.exists() || !file.isFile) return 0L
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.absolutePath)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull() ?: 0L
    } catch (_: Exception) {
        0L
    } finally {
        runCatching { retriever.release() }
    }
}
