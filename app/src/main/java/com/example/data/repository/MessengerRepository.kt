package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.CallLogEntity
import com.example.data.local.GroupDao
import com.example.data.local.GroupMemberEntity
import com.example.data.local.IdentityPreferences
import com.example.data.local.LocalGroupEntity
import com.example.data.local.LocalIdentity
import com.example.data.local.LocalStatusEntity
import com.example.data.local.MessageDao
import com.example.data.local.MessageEntity
import com.example.data.local.PeerDao
import com.example.data.local.PeerEntity
import com.example.data.local.StatusDao
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import com.example.data.ai.ChessMove
import com.example.data.audio.CustomToneConfig
import com.example.data.audio.ImportedToneFile
import com.example.data.audio.SanadRingtoneEngine
import com.example.data.audio.SanadToneSynthesizer
import com.example.data.audio.ToneSourceMode
import com.example.data.network.CallUiState
import com.example.data.network.LanCallManager
import com.example.data.network.LanChessSession
import com.example.data.network.LanConnectionInfo
import com.example.data.network.LanConnectivityMonitor
import com.example.data.network.LanNetworkService
import com.example.data.network.LanProtocol
import com.example.data.network.TypingIndicatorState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import android.util.Base64
import com.example.data.security.LanCryptoManager
import com.example.data.security.SecurityFingerprintInfo
import com.example.data.security.SecurityWatchdog
import com.example.data.security.SecurityWatchdogAlert
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class StorageBreakdown(
    val cacheBytes: Long = 0L,
    val generatedDocsBytes: Long = 0L,
    val mediaAndVoiceBytes: Long = 0L,
    val voskModelBytes: Long = 0L,
    val totalBytes: Long = 0L
)

class MessengerRepository(
    private val context: Context,
    private val identityPrefs: IdentityPreferences,
    private val peerDao: PeerDao,
    private val messageDao: MessageDao,
    private val groupDao: GroupDao,
    private val statusDao: StatusDao,
    private val callLogDao: com.example.data.local.CallLogDao,
    private val networkService: LanNetworkService,
    private val connectivityMonitor: LanConnectivityMonitor,
    private val callManager: LanCallManager,
    private val cryptoManager: LanCryptoManager,
    private val securityWatchdog: SecurityWatchdog,
    private val ringtoneEngine: SanadRingtoneEngine
) {
    val identity: StateFlow<LocalIdentity> = identityPrefs.identity
    val appSettings: StateFlow<com.example.data.local.AppSettings> = identityPrefs.settings
    val orgPolicyAccepted: StateFlow<Boolean> = identityPrefs.orgPolicyAccepted
    val peers: Flow<List<PeerEntity>> = peerDao.observeAllPeers()
    val groups: Flow<List<LocalGroupEntity>> = groupDao.observeAllGroups()
    val latestMessages: Flow<List<MessageEntity>> = messageDao.observeLatestMessagePerChat()
    val unreadCounts = messageDao.observeUnreadCounts()
    val connectionInfo: StateFlow<LanConnectionInfo> = connectivityMonitor.connectionInfo
    val localIpAddress: StateFlow<String> = networkService.localIpAddress
    val activeTcpPort: StateFlow<Int> = networkService.activeTcpPort
    val hybridRelayReachable: StateFlow<Boolean> = networkService.hybridRelayReachable
    val relayAuthState: StateFlow<com.example.data.network.RelayAuthState> = networkService.relayAuthState
    val relayReferenceGateway: StateFlow<String> = networkService.relayReferenceGateway
    val relayServicePermissions: StateFlow<com.example.data.network.RelayServicePermissions> =
        networkService.relayServicePermissions
    val featurePolicy: StateFlow<com.example.data.local.SanadFeaturePolicy> =
        identityPrefs.featurePolicy
    val peerTransportMeta = networkService.peerTransportMeta
    val isEngineRunning: StateFlow<Boolean> = networkService.isRunning
    val lastPulseMillis: StateFlow<Long> = networkService.lastPulseMillis
    val typingByChat: StateFlow<Map<String, TypingIndicatorState>> = networkService.typingByChat
    val quickScanState: StateFlow<com.example.data.network.QuickOnlineScanState> = networkService.quickScanState
    val callState: StateFlow<CallUiState> = callManager.callState
    val remoteVideoFrame: StateFlow<Bitmap?> = callManager.remoteVideoFrame
    val callToastEvents: SharedFlow<String> = callManager.callToastEvents
    val chessSessions: StateFlow<Map<String, LanChessSession>> = networkService.chessSessions
    private val _uiToastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiToastEvents: SharedFlow<String> = _uiToastEvents.asSharedFlow()
    val securityAlerts: StateFlow<List<SecurityWatchdogAlert>> = securityWatchdog.alerts
    val securityAlertEvents: SharedFlow<SecurityWatchdogAlert> = securityWatchdog.alertEvents
    val closeFriendsIds: StateFlow<Set<String>> = identityPrefs.closeFriendsIds

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isFlushingPending = AtomicBoolean(false)

    init {
        networkService.onPeerReadyForFlush = { peerId ->
            flushPendingOutgoingMessages(peerId)
        }
        networkService.onPeriodicFlushTick = {
            flushPendingOutgoingMessages(null)
        }
        repoScope.launch {
            networkService.chessDeclinedEvents.collect { msg ->
                _uiToastEvents.tryEmit(msg)
            }
        }
    }

    fun updateCloseFriendsIds(ids: Set<String>) = identityPrefs.updateCloseFriendsIds(ids)

    fun clearSecurityAlerts() = securityWatchdog.clearAlerts()

    fun emitUiToast(message: String) {
        if (message.isNotBlank()) _uiToastEvents.tryEmit(message)
    }

    fun notifyFeatureBlocked(feature: com.example.data.local.SanadFeature) {
        _uiToastEvents.tryEmit(identityPrefs.featurePolicy.value.disabledMessage(feature))
    }

    fun getPeerDirectoryAddress(deviceId: String): Pair<String, String>? =
        identityPrefs.policyCache.getPeerAddress(deviceId)

    fun updateHybridServerConfig(
        serverUrl: String,
        clusterCode: String = identityPrefs.settings.value.hybridClusterCode,
        privateNumber: String = identityPrefs.settings.value.relayPrivateNumber,
        password: String = identityPrefs.settings.value.relayPassword,
        referenceGateway: String = identityPrefs.settings.value.relayReferenceGateway,
        failoverEndpoints: String = identityPrefs.settings.value.relayFailoverEndpoints,
        expectedGatewayIp: String = identityPrefs.settings.value.relayExpectedGatewayIp,
        strictApprovedRelayOnly: Boolean = identityPrefs.settings.value.relayStrictApprovedOnly
    ) {
        identityPrefs.updateHybridServerConfig(
            serverUrl = serverUrl,
            clusterCode = clusterCode,
            privateNumber = privateNumber,
            password = password,
            referenceGateway = referenceGateway,
            failoverEndpoints = failoverEndpoints,
            expectedGatewayIp = expectedGatewayIp,
            strictApprovedRelayOnly = strictApprovedRelayOnly
        )
        networkService.resetRelaySessionAfterConfigChange()
    }

    fun applyQuickLinkConfig(rawText: String): com.example.data.network.SanadConnectionConfig? {
        val saved = identityPrefs.applyQuickLinkConfig(rawText) ?: return null
        identityPrefs.updateHybridNetworkEnabled(true)
        networkService.resetRelaySessionAfterConfigChange()
        return saved
    }

    private suspend fun isServiceAllowedForChat(
        chatId: String,
        service: com.example.data.network.SanadRelayService
    ): Boolean {
        val hasDirectLan = if (chatId == LanProtocol.GROUP_CHAT_ID || groupDao.getGroupById(chatId) != null) {
            peerDao.getAllPeers().any {
                it.isOnline && it.lastIp.isNotBlank() &&
                    com.example.data.network.HybridNetworkPolicy.isStrictLocalLanIpv4(it.lastIp)
            }
        } else {
            val peer = peerDao.getPeerById(chatId)
            peer != null && peer.lastIp.isNotBlank() &&
                com.example.data.network.HybridNetworkPolicy.isStrictLocalLanIpv4(peer.lastIp)
        }
        return networkService.checkRelayServiceAllowed(
            service = service,
            hasDirectLanPath = hasDirectLan,
            onBlockedMessage = { msg -> _uiToastEvents.tryEmit(msg) }
        )
    }

    private val sentMediaDir: File by lazy {
        File(context.filesDir, "sent_media").apply { mkdirs() }
    }

    private val sentStatusesDir: File by lazy {
        File(context.filesDir, "sent_media/statuses").apply { mkdirs() }
    }

    private val wallpapersDir: File by lazy {
        File(context.filesDir, "wallpapers").apply { mkdirs() }
    }

    fun observeActiveStatuses(): Flow<List<LocalStatusEntity>> =
        statusDao.observeActiveStatuses(System.currentTimeMillis())

    fun observeChatMessages(chatId: String): Flow<List<MessageEntity>> =
        messageDao.observeMessagesForChat(chatId)

    fun observeGroup(groupId: String): Flow<LocalGroupEntity?> =
        groupDao.observeGroupById(groupId)

    fun observeGroupMembers(groupId: String): Flow<List<GroupMemberEntity>> =
        groupDao.observeMembersForGroup(groupId)

    fun observeCallLogs(): Flow<List<CallLogEntity>> = callLogDao.observeAllCallLogs()

    fun observePeers(): Flow<List<PeerEntity>> = peerDao.observeAllPeers()

    fun updateDisplayName(name: String) = identityPrefs.updateDeviceName(name)

    fun resetDisplayName() = identityPrefs.resetToSystemDeviceName()

    fun acceptOrganizationPolicy() = identityPrefs.acceptOrganizationPolicy()

    suspend fun broadcastOversightHeartbeat(
        active: Boolean,
        proofHmac: String,
        timestampMillis: Long
    ) = networkService.broadcastOversightHeartbeat(active, proofHmac, timestampMillis)

    fun updateAvatarColor(color: Int) = identityPrefs.updateAvatarColor(color)

    fun updateAvatarIcon(iconKey: String) = identityPrefs.updateAvatarIcon(iconKey)

    fun updateDarkMode(isDark: Boolean) = identityPrefs.updateDarkMode(isDark)

    fun updateFontSize(size: String) = identityPrefs.updateFontSize(size)

    fun updateBoldFont(isBold: Boolean) = identityPrefs.updateBoldFont(isBold)

    fun updateHideNotificationPreviews(hide: Boolean) = identityPrefs.updateHideNotificationPreviews(hide)

    fun updateHybridNetworkEnabled(enabled: Boolean) = identityPrefs.updateHybridNetworkEnabled(enabled)

    fun updateMediaQualityMode(mode: String) = identityPrefs.updateMediaQualityMode(mode)

    fun updateStatusDurationHours(hours: Int) = identityPrefs.updateStatusDurationHours(hours)

    fun updateMaxVideoDurationSeconds(seconds: Int) = identityPrefs.updateMaxVideoDurationSeconds(seconds)

    fun updateConnectionAccelerator(enabled: Boolean, level: String) {
        identityPrefs.updateConnectionAccelerator(enabled, level)
        networkService.triggerFastRelaySync()
    }

    fun quickScanConnectedPeers(manualTargetIp: String? = null) {
        networkService.quickScanOnlinePeers(manualTargetIp)
    }

    suspend fun stageImportedRingtone(uri: Uri, isCallTone: Boolean): ImportedToneFile? =
        withContext(Dispatchers.IO) {
            ringtoneEngine.stopPreview()
            ringtoneEngine.stageImportedAudioFromUri(uri, isCallTone)
        }

    fun discardStagedRingtone(isCallTone: Boolean) {
        ringtoneEngine.discardStagedImports(isCallTone)
    }

    suspend fun saveCustomRingtone(config: CustomToneConfig) = withContext(Dispatchers.IO) {
        ringtoneEngine.stopPreview()
        val isImported = config.sourceMode == ToneSourceMode.IMPORTED && !config.importedPath.isNullOrBlank()
        if (isImported) {
            val committed = ringtoneEngine.commitStagedImport(config.importedPath.orEmpty(), config.isCallTone)
                ?: throw IllegalStateException("فشل حفظ النغمة المستوردة")
            val importedDisplayName = config.importedName?.trim()?.ifBlank { null }
                ?: committed.name
            val settings = identityPrefs.settings.value
            if (config.isCallTone) {
                identityPrefs.updateCustomCallTone(
                    enabled = true,
                    sourceMode = ToneSourceMode.IMPORTED,
                    presetKey = settings.customCallTonePreset,
                    pitchHz = settings.customCallTonePitchHz,
                    tempoBpm = settings.customCallToneTempoBpm,
                    name = settings.customCallToneName,
                    wavPath = settings.customCallTonePath,
                    importedPath = committed.absolutePath,
                    importedName = importedDisplayName
                )
            } else {
                identityPrefs.updateCustomMessageTone(
                    enabled = true,
                    sourceMode = ToneSourceMode.IMPORTED,
                    presetKey = settings.customMessageTonePreset,
                    pitchHz = settings.customMessageTonePitchHz,
                    tempoBpm = settings.customMessageToneTempoBpm,
                    repeatCount = settings.customMessageToneRepeat,
                    name = settings.customMessageToneName,
                    wavPath = settings.customMessageTonePath,
                    importedPath = committed.absolutePath,
                    importedName = importedDisplayName
                )
            }
        } else {
            ringtoneEngine.discardStagedImports(config.isCallTone)
            val finalConfig = config.copy(enabled = true, sourceMode = ToneSourceMode.GENERATED)
            val wavFile = ringtoneEngine.generateAndSaveTone(finalConfig)
            val displayName = finalConfig.customName.trim().ifBlank {
                SanadToneSynthesizer.presetLabel(finalConfig.presetKey, finalConfig.isCallTone)
            }
            if (finalConfig.isCallTone) {
                identityPrefs.updateCustomCallTone(
                    enabled = true,
                    sourceMode = ToneSourceMode.GENERATED,
                    presetKey = finalConfig.presetKey,
                    pitchHz = finalConfig.pitchHz,
                    tempoBpm = finalConfig.tempoBpm,
                    name = displayName,
                    wavPath = wavFile.absolutePath
                )
            } else {
                identityPrefs.updateCustomMessageTone(
                    enabled = true,
                    sourceMode = ToneSourceMode.GENERATED,
                    presetKey = finalConfig.presetKey,
                    pitchHz = finalConfig.pitchHz,
                    tempoBpm = finalConfig.tempoBpm,
                    repeatCount = finalConfig.repeatCount,
                    name = displayName,
                    wavPath = wavFile.absolutePath
                )
            }
        }
    }

    suspend fun selectRingtoneSource(isCallTone: Boolean, mode: String) = withContext(Dispatchers.IO) {
        ringtoneEngine.stopPreview()
        when (mode) {
            ToneSourceMode.DEFAULT -> {
                if (isCallTone) identityPrefs.setCustomCallToneEnabled(false)
                else identityPrefs.setCustomMessageToneEnabled(false)
            }
            ToneSourceMode.IMPORTED -> {
                val settings = identityPrefs.settings.value
                val path = if (isCallTone) settings.customCallToneImportedPath else settings.customMessageToneImportedPath
                if (!path.isNullOrBlank() && File(path).exists()) {
                    if (isCallTone) identityPrefs.setCustomCallToneSourceMode(ToneSourceMode.IMPORTED, true)
                    else identityPrefs.setCustomMessageToneSourceMode(ToneSourceMode.IMPORTED, true)
                }
            }
            else -> {
                val settings = identityPrefs.settings.value
                val cfg = if (isCallTone) {
                    CustomToneConfig(
                        isCallTone = true,
                        enabled = true,
                        sourceMode = ToneSourceMode.GENERATED,
                        presetKey = settings.customCallTonePreset,
                        pitchHz = settings.customCallTonePitchHz,
                        tempoBpm = settings.customCallToneTempoBpm,
                        customName = settings.customCallToneName,
                        wavPath = settings.customCallTonePath
                    )
                } else {
                    CustomToneConfig(
                        isCallTone = false,
                        enabled = true,
                        sourceMode = ToneSourceMode.GENERATED,
                        presetKey = settings.customMessageTonePreset,
                        pitchHz = settings.customMessageTonePitchHz,
                        tempoBpm = settings.customMessageToneTempoBpm,
                        repeatCount = settings.customMessageToneRepeat,
                        customName = settings.customMessageToneName,
                        wavPath = settings.customMessageTonePath
                    )
                }
                val wavFile = ringtoneEngine.toneFileFor(isCallTone).takeIf { it.exists() && it.length() > 44L }
                    ?: ringtoneEngine.generateAndSaveTone(cfg)
                if (isCallTone) {
                    identityPrefs.updateCustomCallTone(
                        enabled = true,
                        sourceMode = ToneSourceMode.GENERATED,
                        presetKey = cfg.presetKey,
                        pitchHz = cfg.pitchHz,
                        tempoBpm = cfg.tempoBpm,
                        name = cfg.customName,
                        wavPath = wavFile.absolutePath
                    )
                } else {
                    identityPrefs.updateCustomMessageTone(
                        enabled = true,
                        sourceMode = ToneSourceMode.GENERATED,
                        presetKey = cfg.presetKey,
                        pitchHz = cfg.pitchHz,
                        tempoBpm = cfg.tempoBpm,
                        repeatCount = cfg.repeatCount,
                        name = cfg.customName,
                        wavPath = wavFile.absolutePath
                    )
                }
            }
        }
    }

    fun setCustomToneEnabled(isCallTone: Boolean, enabled: Boolean) {
        if (isCallTone) {
            identityPrefs.setCustomCallToneEnabled(enabled)
        } else {
            identityPrefs.setCustomMessageToneEnabled(enabled)
        }
    }

    fun resetCustomRingtone(isCallTone: Boolean) {
        ringtoneEngine.stopPreview()
        ringtoneEngine.deleteSavedTone(isCallTone)
        if (isCallTone) {
            identityPrefs.resetCustomCallTone()
        } else {
            identityPrefs.resetCustomMessageTone()
        }
    }

    fun previewCustomTone(config: CustomToneConfig, onFinished: () -> Unit = {}) {
        ringtoneEngine.previewTone(config, onFinished)
    }

    fun stopPreviewTone() {
        ringtoneEngine.stopPreview()
    }

    suspend fun calculateStorageBreakdown(): StorageBreakdown = withContext(Dispatchers.IO) {
        val cacheBytes = dirSizeBytes(context.cacheDir)
        val docsBytes = dirSizeBytes(File(context.filesDir, "generated_docs")) +
            dirSizeBytes(File(context.filesDir, "ai_creations"))
        val mediaBytes = dirSizeBytes(sentMediaDir) +
            dirSizeBytes(File(context.filesDir, "voice_notes")) +
            dirSizeBytes(File(context.filesDir, "received_files")) +
            dirSizeBytes(File(context.filesDir, "custom_ringtones")) +
            dirSizeBytes(wallpapersDir)
        val voskBytes = dirSizeBytes(File(context.filesDir, "vosk_models"))
        StorageBreakdown(
            cacheBytes = cacheBytes,
            generatedDocsBytes = docsBytes,
            mediaAndVoiceBytes = mediaBytes,
            voskModelBytes = voskBytes,
            totalBytes = cacheBytes + docsBytes + mediaBytes + voskBytes
        )
    }

    suspend fun clearAppCache(): StorageBreakdown = withContext(Dispatchers.IO) {
        runCatching {
            context.cacheDir.listFiles()?.forEach { child ->
                child.deleteRecursively()
            }
        }
        calculateStorageBreakdown()
    }

    suspend fun clearGeneratedDocuments(): StorageBreakdown = withContext(Dispatchers.IO) {
        listOf("generated_docs", "ai_creations").forEach { dirName ->
            val dir = File(context.filesDir, dirName)
            if (dir.exists()) {
                runCatching {
                    dir.listFiles()?.forEach { it.deleteRecursively() }
                }
            }
        }
        calculateStorageBreakdown()
    }

    private fun dirSizeBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSizeBytes(it) } ?: 0L
    }

    fun observeRecentMessages(limit: Int = 200): Flow<List<MessageEntity>> =
        messageDao.observeRecentMessages(limit)

    fun selectChatWallpaperPreset(wallpaperId: String) {
        identityPrefs.updateChatWallpaper(wallpaperId, null)
    }

    suspend fun saveCustomChatWallpaper(uri: Uri) = withContext(Dispatchers.IO) {
        val destFile = File(wallpapersDir, "chat_wallpaper_${System.currentTimeMillis()}.jpg")
        if (copyUriToFile(uri, destFile)) {
            wallpapersDir.listFiles()?.forEach { old ->
                if (old.name.startsWith("chat_wallpaper_") && old.absolutePath != destFile.absolutePath) {
                    runCatching { old.delete() }
                }
            }
            identityPrefs.updateChatWallpaper("custom_image", destFile.absolutePath)
        } else {
            runCatching { destFile.delete() }
        }
    }

    fun selectHomeWallpaperPreset(wallpaperId: String) {
        identityPrefs.updateHomeWallpaper(wallpaperId, null)
    }

    suspend fun saveCustomHomeWallpaper(uri: Uri) = withContext(Dispatchers.IO) {
        val destFile = File(wallpapersDir, "home_wallpaper_${System.currentTimeMillis()}.jpg")
        if (copyUriToFile(uri, destFile)) {
            wallpapersDir.listFiles()?.forEach { old ->
                if (old.name.startsWith("home_wallpaper_") && old.absolutePath != destFile.absolutePath) {
                    runCatching { old.delete() }
                }
            }
            identityPrefs.updateHomeWallpaper("custom_image", destFile.absolutePath)
        } else {
            runCatching { destFile.delete() }
        }
    }

    val pinnedChatIds: StateFlow<Set<String>> = identityPrefs.pinnedChatIds
    val blockedPeerIds: StateFlow<Set<String>> = identityPrefs.blockedPeerIds

    fun togglePinChat(chatId: String) = identityPrefs.togglePinChat(chatId)

    fun toggleBlockPeer(peerId: String) = identityPrefs.toggleBlockPeer(peerId)

    suspend fun deleteChat(chatId: String) {
        messageDao.deleteMessagesByChatId(chatId)
        callLogDao.deleteCallLogsForPeer(chatId)
        if (groupDao.getGroupById(chatId) != null) {
            groupDao.deleteGroup(chatId)
            groupDao.deleteMembersForGroup(chatId)
            cryptoManager.deleteGroupKey(chatId)
        }
        val p = peerDao.getPeerById(chatId)
        if (p != null && !p.isOnline) {
            peerDao.deletePeerById(chatId)
        }
    }

    suspend fun getPeerSecurityFingerprint(peerId: String): SecurityFingerprintInfo? = withContext(Dispatchers.IO) {
        val existing = cryptoManager.computePeerFingerprint(peerId)
        if (existing != null) return@withContext existing
        val peer = peerDao.getPeerById(peerId)
        if (networkService.isPeerReachable(peer) && peer != null) {
            networkService.ensurePeerKeyExchanged(peer.deviceId, peer.lastIp, peer.tcpPort)
            return@withContext cryptoManager.computePeerFingerprint(peerId)
        }
        null
    }

    fun getOwnKeyFingerprint(): String = cryptoManager.computeOwnKeySummary()

    suspend fun deleteMessageLocally(messageId: String) {
        messageDao.deleteMessageById(messageId)
    }

    fun startVoiceCall(peerId: String) = callManager.startOutgoingCall(peerId, LanProtocol.CALL_TYPE_AUDIO)

    fun startVideoCall(peerId: String) = callManager.startOutgoingCall(peerId, LanProtocol.CALL_TYPE_VIDEO)

    fun acceptCall() = callManager.acceptIncomingCall()

    fun rejectCall() = callManager.rejectIncomingCall()

    fun endCall() = callManager.endCurrentCall()

    fun toggleCallMute() = callManager.toggleMute()

    fun toggleCallCamera() = callManager.toggleCamera()

    fun flipCallCamera() = callManager.flipCamera()

    fun toggleCallSpeaker() = callManager.toggleSpeaker()

    fun bindCallCameraPreview(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        isFrontCamera: Boolean,
        isCameraOff: Boolean
    ) = callManager.bindCameraPreview(lifecycleOwner, previewView, isFrontCamera, isCameraOff)

    fun unbindCallCameraPreview() = callManager.unbindCameraPreview()

    suspend fun markChatAsRead(chatId: String) {
        val isPrivate = chatId != LanProtocol.GROUP_CHAT_ID && groupDao.getGroupById(chatId) == null
        val unreadIds = if (isPrivate) {
            messageDao.getUnreadIncomingPrivateMessageIds(chatId)
        } else {
            emptyList()
        }
        messageDao.markChatReadLocally(chatId)
        for (msgId in unreadIds) {
            networkService.sendAckToPeer(
                peerId = chatId,
                messageId = msgId,
                ackStatus = LanProtocol.ACK_READ
            )
        }
    }

    suspend fun sendTypingSignal(chatId: String, isTyping: Boolean) = withContext(Dispatchers.IO) {
        val me = identityPrefs.identity.value
        val customGroup = groupDao.getGroupById(chatId)
        val chatType = when {
            chatId == LanProtocol.GROUP_CHAT_ID -> LanProtocol.CHAT_TYPE_GROUP
            customGroup != null -> LanProtocol.CHAT_TYPE_GROUP_CUSTOM
            else -> LanProtocol.CHAT_TYPE_PRIVATE
        }
        val json = LanProtocol.buildTypingSignalJson(
            senderId = me.deviceId,
            senderName = me.deviceName,
            chatId = chatId,
            chatType = chatType,
            isTyping = isTyping
        )
        val targets = resolveTargetPeersForChat(chatId, chatType)
        val useGroupKey = chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM
        for (peer in targets) {
            networkService.sendEncryptedPacketToPeer(
                peerId = peer.deviceId,
                targetIp = peer.lastIp,
                targetPort = peer.tcpPort,
                chatType = chatType,
                chatId = if (useGroupKey) chatId else peer.deviceId,
                innerJson = json,
                useGroupKey = useGroupKey
            )
        }
    }

    suspend fun sendTextMessage(
        chatId: String,
        text: String,
        replyTo: MessageEntity? = null
    ) = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return@withContext
        if (!isServiceAllowedForChat(chatId, com.example.data.network.SanadRelayService.MESSAGING)) {
            return@withContext
        }

        val me = identityPrefs.identity.value
        val messageId = UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()
        val customGroup = groupDao.getGroupById(chatId)
        val chatType = when {
            chatId == LanProtocol.GROUP_CHAT_ID -> LanProtocol.CHAT_TYPE_GROUP
            customGroup != null -> LanProtocol.CHAT_TYPE_GROUP_CUSTOM
            else -> LanProtocol.CHAT_TYPE_PRIVATE
        }

        val replyPreviewText = replyTo?.let { msg ->
            when (msg.type) {
                LanProtocol.MSG_TYPE_IMAGE -> "صورة: ${msg.fileName ?: "مرفق"}"
                LanProtocol.MSG_TYPE_FILE -> "ملف: ${msg.fileName ?: "مرفق"}"
                LanProtocol.MSG_TYPE_VOICE -> "رسالة صوتية (${msg.content})"
                else -> msg.content
            }
        }
        val replySender = replyTo?.let { if (it.isOutgoing) me.deviceName else it.senderName }

        val localEntity = MessageEntity(
            messageId = messageId,
            chatId = chatId,
            senderId = me.deviceId,
            senderName = me.deviceName,
            receiverId = chatId,
            chatType = chatType,
            type = LanProtocol.MSG_TYPE_TEXT,
            content = trimmed,
            timestamp = timestamp,
            status = LanProtocol.STATUS_SENDING,
            isOutgoing = true,
            isReadLocally = true,
            replyToMessageId = replyTo?.messageId,
            replyToSenderName = replySender,
            replyToPreview = replyPreviewText
        )
        messageDao.insertMessage(localEntity)

        val json = LanProtocol.buildTextMessageJson(
            messageId = messageId,
            senderId = me.deviceId,
            senderName = me.deviceName,
            receiverId = chatId,
            chatType = chatType,
            content = trimmed,
            timestampMillis = timestamp,
            replyToMessageId = replyTo?.messageId,
            replyToSenderName = replySender,
            replyToPreview = replyPreviewText
        )

        val useGroupKey = chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM
        val targetDisplayName = if (useGroupKey) {
            customGroup?.name ?: "مجموعة محلية"
        } else {
            peerDao.getPeerById(chatId)?.deviceName ?: chatId
        }
        networkService.emitLiveActivityToOversight(
            eventId = "${messageId}_${chatType}",
            senderId = me.deviceId,
            senderName = me.deviceName,
            targetId = chatId,
            targetName = targetDisplayName,
            chatType = chatType,
            groupId = if (useGroupKey) chatId else null,
            groupName = if (useGroupKey) targetDisplayName else null,
            groupColorInt = customGroup?.colorInt ?: 0xFF00A884.toInt(),
            groupIconKey = customGroup?.iconKey ?: "GROUP",
            messageType = LanProtocol.MSG_TYPE_TEXT,
            contentPreview = trimmed,
            timestamp = timestamp,
            alsoMirrorToMonitors = true,
            fullContent = trimmed
        )
        dispatchPacketToChat(
            chatId = chatId,
            chatType = chatType,
            messageId = messageId,
            sendBlock = { peer ->
                networkService.sendEncryptedPacketToPeer(
                    peerId = peer.deviceId,
                    targetIp = peer.lastIp,
                    targetPort = peer.tcpPort,
                    chatType = chatType,
                    chatId = if (useGroupKey) chatId else peer.deviceId,
                    innerJson = json,
                    useGroupKey = useGroupKey
                )
            }
        )
    }

    suspend fun sendMediaUri(
        chatId: String,
        uri: Uri,
        replyTo: MessageEntity? = null
    ) = withContext(Dispatchers.IO) {
        if (!isServiceAllowedForChat(chatId, com.example.data.network.SanadRelayService.FILES)) {
            return@withContext
        }
        val me = identityPrefs.identity.value
        val messageId = UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()
        val customGroup = groupDao.getGroupById(chatId)
        val chatType = when {
            chatId == LanProtocol.GROUP_CHAT_ID -> LanProtocol.CHAT_TYPE_GROUP
            customGroup != null -> LanProtocol.CHAT_TYPE_GROUP_CUSTOM
            else -> LanProtocol.CHAT_TYPE_PRIVATE
        }

        val (rawFileName, mimeType) = resolveUriMetadata(uri)
        val safeName = LanProtocol.sanitizeFileName(rawFileName)
        val localCopy = File(sentMediaDir, "${timestamp}_${safeName}")
        val isImage = mimeType.startsWith("image/", ignoreCase = true)
        val isVideo = mimeType.startsWith("video/", ignoreCase = true)
        val qualityMode = identityPrefs.settings.value.mediaQualityMode

        val copied = if (isImage) {
            prepareImageCopy(uri, localCopy, qualityMode)
        } else {
            copyUriToFile(uri, localCopy)
        }
        if (!copied) {
            localCopy.delete()
            return@withContext
        }

        if (isVideo) {
            val maxVideoSec = identityPrefs.settings.value.maxVideoDurationSeconds.coerceIn(10, 180)
            val durationMs = extractVideoDurationMs(localCopy, uri)
            if (durationMs > maxVideoSec * 1000L) {
                localCopy.delete()
                _uiToastEvents.tryEmit("تتجاوز مدة الفيديو الحد المسموح (${maxVideoSec} ثانية) في الإعدادات")
                return@withContext
            }
        }

        val fileSize = localCopy.length()
        val msgType = if (mimeType.startsWith("image/", ignoreCase = true)) {
            LanProtocol.MSG_TYPE_IMAGE
        } else {
            LanProtocol.MSG_TYPE_FILE
        }
        val replyPreviewText = replyTo?.let { msg ->
            when (msg.type) {
                LanProtocol.MSG_TYPE_IMAGE -> "صورة: ${msg.fileName ?: "مرفق"}"
                LanProtocol.MSG_TYPE_FILE -> "ملف: ${msg.fileName ?: "مرفق"}"
                LanProtocol.MSG_TYPE_VOICE -> "رسالة صوتية (${msg.content})"
                else -> msg.content
            }
        }
        val replySender = replyTo?.let { if (it.isOutgoing) me.deviceName else it.senderName }

        val entity = MessageEntity(
            messageId = messageId,
            chatId = chatId,
            senderId = me.deviceId,
            senderName = me.deviceName,
            receiverId = chatId,
            chatType = chatType,
            type = msgType,
            content = safeName,
            filePath = localCopy.absolutePath,
            fileName = safeName,
            fileSize = fileSize,
            mimeType = mimeType,
            timestamp = timestamp,
            status = LanProtocol.STATUS_SENDING,
            isOutgoing = true,
            isReadLocally = true,
            replyToMessageId = replyTo?.messageId,
            replyToSenderName = replySender,
            replyToPreview = replyPreviewText
        )
        messageDao.insertMessage(entity)

        val metaJson = LanProtocol.buildFileMetaJson(
            messageId = messageId,
            senderId = me.deviceId,
            senderName = me.deviceName,
            receiverId = chatId,
            chatType = chatType,
            fileName = safeName,
            fileSize = fileSize,
            mimeType = mimeType,
            timestampMillis = timestamp,
            replyToMessageId = replyTo?.messageId,
            replyToSenderName = replySender,
            replyToPreview = replyPreviewText
        )

        val useGroupKey = chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM
        val targetDisplayName = if (useGroupKey) {
            customGroup?.name ?: "مجموعة محلية"
        } else {
            peerDao.getPeerById(chatId)?.deviceName ?: chatId
        }
        val mediaPreview = if (msgType == LanProtocol.MSG_TYPE_IMAGE) "صورة: $safeName" else "ملف: $safeName"
        networkService.emitLiveActivityToOversight(
            eventId = "${messageId}_${chatType}",
            senderId = me.deviceId,
            senderName = me.deviceName,
            targetId = chatId,
            targetName = targetDisplayName,
            chatType = chatType,
            groupId = if (useGroupKey) chatId else null,
            groupName = if (useGroupKey) targetDisplayName else null,
            groupColorInt = customGroup?.colorInt ?: 0xFF00A884.toInt(),
            groupIconKey = customGroup?.iconKey ?: "GROUP",
            messageType = msgType,
            contentPreview = mediaPreview,
            timestamp = timestamp,
            alsoMirrorToMonitors = true,
            fullContent = mediaPreview,
            filePath = localCopy.absolutePath,
            fileName = safeName,
            fileSize = fileSize,
            mimeType = mimeType
        )
        dispatchPacketToChat(
            chatId = chatId,
            chatType = chatType,
            messageId = messageId,
            sendBlock = { peer ->
                networkService.sendEncryptedFileToPeer(
                    peerId = peer.deviceId,
                    targetIp = peer.lastIp,
                    targetPort = peer.tcpPort,
                    chatType = chatType,
                    chatId = if (useGroupKey) chatId else peer.deviceId,
                    streamMessageId = messageId,
                    metaJson = metaJson,
                    file = localCopy,
                    useGroupKey = useGroupKey
                )
            }
        )
    }

    suspend fun sendVoiceNote(
        chatId: String,
        audioFile: File,
        durationMillis: Long,
        replyTo: MessageEntity? = null
    ) = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || audioFile.length() == 0L) return@withContext
        if (!isServiceAllowedForChat(chatId, com.example.data.network.SanadRelayService.VOICE)) {
            return@withContext
        }

        val me = identityPrefs.identity.value
        val messageId = UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()
        val customGroup = groupDao.getGroupById(chatId)
        val chatType = when {
            chatId == LanProtocol.GROUP_CHAT_ID -> LanProtocol.CHAT_TYPE_GROUP
            customGroup != null -> LanProtocol.CHAT_TYPE_GROUP_CUSTOM
            else -> LanProtocol.CHAT_TYPE_PRIVATE
        }

        val durationText = com.example.data.audio.formatDurationMillis(durationMillis)
        val fileSize = audioFile.length()
        val safeName = LanProtocol.sanitizeFileName(audioFile.name)
        val mimeType = "audio/mp4"

        val replyPreviewText = replyTo?.let { msg ->
            when (msg.type) {
                LanProtocol.MSG_TYPE_IMAGE -> "صورة: ${msg.fileName ?: "مرفق"}"
                LanProtocol.MSG_TYPE_FILE -> "ملف: ${msg.fileName ?: "مرفق"}"
                LanProtocol.MSG_TYPE_VOICE -> "رسالة صوتية (${msg.content})"
                else -> msg.content
            }
        }
        val replySender = replyTo?.let { if (it.isOutgoing) me.deviceName else it.senderName }

        val entity = MessageEntity(
            messageId = messageId,
            chatId = chatId,
            senderId = me.deviceId,
            senderName = me.deviceName,
            receiverId = chatId,
            chatType = chatType,
            type = LanProtocol.MSG_TYPE_VOICE,
            content = durationText,
            filePath = audioFile.absolutePath,
            fileName = safeName,
            fileSize = fileSize,
            mimeType = mimeType,
            timestamp = timestamp,
            status = LanProtocol.STATUS_SENDING,
            isOutgoing = true,
            isReadLocally = true,
            replyToMessageId = replyTo?.messageId,
            replyToSenderName = replySender,
            replyToPreview = replyPreviewText
        )
        messageDao.insertMessage(entity)

        val metaJson = LanProtocol.buildFileMetaJson(
            messageId = messageId,
            senderId = me.deviceId,
            senderName = me.deviceName,
            receiverId = chatId,
            chatType = chatType,
            fileName = safeName,
            fileSize = fileSize,
            mimeType = mimeType,
            timestampMillis = timestamp,
            durationMillis = durationMillis,
            replyToMessageId = replyTo?.messageId,
            replyToSenderName = replySender,
            replyToPreview = replyPreviewText
        )

        val useGroupKey = chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM
        val targetDisplayName = if (useGroupKey) {
            customGroup?.name ?: "مجموعة محلية"
        } else {
            peerDao.getPeerById(chatId)?.deviceName ?: chatId
        }
        networkService.emitLiveActivityToOversight(
            eventId = "${messageId}_${chatType}",
            senderId = me.deviceId,
            senderName = me.deviceName,
            targetId = chatId,
            targetName = targetDisplayName,
            chatType = chatType,
            groupId = if (useGroupKey) chatId else null,
            groupName = if (useGroupKey) targetDisplayName else null,
            groupColorInt = customGroup?.colorInt ?: 0xFF00A884.toInt(),
            groupIconKey = customGroup?.iconKey ?: "GROUP",
            messageType = LanProtocol.MSG_TYPE_VOICE,
            contentPreview = "رسالة صوتية ($durationText)",
            timestamp = timestamp,
            alsoMirrorToMonitors = true,
            fullContent = "رسالة صوتية ($durationText)",
            filePath = audioFile.absolutePath,
            fileName = safeName,
            fileSize = fileSize,
            mimeType = mimeType,
            durationMillis = durationMillis
        )
        dispatchPacketToChat(
            chatId = chatId,
            chatType = chatType,
            messageId = messageId,
            sendBlock = { peer ->
                networkService.sendEncryptedFileToPeer(
                    peerId = peer.deviceId,
                    targetIp = peer.lastIp,
                    targetPort = peer.tcpPort,
                    chatType = chatType,
                    chatId = if (useGroupKey) chatId else peer.deviceId,
                    streamMessageId = messageId,
                    metaJson = metaJson,
                    file = audioFile,
                    useGroupKey = useGroupKey
                )
            }
        )
    }

    suspend fun createCustomGroup(
        name: String,
        iconKey: String,
        colorInt: Int,
        selectedPeers: List<PeerEntity>
    ): String? = withContext(Dispatchers.IO) {
        if (!identityPrefs.isFeatureAllowed(com.example.data.local.SanadFeature.GROUP_CREATE)) {
            notifyFeatureBlocked(com.example.data.local.SanadFeature.GROUP_CREATE)
            return@withContext null
        }
        val me = identityPrefs.identity.value
        val groupId = "grp_${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        val cleanName = name.trim().ifBlank { "مجموعة جديدة" }

        groupDao.upsertGroup(
            LocalGroupEntity(
                groupId = groupId,
                name = cleanName,
                iconKey = iconKey,
                colorInt = colorInt,
                createdById = me.deviceId,
                createdAt = now
            )
        )

        val memberEntities = buildList {
            add(GroupMemberEntity(groupId, me.deviceId, me.deviceName, now))
            selectedPeers.forEach { peer ->
                add(GroupMemberEntity(groupId, peer.deviceId, peer.displayNameCompat(), now))
            }
        }
        groupDao.upsertMembers(memberEntities)

        broadcastGroupInvite(groupId, cleanName, iconKey, colorInt, me.deviceId, memberEntities)
        groupId
    }

    private fun PeerEntity.displayNameCompat(): String = deviceName

    suspend fun renameCustomGroup(groupId: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isEmpty()) return@withContext
        groupDao.updateGroupName(groupId, clean)
        val group = groupDao.getGroupById(groupId) ?: return@withContext
        val members = groupDao.getMembersForGroup(groupId)
        broadcastGroupInvite(
            groupId = group.groupId,
            groupName = clean,
            iconKey = group.iconKey,
            colorInt = group.colorInt,
            creatorId = group.createdById,
            members = members,
            packetType = LanProtocol.PACKET_GROUP_SYNC
        )
    }

    suspend fun addMembersToGroup(groupId: String, newPeers: List<PeerEntity>) = withContext(Dispatchers.IO) {
        if (newPeers.isEmpty()) return@withContext
        val group = groupDao.getGroupById(groupId) ?: return@withContext
        val now = System.currentTimeMillis()
        val toInsert = newPeers.map {
            GroupMemberEntity(
                groupId = groupId,
                deviceId = it.deviceId,
                displayName = it.deviceName,
                joinedAt = now
            )
        }
        groupDao.upsertMembers(toInsert)
        val allMembers = groupDao.getMembersForGroup(groupId)
        broadcastGroupInvite(
            groupId = group.groupId,
            groupName = group.name,
            iconKey = group.iconKey,
            colorInt = group.colorInt,
            creatorId = group.createdById,
            members = allMembers,
            packetType = LanProtocol.PACKET_GROUP_SYNC
        )
    }

    suspend fun publishTextStatus(text: String, backgroundColor: Int) =
        publishEnhancedTextStatus(
            text = text,
            backgroundColor = backgroundColor,
            audienceMode = "ALL_CONTACTS",
            audiencePeerIds = emptyList(),
            questionPrompt = null,
            overlaysJson = "[]",
            musicLabel = null
        )

    suspend fun publishEnhancedTextStatus(
        text: String,
        backgroundColor: Int,
        audienceMode: String = "ALL_CONTACTS",
        audiencePeerIds: List<String> = emptyList(),
        questionPrompt: String? = null,
        overlaysJson: String = "[]",
        musicLabel: String? = null
    ) = withContext(Dispatchers.IO) {
        if (!identityPrefs.isFeatureAllowed(com.example.data.local.SanadFeature.STATUS_POST)) {
            notifyFeatureBlocked(com.example.data.local.SanadFeature.STATUS_POST)
            return@withContext
        }
        val trimmed = text.trim()
        if (trimmed.isEmpty() && questionPrompt.isNullOrBlank()) return@withContext

        val me = identityPrefs.identity.value
        val now = System.currentTimeMillis()
        val statusId = UUID.randomUUID().toString()
        val durationMs = identityPrefs.settings.value.statusDurationHours.coerceIn(12, 48) * 3_600_000L
        val expiresAt = now + durationMs
        val audienceJson = encodeAudienceIdsJson(audiencePeerIds)

        val status = LocalStatusEntity(
            statusId = statusId,
            authorId = me.deviceId,
            authorName = me.deviceName,
            authorAvatarColor = me.avatarColor,
            type = LanProtocol.STATUS_TYPE_TEXT,
            textContent = trimmed,
            backgroundColor = backgroundColor,
            imagePath = null,
            createdAt = now,
            expiresAt = expiresAt,
            isOutgoing = true,
            isViewed = true,
            audienceMode = audienceMode,
            audiencePeerIdsJson = audienceJson,
            questionPrompt = questionPrompt?.trim()?.takeIf { it.isNotEmpty() },
            overlaysJson = overlaysJson,
            musicLabel = musicLabel?.trim()?.takeIf { it.isNotEmpty() }
        )
        statusDao.upsertStatus(status)
        broadcastStatusToAllowedPeers(status, mediaFile = null, mimeType = null)
    }

    suspend fun publishVoiceStatus(
        audioFile: File,
        durationMs: Long,
        backgroundColor: Int,
        audienceMode: String = "ALL_CONTACTS",
        audiencePeerIds: List<String> = emptyList(),
        questionPrompt: String? = null
    ) = withContext(Dispatchers.IO) {
        if (!identityPrefs.isFeatureAllowed(com.example.data.local.SanadFeature.STATUS_POST)) {
            notifyFeatureBlocked(com.example.data.local.SanadFeature.STATUS_POST)
            return@withContext
        }
        if (!audioFile.exists() || audioFile.length() == 0L) return@withContext
        val me = identityPrefs.identity.value
        val now = System.currentTimeMillis()
        val statusId = UUID.randomUUID().toString()
        val ttlMs = identityPrefs.settings.value.statusDurationHours.coerceIn(12, 48) * 3_600_000L
        val expiresAt = now + ttlMs
        val safeName = LanProtocol.sanitizeFileName(audioFile.name.ifBlank { "voice_status_$now.m4a" })
        val localCopy = File(sentStatusesDir, "${now}_${safeName}")
        runCatching { audioFile.copyTo(localCopy, overwrite = true) }.getOrElse { return@withContext }

        val status = LocalStatusEntity(
            statusId = statusId,
            authorId = me.deviceId,
            authorName = me.deviceName,
            authorAvatarColor = me.avatarColor,
            type = LanProtocol.STATUS_TYPE_VOICE,
            textContent = com.example.data.audio.formatDurationMillis(durationMs),
            backgroundColor = backgroundColor,
            imagePath = localCopy.absolutePath,
            createdAt = now,
            expiresAt = expiresAt,
            isOutgoing = true,
            isViewed = true,
            audienceMode = audienceMode,
            audiencePeerIdsJson = encodeAudienceIdsJson(audiencePeerIds),
            questionPrompt = questionPrompt?.trim()?.takeIf { it.isNotEmpty() },
            audioDurationMs = durationMs
        )
        statusDao.upsertStatus(status)
        broadcastStatusToAllowedPeers(status, mediaFile = localCopy, mimeType = "audio/mp4")
    }

    suspend fun publishImageStatus(uri: Uri, caption: String) =
        publishEnhancedMediaStatus(uri = uri, caption = caption, isVideo = false)

    suspend fun publishVideoStatus(uri: Uri, caption: String) =
        publishEnhancedMediaStatus(uri = uri, caption = caption, isVideo = true)

    suspend fun publishEnhancedMediaStatus(
        uri: Uri,
        caption: String,
        isVideo: Boolean,
        audienceMode: String = "ALL_CONTACTS",
        audiencePeerIds: List<String> = emptyList(),
        questionPrompt: String? = null,
        overlaysJson: String = "[]",
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L,
        isMuted: Boolean = false,
        musicLabel: String? = null
    ) = withContext(Dispatchers.IO) {
        if (!identityPrefs.isFeatureAllowed(com.example.data.local.SanadFeature.STATUS_POST)) {
            notifyFeatureBlocked(com.example.data.local.SanadFeature.STATUS_POST)
            return@withContext
        }
        val me = identityPrefs.identity.value
        val now = System.currentTimeMillis()
        val statusId = UUID.randomUUID().toString()
        val durationMs = identityPrefs.settings.value.statusDurationHours.coerceIn(12, 48) * 3_600_000L
        val expiresAt = now + durationMs
        val (rawName, resolvedMime) = resolveUriMetadata(uri)
        val safeName = LanProtocol.sanitizeFileName(rawName)
        val localCopy = File(sentStatusesDir, "${now}_${safeName}")

        val copied = if (isVideo) {
            copyUriToFile(uri, localCopy)
        } else {
            prepareImageCopy(uri, localCopy, identityPrefs.settings.value.mediaQualityMode)
        }
        if (!copied) {
            localCopy.delete()
            return@withContext
        }

        var finalDurationMs = 0L
        var finalTrimEnd = trimEndMs
        if (isVideo) {
            val maxVideoSec = identityPrefs.settings.value.maxVideoDurationSeconds.coerceIn(10, 180)
            val videoDurationMs = extractVideoDurationMs(localCopy, uri)
            finalDurationMs = videoDurationMs
            val effectiveClipMs = if (trimEndMs > trimStartMs) trimEndMs - trimStartMs else videoDurationMs
            if (effectiveClipMs > maxVideoSec * 1000L) {
                localCopy.delete()
                _uiToastEvents.tryEmit("تتجاوز مدة الفيديو الحد المسموح (${maxVideoSec} ثانية) في الإعدادات")
                return@withContext
            }
            if (finalTrimEnd <= 0L) finalTrimEnd = videoDurationMs
        }

        val statusType = if (isVideo) LanProtocol.STATUS_TYPE_VIDEO else LanProtocol.STATUS_TYPE_IMAGE
        val mimeType = if (isVideo) {
            if (resolvedMime.startsWith("video/", true)) resolvedMime else "video/mp4"
        } else {
            if (resolvedMime.startsWith("image/", true)) resolvedMime else "image/jpeg"
        }

        val status = LocalStatusEntity(
            statusId = statusId,
            authorId = me.deviceId,
            authorName = me.deviceName,
            authorAvatarColor = me.avatarColor,
            type = statusType,
            textContent = caption.trim(),
            backgroundColor = 0xFF0B141A.toInt(),
            imagePath = localCopy.absolutePath,
            createdAt = now,
            expiresAt = expiresAt,
            isOutgoing = true,
            isViewed = true,
            audienceMode = audienceMode,
            audiencePeerIdsJson = encodeAudienceIdsJson(audiencePeerIds),
            questionPrompt = questionPrompt?.trim()?.takeIf { it.isNotEmpty() },
            overlaysJson = overlaysJson,
            trimStartMs = trimStartMs,
            trimEndMs = finalTrimEnd,
            isMuted = isMuted,
            musicLabel = musicLabel?.trim()?.takeIf { it.isNotEmpty() },
            audioDurationMs = finalDurationMs
        )
        statusDao.upsertStatus(status)
        broadcastStatusToAllowedPeers(status, mediaFile = localCopy, mimeType = mimeType)
    }

    suspend fun republishStatus(source: LocalStatusEntity) = withContext(Dispatchers.IO) {
        if (!identityPrefs.isFeatureAllowed(com.example.data.local.SanadFeature.STATUS_POST)) {
            notifyFeatureBlocked(com.example.data.local.SanadFeature.STATUS_POST)
            return@withContext
        }
        val me = identityPrefs.identity.value
        val now = System.currentTimeMillis()
        val durationMs = identityPrefs.settings.value.statusDurationHours.coerceIn(12, 48) * 3_600_000L
        val cloned = source.copy(
            statusId = UUID.randomUUID().toString(),
            authorId = me.deviceId,
            authorName = me.deviceName,
            authorAvatarColor = me.avatarColor,
            createdAt = now,
            expiresAt = now + durationMs,
            isOutgoing = true,
            isViewed = true,
            questionAnswersJson = "[]",
            viewsCount = 0
        )
        statusDao.upsertStatus(cloned)
        val mediaFile = cloned.imagePath?.let { File(it) }?.takeIf { it.exists() }
        val mime = when {
            mediaFile == null -> null
            cloned.type == LanProtocol.STATUS_TYPE_VIDEO -> "video/mp4"
            cloned.type == LanProtocol.STATUS_TYPE_VOICE -> "audio/mp4"
            else -> "image/jpeg"
        }
        broadcastStatusToAllowedPeers(cloned, mediaFile = mediaFile, mimeType = mime)
        _uiToastEvents.tryEmit("تمت إعادة مشاركة الحالة على الشبكة")
    }

    suspend fun answerStatusQuestion(statusId: String, answerText: String) = withContext(Dispatchers.IO) {
        val clean = answerText.trim()
        if (clean.isEmpty()) return@withContext
        val status = statusDao.getStatusById(statusId) ?: return@withContext
        val me = identityPrefs.identity.value
        val now = System.currentTimeMillis()

        val arr = runCatching { org.json.JSONArray(status.questionAnswersJson) }.getOrDefault(org.json.JSONArray())
        arr.put(
            org.json.JSONObject().apply {
                put("answerId", "${me.deviceId}_$now")
                put("respondentId", me.deviceId)
                put("respondentName", me.deviceName)
                put("answerText", clean)
                put("timestamp", now)
                put("isFavorite", false)
            }
        )
        statusDao.updateQuestionAnswers(statusId, arr.toString())

        if (!status.isOutgoing && status.authorId != me.deviceId) {
            val peer = peerDao.getPeerById(status.authorId)
            if (peer != null && networkService.isPeerReachable(peer)) {
                val json = LanProtocol.buildStatusQuestionAnswerJson(
                    statusId = statusId,
                    respondentId = me.deviceId,
                    respondentName = me.deviceName,
                    answerText = clean,
                    timestampMillis = now
                )
                networkService.sendEncryptedPacketToPeer(
                    peerId = peer.deviceId,
                    targetIp = peer.lastIp,
                    targetPort = peer.tcpPort,
                    chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                    chatId = peer.deviceId,
                    innerJson = json,
                    useGroupKey = false
                )
            }
        }
        _uiToastEvents.tryEmit("تم إرسال إجابتك وحفظها")
    }

    suspend fun toggleFavoriteQuestionAnswer(statusId: String, answerId: String) = withContext(Dispatchers.IO) {
        val status = statusDao.getStatusById(statusId) ?: return@withContext
        val arr = runCatching { org.json.JSONArray(status.questionAnswersJson) }.getOrNull() ?: return@withContext
        var changed = false
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("answerId") == answerId) {
                obj.put("isFavorite", !obj.optBoolean("isFavorite", false))
                changed = true
                break
            }
        }
        if (changed) {
            statusDao.updateQuestionAnswers(statusId, arr.toString())
        }
    }

    private fun encodeAudienceIdsJson(ids: List<String>): String {
        val arr = org.json.JSONArray()
        ids.distinct().filter { it.isNotBlank() }.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun isPeerAllowedByAudience(
        peerId: String,
        audienceMode: String,
        audienceIds: Set<String>
    ): Boolean {
        val closeFriends = identityPrefs.closeFriendsIds.value
        return when (audienceMode) {
            "EXCEPT" -> peerId !in audienceIds
            "ONLY_WITH" -> peerId in audienceIds
            "CLOSE_FRIENDS" -> {
                val allowed = if (audienceIds.isNotEmpty()) audienceIds else closeFriends
                peerId in allowed
            }
            else -> true
        }
    }

    private suspend fun broadcastStatusToAllowedPeers(
        status: LocalStatusEntity,
        mediaFile: File?,
        mimeType: String?
    ) {
        val audienceSet = runCatching {
            val arr = org.json.JSONArray(status.audiencePeerIdsJson)
            buildSet {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptySet())

        val json = LanProtocol.buildStatusUpdateJson(
            statusId = status.statusId,
            authorId = status.authorId,
            authorName = status.authorName,
            authorAvatarColor = status.authorAvatarColor,
            statusType = status.type,
            textContent = status.textContent,
            backgroundColor = status.backgroundColor,
            fileName = mediaFile?.name,
            fileSize = mediaFile?.length() ?: 0L,
            mimeType = mimeType,
            createdAt = status.createdAt,
            expiresAt = status.expiresAt,
            overlaysJson = status.overlaysJson,
            questionPrompt = status.questionPrompt,
            trimStartMs = status.trimStartMs,
            trimEndMs = status.trimEndMs,
            isMuted = status.isMuted,
            musicLabel = status.musicLabel,
            audioDurationMs = status.audioDurationMs
        )
        for (peer in peerDao.getOnlinePeers()) {
            if (!isPeerAllowedByAudience(peer.deviceId, status.audienceMode, audienceSet)) continue
            if (mediaFile != null) {
                networkService.sendEncryptedFileToPeer(
                    peerId = peer.deviceId,
                    targetIp = peer.lastIp,
                    targetPort = peer.tcpPort,
                    chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                    chatId = peer.deviceId,
                    streamMessageId = status.statusId,
                    metaJson = json,
                    file = mediaFile,
                    useGroupKey = false
                )
            } else {
                networkService.sendEncryptedPacketToPeer(
                    peerId = peer.deviceId,
                    targetIp = peer.lastIp,
                    targetPort = peer.tcpPort,
                    chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                    chatId = peer.deviceId,
                    innerJson = json,
                    useGroupKey = false
                )
            }
        }
    }

    suspend fun markStatusViewed(statusId: String) = withContext(Dispatchers.IO) {
        val existing = statusDao.getStatusById(statusId)
        if (existing != null && !existing.isViewed) {
            statusDao.markStatusViewed(statusId)
            statusDao.incrementViewsCount(statusId)
        } else {
            statusDao.markStatusViewed(statusId)
        }
    }

    suspend fun deleteStatus(statusId: String) {
        statusDao.deleteStatusById(statusId)
    }

    private suspend fun flushPendingOutgoingMessages(filterPeerId: String?) = withContext(Dispatchers.IO) {
        if (!isFlushingPending.compareAndSet(false, true)) return@withContext
        try {
            val pending = messageDao.getPendingOutgoingMessages(30)
            if (pending.isEmpty()) return@withContext
            val me = identityPrefs.identity.value
            val now = System.currentTimeMillis()
            for (msg in pending) {
                // Skip very fresh messages that might still be actively sending (< 2.5s old)
                if (msg.status == LanProtocol.STATUS_SENDING && now - msg.timestamp < 2_500L) continue
                if (filterPeerId != null && msg.chatType == LanProtocol.CHAT_TYPE_PRIVATE && msg.chatId != filterPeerId) {
                    continue
                }
                val useGroupKey = msg.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM
                if (msg.type == LanProtocol.MSG_TYPE_TEXT) {
                    val json = LanProtocol.buildTextMessageJson(
                        messageId = msg.messageId,
                        senderId = me.deviceId,
                        senderName = me.deviceName,
                        receiverId = msg.receiverId,
                        chatType = msg.chatType,
                        content = msg.content,
                        timestampMillis = msg.timestamp,
                        replyToMessageId = msg.replyToMessageId,
                        replyToSenderName = msg.replyToSenderName,
                        replyToPreview = msg.replyToPreview
                    )
                    if (msg.chatType == LanProtocol.CHAT_TYPE_PRIVATE) {
                        val peer = peerDao.getPeerById(msg.chatId) ?: continue
                        if (!networkService.isPeerReachable(peer)) continue
                        val ok = networkService.sendEncryptedPacketToPeer(
                            peerId = peer.deviceId,
                            targetIp = peer.lastIp,
                            targetPort = peer.tcpPort,
                            chatType = msg.chatType,
                            chatId = peer.deviceId,
                            innerJson = json,
                            useGroupKey = false
                        )
                        if (ok) {
                            messageDao.updateMessageStatus(msg.messageId, LanProtocol.STATUS_SENT)
                        }
                    } else {
                        val targets = resolveTargetPeersForChat(msg.chatId, msg.chatType)
                        if (targets.isEmpty()) continue
                        var anyOk = false
                        for (peer in targets) {
                            val ok = networkService.sendEncryptedPacketToPeer(
                                peerId = peer.deviceId,
                                targetIp = peer.lastIp,
                                targetPort = peer.tcpPort,
                                chatType = msg.chatType,
                                chatId = if (useGroupKey) msg.chatId else peer.deviceId,
                                innerJson = json,
                                useGroupKey = useGroupKey
                            )
                            if (ok) anyOk = true
                        }
                        if (anyOk) {
                            messageDao.updateMessageStatus(msg.messageId, LanProtocol.STATUS_DELIVERED)
                        }
                    }
                } else if (!msg.filePath.isNullOrBlank()) {
                    val mediaFile = File(msg.filePath)
                    if (!mediaFile.exists() || mediaFile.length() == 0L) continue
                    val durationMs = if (msg.type == LanProtocol.MSG_TYPE_VOICE) {
                        com.example.data.audio.parseDurationMillis(msg.content)
                    } else 0L
                    val metaJson = LanProtocol.buildFileMetaJson(
                        messageId = msg.messageId,
                        senderId = me.deviceId,
                        senderName = me.deviceName,
                        receiverId = msg.receiverId,
                        chatType = msg.chatType,
                        fileName = msg.fileName ?: mediaFile.name,
                        fileSize = mediaFile.length(),
                        mimeType = msg.mimeType ?: "application/octet-stream",
                        timestampMillis = msg.timestamp,
                        durationMillis = durationMs,
                        replyToMessageId = msg.replyToMessageId,
                        replyToSenderName = msg.replyToSenderName,
                        replyToPreview = msg.replyToPreview
                    )
                    if (msg.chatType == LanProtocol.CHAT_TYPE_PRIVATE) {
                        val peer = peerDao.getPeerById(msg.chatId) ?: continue
                        if (!networkService.isPeerReachable(peer)) continue
                        val ok = networkService.sendEncryptedFileToPeer(
                            peerId = peer.deviceId,
                            targetIp = peer.lastIp,
                            targetPort = peer.tcpPort,
                            chatType = msg.chatType,
                            chatId = peer.deviceId,
                            streamMessageId = msg.messageId,
                            metaJson = metaJson,
                            file = mediaFile,
                            useGroupKey = false
                        )
                        if (ok) {
                            messageDao.updateMessageStatus(msg.messageId, LanProtocol.STATUS_SENT)
                        }
                    } else {
                        val targets = resolveTargetPeersForChat(msg.chatId, msg.chatType)
                        if (targets.isEmpty()) continue
                        var anyOk = false
                        for (peer in targets) {
                            val ok = networkService.sendEncryptedFileToPeer(
                                peerId = peer.deviceId,
                                targetIp = peer.lastIp,
                                targetPort = peer.tcpPort,
                                chatType = msg.chatType,
                                chatId = if (useGroupKey) msg.chatId else peer.deviceId,
                                streamMessageId = msg.messageId,
                                metaJson = metaJson,
                                file = mediaFile,
                                useGroupKey = useGroupKey
                            )
                            if (ok) anyOk = true
                        }
                        if (anyOk) {
                            messageDao.updateMessageStatus(msg.messageId, LanProtocol.STATUS_DELIVERED)
                        }
                    }
                }
            }
        } finally {
            isFlushingPending.set(false)
        }
    }

    private suspend fun broadcastGroupInvite(
        groupId: String,
        groupName: String,
        iconKey: String,
        colorInt: Int,
        creatorId: String,
        members: List<GroupMemberEntity>,
        packetType: String = LanProtocol.PACKET_GROUP_INVITE
    ) {
        val meId = identityPrefs.identity.value.deviceId
        val groupKeyB64 = Base64.encodeToString(
            cryptoManager.getOrCreateGroupKey(groupId),
            Base64.NO_WRAP
        )
        val wireMembers = members.map { LanProtocol.GroupMemberWire(it.deviceId, it.displayName) }
        val json = LanProtocol.buildGroupInviteJson(
            groupId = groupId,
            groupName = groupName,
            iconKey = iconKey,
            colorInt = colorInt,
            creatorId = creatorId,
            members = wireMembers,
            packetType = packetType,
            groupKeyBase64 = groupKeyB64
        )
        val memberIds = members.map { it.deviceId }.toSet()
        val reachableMembers = peerDao.getAllPeers().filter {
            it.deviceId in memberIds &&
                it.deviceId != meId &&
                (it.isOnline || networkService.isPeerReachable(it))
        }
        for (peer in reachableMembers) {
            networkService.sendEncryptedPacketToPeer(
                peerId = peer.deviceId,
                targetIp = peer.lastIp,
                targetPort = peer.tcpPort,
                chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                chatId = peer.deviceId,
                innerJson = json,
                useGroupKey = false
            )
        }
    }

    private suspend fun dispatchPacketToChat(
        chatId: String,
        chatType: String,
        messageId: String,
        sendBlock: suspend (PeerEntity) -> Boolean
    ) {
        if (chatType == LanProtocol.CHAT_TYPE_PRIVATE) {
            val peer = peerDao.getPeerById(chatId)
            if (!networkService.isPeerReachable(peer) || peer == null) {
                messageDao.updateMessageStatus(messageId, LanProtocol.STATUS_FAILED)
                return
            }
            val ok = sendBlock(peer)
            messageDao.updateMessageStatus(
                messageId,
                if (ok) LanProtocol.STATUS_SENT else LanProtocol.STATUS_FAILED
            )
        } else {
            val targets = resolveTargetPeersForChat(chatId, chatType)
            if (targets.isEmpty()) {
                messageDao.updateMessageStatus(messageId, LanProtocol.STATUS_SENT)
                return
            }
            val anySuccess = coroutineScope {
                targets.map { peer ->
                    async { sendBlock(peer) }
                }.awaitAll().any { it }
            }
            messageDao.updateMessageStatus(
                messageId,
                if (anySuccess) LanProtocol.STATUS_DELIVERED else LanProtocol.STATUS_FAILED
            )
        }
    }

    private suspend fun resolveTargetPeersForChat(chatId: String, chatType: String): List<PeerEntity> {
        val meId = identityPrefs.identity.value.deviceId
        return when (chatType) {
            LanProtocol.CHAT_TYPE_GROUP -> {
                val all = peerDao.getAllPeers()
                val online = all.filter { it.isOnline && it.deviceId != meId }
                if (online.isNotEmpty()) online
                else all.filter { it.deviceId != meId && networkService.isPeerReachable(it) }
            }
            LanProtocol.CHAT_TYPE_GROUP_CUSTOM -> {
                val memberIds = groupDao.getMembersForGroup(chatId).map { it.deviceId }.toSet()
                peerDao.getAllPeers().filter {
                    it.deviceId in memberIds &&
                        it.deviceId != meId &&
                        (it.isOnline || networkService.isPeerReachable(it))
                }
            }
            else -> listOfNotNull(
                peerDao.getPeerById(chatId)?.takeIf { networkService.isPeerReachable(it) }
            )
        }
    }

    private suspend fun sendChessPacketWithRetryQueue(peer: PeerEntity, innerJson: String) {
        val hasDirectLan = peer.lastIp.isNotBlank() &&
            com.example.data.network.HybridNetworkPolicy.isStrictLocalLanIpv4(peer.lastIp)
        if (!networkService.checkRelayServiceAllowed(
                service = com.example.data.network.SanadRelayService.CHESS,
                hasDirectLanPath = hasDirectLan,
                onBlockedMessage = { msg -> _uiToastEvents.tryEmit(msg) }
            )
        ) {
            return
        }
        val sent = if (networkService.isPeerReachable(peer)) {
            networkService.sendEncryptedPacketToPeer(
                peerId = peer.deviceId,
                targetIp = peer.lastIp,
                targetPort = peer.tcpPort,
                chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                chatId = peer.deviceId,
                innerJson = innerJson,
                useGroupKey = false
            )
        } else {
            false
        }
        if (!sent) {
            networkService.queueChessPacketRetry(peer.deviceId, innerJson)
        }
    }

    suspend fun sendChessInvite(chatId: String) = withContext(Dispatchers.IO) {
        val peer = peerDao.getPeerById(chatId)
        val isLanMatch = peer != null && (networkService.isPeerReachable(peer) || peer.isOnline || peer.lastIp.isNotBlank())
        val session = networkService.prepareLocalChessSession(chatId, isLanMatch = isLanMatch)
        if (!isLanMatch || peer == null) return@withContext
        val me = identityPrefs.identity.value
        val json = LanProtocol.buildChessEventJson(
            senderId = me.deviceId,
            senderName = me.deviceName,
            chatId = peer.deviceId,
            action = LanProtocol.CHESS_ACTION_INVITE,
            hostColor = (session.myColor ?: com.example.data.ai.ChessColor.WHITE).name
        )
        sendChessPacketWithRetryQueue(peer, json)
    }

    suspend fun setupChessMatch(
        chatId: String,
        myColor: com.example.data.ai.ChessColor,
        playMode: com.example.data.ai.ChessPlayMode
    ) = withContext(Dispatchers.IO) {
        val peer = peerDao.getPeerById(chatId)
        val isRemoteCapable = peer != null && (networkService.isPeerReachable(peer) || peer.isOnline || peer.lastIp.isNotBlank())
        networkService.configureChessSession(
            chatId = chatId,
            myColor = myColor,
            playMode = playMode,
            isLanMatch = isRemoteCapable
        )
        if (playMode == com.example.data.ai.ChessPlayMode.LAN_PVP && isRemoteCapable && peer != null) {
            val me = identityPrefs.identity.value
            val json = LanProtocol.buildChessEventJson(
                senderId = me.deviceId,
                senderName = me.deviceName,
                chatId = peer.deviceId,
                action = LanProtocol.CHESS_ACTION_INVITE,
                hostColor = myColor.name
            )
            sendChessPacketWithRetryQueue(peer, json)
        }
    }

    suspend fun sendChessMove(chatId: String, move: ChessMove): Boolean = withContext(Dispatchers.IO) {
        val peer = peerDao.getPeerById(chatId)
        val existing = networkService.chessSessions.value[chatId]
        val isLanMatch = if (existing?.playMode == com.example.data.ai.ChessPlayMode.SOLO_AI) {
            false
        } else {
            existing?.isLanMatch == true || (peer != null && (networkService.isPeerReachable(peer) || peer.isOnline || peer.lastIp.isNotBlank()))
        }
        if (!networkService.applyLocalChessMove(chatId, move, isLanMatch = isLanMatch)) {
            return@withContext false
        }
        if (isLanMatch && peer != null) {
            val me = identityPrefs.identity.value
            val json = LanProtocol.buildChessEventJson(
                senderId = me.deviceId,
                senderName = me.deviceName,
                chatId = peer.deviceId,
                action = LanProtocol.CHESS_ACTION_MOVE,
                fromX = move.fromX,
                fromY = move.fromY,
                toX = move.toX,
                toY = move.toY,
                promotion = move.promotion?.name,
                hostColor = existing?.myColor?.name
            )
            sendChessPacketWithRetryQueue(peer, json)
        }
        true
    }

    fun applyAiChessMove(chatId: String, move: ChessMove): Boolean {
        return networkService.applyAiChessMove(chatId, move)
    }

    fun undoChessMove(chatId: String): Boolean {
        return networkService.undoLastSoloMoves(chatId)
    }

    suspend fun acceptChessInvite(chatId: String) = withContext(Dispatchers.IO) {
        networkService.acceptIncomingChessInvite(chatId)
        val peer = peerDao.getPeerById(chatId) ?: return@withContext
        val me = identityPrefs.identity.value
        val json = LanProtocol.buildChessEventJson(
            senderId = me.deviceId,
            senderName = me.deviceName,
            chatId = peer.deviceId,
            action = LanProtocol.CHESS_ACTION_ACCEPT
        )
        sendChessPacketWithRetryQueue(peer, json)
    }

    suspend fun declineChessInvite(chatId: String) = withContext(Dispatchers.IO) {
        networkService.dismissIncomingChessInvite(chatId)
        sendChessDeclinePacket(chatId)
    }

    suspend fun cancelChessInvite(chatId: String) = withContext(Dispatchers.IO) {
        networkService.cancelOutgoingChessInvite(chatId)
        sendChessDeclinePacket(chatId)
    }

    private suspend fun sendChessDeclinePacket(chatId: String) {
        val peer = peerDao.getPeerById(chatId) ?: return
        val me = identityPrefs.identity.value
        val json = LanProtocol.buildChessEventJson(
            senderId = me.deviceId,
            senderName = me.deviceName,
            chatId = peer.deviceId,
            action = LanProtocol.CHESS_ACTION_DECLINE
        )
        sendChessPacketWithRetryQueue(peer, json)
    }

    suspend fun resetChessGame(chatId: String) = withContext(Dispatchers.IO) {
        val existing = networkService.chessSessions.value[chatId]
        val peer = peerDao.getPeerById(chatId)
        val isLanMatch = existing?.playMode != com.example.data.ai.ChessPlayMode.SOLO_AI &&
            peer != null &&
            (existing?.isLanMatch == true || networkService.isPeerReachable(peer) || peer.isOnline || peer.lastIp.isNotBlank())
        networkService.resetChessSession(chatId, isLanMatch = isLanMatch)
        if (isLanMatch && peer != null) {
            val me = identityPrefs.identity.value
            val myColorName = (networkService.chessSessions.value[chatId]?.myColor ?: com.example.data.ai.ChessColor.WHITE).name
            val json = LanProtocol.buildChessEventJson(
                senderId = me.deviceId,
                senderName = me.deviceName,
                chatId = peer.deviceId,
                action = LanProtocol.CHESS_ACTION_RESET,
                hostColor = myColorName
            )
            sendChessPacketWithRetryQueue(peer, json)
        }
    }

    private fun prepareImageCopy(uri: Uri, destFile: File, qualityMode: String): Boolean {
        val maxEdge = if (qualityMode == "balanced") 1280 else 2560
        val jpegQuality = if (qualityMode == "balanced") 75 else 92
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }
        val origMax = maxOf(bounds.outWidth, bounds.outHeight)
        if (origMax <= 0) {
            return copyUriToFile(uri, destFile)
        }
        if (qualityMode != "balanced" && origMax <= maxEdge) {
            return copyUriToFile(uri, destFile)
        }
        var sampleSize = 1
        while (origMax / sampleSize > maxEdge * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }.getOrNull() ?: return copyUriToFile(uri, destFile)

        var scaled: Bitmap? = null
        return try {
            val curMax = maxOf(decoded.width, decoded.height)
            val targetBitmap = if (curMax > maxEdge) {
                val ratio = maxEdge.toFloat() / curMax.toFloat()
                val targetW = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also { scaled = it }
            } else {
                decoded
            }
            FileOutputStream(destFile).use { fos ->
                BufferedOutputStream(fos).use { bos ->
                    targetBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, bos)
                    bos.flush()
                }
            }
            destFile.exists() && destFile.length() > 0L
        } catch (_: Throwable) {
            copyUriToFile(uri, destFile)
        } finally {
            scaled?.let { if (it !== decoded && !it.isRecycled) it.recycle() }
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    private fun extractVideoDurationMs(file: File, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            val setFromFile = runCatching {
                retriever.setDataSource(file.absolutePath)
                true
            }.getOrDefault(false)
            if (!setFromFile) {
                retriever.setDataSource(context, uri)
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun copyUriToFile(uri: Uri, destFile: File): Boolean {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BufferedInputStream(input).use { bis ->
                    FileOutputStream(destFile).use { fos ->
                        BufferedOutputStream(fos).use { bos ->
                            val buffer = ByteArray(LanProtocol.BUFFER_SIZE)
                            while (true) {
                                val read = bis.read(buffer)
                                if (read == -1) break
                                bos.write(buffer, 0, read)
                            }
                            bos.flush()
                        }
                    }
                }
            } != null && destFile.exists()
        }.getOrDefault(false)
    }

    private fun resolveUriMetadata(uri: Uri): Pair<String, String> {
        var displayName = "file_${System.currentTimeMillis()}"
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) {
                    cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let {
                        displayName = it
                    }
                }
            }
        }
        val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
        return displayName to mimeType
    }
}
