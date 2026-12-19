package com.example.data.network

import android.graphics.Bitmap
import android.util.Log
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import com.example.data.audio.CustomToneConfig
import com.example.data.audio.SanadRingtoneEngine
import com.example.data.local.CallLogDao
import com.example.data.local.CallLogEntity
import com.example.data.local.IdentityPreferences
import com.example.data.local.MessageDao
import com.example.data.local.MessageEntity
import com.example.data.local.PeerDao
import com.example.data.security.LanCryptoManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

sealed class CallUiState {
    data object Idle : CallUiState()

    data class OutgoingRinging(
        val callId: String,
        val peerId: String,
        val peerName: String,
        val peerIp: String,
        val peerPort: Int,
        val peerAvatarColor: Int,
        val callType: String,
        val startedAt: Long
    ) : CallUiState()

    data class IncomingRinging(
        val callId: String,
        val peerId: String,
        val peerName: String,
        val peerIp: String,
        val peerPort: Int,
        val peerAvatarColor: Int,
        val callType: String,
        val remoteAudioPort: Int,
        val remoteVideoPort: Int,
        val receivedAt: Long
    ) : CallUiState()

    data class ActiveCall(
        val callId: String,
        val peerId: String,
        val peerName: String,
        val peerIp: String,
        val peerPort: Int,
        val peerAvatarColor: Int,
        val callType: String,
        val connectedAt: Long,
        val durationSeconds: Long,
        val isMuted: Boolean,
        val isCameraOff: Boolean,
        val isFrontCamera: Boolean,
        val isSpeakerOn: Boolean,
        val peerMuted: Boolean,
        val peerCameraOff: Boolean,
        val isOutgoing: Boolean
    ) : CallUiState()
}

class LanCallManager(
    private val identityPrefs: IdentityPreferences,
    private val peerDao: PeerDao,
    private val messageDao: MessageDao,
    private val callLogDao: CallLogDao,
    private val mediaEngine: LanCallMediaEngine,
    private val cryptoManager: LanCryptoManager,
    private val ringtoneEngine: SanadRingtoneEngine? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _callState = MutableStateFlow<CallUiState>(CallUiState.Idle)
    val callState: StateFlow<CallUiState> = _callState.asStateFlow()

    val remoteVideoFrame: StateFlow<Bitmap?> = mediaEngine.remoteVideoFrame

    private val _callToastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val callToastEvents: SharedFlow<String> = _callToastEvents.asSharedFlow()

    @Volatile
    var controlSender: (suspend (peerId: String, targetIp: String, targetPort: Int, json: String) -> Boolean)? = null

    @Volatile
    var canAttemptCallProvider: ((com.example.data.local.PeerEntity?) -> Boolean)? = null

    @Volatile
    var serviceAllowedProvider: ((SanadRelayService, Boolean) -> String?)? = null

    @Volatile
    var relayMediaSender: (suspend (peerId: String, targetIp: String, targetPort: Int, callId: String, mediaKind: String, seq: Int, payloadBase64: String, rotationDegrees: Int) -> Boolean)? = null

    @Volatile
    var onCallEventLogged: ((MessageEntity) -> Unit)? = null

    private val stabilityTracker = SessionStabilityTracker()
    private var ringTimeoutJob: Job? = null
    private var callTimerJob: Job? = null

    fun startOutgoingCall(peerId: String, callType: String) {
        scope.launch {
            if (_callState.value !is CallUiState.Idle) {
                _callToastEvents.tryEmit("توجد مكالمة جارية بالفعل")
                return@launch
            }
            val peer = peerDao.getPeerById(peerId)
            val hasValidLocalIp = peer != null &&
                peer.lastIp.isNotBlank() &&
                HybridNetworkPolicy.isStrictLocalLanIpv4(peer.lastIp)
            val requiredService = if (callType == LanProtocol.CALL_TYPE_VIDEO) {
                SanadRelayService.VIDEO
            } else {
                SanadRelayService.VOICE
            }
            val blockedMessage = serviceAllowedProvider?.invoke(requiredService, hasValidLocalIp)
            if (!blockedMessage.isNullOrBlank()) {
                _callToastEvents.tryEmit(blockedMessage)
                return@launch
            }
            val canAttemptRoute = peer != null && (
                peer.isOnline ||
                    hasValidLocalIp ||
                    (canAttemptCallProvider?.invoke(peer) == true)
                )
            if (peer == null || !canAttemptRoute) {
                _callToastEvents.tryEmit("الجهاز غير متاح حالياً للاتصال")
                return@launch
            }

            val me = identityPrefs.identity.value
            val callId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()

            _callState.value = CallUiState.OutgoingRinging(
                callId = callId,
                peerId = peer.deviceId,
                peerName = peer.deviceName,
                peerIp = peer.lastIp,
                peerPort = peer.tcpPort,
                peerAvatarColor = peer.avatarColor,
                callType = callType,
                startedAt = now
            )

            val inviteJson = LanProtocol.buildCallInviteJson(
                callId = callId,
                callerId = me.deviceId,
                callerName = me.deviceName,
                callerAvatarColor = me.avatarColor,
                callType = callType
            )
            var sent = controlSender?.invoke(peer.deviceId, peer.lastIp, peer.tcpPort, inviteJson) ?: false
            if (!sent) {
                // Automatic stabilizer retry before failing outgoing call under subnet isolation
                delay(stabilityTracker.nextRetryDelayMs(0))
                val refreshedPeer = peerDao.getPeerById(peerId) ?: peer
                sent = controlSender?.invoke(refreshedPeer.deviceId, refreshedPeer.lastIp, refreshedPeer.tcpPort, inviteJson) ?: false
            }
            if (!sent) {
                _callState.value = CallUiState.Idle
                _callToastEvents.tryEmit("تعذر الوصول للجهاز لبدء المكالمة")
                return@launch
            }

            stabilityTracker.markResponsive(callId)
            startRingTimeout(callId = callId, isOutgoing = true)
        }
    }

    fun acceptIncomingCall() {
        val current = _callState.value as? CallUiState.IncomingRinging ?: return
        ringTimeoutJob?.cancel()
        ringtoneEngine?.stopIncomingCallRingtone()
        scope.launch {
            val me = identityPrefs.identity.value
            val isVideo = current.callType == LanProtocol.CALL_TYPE_VIDEO
            val defaultSpeaker = isVideo

            val acceptJson = LanProtocol.buildCallAcceptJson(
                callId = current.callId,
                responderId = me.deviceId,
                responderName = me.deviceName
            )
            controlSender?.invoke(current.peerId, current.peerIp, current.peerPort, acceptJson)

            _callState.value = CallUiState.ActiveCall(
                callId = current.callId,
                peerId = current.peerId,
                peerName = current.peerName,
                peerIp = current.peerIp,
                peerPort = current.peerPort,
                peerAvatarColor = current.peerAvatarColor,
                callType = current.callType,
                connectedAt = System.currentTimeMillis(),
                durationSeconds = 0L,
                isMuted = false,
                isCameraOff = !isVideo,
                isFrontCamera = true,
                isSpeakerOn = defaultSpeaker,
                peerMuted = false,
                peerCameraOff = !isVideo,
                isOutgoing = false
            )

            val mediaKey = cryptoManager.derivePeerAesKey(me.deviceId, current.peerId)
            val mediaFallbackSender = relayMediaSender
            mediaEngine.startSession(
                callId = current.callId,
                peerIp = current.peerIp,
                audioPort = current.remoteAudioPort,
                videoPort = current.remoteVideoPort,
                isVideoCall = isVideo,
                speakerOn = defaultSpeaker,
                mediaKey = mediaKey,
                relayMediaSender = if (mediaFallbackSender != null) {
                    { mediaKind, seq, payloadBase64, rotationDegrees ->
                        mediaFallbackSender(
                            current.peerId,
                            current.peerIp,
                            current.peerPort,
                            current.callId,
                            mediaKind,
                            seq,
                            payloadBase64,
                            rotationDegrees
                        )
                    }
                } else null
            )
            stabilityTracker.markResponsive(current.callId)
            startCallTimer(current.callId)
        }
    }

    fun rejectIncomingCall() {
        val current = _callState.value as? CallUiState.IncomingRinging ?: return
        ringTimeoutJob?.cancel()
        ringtoneEngine?.stopIncomingCallRingtone()
        _callState.value = CallUiState.Idle
        mediaEngine.stopSession()

        scope.launch {
            val me = identityPrefs.identity.value
            val rejectJson = LanProtocol.buildCallRejectJson(
                callId = current.callId,
                responderId = me.deviceId
            )
            controlSender?.invoke(current.peerId, current.peerIp, current.peerPort, rejectJson)
            saveCallLog(
                peerId = current.peerId,
                peerName = current.peerName,
                callType = current.callType,
                outcome = LanProtocol.CALL_OUTCOME_REJECTED,
                durationSeconds = 0L,
                isOutgoing = false
            )
        }
    }

    fun endCurrentCall() {
        val current = _callState.value
        ringTimeoutJob?.cancel()
        callTimerJob?.cancel()
        ringtoneEngine?.stopIncomingCallRingtone()
        val recordedFile = mediaEngine.stopSession()
        _callState.value = CallUiState.Idle

        scope.launch {
            val me = identityPrefs.identity.value
            when (current) {
                is CallUiState.OutgoingRinging -> {
                    val endJson = LanProtocol.buildCallEndJson(
                        callId = current.callId,
                        senderId = me.deviceId,
                        durationSeconds = 0L
                    )
                    controlSender?.invoke(current.peerId, current.peerIp, current.peerPort, endJson)
                    saveCallLog(
                        peerId = current.peerId,
                        peerName = current.peerName,
                        callType = current.callType,
                        outcome = LanProtocol.CALL_OUTCOME_CANCELLED,
                        durationSeconds = 0L,
                        isOutgoing = true
                    )
                }

                is CallUiState.IncomingRinging -> {
                    val rejectJson = LanProtocol.buildCallRejectJson(
                        callId = current.callId,
                        responderId = me.deviceId
                    )
                    controlSender?.invoke(current.peerId, current.peerIp, current.peerPort, rejectJson)
                    saveCallLog(
                        peerId = current.peerId,
                        peerName = current.peerName,
                        callType = current.callType,
                        outcome = LanProtocol.CALL_OUTCOME_REJECTED,
                        durationSeconds = 0L,
                        isOutgoing = false
                    )
                }

                is CallUiState.ActiveCall -> {
                    val endJson = LanProtocol.buildCallEndJson(
                        callId = current.callId,
                        senderId = me.deviceId,
                        durationSeconds = current.durationSeconds
                    )
                    controlSender?.invoke(current.peerId, current.peerIp, current.peerPort, endJson)
                    saveCallLog(
                        peerId = current.peerId,
                        peerName = current.peerName,
                        callType = current.callType,
                        outcome = LanProtocol.CALL_OUTCOME_COMPLETED,
                        durationSeconds = current.durationSeconds,
                        isOutgoing = current.isOutgoing,
                        recordingFile = recordedFile
                    )
                }

                CallUiState.Idle -> Unit
            }
        }
    }

    fun toggleMute() {
        val active = _callState.value as? CallUiState.ActiveCall ?: return
        val newMuted = !active.isMuted
        mediaEngine.setMuted(newMuted)
        val updated = active.copy(isMuted = newMuted)
        _callState.value = updated
        sendStateUpdate(updated)
    }

    fun toggleCamera() {
        val active = _callState.value as? CallUiState.ActiveCall ?: return
        if (active.callType != LanProtocol.CALL_TYPE_VIDEO) return
        val newCamOff = !active.isCameraOff
        mediaEngine.setCameraOff(newCamOff)
        val updated = active.copy(isCameraOff = newCamOff)
        _callState.value = updated
        sendStateUpdate(updated)
    }

    fun flipCamera() {
        val active = _callState.value as? CallUiState.ActiveCall ?: return
        if (active.callType != LanProtocol.CALL_TYPE_VIDEO) return
        val updated = active.copy(isFrontCamera = !active.isFrontCamera)
        _callState.value = updated
        sendStateUpdate(updated)
    }

    fun toggleSpeaker() {
        val active = _callState.value as? CallUiState.ActiveCall ?: return
        val newSpeaker = !active.isSpeakerOn
        mediaEngine.setSpeakerEnabled(newSpeaker)
        _callState.value = active.copy(isSpeakerOn = newSpeaker)
    }

    fun bindCameraPreview(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        isFrontCamera: Boolean,
        isCameraOff: Boolean
    ) {
        mediaEngine.bindCamera(lifecycleOwner, previewView, isFrontCamera, isCameraOff)
    }

    fun unbindCameraPreview() {
        mediaEngine.unbindCamera()
    }

    suspend fun handleIncomingCallInvite(
        packet: LanProtocol.IncomingPacket.CallInvite,
        senderIp: String
    ) {
        val me = identityPrefs.identity.value
        if (packet.callerId == me.deviceId) return
        if (identityPrefs.isPeerBlocked(packet.callerId)) {
            val busyJson = LanProtocol.buildCallBusyJson(packet.callId, me.deviceId)
            controlSender?.invoke(packet.callerId, senderIp, LanProtocol.TCP_PORT, busyJson)
            return
        }

        val peer = peerDao.getPeerById(packet.callerId)
        val resolvedIp = senderIp.ifBlank { peer?.lastIp.orEmpty() }
        val resolvedPort = peer?.tcpPort ?: LanProtocol.TCP_PORT

        if (_callState.value !is CallUiState.Idle) {
            val busyJson = LanProtocol.buildCallBusyJson(packet.callId, me.deviceId)
            controlSender?.invoke(packet.callerId, resolvedIp, resolvedPort, busyJson)
            saveCallLog(
                peerId = packet.callerId,
                peerName = packet.callerName,
                callType = packet.callType,
                outcome = LanProtocol.CALL_OUTCOME_MISSED,
                durationSeconds = 0L,
                isOutgoing = false
            )
            return
        }

        _callState.value = CallUiState.IncomingRinging(
            callId = packet.callId,
            peerId = packet.callerId,
            peerName = peer?.deviceName ?: packet.callerName,
            peerIp = resolvedIp,
            peerPort = resolvedPort,
            peerAvatarColor = peer?.avatarColor ?: packet.callerAvatarColor,
            callType = packet.callType,
            remoteAudioPort = packet.audioPort,
            remoteVideoPort = packet.videoPort,
            receivedAt = System.currentTimeMillis()
        )
        val settings = identityPrefs.settings.value
        if (settings.customCallToneEnabled) {
            ringtoneEngine?.startIncomingCallRingtone(
                CustomToneConfig(
                    isCallTone = true,
                    enabled = true,
                    sourceMode = settings.customCallToneSourceMode,
                    presetKey = settings.customCallTonePreset,
                    pitchHz = settings.customCallTonePitchHz,
                    tempoBpm = settings.customCallToneTempoBpm,
                    customName = settings.customCallToneName,
                    wavPath = settings.customCallTonePath,
                    importedPath = settings.customCallToneImportedPath,
                    importedName = settings.customCallToneImportedName
                )
            )
        }
        startRingTimeout(callId = packet.callId, isOutgoing = false)
    }

    suspend fun handleIncomingCallAccept(
        packet: LanProtocol.IncomingPacket.CallAccept,
        senderIp: String
    ) {
        val outgoing = _callState.value as? CallUiState.OutgoingRinging ?: return
        if (outgoing.callId != packet.callId) return

        ringTimeoutJob?.cancel()
        val isVideo = outgoing.callType == LanProtocol.CALL_TYPE_VIDEO
        val defaultSpeaker = isVideo
        val peerIp = senderIp.ifBlank { outgoing.peerIp }

        _callState.value = CallUiState.ActiveCall(
            callId = outgoing.callId,
            peerId = outgoing.peerId,
            peerName = outgoing.peerName,
            peerIp = peerIp,
            peerPort = outgoing.peerPort,
            peerAvatarColor = outgoing.peerAvatarColor,
            callType = outgoing.callType,
            connectedAt = System.currentTimeMillis(),
            durationSeconds = 0L,
            isMuted = false,
            isCameraOff = !isVideo,
            isFrontCamera = true,
            isSpeakerOn = defaultSpeaker,
            peerMuted = false,
            peerCameraOff = !isVideo,
            isOutgoing = true
        )

        val me = identityPrefs.identity.value
        val mediaKey = cryptoManager.derivePeerAesKey(me.deviceId, outgoing.peerId)
        val mediaFallbackSender = relayMediaSender
        mediaEngine.startSession(
            callId = outgoing.callId,
            peerIp = peerIp,
            audioPort = packet.audioPort,
            videoPort = packet.videoPort,
            isVideoCall = isVideo,
            speakerOn = defaultSpeaker,
            mediaKey = mediaKey,
            relayMediaSender = if (mediaFallbackSender != null) {
                { mediaKind, seq, payloadBase64, rotationDegrees ->
                    mediaFallbackSender(
                        outgoing.peerId,
                        peerIp,
                        outgoing.peerPort,
                        outgoing.callId,
                        mediaKind,
                        seq,
                        payloadBase64,
                        rotationDegrees
                    )
                }
            } else null
        )
        stabilityTracker.markResponsive(outgoing.callId)
        startCallTimer(outgoing.callId)
    }

    fun handleIncomingRelayedMedia(packet: LanProtocol.IncomingPacket.CallMediaFrame) {
        stabilityTracker.markResponsive(packet.callId)
        mediaEngine.handleIncomingRelayedMedia(
            callId = packet.callId,
            mediaKind = packet.mediaKind,
            seq = packet.seq,
            payloadBase64 = packet.payloadBase64
        )
    }

    fun updateActiveCallPeerIpIfMatched(peerId: String, newIp: String) {
        if (newIp.isBlank() || !HybridNetworkPolicy.isStrictLocalLanIpv4(newIp)) return
        val cur = _callState.value
        when (cur) {
            is CallUiState.ActiveCall -> if (cur.peerId == peerId && cur.peerIp != newIp) {
                _callState.value = cur.copy(peerIp = newIp)
                mediaEngine.updateRemoteEndpoint(newIp)
            }
            is CallUiState.OutgoingRinging -> if (cur.peerId == peerId && cur.peerIp != newIp) {
                _callState.value = cur.copy(peerIp = newIp)
            }
            is CallUiState.IncomingRinging -> if (cur.peerId == peerId && cur.peerIp != newIp) {
                _callState.value = cur.copy(peerIp = newIp)
            }
            CallUiState.Idle -> Unit
        }
    }

    suspend fun handleIncomingCallReject(packet: LanProtocol.IncomingPacket.CallReject) {
        val current = _callState.value
        val callIdMatches = when (current) {
            is CallUiState.OutgoingRinging -> current.callId == packet.callId
            is CallUiState.ActiveCall -> current.callId == packet.callId
            else -> false
        }
        if (!callIdMatches) return

        ringTimeoutJob?.cancel()
        callTimerJob?.cancel()
        ringtoneEngine?.stopIncomingCallRingtone()
        mediaEngine.stopSession()
        _callState.value = CallUiState.Idle

        if (current is CallUiState.OutgoingRinging) {
            _callToastEvents.tryEmit("تم رفض المكالمة")
            saveCallLog(
                peerId = current.peerId,
                peerName = current.peerName,
                callType = current.callType,
                outcome = LanProtocol.CALL_OUTCOME_REJECTED,
                durationSeconds = 0L,
                isOutgoing = true
            )
        }
    }

    suspend fun handleIncomingCallBusy(packet: LanProtocol.IncomingPacket.CallBusy) {
        val current = _callState.value as? CallUiState.OutgoingRinging ?: return
        if (current.callId != packet.callId) return

        ringTimeoutJob?.cancel()
        mediaEngine.stopSession()
        _callState.value = CallUiState.Idle
        _callToastEvents.tryEmit("الطرف الآخر مشغول في مكالمة أخرى")

        saveCallLog(
            peerId = current.peerId,
            peerName = current.peerName,
            callType = current.callType,
            outcome = LanProtocol.CALL_OUTCOME_BUSY,
            durationSeconds = 0L,
            isOutgoing = true
        )
    }

    suspend fun handleIncomingCallEnd(packet: LanProtocol.IncomingPacket.CallEnd) {
        val current = _callState.value
        when (current) {
            is CallUiState.IncomingRinging -> {
                if (current.callId != packet.callId) return
                ringTimeoutJob?.cancel()
                ringtoneEngine?.stopIncomingCallRingtone()
                mediaEngine.stopSession()
                _callState.value = CallUiState.Idle
                saveCallLog(
                    peerId = current.peerId,
                    peerName = current.peerName,
                    callType = current.callType,
                    outcome = LanProtocol.CALL_OUTCOME_MISSED,
                    durationSeconds = 0L,
                    isOutgoing = false
                )
            }

            is CallUiState.OutgoingRinging -> {
                if (current.callId != packet.callId) return
                ringTimeoutJob?.cancel()
                mediaEngine.stopSession()
                _callState.value = CallUiState.Idle
                _callToastEvents.tryEmit("انتهت المكالمة")
                saveCallLog(
                    peerId = current.peerId,
                    peerName = current.peerName,
                    callType = current.callType,
                    outcome = LanProtocol.CALL_OUTCOME_CANCELLED,
                    durationSeconds = 0L,
                    isOutgoing = true
                )
            }

            is CallUiState.ActiveCall -> {
                if (current.callId != packet.callId) return
                callTimerJob?.cancel()
                val recordedFile = mediaEngine.stopSession()
                _callState.value = CallUiState.Idle
                val finalDuration = maxOf(current.durationSeconds, packet.durationSeconds)
                _callToastEvents.tryEmit("انتهت المكالمة")
                saveCallLog(
                    peerId = current.peerId,
                    peerName = current.peerName,
                    callType = current.callType,
                    outcome = LanProtocol.CALL_OUTCOME_COMPLETED,
                    durationSeconds = finalDuration,
                    isOutgoing = current.isOutgoing,
                    recordingFile = recordedFile
                )
            }

            CallUiState.Idle -> Unit
        }
    }

    fun handleIncomingCallStateUpdate(packet: LanProtocol.IncomingPacket.CallStateUpdate) {
        val active = _callState.value as? CallUiState.ActiveCall ?: return
        if (active.callId != packet.callId || active.peerId != packet.senderId) return
        _callState.value = active.copy(
            peerMuted = packet.isMuted,
            peerCameraOff = packet.isCameraOff
        )
    }

    private fun sendStateUpdate(active: CallUiState.ActiveCall) {
        scope.launch {
            val me = identityPrefs.identity.value
            val json = LanProtocol.buildCallStateUpdateJson(
                callId = active.callId,
                senderId = me.deviceId,
                isMuted = active.isMuted,
                isCameraOff = active.isCameraOff,
                isFrontCamera = active.isFrontCamera
            )
            controlSender?.invoke(active.peerId, active.peerIp, active.peerPort, json)
        }
    }

    private fun startRingTimeout(callId: String, isOutgoing: Boolean) {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(RING_TIMEOUT_MS)
            val current = _callState.value
            if (isOutgoing && current is CallUiState.OutgoingRinging && current.callId == callId) {
                val me = identityPrefs.identity.value
                val endJson = LanProtocol.buildCallEndJson(callId, me.deviceId, 0L)
                controlSender?.invoke(current.peerId, current.peerIp, current.peerPort, endJson)
                mediaEngine.stopSession()
                _callState.value = CallUiState.Idle
                _callToastEvents.tryEmit("لا يوجد رد من الطرف الآخر")
                saveCallLog(
                    peerId = current.peerId,
                    peerName = current.peerName,
                    callType = current.callType,
                    outcome = LanProtocol.CALL_OUTCOME_MISSED,
                    durationSeconds = 0L,
                    isOutgoing = true
                )
            } else if (!isOutgoing && current is CallUiState.IncomingRinging && current.callId == callId) {
                ringtoneEngine?.stopIncomingCallRingtone()
                mediaEngine.stopSession()
                _callState.value = CallUiState.Idle
                saveCallLog(
                    peerId = current.peerId,
                    peerName = current.peerName,
                    callType = current.callType,
                    outcome = LanProtocol.CALL_OUTCOME_MISSED,
                    durationSeconds = 0L,
                    isOutgoing = false
                )
            }
        }
    }

    private fun startCallTimer(callId: String) {
        callTimerJob?.cancel()
        callTimerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val current = _callState.value as? CallUiState.ActiveCall ?: break
                if (current.callId != callId) break
                val elapsed = ((System.currentTimeMillis() - current.connectedAt) / 1000L).coerceAtLeast(0L)
                _callState.value = current.copy(durationSeconds = elapsed)
            }
        }
    }

    private suspend fun saveCallLog(
        peerId: String,
        peerName: String,
        callType: String,
        outcome: String,
        durationSeconds: Long,
        isOutgoing: Boolean,
        recordingFile: File? = null
    ) {
        runCatching {
            val me = identityPrefs.identity.value
            val summary = formatCallSummaryArabic(callType, outcome, durationSeconds, isOutgoing)
            val now = System.currentTimeMillis()
            val callRecordId = UUID.randomUUID().toString()
            callLogDao.insertCallLog(
                CallLogEntity(
                    callId = callRecordId,
                    peerId = peerId,
                    peerName = peerName,
                    callType = callType,
                    outcome = outcome,
                    isOutgoing = isOutgoing,
                    durationSeconds = durationSeconds,
                    startedAt = now - (durationSeconds * 1000L),
                    endedAt = now
                )
            )
            val validRecPath = recordingFile?.takeIf { it.exists() && it.length() > 44L }?.absolutePath
            val entity = MessageEntity(
                messageId = "call_$callRecordId",
                chatId = peerId,
                senderId = if (isOutgoing) me.deviceId else peerId,
                senderName = if (isOutgoing) me.deviceName else peerName,
                receiverId = if (isOutgoing) peerId else me.deviceId,
                chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                type = LanProtocol.MSG_TYPE_CALL,
                content = summary,
                filePath = validRecPath,
                fileName = outcome,
                fileSize = durationSeconds,
                mimeType = callType,
                timestamp = now,
                status = LanProtocol.STATUS_DELIVERED,
                isOutgoing = isOutgoing,
                isReadLocally = isOutgoing || outcome == LanProtocol.CALL_OUTCOME_COMPLETED
            )
            messageDao.insertMessage(entity)
            onCallEventLogged?.invoke(entity)
        }.onFailure {
            Log.w(TAG, "Failed saving call log: ${it.message}")
        }
    }

    companion object {
        private const val TAG = "LanCallManager"
        private const val RING_TIMEOUT_MS = 35_000L

        fun formatCallDuration(seconds: Long): String {
            val mins = seconds / 60L
            val secs = seconds % 60L
            return String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
        }

        fun formatCallSummaryArabic(
            callType: String,
            outcome: String,
            durationSeconds: Long,
            isOutgoing: Boolean
        ): String {
            val typeLabel = if (callType == LanProtocol.CALL_TYPE_VIDEO) "مكالمة فيديو" else "مكالمة صوتية"
            return when (outcome) {
                LanProtocol.CALL_OUTCOME_COMPLETED -> "$typeLabel • ${formatCallDuration(durationSeconds)}"
                LanProtocol.CALL_OUTCOME_MISSED -> if (isOutgoing) "$typeLabel • لم يتم الرد" else "$typeLabel فائتة"
                LanProtocol.CALL_OUTCOME_REJECTED -> "$typeLabel • مرفوضة"
                LanProtocol.CALL_OUTCOME_BUSY -> "$typeLabel • مشغول"
                LanProtocol.CALL_OUTCOME_CANCELLED -> "$typeLabel • ملغاة"
                else -> typeLabel
            }
        }
    }
}
