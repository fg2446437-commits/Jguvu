package com.example.data.network

import com.example.data.local.SanadFeaturePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

enum class RelayAuthStatus {
    IDLE,
    AUTHENTICATING,
    AUTHENTICATED,
    AUTH_FAILED,
    RETRYING,
    AUTH_REJECTED,
    GATEWAY_MISMATCH,
    REVOKED_BY_SERVER,
    ACCOUNT_EXPIRED;

    val isTerminalRejection: Boolean
        get() = this == AUTH_REJECTED ||
            this == GATEWAY_MISMATCH ||
            this == REVOKED_BY_SERVER ||
            this == ACCOUNT_EXPIRED
}

enum class SanadRelayService {
    MESSAGING,
    FILES,
    CHESS,
    VOICE,
    VIDEO,
    QUICK_SEARCH
}

data class RelayServicePermissions(
    val messaging: Boolean = true,
    val files: Boolean = true,
    val chess: Boolean = true,
    val voice: Boolean = true,
    val video: Boolean = true,
    val quickSearch: Boolean = true
) {
    fun isAllowed(service: SanadRelayService): Boolean = when (service) {
        SanadRelayService.MESSAGING -> messaging
        SanadRelayService.FILES -> files
        SanadRelayService.CHESS -> chess
        SanadRelayService.VOICE -> voice
        SanadRelayService.VIDEO -> video
        SanadRelayService.QUICK_SEARCH -> quickSearch
    }

    fun disabledServices(): List<SanadRelayService> = buildList {
        if (!messaging) add(SanadRelayService.MESSAGING)
        if (!files) add(SanadRelayService.FILES)
        if (!chess) add(SanadRelayService.CHESS)
        if (!voice) add(SanadRelayService.VOICE)
        if (!video) add(SanadRelayService.VIDEO)
        if (!quickSearch) add(SanadRelayService.QUICK_SEARCH)
    }

    fun disabledMessage(service: SanadRelayService): String = when (service) {
        SanadRelayService.MESSAGING -> "تم إيقاف خدمة المراسلة مؤقتاً لهذا الحساب من قِبل وسيط سند"
        SanadRelayService.FILES -> "تم إيقاف إرسال الملفات والوسائط مؤقتاً لهذا الحساب من قِبل وسيط سند"
        SanadRelayService.CHESS -> "تم إيقاف لعبة الشطرنج عبر الوسيط مؤقتاً لهذا الحساب"
        SanadRelayService.VOICE -> "تم إيقاف الاتصال الصوتي مؤقتاً لهذا الحساب من قِبل وسيط سند"
        SanadRelayService.VIDEO -> "تم إيقاف اتصال الفيديو مؤقتاً لهذا الحساب من قِبل وسيط سند"
        SanadRelayService.QUICK_SEARCH -> "تم إيقاف البحث السريع مؤقتاً لهذا الحساب من قِبل وسيط سند"
    }

    companion object {
        val ALL_ALLOWED = RelayServicePermissions()

        fun shortArabicLabel(service: SanadRelayService): String = when (service) {
            SanadRelayService.MESSAGING -> "المراسلة"
            SanadRelayService.FILES -> "الملفات"
            SanadRelayService.CHESS -> "الشطرنج"
            SanadRelayService.VOICE -> "الصوت"
            SanadRelayService.VIDEO -> "الفيديو"
            SanadRelayService.QUICK_SEARCH -> "البحث السريع"
        }
    }
}

data class RelayAuthState(
    val status: RelayAuthStatus = RelayAuthStatus.IDLE,
    val statusMessage: String = "",
    val referenceGateway: String = "",
    val serverEndpoint: String = "",
    val activeEndpoint: String = "",
    val failoverUsed: Boolean = false,
    val rejectionCode: String? = null,
    val onlinePeerCount: Int = 0,
    val lastAuthenticatedAt: Long = 0L,
    val servicePermissions: RelayServicePermissions = RelayServicePermissions.ALL_ALLOWED
)

data class RelayPeerPresence(
    val deviceId: String,
    val deviceName: String,
    val avatarColor: Int,
    val avatarIconKey: String,
    val publicKeyBase64: String,
    val clusterHash: String,
    val lastSeenAt: Long,
    val privateNumber: String = "",
    val isOnline: Boolean = true,
    val referenceGateway: String = "",
    val serverHost: String = ""
)

data class RelayInboundEnvelope(
    val relayEventId: String,
    val senderId: String,
    val clusterHash: String,
    val envelopeJson: String,
    val serverTimestamp: Long
)

data class RelayPollBatch(
    val peers: List<RelayPeerPresence>,
    val envelopes: List<RelayInboundEnvelope>,
    val nextCursor: Long,
    val serverReachable: Boolean,
    val authenticated: Boolean = true,
    val referenceGateway: String = "",
    val authError: String? = null,
    val rejectionStatus: RelayAuthStatus? = null,
    val rejectionCode: String? = null,
    val activeEndpoint: String = "",
    val failoverUsed: Boolean = false,
    val servicePermissions: RelayServicePermissions = RelayServicePermissions.ALL_ALLOWED,
    val featurePolicy: SanadFeaturePolicy? = null
)

/**
 * Unified client for «وسيط سند» (`sanad://IP:Port` framed TCP JSON + HTTP/HTTPS fallback).
 * Supports ordered approved failover endpoints, device lock fingerprint headers/fields,
 * strict expected gateway validation, immediate terminal rejection halt, and per-service
 * server permission updates.
 */
class HybridRelayClient(
    private val connectivityStabilizer: ConnectivityStabilizer = ConnectivityStabilizer(),
    private val sessionStabilityTracker: SessionStabilityTracker = SessionStabilityTracker()
) {
    private val _authState = MutableStateFlow(RelayAuthState())
    val authState: StateFlow<RelayAuthState> = _authState.asStateFlow()

    private val _referenceGateway = MutableStateFlow("")
    val referenceGateway: StateFlow<String> = _referenceGateway.asStateFlow()

    private val _servicePermissions = MutableStateFlow(RelayServicePermissions.ALL_ALLOWED)
    val servicePermissions: StateFlow<RelayServicePermissions> = _servicePermissions.asStateFlow()

    private val _featurePolicy = MutableStateFlow(SanadFeaturePolicy.ALL_ENABLED)
    val featurePolicy: StateFlow<SanadFeaturePolicy> = _featurePolicy.asStateFlow()

    @Volatile
    var onPolicyUpdated: ((SanadFeaturePolicy) -> Unit)? = null

    @Volatile
    private var lastActiveEndpoint: String = ""

    private fun applyParsedPolicy(policy: SanadFeaturePolicy?) {
        if (policy == null) return
        _featurePolicy.value = policy
        onPolicyUpdated?.invoke(policy)
    }

    /**
     * Parses a standalone `POLICY_UPDATE` JSON packet from the relay stream or push channel
     * and immediately updates [featurePolicy] plus notifies [onPolicyUpdated].
     */
    fun ingestPolicyUpdateJson(rawJson: String): SanadFeaturePolicy? {
        val parsed = SanadFeaturePolicy.parsePolicyUpdateJson(rawJson, fallback = _featurePolicy.value)
            ?: return null
        applyParsedPolicy(parsed)
        return parsed
    }

    fun seedFeaturePolicy(policy: SanadFeaturePolicy) {
        _featurePolicy.value = policy
    }

    fun isTerminallyRejected(config: SanadConnectionConfig? = null): Boolean {
        if (_authState.value.status.isTerminalRejection) {
            if (config == null) return true
            val key = relaySessionKey(config)
            return sessionStabilityTracker.isTerminallyRejected(key) ||
                _authState.value.serverEndpoint == config.normalizedEndpoint
        }
        return config != null && sessionStabilityTracker.isTerminallyRejected(relaySessionKey(config))
    }

    /**
     * Clears terminal rejection state after the user explicitly edits/re-saves server settings.
     */
    fun resetTerminalRejection(config: SanadConnectionConfig? = null) {
        if (config != null) {
            sessionStabilityTracker.clearTerminalRejection(relaySessionKey(config))
        } else {
            sessionStabilityTracker.clearAll()
        }
        lastActiveEndpoint = ""
        _servicePermissions.value = RelayServicePermissions.ALL_ALLOWED
        connectivityStabilizer.reset()
        _authState.value = RelayAuthState(
            status = RelayAuthStatus.IDLE,
            serverEndpoint = config?.normalizedEndpoint.orEmpty(),
            servicePermissions = RelayServicePermissions.ALL_ALLOWED
        )
    }

    suspend fun syncPresenceAndPoll(
        config: SanadConnectionConfig,
        myDeviceId: String,
        myDeviceName: String,
        myAvatarColor: Int,
        myAvatarIconKey: String,
        myPublicKeyBase64: String,
        sinceCursor: Long,
        accelerated: Boolean = true
    ): RelayPollBatch? = withContext(Dispatchers.IO) {
        if (!config.isConfigured || myDeviceId.isBlank() || config.clusterHash.isBlank()) {
            _authState.value = RelayAuthState(status = RelayAuthStatus.IDLE)
            return@withContext null
        }

        val sessionKey = relaySessionKey(config)
        if (sessionStabilityTracker.isTerminallyRejected(sessionKey)) {
            return@withContext null
        }

        if (_authState.value.status == RelayAuthStatus.IDLE ||
            _authState.value.serverEndpoint != config.normalizedEndpoint
        ) {
            _authState.value = _authState.value.copy(
                status = RelayAuthStatus.AUTHENTICATING,
                statusMessage = "جاري التحقق والاتصال بوسيط سند…",
                serverEndpoint = config.normalizedEndpoint,
                activeEndpoint = lastActiveEndpoint.ifBlank { config.normalizedEndpoint },
                rejectionCode = null
            )
        }

        val endpoints = config.orderedEndpoints()
        var lastBatch: RelayPollBatch? = null
        var usedEndpoint = config.normalizedEndpoint
        var failoverUsed = false

        val payloadJson = buildSyncPayload(
            type = PACKET_TYPE_SYNC,
            config = config,
            clusterHash = config.clusterHash,
            myDeviceId = myDeviceId,
            myDeviceName = myDeviceName,
            myAvatarColor = myAvatarColor,
            myAvatarIconKey = myAvatarIconKey,
            myPublicKeyBase64 = myPublicKeyBase64,
            sinceCursor = sinceCursor
        )

        for ((index, endpointUrl) in endpoints.withIndex()) {
            val targetConfig = config.endpointConfig(endpointUrl)
            val attemptBatch = executeRelayPollRequest(
                config = targetConfig,
                httpPath = "/api/v1/sanad/sync",
                payloadJson = payloadJson,
                clusterHash = config.clusterHash,
                myDeviceId = myDeviceId,
                sinceCursor = sinceCursor,
                accelerated = accelerated
            )
            if (attemptBatch != null) {
                lastBatch = attemptBatch
                usedEndpoint = endpointUrl
                failoverUsed = index > 0
                // Stop failover immediately if server responded (authenticated or rejected)
                break
            }
            if (index + 1 < endpoints.size) {
                _authState.value = _authState.value.copy(
                    status = RelayAuthStatus.RETRYING,
                    statusMessage = "تعذر الوصول للرابط الأساسي، جاري التحويل إلى الرابط الاحتياطي…",
                    serverEndpoint = config.normalizedEndpoint,
                    activeEndpoint = endpoints[index + 1],
                    failoverUsed = true
                )
            }
        }

        val batch = lastBatch
        if (batch == null) {
            val hold = sessionStabilityTracker.shouldHoldSession(sessionKey)
            connectivityStabilizer.stabilize(
                LanConnectionInfo(
                    isLanConnected = false,
                    statusLabel = "انتظار وسيط سند",
                    localIp = "0.0.0.0",
                    isInternetAvailable = false
                ),
                System.currentTimeMillis()
            )
            _authState.value = _authState.value.copy(
                status = RelayAuthStatus.RETRYING,
                statusMessage = if (hold) "ثبات الجلسة مؤقتاً أثناء إعادة الاتصال…" else "تعذر الوصول إلى جميع روابط وسيط سند المعتمدة",
                serverEndpoint = config.normalizedEndpoint,
                failoverUsed = endpoints.size > 1
            )
            return@withContext null
        }

        // Enforce client-side expectedGatewayIp check on server-reported gateway
        val expectedGw = config.expectedGatewayIp.trim().substringBefore('/')
        val serverGw = batch.referenceGateway.trim().substringBefore('/')
        if (batch.authenticated && expectedGw.isNotBlank() && serverGw.isNotBlank() && expectedGw != serverGw) {
            val mismatchMessage = arabicRejectionMessage(
                status = RelayAuthStatus.GATEWAY_MISMATCH,
                serverMessage = null,
                expectedGateway = expectedGw,
                actualGateway = serverGw
            )
            applyTerminalRejection(
                sessionKey = sessionKey,
                primaryEndpoint = config.normalizedEndpoint,
                activeEndpoint = usedEndpoint,
                status = RelayAuthStatus.GATEWAY_MISMATCH,
                code = "GATEWAY_MISMATCH",
                message = mismatchMessage,
                gateway = serverGw
            )
            return@withContext batch.copy(
                peers = emptyList(),
                envelopes = emptyList(),
                authenticated = false,
                authError = mismatchMessage,
                rejectionStatus = RelayAuthStatus.GATEWAY_MISMATCH,
                rejectionCode = "GATEWAY_MISMATCH",
                activeEndpoint = usedEndpoint,
                failoverUsed = failoverUsed
            )
        }

        if (!batch.authenticated) {
            val status = batch.rejectionStatus ?: RelayAuthStatus.AUTH_FAILED
            val message = batch.authError?.takeIf { it.isNotBlank() }
                ?: arabicRejectionMessage(status, null, expectedGw, serverGw)
            if (status.isTerminalRejection) {
                applyTerminalRejection(
                    sessionKey = sessionKey,
                    primaryEndpoint = config.normalizedEndpoint,
                    activeEndpoint = usedEndpoint,
                    status = status,
                    code = batch.rejectionCode ?: status.name,
                    message = message,
                    gateway = serverGw
                )
            } else {
                sessionStabilityTracker.clear(sessionKey)
                _authState.value = _authState.value.copy(
                    status = RelayAuthStatus.AUTH_FAILED,
                    statusMessage = message,
                    serverEndpoint = config.normalizedEndpoint,
                    activeEndpoint = usedEndpoint,
                    failoverUsed = failoverUsed,
                    rejectionCode = batch.rejectionCode,
                    onlinePeerCount = 0
                )
            }
            return@withContext batch.copy(
                authError = message,
                activeEndpoint = usedEndpoint,
                failoverUsed = failoverUsed
            )
        }

        val now = System.currentTimeMillis()
        lastActiveEndpoint = usedEndpoint
        sessionStabilityTracker.markResponsive(sessionKey, now)
        val resolvedGateway = serverGw.ifBlank { config.resolvedGatewayIp }
        if (resolvedGateway.isNotBlank()) {
            _referenceGateway.value = resolvedGateway
        }
        _servicePermissions.value = batch.servicePermissions
        applyParsedPolicy(batch.featurePolicy)
        connectivityStabilizer.stabilize(
            LanConnectionInfo(
                isLanConnected = true,
                statusLabel = "متصل عبر وسيط سند",
                localIp = resolvedGateway.ifBlank { config.host },
                isInternetAvailable = true
            ),
            now
        )
        val onlinePeers = batch.peers.count { it.isOnline }
        val routeLabel = if (failoverUsed) " (رابط احتياطي)" else ""
        _authState.value = RelayAuthState(
            status = RelayAuthStatus.AUTHENTICATED,
            statusMessage = "موثّق ومتصل عبر وسيط سند$routeLabel ($onlinePeers متصل)",
            referenceGateway = resolvedGateway,
            serverEndpoint = config.normalizedEndpoint,
            activeEndpoint = usedEndpoint,
            failoverUsed = failoverUsed,
            rejectionCode = null,
            onlinePeerCount = onlinePeers,
            lastAuthenticatedAt = now,
            servicePermissions = batch.servicePermissions
        )
        batch.copy(
            activeEndpoint = usedEndpoint,
            failoverUsed = failoverUsed
        )
    }

    /**
     * Backward-compatible overload accepting explicit string fields.
     */
    suspend fun syncPresenceAndPoll(
        serverUrl: String,
        clusterHash: String,
        myDeviceId: String,
        myDeviceName: String,
        myAvatarColor: Int,
        myAvatarIconKey: String,
        myPublicKeyBase64: String,
        sinceCursor: Long,
        accelerated: Boolean = true,
        privateNumber: String = "",
        password: String = "",
        referenceGateway: String = "",
        clusterCode: String = SanadConnectionConfig.DEFAULT_CLUSTER_CODE,
        failoverEndpoints: List<String> = emptyList(),
        clientDeviceFingerprint: String = "",
        strictApprovedRelayOnly: Boolean = true,
        expectedGatewayIp: String = ""
    ): RelayPollBatch? {
        val parsed = SanadConnectionConfig.parse(
            rawAddress = serverUrl,
            privateNumber = privateNumber,
            password = password,
            referenceGateway = referenceGateway,
            clusterCode = clusterCode,
            failoverEndpoints = failoverEndpoints,
            clientDeviceFingerprint = clientDeviceFingerprint,
            strictApprovedRelayOnly = strictApprovedRelayOnly,
            expectedGatewayIp = expectedGatewayIp
        )
        return syncPresenceAndPoll(
            config = parsed,
            myDeviceId = myDeviceId,
            myDeviceName = myDeviceName,
            myAvatarColor = myAvatarColor,
            myAvatarIconKey = myAvatarIconKey,
            myPublicKeyBase64 = myPublicKeyBase64,
            sinceCursor = sinceCursor,
            accelerated = accelerated
        )
    }

    suspend fun quickSearchPeers(
        config: SanadConnectionConfig,
        myDeviceId: String,
        myDeviceName: String,
        myAvatarColor: Int,
        myAvatarIconKey: String,
        myPublicKeyBase64: String,
        query: String = ""
    ): RelayPollBatch? = withContext(Dispatchers.IO) {
        if (!config.isConfigured || myDeviceId.isBlank()) return@withContext null
        val sessionKey = relaySessionKey(config)
        if (sessionStabilityTracker.isTerminallyRejected(sessionKey)) return@withContext null

        val parsedQuery = HybridNetworkPolicy.parsePeerSearchQuery(query)
        val payloadJson = buildSyncPayload(
            type = PACKET_TYPE_QUICK_SEARCH,
            config = config,
            clusterHash = config.clusterHash,
            myDeviceId = myDeviceId,
            myDeviceName = myDeviceName,
            myAvatarColor = myAvatarColor,
            myAvatarIconKey = myAvatarIconKey,
            myPublicKeyBase64 = myPublicKeyBase64,
            sinceCursor = 0L
        ).apply {
            if (parsedQuery.rawQuery.isNotBlank()) {
                put("query", parsedQuery.rawQuery)
                put("qualifiedQuery", parsedQuery.normalizedQuery)
            }
            if (parsedQuery.privateNumber.isNotBlank()) {
                put("privateNumberQuery", parsedQuery.privateNumber)
            }
            if (parsedQuery.serverHost.isNotBlank()) {
                put("serverHostQuery", parsedQuery.serverHost)
            }
        }

        val endpoints = config.orderedEndpoints()
        for ((index, endpointUrl) in endpoints.withIndex()) {
            val targetConfig = config.endpointConfig(endpointUrl)
            val result = executeRelayPollRequest(
                config = targetConfig,
                httpPath = "/api/v1/sanad/quick-search",
                payloadJson = payloadJson,
                clusterHash = config.clusterHash,
                myDeviceId = myDeviceId,
                sinceCursor = 0L,
                accelerated = true
            )
            if (result != null && result.serverReachable) {
                val expectedGw = config.expectedGatewayIp.trim().substringBefore('/')
                val serverGw = result.referenceGateway.trim().substringBefore('/')
                if (result.authenticated && expectedGw.isNotBlank() && serverGw.isNotBlank() && expectedGw != serverGw) {
                    val msg = arabicRejectionMessage(RelayAuthStatus.GATEWAY_MISMATCH, null, expectedGw, serverGw)
                    applyTerminalRejection(
                        sessionKey = sessionKey,
                        primaryEndpoint = config.normalizedEndpoint,
                        activeEndpoint = endpointUrl,
                        status = RelayAuthStatus.GATEWAY_MISMATCH,
                        code = "GATEWAY_MISMATCH",
                        message = msg,
                        gateway = serverGw
                    )
                    return@withContext result.copy(
                        peers = emptyList(),
                        envelopes = emptyList(),
                        authenticated = false,
                        authError = msg,
                        rejectionStatus = RelayAuthStatus.GATEWAY_MISMATCH,
                        rejectionCode = "GATEWAY_MISMATCH",
                        activeEndpoint = endpointUrl,
                        failoverUsed = index > 0
                    )
                }
                if (!result.authenticated && result.rejectionStatus?.isTerminalRejection == true) {
                    val msg = result.authError?.takeIf { it.isNotBlank() }
                        ?: arabicRejectionMessage(result.rejectionStatus, null, expectedGw, serverGw)
                    applyTerminalRejection(
                        sessionKey = sessionKey,
                        primaryEndpoint = config.normalizedEndpoint,
                        activeEndpoint = endpointUrl,
                        status = result.rejectionStatus,
                        code = result.rejectionCode ?: result.rejectionStatus.name,
                        message = msg,
                        gateway = serverGw
                    )
                    return@withContext result.copy(
                        authError = msg,
                        activeEndpoint = endpointUrl,
                        failoverUsed = index > 0
                    )
                }
                if (result.authenticated) {
                    _servicePermissions.value = result.servicePermissions
                    applyParsedPolicy(result.featurePolicy)
                    lastActiveEndpoint = endpointUrl
                    if (serverGw.isNotBlank()) _referenceGateway.value = serverGw
                }
                return@withContext result.copy(
                    activeEndpoint = endpointUrl,
                    failoverUsed = index > 0
                )
            }
        }

        // Fallback to sync endpoint if server routes QUICK_SEARCH through /sync
        syncPresenceAndPoll(
            config = config,
            myDeviceId = myDeviceId,
            myDeviceName = myDeviceName,
            myAvatarColor = myAvatarColor,
            myAvatarIconKey = myAvatarIconKey,
            myPublicKeyBase64 = myPublicKeyBase64,
            sinceCursor = 0L,
            accelerated = true
        )
    }

    suspend fun pushEnvelope(
        config: SanadConnectionConfig,
        senderId: String,
        targetDeviceId: String,
        envelopeJson: String,
        accelerated: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        if (!config.isConfigured || senderId.isBlank() || targetDeviceId.isBlank() || envelopeJson.isBlank()) {
            return@withContext false
        }
        val sessionKey = relaySessionKey(config)
        if (sessionStabilityTracker.isTerminallyRejected(sessionKey)) {
            return@withContext false
        }

        val payload = JSONObject().apply {
            put("type", PACKET_TYPE_SEND)
            put("protocol", SANAD_PROTOCOL_VERSION)
            put("clusterCode", config.clusterCode)
            put("clusterHash", config.clusterHash)
            put("senderId", senderId)
            put("targetDeviceId", targetDeviceId)
            put("envelopeJson", envelopeJson)
            put("timestamp", System.currentTimeMillis())
            attachAuthFields(this, config, config.clusterHash)
        }

        val ordered = prioritizeLastActiveEndpoint(config)
        for ((index, endpointUrl) in ordered.withIndex()) {
            val targetConfig = config.endpointConfig(endpointUrl)
            val result = if (targetConfig.scheme == SanadRelayScheme.SANAD_TCP) {
                sendTcpFramedEnvelope(targetConfig, payload, accelerated)
                    ?: sendHttpEnvelope(targetConfig, payload, accelerated)
            } else {
                sendHttpEnvelope(targetConfig, payload, accelerated)
            }
            if (result != null) {
                if (result.accepted) {
                    lastActiveEndpoint = endpointUrl
                    sessionStabilityTracker.markResponsive(sessionKey)
                    if (result.servicePermissions != null) {
                        _servicePermissions.value = result.servicePermissions
                    }
                    return@withContext true
                }
                if (result.rejectionStatus?.isTerminalRejection == true) {
                    val msg = result.errorMessage?.takeIf { it.isNotBlank() }
                        ?: arabicRejectionMessage(
                            status = result.rejectionStatus,
                            serverMessage = null,
                            expectedGateway = config.expectedGatewayIp,
                            actualGateway = ""
                        )
                    applyTerminalRejection(
                        sessionKey = sessionKey,
                        primaryEndpoint = config.normalizedEndpoint,
                        activeEndpoint = endpointUrl,
                        status = result.rejectionStatus,
                        code = result.rejectionCode ?: result.rejectionStatus.name,
                        message = msg,
                        gateway = _referenceGateway.value
                    )
                    return@withContext false
                }
                if (result.serverReached) {
                    return@withContext false
                }
            }
            if (index + 1 < ordered.size) {
                delay(sessionStabilityTracker.nextRetryDelayMs(0).coerceAtMost(250L))
            }
        }
        false
    }

    suspend fun pushEnvelope(
        serverUrl: String,
        clusterHash: String,
        senderId: String,
        targetDeviceId: String,
        envelopeJson: String,
        accelerated: Boolean = true,
        privateNumber: String = "",
        password: String = "",
        clusterCode: String = SanadConnectionConfig.DEFAULT_CLUSTER_CODE,
        failoverEndpoints: List<String> = emptyList(),
        clientDeviceFingerprint: String = "",
        strictApprovedRelayOnly: Boolean = true,
        expectedGatewayIp: String = ""
    ): Boolean {
        val parsedConfig = SanadConnectionConfig.parse(
            rawAddress = serverUrl,
            privateNumber = privateNumber,
            password = password,
            clusterCode = clusterCode,
            failoverEndpoints = failoverEndpoints,
            clientDeviceFingerprint = clientDeviceFingerprint,
            strictApprovedRelayOnly = strictApprovedRelayOnly,
            expectedGatewayIp = expectedGatewayIp
        )
        return pushEnvelope(
            config = parsedConfig,
            senderId = senderId,
            targetDeviceId = targetDeviceId,
            envelopeJson = envelopeJson,
            accelerated = accelerated
        )
    }

    private fun prioritizeLastActiveEndpoint(config: SanadConnectionConfig): List<String> {
        val ordered = config.orderedEndpoints()
        if (lastActiveEndpoint.isBlank() || lastActiveEndpoint !in ordered) return ordered
        // Strictly only reorder within approved endpoints list
        if (config.strictApprovedRelayOnly && lastActiveEndpoint !in ordered) return ordered
        return listOf(lastActiveEndpoint) + ordered.filterNot { it == lastActiveEndpoint }
    }

    private fun applyTerminalRejection(
        sessionKey: String,
        primaryEndpoint: String,
        activeEndpoint: String,
        status: RelayAuthStatus,
        code: String,
        message: String,
        gateway: String
    ) {
        sessionStabilityTracker.markTerminalRejection(sessionKey, code)
        connectivityStabilizer.reset()
        _authState.value = RelayAuthState(
            status = status,
            statusMessage = message,
            referenceGateway = gateway,
            serverEndpoint = primaryEndpoint,
            activeEndpoint = activeEndpoint,
            failoverUsed = activeEndpoint != primaryEndpoint && primaryEndpoint.isNotBlank(),
            rejectionCode = code,
            onlinePeerCount = 0,
            lastAuthenticatedAt = 0L,
            servicePermissions = _servicePermissions.value
        )
    }

    private data class EnvelopeSendResult(
        val accepted: Boolean,
        val serverReached: Boolean,
        val rejectionStatus: RelayAuthStatus? = null,
        val rejectionCode: String? = null,
        val errorMessage: String? = null,
        val servicePermissions: RelayServicePermissions? = null
    )

    private fun executeRelayPollRequest(
        config: SanadConnectionConfig,
        httpPath: String,
        payloadJson: JSONObject,
        clusterHash: String,
        myDeviceId: String,
        sinceCursor: Long,
        accelerated: Boolean
    ): RelayPollBatch? {
        return if (config.scheme == SanadRelayScheme.SANAD_TCP) {
            val tcpResult = executeTcpFramedPoll(
                config = config,
                payload = payloadJson,
                clusterHash = clusterHash,
                myDeviceId = myDeviceId,
                sinceCursor = sinceCursor,
                accelerated = accelerated
            )
            // Never retry via HTTP if TCP already reached the server and returned a rejection/response
            tcpResult ?: executeHttpPoll(
                config = config,
                httpPath = httpPath,
                payload = payloadJson,
                clusterHash = clusterHash,
                myDeviceId = myDeviceId,
                sinceCursor = sinceCursor,
                accelerated = accelerated
            )
        } else {
            executeHttpPoll(
                config = config,
                httpPath = httpPath,
                payload = payloadJson,
                clusterHash = clusterHash,
                myDeviceId = myDeviceId,
                sinceCursor = sinceCursor,
                accelerated = accelerated
            )
        }
    }

    private fun executeTcpFramedPoll(
        config: SanadConnectionConfig,
        payload: JSONObject,
        clusterHash: String,
        myDeviceId: String,
        sinceCursor: Long,
        accelerated: Boolean
    ): RelayPollBatch? {
        val timeoutConnect = if (accelerated) FAST_CONNECT_TIMEOUT_MS else CONNECT_TIMEOUT_MS
        val timeoutRead = if (accelerated) FAST_READ_TIMEOUT_MS else READ_TIMEOUT_MS
        return runCatching {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.soTimeout = timeoutRead
                socket.connect(InetSocketAddress(config.host, config.port), timeoutConnect)
                val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 32 * 1024))
                val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 64 * 1024))
                LanProtocol.writeFramedJson(out, payload.toString())
                out.flush()
                val rawResponse = LanProtocol.readFramedJson(input)
                parsePollBatchJson(
                    rawBody = rawResponse,
                    clusterHash = clusterHash,
                    myDeviceId = myDeviceId,
                    sinceCursor = sinceCursor,
                    fallbackGateway = config.referenceGateway,
                    expectedGateway = config.expectedGatewayIp,
                    fallbackServerHost = config.host
                )
            }
        }.getOrNull()
    }

    private fun sendTcpFramedEnvelope(
        config: SanadConnectionConfig,
        payload: JSONObject,
        accelerated: Boolean
    ): EnvelopeSendResult? {
        val timeoutConnect = if (accelerated) FAST_CONNECT_TIMEOUT_MS else CONNECT_TIMEOUT_MS
        val timeoutRead = if (accelerated) FAST_READ_TIMEOUT_MS else READ_TIMEOUT_MS
        return runCatching {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.soTimeout = timeoutRead
                socket.connect(InetSocketAddress(config.host, config.port), timeoutConnect)
                val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 32 * 1024))
                val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 16 * 1024))
                LanProtocol.writeFramedJson(out, payload.toString())
                out.flush()
                val ackRaw = runCatching { LanProtocol.readFramedJson(input) }.getOrNull()
                if (ackRaw.isNullOrBlank()) {
                    EnvelopeSendResult(accepted = true, serverReached = true)
                } else {
                    val obj = JSONObject(ackRaw)
                    val permissions = parseServicePermissions(obj)
                    applyParsedPolicy(SanadFeaturePolicy.parseFromJson(obj, fallback = _featurePolicy.value))
                    val authOk = obj.optBoolean("authenticated", true) &&
                        obj.optBoolean("authorized", true) &&
                        obj.optBoolean("authOk", true) &&
                        !obj.optBoolean("revoked", false) &&
                        !obj.optBoolean("expired", false)
                    val delivered = obj.optBoolean("ok", true) && obj.optBoolean("accepted", true)
                    if (!authOk) {
                        val (rejStatus, rejCode, rejMsg) = classifyRejection(obj, config.expectedGatewayIp, "")
                        EnvelopeSendResult(
                            accepted = false,
                            serverReached = true,
                            rejectionStatus = rejStatus,
                            rejectionCode = rejCode,
                            errorMessage = rejMsg,
                            servicePermissions = permissions
                        )
                    } else {
                        EnvelopeSendResult(
                            accepted = delivered,
                            serverReached = true,
                            errorMessage = obj.optString("error").takeIf { it.isNotBlank() },
                            servicePermissions = permissions
                        )
                    }
                }
            }
        }.getOrNull()
    }

    private fun executeHttpPoll(
        config: SanadConnectionConfig,
        httpPath: String,
        payload: JSONObject,
        clusterHash: String,
        myDeviceId: String,
        sinceCursor: Long,
        accelerated: Boolean
    ): RelayPollBatch? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("${config.httpBaseUrl}$httpPath")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = if (accelerated) FAST_CONNECT_TIMEOUT_MS else CONNECT_TIMEOUT_MS
                readTimeout = if (accelerated) FAST_READ_TIMEOUT_MS else READ_TIMEOUT_MS
                doInput = true
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Connection", "keep-alive")
                setRequestProperty("X-Sanad-Protocol", SANAD_PROTOCOL_VERSION)
                setRequestProperty("X-Sanad-Cluster", clusterHash)
                if (config.privateNumber.isNotBlank()) {
                    setRequestProperty("X-Sanad-Number", config.privateNumber)
                }
                if (config.clientDeviceFingerprint.isNotBlank()) {
                    setRequestProperty("X-Sanad-Device-Fingerprint", config.clientDeviceFingerprint)
                }
            }

            OutputStreamWriter(BufferedOutputStream(conn.outputStream, 16 * 1024), Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED ||
                code == HttpURLConnection.HTTP_FORBIDDEN ||
                code == HttpURLConnection.HTTP_CONFLICT ||
                code == HttpURLConnection.HTTP_GONE
            ) {
                val errBody = readErrorStream(conn)
                val errObj = runCatching { JSONObject(errBody) }.getOrNull()
                val (rejStatus, rejCode, rejMsg) = if (errObj != null) {
                    classifyRejection(errObj, config.expectedGatewayIp, "")
                } else {
                    val status = when (code) {
                        HttpURLConnection.HTTP_GONE -> RelayAuthStatus.ACCOUNT_EXPIRED
                        HttpURLConnection.HTTP_FORBIDDEN -> RelayAuthStatus.REVOKED_BY_SERVER
                        HttpURLConnection.HTTP_CONFLICT -> RelayAuthStatus.GATEWAY_MISMATCH
                        else -> RelayAuthStatus.AUTH_REJECTED
                    }
                    Triple(status, status.name, arabicRejectionMessage(status, null, config.expectedGatewayIp, ""))
                }
                return RelayPollBatch(
                    peers = emptyList(),
                    envelopes = emptyList(),
                    nextCursor = sinceCursor,
                    serverReachable = true,
                    authenticated = false,
                    authError = rejMsg,
                    rejectionStatus = rejStatus,
                    rejectionCode = rejCode
                )
            }
            if (code !in 200..299) {
                return null
            }

            val body = BufferedReader(
                InputStreamReader(BufferedInputStream(conn.inputStream, 32 * 1024), Charsets.UTF_8)
            ).use { it.readText() }

            if (body.isBlank()) {
                return RelayPollBatch(
                    peers = emptyList(),
                    envelopes = emptyList(),
                    nextCursor = sinceCursor,
                    serverReachable = true,
                    authenticated = true,
                    referenceGateway = config.referenceGateway
                )
            }

            parsePollBatchJson(
                rawBody = body,
                clusterHash = clusterHash,
                myDeviceId = myDeviceId,
                sinceCursor = sinceCursor,
                fallbackGateway = config.referenceGateway,
                expectedGateway = config.expectedGatewayIp,
                fallbackServerHost = config.host
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun sendHttpEnvelope(
        config: SanadConnectionConfig,
        payload: JSONObject,
        accelerated: Boolean
    ): EnvelopeSendResult? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("${config.httpBaseUrl}/api/v1/sanad/send")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = if (accelerated) FAST_CONNECT_TIMEOUT_MS else CONNECT_TIMEOUT_MS
                readTimeout = if (accelerated) FAST_READ_TIMEOUT_MS else READ_TIMEOUT_MS
                doInput = true
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Connection", "keep-alive")
                setRequestProperty("X-Sanad-Protocol", SANAD_PROTOCOL_VERSION)
                setRequestProperty("X-Sanad-Cluster", config.clusterHash)
                if (config.privateNumber.isNotBlank()) {
                    setRequestProperty("X-Sanad-Number", config.privateNumber)
                }
                if (config.clientDeviceFingerprint.isNotBlank()) {
                    setRequestProperty("X-Sanad-Device-Fingerprint", config.clientDeviceFingerprint)
                }
            }

            OutputStreamWriter(BufferedOutputStream(conn.outputStream, 16 * 1024), Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED ||
                code == HttpURLConnection.HTTP_FORBIDDEN ||
                code == HttpURLConnection.HTTP_CONFLICT ||
                code == HttpURLConnection.HTTP_GONE
            ) {
                val errBody = readErrorStream(conn)
                val errObj = runCatching { JSONObject(errBody) }.getOrNull()
                val (rejStatus, rejCode, rejMsg) = if (errObj != null) {
                    classifyRejection(errObj, config.expectedGatewayIp, "")
                } else {
                    val status = when (code) {
                        HttpURLConnection.HTTP_GONE -> RelayAuthStatus.ACCOUNT_EXPIRED
                        HttpURLConnection.HTTP_FORBIDDEN -> RelayAuthStatus.REVOKED_BY_SERVER
                        HttpURLConnection.HTTP_CONFLICT -> RelayAuthStatus.GATEWAY_MISMATCH
                        else -> RelayAuthStatus.AUTH_REJECTED
                    }
                    Triple(status, status.name, arabicRejectionMessage(status, null, config.expectedGatewayIp, ""))
                }
                return EnvelopeSendResult(
                    accepted = false,
                    serverReached = true,
                    rejectionStatus = rejStatus,
                    rejectionCode = rejCode,
                    errorMessage = rejMsg
                )
            }
            if (code !in 200..299) {
                return null
            }
            val body = runCatching {
                BufferedReader(InputStreamReader(BufferedInputStream(conn.inputStream, 8 * 1024), Charsets.UTF_8))
                    .use { it.readText() }
            }.getOrDefault("")
            val obj = body.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
            obj?.let { applyParsedPolicy(SanadFeaturePolicy.parseFromJson(it, fallback = _featurePolicy.value)) }
            EnvelopeSendResult(
                accepted = obj?.let { it.optBoolean("ok", true) && it.optBoolean("accepted", true) } ?: true,
                serverReached = true,
                servicePermissions = obj?.let { parseServicePermissions(it) }
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun readErrorStream(conn: HttpURLConnection): String {
        val stream = conn.errorStream ?: return ""
        return runCatching {
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        }.getOrDefault("")
    }

    private fun buildSyncPayload(
        type: String,
        config: SanadConnectionConfig,
        clusterHash: String,
        myDeviceId: String,
        myDeviceName: String,
        myAvatarColor: Int,
        myAvatarIconKey: String,
        myPublicKeyBase64: String,
        sinceCursor: Long
    ): JSONObject {
        return JSONObject().apply {
            put("type", type)
            put("protocol", SANAD_PROTOCOL_VERSION)
            put("deviceId", myDeviceId)
            put("deviceName", myDeviceName)
            put("avatarColor", myAvatarColor)
            put("avatarIconKey", myAvatarIconKey)
            put("publicKeyBase64", myPublicKeyBase64)
            put("clusterCode", config.clusterCode)
            put("clusterHash", clusterHash)
            put("sinceCursor", sinceCursor)
            put("status", "ONLINE")
            put("isOnline", true)
            put("strictApprovedRelayOnly", config.strictApprovedRelayOnly)
            if (config.resolvedGatewayIp.isNotBlank()) {
                put("referenceGateway", config.resolvedGatewayIp)
            }
            if (config.expectedGatewayIp.isNotBlank()) {
                put("expectedGatewayIp", config.expectedGatewayIp)
            }
            if (config.clientDeviceFingerprint.isNotBlank()) {
                put("clientDeviceFingerprint", config.clientDeviceFingerprint)
                put("deviceFingerprint", config.clientDeviceFingerprint)
            }
            attachAuthFields(this, config, clusterHash)
        }
    }

    private fun attachAuthFields(
        target: JSONObject,
        config: SanadConnectionConfig,
        clusterHash: String
    ) {
        if (config.privateNumber.isNotBlank()) {
            target.put("privateNumber", config.privateNumber)
        }
        if (config.password.isNotBlank()) {
            target.put("password", config.password)
        }
        if (config.clientDeviceFingerprint.isNotBlank()) {
            target.put("clientDeviceFingerprint", config.clientDeviceFingerprint)
            target.put("deviceFingerprint", config.clientDeviceFingerprint)
        }
        target.put(
            "auth",
            JSONObject().apply {
                put("privateNumber", config.privateNumber)
                put("password", config.password)
                put("clusterCode", config.clusterCode)
                put("clusterHash", clusterHash)
                put("strictApprovedRelayOnly", config.strictApprovedRelayOnly)
                if (config.expectedGatewayIp.isNotBlank()) {
                    put("expectedGatewayIp", config.expectedGatewayIp)
                }
                if (config.clientDeviceFingerprint.isNotBlank()) {
                    put("clientDeviceFingerprint", config.clientDeviceFingerprint)
                    put("deviceFingerprint", config.clientDeviceFingerprint)
                }
            }
        )
    }

    private fun parsePollBatchJson(
        rawBody: String,
        clusterHash: String,
        myDeviceId: String,
        sinceCursor: Long,
        fallbackGateway: String,
        expectedGateway: String,
        fallbackServerHost: String = ""
    ): RelayPollBatch {
        val obj = JSONObject(rawBody)
        val gatewayFromServer = obj.optString("referenceGateway")
            .ifBlank { obj.optString("gatewayIp") }
            .ifBlank { obj.optString("gateway") }
            .ifBlank { fallbackGateway }
            .trim()
            .substringBefore('/')

        val permissions = parseServicePermissions(obj) ?: _servicePermissions.value
        val parsedFeaturePolicy = SanadFeaturePolicy.parseFromJson(obj, fallback = _featurePolicy.value)
        val batchServerHost = HybridNetworkPolicy.extractServerHost(
            obj.optString("serverHost")
                .ifBlank { obj.optString("serverEndpoint") }
                .ifBlank { obj.optString("server") }
                .ifBlank { fallbackServerHost }
        )

        val isRevoked = obj.optBoolean("revoked", false)
        val isExpired = obj.optBoolean("expired", false) || obj.optBoolean("accountExpired", false)
        val rawStatusCode = listOf(
            obj.optString("status"),
            obj.optString("code"),
            obj.optString("errorCode"),
            obj.optString("rejectionCode"),
            obj.optString("reason")
        ).firstOrNull { it.isNotBlank() }?.trim()?.uppercase().orEmpty()

        val hasExplicitRejectionCode = rawStatusCode in TERMINAL_REJECTION_CODES || isRevoked || isExpired
        val isAuthOk = !hasExplicitRejectionCode &&
            obj.optBoolean("authenticated", true) &&
            obj.optBoolean("authorized", true) &&
            obj.optBoolean("authOk", true)

        if (!isAuthOk) {
            val (rejStatus, rejCode, rejMsg) = classifyRejection(obj, expectedGateway, gatewayFromServer)
            return RelayPollBatch(
                peers = emptyList(),
                envelopes = emptyList(),
                nextCursor = sinceCursor,
                serverReachable = true,
                authenticated = false,
                referenceGateway = gatewayFromServer,
                authError = rejMsg,
                rejectionStatus = rejStatus,
                rejectionCode = rejCode,
                servicePermissions = permissions
            )
        }

        val peersArr = obj.optJSONArray("peers")
            ?: obj.optJSONArray("devices")
            ?: JSONArray()
        val peers = buildList {
            for (i in 0 until peersArr.length()) {
                val p = peersArr.optJSONObject(i) ?: continue
                val devId = p.optString("deviceId").trim()
                val pCluster = p.optString("clusterHash", clusterHash)
                if (devId.isEmpty() || devId == myDeviceId || pCluster != clusterHash) continue
                val rawStatus = p.optString("status", "").trim().uppercase()
                val onlineFlag = when {
                    rawStatus == "OFFLINE" || rawStatus == "DISCONNECTED" -> false
                    rawStatus == "ONLINE" || rawStatus == "CONNECTED" -> true
                    p.has("isOnline") -> p.optBoolean("isOnline", true)
                    p.has("online") -> p.optBoolean("online", true)
                    else -> true
                }
                val peerHost = HybridNetworkPolicy.extractServerHost(
                    p.optString("serverHost")
                        .ifBlank { p.optString("serverEndpoint") }
                        .ifBlank { p.optString("server") }
                        .ifBlank { batchServerHost }
                )
                add(
                    RelayPeerPresence(
                        deviceId = devId,
                        deviceName = p.optString("deviceName", "جهاز متصل"),
                        avatarColor = p.optInt("avatarColor", 0xFF00A884.toInt()),
                        avatarIconKey = p.optString("avatarIconKey", "DEFAULT"),
                        publicKeyBase64 = p.optString("publicKeyBase64", ""),
                        clusterHash = pCluster,
                        lastSeenAt = p.optLong("lastSeenAt", System.currentTimeMillis()),
                        privateNumber = p.optString("privateNumber", ""),
                        isOnline = onlineFlag,
                        referenceGateway = p.optString("referenceGateway", gatewayFromServer),
                        serverHost = peerHost
                    )
                )
            }
        }

        val envArr = obj.optJSONArray("envelopes")
            ?: obj.optJSONArray("packets")
            ?: JSONArray()
        val envelopes = buildList {
            for (i in 0 until envArr.length()) {
                val e = envArr.optJSONObject(i) ?: continue
                val senderId = e.optString("senderId").trim()
                val eCluster = e.optString("clusterHash", clusterHash)
                val envelopeJson = e.optString("envelopeJson")
                if (senderId.isEmpty() || senderId == myDeviceId || eCluster != clusterHash || envelopeJson.isBlank()) {
                    continue
                }
                add(
                    RelayInboundEnvelope(
                        relayEventId = e.optString("relayEventId", "${senderId}_$i"),
                        senderId = senderId,
                        clusterHash = eCluster,
                        envelopeJson = envelopeJson,
                        serverTimestamp = e.optLong("serverTimestamp", System.currentTimeMillis())
                    )
                )
            }
        }

        return RelayPollBatch(
            peers = peers,
            envelopes = envelopes,
            nextCursor = obj.optLong("nextCursor", sinceCursor),
            serverReachable = true,
            authenticated = true,
            referenceGateway = gatewayFromServer,
            servicePermissions = permissions,
            featurePolicy = parsedFeaturePolicy
        )
    }

    private fun parseServicePermissions(obj: JSONObject): RelayServicePermissions? {
        val permObj = obj.optJSONObject("servicePermissions")
            ?: obj.optJSONObject("permissions")
            ?: obj.optJSONObject("services")
        if (permObj != null) {
            return RelayServicePermissions(
                messaging = readPermissionBool(permObj, "MESSAGING", "messaging", default = true),
                files = readPermissionBool(permObj, "FILES", "files", "media", default = true),
                chess = readPermissionBool(permObj, "CHESS", "chess", default = true),
                voice = readPermissionBool(permObj, "VOICE", "voice", "audio", default = true),
                video = readPermissionBool(permObj, "VIDEO", "video", default = true),
                quickSearch = readPermissionBool(permObj, "QUICK_SEARCH", "quickSearch", "quick_search", default = true)
            )
        }

        val allowedArr = obj.optJSONArray("allowedServices")
            ?: obj.optJSONArray("enabledServices")
        if (allowedArr != null) {
            val allowedSet = HashSet<String>()
            for (i in 0 until allowedArr.length()) {
                allowedSet.add(allowedArr.optString(i).trim().uppercase())
            }
            return RelayServicePermissions(
                messaging = "MESSAGING" in allowedSet,
                files = "FILES" in allowedSet || "MEDIA" in allowedSet,
                chess = "CHESS" in allowedSet,
                voice = "VOICE" in allowedSet || "AUDIO" in allowedSet,
                video = "VIDEO" in allowedSet,
                quickSearch = "QUICK_SEARCH" in allowedSet || "QUICKSEARCH" in allowedSet
            )
        }

        val disabledArr = obj.optJSONArray("disabledServices")
        if (disabledArr != null) {
            val disabledSet = HashSet<String>()
            for (i in 0 until disabledArr.length()) {
                disabledSet.add(disabledArr.optString(i).trim().uppercase())
            }
            return RelayServicePermissions(
                messaging = "MESSAGING" !in disabledSet,
                files = "FILES" !in disabledSet && "MEDIA" !in disabledSet,
                chess = "CHESS" !in disabledSet,
                voice = "VOICE" !in disabledSet && "AUDIO" !in disabledSet,
                video = "VIDEO" !in disabledSet,
                quickSearch = "QUICK_SEARCH" !in disabledSet && "QUICKSEARCH" !in disabledSet
            )
        }
        return null
    }

    private fun readPermissionBool(obj: JSONObject, vararg keys: String, default: Boolean): Boolean {
        for (key in keys) {
            if (obj.has(key)) return obj.optBoolean(key, default)
            val lower = key.lowercase()
            if (obj.has(lower)) return obj.optBoolean(lower, default)
        }
        return default
    }

    private fun classifyRejection(
        obj: JSONObject,
        expectedGateway: String,
        actualGateway: String
    ): Triple<RelayAuthStatus, String, String> {
        val codeCandidates = listOf(
            obj.optString("rejectionCode"),
            obj.optString("errorCode"),
            obj.optString("code"),
            obj.optString("reason"),
            obj.optString("status")
        ).map { it.trim().uppercase() }.filter { it.isNotEmpty() }

        val serverMsg = obj.optString("error").ifBlank { obj.optString("message") }.trim().takeIf { it.isNotEmpty() }

        val status = when {
            obj.optBoolean("revoked", false) ||
                codeCandidates.any { it.contains("REVOK") || it == "DEVICE_REVOKED" || it == "SUSPENDED" } ->
                RelayAuthStatus.REVOKED_BY_SERVER
            obj.optBoolean("expired", false) || obj.optBoolean("accountExpired", false) ||
                codeCandidates.any { it.contains("EXPIR") } ->
                RelayAuthStatus.ACCOUNT_EXPIRED
            codeCandidates.any { it.contains("GATEWAY") || it == "SUBNET_MISMATCH" } ->
                RelayAuthStatus.GATEWAY_MISMATCH
            codeCandidates.any {
                it.contains("AUTH_REJECT") || it.contains("DEVICE_LOCK") ||
                    it.contains("INVALID_CREDENTIALS") || it.contains("LOCKED") || it == "FORBIDDEN" || it == "UNAUTHORIZED"
            } -> RelayAuthStatus.AUTH_REJECTED
            else -> RelayAuthStatus.AUTH_FAILED
        }

        val resolvedCode = codeCandidates.firstOrNull { it in TERMINAL_REJECTION_CODES } ?: status.name
        val arabicMsg = arabicRejectionMessage(status, serverMsg, expectedGateway, actualGateway)
        return Triple(status, resolvedCode, arabicMsg)
    }

    private fun arabicRejectionMessage(
        status: RelayAuthStatus,
        serverMessage: String?,
        expectedGateway: String,
        actualGateway: String
    ): String = when (status) {
        RelayAuthStatus.REVOKED_BY_SERVER ->
            serverMessage ?: "تم إيقاف هذا الجهاز أو إلغاء صلاحيته من قِبل وسيط سند. أُوقفت إعادة المحاولة تلقائياً."
        RelayAuthStatus.GATEWAY_MISMATCH -> when {
            expectedGateway.isNotBlank() && actualGateway.isNotBlank() ->
                "عدم تطابق البوابة المرجعية (المتوقع: $expectedGateway، الفعلي: $actualGateway). أُوقفت إعادة المحاولة."
            else ->
                serverMessage ?: "عدم تطابق البوابة المرجعية مع إعدادات وسيط سند. أُوقفت إعادة المحاولة."
        }
        RelayAuthStatus.ACCOUNT_EXPIRED ->
            serverMessage ?: "انتهت صلاحية هذا الحساب لدى وسيط سند. يرجى مراجعة مسؤول الوسيط لتجديده."
        RelayAuthStatus.AUTH_REJECTED ->
            serverMessage ?: "رفض وسيط سند بيانات التحقق أو بصمة الجهاز. أُوقفت إعادة المحاولة حتى تعديل البيانات."
        else ->
            serverMessage ?: "تعذر التحقق مع وسيط سند: تأكد من الرقم الخاص وكلمة المرور"
    }

    private fun relaySessionKey(config: SanadConnectionConfig): String =
        "relay:${config.host}:${config.port}:${config.privateNumber}:${config.clientDeviceFingerprint}"

    companion object {
        const val SANAD_PROTOCOL_VERSION = "SANAD-NET-1"
        const val PACKET_TYPE_SYNC = "SYNC"
        const val PACKET_TYPE_SEND = "SEND"
        const val PACKET_TYPE_QUICK_SEARCH = "QUICK_SEARCH"
        private const val FAST_CONNECT_TIMEOUT_MS = 2_800
        private const val FAST_READ_TIMEOUT_MS = 4_000
        private const val CONNECT_TIMEOUT_MS = 4_500
        private const val READ_TIMEOUT_MS = 6_000

        private val TERMINAL_REJECTION_CODES = setOf(
            "AUTH_REJECTED",
            "GATEWAY_MISMATCH",
            "REVOKED_BY_SERVER",
            "ACCOUNT_EXPIRED",
            "DEVICE_REVOKED",
            "DEVICE_LOCK_MISMATCH",
            "DEVICE_LOCKED",
            "EXPIRED",
            "SUBNET_MISMATCH",
            "SUSPENDED"
        )
    }
}
