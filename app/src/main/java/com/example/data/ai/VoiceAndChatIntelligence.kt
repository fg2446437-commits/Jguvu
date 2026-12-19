package com.example.data.ai

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.example.data.audio.VoskJsonParser
import com.example.data.audio.VoskModelManager
import com.example.data.audio.formatDurationMillis
import com.example.data.local.MessageEntity
import com.example.data.network.LanProtocol
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VoiceNoteAnalysisResult(
    val displayName: String,
    val durationFormatted: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val mimeType: String,
    val transcript: String?,
    val deepAnalysis: EnterpriseAnalysisResult?,
    val assistantSummary: String
)

data class ChatThreadIntelligenceReport(
    val chatTitle: String,
    val totalMessages: Int,
    val textCount: Int,
    val voiceCount: Int,
    val imageCount: Int,
    val fileCount: Int,
    val participants: List<String>,
    val analysis: EnterpriseAnalysisResult,
    val assistantSummary: String
)

object VoiceAndChatIntelligence {

    private const val TAG = "VoiceChatIntel"

    fun analyzeConversationMessages(
        chatTitle: String,
        messages: List<MessageEntity>,
        myDeviceName: String
    ): ChatThreadIntelligenceReport {
        val ordered = messages.sortedBy { it.timestamp }
        val textMsgs = ordered.filter { it.type == LanProtocol.MSG_TYPE_TEXT && it.content.isNotBlank() }
        val voiceCount = ordered.count { it.type == LanProtocol.MSG_TYPE_VOICE }
        val imageCount = ordered.count { it.type == LanProtocol.MSG_TYPE_IMAGE }
        val fileCount = ordered.count { it.type == LanProtocol.MSG_TYPE_FILE }

        val participants = ordered.map { msg ->
            if (msg.isOutgoing) myDeviceName.ifBlank { "أنت" } else msg.senderName.ifBlank { "عضو" }
        }.distinct()

        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
        val combinedBody = buildString {
            for (m in textMsgs.takeLast(120)) {
                val author = if (m.isOutgoing) myDeviceName.ifBlank { "أنت" } else m.senderName.ifBlank { "المرسل" }
                appendLine("$author (${timeFmt.format(Date(m.timestamp))}): ${m.content}")
            }
            if (voiceCount > 0) {
                appendLine("عدد الرسائل الصوتية في المحادثة: $voiceCount رسالة صوتية.")
            }
            if (fileCount > 0 || imageCount > 0) {
                appendLine("المرفقات المتبادلة: $imageCount صورة و$fileCount ملف.")
            }
        }

        val analysis = FieldAndEnterpriseAnalyzer.analyze(
            rawInput = combinedBody.ifBlank { "محادثة $chatTitle بدون رسائل نصية كافية" },
            overrideTitle = "ملخص محادثة: $chatTitle"
        )

        val formattedReport = buildString {
            appendLine("تحليل وتلخيص محادثة «$chatTitle» محلياً بدون إنترنت:")
            appendLine("• الإحصائيات: ${ordered.size} رسالة (${textMsgs.size} نصية، $voiceCount صوتية، $imageCount صورة، $fileCount ملف).")
            appendLine("• المشاركون: ${participants.joinToString("، ").ifBlank { myDeviceName }}")
            appendLine()
            append(analysis.formatAsAssistantReply())
        }

        return ChatThreadIntelligenceReport(
            chatTitle = chatTitle,
            totalMessages = ordered.size,
            textCount = textMsgs.size,
            voiceCount = voiceCount,
            imageCount = imageCount,
            fileCount = fileCount,
            participants = participants,
            analysis = analysis,
            assistantSummary = formattedReport
        )
    }

    fun analyzeVoiceMessage(
        context: Context,
        message: MessageEntity
    ): VoiceNoteAnalysisResult {
        val file = message.filePath?.let { File(it) }
        if (file == null || !file.exists()) {
            return VoiceNoteAnalysisResult(
                displayName = "رسالة صوتية (${message.senderName})",
                durationFormatted = message.content.ifBlank { "0:01" },
                durationMs = com.example.data.audio.parseDurationMillis(message.content),
                fileSizeBytes = message.fileSize ?: 0L,
                mimeType = message.mimeType ?: "audio/mp4",
                transcript = null,
                deepAnalysis = null,
                assistantSummary = "تعذّر الوصول لملف الرسالة الصوتية محلياً (${message.content})."
            )
        }
        return analyzeAudioFile(
            context = context,
            file = file,
            displayName = "رسالة صوتية من ${message.senderName}",
            mimeTypeHint = message.mimeType ?: "audio/mp4"
        )
    }

    fun analyzeAudioUri(
        context: Context,
        uri: Uri,
        displayName: String
    ): VoiceNoteAnalysisResult {
        val tempFile = File(context.cacheDir, "ai_audio_${System.currentTimeMillis()}_${displayName.replace('/', '_')}")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { out ->
                    input.copyTo(out)
                }
            } ?: return VoiceNoteAnalysisResult(
                displayName = displayName,
                durationFormatted = "0:00",
                durationMs = 0L,
                fileSizeBytes = 0L,
                mimeType = "audio/*",
                transcript = null,
                deepAnalysis = null,
                assistantSummary = "تعذر قراءة الملف الصوتي المختار ($displayName)."
            )
            analyzeAudioFile(
                context = context,
                file = tempFile,
                displayName = displayName,
                mimeTypeHint = context.contentResolver.getType(uri) ?: "audio/*"
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun analyzeAudioFile(
        context: Context,
        file: File,
        displayName: String,
        mimeTypeHint: String
    ): VoiceNoteAnalysisResult {
        var durationMs = 0L
        var detectedMime = mimeTypeHint
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            detectedMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?: mimeTypeHint
        } catch (e: Exception) {
            Log.w(TAG, "Audio metadata extraction warning: ${e.message}")
        } finally {
            runCatching { retriever.release() }
        }

        val durationLabel = if (durationMs > 0L) formatDurationMillis(durationMs) else "غير محددة"
        val modelManager = VoskModelManager(context)
        val hasVosk = modelManager.hasValidInstalledModel() ||
            (modelManager.hasBundledAssetModel() && runCatching {
                kotlinx.coroutines.runBlocking { modelManager.autoInstallFromAssetsIfPresent().isSuccess }
            }.getOrDefault(false))

        val transcript: String? = if (hasVosk) {
            transcribeAudioFileWithVosk(context, modelManager, file)
        } else {
            null
        }

        val deepAnalysis = transcript?.takeIf { it.isNotBlank() }?.let { txt ->
            FieldAndEnterpriseAnalyzer.analyze(txt, overrideTitle = "تفريغ وتحليل: $displayName")
        }

        val summaryText = buildString {
            appendLine("فحص الملف الصوتي: $displayName")
            appendLine("• المدة: $durationLabel | الحجم: ${file.length() / 1024} كيلوبايت | الصيغة: $detectedMime")
            if (!transcript.isNullOrBlank() && deepAnalysis != null) {
                appendLine()
                appendLine("النص المُفرّغ محلياً:")
                appendLine("«$transcript»")
                appendLine()
                append(deepAnalysis.formatAsAssistantReply())
            } else {
                appendLine()
                appendLine("• جاهز للتحليل المؤسسي والميداني: يمكنك تشغيل المقطع ثم الضغط على زر الميكروفون أو كتابة النقاط الأساسية لأقوم بتلخيصها واستخراج القرارات والمهام وتصديرها إلى Excel / Word / PDF فوراً.")
            }
        }

        return VoiceNoteAnalysisResult(
            displayName = displayName,
            durationFormatted = durationLabel,
            durationMs = durationMs,
            fileSizeBytes = file.length(),
            mimeType = detectedMime,
            transcript = transcript,
            deepAnalysis = deepAnalysis,
            assistantSummary = summaryText.trim()
        )
    }

    private fun transcribeAudioFileWithVosk(
        @Suppress("UNUSED_PARAMETER") context: Context,
        modelManager: VoskModelManager,
        audioFile: File
    ): String? {
        return runCatching {
            val pcm16k = decodeAudioTo16kMonoPcm(audioFile) ?: return null
            if (pcm16k.isEmpty()) return null

            LibVosk.setLogLevel(LogLevel.WARNINGS)
            val modelDir = modelManager.getModelDirectory()
            val resolvedRoot = VoskModelManager.resolveActualModelRoot(modelDir) ?: modelDir
            Model(resolvedRoot.absolutePath).use { model ->
                Recognizer(model, 16000.0f).use { recognizer ->
                    val sb = StringBuilder()
                    var offset = 0
                    val chunk = 4096
                    while (offset < pcm16k.size) {
                        val len = minOf(chunk, pcm16k.size - offset)
                        if (recognizer.acceptWaveForm(pcm16k.copyOfRange(offset, offset + len), len)) {
                            val partial = VoskJsonParser.parseText(recognizer.result)
                            if (partial.isNotBlank()) {
                                if (sb.isNotEmpty()) sb.append(' ')
                                sb.append(partial)
                            }
                        }
                        offset += len
                    }
                    val tail = VoskJsonParser.parseText(recognizer.finalResult)
                    if (tail.isNotBlank()) {
                        if (sb.isNotEmpty()) sb.append(' ')
                        sb.append(tail)
                    }
                    sb.toString().trim().takeIf { it.isNotBlank() }
                }
            }
        }.onFailure {
            Log.w(TAG, "Offline file Vosk transcription skipped: ${it.message}")
        }.getOrNull()
    }

    private fun decodeAudioTo16kMonoPcm(audioFile: File): ByteArray? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(audioFile.absolutePath)
            var audioTrackIdx = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIdx < 0 || trackFormat == null) return null
            extractor.selectTrack(audioTrackIdx)

            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return null
            val sampleRate = if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 16000
            val channelCount = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 1

            val codec = MediaCodec.createDecoderByType(mime)
            val pcmChunks = java.io.ByteArrayOutputStream()
            try {
                codec.configure(trackFormat, null, null, 0)
                codec.start()

                val bufferInfo = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false

                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx) ?: continue
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val rawBytes = ByteArray(bufferInfo.size)
                            outBuf.get(rawBytes)
                            val resampled = downsampleTo16kMono(rawBytes, sampleRate, channelCount)
                            pcmChunks.write(resampled)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
            pcmChunks.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun downsampleTo16kMono(pcm16Le: ByteArray, srcSampleRate: Int, channels: Int): ByteArray {
        val shortCount = pcm16Le.size / 2
        if (shortCount == 0) return ByteArray(0)
        val srcBuf = ByteBuffer.wrap(pcm16Le).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val ch = channels.coerceAtLeast(1)
        val frameCount = shortCount / ch
        if (frameCount == 0) return ByteArray(0)

        val mono = ShortArray(frameCount) { f ->
            var sum = 0
            for (c in 0 until ch) {
                sum += srcBuf.get(f * ch + c).toInt()
            }
            (sum / ch).toShort()
        }

        if (srcSampleRate == 16000) {
            val out = ByteBuffer.allocate(mono.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in mono) out.putShort(s)
            return out.array()
        }

        val targetLen = ((mono.size.toDouble() * 16000.0) / srcSampleRate.coerceAtLeast(8000)).toInt().coerceAtLeast(1)
        val out = ByteBuffer.allocate(targetLen * 2).order(ByteOrder.LITTLE_ENDIAN)
        val ratio = mono.size.toDouble() / targetLen.toDouble()
        for (i in 0 until targetLen) {
            val srcIdx = (i * ratio).toInt().coerceIn(0, mono.lastIndex)
            out.putShort(mono[srcIdx])
        }
        return out.array()
    }
}
