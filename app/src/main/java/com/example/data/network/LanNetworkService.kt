package com.example.data.network

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import android.util.Base64
import com.example.data.local.GroupDao
import com.example.data.local.GroupMemberEntity
import com.example.data.local.IdentityPreferences
import com.example.data.local.LocalGroupEntity
import com.example.data.local.LocalStatusEntity
import com.example.data.local.MessageDao
import com.example.data.local.MessageEntity
import com.example.data.local.PeerDao
import com.example.data.local.PeerEntity
import com.example.data.local.StatusDao
import com.example.data.ai.ChessColor
import com.example.data.ai.ChessGameState
import com.example.data.ai.ChessMove
import com.example.data.ai.ChessPieceType
import com.example.data.ai.ChessPlayMode
import com.example.data.security.KeySaveStatus
import com.example.data.security.LanCryptoManager
import com.example.data.security.LiveOversightCorrespondentInfo
import com.example.data.security.LiveOversightEvent
import com.example.data.security.LiveOversightGroupInfo
import com.example.data.security.OversightLockManager
import com.example.data.security.SecurityWatchdog
import com.example.data.security.WatchdogSeverity
import com.example.ui.theme.AvatarPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

data class TypingIndicatorState(
    val senderId: String,
    val senderName: String,
    val expiresAt: Long
)

data class LanChessSession(
    val chatId: String,
    val moves: List<ChessMove> = emptyList(),
    val myColor: ChessColor? = null,
    val isLanMatch: Boolean = false,
    val playMode: ChessPlayMode = ChessPlayMode.LAN_PVP,
    val isSetupConfirmed: Boolean = false,
    val isMatchAccepted: Boolean = false,
    val awaitingInviteAcceptance: Boolean = false,
    val pendingInviteFromName: String? = null,
    val version: Long = 0L
) {
    fun buildGameState(): ChessGameState {
        return ChessGameState().apply {
            moves.forEach { makeMove(it) }
        }
    }
}

class LanNetworkService(
    private val context: Context,
    private val identityPrefs: IdentityPreferences,
    private val peerDao: PeerDao,
    private val messageDao: MessageDao,
    private val groupDao: GroupDao,
    private val statusDao: StatusDao,
    private val callLogDao: com.example.data.local.CallLogDao,
    private val connectivityMonitor: LanConnectivityMonitor,
    private val cryptoManager: LanCryptoManager,
    private val oversightLockManager: OversightLockManager,
    private val securityWatchdog: SecurityWatchdog
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeOversightMonitors = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val lastSnapshotSentToMonitor = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private var heartbeatJob: Job? = null
    private var udpListenerJob: Job? = null
    private var watchdogJob: Job? = null
    private var tcpServerJob: Job? = null
    private var hybridRelayJob: Job? = null
    private var connectivityWatcherJob: Job? = null

    private var udpListenSocket: DatagramSocket? = null
    private var tcpServerSocket: ServerSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val connectivityStabilizer = ConnectivityStabilizer()
    private val sessionStabilityTracker = SessionStabilityTracker()
    private val hybridRelayClient = HybridRelayClient(
        connectivityStabilizer = connectivityStabilizer,
        sessionStabilityTracker = sessionStabilityTracker
    ).apply {
        seedFeaturePolicy(identityPrefs.featurePolicy.value)
        onPolicyUpdated = { updated ->
            identityPrefs.updateFeaturePolicy(updated)
        }
    }
    val featurePolicy: StateFlow<com.example.data.local.SanadFeaturePolicy> = identityPrefs.featurePolicy
    private val packetDeduplicator = IncomingPacketDeduplicator()
    private val immediatePulseTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    private val relayWakeupTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    private data class RelayFileAssembly(
        val totalChunks: Int,
        val createdAt: Long,
        val chunks: Array<ByteArray?>,
        var receivedCount: Int = 0
    )

    private data class PendingChessPacket(
        val peerId: String,
        val innerJson: String,
        val createdAt: Long = System.currentTimeMillis()
    )

    private val relayFileAssemblies = ConcurrentHashMap<String, RelayFileAssembly>()
    private val pendingChessPackets = ConcurrentHashMap<String, MutableList<PendingChessPacket>>()
    private val pendingPings = ConcurrentHashMap<String, Long>()
    private var quickScanJob: Job? = null

    fun triggerFastRelaySync() {
        relayWakeupTrigger.tryEmit(Unit)
    }

    fun resetRelaySessionAfterConfigChange() {
        val cfg = identityPrefs.currentConnectionConfig()
        hybridRelayClient.resetTerminalRejection(cfg)
        _hybridRelayReachable.value = false
        clearTransientPendingState(clearMonitorHistory = false)
        triggerFastRelaySync()
    }

    fun isRelayTerminallyRejected(): Boolean {
        val cfg = identityPrefs.currentConnectionConfig()
        return hybridRelayClient.isTerminallyRejected(cfg)
    }

    /**
     * Checks whether a given service is allowed by «وسيط سند».
     * Pure offline LAN-only users are never blocked; server permissions only apply
     * when relay is enabled & configured and the server explicitly disabled that service.
     */
    fun checkRelayServiceAllowed(
        service: SanadRelayService,
        hasDirectLanPath: Boolean = false,
        onBlockedMessage: ((String) -> Unit)? = null
    ): Boolean {
        val settings = identityPrefs.settings.value
        val cfg = identityPrefs.currentConnectionConfig()
        if (!settings.hybridNetworkEnabled || !cfg.isConfigured) return true
        // Allow pure direct local LAN traffic when relay is not connected and not required for this peer
        if (hasDirectLanPath && hybridRelayClient.authState.value.status != RelayAuthStatus.AUTHENTICATED) {
            return true
        }
        val perms = hybridRelayClient.servicePermissions.value
        if (!perms.isAllowed(service)) {
            onBlockedMessage?.invoke(perms.disabledMessage(service))
            return false
        }
        return true
    }

    private fun clearTransientPendingState(clearMonitorHistory: Boolean) {
        val now = System.currentTimeMillis()
        pendingPings.entries.removeIf { clearMonitorHistory || (now - it.value) > 30_000L }
        relayFileAssemblies.entries.removeIf { clearMonitorHistory || (now - it.value.createdAt) > 60_000L }
        if (clearMonitorHistory) {
            pendingChessPackets.clear()
            activeOversightMonitors.clear()
            lastSnapshotSentToMonitor.clear()
            syncedStatusesPerPeer.clear()
            sessionStabilityTracker.clearAll()
        } else {
            pendingChessPackets.entries.removeIf { (_, list) ->
                synchronized(list) {
                    list.removeIf { (now - it.createdAt) > 5 * 60_000L }
                    list.isEmpty()
                }
            }
            sessionStabilityTracker.pruneStale(now)
        }
    }

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _localIpAddress = MutableStateFlow("0.0.0.0")
    val localIpAddress: StateFlow<String> = _localIpAddress.asStateFlow()

    private val _activeTcpPort = MutableStateFlow(LanProtocol.TCP_PORT)
    val activeTcpPort: StateFlow<Int> = _activeTcpPort.asStateFlow()

    private val _hybridRelayReachable = MutableStateFlow(false)
    val hybridRelayReachable: StateFlow<Boolean> = _hybridRelayReachable.asStateFlow()

    val relayAuthState: StateFlow<RelayAuthState> = hybridRelayClient.authState
    val relayReferenceGateway: StateFlow<String> = hybridRelayClient.referenceGateway
    val relayServicePermissions: StateFlow<RelayServicePermissions> = hybridRelayClient.servicePermissions

    private val _quickScanState = MutableStateFlow(QuickOnlineScanState())
    val quickScanState: StateFlow<QuickOnlineScanState> = _quickScanState.asStateFlow()

    private val _peerTransportMeta = MutableStateFlow<Map<String, PeerTransportMeta>>(emptyMap())
    val peerTransportMeta: StateFlow<Map<String, PeerTransportMeta>> = _peerTransportMeta.asStateFlow()

    private val _lastPulseMillis = MutableStateFlow(0L)
    val lastPulseMillis: StateFlow<Long> = _lastPulseMillis.asStateFlow()

    private val _incomingMessageEvents = MutableSharedFlow<MessageEntity>(extraBufferCapacity = 32)
    val incomingMessageEvents: SharedFlow<MessageEntity> = _incomingMessageEvents.asSharedFlow()

    private val _typingByChat = MutableStateFlow<Map<String, TypingIndicatorState>>(emptyMap())
    val typingByChat: StateFlow<Map<String, TypingIndicatorState>> = _typingByChat.asStateFlow()

    private val _chessSessions = MutableStateFlow<Map<String, LanChessSession>>(emptyMap())
    val chessSessions: StateFlow<Map<String, LanChessSession>> = _chessSessions.asStateFlow()

    private val _chessDeclinedEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val chessDeclinedEvents: SharedFlow<String> = _chessDeclinedEvents.asSharedFlow()

    @Volatile
    var callManager: LanCallManager? = null

    @Volatile
    var onPeerReadyForFlush: (suspend (String) -> Unit)? = null

    @Volatile
    var onPeriodicFlushTick: (suspend () -> Unit)? = null

    private val syncedStatusesPerPeer = Collections.synchronizedSet(HashSet<String>())

    fun isHybridRelayConfiguredAndEnabled(): Boolean {
        val settings = identityPrefs.settings.value
        val cfg = identityPrefs.currentConnectionConfig()
        return settings.hybridNetworkEnabled &&
            cfg.isConfigured &&
            !hybridRelayClient.isTerminallyRejected(cfg)
    }

    fun isPeerReachable(peer: PeerEntity?): Boolean {
        if (peer == null) return false
        if (peer.lastIp.isNotBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(peer.lastIp)) {
            return true
        }
        return isHybridRelayConfiguredAndEnabled()
    }

    private val receivedImagesDir: File by lazy {
        File(context.filesDir, "received_media/images").apply { mkdirs() }
    }

    private val receivedFilesDir: File by lazy {
        File(context.filesDir, "received_media/files").apply { mkdirs() }
    }

    private val receivedVoiceNotesDir: File by lazy {
        File(context.filesDir, "voice_notes").apply { mkdirs() }
    }

    private val receivedStatusesDir: File by lazy {
        File(context.filesDir, "received_media/statuses").apply { mkdirs() }
    }

    @Synchronized
    fun start() {
        if (_isRunning.value) return
        _isRunning.value = true

        acquireMulticastLock()
        startTcpServer()
        startUdpDiscoveryListener()
        startUdpHeartbeatSender()
        startPeerTimeoutWatchdog()
        startConnectivityWatcher()
        startHybridRelayLoop()
    }

    @Synchronized
    fun stop() {
        if (!_isRunning.value) return
        _isRunning.value = false

        heartbeatJob?.cancel()
        udpListenerJob?.cancel()
        watchdogJob?.cancel()
        tcpServerJob?.cancel()
        hybridRelayJob?.cancel()
        connectivityWatcherJob?.cancel()

        runCatching { udpListenSocket?.close() }
        runCatching { tcpServerSocket?.close() }
        udpListenSocket = null
        tcpServerSocket = null
        _hybridRelayReachable.value = false
        clearTransientPendingState(clearMonitorHistory = true)

        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wifiManager =
                context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val lock = wifiManager?.createMulticastLock("lanpulse_discovery_lock")
            lock?.setReferenceCounted(false)
            lock?.acquire()
            multicastLock = lock
        }.onFailure {
            Log.w(TAG, "Unable to acquire MulticastLock: ${it.message}")
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
            multicastLock = null
        }
    }

    private fun startConnectivityWatcher() {
        connectivityWatcherJob?.cancel()
        connectivityWatcherJob = scope.launch {
            var lastKnownIp = connectivityMonitor.connectionInfo.value.localIp
            var lastWakeAt = 0L
            connectivityMonitor.connectionInfo.collect { info ->
                if (!isActive || !_isRunning.value) return@collect
                if (info.localIp != lastKnownIp) {
                    lastKnownIp = info.localIp
                    val now = System.currentTimeMillis()
                    clearTransientPendingState(clearMonitorHistory = false)
                    // Debounce rapid Wi-Fi handoffs and avoid waking a terminally rejected relay loop
                    if (now - lastWakeAt >= 1_200L) {
                        lastWakeAt = now
                        immediatePulseTrigger.tryEmit(Unit)
                        if (info.isLanConnected && !isRelayTerminallyRejected()) {
                            triggerFastRelaySync()
                        }
                    }
                }
            }
        }
    }

    private fun startUdpHeartbeatSender() {
        heartbeatJob = scope.launch {
            var sendSocket: DatagramSocket? = null
            try {
                sendSocket = DatagramSocket().apply { broadcast = true }
                while (isActive && _isRunning.value) {
                    runCatching {
                        if (sendSocket?.isClosed == true) {
                            sendSocket = DatagramSocket().apply { broadcast = true }
                        }
                        val currentIp = resolveLocalIpAddress()
                        _localIpAddress.value = currentIp

                        val me = identityPrefs.identity.value
                        val payload = LanProtocol.buildDiscoveryPingJson(
                            deviceId = me.deviceId,
                            deviceName = me.deviceName,
                            tcpPort = _activeTcpPort.value,
                            avatarColor = me.avatarColor,
                            publicKey = cryptoManager.getMyPublicKeyBase64()
                        )
                        val bytes = payload.toByteArray(Charsets.UTF_8)
                        val targets = resolveBroadcastAddresses()
                        for (addr in targets) {
                            for (udpPort in PortRecoveryPlanner.UDP_DISCOVERY_PORTS) {
                                runCatching {
                                    val packet = DatagramPacket(
                                        bytes,
                                        bytes.size,
                                        addr,
                                        udpPort
                                    )
                                    sendSocket?.send(packet)
                                }
                            }
                        }
                        // Direct unicast ping to known peer IPs across all discovery ports
                        val knownPeers = peerDao.getAllPeers()
                        for (p in knownPeers) {
                            if (p.lastIp.isNotBlank() && p.lastIp != currentIp) {
                                for (udpPort in PortRecoveryPlanner.UDP_DISCOVERY_PORTS) {
                                    runCatching {
                                        val uAddr = InetAddress.getByName(p.lastIp)
                                        val uPacket = DatagramPacket(bytes, bytes.size, uAddr, udpPort)
                                        sendSocket?.send(uPacket)
                                    }
                                }
                            }
                        }
                        _lastPulseMillis.value = System.currentTimeMillis()
                    }.onFailure {
                        Log.w(TAG, "UDP heartbeat error: ${it.message}")
                        runCatching { sendSocket?.close() }
                        sendSocket = null
                    }
                    kotlinx.coroutines.withTimeoutOrNull(LanProtocol.HEARTBEAT_INTERVAL_MS) {
                        immediatePulseTrigger.first()
                    }
                }
            } catch (_: CancellationException) {
                // Handled gracefully
            } finally {
                runCatching { sendSocket?.close() }
            }
        }
    }

    private fun startUdpDiscoveryListener() {
        udpListenerJob = scope.launch {
            var portIndex = 0
            while (isActive && _isRunning.value) {
                val bindPort = PortRecoveryPlanner.UDP_DISCOVERY_PORTS[
                    portIndex % PortRecoveryPlanner.UDP_DISCOVERY_PORTS.size
                ]
                try {
                    val socket = DatagramSocket(null).apply {
                        reuseAddress = true
                        broadcast = true
                        soTimeout = 2_000
                        bind(InetSocketAddress(bindPort))
                    }
                    udpListenSocket = socket
                    val buffer = ByteArray(4096)
                    while (isActive && _isRunning.value) {
                        val packet = DatagramPacket(buffer, buffer.size)
                        try {
                            socket.receive(packet)
                            val senderIp = packet.address?.hostAddress ?: continue
                            // Strict LAN path isolation: reject packets not originating from local LAN subnets
                            if (HybridNetworkPolicy.classifyIncomingSource(senderIp, fromRelay = false) != NetworkRouteChannel.LOCAL_LAN) {
                                continue
                            }
                            val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                            when (val parsed = LanProtocol.parsePacket(raw)) {
                                is LanProtocol.IncomingPacket.DiscoveryPing -> handleDiscoveryPing(parsed, senderIp)
                                is LanProtocol.IncomingPacket.PeerProbe -> handlePeerProbe(parsed, senderIp)
                                else -> Unit
                            }
                        } catch (_: SocketTimeoutException) {
                            // Periodic check for isActive
                        } catch (e: Exception) {
                            if (isActive && _isRunning.value) {
                                Log.w(TAG, "UDP receive error on $bindPort: ${e.message}")
                                break
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (isActive && _isRunning.value) {
                        Log.w(TAG, "UDP discovery listener bind failed on $bindPort: ${e.message}")
                        portIndex = (portIndex + 1) % PortRecoveryPlanner.UDP_DISCOVERY_PORTS.size
                        delay(1_000L)
                    }
                } finally {
                    runCatching { udpListenSocket?.close() }
                    udpListenSocket = null
                }
            }
        }
    }

    private suspend fun handleDiscoveryPing(
        ping: LanProtocol.IncomingPacket.DiscoveryPing,
        senderIp: String
    ) {
        val myId = identityPrefs.identity.value.deviceId
        if (ping.deviceId == myId) return
        if (!HybridNetworkPolicy.isStrictLocalLanIpv4(senderIp)) return

        val existingById = peerDao.getPeerById(ping.deviceId)
        val existingByName = if (existingById == null) peerDao.getPeerByName(ping.deviceName) else null

        if (existingByName != null && existingByName.deviceId != ping.deviceId) {
            val oldId = existingByName.deviceId
            runCatching {
                messageDao.migrateChatId(oldId, ping.deviceId)
                messageDao.migrateSenderId(oldId, ping.deviceId)
                messageDao.migrateReceiverId(oldId, ping.deviceId)
                callLogDao.migratePeerId(oldId, ping.deviceId)
                groupDao.migrateGroupMemberPeerId(oldId, ping.deviceId)
                cryptoManager.migratePeerKey(oldId, ping.deviceId)
                peerDao.deletePeerById(oldId)
            }
        }
        val keyStatus = cryptoManager.savePeerPublicKeyWithStatus(ping.deviceId, ping.publicKey)
        if (keyStatus == KeySaveStatus.KEY_CHANGED) {
            securityWatchdog.reportAlert(
                dedupKey = "key_changed:${ping.deviceId}",
                title = "تغيّر معرّف جلسة جهاز",
                message = "تغيّر معرّف جلسة الجهاز ${ping.deviceName} على الشبكة المحلية.",
                severity = WatchdogSeverity.CRITICAL,
                sourceHint = senderIp,
                cooldownMs = 45_000L
            )
        }

        val wasOffline = existingById == null || !existingById.isOnline
        val ipChanged = existingById != null && existingById.lastIp != senderIp
        if (existingById != null && existingById.isOnline && existingById.lastIp.isNotBlank() && senderIp.isNotBlank() && existingById.lastIp != senderIp) {
            securityWatchdog.reportAlert(
                dedupKey = "peer_ip_swap:${ping.deviceId}:$senderIp",
                title = "تبدّل مسار جهاز متصل",
                message = "تغيّر مسار اتصال ${ping.deviceName} فجأة على الشبكة المحلية.",
                severity = WatchdogSeverity.WARNING,
                sourceHint = senderIp,
                cooldownMs = 30_000L
            )
        }
        val color = ping.avatarColor
            ?: existingById?.avatarColor
            ?: existingByName?.avatarColor
            ?: IdentityPreferences.colorForDeviceName(ping.deviceName)

        val now = System.currentTimeMillis()
        val updatedRows = if (existingById != null) {
            peerDao.refreshPeerHeartbeat(
                deviceId = ping.deviceId,
                deviceName = ping.deviceName,
                lastIp = senderIp,
                tcpPort = ping.tcpPort,
                lastSeen = now,
                avatarColor = color
            )
        } else {
            0
        }
        if (updatedRows == 0) {
            val peer = PeerEntity(
                deviceId = ping.deviceId,
                deviceName = ping.deviceName,
                lastIp = senderIp,
                tcpPort = ping.tcpPort,
                lastSeen = now,
                isOnline = true,
                avatarColor = color
            )
            peerDao.upsertPeer(peer)
        }
        val activePeer = PeerEntity(
            deviceId = ping.deviceId,
            deviceName = ping.deviceName,
            lastIp = senderIp,
            tcpPort = ping.tcpPort,
            lastSeen = now,
            isOnline = true,
            avatarColor = color
        )
        recordPeerTransportMeta(
            deviceId = ping.deviceId,
            routeChannel = NetworkRouteChannel.LOCAL_LAN,
            endpointHint = "$senderIp:${ping.tcpPort}"
        )
        sessionStabilityTracker.markResponsive(ping.deviceId, now)
        callManager?.updateActiveCallPeerIpIfMatched(ping.deviceId, senderIp)

        if (wasOffline || ipChanged) {
            scope.launch {
                syncActiveStatusesToPeer(activePeer)
                requestPeerStatuses(activePeer)
                syncCustomGroupsToPeer(activePeer)
                flushPendingChessPackets(activePeer.deviceId)
                runCatching { onPeerReadyForFlush?.invoke(activePeer.deviceId) }
            }
        }
    }

    private suspend fun handlePeerProbe(
        probe: LanProtocol.IncomingPacket.PeerProbe,
        senderIp: String
    ) {
        val me = identityPrefs.identity.value
        if (probe.senderId == me.deviceId) return
        if (!HybridNetworkPolicy.isStrictLocalLanIpv4(senderIp)) return

        ensurePeerKnown(probe.senderId, probe.senderName, senderIp)
        recordPeerTransportMeta(
            deviceId = probe.senderId,
            routeChannel = NetworkRouteChannel.LOCAL_LAN,
            endpointHint = senderIp
        )
        val pingPayload = LanProtocol.buildDiscoveryPingJson(
            deviceId = me.deviceId,
            deviceName = me.deviceName,
            tcpPort = _activeTcpPort.value,
            avatarColor = me.avatarColor,
            publicKey = cryptoManager.getMyPublicKeyBase64()
        ).toByteArray(Charsets.UTF_8)
        runCatching {
            val uAddr = InetAddress.getByName(senderIp)
            DatagramSocket().use { s ->
                for (udpPort in PortRecoveryPlanner.UDP_DISCOVERY_PORTS) {
                    runCatching {
                        s.send(DatagramPacket(pingPayload, pingPayload.size, uAddr, udpPort))
                    }
                }
            }
        }
    }

    private fun isStatusAllowedForPeer(status: LocalStatusEntity, peerId: String): Boolean {
        val closeFriends = identityPrefs.closeFriendsIds.value
        val audienceIds = runCatching {
            val arr = org.json.JSONArray(status.audiencePeerIdsJson)
            buildSet {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptySet())
        return when (status.audienceMode) {
            "EXCEPT" -> peerId !in audienceIds
            "ONLY_WITH" -> peerId in audienceIds
            "CLOSE_FRIENDS" -> {
                val allowed = if (audienceIds.isNotEmpty()) audienceIds else closeFriends
                peerId in allowed
            }
            else -> true
        }
    }

    private suspend fun syncActiveStatusesToPeer(peer: PeerEntity) {
        val now = System.currentTimeMillis()
        val activeMine = statusDao.getActiveOutgoingStatuses(now)
        for (status in activeMine) {
            if (!isStatusAllowedForPeer(status, peer.deviceId)) continue
            val key = "${peer.deviceId}:${status.statusId}"
            if (!syncedStatusesPerPeer.add(key)) continue
            val mediaFile = status.imagePath?.let { File(it) }?.takeIf { it.exists() }
            val resolvedMime = when {
                mediaFile == null -> null
                status.type == LanProtocol.STATUS_TYPE_VIDEO -> "video/mp4"
                status.type == LanProtocol.STATUS_TYPE_VOICE -> "audio/mp4"
                else -> "image/jpeg"
            }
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
                mimeType = resolvedMime,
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
            if (mediaFile != null) {
                sendEncryptedFileToPeer(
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
                sendEncryptedPacketToPeer(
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

    private suspend fun requestPeerStatuses(peer: PeerEntity) {
        val myId = identityPrefs.identity.value.deviceId
        val reqJson = LanProtocol.buildStatusSyncRequestJson(requesterId = myId)
        sendEncryptedPacketToPeer(
            peerId = peer.deviceId,
            targetIp = peer.lastIp,
            targetPort = peer.tcpPort,
            chatType = LanProtocol.CHAT_TYPE_PRIVATE,
            chatId = peer.deviceId,
            innerJson = reqJson,
            useGroupKey = false
        )
    }

    private suspend fun syncCustomGroupsToPeer(peer: PeerEntity) {
        val allGroups = groupDao.getAllGroups()
        for (group in allGroups) {
            val members = groupDao.getMembersForGroup(group.groupId)
            if (members.any { it.deviceId == peer.deviceId }) {
                val wireMembers = members.map { LanProtocol.GroupMemberWire(it.deviceId, it.displayName) }
                val groupKeyB64 = Base64.encodeToString(
                    cryptoManager.getOrCreateGroupKey(group.groupId),
                    Base64.NO_WRAP
                )
                val syncJson = LanProtocol.buildGroupInviteJson(
                    groupId = group.groupId,
                    groupName = group.name,
                    iconKey = group.iconKey,
                    colorInt = group.colorInt,
                    creatorId = group.createdById,
                    members = wireMembers,
                    packetType = LanProtocol.PACKET_GROUP_SYNC,
                    groupKeyBase64 = groupKeyB64
                )
                sendEncryptedPacketToPeer(
                    peerId = peer.deviceId,
                    targetIp = peer.lastIp,
                    targetPort = peer.tcpPort,
                    chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                    chatId = peer.deviceId,
                    innerJson = syncJson,
                    useGroupKey = false
                )
            }
        }
    }

    private fun isTcpEndpointReachable(ip: String, primaryPort: Int): Boolean {
        if (!HybridNetworkPolicy.isStrictLocalLanIpv4(ip)) return false
        val ports = listOf(primaryPort, LanProtocol.TCP_PORT).distinct()
        return ports.any { port ->
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, port), 850)
                }
                true
            }.getOrDefault(false)
        }
    }

    private fun startPeerTimeoutWatchdog() {
        watchdogJob = scope.launch {
            var tickCounter = 0L
            while (isActive) {
                delay(LanProtocol.WATCHDOG_INTERVAL_MS)
                tickCounter++
                val now = System.currentTimeMillis()
                val cutoff = now - LanProtocol.PEER_TIMEOUT_MS
                runCatching {
                    val candidatePeers = peerDao.getOnlinePeers()
                    val me = identityPrefs.identity.value
                    for (candidate in candidatePeers) {
                        if (candidate.lastSeen < (now - 6_000L) &&
                            candidate.lastIp.isNotBlank() &&
                            HybridNetworkPolicy.isStrictLocalLanIpv4(candidate.lastIp)
                        ) {
                            runCatching {
                                val probePayload = LanProtocol.buildPeerProbeJson(
                                    senderId = me.deviceId,
                                    senderName = me.deviceName
                                ).toByteArray(Charsets.UTF_8)
                                val pingPayload = LanProtocol.buildDiscoveryPingJson(
                                    deviceId = me.deviceId,
                                    deviceName = me.deviceName,
                                    tcpPort = _activeTcpPort.value,
                                    avatarColor = me.avatarColor,
                                    publicKey = cryptoManager.getMyPublicKeyBase64()
                                ).toByteArray(Charsets.UTF_8)
                                val uAddr = InetAddress.getByName(candidate.lastIp)
                                DatagramSocket().use { s ->
                                    for (udpPort in PortRecoveryPlanner.UDP_DISCOVERY_PORTS) {
                                        runCatching {
                                            s.send(DatagramPacket(probePayload, probePayload.size, uAddr, udpPort))
                                            s.send(DatagramPacket(pingPayload, pingPayload.size, uAddr, udpPort))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Before marking any stale peer offline, run a fast TCP socket reachability check
                    // so OEM UDP broadcast sleeping does not flip active peers to offline.
                    val staleCandidates = peerDao.getOnlinePeers().filter { it.lastSeen < cutoff }
                    val confirmedOfflineIds = mutableListOf<String>()
                    for (stale in staleCandidates) {
                        if (isTcpEndpointReachable(stale.lastIp, stale.tcpPort)) {
                            peerDao.refreshPeerHeartbeat(
                                deviceId = stale.deviceId,
                                deviceName = stale.deviceName,
                                lastIp = stale.lastIp,
                                tcpPort = stale.tcpPort,
                                lastSeen = System.currentTimeMillis(),
                                avatarColor = stale.avatarColor
                            )
                        } else {
                            confirmedOfflineIds.add(stale.deviceId)
                        }
                    }

                    peerDao.markStalePeersOffline(cutoff)
                    if (confirmedOfflineIds.isNotEmpty()) {
                        syncedStatusesPerPeer.removeAll { key ->
                            confirmedOfflineIds.any { peerId -> key.startsWith("$peerId:") }
                        }
                    }
                    statusDao.purgeExpiredStatuses(now)
                }

                // Silent background verification of real Wi-Fi/internet health (~every 7.5s)
                if (tickCounter % 5L == 0L) {
                    runCatching { connectivityMonitor.probeNetworkSilently() }
                }
                // Automatic non-blocking retry flush of pending/failed outgoing messages & chess packets (~every 3s)
                if (tickCounter % 2L == 0L) {
                    runCatching { flushPendingChessPackets(null) }
                    runCatching { onPeriodicFlushTick?.invoke() }
                }
                // Periodic bounded cleanup of pendingPings, relay assemblies, and stability maps (~every 15s)
                if (tickCounter % 10L == 0L) {
                    clearTransientPendingState(clearMonitorHistory = false)
                }

                val currentTyping = _typingByChat.value
                if (currentTyping.any { it.value.expiresAt <= now }) {
                    _typingByChat.value = currentTyping.filterValues { it.expiresAt > now }
                }
            }
        }
    }

    private fun startTcpServer() {
        tcpServerJob = scope.launch {
            var portIndex = 0
            while (isActive && _isRunning.value) {
                val bindPort = PortRecoveryPlanner.TCP_PORTS[portIndex % PortRecoveryPlanner.TCP_PORTS.size]
                try {
                    val server = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(bindPort))
                    }
                    tcpServerSocket = server
                    _activeTcpPort.value = bindPort

                    while (isActive && _isRunning.value) {
                        try {
                            val client = server.accept()
                            launch {
                                handleIncomingTcpClient(client)
                            }
                        } catch (e: Exception) {
                            if (isActive && _isRunning.value) {
                                Log.w(TAG, "TCP accept error on $bindPort: ${e.message}")
                                break
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (isActive && _isRunning.value) {
                        Log.w(TAG, "TCP server bind failed on $bindPort: ${e.message}")
                        portIndex = (portIndex + 1) % PortRecoveryPlanner.TCP_PORTS.size
                        delay(1_000L)
                    }
                } finally {
                    runCatching { tcpServerSocket?.close() }
                    tcpServerSocket = null
                }
            }
        }
    }

    private suspend fun handleIncomingTcpClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = 30_000
                client.tcpNoDelay = true
                runCatching {
                    client.receiveBufferSize = 128 * 1024
                    client.sendBufferSize = 128 * 1024
                    client.trafficClass = 0x10
                }
                val senderIp = client.inetAddress?.hostAddress.orEmpty()
                // Strict boundary: raw TCP socket only accepts verified local LAN peers
                if (!HybridNetworkPolicy.isStrictLocalLanIpv4(senderIp)) {
                    Log.w(TAG, "Dropped non-LAN raw TCP connection attempt")
                    return@use
                }
                val input = DataInputStream(BufferedInputStream(client.getInputStream(), LanProtocol.BUFFER_SIZE))
                val rawJson = LanProtocol.readFramedJson(input)
                when (val packet = LanProtocol.parsePacket(rawJson)) {
                    is LanProtocol.IncomingPacket.KeyExchange -> {
                        val me = identityPrefs.identity.value
                        if (packet.deviceId == me.deviceId) return@use
                        cryptoManager.savePeerPublicKey(packet.deviceId, packet.publicKey)
                        ensurePeerKnown(packet.deviceId, packet.deviceName, senderIp)
                        if (packet.replyExpected) {
                            val reply = LanProtocol.buildKeyExchangeJson(
                                deviceId = me.deviceId,
                                deviceName = me.deviceName,
                                publicKey = cryptoManager.getMyPublicKeyBase64(),
                                replyExpected = false
                            )
                            val out = DataOutputStream(BufferedOutputStream(client.getOutputStream(), LanProtocol.BUFFER_SIZE))
                            LanProtocol.writeFramedJson(out, reply)
                            out.flush()
                        }
                    }

                    is LanProtocol.IncomingPacket.E2eeEnvelope -> {
                        handleIncomingE2eeEnvelope(packet, input, senderIp, fromRelay = false)
                    }

                    else -> {
                        Log.w(TAG, "Rejected incompatible TCP packet")
                        if (senderIp.isNotBlank()) {
                            securityWatchdog.reportAlert(
                                dedupKey = "non_e2ee:$senderIp",
                                title = "محاولة اتصال غير متوافقة",
                                message = "تم صد محاولة اتصال بصيغة غير متوافقة على الشبكة المحلية.",
                                severity = WatchdogSeverity.WARNING,
                                sourceHint = senderIp
                            )
                        }
                    }
                }
            }.onFailure {
                Log.w(TAG, "Failed handling incoming TCP packet: ${it.message}")
            }
        }
    }

    private suspend fun handleIncomingE2eeEnvelope(
        envelope: LanProtocol.IncomingPacket.E2eeEnvelope,
        input: DataInputStream?,
        senderIp: String,
        fromRelay: Boolean = false
    ) {
        val myId = identityPrefs.identity.value.deviceId
        if (envelope.senderId == myId) return
        ensurePeerKnown(envelope.senderId, envelope.senderName, senderIp)
        if (identityPrefs.isPeerBlocked(envelope.senderId)) {
            securityWatchdog.reportAlert(
                dedupKey = "blocked_peer:${envelope.senderId}",
                title = "صد محاولة من جهاز محظور",
                message = "حاول جهاز محظور (${envelope.senderName.ifBlank { "مجهول" }}) إرسال بيانات وتم حجبها.",
                severity = WatchdogSeverity.INFO,
                sourceHint = senderIp,
                cooldownMs = 60_000L
            )
            return
        }

        envelope.senderPubKey?.let { pub ->
            val keyStatus = cryptoManager.savePeerPublicKeyWithStatus(envelope.senderId, pub)
            if (keyStatus == KeySaveStatus.KEY_CHANGED) {
                securityWatchdog.reportAlert(
                    dedupKey = "key_changed:${envelope.senderId}",
                    title = "تغيّر معرّف جلسة جهاز",
                    message = "تغيّر معرّف الجلسة للجهاز ${envelope.senderName.ifBlank { "جهاز متصل" }}.",
                    severity = WatchdogSeverity.CRITICAL,
                    sourceHint = senderIp,
                    cooldownMs = 45_000L
                )
            }
        }

        val decryptionKey = if (envelope.keyMode == LanProtocol.KEY_MODE_GROUP) {
            cryptoManager.getGroupKeyIfExists(envelope.chatId)
        } else {
            cryptoManager.derivePeerAesKey(myId, envelope.senderId)
        }

        if (decryptionKey == null) {
            Log.w(TAG, "Missing decryption key for ${envelope.keyMode} from ${envelope.senderId}")
            securityWatchdog.reportAlert(
                dedupKey = "missing_key:${envelope.senderId}:$senderIp",
                title = "حزمة من مصدر غير معروف",
                message = "وصلت حزمة بيانات من جلسة غير معروفة (${envelope.senderName.ifBlank { "مصدر خارجي" }}) وتم تجاهلها.",
                severity = WatchdogSeverity.WARNING,
                sourceHint = senderIp
            )
            return
        }

        val aadContext = "${envelope.keyMode}:${envelope.chatId}:${envelope.senderId}"
        val innerJson = cryptoManager.decryptStringWithKey(
            keyBytes = decryptionKey,
            encodedPayload = envelope.encPayload,
            aadContext = aadContext
        ) ?: run {
            Log.w(TAG, "Envelope verification failed from ${envelope.senderId}")
            securityWatchdog.reportAlert(
                dedupKey = "auth_fail:${envelope.senderId}:$senderIp",
                title = "تعذر التحقق من جلسة جهاز",
                message = "تعذر مطابقة الجلسة الواردة من ${envelope.senderName.ifBlank { "جهاز غير معروف" }}.",
                severity = WatchdogSeverity.WARNING,
                sourceHint = senderIp
            )
            return
        }

        if (!fromRelay && HybridNetworkPolicy.isStrictLocalLanIpv4(senderIp)) {
            recordPeerTransportMeta(
                deviceId = envelope.senderId,
                routeChannel = NetworkRouteChannel.LOCAL_LAN,
                endpointHint = senderIp
            )
            callManager?.updateActiveCallPeerIpIfMatched(envelope.senderId, senderIp)
        } else if (fromRelay) {
            val prevMeta = _peerTransportMeta.value[envelope.senderId]
            val hasFreshLan = prevMeta?.routeChannel == NetworkRouteChannel.LOCAL_LAN &&
                (System.currentTimeMillis() - prevMeta.lastVerifiedAt) < 12_000L
            if (!hasFreshLan) {
                recordPeerTransportMeta(
                    deviceId = envelope.senderId,
                    routeChannel = NetworkRouteChannel.INTERNET_RELAY,
                    endpointHint = "relay"
                )
            }
        }
        sessionStabilityTracker.markResponsive(envelope.senderId)

        if (identityPrefs.applyFeaturePolicyUpdatePacket(innerJson) != null) {
            return
        }

        when (val innerPacket = LanProtocol.parsePacket(innerJson)) {
            is LanProtocol.IncomingPacket.TextMessage -> handleIncomingText(innerPacket, senderIp)
            is LanProtocol.IncomingPacket.Ack -> handleIncomingAck(innerPacket)
            is LanProtocol.IncomingPacket.FileMeta -> {
                if (input != null) {
                    handleIncomingFileStream(
                        meta = innerPacket,
                        input = input,
                        senderIp = senderIp,
                        decryptionKey = decryptionKey,
                        streamMessageId = envelope.streamMessageId ?: innerPacket.messageId
                    )
                }
            }
            is LanProtocol.IncomingPacket.RelayFileChunk -> handleIncomingRelayFileChunk(innerPacket, senderIp)
            is LanProtocol.IncomingPacket.StatusUpdate -> {
                if (input != null) {
                    handleIncomingStatus(
                        status = innerPacket,
                        input = input,
                        senderIp = senderIp,
                        decryptionKey = decryptionKey,
                        streamMessageId = envelope.streamMessageId ?: innerPacket.statusId
                    )
                }
            }
            is LanProtocol.IncomingPacket.StatusSyncRequest -> handleStatusSyncRequest(innerPacket, senderIp)
            is LanProtocol.IncomingPacket.GroupInvite -> handleIncomingGroupInvite(innerPacket)
            is LanProtocol.IncomingPacket.TypingSignal -> handleIncomingTyping(innerPacket)
            is LanProtocol.IncomingPacket.CallInvite -> {
                ensurePeerKnown(innerPacket.callerId, innerPacket.callerName, senderIp)
                callManager?.handleIncomingCallInvite(innerPacket, senderIp)
            }
            is LanProtocol.IncomingPacket.CallAccept -> callManager?.handleIncomingCallAccept(innerPacket, senderIp)
            is LanProtocol.IncomingPacket.CallReject -> callManager?.handleIncomingCallReject(innerPacket)
            is LanProtocol.IncomingPacket.CallBusy -> callManager?.handleIncomingCallBusy(innerPacket)
            is LanProtocol.IncomingPacket.CallEnd -> callManager?.handleIncomingCallEnd(innerPacket)
            is LanProtocol.IncomingPacket.CallStateUpdate -> callManager?.handleIncomingCallStateUpdate(innerPacket)
            is LanProtocol.IncomingPacket.CallMediaFrame -> callManager?.handleIncomingRelayedMedia(innerPacket)
            is LanProtocol.IncomingPacket.OversightHeartbeat -> handleOversightHeartbeat(innerPacket)
            is LanProtocol.IncomingPacket.OversightMirror -> handleOversightMirror(innerPacket)
            is LanProtocol.IncomingPacket.OversightSnapshot -> handleOversightSnapshot(innerPacket)
            is LanProtocol.IncomingPacket.ChessEvent -> handleIncomingChessEvent(innerPacket, senderIp)
            is LanProtocol.IncomingPacket.StatusQuestionAnswer -> handleIncomingStatusQuestionAnswer(innerPacket, senderIp)
            else -> Unit
        }
    }

    private suspend fun handleIncomingText(
        packet: LanProtocol.IncomingPacket.TextMessage,
        senderIp: String
    ) {
        val myId = identityPrefs.identity.value.deviceId
        if (packet.senderId == myId) return
        if (identityPrefs.isPeerBlocked(packet.senderId)) return
        if (packetDeduplicator.isDuplicateAndRecord(packet.senderId, packet.messageId)) return

        val chatId = resolveIncomingChatId(packet.chatType, packet.receiverId, packet.senderId)
        if (HybridNetworkPolicy.isStrictLocalLanIpv4(senderIp)) {
            ensurePeerKnown(packet.senderId, packet.senderName, senderIp)
        }
        if (packet.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) {
            ensureCustomGroupPlaceholder(chatId, packet.senderId, packet.senderName)
        }
        clearTypingForChat(chatId, packet.senderId)

        val entity = MessageEntity(
            messageId = packet.messageId,
            chatId = chatId,
            senderId = packet.senderId,
            senderName = packet.senderName,
            receiverId = packet.receiverId,
            chatType = packet.chatType,
            type = LanProtocol.MSG_TYPE_TEXT,
            content = packet.content,
            timestamp = packet.timestampMillis,
            status = LanProtocol.STATUS_DELIVERED,
            isOutgoing = false,
            isReadLocally = false,
            replyToMessageId = packet.replyToMessageId,
            replyToSenderName = packet.replyToSenderName,
            replyToPreview = packet.replyToPreview
        )
        val inserted = messageDao.insertMessage(entity)
        if (inserted != -1L) {
            _incomingMessageEvents.tryEmit(entity)
            scope.launch {
                val targetName = if (entity.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) {
                    groupDao.getGroupById(chatId)?.name ?: "مجموعة محلية"
                } else {
                    identityPrefs.identity.value.deviceName
                }
                val grp = if (entity.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) {
                    groupDao.getGroupById(chatId)
                } else null
                emitLiveActivityToOversight(
                    eventId = "${entity.messageId}_${entity.chatType}",
                    senderId = entity.senderId,
                    senderName = entity.senderName,
                    targetId = if (grp != null) chatId else identityPrefs.identity.value.deviceId,
                    targetName = targetName,
                    chatType = entity.chatType,
                    groupId = grp?.groupId ?: if (entity.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) chatId else null,
                    groupName = grp?.name ?: if (entity.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) targetName else null,
                    groupColorInt = grp?.colorInt ?: 0xFF00A884.toInt(),
                    groupIconKey = grp?.iconKey ?: "GROUP",
                    messageType = entity.type,
                    contentPreview = entity.content,
                    timestamp = entity.timestamp,
                    alsoMirrorToMonitors = true,
                    fullContent = entity.content
                )
            }
        }

        if (packet.chatType == LanProtocol.CHAT_TYPE_PRIVATE) {
            sendAckToPeer(
                peerId = packet.senderId,
                fallbackIp = senderIp,
                messageId = packet.messageId,
                ackStatus = LanProtocol.ACK_DELIVERED
            )
        }
    }

    private suspend fun handleIncomingFileStream(
        meta: LanProtocol.IncomingPacket.FileMeta,
        input: DataInputStream,
        senderIp: String,
        decryptionKey: ByteArray,
        streamMessageId: String
    ) {
        val myId = identityPrefs.identity.value.deviceId
        if (meta.senderId == myId) return
        if (identityPrefs.isPeerBlocked(meta.senderId)) return
        if (meta.fileSize > MAX_FILE_TRANSFER_BYTES) return
        if (packetDeduplicator.isDuplicateAndRecord(meta.senderId, meta.messageId)) return

        if (HybridNetworkPolicy.isStrictLocalLanIpv4(senderIp)) {
            ensurePeerKnown(meta.senderId, meta.senderName, senderIp)
        }

        val isImage = meta.mimeType.startsWith("image/", ignoreCase = true)
        val isVoice = meta.mimeType.startsWith("audio/", ignoreCase = true) ||
            meta.fileName.endsWith(".m4a", ignoreCase = true) ||
            meta.fileName.startsWith("voice_", ignoreCase = true)
        val targetDir = when {
            isImage -> receivedImagesDir
            isVoice -> receivedVoiceNotesDir
            else -> receivedFilesDir
        }
        val safeName = LanProtocol.sanitizeFileName(meta.fileName)
        val destFile = File(targetDir, "${System.currentTimeMillis()}_${safeName}")

        cryptoManager.decryptStreamToFile(
            keyBytes = decryptionKey,
            streamMessageId = streamMessageId,
            input = input,
            destFile = destFile,
            maxPlainBytes = MAX_FILE_TRANSFER_BYTES
        )

        val chatId = resolveIncomingChatId(meta.chatType, meta.receiverId, meta.senderId)
        if (meta.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) {
            ensureCustomGroupPlaceholder(chatId, meta.senderId, meta.senderName)
        }
        clearTypingForChat(chatId, meta.senderId)

        val resolvedType = when {
            isImage -> LanProtocol.MSG_TYPE_IMAGE
            isVoice -> LanProtocol.MSG_TYPE_VOICE
            else -> LanProtocol.MSG_TYPE_FILE
        }
        val resolvedContent = if (isVoice) {
            val durMs = meta.durationMillis.takeIf { it > 0L }
                ?: com.example.data.audio.extractAudioDurationMs(destFile)
            com.example.data.audio.formatDurationMillis(durMs)
        } else {
            safeName
        }

        val entity = MessageEntity(
            messageId = meta.messageId,
            chatId = chatId,
            senderId = meta.senderId,
            senderName = meta.senderName,
            receiverId = meta.receiverId,
            chatType = meta.chatType,
            type = resolvedType,
            content = resolvedContent,
            filePath = destFile.absolutePath,
            fileName = safeName,
            fileSize = meta.fileSize,
            mimeType = meta.mimeType,
            timestamp = meta.timestampMillis,
            status = LanProtocol.STATUS_DELIVERED,
            isOutgoing = false,
            isReadLocally = false,
            replyToMessageId = meta.replyToMessageId,
            replyToSenderName = meta.replyToSenderName,
            replyToPreview = meta.replyToPreview
        )
        val inserted = messageDao.insertMessage(entity)
        if (inserted != -1L) {
            _incomingMessageEvents.tryEmit(entity)
            scope.launch {
                val grp = if (entity.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) {
                    groupDao.getGroupById(chatId)
                } else null
                val targetName = grp?.name ?: if (entity.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) {
                    "مجموعة محلية"
                } else {
                    identityPrefs.identity.value.deviceName
                }
                val previewText = when (resolvedType) {
                    LanProtocol.MSG_TYPE_IMAGE -> "صورة: $safeName"
                    LanProtocol.MSG_TYPE_VOICE -> "رسالة صوتية ($resolvedContent)"
                    else -> "ملف: $safeName"
                }
                val voiceDurationMs = if (isVoice) {
                    meta.durationMillis.takeIf { it > 0L }
                        ?: com.example.data.audio.extractAudioDurationMs(destFile)
                } else 0L
                emitLiveActivityToOversight(
                    eventId = "${entity.messageId}_${entity.chatType}",
                    senderId = entity.senderId,
                    senderName = entity.senderName,
                    targetId = if (entity.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) chatId else identityPrefs.identity.value.deviceId,
                    targetName = targetName,
                    chatType = entity.chatType,
                    groupId = if (entity.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) chatId else null,
                    groupName = if (entity.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) targetName else null,
                    groupColorInt = grp?.colorInt ?: 0xFF00A884.toInt(),
                    groupIconKey = grp?.iconKey ?: "GROUP",
                    messageType = resolvedType,
                    contentPreview = previewText,
                    timestamp = entity.timestamp,
                    alsoMirrorToMonitors = true,
                    fullContent = previewText,
                    filePath = entity.filePath,
                    fileName = entity.fileName,
                    fileSize = entity.fileSize ?: 0L,
                    mimeType = entity.mimeType,
                    durationMillis = voiceDurationMs
                )
            }
        }

        if (meta.chatType == LanProtocol.CHAT_TYPE_PRIVATE) {
            sendAckToPeer(
                peerId = meta.senderId,
                fallbackIp = senderIp,
                messageId = meta.messageId,
                ackStatus = LanProtocol.ACK_DELIVERED
            )
        }
    }

    private suspend fun handleIncomingStatus(
        status: LanProtocol.IncomingPacket.StatusUpdate,
        input: DataInputStream,
        senderIp: String,
        decryptionKey: ByteArray,
        streamMessageId: String
    ) {
        val myId = identityPrefs.identity.value.deviceId
        if (status.authorId == myId) return
        if (status.expiresAt <= System.currentTimeMillis()) return

        ensurePeerKnown(status.authorId, status.authorName, senderIp)

        var localMediaPath: String? = null
        val isMediaStatus = status.statusType == LanProtocol.STATUS_TYPE_IMAGE ||
            status.statusType == LanProtocol.STATUS_TYPE_VIDEO ||
            status.statusType == LanProtocol.STATUS_TYPE_VOICE
        if (isMediaStatus && status.fileSize > 0L && status.fileSize <= MAX_FILE_TRANSFER_BYTES) {
            val defaultExt = when (status.statusType) {
                LanProtocol.STATUS_TYPE_VIDEO -> "mp4"
                LanProtocol.STATUS_TYPE_VOICE -> "m4a"
                else -> "jpg"
            }
            val safeName = LanProtocol.sanitizeFileName(status.fileName ?: "status_${status.statusId}.$defaultExt")
            val destFile = File(receivedStatusesDir, "${status.createdAt}_${safeName}")
            cryptoManager.decryptStreamToFile(
                keyBytes = decryptionKey,
                streamMessageId = streamMessageId,
                input = input,
                destFile = destFile,
                maxPlainBytes = MAX_FILE_TRANSFER_BYTES
            )
            localMediaPath = destFile.absolutePath
        }

        val existing = statusDao.getStatusById(status.statusId)
        statusDao.upsertStatus(
            LocalStatusEntity(
                statusId = status.statusId,
                authorId = status.authorId,
                authorName = status.authorName,
                authorAvatarColor = status.authorAvatarColor,
                type = status.statusType,
                textContent = status.textContent,
                backgroundColor = status.backgroundColor,
                imagePath = localMediaPath ?: existing?.imagePath,
                createdAt = status.createdAt,
                expiresAt = status.expiresAt,
                isOutgoing = false,
                isViewed = existing?.isViewed ?: false,
                questionPrompt = status.questionPrompt,
                questionAnswersJson = existing?.questionAnswersJson ?: "[]",
                overlaysJson = status.overlaysJson,
                trimStartMs = status.trimStartMs,
                trimEndMs = status.trimEndMs,
                isMuted = status.isMuted,
                musicLabel = status.musicLabel,
                audioDurationMs = status.audioDurationMs,
                viewsCount = existing?.viewsCount ?: 0
            )
        )
    }

    private suspend fun handleIncomingStatusQuestionAnswer(
        packet: LanProtocol.IncomingPacket.StatusQuestionAnswer,
        senderIp: String
    ) {
        val myId = identityPrefs.identity.value.deviceId
        if (packet.respondentId == myId) return
        if (HybridNetworkPolicy.isStrictLocalLanIpv4(senderIp)) {
            ensurePeerKnown(packet.respondentId, packet.respondentName, senderIp)
        }
        val status = statusDao.getStatusById(packet.statusId) ?: return
        val existingArr = runCatching { org.json.JSONArray(status.questionAnswersJson) }.getOrDefault(org.json.JSONArray())
        for (i in 0 until existingArr.length()) {
            val obj = existingArr.optJSONObject(i) ?: continue
            if (obj.optString("respondentId") == packet.respondentId &&
                obj.optLong("timestamp") == packet.timestampMillis &&
                obj.optString("answerText") == packet.answerText
            ) {
                return
            }
        }
        val answerObj = org.json.JSONObject().apply {
            put("answerId", "${packet.respondentId}_${packet.timestampMillis}")
            put("respondentId", packet.respondentId)
            put("respondentName", packet.respondentName)
            put("answerText", packet.answerText)
            put("timestamp", packet.timestampMillis)
            put("isFavorite", false)
        }
        existingArr.put(answerObj)
        statusDao.updateQuestionAnswers(status.statusId, existingArr.toString())
    }

    private suspend fun handleStatusSyncRequest(
        request: LanProtocol.IncomingPacket.StatusSyncRequest,
        senderIp: String
    ) {
        val myId = identityPrefs.identity.value.deviceId
        if (request.requesterId == myId) return
        val peer = peerDao.getPeerById(request.requesterId) ?: return
        val targetPeer = if (senderIp.isNotBlank() && peer.lastIp != senderIp) {
            peer.copy(lastIp = senderIp)
        } else {
            peer
        }
        // Reset per-peer dedup keys so requester receives all active statuses on request
        syncedStatusesPerPeer.removeAll { it.startsWith("${targetPeer.deviceId}:") }
        syncActiveStatusesToPeer(targetPeer)
    }

    private suspend fun handleIncomingGroupInvite(invite: LanProtocol.IncomingPacket.GroupInvite) {
        invite.groupKeyBase64?.let { keyB64 ->
            runCatching { Base64.decode(keyB64, Base64.NO_WRAP) }.getOrNull()?.let { keyBytes ->
                cryptoManager.storeGroupKey(invite.groupId, keyBytes)
            }
        }
        groupDao.upsertGroup(
            LocalGroupEntity(
                groupId = invite.groupId,
                name = invite.groupName,
                iconKey = invite.iconKey,
                colorInt = invite.colorInt,
                createdById = invite.creatorId,
                createdAt = invite.timestampMillis
            )
        )
        val members = invite.members.map {
            GroupMemberEntity(
                groupId = invite.groupId,
                deviceId = it.deviceId,
                displayName = it.displayName,
                joinedAt = invite.timestampMillis
            )
        }
        groupDao.replaceGroupMembers(invite.groupId, members)
    }

    private fun handleIncomingTyping(signal: LanProtocol.IncomingPacket.TypingSignal) {
        val myId = identityPrefs.identity.value.deviceId
        if (signal.senderId == myId) return

        val effectiveChatId = when (signal.chatType) {
            LanProtocol.CHAT_TYPE_GROUP -> LanProtocol.GROUP_CHAT_ID
            LanProtocol.CHAT_TYPE_GROUP_CUSTOM -> signal.chatId
            else -> signal.senderId
        }
        val current = _typingByChat.value.toMutableMap()
        if (signal.isTyping) {
            current[effectiveChatId] = TypingIndicatorState(
                senderId = signal.senderId,
                senderName = signal.senderName,
                expiresAt = System.currentTimeMillis() + TYPING_EXPIRY_MS
            )
        } else {
            current.remove(effectiveChatId)
        }
        _typingByChat.value = current
    }

    private fun clearTypingForChat(chatId: String, senderId: String) {
        val current = _typingByChat.value
        val existing = current[chatId] ?: return
        if (existing.senderId == senderId) {
            _typingByChat.value = current - chatId
        }
    }

    private suspend fun ensureCustomGroupPlaceholder(
        groupId: String,
        senderId: String,
        senderName: String
    ) {
        val existing = groupDao.getGroupById(groupId)
        if (existing == null) {
            groupDao.upsertGroup(
                LocalGroupEntity(
                    groupId = groupId,
                    name = "مجموعة محلية",
                    iconKey = "GROUP",
                    colorInt = AvatarPalette[abs(groupId.hashCode()) % AvatarPalette.size],
                    createdById = senderId,
                    createdAt = System.currentTimeMillis()
                )
            )
            groupDao.upsertMembers(
                listOf(
                    GroupMemberEntity(
                        groupId = groupId,
                        deviceId = senderId,
                        displayName = senderName,
                        joinedAt = System.currentTimeMillis()
                    ),
                    GroupMemberEntity(
                        groupId = groupId,
                        deviceId = identityPrefs.identity.value.deviceId,
                        displayName = identityPrefs.identity.value.deviceName,
                        joinedAt = System.currentTimeMillis()
                    )
                )
            )
        }
    }

    private fun resolveIncomingChatId(
        chatType: String,
        receiverId: String,
        senderId: String
    ): String {
        return when (chatType) {
            LanProtocol.CHAT_TYPE_GROUP -> LanProtocol.GROUP_CHAT_ID
            LanProtocol.CHAT_TYPE_GROUP_CUSTOM -> receiverId
            else -> senderId
        }
    }

    private suspend fun handleIncomingAck(packet: LanProtocol.IncomingPacket.Ack) {
        val myId = identityPrefs.identity.value.deviceId
        if (packet.senderId == myId) return
        val existing = messageDao.getMessageById(packet.messageId) ?: return
        // Only outgoing messages transition through delivery/read states; prevents ACK loops
        if (!existing.isOutgoing) return
        if (existing.status == LanProtocol.STATUS_READ) return

        val newStatus = when (packet.status) {
            LanProtocol.ACK_READ -> LanProtocol.STATUS_READ
            LanProtocol.ACK_DELIVERED -> LanProtocol.STATUS_DELIVERED
            else -> return
        }
        messageDao.updateMessageStatus(packet.messageId, newStatus)
    }

    private suspend fun ensurePeerKnown(senderId: String, senderName: String, senderIp: String) {
        if (senderId.isBlank()) return
        val now = System.currentTimeMillis()
        val safeIp = if (senderIp.isNotBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(senderIp)) senderIp else ""
        val existing = peerDao.getPeerById(senderId)
        if (existing == null) {
            peerDao.upsertPeer(
                PeerEntity(
                    deviceId = senderId,
                    deviceName = senderName.ifBlank { "جهاز متصل" },
                    lastIp = safeIp,
                    tcpPort = LanProtocol.TCP_PORT,
                    lastSeen = now,
                    isOnline = true,
                    avatarColor = IdentityPreferences.colorForDeviceName(senderName.ifBlank { senderId })
                )
            )
        } else {
            val resolvedIp = safeIp.ifBlank { existing.lastIp }
            val updated = peerDao.refreshPeerHeartbeat(
                deviceId = senderId,
                deviceName = senderName.ifBlank { existing.deviceName },
                lastIp = resolvedIp,
                tcpPort = existing.tcpPort,
                lastSeen = now,
                avatarColor = existing.avatarColor
            )
            if (updated == 0) {
                peerDao.upsertPeer(
                    existing.copy(
                        deviceName = senderName.ifBlank { existing.deviceName },
                        lastIp = resolvedIp,
                        lastSeen = now,
                        isOnline = true
                    )
                )
            }
        }
    }

    private fun recordPeerTransportMeta(
        deviceId: String,
        routeChannel: NetworkRouteChannel,
        clusterHash: String = "",
        endpointHint: String = "",
        rttMs: Long = 0L,
        privateNumber: String = "",
        serverHost: String = ""
    ) {
        if (deviceId.isBlank()) return
        val prev = _peerTransportMeta.value[deviceId]
        val savedAddr = identityPrefs.policyCache.getPeerAddress(deviceId)
        val resolvedNum = privateNumber.trim()
            .ifBlank { prev?.privateNumber.orEmpty() }
            .ifBlank { savedAddr?.first.orEmpty() }
        val resolvedHost = HybridNetworkPolicy.extractServerHost(
            serverHost.ifBlank { prev?.serverHost.orEmpty() }.ifBlank { savedAddr?.second.orEmpty() }
        )
        if (resolvedNum.isNotBlank() || resolvedHost.isNotBlank()) {
            identityPrefs.policyCache.recordPeerAddress(deviceId, resolvedNum, resolvedHost)
        }
        val qualified = HybridNetworkPolicy.formatQualifiedAddress(resolvedNum, resolvedHost)
        val updated = PeerTransportMeta(
            deviceId = deviceId,
            routeChannel = routeChannel,
            clusterHash = clusterHash.ifBlank { prev?.clusterHash.orEmpty() },
            endpointHint = endpointHint.ifBlank { prev?.endpointHint.orEmpty() },
            rttMs = if (rttMs > 0L) rttMs else (prev?.rttMs ?: 0L),
            lastVerifiedAt = System.currentTimeMillis(),
            privateNumber = resolvedNum,
            serverHost = resolvedHost,
            qualifiedAddress = qualified
        )
        _peerTransportMeta.value = _peerTransportMeta.value + (deviceId to updated)
    }

    private fun startHybridRelayLoop() {
        hybridRelayJob?.cancel()
        hybridRelayJob = scope.launch {
            var relayCursor = 0L
            var failedAttempt = 0
            while (isActive && _isRunning.value) {
                val settings = identityPrefs.settings.value
                val config = identityPrefs.currentConnectionConfig()
                if (!settings.hybridNetworkEnabled || !config.isConfigured) {
                    _hybridRelayReachable.value = false
                    failedAttempt = 0
                    kotlinx.coroutines.withTimeoutOrNull(4_000L) {
                        relayWakeupTrigger.collect { throw CancellationException("relay_wakeup") }
                    }
                    continue
                }

                // Immediately halt automatic reconnection on terminal server decisions
                // (AUTH_REJECTED, GATEWAY_MISMATCH, REVOKED_BY_SERVER, ACCOUNT_EXPIRED)
                if (hybridRelayClient.isTerminallyRejected(config)) {
                    _hybridRelayReachable.value = false
                    failedAttempt = 0
                    clearTransientPendingState(clearMonitorHistory = false)
                    runCatching {
                        relayWakeupTrigger.first()
                    }
                    continue
                }

                val isAccel = settings.connectionAcceleratorEnabled
                val pollMs = when {
                    !isAccel -> 3_000L
                    settings.acceleratorLevel == "turbo" -> 750L
                    settings.acceleratorLevel == "balanced" -> 1_500L
                    else -> 2_800L
                }

                val me = identityPrefs.identity.value
                val t0 = System.currentTimeMillis()
                val batch = hybridRelayClient.syncPresenceAndPoll(
                    config = config,
                    myDeviceId = me.deviceId,
                    myDeviceName = me.deviceName,
                    myAvatarColor = me.avatarColor,
                    myAvatarIconKey = me.avatarIconKey,
                    myPublicKeyBase64 = cryptoManager.getMyPublicKeyBase64(),
                    sinceCursor = relayCursor,
                    accelerated = isAccel
                )
                val rtt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)

                if (batch == null) {
                    _hybridRelayReachable.value = false
                    if (hybridRelayClient.isTerminallyRejected(config)) {
                        failedAttempt = 0
                        clearTransientPendingState(clearMonitorHistory = false)
                        runCatching { relayWakeupTrigger.first() }
                        continue
                    }
                    val retryDelay = sessionStabilityTracker.nextRetryDelayMs(failedAttempt++)
                    val backoffMs = if (isAccel) retryDelay.coerceAtLeast(1_100L) else 4_500L
                    runCatching {
                        kotlinx.coroutines.withTimeoutOrNull(backoffMs) {
                            relayWakeupTrigger.collect { throw CancellationException("relay_wakeup") }
                        }
                    }
                    continue
                }

                failedAttempt = 0
                if (!batch.authenticated) {
                    _hybridRelayReachable.value = false
                    if (batch.rejectionStatus?.isTerminalRejection == true ||
                        hybridRelayClient.isTerminallyRejected(config)
                    ) {
                        clearTransientPendingState(clearMonitorHistory = false)
                        runCatching { relayWakeupTrigger.first() }
                    } else {
                        runCatching {
                            kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                                relayWakeupTrigger.collect { throw CancellationException("relay_wakeup") }
                            }
                        }
                    }
                    continue
                }

                if (batch.referenceGateway.isNotBlank()) {
                    identityPrefs.sanadClientPreferences.updateReferenceGateway(batch.referenceGateway)
                }
                batch.featurePolicy?.let { identityPrefs.updateFeaturePolicy(it) }

                _hybridRelayReachable.value = batch.serverReachable
                relayCursor = batch.nextCursor

                val batchHost = HybridNetworkPolicy.extractServerHost(
                    batch.activeEndpoint.ifBlank { config.normalizedEndpoint }
                )
                val nowMillis = System.currentTimeMillis()
                for (rp in batch.peers) {
                    if (rp.publicKeyBase64.isNotBlank()) {
                        cryptoManager.savePeerPublicKey(rp.deviceId, rp.publicKeyBase64)
                    }
                    val rpHost = rp.serverHost.ifBlank { batchHost }
                    if (rp.privateNumber.isNotBlank() || rpHost.isNotBlank()) {
                        identityPrefs.policyCache.recordPeerAddress(rp.deviceId, rp.privateNumber, rpHost)
                    }
                    val existing = peerDao.getPeerById(rp.deviceId)
                    val hasActiveLan = existing != null &&
                        existing.isOnline &&
                        existing.lastIp.isNotBlank() &&
                        HybridNetworkPolicy.isStrictLocalLanIpv4(existing.lastIp) &&
                        (nowMillis - existing.lastSeen) < LanProtocol.PEER_TIMEOUT_MS
                    if (!hasActiveLan) {
                        val effectiveOnline = if (rp.isOnline) {
                            sessionStabilityTracker.markResponsive(rp.deviceId, nowMillis)
                            true
                        } else {
                            false
                        }
                        peerDao.upsertPeer(
                            PeerEntity(
                                deviceId = rp.deviceId,
                                deviceName = rp.deviceName,
                                lastIp = existing?.lastIp.orEmpty(),
                                tcpPort = existing?.tcpPort ?: LanProtocol.TCP_PORT,
                                lastSeen = if (effectiveOnline) nowMillis else rp.lastSeenAt,
                                isOnline = effectiveOnline,
                                avatarColor = rp.avatarColor
                            )
                        )
                        recordPeerTransportMeta(
                            deviceId = rp.deviceId,
                            routeChannel = NetworkRouteChannel.INTERNET_RELAY,
                            clusterHash = rp.clusterHash,
                            endpointHint = "cluster:${rp.clusterHash.take(8)}",
                            rttMs = rtt,
                            privateNumber = rp.privateNumber,
                            serverHost = rpHost
                        )
                    } else if (rp.privateNumber.isNotBlank() || rpHost.isNotBlank()) {
                        recordPeerTransportMeta(
                            deviceId = rp.deviceId,
                            routeChannel = NetworkRouteChannel.LOCAL_LAN,
                            clusterHash = rp.clusterHash,
                            endpointHint = existing?.lastIp.orEmpty(),
                            rttMs = rtt,
                            privateNumber = rp.privateNumber,
                            serverHost = rpHost
                        )
                    }
                }

                for (env in batch.envelopes) {
                    if (packetDeduplicator.isDuplicateAndRecord(env.senderId, "relay:${env.relayEventId}")) {
                        continue
                    }
                    if (hybridRelayClient.ingestPolicyUpdateJson(env.envelopeJson) != null) {
                        continue
                    }
                    val parsed = LanProtocol.parsePacket(env.envelopeJson)
                    if (parsed is LanProtocol.IncomingPacket.E2eeEnvelope) {
                        handleIncomingE2eeEnvelope(
                            envelope = parsed,
                            input = null,
                            senderIp = "",
                            fromRelay = true
                        )
                    }
                }

                runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(pollMs) {
                        relayWakeupTrigger.first()
                    }
                }
            }
        }
    }

    private suspend fun handleIncomingRelayFileChunk(
        chunk: LanProtocol.IncomingPacket.RelayFileChunk,
        senderIp: String
    ) {
        val myId = identityPrefs.identity.value.deviceId
        if (chunk.senderId == myId) return
        if (identityPrefs.isPeerBlocked(chunk.senderId)) return
        if (chunk.fileSize > MAX_RELAY_FILE_BYTES || chunk.totalChunks > 256) return
        ensurePeerKnown(chunk.senderId, chunk.senderName, senderIp)

        val key = "${chunk.senderId}:${chunk.messageId}"
        val now = System.currentTimeMillis()
        relayFileAssemblies.entries.removeIf { now - it.value.createdAt > 120_000L }

        val assembly = relayFileAssemblies.getOrPut(key) {
            RelayFileAssembly(
                totalChunks = chunk.totalChunks,
                createdAt = now,
                chunks = arrayOfNulls(chunk.totalChunks)
            )
        }
        if (assembly.totalChunks != chunk.totalChunks) {
            relayFileAssemblies.remove(key)
            return
        }
        val decodedBytes = runCatching { Base64.decode(chunk.dataBase64, Base64.NO_WRAP) }.getOrNull() ?: return
        synchronized(assembly) {
            if (assembly.chunks[chunk.chunkIndex] == null) {
                assembly.chunks[chunk.chunkIndex] = decodedBytes
                assembly.receivedCount++
            }
            if (assembly.receivedCount < assembly.totalChunks) return
        }
        relayFileAssemblies.remove(key)

        if (packetDeduplicator.isDuplicateAndRecord(chunk.senderId, "relay_file:${chunk.messageId}")) return

        val totalSize = assembly.chunks.sumOf { it?.size ?: 0 }
        if (totalSize <= 0 || totalSize > MAX_RELAY_FILE_BYTES) return

        val isImage = chunk.mimeType.startsWith("image/", ignoreCase = true)
        val isVoice = chunk.mimeType.startsWith("audio/", ignoreCase = true) ||
            chunk.fileName.endsWith(".m4a", ignoreCase = true) ||
            chunk.fileName.startsWith("voice_", ignoreCase = true)
        val targetDir = when {
            chunk.isStatus -> receivedStatusesDir
            isImage -> receivedImagesDir
            isVoice -> receivedVoiceNotesDir
            else -> receivedFilesDir
        }
        val safeName = LanProtocol.sanitizeFileName(chunk.fileName)
        val destFile = File(targetDir, "${System.currentTimeMillis()}_${safeName}")
        runCatching {
            FileOutputStream(destFile).use { fos ->
                BufferedOutputStream(fos, LanProtocol.BUFFER_SIZE).use { bos ->
                    for (part in assembly.chunks) {
                        if (part != null) bos.write(part)
                    }
                    bos.flush()
                }
            }
        }.onFailure {
            runCatching { destFile.delete() }
            return
        }

        if (chunk.isStatus && !chunk.statusJson.isNullOrBlank()) {
            val parsedStatus = LanProtocol.parsePacket(chunk.statusJson) as? LanProtocol.IncomingPacket.StatusUpdate
                ?: return
            if (parsedStatus.expiresAt <= System.currentTimeMillis()) return
            val existing = statusDao.getStatusById(parsedStatus.statusId)
            statusDao.upsertStatus(
                LocalStatusEntity(
                    statusId = parsedStatus.statusId,
                    authorId = parsedStatus.authorId,
                    authorName = parsedStatus.authorName,
                    authorAvatarColor = parsedStatus.authorAvatarColor,
                    type = parsedStatus.statusType,
                    textContent = parsedStatus.textContent,
                    backgroundColor = parsedStatus.backgroundColor,
                    imagePath = destFile.absolutePath,
                    createdAt = parsedStatus.createdAt,
                    expiresAt = parsedStatus.expiresAt,
                    isOutgoing = false,
                    isViewed = existing?.isViewed ?: false,
                    questionPrompt = parsedStatus.questionPrompt,
                    questionAnswersJson = existing?.questionAnswersJson ?: "[]",
                    overlaysJson = parsedStatus.overlaysJson,
                    trimStartMs = parsedStatus.trimStartMs,
                    trimEndMs = parsedStatus.trimEndMs,
                    isMuted = parsedStatus.isMuted,
                    musicLabel = parsedStatus.musicLabel,
                    audioDurationMs = parsedStatus.audioDurationMs,
                    viewsCount = existing?.viewsCount ?: 0
                )
            )
            return
        }

        val chatId = resolveIncomingChatId(chunk.chatType, chunk.receiverId, chunk.senderId)
        if (chunk.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) {
            ensureCustomGroupPlaceholder(chatId, chunk.senderId, chunk.senderName)
        }
        clearTypingForChat(chatId, chunk.senderId)

        val resolvedType = when {
            isImage -> LanProtocol.MSG_TYPE_IMAGE
            isVoice -> LanProtocol.MSG_TYPE_VOICE
            else -> LanProtocol.MSG_TYPE_FILE
        }
        val resolvedContent = if (isVoice) {
            val durMs = chunk.durationMillis.takeIf { it > 0L }
                ?: com.example.data.audio.extractAudioDurationMs(destFile)
            com.example.data.audio.formatDurationMillis(durMs)
        } else {
            safeName
        }

        val entity = MessageEntity(
            messageId = chunk.messageId,
            chatId = chatId,
            senderId = chunk.senderId,
            senderName = chunk.senderName,
            receiverId = chunk.receiverId,
            chatType = chunk.chatType,
            type = resolvedType,
            content = resolvedContent,
            filePath = destFile.absolutePath,
            fileName = safeName,
            fileSize = destFile.length(),
            mimeType = chunk.mimeType,
            timestamp = chunk.timestampMillis,
            status = LanProtocol.STATUS_DELIVERED,
            isOutgoing = false,
            isReadLocally = false,
            replyToMessageId = chunk.replyToMessageId,
            replyToSenderName = chunk.replyToSenderName,
            replyToPreview = chunk.replyToPreview
        )
        val inserted = messageDao.insertMessage(entity)
        if (inserted != -1L) {
            _incomingMessageEvents.tryEmit(entity)
        }
        if (chunk.chatType == LanProtocol.CHAT_TYPE_PRIVATE) {
            sendAckToPeer(
                peerId = chunk.senderId,
                fallbackIp = senderIp,
                messageId = chunk.messageId,
                ackStatus = LanProtocol.ACK_DELIVERED
            )
        }
    }

    suspend fun ensurePeerKeyExchanged(
        peerId: String,
        targetIp: String,
        targetPort: Int
    ): Boolean = withContext(Dispatchers.IO) {
        if (cryptoManager.hasPeerPublicKey(peerId)) return@withContext true

        val hasRelay = isHybridRelayConfiguredAndEnabled()
        val connectTimeout = if (hasRelay) FAST_ISOLATION_TCP_TIMEOUT_MS else TCP_CONNECT_TIMEOUT_MS

        if (targetIp.isNotBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(targetIp)) {
            val me = identityPrefs.identity.value
            val candidatePorts = (listOf(targetPort) + PortRecoveryPlanner.TCP_PORTS).distinct()
            for (port in candidatePorts) {
                val exchanged = runCatching {
                    Socket().use { socket ->
                        socket.tcpNoDelay = true
                        socket.soTimeout = connectTimeout
                        runCatching {
                            socket.sendBufferSize = 128 * 1024
                            socket.receiveBufferSize = 128 * 1024
                            socket.trafficClass = 0x10
                        }
                        socket.connect(InetSocketAddress(targetIp, port), connectTimeout)
                        val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), LanProtocol.BUFFER_SIZE))
                        val input = DataInputStream(BufferedInputStream(socket.getInputStream(), LanProtocol.BUFFER_SIZE))
                        val reqJson = LanProtocol.buildKeyExchangeJson(
                            deviceId = me.deviceId,
                            deviceName = me.deviceName,
                            publicKey = cryptoManager.getMyPublicKeyBase64(),
                            replyExpected = true
                        )
                        LanProtocol.writeFramedJson(out, reqJson)
                        out.flush()
                        val respRaw = LanProtocol.readFramedJson(input)
                        val resp = LanProtocol.parsePacket(respRaw) as? LanProtocol.IncomingPacket.KeyExchange
                        if (resp != null && resp.deviceId == peerId) {
                            cryptoManager.savePeerPublicKey(resp.deviceId, resp.publicKey)
                        } else {
                            false
                        }
                    }
                }.getOrElse {
                    Log.w(TAG, "Key exchange attempt failed with $peerId (port $port): ${it.message}")
                    false
                }
                if (exchanged) return@withContext true
            }
        }

        if (hasRelay) {
            val settings = identityPrefs.settings.value
            val config = identityPrefs.currentConnectionConfig()
            if (config.isConfigured && !hybridRelayClient.isTerminallyRejected(config)) {
                val me = identityPrefs.identity.value
                val batch = hybridRelayClient.syncPresenceAndPoll(
                    config = config,
                    myDeviceId = me.deviceId,
                    myDeviceName = me.deviceName,
                    myAvatarColor = me.avatarColor,
                    myAvatarIconKey = me.avatarIconKey,
                    myPublicKeyBase64 = cryptoManager.getMyPublicKeyBase64(),
                    sinceCursor = 0L,
                    accelerated = settings.connectionAcceleratorEnabled
                )
                batch?.peers?.forEach { rp ->
                    if (rp.publicKeyBase64.isNotBlank()) {
                        cryptoManager.savePeerPublicKey(rp.deviceId, rp.publicKeyBase64)
                    }
                }
            }
        }
        cryptoManager.hasPeerPublicKey(peerId)
    }

    suspend fun sendEncryptedPacketToPeer(
        peerId: String,
        targetIp: String,
        targetPort: Int,
        chatType: String,
        chatId: String,
        innerJson: String,
        useGroupKey: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val me = identityPrefs.identity.value
        val keyMode = if (useGroupKey) LanProtocol.KEY_MODE_GROUP else LanProtocol.KEY_MODE_PAIRWISE
        val keyBytes = if (useGroupKey) {
            cryptoManager.getOrCreateGroupKey(chatId)
        } else {
            if (!ensurePeerKeyExchanged(peerId, targetIp, targetPort)) return@withContext false
            cryptoManager.derivePeerAesKey(me.deviceId, peerId) ?: return@withContext false
        }

        val aadContext = "$keyMode:$chatId:${me.deviceId}"
        val encPayload = cryptoManager.encryptStringWithKey(keyBytes, innerJson, aadContext)
        val envelopeJson = LanProtocol.buildE2eeEnvelopeJson(
            senderId = me.deviceId,
            senderName = me.deviceName,
            senderPubKey = cryptoManager.getMyPublicKeyBase64(),
            chatType = chatType,
            chatId = chatId,
            keyMode = keyMode,
            encPayload = encPayload
        )

        val settings = identityPrefs.settings.value
        val relayConfig = if (settings.hybridNetworkEnabled) {
            identityPrefs.currentConnectionConfig().takeIf {
                it.isConfigured && !hybridRelayClient.isTerminallyRejected(it)
            }
        } else null

        // 1) Direct local/cross-subnet TCP route when peer has verified strict LAN IPv4
        if (targetIp.isNotBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(targetIp)) {
            val fastTimeout = if (relayConfig != null) FAST_ISOLATION_TCP_TIMEOUT_MS else TCP_CONNECT_TIMEOUT_MS
            if (sendTextPacket(targetIp, targetPort, envelopeJson, connectTimeoutMs = fastTimeout)) {
                sessionStabilityTracker.markResponsive(peerId)
                return@withContext true
            }
        }

        // 2) Authenticated «وسيط سند» relay fallback (handles client isolation & cross-subnet gaps)
        if (relayConfig != null) {
            var pushed = hybridRelayClient.pushEnvelope(
                config = relayConfig,
                senderId = me.deviceId,
                targetDeviceId = peerId,
                envelopeJson = envelopeJson,
                accelerated = settings.connectionAcceleratorEnabled
            )
            if (!pushed && !hybridRelayClient.isTerminallyRejected(relayConfig)) {
                delay(sessionStabilityTracker.nextRetryDelayMs(0))
                pushed = hybridRelayClient.pushEnvelope(
                    config = relayConfig,
                    senderId = me.deviceId,
                    targetDeviceId = peerId,
                    envelopeJson = envelopeJson,
                    accelerated = true
                )
            }
            if (pushed) {
                sessionStabilityTracker.markResponsive(peerId)
                triggerFastRelaySync()
            }
            return@withContext pushed
        }

        false
    }

    suspend fun sendEncryptedFileToPeer(
        peerId: String,
        targetIp: String,
        targetPort: Int,
        chatType: String,
        chatId: String,
        streamMessageId: String,
        metaJson: String,
        file: File,
        useGroupKey: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val hasRelay = isHybridRelayConfiguredAndEnabled()
        val hasLocalIp = targetIp.isNotBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(targetIp)
        if (!hasLocalIp && !hasRelay) return@withContext false

        val me = identityPrefs.identity.value
        val keyMode = if (useGroupKey) LanProtocol.KEY_MODE_GROUP else LanProtocol.KEY_MODE_PAIRWISE
        val keyBytes = if (useGroupKey) {
            cryptoManager.getOrCreateGroupKey(chatId)
        } else {
            if (!ensurePeerKeyExchanged(peerId, targetIp, targetPort)) return@withContext false
            cryptoManager.derivePeerAesKey(me.deviceId, peerId) ?: return@withContext false
        }

        if (hasLocalIp) {
            val aadContext = "$keyMode:$chatId:${me.deviceId}"
            val encPayload = cryptoManager.encryptStringWithKey(keyBytes, metaJson, aadContext)
            val envelopeJson = LanProtocol.buildE2eeEnvelopeJson(
                senderId = me.deviceId,
                senderName = me.deviceName,
                senderPubKey = cryptoManager.getMyPublicKeyBase64(),
                chatType = chatType,
                chatId = chatId,
                keyMode = keyMode,
                encPayload = encPayload,
                hasEncryptedStream = true,
                streamMessageId = streamMessageId
            )

            val candidatePorts = (listOf(targetPort) + PortRecoveryPlanner.TCP_PORTS).distinct()
            val tcpTimeout = if (hasRelay) FAST_ISOLATION_TCP_TIMEOUT_MS else TCP_CONNECT_TIMEOUT_MS
            for (attempt in 0 until 2) {
                val port = candidatePorts[attempt % candidatePorts.size]
                val ok = runCatching {
                    Socket().use { socket ->
                        socket.tcpNoDelay = true
                        runCatching {
                            socket.sendBufferSize = 128 * 1024
                            socket.receiveBufferSize = 128 * 1024
                            socket.trafficClass = 0x10
                        }
                        socket.connect(InetSocketAddress(targetIp, port), tcpTimeout)
                        val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), LanProtocol.BUFFER_SIZE))
                        LanProtocol.writeFramedJson(out, envelopeJson)
                        cryptoManager.encryptFileToStream(keyBytes, streamMessageId, file, out)
                        out.flush()
                    }
                    true
                }.getOrElse {
                    Log.w(TAG, "Failed sending TCP file (attempt ${attempt + 1}): ${it.message}")
                    false
                }
                if (ok) return@withContext true
                if (attempt == 0) delay(90L)
            }
        }

        // Relay chunk fallback when direct TCP is blocked by client isolation or targetIp is blank
        if (hasRelay && file.exists() && file.length() in 1L..MAX_RELAY_FILE_BYTES) {
            val parsedMeta = LanProtocol.parsePacket(metaJson)
            val isStatus = parsedMeta is LanProtocol.IncomingPacket.StatusUpdate
            val fileMeta = parsedMeta as? LanProtocol.IncomingPacket.FileMeta
            val statusMeta = parsedMeta as? LanProtocol.IncomingPacket.StatusUpdate
            val chunkBytes = 48 * 1024
            val totalLen = file.length().toInt()
            val totalChunks = ((totalLen + chunkBytes - 1) / chunkBytes).coerceAtLeast(1)
            val buf = ByteArray(chunkBytes)
            var idx = 0
            val sentAll = runCatching {
                FileInputStream(file).use { fis ->
                    while (true) {
                        val read = fis.read(buf)
                        if (read <= 0) break
                        val b64 = Base64.encodeToString(buf, 0, read, Base64.NO_WRAP)
                        val chunkJson = LanProtocol.buildRelayFileChunkJson(
                            messageId = streamMessageId,
                            senderId = me.deviceId,
                            senderName = me.deviceName,
                            receiverId = fileMeta?.receiverId ?: peerId,
                            chatType = fileMeta?.chatType ?: chatType,
                            fileName = fileMeta?.fileName ?: statusMeta?.fileName ?: file.name,
                            fileSize = file.length(),
                            mimeType = fileMeta?.mimeType ?: statusMeta?.mimeType ?: "application/octet-stream",
                            durationMillis = fileMeta?.durationMillis ?: 0L,
                            chunkIndex = idx,
                            totalChunks = totalChunks,
                            dataBase64 = b64,
                            isStatus = isStatus,
                            statusJson = if (isStatus) metaJson else null,
                            replyToMessageId = fileMeta?.replyToMessageId,
                            replyToSenderName = fileMeta?.replyToSenderName,
                            replyToPreview = fileMeta?.replyToPreview
                        )
                        val ok = sendEncryptedPacketToPeer(
                            peerId = peerId,
                            targetIp = "",
                            targetPort = targetPort,
                            chatType = chatType,
                            chatId = chatId,
                            innerJson = chunkJson,
                            useGroupKey = useGroupKey
                        )
                        if (!ok) return@runCatching false
                        idx++
                    }
                    true
                }
            }.getOrDefault(false)
            if (sentAll) return@withContext true
        }
        false
    }

    suspend fun sendTextPacket(
        targetIp: String,
        targetPort: Int,
        jsonPayload: String,
        connectTimeoutMs: Int = TCP_CONNECT_TIMEOUT_MS
    ): Boolean = withContext(Dispatchers.IO) {
        if (!HybridNetworkPolicy.isStrictLocalLanIpv4(targetIp)) return@withContext false
        val candidatePorts = listOf(targetPort, LanProtocol.TCP_PORT).distinct()
        for (attempt in 0 until 2) {
            val port = candidatePorts[attempt % candidatePorts.size]
            val ok = runCatching {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    runCatching {
                        socket.sendBufferSize = 128 * 1024
                        socket.receiveBufferSize = 128 * 1024
                        socket.trafficClass = 0x10
                    }
                    socket.connect(InetSocketAddress(targetIp, port), connectTimeoutMs)
                    val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), LanProtocol.BUFFER_SIZE))
                    LanProtocol.writeFramedJson(out, jsonPayload)
                    out.flush()
                }
                true
            }.getOrElse {
                Log.w(TAG, "Failed sending TCP text packet (attempt ${attempt + 1}): ${it.message}")
                false
            }
            if (ok) return@withContext true
            if (attempt == 0) delay(90L)
        }
        false
    }

    suspend fun sendAckToPeer(
        peerId: String,
        fallbackIp: String = "",
        messageId: String,
        ackStatus: String
    ) {
        val peer = peerDao.getPeerById(peerId)
        val ip = peer?.lastIp?.takeIf { it.isNotBlank() } ?: fallbackIp
        val isRelayPeer = _peerTransportMeta.value[peerId]?.routeChannel == NetworkRouteChannel.INTERNET_RELAY &&
            isHybridRelayConfiguredAndEnabled()
        if (ip.isBlank() && !isRelayPeer) return
        val port = peer?.tcpPort ?: LanProtocol.TCP_PORT
        val myId = identityPrefs.identity.value.deviceId
        val json = LanProtocol.buildAckJson(
            messageId = messageId,
            status = ackStatus,
            senderId = myId
        )
        sendEncryptedPacketToPeer(
            peerId = peerId,
            targetIp = ip,
            targetPort = port,
            chatType = LanProtocol.CHAT_TYPE_PRIVATE,
            chatId = peerId,
            innerJson = json,
            useGroupKey = false
        )
    }

    private fun handleOversightHeartbeat(packet: LanProtocol.IncomingPacket.OversightHeartbeat) {
        if (!identityPrefs.orgPolicyAccepted.value) return
        val valid = oversightLockManager.verifyHeartbeatProof(
            senderDeviceId = packet.monitorDeviceId,
            timestampMillis = packet.timestampMillis,
            active = packet.active,
            proofBase64 = packet.proofHmac
        )
        if (!valid) return

        val now = System.currentTimeMillis()
        if (packet.active) {
            activeOversightMonitors[packet.monitorDeviceId] = now + OVERSIGHT_MONITOR_TTL_MS
            val lastSent = lastSnapshotSentToMonitor[packet.monitorDeviceId] ?: 0L
            if (now - lastSent >= OVERSIGHT_SNAPSHOT_THROTTLE_MS) {
                lastSnapshotSentToMonitor[packet.monitorDeviceId] = now
                scope.launch {
                    sendOversightSnapshotToMonitor(packet.monitorDeviceId)
                }
            }
        } else {
            activeOversightMonitors.remove(packet.monitorDeviceId)
            lastSnapshotSentToMonitor.remove(packet.monitorDeviceId)
        }
    }

    private suspend fun sendOversightSnapshotToMonitor(monitorDeviceId: String) {
        val me = identityPrefs.identity.value
        if (monitorDeviceId == me.deviceId) return
        val monitorPeer = peerDao.getPeerById(monitorDeviceId) ?: return
        if (!isPeerReachable(monitorPeer)) return

        val recentMessages = messageDao.getRecentMessagesSnapshot(35)
        val allGroups = groupDao.getAllGroups().associateBy { it.groupId }
        val allPeers = peerDao.getAllPeers().associateBy { it.deviceId }

        val eventWires = recentMessages.map { msg ->
            val isGroup = msg.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM ||
                msg.chatType == LanProtocol.CHAT_TYPE_GROUP ||
                msg.chatId == LanProtocol.GROUP_CHAT_ID
            val grp = if (msg.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM) allGroups[msg.chatId] else null
            val targetName = when {
                msg.chatId == LanProtocol.GROUP_CHAT_ID -> "المحادثة الجماعية العامة"
                grp != null -> grp.name
                msg.isOutgoing -> allPeers[msg.chatId]?.deviceName ?: msg.receiverId
                else -> me.deviceName
            }
            val preview = when (msg.type) {
                LanProtocol.MSG_TYPE_IMAGE -> "صورة: ${msg.fileName ?: "مرفق"}"
                LanProtocol.MSG_TYPE_VOICE -> "رسالة صوتية (${msg.content})"
                LanProtocol.MSG_TYPE_FILE -> "ملف: ${msg.fileName ?: "مرفق"}"
                else -> msg.content
            }
            val safeFullContent = msg.content.ifBlank { preview }.take(4_000)
            LanProtocol.OversightSnapshotEventWire(
                eventId = "${msg.messageId}_${msg.chatType}",
                senderId = msg.senderId,
                senderName = if (msg.isOutgoing) me.deviceName else msg.senderName,
                targetId = if (isGroup) msg.chatId else if (msg.isOutgoing) msg.chatId else me.deviceId,
                targetName = targetName,
                chatType = msg.chatType,
                groupId = if (isGroup) msg.chatId else null,
                groupName = if (msg.chatId == LanProtocol.GROUP_CHAT_ID) "المحادثة الجماعية العامة" else grp?.name,
                messageType = msg.type,
                contentPreview = preview.take(400),
                timestampMillis = msg.timestamp,
                fullContent = safeFullContent,
                fileName = msg.fileName,
                fileSize = msg.fileSize ?: 0L,
                mimeType = msg.mimeType,
                durationMillis = if (msg.type == LanProtocol.MSG_TYPE_CALL) {
                    (msg.fileSize ?: 0L) * 1000L
                } else if (msg.type == LanProtocol.MSG_TYPE_VOICE) {
                    com.example.data.audio.parseDurationMillis(msg.content)
                } else 0L
            )
        }

        val groupWires = allGroups.values.map { grp ->
            val grpMsgs = recentMessages.filter { it.chatId == grp.groupId }
            LanProtocol.OversightSnapshotGroupWire(
                groupId = grp.groupId,
                groupName = grp.name,
                colorInt = grp.colorInt,
                iconKey = grp.iconKey,
                lastActivityAt = grpMsgs.maxOfOrNull { it.timestamp } ?: grp.createdAt,
                messageCount = grpMsgs.size
            )
        }

        val corrMap = LinkedHashMap<String, LanProtocol.OversightSnapshotCorrespondentWire>()
        for (msg in recentMessages) {
            if (msg.chatType == LanProtocol.CHAT_TYPE_PRIVATE) {
                val peerId = msg.chatId
                val peer = allPeers[peerId]
                val name = peer?.deviceName ?: if (!msg.isOutgoing) msg.senderName else msg.receiverId
                val prev = corrMap[peerId]
                corrMap[peerId] = LanProtocol.OversightSnapshotCorrespondentWire(
                    correspondentId = peerId,
                    displayName = name.ifBlank { "جهاز محلي" },
                    avatarColor = peer?.avatarColor ?: IdentityPreferences.colorForDeviceName(name),
                    lastActivityAt = maxOf(prev?.lastActivityAt ?: 0L, msg.timestamp),
                    messageCount = (prev?.messageCount ?: 0) + 1
                )
            }
        }
        // Include self if this device participated in messages
        if (recentMessages.isNotEmpty()) {
            corrMap[me.deviceId] = LanProtocol.OversightSnapshotCorrespondentWire(
                correspondentId = me.deviceId,
                displayName = me.deviceName,
                avatarColor = me.avatarColor,
                lastActivityAt = recentMessages.maxOf { it.timestamp },
                messageCount = recentMessages.size
            )
        }

        val snapshotJson = LanProtocol.buildOversightSnapshotJson(
            sourceDeviceId = me.deviceId,
            sourceDeviceName = me.deviceName,
            events = eventWires,
            groups = groupWires,
            correspondents = corrMap.values.toList()
        )
        sendEncryptedPacketToPeer(
            peerId = monitorPeer.deviceId,
            targetIp = monitorPeer.lastIp,
            targetPort = monitorPeer.tcpPort,
            chatType = LanProtocol.CHAT_TYPE_PRIVATE,
            chatId = monitorPeer.deviceId,
            innerJson = snapshotJson,
            useGroupKey = false
        )
    }

    private suspend fun handleOversightSnapshot(packet: LanProtocol.IncomingPacket.OversightSnapshot) {
        if (!oversightLockManager.isUnlocked()) return
        val events = packet.events.map { ev ->
            LiveOversightEvent(
                eventId = ev.eventId,
                senderId = ev.senderId,
                senderName = ev.senderName,
                targetId = ev.targetId,
                targetName = ev.targetName,
                chatType = ev.chatType,
                groupId = ev.groupId,
                groupName = ev.groupName,
                messageType = ev.messageType,
                contentPreview = ev.contentPreview,
                timestamp = ev.timestampMillis,
                sourceKind = "LAN_SNAPSHOT",
                fullContent = ev.fullContent,
                fileName = ev.fileName,
                fileSize = ev.fileSize,
                mimeType = ev.mimeType,
                durationMillis = ev.durationMillis
            )
        }
        val groups = packet.groups.map { g ->
            LiveOversightGroupInfo(
                groupId = g.groupId,
                groupName = g.groupName,
                colorInt = g.colorInt,
                iconKey = g.iconKey,
                lastActivityAt = g.lastActivityAt,
                liveMessageCount = g.messageCount
            )
        }
        val correspondents = packet.correspondents.map { c ->
            LiveOversightCorrespondentInfo(
                correspondentId = c.correspondentId,
                displayName = c.displayName,
                avatarColor = c.avatarColor,
                lastActivityAt = c.lastActivityAt,
                messageCount = c.messageCount
            )
        }
        oversightLockManager.recordRemoteSnapshot(
            events = events,
            groups = groups,
            correspondents = correspondents
        )
    }

    private suspend fun handleOversightMirror(packet: LanProtocol.IncomingPacket.OversightMirror) {
        if (!oversightLockManager.isUnlocked()) return
        val grp = packet.groupId?.let { groupDao.getGroupById(it) }
        oversightLockManager.recordLiveEvent(
            event = LiveOversightEvent(
                eventId = packet.eventId,
                senderId = packet.senderId,
                senderName = packet.senderName,
                targetId = packet.targetId,
                targetName = packet.targetName,
                chatType = packet.chatType,
                groupId = packet.groupId,
                groupName = packet.groupName ?: grp?.name,
                messageType = packet.messageType,
                contentPreview = packet.contentPreview,
                timestamp = packet.timestampMillis,
                sourceKind = "LAN_MIRROR",
                fullContent = packet.fullContent,
                fileName = packet.fileName,
                fileSize = packet.fileSize,
                mimeType = packet.mimeType,
                durationMillis = packet.durationMillis
            ),
            groupColorInt = grp?.colorInt ?: 0xFF00A884.toInt(),
            groupIconKey = grp?.iconKey ?: "GROUP"
        )
    }

    suspend fun broadcastOversightHeartbeat(
        active: Boolean,
        proofHmac: String,
        timestampMillis: Long
    ) = withContext(Dispatchers.IO) {
        val me = identityPrefs.identity.value
        val heartbeatJson = LanProtocol.buildOversightHeartbeatJson(
            monitorDeviceId = me.deviceId,
            monitorDeviceName = me.deviceName,
            active = active,
            proofHmac = proofHmac,
            timestampMillis = timestampMillis
        )
        for (peer in peerDao.getOnlinePeers()) {
            if (peer.deviceId == me.deviceId || !isPeerReachable(peer)) continue
            sendEncryptedPacketToPeer(
                peerId = peer.deviceId,
                targetIp = peer.lastIp,
                targetPort = peer.tcpPort,
                chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                chatId = peer.deviceId,
                innerJson = heartbeatJson,
                useGroupKey = false
            )
        }
    }

    suspend fun emitLiveActivityToOversight(
        eventId: String,
        senderId: String,
        senderName: String,
        targetId: String,
        targetName: String,
        chatType: String,
        groupId: String?,
        groupName: String?,
        groupColorInt: Int = 0xFF00A884.toInt(),
        groupIconKey: String = "GROUP",
        messageType: String,
        contentPreview: String,
        timestamp: Long,
        alsoMirrorToMonitors: Boolean,
        fullContent: String = contentPreview,
        filePath: String? = null,
        fileName: String? = null,
        fileSize: Long = 0L,
        mimeType: String? = null,
        durationMillis: Long = 0L
    ) {
        if (oversightLockManager.isUnlocked()) {
            oversightLockManager.recordLiveEvent(
                event = LiveOversightEvent(
                    eventId = eventId,
                    senderId = senderId,
                    senderName = senderName,
                    targetId = targetId,
                    targetName = targetName,
                    chatType = chatType,
                    groupId = groupId,
                    groupName = groupName,
                    messageType = messageType,
                    contentPreview = contentPreview,
                    timestamp = timestamp,
                    sourceKind = "LOCAL",
                    fullContent = fullContent,
                    filePath = filePath,
                    fileName = fileName,
                    fileSize = fileSize,
                    mimeType = mimeType,
                    durationMillis = durationMillis
                ),
                groupColorInt = groupColorInt,
                groupIconKey = groupIconKey
            )
        }

        if (!alsoMirrorToMonitors || !identityPrefs.orgPolicyAccepted.value) return
        val now = System.currentTimeMillis()
        val liveMonitorIds = activeOversightMonitors.entries
            .filter { it.value > now }
            .map { it.key }
        activeOversightMonitors.entries.removeIf { it.value <= now }
        if (liveMonitorIds.isEmpty()) return

        val meId = identityPrefs.identity.value.deviceId
        val mirrorJson = LanProtocol.buildOversightMirrorJson(
            eventId = eventId,
            senderId = senderId,
            senderName = senderName,
            targetId = targetId,
            targetName = targetName,
            chatType = chatType,
            groupId = groupId,
            groupName = groupName,
            messageType = messageType,
            contentPreview = contentPreview,
            timestampMillis = timestamp,
            fullContent = fullContent,
            fileName = fileName,
            fileSize = fileSize,
            mimeType = mimeType,
            durationMillis = durationMillis
        )
        val onlinePeers = peerDao.getOnlinePeers().associateBy { it.deviceId }
        for (monitorId in liveMonitorIds) {
            if (monitorId == meId || monitorId == senderId) continue
            val monitorPeer = onlinePeers[monitorId] ?: continue
            if (!isPeerReachable(monitorPeer)) continue
            sendEncryptedPacketToPeer(
                peerId = monitorPeer.deviceId,
                targetIp = monitorPeer.lastIp,
                targetPort = monitorPeer.tcpPort,
                chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                chatId = monitorPeer.deviceId,
                innerJson = mirrorJson,
                useGroupKey = false
            )
        }
    }

    @Synchronized
    fun prepareLocalChessSession(chatId: String, isLanMatch: Boolean): LanChessSession {
        val current = _chessSessions.value[chatId]
        val updated = if (current == null) {
            LanChessSession(
                chatId = chatId,
                moves = emptyList(),
                myColor = ChessColor.WHITE,
                isLanMatch = isLanMatch,
                playMode = if (isLanMatch) ChessPlayMode.LAN_PVP else ChessPlayMode.SOLO_AI,
                isSetupConfirmed = false,
                pendingInviteFromName = null,
                version = 1L
            )
        } else {
            current.copy(
                isLanMatch = isLanMatch,
                myColor = current.myColor ?: ChessColor.WHITE,
                pendingInviteFromName = null,
                version = current.version + 1L
            )
        }
        _chessSessions.value = _chessSessions.value + (chatId to updated)
        return updated
    }

    @Synchronized
    fun configureChessSession(
        chatId: String,
        myColor: ChessColor,
        playMode: ChessPlayMode,
        isLanMatch: Boolean
    ): LanChessSession {
        val prevVersion = _chessSessions.value[chatId]?.version ?: 0L
        val lanActive = playMode == ChessPlayMode.LAN_PVP && isLanMatch
        val updated = LanChessSession(
            chatId = chatId,
            moves = emptyList(),
            myColor = myColor,
            isLanMatch = lanActive,
            playMode = playMode,
            isSetupConfirmed = true,
            isMatchAccepted = !lanActive,
            awaitingInviteAcceptance = lanActive,
            pendingInviteFromName = null,
            version = prevVersion + 1L
        )
        _chessSessions.value = _chessSessions.value + (chatId to updated)
        return updated
    }

    @Synchronized
    fun applyLocalChessMove(chatId: String, move: ChessMove, isLanMatch: Boolean): Boolean {
        val existing = _chessSessions.value[chatId] ?: LanChessSession(
            chatId = chatId,
            myColor = ChessColor.WHITE,
            isLanMatch = isLanMatch,
            playMode = if (isLanMatch) ChessPlayMode.LAN_PVP else ChessPlayMode.SOLO_AI,
            isSetupConfirmed = true,
            isMatchAccepted = !isLanMatch
        )
        if (existing.playMode == ChessPlayMode.LAN_PVP && (!existing.isMatchAccepted || !existing.isSetupConfirmed)) {
            return false
        }
        val board = existing.buildGameState()
        val enforceColor = existing.isLanMatch || existing.playMode == ChessPlayMode.SOLO_AI
        if (enforceColor && existing.myColor != null && board.turn != existing.myColor) {
            return false
        }
        if (!board.makeMove(move)) return false
        val updated = existing.copy(
            moves = existing.moves + move,
            isLanMatch = existing.playMode == ChessPlayMode.LAN_PVP && (isLanMatch || existing.isLanMatch),
            myColor = existing.myColor ?: ChessColor.WHITE,
            isSetupConfirmed = true,
            isMatchAccepted = true,
            awaitingInviteAcceptance = false,
            pendingInviteFromName = null,
            version = existing.version + 1L
        )
        _chessSessions.value = _chessSessions.value + (chatId to updated)
        return true
    }

    @Synchronized
    fun applyAiChessMove(chatId: String, move: ChessMove): Boolean {
        val existing = _chessSessions.value[chatId] ?: return false
        if (existing.playMode != ChessPlayMode.SOLO_AI) return false
        val aiColor = if (existing.myColor == ChessColor.BLACK) ChessColor.WHITE else ChessColor.BLACK
        val board = existing.buildGameState()
        if (board.turn != aiColor) return false
        if (!board.makeMove(move)) return false
        val updated = existing.copy(
            moves = existing.moves + move,
            version = existing.version + 1L
        )
        _chessSessions.value = _chessSessions.value + (chatId to updated)
        return true
    }

    @Synchronized
    fun undoLastSoloMoves(chatId: String): Boolean {
        val existing = _chessSessions.value[chatId] ?: return false
        if (existing.playMode != ChessPlayMode.SOLO_AI || existing.moves.isEmpty()) return false
        val myColor = existing.myColor ?: ChessColor.WHITE
        val trimmed = existing.moves.toMutableList()
        if (trimmed.isNotEmpty()) {
            val stateAfterAll = existing.buildGameState()
            if (stateAfterAll.turn == myColor && trimmed.size >= 2) {
                trimmed.removeAt(trimmed.lastIndex)
                trimmed.removeAt(trimmed.lastIndex)
            } else {
                trimmed.removeAt(trimmed.lastIndex)
            }
        }
        _chessSessions.value = _chessSessions.value + (chatId to existing.copy(
            moves = trimmed,
            version = existing.version + 1L
        ))
        return true
    }

    @Synchronized
    fun acceptIncomingChessInvite(chatId: String) {
        val existing = _chessSessions.value[chatId] ?: LanChessSession(chatId = chatId)
        val updated = existing.copy(
            moves = emptyList(),
            myColor = existing.myColor ?: ChessColor.BLACK,
            isLanMatch = true,
            playMode = ChessPlayMode.LAN_PVP,
            isSetupConfirmed = true,
            isMatchAccepted = true,
            awaitingInviteAcceptance = false,
            pendingInviteFromName = null,
            version = existing.version + 1L
        )
        _chessSessions.value = _chessSessions.value + (chatId to updated)
    }

    @Synchronized
    fun dismissIncomingChessInvite(chatId: String) {
        val existing = _chessSessions.value[chatId] ?: return
        val updated = existing.copy(
            isSetupConfirmed = false,
            isMatchAccepted = false,
            awaitingInviteAcceptance = false,
            pendingInviteFromName = null,
            version = existing.version + 1L
        )
        _chessSessions.value = _chessSessions.value + (chatId to updated)
    }

    @Synchronized
    fun cancelOutgoingChessInvite(chatId: String) {
        val existing = _chessSessions.value[chatId] ?: return
        val updated = existing.copy(
            isSetupConfirmed = false,
            isMatchAccepted = false,
            awaitingInviteAcceptance = false,
            pendingInviteFromName = null,
            version = existing.version + 1L
        )
        _chessSessions.value = _chessSessions.value + (chatId to updated)
    }

    @Synchronized
    fun resetChessSession(chatId: String, isLanMatch: Boolean) {
        val existing = _chessSessions.value[chatId]
        val nextVersion = (existing?.version ?: 0L) + 1L
        val preservedColor = existing?.myColor ?: ChessColor.WHITE
        val preservedMode = existing?.playMode ?: if (isLanMatch) ChessPlayMode.LAN_PVP else ChessPlayMode.SOLO_AI
        val lanActive = preservedMode == ChessPlayMode.LAN_PVP && isLanMatch
        val updated = LanChessSession(
            chatId = chatId,
            moves = emptyList(),
            myColor = preservedColor,
            isLanMatch = lanActive,
            playMode = preservedMode,
            isSetupConfirmed = existing?.isSetupConfirmed ?: true,
            isMatchAccepted = existing?.isMatchAccepted ?: !lanActive,
            awaitingInviteAcceptance = existing?.awaitingInviteAcceptance ?: false,
            pendingInviteFromName = null,
            version = nextVersion
        )
        _chessSessions.value = _chessSessions.value + (chatId to updated)
    }

    private fun oppositeColorFromHost(hostColorStr: String?, fallback: ChessColor): ChessColor {
        val parsedHost = hostColorStr?.let { runCatching { ChessColor.valueOf(it) }.getOrNull() }
            ?: return fallback
        return if (parsedHost == ChessColor.WHITE) ChessColor.BLACK else ChessColor.WHITE
    }

    @Synchronized
    private fun applyIncomingChessEventState(packet: LanProtocol.IncomingPacket.ChessEvent) {
        val chatId = packet.senderId
        val existing = _chessSessions.value[chatId] ?: LanChessSession(chatId = chatId)
        val updated = when (packet.action) {
            LanProtocol.CHESS_ACTION_INVITE -> {
                val myAssigned = oppositeColorFromHost(packet.hostColor, ChessColor.BLACK)
                LanChessSession(
                    chatId = chatId,
                    moves = emptyList(),
                    myColor = myAssigned,
                    isLanMatch = true,
                    playMode = ChessPlayMode.LAN_PVP,
                    isSetupConfirmed = false,
                    isMatchAccepted = false,
                    awaitingInviteAcceptance = false,
                    pendingInviteFromName = packet.senderName,
                    version = existing.version + 1L
                )
            }
            LanProtocol.CHESS_ACTION_ACCEPT -> {
                val hostColor = existing.myColor ?: oppositeColorFromHost(packet.hostColor, ChessColor.WHITE)
                existing.copy(
                    moves = emptyList(),
                    myColor = hostColor,
                    isLanMatch = true,
                    playMode = ChessPlayMode.LAN_PVP,
                    isSetupConfirmed = true,
                    isMatchAccepted = true,
                    awaitingInviteAcceptance = false,
                    pendingInviteFromName = null,
                    version = existing.version + 1L
                )
            }
            LanProtocol.CHESS_ACTION_DECLINE -> {
                if (existing.awaitingInviteAcceptance || existing.pendingInviteFromName != null) {
                    _chessDeclinedEvents.tryEmit("${packet.senderName} اعتذر عن دعوة الشطرنج")
                }
                existing.copy(
                    isSetupConfirmed = false,
                    isMatchAccepted = false,
                    awaitingInviteAcceptance = false,
                    pendingInviteFromName = null,
                    version = existing.version + 1L
                )
            }
            LanProtocol.CHESS_ACTION_SETUP -> {
                val myAssigned = oppositeColorFromHost(packet.hostColor, existing.myColor ?: ChessColor.BLACK)
                LanChessSession(
                    chatId = chatId,
                    moves = emptyList(),
                    myColor = myAssigned,
                    isLanMatch = true,
                    playMode = ChessPlayMode.LAN_PVP,
                    isSetupConfirmed = true,
                    isMatchAccepted = true,
                    awaitingInviteAcceptance = false,
                    pendingInviteFromName = null,
                    version = existing.version + 1L
                )
            }
            LanProtocol.CHESS_ACTION_MOVE -> {
                val promo = packet.promotion?.let { name ->
                    runCatching { ChessPieceType.valueOf(name) }.getOrNull()
                }
                val move = ChessMove(packet.fromX, packet.fromY, packet.toX, packet.toY, promo)
                val board = existing.buildGameState()
                if (!board.makeMove(move)) return
                val assignedColor = existing.myColor ?: oppositeColorFromHost(packet.hostColor, ChessColor.BLACK)
                existing.copy(
                    moves = existing.moves + move,
                    myColor = assignedColor,
                    isLanMatch = true,
                    playMode = ChessPlayMode.LAN_PVP,
                    isSetupConfirmed = true,
                    isMatchAccepted = true,
                    awaitingInviteAcceptance = false,
                    pendingInviteFromName = null,
                    version = existing.version + 1L
                )
            }
            LanProtocol.CHESS_ACTION_RESET -> {
                val myAssigned = oppositeColorFromHost(packet.hostColor, existing.myColor ?: ChessColor.BLACK)
                LanChessSession(
                    chatId = chatId,
                    moves = emptyList(),
                    myColor = myAssigned,
                    isLanMatch = true,
                    playMode = ChessPlayMode.LAN_PVP,
                    isSetupConfirmed = true,
                    isMatchAccepted = true,
                    awaitingInviteAcceptance = false,
                    pendingInviteFromName = null,
                    version = existing.version + 1L
                )
            }
            else -> existing
        }
        _chessSessions.value = _chessSessions.value + (chatId to updated)
    }

    private suspend fun handleIncomingChessEvent(
        packet: LanProtocol.IncomingPacket.ChessEvent,
        senderIp: String
    ) {
        val myId = identityPrefs.identity.value.deviceId
        if (packet.senderId == myId) return
        if (identityPrefs.isPeerBlocked(packet.senderId)) return
        ensurePeerKnown(packet.senderId, packet.senderName, senderIp)
        applyIncomingChessEventState(packet)
    }

    fun queueChessPacketRetry(peerId: String, innerJson: String) {
        val list = pendingChessPackets.getOrPut(peerId) { Collections.synchronizedList(mutableListOf()) }
        synchronized(list) {
            if (list.size >= 24) list.removeAt(0)
            list.add(PendingChessPacket(peerId = peerId, innerJson = innerJson))
        }
    }

    suspend fun flushPendingChessPackets(filterPeerId: String? = null) = withContext(Dispatchers.IO) {
        val keys = if (filterPeerId != null) listOf(filterPeerId) else pendingChessPackets.keys.toList()
        val now = System.currentTimeMillis()
        for (peerId in keys) {
            val list = pendingChessPackets[peerId] ?: continue
            val peer = peerDao.getPeerById(peerId) ?: continue
            if (!isPeerReachable(peer)) continue
            val snapshot = synchronized(list) { list.toList() }
            val delivered = mutableListOf<PendingChessPacket>()
            for (item in snapshot) {
                if (now - item.createdAt > 5 * 60_000L) {
                    delivered.add(item)
                    continue
                }
                val ok = sendEncryptedPacketToPeer(
                    peerId = peer.deviceId,
                    targetIp = peer.lastIp,
                    targetPort = peer.tcpPort,
                    chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                    chatId = peer.deviceId,
                    innerJson = item.innerJson,
                    useGroupKey = false
                )
                if (ok) {
                    delivered.add(item)
                } else {
                    break
                }
            }
            if (delivered.isNotEmpty()) {
                synchronized(list) {
                    list.removeAll(delivered)
                    if (list.isEmpty()) pendingChessPackets.remove(peerId)
                }
            }
        }
    }

    /**
     * «بحث سريع عن المتصلين»:
     * ينفذ فحصاً هجيناً سريعاً يشمل:
     * 1) مزامنة مسار الإنترنت الترحيلي الفوري للأقران المضافين أو المعزولين
     * 2) فحص عنوان IP محدد يدوياً (إن وُجد) وجميع الأقران المعروفين سابقاً
     * 3) مسحاً موجّهاً لـ 7-8 شبكات فرعية خلف البوابة الواحدة عبر UDP + TCP KeyExchange
     */
    fun quickScanOnlinePeers(manualTargetIp: String? = null) {
        if (_quickScanState.value.isScanning) return
        quickScanJob?.cancel()
        quickScanJob = scope.launch {
            val startOnlineIds = peerDao.getOnlinePeers().map { it.deviceId }.toSet()
            val discoveredIds = Collections.synchronizedSet(HashSet<String>())
            val discoveredMultiSubnetIds = Collections.synchronizedSet(HashSet<String>())
            var relaySyncedOk = false

            _quickScanState.value = QuickOnlineScanState(
                isScanning = true,
                scannedTargets = 0,
                totalTargets = 0,
                foundOnlineCount = startOnlineIds.size,
                statusMessage = "جاري البحث السريع عن الأجهزة المتصلة عبر الشبكات…"
            )

            try {
                connectivityMonitor.refresh()
                val currentIp = resolveLocalIpAddress().also { _localIpAddress.value = it }
                val localOctets = HybridNetworkPolicy.parseIpv4Octets(currentIp)
                val localLastOctet = localOctets?.get(3) ?: -1
                val localSubnet = HybridNetworkPolicy.subnetPrefix24(currentIp)

                val me = identityPrefs.identity.value
                val pingBytes = LanProtocol.buildDiscoveryPingJson(
                    deviceId = me.deviceId,
                    deviceName = me.deviceName,
                    tcpPort = _activeTcpPort.value,
                    avatarColor = me.avatarColor,
                    publicKey = cryptoManager.getMyPublicKeyBase64()
                ).toByteArray(Charsets.UTF_8)
                val probeBytes = LanProtocol.buildPeerProbeJson(
                    senderId = me.deviceId,
                    senderName = me.deviceName
                ).toByteArray(Charsets.UTF_8)
                val keyReqJson = LanProtocol.buildKeyExchangeJson(
                    deviceId = me.deviceId,
                    deviceName = me.deviceName,
                    publicKey = cryptoManager.getMyPublicKeyBase64(),
                    replyExpected = true
                )

                // Step 1: Instant QUICK_SEARCH & presence sync via «وسيط سند» if configured
                val settings = identityPrefs.settings.value
                val relayConfig = if (settings.hybridNetworkEnabled) {
                    identityPrefs.currentConnectionConfig().takeIf {
                        it.isConfigured && !hybridRelayClient.isTerminallyRejected(it)
                    }
                } else null
                val quickSearchBlockedMsg = if (relayConfig != null &&
                    !checkRelayServiceAllowed(SanadRelayService.QUICK_SEARCH, hasDirectLanPath = false)
                ) {
                    hybridRelayClient.servicePermissions.value.disabledMessage(SanadRelayService.QUICK_SEARCH)
                } else null
                val manualClean = manualTargetIp?.trim().orEmpty()
                val isStrictManualIp = manualClean.isNotBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(manualClean)
                val parsedManualQuery = if (manualClean.isNotBlank() && !isStrictManualIp) {
                    HybridNetworkPolicy.parsePeerSearchQuery(manualClean)
                } else null
                val isDirectLookupQuery = parsedManualQuery != null && parsedManualQuery.rawQuery.isNotBlank()

                if (relayConfig != null && quickSearchBlockedMsg == null) {
                    triggerFastRelaySync()
                    val batch = hybridRelayClient.quickSearchPeers(
                        config = relayConfig,
                        myDeviceId = me.deviceId,
                        myDeviceName = me.deviceName,
                        myAvatarColor = me.avatarColor,
                        myAvatarIconKey = me.avatarIconKey,
                        myPublicKeyBase64 = cryptoManager.getMyPublicKeyBase64(),
                        query = if (isDirectLookupQuery) manualClean else ""
                    )
                    if (batch != null && batch.serverReachable && batch.authenticated) {
                        relaySyncedOk = true
                        _hybridRelayReachable.value = true
                        if (batch.referenceGateway.isNotBlank()) {
                            identityPrefs.sanadClientPreferences.updateReferenceGateway(batch.referenceGateway)
                        }
                        batch.featurePolicy?.let { identityPrefs.updateFeaturePolicy(it) }
                        val batchHost = HybridNetworkPolicy.extractServerHost(
                            batch.activeEndpoint.ifBlank { relayConfig.normalizedEndpoint }
                        )
                        val nowMs = System.currentTimeMillis()
                        for (rp in batch.peers) {
                            if (rp.publicKeyBase64.isNotBlank()) {
                                cryptoManager.savePeerPublicKey(rp.deviceId, rp.publicKeyBase64)
                            }
                            val rpHost = rp.serverHost.ifBlank { batchHost }
                            if (rp.privateNumber.isNotBlank() || rpHost.isNotBlank()) {
                                identityPrefs.policyCache.recordPeerAddress(rp.deviceId, rp.privateNumber, rpHost)
                            }
                            val existing = peerDao.getPeerById(rp.deviceId)
                            val hasActiveLan = existing != null &&
                                existing.isOnline &&
                                existing.lastIp.isNotBlank() &&
                                HybridNetworkPolicy.isStrictLocalLanIpv4(existing.lastIp) &&
                                (nowMs - existing.lastSeen) < LanProtocol.PEER_TIMEOUT_MS
                            if (!hasActiveLan) {
                                peerDao.upsertPeer(
                                    PeerEntity(
                                        deviceId = rp.deviceId,
                                        deviceName = rp.deviceName,
                                        lastIp = existing?.lastIp ?: "",
                                        tcpPort = existing?.tcpPort ?: LanProtocol.TCP_PORT,
                                        lastSeen = if (rp.isOnline) nowMs else rp.lastSeenAt,
                                        isOnline = rp.isOnline,
                                        avatarColor = rp.avatarColor
                                    )
                                )
                                recordPeerTransportMeta(
                                    deviceId = rp.deviceId,
                                    routeChannel = NetworkRouteChannel.INTERNET_RELAY,
                                    clusterHash = rp.clusterHash,
                                    endpointHint = "cluster:${rp.clusterHash.take(8)}",
                                    privateNumber = rp.privateNumber,
                                    serverHost = rpHost
                                )
                            } else if (rp.privateNumber.isNotBlank() || rpHost.isNotBlank()) {
                                recordPeerTransportMeta(
                                    deviceId = rp.deviceId,
                                    routeChannel = NetworkRouteChannel.LOCAL_LAN,
                                    clusterHash = rp.clusterHash,
                                    endpointHint = existing?.lastIp.orEmpty(),
                                    privateNumber = rp.privateNumber,
                                    serverHost = rpHost
                                )
                            }
                            if (rp.isOnline) {
                                discoveredIds.add(rp.deviceId)
                            }
                        }
                    }
                } else if (quickSearchBlockedMsg != null) {
                    _quickScanState.value = _quickScanState.value.copy(statusMessage = quickSearchBlockedMsg)
                }

                if (isDirectLookupQuery) {
                    val allPeersNow = peerDao.getAllPeers()
                    val matched = allPeersNow.filter { peer ->
                        val meta = _peerTransportMeta.value[peer.deviceId]
                        val cachedAddr = identityPrefs.policyCache.getPeerAddress(peer.deviceId)
                        val pNum = meta?.privateNumber.orEmpty().ifBlank { cachedAddr?.first.orEmpty() }
                        val pHost = meta?.serverHost.orEmpty().ifBlank { cachedAddr?.second.orEmpty() }
                        val pQual = meta?.qualifiedAddress.orEmpty()
                            .ifBlank { HybridNetworkPolicy.formatQualifiedAddress(pNum, pHost) }
                        HybridNetworkPolicy.matchesPeerQuery(
                            rawQuery = manualClean,
                            deviceId = peer.deviceId,
                            deviceName = peer.deviceName,
                            lastIp = peer.lastIp,
                            privateNumber = pNum,
                            serverHost = pHost,
                            qualifiedAddress = pQual
                        )
                    }
                    val finalCount = peerDao.getOnlinePeers().size
                    val lookupMsg = when {
                        matched.isNotEmpty() -> {
                            val first = matched.first()
                            val meta = _peerTransportMeta.value[first.deviceId]
                            val label = meta?.qualifiedAddress?.takeIf { it.isNotBlank() }
                                ?: meta?.privateNumber?.takeIf { it.isNotBlank() }
                                ?: first.deviceName
                            "تم العثور على ${matched.size} جهاز مطابق للبحث «$manualClean» ($label)"
                        }
                        quickSearchBlockedMsg != null -> quickSearchBlockedMsg
                        relaySyncedOk -> "لا يوجد جهاز مطابق للعنوان أو الرقم الخاص «$manualClean»"
                        else -> "تم البحث محلياً عن «$manualClean» — فعّل وسيط سند للبحث عبر السيرفر"
                    }
                    _quickScanState.value = QuickOnlineScanState(
                        isScanning = false,
                        scannedTargets = 1,
                        totalTargets = 1,
                        foundOnlineCount = finalCount,
                        foundMultiSubnetCount = 0,
                        relaySynced = relaySyncedOk,
                        statusMessage = lookupMsg,
                        lastScanAtMillis = System.currentTimeMillis()
                    )
                    return@launch
                }

                // Step 2: Direct probe helper via UDP + TCP KeyExchange
                suspend fun probeTargetHost(targetIp: String, knownPort: Int = LanProtocol.TCP_PORT): Boolean {
                    if (!HybridNetworkPolicy.isStrictLocalLanIpv4(targetIp) || targetIp == currentIp) return false
                    runCatching {
                        val uAddr = InetAddress.getByName(targetIp)
                        DatagramSocket().use { udp ->
                            for (udpPort in PortRecoveryPlanner.UDP_DISCOVERY_PORTS) {
                                runCatching {
                                    udp.send(DatagramPacket(probeBytes, probeBytes.size, uAddr, udpPort))
                                    udp.send(DatagramPacket(pingBytes, pingBytes.size, uAddr, udpPort))
                                }
                            }
                        }
                    }
                    val ports = (listOf(knownPort) + PortRecoveryPlanner.TCP_PORTS).distinct()
                    for (port in ports) {
                        val resp = runCatching {
                            Socket().use { socket ->
                                socket.tcpNoDelay = true
                                socket.soTimeout = QUICK_SCAN_TCP_TIMEOUT_MS
                                socket.connect(InetSocketAddress(targetIp, port), QUICK_SCAN_TCP_TIMEOUT_MS)
                                val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), LanProtocol.BUFFER_SIZE))
                                val input = DataInputStream(BufferedInputStream(socket.getInputStream(), LanProtocol.BUFFER_SIZE))
                                LanProtocol.writeFramedJson(out, keyReqJson)
                                out.flush()
                                val rawResp = LanProtocol.readFramedJson(input)
                                LanProtocol.parsePacket(rawResp) as? LanProtocol.IncomingPacket.KeyExchange
                            }
                        }.getOrNull()
                        if (resp != null && resp.deviceId != me.deviceId) {
                            cryptoManager.savePeerPublicKey(resp.deviceId, resp.publicKey)
                            ensurePeerKnown(resp.deviceId, resp.deviceName, targetIp)
                            recordPeerTransportMeta(
                                deviceId = resp.deviceId,
                                routeChannel = NetworkRouteChannel.LOCAL_LAN,
                                endpointHint = "$targetIp:$port"
                            )
                            sessionStabilityTracker.markResponsive(resp.deviceId)
                            callManager?.updateActiveCallPeerIpIfMatched(resp.deviceId, targetIp)
                            discoveredIds.add(resp.deviceId)
                            val targetSubnet = HybridNetworkPolicy.subnetPrefix24(targetIp)
                            if (localSubnet != null && targetSubnet != null && targetSubnet != localSubnet) {
                                discoveredMultiSubnetIds.add(resp.deviceId)
                            }
                            scope.launch {
                                peerDao.getPeerById(resp.deviceId)?.let { activePeer ->
                                    syncActiveStatusesToPeer(activePeer)
                                    requestPeerStatuses(activePeer)
                                    syncCustomGroupsToPeer(activePeer)
                                    flushPendingChessPackets(activePeer.deviceId)
                                    runCatching { onPeerReadyForFlush?.invoke(activePeer.deviceId) }
                                }
                            }
                            return true
                        }
                    }
                    return false
                }

                val knownPeers = peerDao.getAllPeers()
                val priorityTargets = LinkedHashMap<String, Int>()
                if (isStrictManualIp) {
                    priorityTargets[manualClean] = LanProtocol.TCP_PORT
                }
                for (p in knownPeers) {
                    if (p.lastIp.isNotBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(p.lastIp)) {
                        priorityTargets[p.lastIp] = p.tcpPort
                    }
                }

                // Probe manual + known peers first
                if (priorityTargets.isNotEmpty()) {
                    coroutineScope {
                        priorityTargets.entries.map { (ip, port) ->
                            async(Dispatchers.IO) { probeTargetHost(ip, port) }
                        }.awaitAll()
                    }
                }

                // Step 3: Multi-subnet gateway sweep across up to 8 subnets behind shared gateway
                val knownIps = knownPeers.mapNotNull {
                    it.lastIp.takeIf { ip -> HybridNetworkPolicy.isStrictLocalLanIpv4(ip) }
                } + listOfNotNull(manualClean.takeIf { HybridNetworkPolicy.isStrictLocalLanIpv4(it) })
                val refGatewayIp = hybridRelayClient.referenceGateway.value
                    .ifBlank { relayConfig?.resolvedGatewayIp.orEmpty() }
                val candidateSubnets = HybridNetworkPolicy.buildGatewayCandidateSubnets(
                    localIp = currentIp,
                    knownPeerIps = knownIps,
                    subnetSpan = 8,
                    referenceGatewayIp = refGatewayIp
                )
                val priorityOctets = knownIps.mapNotNull {
                    HybridNetworkPolicy.parseIpv4Octets(it)?.get(3)
                }.distinct()

                val allSweepTargets = LinkedHashSet<String>()
                for (subnet in candidateSubnets) {
                    val ownOctet = if (subnet == localSubnet) localLastOctet else -1
                    val hosts = HybridNetworkPolicy.buildQuickScanTargetsForSubnet(
                        subnetPrefix = subnet,
                        priorityLastOctets = priorityOctets,
                        localLastOctet = ownOctet
                    )
                    for (h in hosts) {
                        if (!priorityTargets.containsKey(h)) {
                            allSweepTargets.add(h)
                        }
                    }
                }

                val total = priorityTargets.size + allSweepTargets.size
                val scannedCounter = AtomicInteger(priorityTargets.size)
                _quickScanState.value = _quickScanState.value.copy(
                    scannedTargets = scannedCounter.get(),
                    totalTargets = total,
                    foundOnlineCount = peerDao.getOnlinePeers().size,
                    foundMultiSubnetCount = discoveredMultiSubnetIds.size,
                    relaySynced = relaySyncedOk,
                    statusMessage = if (candidateSubnets.size > 1) {
                        "فحص ${candidateSubnets.size} شبكات خلف البوابة الواحدة…"
                    } else {
                        "جاري فحص الشبكة المحلية والربط الترحيلي…"
                    }
                )

                val sweepSemaphore = Semaphore(QUICK_SCAN_CONCURRENCY)
                val sweepList = allSweepTargets.toList()
                coroutineScope {
                    sweepList.chunked(96).forEach { batch ->
                        batch.map { targetIp ->
                            async(Dispatchers.IO) {
                                sweepSemaphore.withPermit {
                                    // Fast unicast UDP ping + probe + TCP key exchange on primary ports
                                    probeTargetHost(targetIp, LanProtocol.TCP_PORT)
                                    val done = scannedCounter.incrementAndGet()
                                    if (done % 48 == 0 || done == total) {
                                        _quickScanState.value = _quickScanState.value.copy(
                                            scannedTargets = done,
                                            totalTargets = total,
                                            foundOnlineCount = peerDao.getOnlinePeers().size,
                                            foundMultiSubnetCount = discoveredMultiSubnetIds.size,
                                            relaySynced = relaySyncedOk
                                        )
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                }

                flushPendingChessPackets(null)
                runCatching { onPeriodicFlushTick?.invoke() }

                val finalOnlineCount = peerDao.getOnlinePeers().size
                val summaryMsg = when {
                    finalOnlineCount > 0 && discoveredMultiSubnetIds.isNotEmpty() ->
                        "تم العثور على $finalOnlineCount متصل (${discoveredMultiSubnetIds.size} عبر شبكات متعددة)"
                    finalOnlineCount > 0 && relaySyncedOk ->
                        "تم العثور على $finalOnlineCount متصل (شبكة محلية + ترحيل)"
                    finalOnlineCount > 0 ->
                        "تم العثور على $finalOnlineCount جهاز متصل وجاهز للتواصل"
                    relaySyncedOk ->
                        "تمت المزامنة — لا توجد أجهزة متصلة حالياً في النطاق"
                    else ->
                        "انتهى الفحص السريع — لم يتم رصد أجهزة جديدة"
                }

                _quickScanState.value = QuickOnlineScanState(
                    isScanning = false,
                    scannedTargets = total,
                    totalTargets = total,
                    foundOnlineCount = finalOnlineCount,
                    foundMultiSubnetCount = discoveredMultiSubnetIds.size,
                    relaySynced = relaySyncedOk,
                    statusMessage = summaryMsg,
                    lastScanAtMillis = System.currentTimeMillis()
                )
            } catch (ce: CancellationException) {
                _quickScanState.value = _quickScanState.value.copy(isScanning = false)
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Quick scan failed: ${e.message}")
                _quickScanState.value = _quickScanState.value.copy(
                    isScanning = false,
                    statusMessage = "تعذر إكمال الفحص السريع، حاول مجدداً",
                    lastScanAtMillis = System.currentTimeMillis()
                )
            }
        }
    }

    private fun resolveBroadcastAddresses(): List<InetAddress> {
        val addresses = LinkedHashMap<String, InetAddress>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (name.contains("rmnet") || name.contains("tun") || name.contains("ppp") || name.contains("dummy")) {
                    continue
                }
                for (ifaceAddr in iface.interfaceAddresses) {
                    val addr = ifaceAddr.address
                    if (addr !is Inet4Address || addr.isLoopbackAddress) continue

                    val explicitBroadcast = ifaceAddr.broadcast
                    if (explicitBroadcast is Inet4Address) {
                        explicitBroadcast.hostAddress?.let { addresses[it] = explicitBroadcast }
                    } else {
                        // Compute directed subnet broadcast when Hotspot/OEM returns null broadcast
                        computeDirectedBroadcast(addr, ifaceAddr.networkPrefixLength)?.let { computed ->
                            computed.hostAddress?.let { addresses[it] = computed }
                        }
                    }
                }
            }
        }
        runCatching {
            val globalBroadcast = InetAddress.getByName("255.255.255.255")
            addresses["255.255.255.255"] = globalBroadcast
        }
        return addresses.values.toList()
    }

    private fun computeDirectedBroadcast(addr: Inet4Address, prefixLen: Short): InetAddress? {
        val prefix = prefixLen.toInt()
        if (prefix !in 8..30) return null
        return runCatching {
            val addrBytes = addr.address
            var ipInt = ((addrBytes[0].toInt() and 0xFF) shl 24) or
                ((addrBytes[1].toInt() and 0xFF) shl 16) or
                ((addrBytes[2].toInt() and 0xFF) shl 8) or
                (addrBytes[3].toInt() and 0xFF)
            val mask = (-1) shl (32 - prefix)
            val broadcastInt = ipInt or mask.inv()
            val outBytes = byteArrayOf(
                ((broadcastInt ushr 24) and 0xFF).toByte(),
                ((broadcastInt ushr 16) and 0xFF).toByte(),
                ((broadcastInt ushr 8) and 0xFF).toByte(),
                (broadcastInt and 0xFF).toByte()
            )
            InetAddress.getByAddress(outBytes)
        }.getOrNull()
    }

    private fun resolveLocalIpAddress(): String {
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (name.contains("rmnet") || name.contains("tun") || name.contains("ppp") || name.contains("dummy")) {
                    continue
                }
                for (ifaceAddr in iface.interfaceAddresses) {
                    val addr = ifaceAddr.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                    }
                }
            }
        }
        return "0.0.0.0"
    }

    companion object {
        private const val TAG = "LanNetworkService"
        private const val TCP_CONNECT_TIMEOUT_MS = 4_000
        private const val FAST_ISOLATION_TCP_TIMEOUT_MS = 1_350
        private const val QUICK_SCAN_TCP_TIMEOUT_MS = 220
        private const val QUICK_SCAN_CONCURRENCY = 48
        private const val TYPING_EXPIRY_MS = 4_000L
        private const val MAX_FILE_TRANSFER_BYTES = 500L * 1024L * 1024L
        private const val MAX_RELAY_FILE_BYTES = 4L * 1024L * 1024L
        private const val OVERSIGHT_MONITOR_TTL_MS = 15_000L
        private const val OVERSIGHT_SNAPSHOT_THROTTLE_MS = 20_000L
    }
}
