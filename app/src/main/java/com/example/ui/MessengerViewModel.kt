package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LanAppContainer
import com.example.data.local.ChatUnreadCount
import com.example.data.local.GroupMemberEntity
import com.example.data.local.LocalGroupEntity
import com.example.data.local.LocalIdentity
import com.example.data.local.LocalStatusEntity
import com.example.data.local.MessageEntity
import com.example.data.local.PeerEntity
import android.graphics.Bitmap
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import com.example.data.network.CallUiState
import com.example.data.network.HybridNetworkPolicy
import com.example.data.network.LanChessSession
import com.example.data.network.LanConnectionInfo
import com.example.data.network.LanForegroundService
import com.example.data.network.LanProtocol
import com.example.data.network.NetworkRouteChannel
import com.example.data.network.PeerTransportMeta
import com.example.data.network.QuickOnlineScanState
import com.example.data.network.TypingIndicatorState
import com.example.data.ai.AiImageDesignEngine
import com.example.data.ai.AiImageDesignStyle
import com.example.data.ai.AssistantNetworkContext
import com.example.data.ai.AttachedDocumentEditor
import com.example.data.ai.ChessAiOpponent
import com.example.data.ai.ChessColor
import com.example.data.ai.ChessMove
import com.example.data.ai.ChessPlayMode
import com.example.data.ai.DocumentExportFormat
import com.example.data.ai.DocumentPlanBuilder
import com.example.data.ai.FieldAndEnterpriseAnalyzer
import com.example.data.ai.GeminiMessage
import com.example.data.ai.GeneratedDocumentInfo
import com.example.data.ai.LocalGeminiEngine
import com.example.data.ai.OfflineDocumentGenerator
import com.example.data.ai.VoiceAndChatIntelligence
import com.example.data.audio.CustomToneConfig
import com.example.data.audio.ImportedToneFile
import com.example.data.local.IdentityPreferences
import com.example.data.repository.StorageBreakdown
import com.example.data.security.AppLockState
import com.example.data.security.AuthResult
import com.example.data.security.AutoLockMode
import com.example.data.security.LiveOversightCorrespondentInfo
import com.example.data.security.LiveOversightEvent
import com.example.data.security.LiveOversightGroupInfo
import com.example.data.security.OversightAuthResult
import com.example.data.security.OversightSession
import com.example.data.security.SecurityFingerprintInfo
import com.example.data.security.SecurityUiSettings
import com.example.data.security.SecurityWatchdogAlert
import com.example.data.security.WatchdogSeverity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class ChatThreadSummary(
    val chatId: String,
    val title: String,
    val isGroup: Boolean,
    val isCustomGroup: Boolean = false,
    val groupIconKey: String = "GROUP",
    val isOnline: Boolean,
    val ipAddress: String,
    val routeLabel: String = "شبكة محلية (LAN)",
    val avatarColor: Int,
    val lastMessage: MessageEntity?,
    val unreadCount: Int,
    val lastSeen: Long,
    val isPinned: Boolean = false,
    val isBlocked: Boolean = false,
    val privateNumber: String = "",
    val serverHost: String = "",
    val qualifiedAddress: String = ""
)

data class PeerStatusBundle(
    val authorId: String,
    val authorName: String,
    val authorAvatarColor: Int,
    val isOutgoing: Boolean,
    val statuses: List<LocalStatusEntity>,
    val hasUnviewed: Boolean,
    val latestTimestamp: Long
)

data class MessengerHomeUiState(
    val identity: LocalIdentity,
    val isLanConnected: Boolean,
    val lanStatusLabel: String,
    val localIp: String,
    val isEngineRunning: Boolean,
    val lastPulseMillis: Long,
    val onlineCount: Int,
    val isInternetAvailable: Boolean = false,
    val hybridModeLabel: String = "وضع محلي (LAN)",
    val groupThread: ChatThreadSummary,
    val customGroupThreads: List<ChatThreadSummary>,
    val peerThreads: List<ChatThreadSummary>,
    val allPeers: List<PeerEntity>,
    val typingByChat: Map<String, TypingIndicatorState>,
    val myStatusBundle: PeerStatusBundle?,
    val peerStatusBundles: List<PeerStatusBundle>,
    val unviewedStatusCount: Int
)

data class OversightFeedUiState(
    val isUnlocked: Boolean = false,
    val sessionStartedAtMillis: Long = 0L,
    val events: List<LiveOversightEvent> = emptyList(),
    val groups: List<LiveOversightGroupInfo> = emptyList(),
    val correspondents: List<LiveOversightCorrespondentInfo> = emptyList()
)

class MessengerViewModel(application: Application) : AndroidViewModel(application) {

    private val container = LanAppContainer.getInstance(application)
    private val repository = container.repository
    private val authLockManager = container.authLockManager
    private val oversightLockManager = container.oversightLockManager
    private var lastTypingSentMillis = 0L
    private var oversightHeartbeatJob: Job? = null

    val appSettings: StateFlow<com.example.data.local.AppSettings> = repository.appSettings
    val orgPolicyAccepted: StateFlow<Boolean> = repository.orgPolicyAccepted
    val lockState: StateFlow<AppLockState> = authLockManager.lockState
    val isPickingMedia: StateFlow<Boolean> = authLockManager.isPickingMedia
    val securitySettings: StateFlow<SecurityUiSettings> = authLockManager.securitySettings
    val oversightSession: StateFlow<OversightSession?> = oversightLockManager.session
    val liveOversightEvents: StateFlow<List<LiveOversightEvent>> = oversightLockManager.liveEvents
    val liveOversightGroups: StateFlow<Map<String, LiveOversightGroupInfo>> = oversightLockManager.liveGroups
    val callState: StateFlow<CallUiState> = repository.callState
    val remoteVideoFrame: StateFlow<Bitmap?> = repository.remoteVideoFrame
    val callToastEvents: SharedFlow<String> = repository.callToastEvents
    val uiToastEvents: SharedFlow<String> = repository.uiToastEvents
    val chessSessions: StateFlow<Map<String, LanChessSession>> = repository.chessSessions

    private val _chessAiThinkingChatId = MutableStateFlow<String?>(null)
    val chessAiThinkingChatId: StateFlow<String?> = _chessAiThinkingChatId.asStateFlow()

    val securityAlerts: StateFlow<List<SecurityWatchdogAlert>> = repository.securityAlerts
    val securityAlertEvents: SharedFlow<SecurityWatchdogAlert> = repository.securityAlertEvents
    val activeTcpPort: StateFlow<Int> = repository.activeTcpPort
    val hybridRelayReachable: StateFlow<Boolean> = repository.hybridRelayReachable
    val relayAuthState: StateFlow<com.example.data.network.RelayAuthState> = repository.relayAuthState
    val relayReferenceGateway: StateFlow<String> = repository.relayReferenceGateway
    val relayServicePermissions: StateFlow<com.example.data.network.RelayServicePermissions> =
        repository.relayServicePermissions
    val featurePolicy: StateFlow<com.example.data.local.SanadFeaturePolicy> =
        repository.featurePolicy
    val peerTransportMeta: StateFlow<Map<String, PeerTransportMeta>> = repository.peerTransportMeta
    val quickScanState: StateFlow<QuickOnlineScanState> = repository.quickScanState
    val closeFriendsIds: StateFlow<Set<String>> = repository.closeFriendsIds

    private val _storageBreakdown = MutableStateFlow(StorageBreakdown())
    val storageBreakdown: StateFlow<StorageBreakdown> = _storageBreakdown.asStateFlow()

    private val surfacedSecurityAlertIds = LinkedHashSet<String>()
    private val _aiMessages = MutableStateFlow(listOf(createInitialAiWelcomeMessage()))
    val aiMessages: StateFlow<List<GeminiMessage>> = _aiMessages.asStateFlow()

    private val _aiInputText = MutableStateFlow("")
    val aiInputText: StateFlow<String> = _aiInputText.asStateFlow()

    private val _aiSelectedImageUri = MutableStateFlow<Uri?>(null)
    val aiSelectedImageUri: StateFlow<Uri?> = _aiSelectedImageUri.asStateFlow()

    private val _aiSelectedDesignStyle = MutableStateFlow<AiImageDesignStyle?>(null)
    val aiSelectedDesignStyle: StateFlow<AiImageDesignStyle?> = _aiSelectedDesignStyle.asStateFlow()

    private val _aiIsProcessingDesign = MutableStateFlow(false)
    val aiIsProcessingDesign: StateFlow<Boolean> = _aiIsProcessingDesign.asStateFlow()

    private val _aiIsGeneratingDocument = MutableStateFlow(false)
    val aiIsGeneratingDocument: StateFlow<Boolean> = _aiIsGeneratingDocument.asStateFlow()

    private val _aiAttachedDocumentUri = MutableStateFlow<Uri?>(null)
    val aiAttachedDocumentUri: StateFlow<Uri?> = _aiAttachedDocumentUri.asStateFlow()

    private val _aiAttachedDocumentName = MutableStateFlow<String?>(null)
    val aiAttachedDocumentName: StateFlow<String?> = _aiAttachedDocumentName.asStateFlow()

    private val _aiAttachedDocPreview = MutableStateFlow<String?>(null)
    val aiAttachedDocPreview: StateFlow<String?> = _aiAttachedDocPreview.asStateFlow()

    fun setAiAttachedDocument(uri: Uri?, name: String?) {
        _aiAttachedDocumentUri.value = uri
        _aiAttachedDocumentName.value = name
        if (uri == null || name == null) {
            _aiAttachedDocPreview.value = null
            return
        }
        _aiAttachedDocPreview.value = "جاري تحليل بنية الملف وتنسيقه..."
        val appContext = getApplication<Application>()
        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) {
                AttachedDocumentEditor.inspectDocument(appContext, uri, name)
            }
            if (_aiAttachedDocumentUri.value == uri) {
                _aiAttachedDocPreview.value = "${summary.formatLabel} • ${summary.previewText}"
            }
        }
    }

    init {
        refreshStorageBreakdown()
    }

    val homeUiState: StateFlow<MessengerHomeUiState> = combine(
        repository.identity,
        repository.connectionInfo,
        repository.localIpAddress,
        repository.isEngineRunning,
        repository.lastPulseMillis,
        repository.peers,
        repository.groups,
        repository.latestMessages,
        repository.unreadCounts,
        repository.typingByChat,
        repository.observeActiveStatuses(),
        repository.pinnedChatIds,
        repository.blockedPeerIds,
        repository.peerTransportMeta
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val identity = values[0] as LocalIdentity
        val connInfo = values[1] as LanConnectionInfo
        val serviceIp = values[2] as String
        val isRunning = values[3] as Boolean
        val lastPulse = values[4] as Long
        @Suppress("UNCHECKED_CAST")
        val peers = values[5] as List<PeerEntity>
        @Suppress("UNCHECKED_CAST")
        val groups = values[6] as List<LocalGroupEntity>
        @Suppress("UNCHECKED_CAST")
        val latestMessages = values[7] as List<MessageEntity>
        @Suppress("UNCHECKED_CAST")
        val unreadList = values[8] as List<ChatUnreadCount>
        @Suppress("UNCHECKED_CAST")
        val typingMap = values[9] as Map<String, TypingIndicatorState>
        @Suppress("UNCHECKED_CAST")
        val activeStatuses = values[10] as List<LocalStatusEntity>
        @Suppress("UNCHECKED_CAST")
        val pinnedIds = values[11] as Set<String>
        @Suppress("UNCHECKED_CAST")
        val blockedIds = values[12] as Set<String>
        @Suppress("UNCHECKED_CAST")
        val transportMetaMap = values[13] as Map<String, PeerTransportMeta>

        val deduplicatedPeers = peers
            .groupBy { it.deviceName.trim().lowercase().ifBlank { it.deviceId } }
            .map { (_, group) ->
                val best = group.maxWithOrNull(
                    compareBy<PeerEntity> { it.isOnline }
                        .thenBy { it.lastSeen }
                ) ?: group.first()
                best.copy(
                    isOnline = group.any { it.isOnline },
                    avatarColor = IdentityPreferences.colorForDeviceName(best.deviceName)
                )
            }
            .sortedWith(
                compareByDescending<PeerEntity> { it.isOnline }
                    .thenByDescending { it.lastSeen }
            )

        val effectiveIp = connInfo.localIp.takeIf { it != "0.0.0.0" } ?: serviceIp
        val latestByChat = latestMessages.associateBy { it.chatId }
        val unreadByChat = unreadList.associate { it.chatId to it.unreadCount }
        val onlineCount = deduplicatedPeers.count { it.isOnline }

        val groupThread = ChatThreadSummary(
            chatId = LanProtocol.GROUP_CHAT_ID,
            title = "المحادثة الجماعية العامة",
            isGroup = true,
            isCustomGroup = false,
            isOnline = onlineCount > 0,
            ipAddress = "UDP ${LanProtocol.DISCOVERY_PORT} • $onlineCount متصل",
            avatarColor = 0xFF00A884.toInt(),
            lastMessage = latestByChat[LanProtocol.GROUP_CHAT_ID],
            unreadCount = unreadByChat[LanProtocol.GROUP_CHAT_ID] ?: 0,
            lastSeen = System.currentTimeMillis(),
            isPinned = pinnedIds.contains(LanProtocol.GROUP_CHAT_ID),
            isBlocked = false
        )

        val customGroupThreads = groups.map { grp ->
            val lastMsg = latestByChat[grp.groupId]
            ChatThreadSummary(
                chatId = grp.groupId,
                title = grp.name,
                isGroup = true,
                isCustomGroup = true,
                groupIconKey = grp.iconKey,
                isOnline = onlineCount > 0,
                ipAddress = "مجموعة محلية",
                avatarColor = grp.colorInt,
                lastMessage = lastMsg,
                unreadCount = unreadByChat[grp.groupId] ?: 0,
                lastSeen = lastMsg?.timestamp ?: grp.createdAt,
                isPinned = pinnedIds.contains(grp.groupId),
                isBlocked = false
            )
        }.sortedWith(
            compareByDescending<ChatThreadSummary> { it.isPinned }
                .thenByDescending { it.lastMessage?.timestamp ?: it.lastSeen }
        )

        val customGroupIds = groups.map { it.groupId }.toSet()
        val peerById = peers.associateBy { it.deviceId }
        val peerIdsWithMessages = latestByChat.keys
            .filter { it != LanProtocol.GROUP_CHAT_ID && it !in customGroupIds }
            .toSet()

        val allKnownIds = (peers.map { it.deviceId } + peerIdsWithMessages).distinct()
        val rawPeerThreads = allKnownIds.map { id ->
            val peer = peerById[id]
            val lastMsg = latestByChat[id]
            val title = peer?.deviceName ?: lastMsg?.senderName ?: "جهاز محلي"
            val isOnline = peer?.isOnline ?: false
            val meta = transportMetaMap[id]
            val routeLabel = when (meta?.routeChannel) {
                NetworkRouteChannel.INTERNET_RELAY -> "مسار الإنترنت (هجين)"
                NetworkRouteChannel.LOCAL_LAN -> "شبكة محلية (LAN)"
                null -> when {
                    peer != null && HybridNetworkPolicy.isStrictLocalLanIpv4(peer.lastIp) -> "شبكة محلية (LAN)"
                    isOnline -> "متصل"
                    else -> "غير متصل"
                }
            }
            val avatarColor = peer?.avatarColor ?: com.example.data.local.IdentityPreferences.colorForDeviceName(title)
            val unread = unreadByChat[id] ?: 0
            val lastSeen = peer?.lastSeen ?: lastMsg?.timestamp ?: 0L
            val savedAddr = repository.getPeerDirectoryAddress(id)
            val pNum = meta?.privateNumber.orEmpty().ifBlank { savedAddr?.first.orEmpty() }
            val pHost = meta?.serverHost.orEmpty().ifBlank { savedAddr?.second.orEmpty() }
            val pQual = meta?.qualifiedAddress.orEmpty()
                .ifBlank { HybridNetworkPolicy.formatQualifiedAddress(pNum, pHost) }
            ChatThreadSummary(
                chatId = id,
                title = title,
                isGroup = false,
                isOnline = isOnline,
                ipAddress = "",
                routeLabel = routeLabel,
                avatarColor = avatarColor,
                lastMessage = lastMsg,
                unreadCount = unread,
                lastSeen = lastSeen,
                isPinned = pinnedIds.contains(id),
                isBlocked = blockedIds.contains(id),
                privateNumber = pNum,
                serverHost = pHost,
                qualifiedAddress = pQual
            )
        }

        // Deduplicate peer threads by device name so duplicate device identities never split a thread
        val peerThreads = rawPeerThreads.groupBy { it.title.trim().lowercase() }
            .map { (_, threadsWithSameName) ->
                if (threadsWithSameName.size == 1) {
                    threadsWithSameName.first()
                } else {
                    val best = threadsWithSameName.maxWithOrNull(
                        compareBy<ChatThreadSummary> { it.isOnline }
                            .thenBy { it.lastMessage?.timestamp ?: 0L }
                            .thenBy { it.lastSeen }
                    ) ?: threadsWithSameName.first()

                    val latestMsg = threadsWithSameName.mapNotNull { it.lastMessage }.maxByOrNull { it.timestamp }
                    val totalUnread = threadsWithSameName.sumOf { it.unreadCount }
                    val isOnline = threadsWithSameName.any { it.isOnline }
                    val isPinned = threadsWithSameName.any { it.isPinned }
                    val isBlocked = threadsWithSameName.any { it.isBlocked }

                    best.copy(
                        isOnline = isOnline,
                        lastMessage = latestMsg ?: best.lastMessage,
                        unreadCount = totalUnread,
                        isPinned = isPinned,
                        isBlocked = isBlocked,
                        avatarColor = com.example.data.local.IdentityPreferences.colorForDeviceName(best.title)
                    )
                }
            }
            .sortedWith(
                compareByDescending<ChatThreadSummary> { it.isPinned }
                    .thenByDescending { it.isOnline }
                    .thenByDescending { it.lastMessage?.timestamp ?: it.lastSeen }
            )

        val groupedStatuses = activeStatuses.groupBy { it.authorId }
        val myStatuses = groupedStatuses[identity.deviceId]?.sortedBy { it.createdAt }.orEmpty()
        val myStatusBundle = if (myStatuses.isNotEmpty()) {
            PeerStatusBundle(
                authorId = identity.deviceId,
                authorName = identity.deviceName,
                authorAvatarColor = identity.avatarColor,
                isOutgoing = true,
                statuses = myStatuses,
                hasUnviewed = false,
                latestTimestamp = myStatuses.maxOf { it.createdAt }
            )
        } else {
            null
        }

        val peerStatusBundles = groupedStatuses
            .filterKeys { it != identity.deviceId }
            .map { (authorId, list) ->
                val sorted = list.sortedBy { it.createdAt }
                val peer = peerById[authorId]
                PeerStatusBundle(
                    authorId = authorId,
                    authorName = peer?.deviceName ?: sorted.last().authorName,
                    authorAvatarColor = peer?.avatarColor ?: sorted.last().authorAvatarColor,
                    isOutgoing = false,
                    statuses = sorted,
                    hasUnviewed = sorted.any { !it.isViewed },
                    latestTimestamp = sorted.maxOf { it.createdAt }
                )
            }
            .sortedWith(
                compareByDescending<PeerStatusBundle> { it.hasUnviewed }
                    .thenBy { it.authorName }
            )

        MessengerHomeUiState(
            identity = identity,
            isLanConnected = connInfo.isLanConnected,
            lanStatusLabel = connInfo.statusLabel,
            localIp = effectiveIp,
            isEngineRunning = isRunning,
            lastPulseMillis = lastPulse,
            onlineCount = onlineCount,
            isInternetAvailable = connInfo.isInternetAvailable,
            hybridModeLabel = connInfo.hybridModeLabel,
            groupThread = groupThread,
            customGroupThreads = customGroupThreads,
            peerThreads = peerThreads,
            allPeers = deduplicatedPeers,
            typingByChat = typingMap,
            myStatusBundle = myStatusBundle,
            peerStatusBundles = peerStatusBundles,
            unviewedStatusCount = peerStatusBundles.count { it.hasUnviewed }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MessengerHomeUiState(
            identity = repository.identity.value,
            isLanConnected = repository.connectionInfo.value.isLanConnected,
            lanStatusLabel = repository.connectionInfo.value.statusLabel,
            localIp = repository.connectionInfo.value.localIp,
            isEngineRunning = repository.isEngineRunning.value,
            lastPulseMillis = 0L,
            onlineCount = 0,
            isInternetAvailable = repository.connectionInfo.value.isInternetAvailable,
            hybridModeLabel = repository.connectionInfo.value.hybridModeLabel,
            groupThread = ChatThreadSummary(
                chatId = LanProtocol.GROUP_CHAT_ID,
                title = "المحادثة الجماعية العامة",
                isGroup = true,
                isOnline = false,
                ipAddress = "UDP ${LanProtocol.DISCOVERY_PORT} • 0 متصل",
                avatarColor = 0xFF00A884.toInt(),
                lastMessage = null,
                unreadCount = 0,
                lastSeen = 0L
            ),
            customGroupThreads = emptyList(),
            peerThreads = emptyList(),
            allPeers = emptyList(),
            typingByChat = emptyMap(),
            myStatusBundle = null,
            peerStatusBundles = emptyList(),
            unviewedStatusCount = 0
        )
    )

    fun startBackgroundService() {
        LanForegroundService.start(getApplication())
    }

    fun stopBackgroundService() {
        LanForegroundService.stop(getApplication())
    }

    fun setActiveChat(chatId: String?) {
        container.setActiveChatId(chatId)
    }

    fun observeMessages(chatId: String): Flow<List<MessageEntity>> =
        repository.observeChatMessages(chatId)

    fun observeGroup(groupId: String): Flow<LocalGroupEntity?> =
        repository.observeGroup(groupId)

    fun observeGroupMembers(groupId: String): Flow<List<GroupMemberEntity>> =
        repository.observeGroupMembers(groupId)

    fun observeCallLogs(): Flow<List<com.example.data.local.CallLogEntity>> = repository.observeCallLogs()

    fun observePeers(): Flow<List<PeerEntity>> = repository.observePeers()

    fun onChatOpened(chatId: String) {
        container.setActiveChatId(chatId)
        viewModelScope.launch {
            repository.markChatAsRead(chatId)
        }
    }

    fun onTypingChanged(chatId: String, hasText: Boolean) {
        val now = System.currentTimeMillis()
        if (!hasText) {
            lastTypingSentMillis = 0L
            viewModelScope.launch { repository.sendTypingSignal(chatId, false) }
            return
        }
        if (now - lastTypingSentMillis > 2_200L) {
            lastTypingSentMillis = now
            viewModelScope.launch { repository.sendTypingSignal(chatId, true) }
        }
    }

    fun sendText(chatId: String, text: String, replyTo: MessageEntity? = null) {
        lastTypingSentMillis = 0L
        viewModelScope.launch {
            repository.sendTextMessage(chatId, text, replyTo)
        }
    }

    fun sendMedia(chatId: String, uri: Uri, replyTo: MessageEntity? = null) {
        viewModelScope.launch {
            repository.sendMediaUri(chatId, uri, replyTo)
        }
    }

    fun sendVoiceNote(
        chatId: String,
        audioFile: java.io.File,
        durationMillis: Long,
        replyTo: MessageEntity? = null
    ) {
        viewModelScope.launch {
            repository.sendVoiceNote(chatId, audioFile, durationMillis, replyTo)
        }
    }

    fun deleteMessageLocally(messageId: String) {
        viewModelScope.launch {
            repository.deleteMessageLocally(messageId)
        }
    }

    fun togglePinChat(chatId: String) {
        repository.togglePinChat(chatId)
    }

    fun toggleBlockPeer(peerId: String) {
        repository.toggleBlockPeer(peerId)
    }

    fun deleteChat(chatId: String) {
        viewModelScope.launch {
            repository.deleteChat(chatId)
        }
    }

    fun isPeerBlocked(peerId: String): Boolean {
        return repository.blockedPeerIds.value.contains(peerId)
    }

    fun notifyFeatureBlocked(feature: com.example.data.local.SanadFeature) {
        repository.notifyFeatureBlocked(feature)
    }

    fun createCustomGroup(
        name: String,
        iconKey: String,
        colorInt: Int,
        selectedPeers: List<PeerEntity>,
        onCreated: (String) -> Unit
    ) {
        if (!featurePolicy.value.allowGroupCreate) {
            repository.notifyFeatureBlocked(com.example.data.local.SanadFeature.GROUP_CREATE)
            return
        }
        viewModelScope.launch {
            val groupId = repository.createCustomGroup(name, iconKey, colorInt, selectedPeers)
            if (groupId != null) {
                onCreated(groupId)
            }
        }
    }

    fun renameCustomGroup(groupId: String, newName: String) {
        viewModelScope.launch {
            repository.renameCustomGroup(groupId, newName)
        }
    }

    fun addMembersToGroup(groupId: String, newPeers: List<PeerEntity>) {
        viewModelScope.launch {
            repository.addMembersToGroup(groupId, newPeers)
        }
    }

    fun updateCloseFriendsIds(ids: Set<String>) {
        repository.updateCloseFriendsIds(ids)
    }

    fun publishTextStatus(text: String, backgroundColor: Int) {
        viewModelScope.launch {
            repository.publishTextStatus(text, backgroundColor)
        }
    }

    fun publishEnhancedTextStatus(
        text: String,
        backgroundColor: Int,
        audienceMode: String = "ALL_CONTACTS",
        audiencePeerIds: List<String> = emptyList(),
        questionPrompt: String? = null,
        overlaysJson: String = "[]",
        musicLabel: String? = null
    ) {
        viewModelScope.launch {
            repository.publishEnhancedTextStatus(
                text = text,
                backgroundColor = backgroundColor,
                audienceMode = audienceMode,
                audiencePeerIds = audiencePeerIds,
                questionPrompt = questionPrompt,
                overlaysJson = overlaysJson,
                musicLabel = musicLabel
            )
        }
    }

    fun publishVoiceStatus(
        audioFile: java.io.File,
        durationMs: Long,
        backgroundColor: Int,
        audienceMode: String = "ALL_CONTACTS",
        audiencePeerIds: List<String> = emptyList(),
        questionPrompt: String? = null
    ) {
        viewModelScope.launch {
            repository.publishVoiceStatus(
                audioFile = audioFile,
                durationMs = durationMs,
                backgroundColor = backgroundColor,
                audienceMode = audienceMode,
                audiencePeerIds = audiencePeerIds,
                questionPrompt = questionPrompt
            )
        }
    }

    fun publishImageStatus(uri: Uri, caption: String) {
        viewModelScope.launch {
            repository.publishImageStatus(uri, caption)
        }
    }

    fun publishVideoStatus(uri: Uri, caption: String) {
        viewModelScope.launch {
            repository.publishVideoStatus(uri, caption)
        }
    }

    fun publishEnhancedMediaStatus(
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
    ) {
        viewModelScope.launch {
            repository.publishEnhancedMediaStatus(
                uri = uri,
                caption = caption,
                isVideo = isVideo,
                audienceMode = audienceMode,
                audiencePeerIds = audiencePeerIds,
                questionPrompt = questionPrompt,
                overlaysJson = overlaysJson,
                trimStartMs = trimStartMs,
                trimEndMs = trimEndMs,
                isMuted = isMuted,
                musicLabel = musicLabel
            )
        }
    }

    fun answerStatusQuestion(statusId: String, answerText: String) {
        viewModelScope.launch {
            repository.answerStatusQuestion(statusId, answerText)
        }
    }

    fun toggleFavoriteQuestionAnswer(statusId: String, answerId: String) {
        viewModelScope.launch {
            repository.toggleFavoriteQuestionAnswer(statusId, answerId)
        }
    }

    fun republishStatus(status: LocalStatusEntity) {
        viewModelScope.launch {
            repository.republishStatus(status)
        }
    }

    fun markStatusViewed(statusId: String) {
        viewModelScope.launch {
            repository.markStatusViewed(statusId)
        }
    }

    fun deleteStatus(statusId: String) {
        viewModelScope.launch {
            repository.deleteStatus(statusId)
        }
    }

    fun replyToStatus(status: LocalStatusEntity, replyText: String) {
        val trimmed = replyText.trim()
        if (trimmed.isEmpty() || status.isOutgoing) return
        val statusPreview = when (status.type) {
            LanProtocol.STATUS_TYPE_IMAGE -> "رد على حالة صورة${if (status.textContent.isNotBlank()) ": ${status.textContent}" else ""}"
            LanProtocol.STATUS_TYPE_VIDEO -> "رد على حالة فيديو${if (status.textContent.isNotBlank()) ": ${status.textContent}" else ""}"
            else -> "رد على الحالة: ${status.textContent}"
        }
        val syntheticReply = MessageEntity(
            messageId = status.statusId,
            chatId = status.authorId,
            senderId = status.authorId,
            senderName = status.authorName,
            receiverId = repository.identity.value.deviceId,
            chatType = LanProtocol.CHAT_TYPE_PRIVATE,
            type = LanProtocol.MSG_TYPE_TEXT,
            content = statusPreview,
            timestamp = status.createdAt,
            status = LanProtocol.STATUS_DELIVERED,
            isOutgoing = false
        )
        viewModelScope.launch {
            repository.sendTextMessage(status.authorId, trimmed, syntheticReply)
        }
    }

    fun updateDisplayName(name: String) {
        repository.updateDisplayName(name)
    }

    fun resetDisplayName() {
        repository.resetDisplayName()
    }

    fun updateAvatarColor(color: Int) {
        repository.updateAvatarColor(color)
    }

    fun updateAvatarIcon(iconKey: String) {
        repository.updateAvatarIcon(iconKey)
    }

    fun updateDarkMode(isDark: Boolean) {
        repository.updateDarkMode(isDark)
    }

    fun updateFontSize(size: String) {
        repository.updateFontSize(size)
    }

    fun updateBoldFont(isBold: Boolean) {
        repository.updateBoldFont(isBold)
    }

    fun selectChatWallpaperPreset(wallpaperId: String) {
        repository.selectChatWallpaperPreset(wallpaperId)
    }

    fun setCustomChatWallpaper(uri: Uri) {
        viewModelScope.launch {
            repository.saveCustomChatWallpaper(uri)
        }
    }

    fun selectHomeWallpaperPreset(wallpaperId: String) {
        repository.selectHomeWallpaperPreset(wallpaperId)
    }

    fun setCustomHomeWallpaper(uri: Uri) {
        viewModelScope.launch {
            repository.saveCustomHomeWallpaper(uri)
        }
    }

    fun updateHideNotificationPreviews(hide: Boolean) {
        repository.updateHideNotificationPreviews(hide)
    }

    fun updateHybridNetworkEnabled(enabled: Boolean) {
        repository.updateHybridNetworkEnabled(enabled)
    }

    fun updateHybridServerConfig(
        serverUrl: String,
        clusterCode: String = appSettings.value.hybridClusterCode,
        privateNumber: String = appSettings.value.relayPrivateNumber,
        password: String = appSettings.value.relayPassword,
        referenceGateway: String = appSettings.value.relayReferenceGateway,
        failoverEndpoints: String = appSettings.value.relayFailoverEndpoints,
        expectedGatewayIp: String = appSettings.value.relayExpectedGatewayIp,
        strictApprovedRelayOnly: Boolean = appSettings.value.relayStrictApprovedOnly
    ) {
        repository.updateHybridServerConfig(
            serverUrl = serverUrl,
            clusterCode = clusterCode,
            privateNumber = privateNumber,
            password = password,
            referenceGateway = referenceGateway,
            failoverEndpoints = failoverEndpoints,
            expectedGatewayIp = expectedGatewayIp,
            strictApprovedRelayOnly = strictApprovedRelayOnly
        )
    }

    fun applyQuickLinkConfig(rawText: String): com.example.data.network.SanadConnectionConfig? {
        return repository.applyQuickLinkConfig(rawText)
    }

    fun saveFirstLaunchRelayConfig(
        serverUrl: String,
        privateNumber: String,
        password: String,
        failoverEndpoints: String = "",
        expectedGatewayIp: String = "",
        strictApprovedRelayOnly: Boolean = true
    ) {
        val cleanUrl = serverUrl.trim()
        val cleanNum = privateNumber.trim()
        val cleanPass = password.trim()
        if (cleanUrl.isNotEmpty() || cleanNum.isNotEmpty() || cleanPass.isNotEmpty() || failoverEndpoints.isNotBlank()) {
            repository.updateHybridNetworkEnabled(true)
            repository.updateHybridServerConfig(
                serverUrl = cleanUrl,
                privateNumber = cleanNum,
                password = cleanPass,
                failoverEndpoints = failoverEndpoints,
                expectedGatewayIp = expectedGatewayIp,
                strictApprovedRelayOnly = strictApprovedRelayOnly
            )
        }
    }

    fun updateMediaQualityMode(mode: String) {
        repository.updateMediaQualityMode(mode)
    }

    fun updateStatusDurationHours(hours: Int) {
        repository.updateStatusDurationHours(hours)
    }

    fun updateMaxVideoDurationSeconds(seconds: Int) {
        repository.updateMaxVideoDurationSeconds(seconds)
    }

    fun updateConnectionAccelerator(enabled: Boolean, level: String) {
        repository.updateConnectionAccelerator(enabled, level)
    }

    fun previewCustomTone(config: CustomToneConfig, onFinished: () -> Unit = {}) {
        repository.previewCustomTone(config, onFinished)
    }

    fun stopPreviewTone() {
        repository.stopPreviewTone()
    }

    fun stageImportedRingtone(
        uri: Uri,
        isCallTone: Boolean,
        onResult: (ImportedToneFile?) -> Unit
    ) {
        viewModelScope.launch {
            val res = repository.stageImportedRingtone(uri, isCallTone)
            onResult(res)
        }
    }

    fun discardStagedRingtone(isCallTone: Boolean) {
        repository.discardStagedRingtone(isCallTone)
    }

    fun selectRingtoneSource(isCallTone: Boolean, mode: String) {
        viewModelScope.launch {
            repository.selectRingtoneSource(isCallTone, mode)
        }
    }

    fun saveCustomRingtone(config: CustomToneConfig, onSaved: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching {
                repository.saveCustomRingtone(config)
                refreshStorageBreakdown()
            }
            onSaved?.invoke()
        }
    }

    fun setCustomToneEnabled(isCallTone: Boolean, enabled: Boolean) {
        repository.setCustomToneEnabled(isCallTone, enabled)
    }

    fun resetCustomRingtone(isCallTone: Boolean) {
        repository.resetCustomRingtone(isCallTone)
        refreshStorageBreakdown()
    }

    fun refreshStorageBreakdown() {
        viewModelScope.launch {
            _storageBreakdown.value = repository.calculateStorageBreakdown()
        }
    }

    fun clearAppCache(onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            _storageBreakdown.value = repository.clearAppCache()
            onDone?.invoke()
        }
    }

    fun clearGeneratedDocuments(onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            _storageBreakdown.value = repository.clearGeneratedDocuments()
            onDone?.invoke()
        }
    }

    fun startVoiceCall(peerId: String) {
        repository.startVoiceCall(peerId)
    }

    fun startVideoCall(peerId: String) {
        repository.startVideoCall(peerId)
    }

    fun acceptCall() {
        repository.acceptCall()
    }

    fun rejectCall() {
        repository.rejectCall()
    }

    fun endCall() {
        repository.endCall()
    }

    fun toggleCallMute() {
        repository.toggleCallMute()
    }

    fun toggleCallCamera() {
        repository.toggleCallCamera()
    }

    fun flipCallCamera() {
        repository.flipCallCamera()
    }

    fun toggleCallSpeaker() {
        repository.toggleCallSpeaker()
    }

    fun bindCallCameraPreview(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        isFrontCamera: Boolean,
        isCameraOff: Boolean
    ) {
        repository.bindCallCameraPreview(lifecycleOwner, previewView, isFrontCamera, isCameraOff)
    }

    fun unbindCallCameraPreview() {
        repository.unbindCallCameraPreview()
    }

    fun setupCredentials(
        username: String,
        password: String,
        confirmPassword: String
    ): AuthResult = authLockManager.setupCredentials(username, password, confirmPassword)

    fun verifyAndUnlock(username: String, password: String): AuthResult {
        val result = authLockManager.verifyAndUnlock(username, password)
        if (result is AuthResult.Error && result.lockoutSecondsRemaining > 0) {
            container.securityWatchdog.reportAlert(
                dedupKey = "app_lockout",
                title = "محاولات دخول متكررة على القفل",
                message = "رُصدت عدة محاولات دخول خاطئة على بوابة التطبيق وتم التقييد المؤقت.",
                severity = WatchdogSeverity.WARNING,
                cooldownMs = 15_000L
            )
        }
        return result
    }

    fun changeCredentials(
        currentPassword: String,
        newUsername: String,
        newPassword: String,
        confirmNewPassword: String
    ): AuthResult = authLockManager.changeCredentials(
        currentPassword = currentPassword,
        newUsername = newUsername,
        newPassword = newPassword,
        confirmNewPassword = confirmNewPassword
    )

    fun setLockEnabled(enabled: Boolean, currentPassword: String = ""): AuthResult =
        authLockManager.setLockEnabled(enabled, currentPassword)

    fun setAutoLockMode(mode: AutoLockMode) = authLockManager.setAutoLockMode(mode)

    fun setBiometricEnabled(enabled: Boolean) = authLockManager.setBiometricEnabled(enabled)

    fun unlockWithBiometric(): AuthResult {
        val result = authLockManager.unlockWithBiometric()
        if (result is AuthResult.Error && result.lockoutSecondsRemaining > 0) {
            container.securityWatchdog.reportAlert(
                dedupKey = "app_lockout",
                title = "محاولات دخول متكررة على القفل",
                message = "رُصدت عدة محاولات دخول خاطئة على بوابة التطبيق وتم التقييد المؤقت.",
                severity = WatchdogSeverity.WARNING,
                cooldownMs = 15_000L
            )
        }
        return result
    }

    fun updateSecurityUsername(newUsername: String): AuthResult {
        return authLockManager.updateUsername(newUsername)
    }

    fun lockNow() {
        lockOversight()
        authLockManager.lockNow()
    }

    fun onAppBackgrounded() {
        if (!authLockManager.isPickingMedia.value) {
            lockOversight()
        }
        authLockManager.onAppBackgrounded()
    }

    fun onAppForegrounded() = authLockManager.onAppForegrounded()

    fun startMediaPick() = authLockManager.startMediaPick()

    fun finishMediaPick() = authLockManager.finishMediaPick()

    fun suppressNextAutoLock() = authLockManager.suppressNextAutoLock()

    fun setAiInputText(text: String) {
        _aiInputText.value = text
    }

    fun setAiSelectedImage(uri: Uri?, style: AiImageDesignStyle? = if (uri != null) AiImageDesignStyle.ENHANCE else null) {
        _aiSelectedImageUri.value = uri
        _aiSelectedDesignStyle.value = style
    }

    fun setAiSelectedDesignStyle(style: AiImageDesignStyle?) {
        _aiSelectedDesignStyle.value = style
    }

    fun clearAiMessages() {
        surfacedSecurityAlertIds.clear()
        _aiMessages.value = listOf(createInitialAiWelcomeMessage())
    }

    fun syncSecurityAlertsIntoAi(alerts: List<SecurityWatchdogAlert>) {
        val newestFirst = alerts.reversed()
        val additions = mutableListOf<GeminiMessage>()
        for (alert in newestFirst) {
            if (surfacedSecurityAlertIds.add(alert.alertId)) {
                additions.add(
                    GeminiMessage(
                        id = "sec_${alert.alertId}",
                        text = "${alert.title}\n${alert.message}",
                        isUser = false,
                        isSecurityAlert = true,
                        timestamp = alert.timestampMillis
                    )
                )
            }
        }
        if (additions.isNotEmpty()) {
            _aiMessages.value = _aiMessages.value + additions
        }
    }

    fun submitAiQuery(query: String) {
        val trimmed = query.trim()
        val currentImg = _aiSelectedImageUri.value
        val chosenStyle = _aiSelectedDesignStyle.value ?: AiImageDesignEngine.determineStyleFromPrompt(trimmed)
        val homeSnapshot = homeUiState.value
        val appContext = getApplication<Application>()

        if (currentImg != null) {
            val userPromptText = if (trimmed.isNotBlank()) trimmed else chosenStyle.titleAr
            val userMsg = GeminiMessage(
                id = UUID.randomUUID().toString(),
                text = userPromptText,
                isUser = true,
                imageUri = currentImg
            )
            _aiMessages.value = _aiMessages.value + userMsg
            _aiSelectedImageUri.value = null
            _aiSelectedDesignStyle.value = null
            _aiInputText.value = ""

            _aiIsProcessingDesign.value = true
            viewModelScope.launch {
                val result = withContext(Dispatchers.IO) {
                    AiImageDesignEngine.processImageDesign(
                        context = appContext,
                        inputUri = currentImg,
                        style = chosenStyle,
                        customPrompt = userPromptText
                    )
                }
                _aiIsProcessingDesign.value = false
                val replyMsg = if (result != null) {
                    refreshStorageBreakdown()
                    GeminiMessage(
                        id = UUID.randomUUID().toString(),
                        text = result.description,
                        isUser = false,
                        imageUri = result.contentUri,
                        localFilePath = result.localFile.absolutePath,
                        outputBitmap = result.outputBitmap,
                        styleBadge = result.styleApplied.titleAr
                    )
                } else {
                    GeminiMessage(
                        id = UUID.randomUUID().toString(),
                        text = "تعذّر معالجة الصورة، يرجى المحاولة بصورة أخرى.",
                        isUser = false
                    )
                }
                _aiMessages.value = _aiMessages.value + replyMsg
            }
        } else if (trimmed.isNotBlank() || _aiAttachedDocumentUri.value != null) {
            val queryText = if (trimmed.isNotBlank()) trimmed else "تحديث المستند المرفق"
            val requestedFormat = DocumentPlanBuilder.detectRequestedFormat(queryText)
            val attachedUri = _aiAttachedDocumentUri.value
            val attachedName = _aiAttachedDocumentName.value

            if (requestedFormat != null || attachedUri != null) {
                val lastAssistantText = _aiMessages.value
                    .lastOrNull { !it.isUser && !it.isSecurityAlert && it.id != "msg_welcome" }
                    ?.text
                val userMsg = GeminiMessage(
                    id = UUID.randomUUID().toString(),
                    text = if (attachedName != null) "$queryText (مستند مرفق: $attachedName)" else queryText,
                    isUser = true
                )
                _aiMessages.value = _aiMessages.value + userMsg
                _aiInputText.value = ""
                _aiAttachedDocumentUri.value = null
                _aiAttachedDocumentName.value = null
                _aiAttachedDocPreview.value = null
                _aiIsGeneratingDocument.value = true
                viewModelScope.launch {
                    val docResult = withContext(Dispatchers.IO) {
                        if (attachedUri != null) {
                            AttachedDocumentEditor.editAttachedDocument(
                                context = appContext,
                                uri = attachedUri,
                                displayName = attachedName ?: "مستند_مرفق",
                                instructions = queryText,
                                targetFormatOverride = requestedFormat
                            )
                        } else {
                            OfflineDocumentGenerator.generateDocument(
                                context = appContext,
                                prompt = queryText,
                                format = requestedFormat ?: DocumentExportFormat.PDF,
                                contextReply = lastAssistantText
                            )
                        }
                    }
                    _aiIsGeneratingDocument.value = false
                    val botMsg = if (docResult != null) {
                        refreshStorageBreakdown()
                        GeminiMessage(
                            id = UUID.randomUUID().toString(),
                            text = docResult.summaryText,
                            isUser = false,
                            generatedDocument = GeneratedDocumentInfo(
                                localFilePath = docResult.localFile.absolutePath,
                                contentUri = docResult.contentUri,
                                fileName = docResult.fileName,
                                fileSizeBytes = docResult.fileSizeBytes,
                                format = docResult.format,
                                mimeType = docResult.mimeType
                            )
                        )
                    } else {
                        GeminiMessage(
                            id = UUID.randomUUID().toString(),
                            text = "تعذّر إنشاء الملف المطلوب، جرّب إعادة صياغة المحتوى أو إضافة بنود واضحة.",
                            isUser = false
                        )
                    }
                    _aiMessages.value = _aiMessages.value + botMsg
                }
            } else {
                val userMsg = GeminiMessage(
                    id = UUID.randomUUID().toString(),
                    text = trimmed,
                    isUser = true
                )
                val botReply = LocalGeminiEngine.generateReply(
                    query = trimmed,
                    context = AssistantNetworkContext(
                        deviceName = homeSnapshot.identity.deviceName,
                        localIp = homeSnapshot.localIp,
                        isConnected = homeSnapshot.isLanConnected,
                        onlineCount = homeSnapshot.onlineCount,
                        isServiceRunning = homeSnapshot.isEngineRunning,
                        securityAlerts = securityAlerts.value
                    )
                )
                val botMsg = GeminiMessage(
                    id = UUID.randomUUID().toString(),
                    text = botReply,
                    isUser = false
                )
                _aiMessages.value = _aiMessages.value + userMsg + botMsg
                _aiInputText.value = ""
            }
        }
    }

    fun analyzeChatConversationForAi(chatId: String, chatTitle: String) {
        if (!featurePolicy.value.allowAiAssistant) {
            repository.notifyFeatureBlocked(com.example.data.local.SanadFeature.AI_ASSISTANT)
            return
        }
        val myName = homeUiState.value.identity.deviceName
        val userMsg = GeminiMessage(
            id = UUID.randomUUID().toString(),
            text = "تلخيص وتحليل محادثة «$chatTitle» واستخراج القرارات والمهام والتقارير",
            isUser = true
        )
        _aiMessages.value = _aiMessages.value + userMsg
        _aiIsGeneratingDocument.value = true
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                val msgs = repository.observeChatMessages(chatId).first()
                VoiceAndChatIntelligence.analyzeConversationMessages(
                    chatTitle = chatTitle,
                    messages = msgs,
                    myDeviceName = myName
                )
            }
            _aiIsGeneratingDocument.value = false
            _aiMessages.value = _aiMessages.value + GeminiMessage(
                id = UUID.randomUUID().toString(),
                text = report.assistantSummary,
                isUser = false
            )
        }
    }

    fun analyzeChatMessageInAi(message: MessageEntity, senderDisplayName: String) {
        if (!featurePolicy.value.allowAiAssistant) {
            repository.notifyFeatureBlocked(com.example.data.local.SanadFeature.AI_ASSISTANT)
            return
        }
        val appContext = getApplication<Application>()
        val isVoice = message.type == LanProtocol.MSG_TYPE_VOICE
        val label = if (isVoice) {
            "تحليل رسالة صوتية من $senderDisplayName (${message.content})"
        } else {
            "تحليل رسالة من $senderDisplayName: «${message.content.take(90)}»"
        }
        _aiMessages.value = _aiMessages.value + GeminiMessage(
            id = UUID.randomUUID().toString(),
            text = label,
            isUser = true
        )
        _aiIsGeneratingDocument.value = true
        viewModelScope.launch {
            val replyText = withContext(Dispatchers.IO) {
                if (isVoice) {
                    VoiceAndChatIntelligence.analyzeVoiceMessage(appContext, message).assistantSummary
                } else {
                    FieldAndEnterpriseAnalyzer.analyze(
                        rawInput = message.content,
                        overrideTitle = "تحليل رسالة: $senderDisplayName"
                    ).formatAsAssistantReply()
                }
            }
            _aiIsGeneratingDocument.value = false
            _aiMessages.value = _aiMessages.value + GeminiMessage(
                id = UUID.randomUUID().toString(),
                text = replyText,
                isUser = false
            )
        }
    }

    fun analyzeAudioFileInAi(uri: Uri, displayName: String) {
        val appContext = getApplication<Application>()
        _aiMessages.value = _aiMessages.value + GeminiMessage(
            id = UUID.randomUUID().toString(),
            text = "تحليل واستخلاص مضمون الملف الصوتي: $displayName",
            isUser = true
        )
        _aiIsGeneratingDocument.value = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                VoiceAndChatIntelligence.analyzeAudioUri(appContext, uri, displayName)
            }
            _aiIsGeneratingDocument.value = false
            _aiMessages.value = _aiMessages.value + GeminiMessage(
                id = UUID.randomUUID().toString(),
                text = result.assistantSummary,
                isUser = false
            )
        }
    }

    fun exportAiTextAsDocument(sourceText: String, format: DocumentExportFormat) {
        val appContext = getApplication<Application>()
        val requestLabel = when (format) {
            DocumentExportFormat.XLSX -> "تصدير التحليل إلى جدول Excel"
            DocumentExportFormat.DOCX -> "تصدير التحليل إلى مستند Word"
            DocumentExportFormat.PDF -> "تصدير التحليل إلى تقرير PDF"
        }
        _aiMessages.value = _aiMessages.value + GeminiMessage(
            id = UUID.randomUUID().toString(),
            text = requestLabel,
            isUser = true
        )
        _aiIsGeneratingDocument.value = true
        viewModelScope.launch {
            val docResult = withContext(Dispatchers.IO) {
                OfflineDocumentGenerator.generateDocument(
                    context = appContext,
                    prompt = requestLabel,
                    format = format,
                    contextReply = sourceText
                )
            }
            _aiIsGeneratingDocument.value = false
            val botMsg = if (docResult != null) {
                refreshStorageBreakdown()
                GeminiMessage(
                    id = UUID.randomUUID().toString(),
                    text = docResult.summaryText,
                    isUser = false,
                    generatedDocument = GeneratedDocumentInfo(
                        localFilePath = docResult.localFile.absolutePath,
                        contentUri = docResult.contentUri,
                        fileName = docResult.fileName,
                        fileSizeBytes = docResult.fileSizeBytes,
                        format = docResult.format,
                        mimeType = docResult.mimeType
                    )
                )
            } else {
                GeminiMessage(
                    id = UUID.randomUUID().toString(),
                    text = "تعذر تصدير التحليل إلى ${format.displayAr}.",
                    isUser = false
                )
            }
            _aiMessages.value = _aiMessages.value + botMsg
        }
    }

    private fun createInitialAiWelcomeMessage(): GeminiMessage = GeminiMessage(
        id = "msg_welcome",
        text = "أهلاً بك! أنا «مساعد سند للذكاء الاصطناعي» (منظومة عمل محلية 100% بدون إنترنت).\n" +
            "• العمل المؤسسي والميداني والريف: تحليل التقارير الطويلة، محاضر الاجتماعات، العُهد والجرد، حسابات الغطاسات والطاقة الشمسية، المساحات الريفية (لبنة/فدان)، والمولدات.\n" +
            "• الصوت والمحادثات: اضغط الميكروفون للإملاء الفوري، أو أرفق ملفاً صوتياً، أو لخّص أي محادثة لاستخراج القرارات والمهام وتصديرها فوراً إلى Excel وWord وPDF.\n" +
            "• تصميم وتحليل الصور والمستندات: إرفاق الصور والكاميرا أو تعديل مستندات Word/Excel/PDF المرفقة محلياً.",
        isUser = false
    )

    suspend fun getPeerSecurityFingerprint(peerId: String): SecurityFingerprintInfo? =
        repository.getPeerSecurityFingerprint(peerId)

    fun getOwnKeyFingerprint(): String = repository.getOwnKeyFingerprint()

    fun acceptOrganizationPolicy() = repository.acceptOrganizationPolicy()

    fun clearSecurityAlerts() = repository.clearSecurityAlerts()

    fun isOversightSessionValid(session: OversightSession?): Boolean =
        oversightLockManager.isSessionValid(session)

    fun unlockOversight(password: String): OversightAuthResult {
        val result = oversightLockManager.verifyAndUnlock(password)
        if (result is OversightAuthResult.Unlocked) {
            startOversightHeartbeatLoop()
        } else if (result is OversightAuthResult.Denied && result.lockoutSecondsRemaining > 0) {
            container.securityWatchdog.reportAlert(
                dedupKey = "oversight_lockout",
                title = "تنبيه تحقق",
                message = "رُصدت محاولات متكررة غير صحيحة وتم تفعيل التقييد المؤقت.",
                severity = WatchdogSeverity.WARNING,
                cooldownMs = 15_000L
            )
        }
        return result
    }

    fun lockOversight() {
        oversightHeartbeatJob?.cancel()
        oversightHeartbeatJob = null
        val wasUnlocked = oversightLockManager.isUnlocked()
        val myId = homeUiState.value.identity.deviceId
        val ts = System.currentTimeMillis()
        val stopProof = if (wasUnlocked) {
            oversightLockManager.buildHeartbeatProof(myId, ts, active = false)
        } else null
        oversightLockManager.lockOversight()
        if (stopProof != null) {
            viewModelScope.launch(NonCancellable) {
                repository.broadcastOversightHeartbeat(
                    active = false,
                    proofHmac = stopProof,
                    timestampMillis = ts
                )
            }
        }
    }

    private fun startOversightHeartbeatLoop() {
        oversightHeartbeatJob?.cancel()
        oversightHeartbeatJob = viewModelScope.launch {
            while (isActive && oversightLockManager.isUnlocked()) {
                val myId = homeUiState.value.identity.deviceId
                val ts = System.currentTimeMillis()
                val proof = oversightLockManager.buildHeartbeatProof(myId, ts, active = true)
                if (proof != null) {
                    repository.broadcastOversightHeartbeat(
                        active = true,
                        proofHmac = proof,
                        timestampMillis = ts
                    )
                }
                delay(5_000L)
            }
        }
    }

    val oversightFeedUiState: StateFlow<OversightFeedUiState> = combine(
        oversightLockManager.session,
        oversightLockManager.liveEvents,
        oversightLockManager.liveGroups,
        oversightLockManager.snapshotEvents,
        oversightLockManager.snapshotGroups,
        oversightLockManager.snapshotCorrespondents,
        repository.observeRecentMessages(200),
        repository.groups,
        repository.peers,
        repository.identity
    ) { values ->
        val session = values[0] as OversightSession?
        if (session == null || !oversightLockManager.isSessionValid(session)) {
            return@combine OversightFeedUiState(isUnlocked = false)
        }

        @Suppress("UNCHECKED_CAST")
        val liveEvents = values[1] as List<LiveOversightEvent>
        @Suppress("UNCHECKED_CAST")
        val liveGroups = values[2] as Map<String, LiveOversightGroupInfo>
        @Suppress("UNCHECKED_CAST")
        val snapshotEvents = values[3] as List<LiveOversightEvent>
        @Suppress("UNCHECKED_CAST")
        val snapshotGroups = values[4] as Map<String, LiveOversightGroupInfo>
        @Suppress("UNCHECKED_CAST")
        val snapshotCorrs = values[5] as Map<String, LiveOversightCorrespondentInfo>
        @Suppress("UNCHECKED_CAST")
        val localMessages = values[6] as List<MessageEntity>
        @Suppress("UNCHECKED_CAST")
        val localGroups = values[7] as List<LocalGroupEntity>
        @Suppress("UNCHECKED_CAST")
        val localPeers = values[8] as List<PeerEntity>
        val me = values[9] as LocalIdentity

        val localPeerById = localPeers.associateBy { it.deviceId }
        val localGroupById = localGroups.associateBy { it.groupId }

        val localEvents = localMessages.map { msg ->
            val isGroup = msg.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM ||
                msg.chatType == LanProtocol.CHAT_TYPE_GROUP ||
                msg.chatId == LanProtocol.GROUP_CHAT_ID
            val grp = if (msg.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) localGroupById[msg.chatId] else null
            val targetName = when {
                msg.chatId == LanProtocol.GROUP_CHAT_ID -> "المحادثة الجماعية العامة"
                grp != null -> grp.name
                msg.isOutgoing -> localPeerById[msg.chatId]?.deviceName ?: msg.receiverId
                else -> me.deviceName
            }
            val preview = when (msg.type) {
                LanProtocol.MSG_TYPE_IMAGE -> "صورة: ${msg.fileName ?: "مرفق"}"
                LanProtocol.MSG_TYPE_VOICE -> "رسالة صوتية (${msg.content})"
                LanProtocol.MSG_TYPE_FILE -> "ملف: ${msg.fileName ?: "مرفق"}"
                else -> msg.content
            }
            val resolvedDurationMs = when (msg.type) {
                LanProtocol.MSG_TYPE_CALL -> (msg.fileSize ?: 0L) * 1000L
                LanProtocol.MSG_TYPE_VOICE -> com.example.data.audio.parseDurationMillis(msg.content)
                else -> 0L
            }
            LiveOversightEvent(
                eventId = "${msg.messageId}_${msg.chatType}",
                senderId = msg.senderId,
                senderName = if (msg.isOutgoing) me.deviceName else msg.senderName,
                targetId = if (isGroup) msg.chatId else if (msg.isOutgoing) msg.chatId else me.deviceId,
                targetName = targetName,
                chatType = msg.chatType,
                groupId = if (isGroup) msg.chatId else null,
                groupName = if (msg.chatId == LanProtocol.GROUP_CHAT_ID) "المحادثة الجماعية العامة" else grp?.name,
                messageType = msg.type,
                contentPreview = preview,
                timestamp = msg.timestamp,
                sourceKind = if (msg.timestamp >= session.startedAtMillis) "LOCAL_LIVE" else "LOCAL_RECORDED",
                fullContent = msg.content.ifBlank { preview },
                filePath = msg.filePath,
                fileName = msg.fileName,
                fileSize = msg.fileSize ?: 0L,
                mimeType = msg.mimeType,
                durationMillis = resolvedDurationMs
            )
        }

        // Merge events with LIVE events taking priority while preserving non-null local filePath & richest text/metadata
        fun mergeOversightEvent(existing: LiveOversightEvent?, incoming: LiveOversightEvent): LiveOversightEvent {
            if (existing == null) return incoming
            return incoming.copy(
                fullContent = if (incoming.fullContent.length >= existing.fullContent.length) incoming.fullContent else existing.fullContent,
                filePath = incoming.filePath ?: existing.filePath,
                fileName = incoming.fileName ?: existing.fileName,
                fileSize = if (incoming.fileSize > 0L) incoming.fileSize else existing.fileSize,
                mimeType = incoming.mimeType ?: existing.mimeType,
                durationMillis = if (incoming.durationMillis > 0L) incoming.durationMillis else existing.durationMillis
            )
        }

        val mergedEventsMap = LinkedHashMap<String, LiveOversightEvent>()
        for (ev in localEvents) mergedEventsMap[ev.eventId] = mergeOversightEvent(mergedEventsMap[ev.eventId], ev)
        for (ev in snapshotEvents) mergedEventsMap[ev.eventId] = mergeOversightEvent(mergedEventsMap[ev.eventId], ev)
        for (ev in liveEvents) mergedEventsMap[ev.eventId] = mergeOversightEvent(mergedEventsMap[ev.eventId], ev)
        val allEvents = mergedEventsMap.values
            .sortedByDescending { it.timestamp }
            .take(300)

        // Merge groups from local DB, LAN snapshots, and live events
        val mergedGroups = LinkedHashMap<String, LiveOversightGroupInfo>()
        for (grp in localGroups) {
            val count = allEvents.count { it.groupId == grp.groupId }
            val lastTs = allEvents.filter { it.groupId == grp.groupId }.maxOfOrNull { it.timestamp } ?: grp.createdAt
            mergedGroups[grp.groupId] = LiveOversightGroupInfo(
                groupId = grp.groupId,
                groupName = grp.name,
                colorInt = grp.colorInt,
                iconKey = grp.iconKey,
                lastActivityAt = lastTs,
                liveMessageCount = count
            )
        }
        snapshotGroups.values.forEach { sg ->
            val prev = mergedGroups[sg.groupId]
            val count = maxOf(prev?.liveMessageCount ?: 0, allEvents.count { it.groupId == sg.groupId }, sg.liveMessageCount)
            mergedGroups[sg.groupId] = (prev ?: sg).copy(
                groupName = sg.groupName.ifBlank { prev?.groupName ?: "مجموعة محلية" },
                lastActivityAt = maxOf(prev?.lastActivityAt ?: 0L, sg.lastActivityAt),
                liveMessageCount = count
            )
        }
        liveGroups.values.forEach { lg ->
            val prev = mergedGroups[lg.groupId]
            val count = maxOf(prev?.liveMessageCount ?: 0, allEvents.count { it.groupId == lg.groupId }, lg.liveMessageCount)
            mergedGroups[lg.groupId] = (prev ?: lg).copy(
                groupName = lg.groupName.ifBlank { prev?.groupName ?: "مجموعة محلية" },
                lastActivityAt = maxOf(prev?.lastActivityAt ?: 0L, lg.lastActivityAt),
                liveMessageCount = count
            )
        }
        if (allEvents.any { it.groupId == LanProtocol.GROUP_CHAT_ID } && !mergedGroups.containsKey(LanProtocol.GROUP_CHAT_ID)) {
            val pubEvents = allEvents.filter { it.groupId == LanProtocol.GROUP_CHAT_ID }
            mergedGroups[LanProtocol.GROUP_CHAT_ID] = LiveOversightGroupInfo(
                groupId = LanProtocol.GROUP_CHAT_ID,
                groupName = "المحادثة الجماعية العامة",
                colorInt = 0xFF00A884.toInt(),
                iconKey = "GROUP",
                lastActivityAt = pubEvents.maxOf { it.timestamp },
                liveMessageCount = pubEvents.size
            )
        }

        // Merge correspondents from local private records, LAN snapshots, and live private events
        val mergedCorrs = LinkedHashMap<String, LiveOversightCorrespondentInfo>()
        fun upsertCorr(id: String, name: String, ts: Long, explicitCount: Int = 0) {
            if (id.isBlank() || id == LanProtocol.GROUP_CHAT_ID || mergedGroups.containsKey(id)) return
            val cleanName = name.ifBlank { localPeerById[id]?.deviceName ?: "جهاز محلي" }
            val color = IdentityPreferences.colorForDeviceName(cleanName)
            val prev = mergedCorrs[id]
            val actualCount = allEvents.count { ev ->
                ev.groupId.isNullOrBlank() && (ev.senderId == id || ev.targetId == id)
            }
            mergedCorrs[id] = LiveOversightCorrespondentInfo(
                correspondentId = id,
                displayName = cleanName,
                avatarColor = color,
                lastActivityAt = maxOf(prev?.lastActivityAt ?: 0L, ts),
                messageCount = maxOf(prev?.messageCount ?: 0, actualCount, explicitCount)
            )
        }

        snapshotCorrs.values.forEach { sc ->
            upsertCorr(sc.correspondentId, sc.displayName, sc.lastActivityAt, sc.messageCount)
        }
        for (ev in allEvents) {
            if (ev.groupId.isNullOrBlank()) {
                upsertCorr(ev.senderId, ev.senderName, ev.timestamp)
                upsertCorr(ev.targetId, ev.targetName, ev.timestamp)
            }
        }
        for (peer in localPeers) {
            if (allEvents.any { it.senderId == peer.deviceId || it.targetId == peer.deviceId }) {
                upsertCorr(peer.deviceId, peer.deviceName, peer.lastSeen)
            }
        }

        OversightFeedUiState(
            isUnlocked = true,
            sessionStartedAtMillis = session.startedAtMillis,
            events = allEvents,
            groups = mergedGroups.values.sortedByDescending { it.lastActivityAt },
            correspondents = mergedCorrs.values
                .groupBy { it.displayName.trim().lowercase() }
                .map { (_, sameName) ->
                    val best = sameName.maxByOrNull { it.lastActivityAt } ?: sameName.first()
                    best.copy(messageCount = sameName.maxOf { it.messageCount })
                }
                .sortedByDescending { it.lastActivityAt }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = OversightFeedUiState(isUnlocked = false)
    )

    fun sendChessInvite(chatId: String) {
        viewModelScope.launch {
            repository.sendChessInvite(chatId)
        }
    }

    fun setupChessMatch(chatId: String, myColor: ChessColor, playMode: ChessPlayMode) {
        viewModelScope.launch {
            repository.setupChessMatch(chatId, myColor, playMode)
            if (playMode == ChessPlayMode.SOLO_AI) {
                triggerAiTurnIfNeeded(chatId)
            }
        }
    }

    fun sendChessMove(chatId: String, move: ChessMove) {
        viewModelScope.launch {
            val accepted = repository.sendChessMove(chatId, move)
            if (accepted) {
                triggerAiTurnIfNeeded(chatId)
            }
        }
    }

    fun undoChessMove(chatId: String) {
        repository.undoChessMove(chatId)
    }

    fun acceptChessInvite(chatId: String) {
        viewModelScope.launch {
            repository.acceptChessInvite(chatId)
        }
    }

    fun declineChessInvite(chatId: String) {
        viewModelScope.launch {
            repository.declineChessInvite(chatId)
        }
    }

    fun cancelChessInvite(chatId: String) {
        viewModelScope.launch {
            repository.cancelChessInvite(chatId)
        }
    }

    fun resetChessGame(chatId: String) {
        viewModelScope.launch {
            repository.resetChessGame(chatId)
            triggerAiTurnIfNeeded(chatId)
        }
    }

    private fun triggerAiTurnIfNeeded(chatId: String) {
        val session = repository.chessSessions.value[chatId] ?: return
        if (session.playMode != ChessPlayMode.SOLO_AI) return
        val myColor = session.myColor ?: ChessColor.WHITE
        val aiColor = if (myColor == ChessColor.WHITE) ChessColor.BLACK else ChessColor.WHITE
        val board = session.buildGameState()
        if (board.isCheckmate || board.isDraw || board.turn != aiColor) return

        val expectedVersion = session.version
        viewModelScope.launch {
            _chessAiThinkingChatId.value = chatId
            kotlinx.coroutines.delay(260L)
            val aiMove = withContext(Dispatchers.Default) {
                ChessAiOpponent.chooseBestMove(board, aiColor, maxDepth = 2)
            }
            _chessAiThinkingChatId.value = null
            val latest = repository.chessSessions.value[chatId]
            if (aiMove != null && latest != null && latest.version == expectedVersion) {
                repository.applyAiChessMove(chatId, aiMove)
            }
        }
    }

    fun quickScanConnectedPeers(manualTargetIp: String? = null) {
        repository.quickScanConnectedPeers(manualTargetIp)
    }

    fun saveImageToGallery(bitmap: Bitmap, onDone: (Boolean) -> Unit) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val uri = com.example.data.ai.AiImageDesignEngine.saveToGallery(getApplication(), bitmap)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                onDone(uri != null)
            }
        }
    }
}
