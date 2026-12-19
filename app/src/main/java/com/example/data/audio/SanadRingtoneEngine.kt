package com.example.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object ToneSourceMode {
    const val DEFAULT = "default"
    const val GENERATED = "generated"
    const val IMPORTED = "imported"
}

data class TonePresetOption(
    val key: String,
    val labelAr: String,
    val defaultPitchHz: Int,
    val defaultTempoBpm: Int
)

data class ImportedToneFile(
    val localFile: File,
    val displayName: String
)

data class CustomToneConfig(
    val isCallTone: Boolean,
    val enabled: Boolean,
    val sourceMode: String = ToneSourceMode.GENERATED,
    val presetKey: String,
    val pitchHz: Int,
    val tempoBpm: Int,
    val repeatCount: Int = 1,
    val customName: String = "",
    val wavPath: String? = null,
    val importedPath: String? = null,
    val importedName: String? = null
)

object SanadToneSynthesizer {

    const val SAMPLE_RATE = 22_050

    val CALL_PRESETS: List<TonePresetOption> = listOf(
        TonePresetOption("classic_ring", "رنين كلاسيكي متناغم", 587, 116),
        TonePresetOption("calm_chime", "نغمة هادئة صافية", 523, 98),
        TonePresetOption("urgent_pulse", "نبض سريع واضح", 698, 142),
        TonePresetOption("warm_bell", "جرس دافئ متوازن", 494, 106),
        TonePresetOption("clean_tone", "نغمة احترافية نقية", 659, 124)
    )

    val MESSAGE_PRESETS: List<TonePresetOption> = listOf(
        TonePresetOption("soft_drop", "قطرة ناعمة", 740, 124),
        TonePresetOption("double_chime", "رنّة مزدوجة لطيفة", 784, 132),
        TonePresetOption("quick_blip", "نبضة سريعة", 880, 148),
        TonePresetOption("crystal_ping", "إشارة كريستالية", 932, 118),
        TonePresetOption("warm_knock", "طرق هادئ", 554, 112)
    )

    fun presetsFor(isCallTone: Boolean): List<TonePresetOption> =
        if (isCallTone) CALL_PRESETS else MESSAGE_PRESETS

    fun presetLabel(key: String, isCallTone: Boolean): String =
        presetsFor(isCallTone).firstOrNull { it.key == key }?.labelAr
            ?: if (isCallTone) "رنين كلاسيكي متناغم" else "قطرة ناعمة"

    fun defaultConfig(isCallTone: Boolean): CustomToneConfig {
        val preset = presetsFor(isCallTone).first()
        return CustomToneConfig(
            isCallTone = isCallTone,
            enabled = false,
            sourceMode = ToneSourceMode.GENERATED,
            presetKey = preset.key,
            pitchHz = preset.defaultPitchHz,
            tempoBpm = preset.defaultTempoBpm,
            repeatCount = 1,
            customName = preset.labelAr,
            wavPath = null,
            importedPath = null,
            importedName = null
        )
    }

    fun synthesizeWavBytes(config: CustomToneConfig): ByteArray {
        val pcmSamples = synthesizePcmSamples(config)
        val pcmBytes = ByteArray(pcmSamples.size * 2)
        for (i in pcmSamples.indices) {
            val s = pcmSamples[i].toInt()
            pcmBytes[i * 2] = (s and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
        }
        val header = buildWavHeader(
            sampleRate = SAMPLE_RATE,
            channels = 1,
            bitsPerSample = 16,
            dataSize = pcmBytes.size.toLong()
        )
        return ByteArrayOutputStream(header.size + pcmBytes.size).apply {
            write(header)
            write(pcmBytes)
        }.toByteArray()
    }

    fun writeToneWavFile(destFile: File, config: CustomToneConfig): File {
        destFile.parentFile?.mkdirs()
        val bytes = synthesizeWavBytes(config)
        FileOutputStream(destFile).use { fos ->
            fos.write(bytes)
            fos.flush()
        }
        return destFile
    }

    fun synthesizePcmSamples(config: CustomToneConfig): ShortArray {
        val pitch = config.pitchHz.coerceIn(330, 1100).toDouble()
        val bpm = config.tempoBpm.coerceIn(70, 180).toDouble()
        val beatSec = 60.0 / bpm
        val repeats = if (config.isCallTone) 2 else config.repeatCount.coerceIn(1, 3)

        val segments = mutableListOf<DoubleArray>()
        if (config.isCallTone) {
            for (r in 0 until repeats) {
                when (config.presetKey) {
                    "calm_chime" -> {
                        segments += renderToneSegment(pitch, beatSec * 0.45, harmonicWeight = 0.24, decayRate = 4.5)
                        segments += renderSilence(beatSec * 0.06)
                        segments += renderToneSegment(pitch * 1.25, beatSec * 0.45, harmonicWeight = 0.24, decayRate = 4.5)
                        segments += renderSilence(beatSec * 0.06)
                        segments += renderToneSegment(pitch * 1.5, beatSec * 0.65, harmonicWeight = 0.20, decayRate = 3.8)
                    }
                    "urgent_pulse" -> {
                        repeat(3) { idx ->
                            val mult = if (idx % 2 == 0) 1.0 else 1.18
                            segments += renderToneSegment(pitch * mult, beatSec * 0.24, harmonicWeight = 0.30, decayRate = 5.5)
                            segments += renderSilence(beatSec * 0.08)
                        }
                    }
                    "warm_bell" -> {
                        segments += renderToneSegment(pitch, beatSec * 0.72, harmonicWeight = 0.32, decayRate = 5.2, shimmer = true)
                        segments += renderSilence(beatSec * 0.10)
                        segments += renderToneSegment(pitch * 1.334, beatSec * 0.80, harmonicWeight = 0.28, decayRate = 4.8, shimmer = true)
                    }
                    "clean_tone" -> {
                        segments += renderToneSegment(pitch, beatSec * 0.42, harmonicWeight = 0.14, decayRate = 2.6)
                        segments += renderSilence(beatSec * 0.08)
                        segments += renderToneSegment(pitch * 1.2, beatSec * 0.48, harmonicWeight = 0.14, decayRate = 2.6)
                    }
                    else -> {
                        segments += renderToneSegment(pitch, beatSec * 0.34, harmonicWeight = 0.22, decayRate = 3.2)
                        segments += renderSilence(beatSec * 0.05)
                        segments += renderToneSegment(pitch * 1.25, beatSec * 0.34, harmonicWeight = 0.22, decayRate = 3.2)
                        segments += renderSilence(beatSec * 0.08)
                        segments += renderToneSegment(pitch, beatSec * 0.34, harmonicWeight = 0.22, decayRate = 3.2)
                        segments += renderSilence(beatSec * 0.05)
                        segments += renderToneSegment(pitch * 1.25, beatSec * 0.42, harmonicWeight = 0.22, decayRate = 3.2)
                    }
                }
                segments += renderSilence(if (r < repeats - 1) beatSec * 0.45 else beatSec * 0.65)
            }
        } else {
            for (r in 0 until repeats) {
                when (config.presetKey) {
                    "double_chime" -> {
                        segments += renderToneSegment(pitch, beatSec * 0.22, harmonicWeight = 0.22, decayRate = 7.5)
                        segments += renderSilence(beatSec * 0.06)
                        segments += renderToneSegment(pitch * 1.26, beatSec * 0.34, harmonicWeight = 0.20, decayRate = 6.0)
                    }
                    "quick_blip" -> {
                        segments += renderToneSegment(pitch, beatSec * 0.18, harmonicWeight = 0.18, decayRate = 9.0, pitchGlide = 1.15)
                    }
                    "crystal_ping" -> {
                        segments += renderToneSegment(pitch, beatSec * 0.42, harmonicWeight = 0.34, decayRate = 6.5, shimmer = true)
                    }
                    "warm_knock" -> {
                        segments += renderToneSegment(pitch * 0.85, beatSec * 0.14, harmonicWeight = 0.16, decayRate = 11.0)
                        segments += renderSilence(beatSec * 0.08)
                        segments += renderToneSegment(pitch, beatSec * 0.18, harmonicWeight = 0.18, decayRate = 9.5)
                    }
                    else -> {
                        segments += renderToneSegment(pitch, beatSec * 0.28, harmonicWeight = 0.18, decayRate = 7.0, pitchGlide = 1.22)
                    }
                }
                if (r < repeats - 1) {
                    segments += renderSilence(beatSec * 0.22)
                }
            }
            segments += renderSilence(0.06)
        }

        val totalLen = segments.sumOf { it.size }.coerceAtLeast(1)
        val out = ShortArray(totalLen)
        var offset = 0
        for (seg in segments) {
            for (sample in seg) {
                val clamped = sample.coerceIn(-0.95, 0.95)
                out[offset++] = (clamped * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out
    }

    private fun renderToneSegment(
        freqHz: Double,
        durationSec: Double,
        harmonicWeight: Double = 0.20,
        decayRate: Double = 4.0,
        shimmer: Boolean = false,
        pitchGlide: Double = 1.0
    ): DoubleArray {
        val count = (durationSec * SAMPLE_RATE).toInt().coerceAtLeast(256)
        val attackSamples = (0.012 * SAMPLE_RATE).toInt().coerceIn(24, count / 3)
        val releaseSamples = (0.030 * SAMPLE_RATE).toInt().coerceIn(32, count / 2)
        val arr = DoubleArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count
            val instantFreq = freqHz * (1.0 + (pitchGlide - 1.0) * progress)
            phase += 2.0 * PI * instantFreq / SAMPLE_RATE

            val attackEnv = if (i < attackSamples) i.toDouble() / attackSamples else 1.0
            val releaseEnv = if (i >= count - releaseSamples) {
                (count - i).toDouble() / releaseSamples
            } else 1.0
            val decayEnv = exp(-decayRate * t)
            val env = attackEnv * releaseEnv * decayEnv

            var wave = sin(phase) + harmonicWeight * sin(phase * 2.0)
            if (shimmer) {
                wave += (harmonicWeight * 0.45) * sin(phase * 3.0)
            }
            arr[i] = wave * 0.56 * env
        }
        return arr
    }

    private fun renderSilence(durationSec: Double): DoubleArray {
        val count = (durationSec * SAMPLE_RATE).toInt().coerceAtLeast(1)
        return DoubleArray(count)
    }

    private fun buildWavHeader(
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
        dataSize: Long
    ): ByteArray {
        val totalDataLen = dataSize + 36L
        val byteRate = sampleRate * channels * bitsPerSample / 8L
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val header = ByteArray(44)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xff).toByte()
        header[5] = ((totalDataLen shr 8) and 0xff).toByte()
        header[6] = ((totalDataLen shr 16) and 0xff).toByte()
        header[7] = ((totalDataLen shr 24) and 0xff).toByte()
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        header[16] = 16; header[17] = 0; header[18] = 0; header[19] = 0
        header[20] = 1; header[21] = 0
        header[22] = channels.toByte(); header[23] = 0
        header[24] = (sampleRate and 0xff).toByte()
        header[25] = ((sampleRate shr 8) and 0xff).toByte()
        header[26] = ((sampleRate shr 16) and 0xff).toByte()
        header[27] = ((sampleRate shr 24) and 0xff).toByte()
        header[28] = (byteRate and 0xff).toByte()
        header[29] = ((byteRate shr 8) and 0xff).toByte()
        header[30] = ((byteRate shr 16) and 0xff).toByte()
        header[31] = ((byteRate shr 24) and 0xff).toByte()
        header[32] = (blockAlign.toInt() and 0xff).toByte()
        header[33] = ((blockAlign.toInt() shr 8) and 0xff).toByte()
        header[34] = bitsPerSample.toByte(); header[35] = 0
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        header[40] = (dataSize and 0xff).toByte()
        header[41] = ((dataSize shr 8) and 0xff).toByte()
        header[42] = ((dataSize shr 16) and 0xff).toByte()
        header[43] = ((dataSize shr 24) and 0xff).toByte()
        return header
    }
}

class SanadRingtoneEngine(private val context: Context) {

    private val ringtonesDir: File
        get() = File(context.filesDir, "custom_ringtones").apply { mkdirs() }

    private val audioManager: AudioManager? by lazy {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var previewAutoStopRunnable: Runnable? = null
    private var messageAutoStopRunnable: Runnable? = null

    private var previewPlayer: MediaPlayer? = null
    private var incomingCallPlayer: MediaPlayer? = null
    private var messageTonePlayer: MediaPlayer? = null

    @Volatile
    private var lastMessageTonePlayedAt: Long = 0L

    fun toneFileFor(isCallTone: Boolean): File {
        val fileName = if (isCallTone) "custom_call_ringtone.wav" else "custom_message_tone.wav"
        return File(ringtonesDir, fileName)
    }

    fun generateAndSaveTone(config: CustomToneConfig): File {
        val targetFile = toneFileFor(config.isCallTone)
        return SanadToneSynthesizer.writeToneWavFile(targetFile, config)
    }

    fun stageImportedAudioFromUri(uri: Uri, isCallTone: Boolean): ImportedToneFile? {
        val prefix = if (isCallTone) "staging_import_call_" else "staging_import_msg_"
        discardStagedImports(isCallTone)

        val resolver = context.contentResolver
        val rawName = resolveDisplayName(uri) ?: "نغمة_مستوردة"
        val mime = resolver.getType(uri)?.lowercase().orEmpty()
        val ext = resolveAudioExtension(rawName, mime)
        val cleanDisplayName = rawName.trim().ifBlank { "نغمة_مستوردة.$ext" }
        val stagedFile = File(ringtonesDir, "$prefix${System.currentTimeMillis()}.$ext")

        return runCatching {
            val input = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Cannot open audio stream")
            var totalBytes = 0L
            input.use { stream ->
                FileOutputStream(stagedFile).use { fos ->
                    val buf = ByteArray(16_384)
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_IMPORTED_AUDIO_BYTES) {
                            throw IllegalArgumentException("Audio file exceeds max size")
                        }
                        fos.write(buf, 0, read)
                    }
                    fos.flush()
                }
            }
            if (!stagedFile.exists() || stagedFile.length() < 64L) {
                stagedFile.delete()
                return null
            }

            // Verify Android MediaPlayer can actually decode this audio file offline
            val testPlayer = MediaPlayer()
            try {
                testPlayer.setDataSource(stagedFile.absolutePath)
                testPlayer.prepare()
            } finally {
                runCatching { testPlayer.release() }
            }

            ImportedToneFile(localFile = stagedFile, displayName = cleanDisplayName)
        }.onFailure { err ->
            Log.w(TAG, "Import audio staging failed: ${err.message}")
            runCatching { stagedFile.delete() }
        }.getOrNull()
    }

    fun commitStagedImport(sourcePath: String, isCallTone: Boolean): File? {
        val src = File(sourcePath)
        if (!src.exists() || !src.isFile || src.length() < 64L) return null

        val permPrefix = if (isCallTone) "imported_call_" else "imported_msg_"
        if (src.parentFile?.absolutePath == ringtonesDir.absolutePath && src.name.startsWith(permPrefix)) {
            discardStagedImports(isCallTone)
            return src
        }

        val ext = src.extension.lowercase().ifBlank { "mp3" }
        val dest = File(ringtonesDir, "$permPrefix${System.currentTimeMillis()}.$ext")
        return runCatching {
            src.copyTo(dest, overwrite = true)
            ringtonesDir.listFiles()?.forEach { child ->
                if (child.absolutePath != dest.absolutePath &&
                    (child.name.startsWith(permPrefix) || child.name.startsWith(if (isCallTone) "staging_import_call_" else "staging_import_msg_"))
                ) {
                    runCatching { child.delete() }
                }
            }
            dest
        }.getOrNull()
    }

    fun discardStagedImports(isCallTone: Boolean) {
        val prefix = if (isCallTone) "staging_import_call_" else "staging_import_msg_"
        runCatching {
            ringtonesDir.listFiles()?.forEach { child ->
                if (child.name.startsWith(prefix)) {
                    runCatching { child.delete() }
                }
            }
        }
    }

    fun deleteSavedTone(isCallTone: Boolean) {
        val file = toneFileFor(isCallTone)
        if (file.exists()) {
            runCatching { file.delete() }
        }
        val permPrefix = if (isCallTone) "imported_call_" else "imported_msg_"
        runCatching {
            ringtonesDir.listFiles()?.forEach { child ->
                if (child.name.startsWith(permPrefix)) {
                    runCatching { child.delete() }
                }
            }
        }
        discardStagedImports(isCallTone)
    }

    @Synchronized
    fun previewTone(config: CustomToneConfig, onFinished: () -> Unit = {}) {
        stopPreview()
        runCatching {
            val sourceFile = if (config.sourceMode == ToneSourceMode.IMPORTED) {
                val imported = config.importedPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                if (imported != null && imported.exists() && imported.length() > 64L) {
                    imported
                } else {
                    val previewFile = File(context.cacheDir, "sanad_tone_preview.wav")
                    SanadToneSynthesizer.writeToneWavFile(previewFile, config)
                }
            } else {
                val previewFile = File(context.cacheDir, "sanad_tone_preview.wav")
                SanadToneSynthesizer.writeToneWavFile(previewFile, config)
            }

            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(sourceFile.absolutePath)
                isLooping = false
                prepare()
                setOnCompletionListener {
                    stopPreview()
                    mainHandler.post { onFinished() }
                }
                setOnErrorListener { _, _, _ ->
                    stopPreview()
                    mainHandler.post { onFinished() }
                    true
                }
                start()
            }
            previewPlayer = player

            val capMs = if (config.sourceMode == ToneSourceMode.IMPORTED) 20_000L else 12_000L
            val stopper = Runnable {
                stopPreview()
                onFinished()
            }
            previewAutoStopRunnable = stopper
            mainHandler.postDelayed(stopper, capMs)
        }.onFailure { err ->
            Log.w(TAG, "Preview tone failed: ${err.message}")
            stopPreview()
            mainHandler.post { onFinished() }
        }
    }

    @Synchronized
    fun stopPreview() {
        previewAutoStopRunnable?.let { mainHandler.removeCallbacks(it) }
        previewAutoStopRunnable = null
        val mp = previewPlayer
        previewPlayer = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
    }

    @Synchronized
    fun startIncomingCallRingtone(config: CustomToneConfig) {
        stopIncomingCallRingtone()
        if (!config.enabled) return
        if (!isRingerAudible()) return

        runCatching {
            val audioFile = resolveOrBuildToneFile(config)
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(audioFile.absolutePath)
                isLooping = true
                setOnErrorListener { _, _, _ ->
                    stopIncomingCallRingtone()
                    true
                }
                prepare()
                start()
            }
            incomingCallPlayer = player
        }.onFailure { err ->
            Log.w(TAG, "Incoming call ringtone failed: ${err.message}")
            stopIncomingCallRingtone()
        }
    }

    @Synchronized
    fun stopIncomingCallRingtone() {
        val mp = incomingCallPlayer
        incomingCallPlayer = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
    }

    @Synchronized
    fun playIncomingMessageTone(config: CustomToneConfig) {
        if (!config.enabled) return
        if (!isRingerAudible()) return
        val now = System.currentTimeMillis()
        if (now - lastMessageTonePlayedAt < 700L) return
        lastMessageTonePlayedAt = now

        stopMessageTone()
        runCatching {
            val audioFile = resolveOrBuildToneFile(config)
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(audioFile.absolutePath)
                isLooping = false
                setOnCompletionListener {
                    stopMessageTone()
                }
                setOnErrorListener { _, _, _ ->
                    stopMessageTone()
                    true
                }
                prepare()
                start()
            }
            messageTonePlayer = player

            if (config.sourceMode == ToneSourceMode.IMPORTED) {
                val stopper = Runnable { stopMessageTone() }
                messageAutoStopRunnable = stopper
                mainHandler.postDelayed(stopper, 6_500L)
            }
        }.onFailure { err ->
            Log.w(TAG, "Incoming message tone failed: ${err.message}")
            stopMessageTone()
        }
    }

    @Synchronized
    private fun stopMessageTone() {
        messageAutoStopRunnable?.let { mainHandler.removeCallbacks(it) }
        messageAutoStopRunnable = null
        val mp = messageTonePlayer
        messageTonePlayer = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
    }

    private fun resolveOrBuildToneFile(config: CustomToneConfig): File {
        if (config.sourceMode == ToneSourceMode.IMPORTED) {
            val imported = config.importedPath?.takeIf { it.isNotBlank() }?.let { File(it) }
            if (imported != null && imported.exists() && imported.length() > 64L) {
                return imported
            }
        }
        val explicit = config.wavPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        if (explicit != null && explicit.exists() && explicit.length() > 44L) {
            return explicit
        }
        val defaultFile = toneFileFor(config.isCallTone)
        if (defaultFile.exists() && defaultFile.length() > 44L) {
            return defaultFile
        }
        return SanadToneSynthesizer.writeToneWavFile(defaultFile, config)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)?.trim()
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun resolveAudioExtension(fileName: String, mimeType: String): String {
        val extFromName = fileName.substringAfterLast('.', "").lowercase()
        if (extFromName in SUPPORTED_AUDIO_EXTENSIONS) {
            return extFromName
        }
        return when {
            mimeType.contains("mpeg") || mimeType.contains("mp3") -> "mp3"
            mimeType.contains("wav") -> "wav"
            mimeType.contains("ogg") -> "ogg"
            mimeType.contains("mp4") || mimeType.contains("m4a") || mimeType.contains("aac") -> "m4a"
            mimeType.contains("flac") -> "flac"
            mimeType.contains("opus") -> "opus"
            mimeType.contains("3gpp") -> "3gp"
            else -> "mp3"
        }
    }

    private fun isRingerAudible(): Boolean {
        val am = audioManager ?: return true
        return am.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }

    fun release() {
        stopPreview()
        stopIncomingCallRingtone()
        stopMessageTone()
    }

    companion object {
        private const val TAG = "SanadRingtoneEngine"
        private const val MAX_IMPORTED_AUDIO_BYTES = 25L * 1024L * 1024L
        private val SUPPORTED_AUDIO_EXTENSIONS = setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus", "amr", "3gp")
    }
}
