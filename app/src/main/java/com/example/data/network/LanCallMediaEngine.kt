package com.example.data.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.util.Log
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.example.data.security.LanCryptoManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max

class LanCallMediaEngine(
    private val context: Context,
    private val cryptoManager: LanCryptoManager? = null,
    private val mediaQualityProvider: () -> String = { "high" },
    private val acceleratorProvider: () -> Pair<Boolean, String> = { true to "turbo" }
) {
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _remoteVideoFrame = MutableStateFlow<Bitmap?>(null)
    val remoteVideoFrame: StateFlow<Bitmap?> = _remoteVideoFrame.asStateFlow()

    private val isActiveSession = AtomicBoolean(false)
    private val isMutedFlag = AtomicBoolean(false)
    private val isCameraOffFlag = AtomicBoolean(false)
    private val isVideoCallFlag = AtomicBoolean(false)

    @Volatile
    private var activeCallId: String = ""

    @Volatile
    private var activeCallIdHash: Int = 0

    @Volatile
    private var remoteAddress: InetAddress? = null

    @Volatile
    private var remoteAudioPort: Int = LanProtocol.AUDIO_UDP_PORT

    @Volatile
    private var remoteVideoPort: Int = LanProtocol.VIDEO_UDP_PORT

    @Volatile
    private var sessionMediaKey: ByteArray? = null

    @Volatile
    private var activeRelayMediaSender: (suspend (mediaKind: String, seq: Int, payloadBase64: String, rotationDegrees: Int) -> Boolean)? = null

    @Volatile
    private var sessionStartedAtMs: Long = 0L

    @Volatile
    private var lastDirectUdpAudioRxAtMs: Long = 0L

    @Volatile
    private var lastDirectUdpVideoRxAtMs: Long = 0L

    @Volatile
    private var lastRelayVideoTxAtMs: Long = 0L

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    private val relayedAudioSeq = AtomicInteger(0)
    private val lastPlayedRelayedAudioSeq = AtomicInteger(-1)
    private val lastCompletedRelayedVideoSeq = AtomicInteger(-1)

    private data class RelayedMediaTxItem(
        val mediaKind: String,
        val seq: Int,
        val payloadBase64: String,
        val rotationDegrees: Int = 0
    )

    private var relayTxChannel: Channel<RelayedMediaTxItem>? = null
    private var relayTxJob: Job? = null

    private var audioSocket: DatagramSocket? = null
    private var videoSocket: DatagramSocket? = null
    private var audioTxJob: Job? = null
    private var audioRxJob: Job? = null
    private var videoRxJob: Job? = null

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var gainControl: AutomaticGainControl? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val audioManager: AudioManager? by lazy {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var audioFocusRequest: AudioFocusRequest? = null

    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraExecutor: ExecutorService? = null

    private val audioSeq = AtomicInteger(0)
    private val videoFrameId = AtomicInteger(0)

    @Volatile
    private var lastFrameEncodedMillis: Long = 0L

    private val recordingLock = Any()
    private var recordingFile: File? = null
    private var recordingStream: RandomAccessFile? = null
    private var recordingDataBytes: Long = 0L
    private val rxMixQueue = ConcurrentLinkedQueue<ByteArray>()

    private data class FrameAssembly(
        val totalChunks: Int,
        val createdAt: Long,
        val chunks: Array<ByteArray?>,
        var receivedCount: Int = 0
    )

    @Synchronized
    fun startSession(
        callId: String,
        peerIp: String,
        audioPort: Int,
        videoPort: Int,
        isVideoCall: Boolean,
        speakerOn: Boolean,
        mediaKey: ByteArray? = null,
        relayMediaSender: (suspend (mediaKind: String, seq: Int, payloadBase64: String, rotationDegrees: Int) -> Boolean)? = null
    ) {
        stopSession()

        val resolvedIp = if (peerIp.isNotBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(peerIp)) {
            runCatching { InetAddress.getByName(peerIp) }.getOrNull()
        } else {
            null
        }
        if (resolvedIp == null && relayMediaSender == null) {
            Log.e(TAG, "Cannot start media session: invalid peerIp=$peerIp and no relay fallback")
            return
        }

        activeCallId = callId
        activeCallIdHash = callId.hashCode()
        remoteAddress = resolvedIp
        remoteAudioPort = audioPort
        remoteVideoPort = videoPort
        sessionMediaKey = mediaKey?.copyOf()
        activeRelayMediaSender = relayMediaSender
        sessionStartedAtMs = System.currentTimeMillis()
        lastDirectUdpAudioRxAtMs = 0L
        lastDirectUdpVideoRxAtMs = 0L
        lastRelayVideoTxAtMs = 0L
        isVideoCallFlag.set(isVideoCall)
        isMutedFlag.set(false)
        isCameraOffFlag.set(!isVideoCall)
        audioSeq.set(0)
        videoFrameId.set(0)
        relayedAudioSeq.set(0)
        lastPlayedRelayedAudioSeq.set(-1)
        lastCompletedRelayedVideoSeq.set(-1)
        lastFrameEncodedMillis = 0L
        _remoteVideoFrame.value = null
        isActiveSession.set(true)

        startCallRecording()
        acquireLocks()
        configureAudioRouting(speakerOn)
        openMediaSockets()
        startRelayTxLoop()
        startAudioLoop()
        if (isVideoCall) {
            startVideoReceiveLoop()
        }
    }

    fun updateRemoteEndpoint(newPeerIp: String) {
        if (!isActiveSession.get()) return
        if (newPeerIp.isNotBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(newPeerIp)) {
            runCatching { InetAddress.getByName(newPeerIp) }.getOrNull()?.let { addr ->
                remoteAddress = addr
            }
        }
    }

    private fun startRelayTxLoop() {
        val sender = activeRelayMediaSender ?: return
        val ch = Channel<RelayedMediaTxItem>(
            capacity = 24,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        relayTxChannel = ch
        relayTxJob = engineScope.launch {
            for (item in ch) {
                if (!isActiveSession.get()) break
                runCatching {
                    sender(item.mediaKind, item.seq, item.payloadBase64, item.rotationDegrees)
                }
            }
        }
    }

    private fun shouldUseRelayAudioFallback(now: Long = System.currentTimeMillis()): Boolean {
        if (activeRelayMediaSender == null) return false
        if (remoteAddress == null) return true
        val elapsedSinceStart = now - sessionStartedAtMs
        val elapsedSinceUdpRx = if (lastDirectUdpAudioRxAtMs == 0L) elapsedSinceStart else (now - lastDirectUdpAudioRxAtMs)
        return elapsedSinceStart > 1_400L && elapsedSinceUdpRx > 2_500L
    }

    private fun shouldUseRelayVideoFallback(now: Long = System.currentTimeMillis()): Boolean {
        if (activeRelayMediaSender == null) return false
        if (remoteAddress == null) return true
        val elapsedSinceStart = now - sessionStartedAtMs
        val elapsedSinceUdpRx = if (lastDirectUdpVideoRxAtMs == 0L) elapsedSinceStart else (now - lastDirectUdpVideoRxAtMs)
        return elapsedSinceStart > 1_600L && elapsedSinceUdpRx > 3_000L
    }

    fun handleIncomingRelayedMedia(
        callId: String,
        mediaKind: String,
        seq: Int,
        payloadBase64: String
    ) {
        if (!isActiveSession.get() || activeCallId != callId) return
        val rawBytes = runCatching { Base64.decode(payloadBase64, Base64.NO_WRAP) }.getOrNull() ?: return
        if (rawBytes.isEmpty()) return

        when (mediaKind.uppercase()) {
            LanProtocol.CALL_TYPE_AUDIO -> {
                val prev = lastPlayedRelayedAudioSeq.get()
                if (prev >= 0 && seq <= prev && (prev - seq) < 40) return
                lastPlayedRelayedAudioSeq.set(seq)
                var offset = 0
                val track = activeAudioTrack
                while (offset < rawBytes.size && isActiveSession.get()) {
                    val len = minOf(AUDIO_FRAME_BYTES, rawBytes.size - offset)
                    val chunk = rawBytes.copyOfRange(offset, offset + len)
                    if (rxMixQueue.size < 16) {
                        rxMixQueue.offer(chunk)
                    } else {
                        appendMixedPcmToRecording(ByteArray(chunk.size), chunk)
                    }
                    runCatching { track?.write(chunk, 0, chunk.size) }
                    offset += len
                }
            }

            LanProtocol.CALL_TYPE_VIDEO -> {
                val prev = lastCompletedRelayedVideoSeq.get()
                if (prev >= 0 && seq <= prev && (prev - seq) < 20) return
                lastCompletedRelayedVideoSeq.set(seq)
                val decoded = runCatching { BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) }.getOrNull()
                if (decoded != null) {
                    _remoteVideoFrame.value = decoded
                }
            }
        }
    }

    @Synchronized
    fun stopSession(): File? {
        val wasActive = isActiveSession.getAndSet(false)
        activeCallId = ""
        activeCallIdHash = 0
        remoteAddress = null
        sessionMediaKey = null
        activeRelayMediaSender = null
        activeAudioTrack = null

        relayTxJob?.cancel()
        relayTxChannel?.close()
        relayTxJob = null
        relayTxChannel = null

        audioTxJob?.cancel()
        audioRxJob?.cancel()
        videoRxJob?.cancel()
        audioTxJob = null
        audioRxJob = null
        videoRxJob = null

        runCatching { audioSocket?.close() }
        runCatching { videoSocket?.close() }
        audioSocket = null
        videoSocket = null

        releaseAudioHardware()
        unbindCamera()
        _remoteVideoFrame.value = null

        val savedRecording = stopAndFinalizeCallRecording()

        if (wasActive) {
            restoreAudioRouting()
            releaseLocks()
        } else {
            releaseLocks()
        }
        return savedRecording
    }

    fun setMuted(muted: Boolean) {
        isMutedFlag.set(muted)
    }

    fun setCameraOff(cameraOff: Boolean) {
        isCameraOffFlag.set(cameraOff)
        if (cameraOff) {
            unbindCamera()
        }
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetType = if (enabled) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } else {
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                val device = am.availableCommunicationDevices.firstOrNull { it.type == targetType }
                if (device != null) {
                    am.setCommunicationDevice(device)
                } else {
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = enabled
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = enabled
            }
        }
    }

    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        isFrontCamera: Boolean,
        isCameraOff: Boolean
    ) {
        if (!isActiveSession.get() || !isVideoCallFlag.get() || isCameraOff) {
            unbindCamera()
            return
        }
        val hasCameraPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCameraPerm) return

        val mainExecutor = ContextCompat.getMainExecutor(context)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                cameraProvider = provider
                if (!isActiveSession.get() || isCameraOffFlag.get()) {
                    provider.unbindAll()
                    return@runCatching
                }

                val selector = if (isFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                val preview = Preview.Builder()
                    .build()
                    .also { it.surfaceProvider = previewView.surfaceProvider }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                val executor = cameraExecutor ?: Executors.newSingleThreadExecutor().also {
                    cameraExecutor = it
                }

                analysis.setAnalyzer(executor) { imageProxy ->
                    processAndSendVideoFrame(imageProxy)
                }

                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            }.onFailure {
                Log.w(TAG, "Failed binding CameraX for video call: ${it.message}")
            }
        }, mainExecutor)
    }

    fun unbindCamera() {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val provider = cameraProvider
        if (provider != null) {
            mainExecutor.execute {
                runCatching { provider.unbindAll() }
            }
        }
        cameraExecutor?.shutdownNow()
        cameraExecutor = null
    }

    private fun processAndSendVideoFrame(imageProxy: ImageProxy) {
        try {
            if (!isActiveSession.get() || !isVideoCallFlag.get() || isCameraOffFlag.get()) return
            val targetIp = remoteAddress
            val socket = videoSocket
            val relayChannel = relayTxChannel
            if ((targetIp == null || socket == null) && relayChannel == null) return

            val isBalancedQuality = mediaQualityProvider() == "balanced"
            val (accelEnabled, accelLevel) = acceleratorProvider()
            val (frameIntervalMs, maxEdgePx, jpegQuality) = when {
                accelEnabled && accelLevel == "turbo" && !isBalancedQuality -> Triple(
                    VIDEO_TURBO_FRAME_INTERVAL_MS,
                    VIDEO_TURBO_MAX_DIMENSION_PX,
                    VIDEO_TURBO_JPEG_QUALITY
                )
                accelEnabled && accelLevel == "turbo" && isBalancedQuality -> Triple(
                    VIDEO_BALANCED_ACCEL_INTERVAL_MS,
                    VIDEO_BALANCED_ACCEL_DIMENSION_PX,
                    VIDEO_BALANCED_ACCEL_JPEG_QUALITY
                )
                accelEnabled && accelLevel == "balanced" -> Triple(
                    VIDEO_BALANCED_ACCEL_INTERVAL_MS,
                    VIDEO_BALANCED_ACCEL_DIMENSION_PX,
                    VIDEO_BALANCED_ACCEL_JPEG_QUALITY
                )
                !isBalancedQuality -> Triple(
                    VIDEO_FRAME_INTERVAL_MS,
                    VIDEO_MAX_DIMENSION_PX,
                    VIDEO_JPEG_QUALITY
                )
                else -> Triple(
                    VIDEO_BALANCED_FRAME_INTERVAL_MS,
                    VIDEO_BALANCED_MAX_DIMENSION_PX,
                    VIDEO_BALANCED_JPEG_QUALITY
                )
            }

            val now = System.currentTimeMillis()
            if (now - lastFrameEncodedMillis < frameIntervalMs) return
            lastFrameEncodedMillis = now

            val rawBitmap = imageProxy.toBitmap()
            val rotated = rotateAndScaleBitmap(
                source = rawBitmap,
                rotationDegrees = imageProxy.imageInfo.rotationDegrees,
                maxEdge = maxEdgePx
            )
            if (rotated !== rawBitmap) {
                rawBitmap.recycle()
            }

            val baos = ByteArrayOutputStream()
            rotated.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
            val rawJpegBytes = baos.toByteArray()

            // Throttled compact JPEG for relay/isolation fallback if needed
            if (relayChannel != null && shouldUseRelayVideoFallback(now) &&
                now - lastRelayVideoTxAtMs >= RELAY_VIDEO_INTERVAL_MS
            ) {
                lastRelayVideoTxAtMs = now
                val compactScale = rotateAndScaleBitmap(rotated, 0, 280)
                val relayBaos = ByteArrayOutputStream()
                compactScale.compress(Bitmap.CompressFormat.JPEG, 44, relayBaos)
                if (compactScale !== rotated) compactScale.recycle()
                val relayJpeg = relayBaos.toByteArray()
                if (relayJpeg.isNotEmpty()) {
                    val fId = videoFrameId.incrementAndGet()
                    relayChannel.trySend(
                        RelayedMediaTxItem(
                            mediaKind = LanProtocol.CALL_TYPE_VIDEO,
                            seq = fId,
                            payloadBase64 = Base64.encodeToString(relayJpeg, Base64.NO_WRAP)
                        )
                    )
                }
            }
            rotated.recycle()

            if (rawJpegBytes.isEmpty() || targetIp == null || socket == null) return

            val chunkSize = LanProtocol.MAX_VIDEO_CHUNK_BYTES
            val frameId = videoFrameId.incrementAndGet()
            val callHash = activeCallIdHash
            val key = sessionMediaKey
            val crypto = cryptoManager
            val wireBytes = if (key != null && crypto != null) {
                crypto.encryptAesGcm(
                    keyBytes = key,
                    plaintext = rawJpegBytes,
                    aad = "vid:$callHash:$frameId".toByteArray(Charsets.UTF_8)
                )
            } else {
                rawJpegBytes
            }

            val totalChunks = (wireBytes.size + chunkSize - 1) / chunkSize
            var offset = 0
            for (chunkIndex in 0 until totalChunks) {
                val len = minOf(chunkSize, wireBytes.size - offset)
                val packetBytes = LanProtocol.encodeVideoChunkPacket(
                    callIdHash = callHash,
                    frameId = frameId,
                    chunkIndex = chunkIndex,
                    totalChunks = totalChunks,
                    rotationDegrees = 0,
                    chunkBytes = wireBytes,
                    offset = offset,
                    length = len
                )
                val udpPacket = DatagramPacket(
                    packetBytes,
                    packetBytes.size,
                    targetIp,
                    remoteVideoPort
                )
                runCatching { socket.send(udpPacket) }
                offset += len
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Video frame encode/send error: ${t.message}")
        } finally {
            imageProxy.close()
        }
    }

    private fun openMediaSockets() {
        runCatching {
            audioSocket = DatagramSocket(null).apply {
                reuseAddress = true
                soTimeout = 350
                receiveBufferSize = 128 * 1024
                sendBufferSize = 128 * 1024
                trafficClass = 0xB8 // DSCP EF low-latency voice
                bind(InetSocketAddress(LanProtocol.AUDIO_UDP_PORT))
            }
        }.onFailure {
            Log.e(TAG, "Failed opening audio UDP socket on ${LanProtocol.AUDIO_UDP_PORT}: ${it.message}")
        }

        runCatching {
            videoSocket = DatagramSocket(null).apply {
                reuseAddress = true
                soTimeout = 350
                receiveBufferSize = 1024 * 1024
                sendBufferSize = 512 * 1024
                trafficClass = 0x88 // DSCP AF41 smooth video streaming
                bind(InetSocketAddress(LanProtocol.VIDEO_UDP_PORT))
            }
        }.onFailure {
            Log.e(TAG, "Failed opening video UDP socket on ${LanProtocol.VIDEO_UDP_PORT}: ${it.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioLoop() {
        val hasMicPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val (accelEnabled, _) = acceleratorProvider()

        if (hasMicPerm) {
            audioTxJob = engineScope.launch {
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
                val minRecBuf = AudioRecord.getMinBufferSize(
                    AUDIO_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val multiplier = if (accelEnabled) 2 else 4
                val bufSize = maxOf(minRecBuf, AUDIO_FRAME_BYTES * multiplier)
                val recorder = runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                        AUDIO_SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize
                    )
                }.getOrNull()

                if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder?.release()
                    Log.w(TAG, "AudioRecord failed to initialize")
                    return@launch
                }

                if (!isActive || !isActiveSession.get()) {
                    runCatching { recorder.release() }
                    return@launch
                }

                audioRecord = recorder
                runCatching {
                    if (AcousticEchoCanceler.isAvailable()) {
                        echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                            enabled = true
                        }
                    }
                    if (NoiseSuppressor.isAvailable()) {
                        noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                            enabled = true
                        }
                    }
                    if (AutomaticGainControl.isAvailable()) {
                        gainControl = AutomaticGainControl.create(recorder.audioSessionId)?.apply {
                            enabled = true
                        }
                    }
                }

                val pcmBuffer = ByteArray(AUDIO_FRAME_BYTES)
                val relayBatchBuffer = ByteArrayOutputStream(AUDIO_FRAME_BYTES * RELAY_AUDIO_BATCH_FRAMES)
                var relayBatchCount = 0
                try {
                    runCatching { recorder.startRecording() }

                    while (isActive && isActiveSession.get()) {
                        val read = runCatching {
                            recorder.read(pcmBuffer, 0, pcmBuffer.size)
                        }.getOrDefault(-1)

                        if (read > 0) {
                            val rawPcm = if (read == pcmBuffer.size) pcmBuffer else pcmBuffer.copyOf(read)
                            // Record local + any queued remote audio into WAV
                            val localForMix = if (isMutedFlag.get()) ByteArray(rawPcm.size) else rawPcm
                            val remoteFrame = rxMixQueue.poll()
                            appendMixedPcmToRecording(localForMix, remoteFrame)

                            if (!isMutedFlag.get()) {
                                val targetIp = remoteAddress
                                val socket = audioSocket
                                if (targetIp != null && socket != null) {
                                    val seq = audioSeq.incrementAndGet()
                                    val key = sessionMediaKey
                                    val crypto = cryptoManager
                                    val wirePcm = if (key != null && crypto != null) {
                                        crypto.encryptAesGcm(
                                            keyBytes = key,
                                            plaintext = rawPcm,
                                            aad = "aud:$activeCallIdHash:$seq".toByteArray(Charsets.UTF_8)
                                        )
                                    } else {
                                        rawPcm
                                    }
                                    val payload = LanProtocol.encodeAudioUdpPacket(
                                        callIdHash = activeCallIdHash,
                                        sequenceNumber = seq,
                                        pcmBytes = wirePcm,
                                        length = wirePcm.size
                                    )
                                    runCatching {
                                        socket.send(
                                            DatagramPacket(payload, payload.size, targetIp, remoteAudioPort)
                                        )
                                    }
                                }

                                val relayCh = relayTxChannel
                                if (relayCh != null && shouldUseRelayAudioFallback()) {
                                    relayBatchBuffer.write(rawPcm)
                                    relayBatchCount++
                                    if (relayBatchCount >= RELAY_AUDIO_BATCH_FRAMES) {
                                        val batched = relayBatchBuffer.toByteArray()
                                        relayBatchBuffer.reset()
                                        relayBatchCount = 0
                                        val rSeq = relayedAudioSeq.incrementAndGet()
                                        relayCh.trySend(
                                            RelayedMediaTxItem(
                                                mediaKind = LanProtocol.CALL_TYPE_AUDIO,
                                                seq = rSeq,
                                                payloadBase64 = Base64.encodeToString(batched, Base64.NO_WRAP)
                                            )
                                        )
                                    }
                                } else if (relayBatchCount > 0) {
                                    relayBatchBuffer.reset()
                                    relayBatchCount = 0
                                }
                            }
                        }
                    }
                } finally {
                    runCatching { recorder.stop() }
                    runCatching { recorder.release() }
                    if (audioRecord === recorder) {
                        audioRecord = null
                    }
                }
            }
        }

        audioRxJob = engineScope.launch {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            val minTrackBuf = AudioTrack.getMinBufferSize(
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val rxMultiplier = if (accelEnabled) 3 else 4
            val trackBufSize = maxOf(minTrackBuf, AUDIO_FRAME_BYTES * rxMultiplier)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(AUDIO_SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(trackBufSize)
                    .apply {
                        if (accelEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                        }
                    }
                    .build()
            }.getOrNull()

            if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                track?.release()
                Log.w(TAG, "AudioTrack failed to initialize")
                return@launch
            }
            if (!isActive || !isActiveSession.get()) {
                runCatching { track.release() }
                return@launch
            }
            audioTrack = track
            activeAudioTrack = track
            val rxBuffer = ByteArray(2048)
            var lastPlayedSeq = -1
            try {
                runCatching { track.play() }

                while (isActive && isActiveSession.get()) {
                    val socket = audioSocket ?: break
                    val datagram = DatagramPacket(rxBuffer, rxBuffer.size)
                    try {
                        socket.receive(datagram)
                        val decoded = LanProtocol.decodeAudioUdpPacket(datagram.data, datagram.length) ?: continue
                        if (decoded.callIdHash != activeCallIdHash) continue
                        // Drop out-of-order stale audio frames; allow sequence reset if huge gap
                        if (lastPlayedSeq >= 0 && decoded.sequenceNumber <= lastPlayedSeq &&
                            (lastPlayedSeq - decoded.sequenceNumber) < 50
                        ) {
                            continue
                        }
                        lastPlayedSeq = decoded.sequenceNumber
                        lastDirectUdpAudioRxAtMs = System.currentTimeMillis()
                        val key = sessionMediaKey
                        val crypto = cryptoManager
                        val pcmToPlay = if (key != null && crypto != null) {
                            crypto.decryptAesGcm(
                                keyBytes = key,
                                ivAndCiphertext = decoded.pcmBytes,
                                aad = "aud:$activeCallIdHash:${decoded.sequenceNumber}".toByteArray(Charsets.UTF_8)
                            ) ?: continue
                        } else {
                            decoded.pcmBytes
                        }
                        if (rxMixQueue.size < 12) {
                            rxMixQueue.offer(pcmToPlay.copyOf())
                        } else {
                            // If TX recorder isn't draining (e.g. missing mic permission), write RX directly
                            appendMixedPcmToRecording(ByteArray(pcmToPlay.size), pcmToPlay)
                        }
                        track.write(pcmToPlay, 0, pcmToPlay.size)
                    } catch (_: SocketTimeoutException) {
                        // Check loop condition
                    } catch (e: Exception) {
                        if (isActiveSession.get()) {
                            Log.w(TAG, "Audio UDP receive error: ${e.message}")
                        }
                    }
                }
            } finally {
                runCatching { track.pause() }
                runCatching { track.flush() }
                runCatching { track.release() }
                if (audioTrack === track) {
                    audioTrack = null
                }
            }
        }
    }

    private fun startVideoReceiveLoop() {
        videoRxJob = engineScope.launch {
            val rxBuffer = ByteArray(2048)
            val assemblies = ConcurrentHashMap<Int, FrameAssembly>()
            var lastCompletedFrameId = -1
            var latestSeenFrameId = -1

            while (isActive && isActiveSession.get()) {
                val socket = videoSocket ?: break
                val datagram = DatagramPacket(rxBuffer, rxBuffer.size)
                try {
                    socket.receive(datagram)
                    val packet = LanProtocol.decodeVideoChunkPacket(datagram.data, datagram.length) ?: continue
                    if (packet.callIdHash != activeCallIdHash || packet.totalChunks > 256) continue

                    // Live Stream Rule: Skip any chunks belonging to already-passed frames
                    if (packet.frameId <= lastCompletedFrameId) {
                        continue
                    }

                    if (packet.frameId > latestSeenFrameId) {
                        latestSeenFrameId = packet.frameId
                        // Drop stale incomplete frames older than 2 frames behind latest
                        val cutoff = latestSeenFrameId - 2
                        assemblies.keys.filter { it < cutoff }.forEach { assemblies.remove(it) }
                    }

                    val assembly = assemblies.getOrPut(packet.frameId) {
                        FrameAssembly(
                            totalChunks = packet.totalChunks,
                            createdAt = System.currentTimeMillis(),
                            chunks = arrayOfNulls(packet.totalChunks)
                        )
                    }

                    if (assembly.totalChunks != packet.totalChunks) {
                        assemblies.remove(packet.frameId)
                        continue
                    }

                    if (assembly.chunks[packet.chunkIndex] == null) {
                        assembly.chunks[packet.chunkIndex] = packet.chunkBytes
                        assembly.receivedCount++
                    }

                    if (assembly.receivedCount >= assembly.totalChunks) {
                        assemblies.remove(packet.frameId)
                        // Also drop any older incomplete frames
                        assemblies.keys.filter { it < packet.frameId }.forEach { assemblies.remove(it) }
                        lastCompletedFrameId = max(lastCompletedFrameId, packet.frameId)

                        val totalSize = assembly.chunks.sumOf { it?.size ?: 0 }
                        if (totalSize > 0) {
                            val fullPayload = ByteArray(totalSize)
                            var pos = 0
                            for (chunk in assembly.chunks) {
                                if (chunk != null) {
                                    System.arraycopy(chunk, 0, fullPayload, pos, chunk.size)
                                    pos += chunk.size
                                }
                            }
                            val key = sessionMediaKey
                            val crypto = cryptoManager
                            val fullJpeg = if (key != null && crypto != null) {
                                crypto.decryptAesGcm(
                                    keyBytes = key,
                                    ivAndCiphertext = fullPayload,
                                    aad = "vid:$activeCallIdHash:${packet.frameId}".toByteArray(Charsets.UTF_8)
                                )
                            } else {
                                fullPayload
                            }
                            if (fullJpeg != null) {
                                val decodedBitmap = BitmapFactory.decodeByteArray(fullJpeg, 0, fullJpeg.size)
                                if (decodedBitmap != null) {
                                    lastDirectUdpVideoRxAtMs = System.currentTimeMillis()
                                    _remoteVideoFrame.value = decodedBitmap
                                }
                            }
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    val now = System.currentTimeMillis()
                    assemblies.entries.removeIf { now - it.value.createdAt > 350L }
                } catch (e: Exception) {
                    if (isActiveSession.get()) {
                        Log.w(TAG, "Video UDP receive error: ${e.message}")
                    }
                }
            }
        }
    }

    private fun releaseAudioHardware() {
        runCatching {
            echoCanceler?.release()
            echoCanceler = null
        }
        runCatching {
            noiseSuppressor?.release()
            noiseSuppressor = null
        }
        runCatching {
            gainControl?.release()
            gainControl = null
        }
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
            audioRecord = null
        }
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
            audioTrack = null
        }
    }

    private fun configureAudioRouting(speakerOn: Boolean) {
        val am = audioManager ?: return
        runCatching {
            previousAudioMode = am.mode
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
            setSpeakerEnabled(speakerOn)
        }
    }

    private fun restoreAudioRouting() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            am.mode = previousAudioMode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireLocks() {
        runCatching {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lanpulse:call_wake")?.apply {
                setReferenceCounted(false)
                acquire(60 * 60 * 1000L)
            }
        }
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm?.createWifiLock(mode, "lanpulse:call_wifi_lock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
            wakeLock = null
        }
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
            wifiLock = null
        }
    }

    private fun rotateAndScaleBitmap(
        source: Bitmap,
        rotationDegrees: Int,
        maxEdge: Int
    ): Bitmap {
        val w = source.width
        val h = source.height
        val longest = max(w, h)
        val scale = if (longest > maxEdge) maxEdge.toFloat() / longest.toFloat() else 1f
        if (rotationDegrees == 0 && scale >= 0.99f) return source

        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
        }
        return Bitmap.createBitmap(source, 0, 0, w, h, matrix, true)
    }

    private fun startCallRecording() {
        synchronized(recordingLock) {
            rxMixQueue.clear()
            runCatching {
                val dir = File(context.filesDir, "call_recordings").apply { mkdirs() }
                val file = File(dir, "call_${System.currentTimeMillis()}.wav")
                val raf = RandomAccessFile(file, "rw")
                raf.setLength(0L)
                raf.write(ByteArray(44)) // Placeholder WAV header
                recordingFile = file
                recordingStream = raf
                recordingDataBytes = 0L
            }.onFailure {
                Log.w(TAG, "Could not start call WAV recording: ${it.message}")
                recordingFile = null
                recordingStream = null
                recordingDataBytes = 0L
            }
        }
    }

    private fun appendMixedPcmToRecording(localPcm: ByteArray, remotePcm: ByteArray?) {
        synchronized(recordingLock) {
            val raf = recordingStream ?: return
            val len = if (remotePcm == null) localPcm.size else max(localPcm.size, remotePcm.size)
            if (len < 2) return
            val out = if (remotePcm == null) {
                localPcm
            } else {
                val mixed = ByteArray(len)
                var i = 0
                while (i + 1 < len) {
                    val l = if (i + 1 < localPcm.size) {
                        ((localPcm[i].toInt() and 0xFF) or (localPcm[i + 1].toInt() shl 8)).toShort().toInt()
                    } else 0
                    val r = if (i + 1 < remotePcm.size) {
                        ((remotePcm[i].toInt() and 0xFF) or (remotePcm[i + 1].toInt() shl 8)).toShort().toInt()
                    } else 0
                    val sum = (l + r).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    mixed[i] = (sum and 0xFF).toByte()
                    mixed[i + 1] = ((sum ushr 8) and 0xFF).toByte()
                    i += 2
                }
                mixed
            }
            runCatching {
                raf.write(out, 0, len)
                recordingDataBytes += len.toLong()
            }
        }
    }

    private fun stopAndFinalizeCallRecording(): File? {
        synchronized(recordingLock) {
            // Drain any remaining queued remote audio frames
            while (true) {
                val rem = rxMixQueue.poll() ?: break
                val raf = recordingStream ?: break
                runCatching {
                    raf.write(rem)
                    recordingDataBytes += rem.size.toLong()
                }
            }
            val raf = recordingStream
            val file = recordingFile
            val dataLen = recordingDataBytes
            recordingStream = null
            recordingFile = null
            recordingDataBytes = 0L
            if (raf == null || file == null) return null

            return try {
                if (dataLen < 3200L) {
                    runCatching { raf.close() }
                    runCatching { file.delete() }
                    null
                } else {
                    writeWavHeader(raf, AUDIO_SAMPLE_RATE, 1, 16, dataLen)
                    raf.close()
                    file
                }
            } catch (_: Throwable) {
                runCatching { raf.close() }
                null
            }
        }
    }

    private fun writeWavHeader(
        raf: RandomAccessFile,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
        dataSize: Long
    ) {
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
        header[20] = 1; header[21] = 0 // PCM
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
        raf.seek(0L)
        raf.write(header, 0, 44)
    }

    companion object {
        private const val TAG = "LanCallMediaEngine"
        private const val AUDIO_SAMPLE_RATE = 16_000
        private const val AUDIO_FRAME_BYTES = 640 // 20ms of 16kHz 16-bit mono PCM
        private const val RELAY_AUDIO_BATCH_FRAMES = 5 // 100ms per relayed audio packet
        private const val RELAY_VIDEO_INTERVAL_MS = 320L // ~3 FPS smooth fallback over HTTP relay
        private const val VIDEO_TURBO_FRAME_INTERVAL_MS = 32L // ~30 FPS in accelerated high mode
        private const val VIDEO_TURBO_MAX_DIMENSION_PX = 560
        private const val VIDEO_TURBO_JPEG_QUALITY = 68
        private const val VIDEO_BALANCED_ACCEL_INTERVAL_MS = 48L // ~20 FPS in balanced accelerated mode
        private const val VIDEO_BALANCED_ACCEL_DIMENSION_PX = 440
        private const val VIDEO_BALANCED_ACCEL_JPEG_QUALITY = 56
        private const val VIDEO_FRAME_INTERVAL_MS = 50L // ~20 FPS standard high
        private const val VIDEO_MAX_DIMENSION_PX = 480
        private const val VIDEO_JPEG_QUALITY = 64
        private const val VIDEO_BALANCED_FRAME_INTERVAL_MS = 75L // standard balanced
        private const val VIDEO_BALANCED_MAX_DIMENSION_PX = 340
        private const val VIDEO_BALANCED_JPEG_QUALITY = 48
    }
}
