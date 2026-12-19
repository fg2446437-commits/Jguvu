package com.example.data

import android.content.Context
import com.example.data.audio.SanadRingtoneEngine
import com.example.data.local.AppDatabase
import com.example.data.local.IdentityPreferences
import com.example.data.network.LanCallManager
import com.example.data.network.LanCallMediaEngine
import com.example.data.network.LanConnectivityMonitor
import com.example.data.network.LanNetworkService
import com.example.data.repository.MessengerRepository
import com.example.data.security.AuthLockManager
import com.example.data.security.KeystoreVault
import com.example.data.security.LanCryptoManager
import com.example.data.security.OversightLockManager
import com.example.data.security.SecurityWatchdog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LanAppContainer private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val containerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val identityPreferences: IdentityPreferences = IdentityPreferences(appContext)
    val connectivityMonitor: LanConnectivityMonitor = LanConnectivityMonitor(appContext)

    val keystoreVault: KeystoreVault = KeystoreVault(appContext)
    val authLockManager: AuthLockManager = AuthLockManager(keystoreVault)
    val cryptoManager: LanCryptoManager = LanCryptoManager(keystoreVault)
    val oversightLockManager: OversightLockManager = OversightLockManager()
    val securityWatchdog: SecurityWatchdog = SecurityWatchdog()

    private val _activeChatId = MutableStateFlow<String?>(null)
    val activeChatId: StateFlow<String?> = _activeChatId.asStateFlow()

    val ringtoneEngine: SanadRingtoneEngine = SanadRingtoneEngine(appContext)

    val callMediaEngine: LanCallMediaEngine = LanCallMediaEngine(
        context = appContext,
        cryptoManager = cryptoManager,
        mediaQualityProvider = { identityPreferences.settings.value.mediaQualityMode },
        acceleratorProvider = {
            val s = identityPreferences.settings.value
            s.connectionAcceleratorEnabled to s.acceleratorLevel
        }
    )

    val callManager: LanCallManager = LanCallManager(
        identityPrefs = identityPreferences,
        peerDao = database.peerDao(),
        messageDao = database.messageDao(),
        callLogDao = database.callLogDao(),
        mediaEngine = callMediaEngine,
        cryptoManager = cryptoManager,
        ringtoneEngine = ringtoneEngine
    )

    val networkService: LanNetworkService = LanNetworkService(
        context = appContext,
        identityPrefs = identityPreferences,
        peerDao = database.peerDao(),
        messageDao = database.messageDao(),
        groupDao = database.groupDao(),
        statusDao = database.statusDao(),
        callLogDao = database.callLogDao(),
        connectivityMonitor = connectivityMonitor,
        cryptoManager = cryptoManager,
        oversightLockManager = oversightLockManager,
        securityWatchdog = securityWatchdog
    ).apply {
        callManager = this@LanAppContainer.callManager
    }

    init {
        callManager.canAttemptCallProvider = { peer ->
            networkService.isPeerReachable(peer)
        }
        callManager.serviceAllowedProvider = { service, hasDirectLanPath ->
            var blockedReason: String? = null
            networkService.checkRelayServiceAllowed(
                service = service,
                hasDirectLanPath = hasDirectLanPath,
                onBlockedMessage = { blockedReason = it }
            )
            blockedReason
        }
        callManager.controlSender = { peerId, targetIp, targetPort, json ->
            networkService.sendEncryptedPacketToPeer(
                peerId = peerId,
                targetIp = targetIp,
                targetPort = targetPort,
                chatType = com.example.data.network.LanProtocol.CHAT_TYPE_PRIVATE,
                chatId = peerId,
                innerJson = json,
                useGroupKey = false
            )
        }
        callManager.relayMediaSender = { peerId, targetIp, targetPort, callId, mediaKind, seq, payloadBase64, rotationDegrees ->
            val me = identityPreferences.identity.value
            val frameJson = com.example.data.network.LanProtocol.buildCallMediaFrameJson(
                callId = callId,
                senderId = me.deviceId,
                mediaKind = mediaKind,
                seq = seq,
                payloadBase64 = payloadBase64,
                rotationDegrees = rotationDegrees
            )
            networkService.sendEncryptedPacketToPeer(
                peerId = peerId,
                targetIp = targetIp,
                targetPort = targetPort,
                chatType = com.example.data.network.LanProtocol.CHAT_TYPE_PRIVATE,
                chatId = peerId,
                innerJson = frameJson,
                useGroupKey = false
            )
        }
        callManager.onCallEventLogged = { entity ->
            containerScope.launch {
                val me = identityPreferences.identity.value
                val peerName = database.peerDao().getPeerById(entity.chatId)?.deviceName ?: entity.senderName
                networkService.emitLiveActivityToOversight(
                    eventId = "${entity.messageId}_${entity.chatType}",
                    senderId = entity.senderId,
                    senderName = entity.senderName,
                    targetId = if (entity.isOutgoing) entity.chatId else me.deviceId,
                    targetName = if (entity.isOutgoing) peerName else me.deviceName,
                    chatType = entity.chatType,
                    groupId = null,
                    groupName = null,
                    messageType = entity.type,
                    contentPreview = entity.content,
                    timestamp = entity.timestamp,
                    alsoMirrorToMonitors = true,
                    fullContent = entity.content,
                    filePath = entity.filePath,
                    fileName = entity.fileName,
                    fileSize = entity.fileSize ?: 0L,
                    mimeType = entity.mimeType,
                    durationMillis = (entity.fileSize ?: 0L) * 1000L
                )
            }
        }
    }

    val repository: MessengerRepository = MessengerRepository(
        context = appContext,
        identityPrefs = identityPreferences,
        peerDao = database.peerDao(),
        messageDao = database.messageDao(),
        groupDao = database.groupDao(),
        statusDao = database.statusDao(),
        callLogDao = database.callLogDao(),
        networkService = networkService,
        connectivityMonitor = connectivityMonitor,
        callManager = callManager,
        cryptoManager = cryptoManager,
        securityWatchdog = securityWatchdog,
        ringtoneEngine = ringtoneEngine
    )

    fun setActiveChatId(chatId: String?) {
        _activeChatId.value = chatId
    }

    companion object {
        @Volatile
        private var INSTANCE: LanAppContainer? = null

        fun getInstance(context: Context): LanAppContainer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: LanAppContainer(context).also { INSTANCE = it }
            }
        }
    }
}
