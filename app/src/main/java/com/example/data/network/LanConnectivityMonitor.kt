package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

data class LanConnectionInfo(
    val isLanConnected: Boolean,
    val statusLabel: String,
    val localIp: String,
    val isInternetAvailable: Boolean = false,
    val hybridModeLabel: String = "وضع محلي (LAN)"
)

/**
 * Pure JVM-testable stabilizer that applies hysteresis on LAN disconnects so brief Wi-Fi
 * roaming or AP handoffs do not flicker UI state or trigger disconnect notifications.
 */
class ConnectivityStabilizer(
    private val disconnectGraceMs: Long = 10_000L
) {
    private var lastStableConnectedInfo: LanConnectionInfo? = null
    private var pendingDisconnectSinceMs: Long? = null
    private var lastEmittedInfo: LanConnectionInfo? = null

    fun stabilize(raw: LanConnectionInfo, nowMillis: Long): Pair<LanConnectionInfo, Boolean> {
        if (raw.isLanConnected) {
            lastStableConnectedInfo = raw
            pendingDisconnectSinceMs = null
            lastEmittedInfo = raw
            return raw to false
        }

        val previousConnected = lastStableConnectedInfo
        if (previousConnected == null) {
            lastEmittedInfo = raw
            return raw to false
        }

        val pendingStart = pendingDisconnectSinceMs ?: nowMillis.also { pendingDisconnectSinceMs = it }
        return if (nowMillis - pendingStart < disconnectGraceMs) {
            // Keep previous stable LAN info while inside grace window
            val held = previousConnected.copy(
                isInternetAvailable = raw.isInternetAvailable,
                hybridModeLabel = if (raw.isInternetAvailable) "وضع هجين ذكي (LAN + إنترنت)" else previousConnected.hybridModeLabel
            )
            lastEmittedInfo = held
            held to true
        } else {
            pendingDisconnectSinceMs = null
            lastStableConnectedInfo = null
            lastEmittedInfo = raw
            raw to false
        }
    }

    fun shouldHoldPeerOnline(
        lastSeenMillis: Long,
        nowMillis: Long,
        timeoutMillis: Long,
        hasRelayFallback: Boolean
    ): Boolean {
        val elapsed = (nowMillis - lastSeenMillis).coerceAtLeast(0L)
        val effectiveGrace = if (hasRelayFallback) timeoutMillis + disconnectGraceMs else timeoutMillis
        return elapsed <= effectiveGrace
    }

    fun reset() {
        lastStableConnectedInfo = null
        pendingDisconnectSinceMs = null
        lastEmittedInfo = null
    }
}

/**
 * Tracks active peer/call/chess session responsiveness across subnet isolation or brief handoffs,
 * prevents duplicate retry storms, halts auto-reconnect immediately on terminal server rejection,
 * and prunes stale entries to prevent memory leaks.
 */
class SessionStabilityTracker(
    private val graceWindowMs: Long = 18_000L,
    private val staleEntryTtlMs: Long = 120_000L
) {
    private val lastResponsiveAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val lastRetryAttemptAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val terminalRejections = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun markResponsive(sessionKey: String, nowMillis: Long = System.currentTimeMillis()) {
        if (sessionKey.isNotBlank()) {
            lastResponsiveAt[sessionKey] = nowMillis
            terminalRejections.remove(sessionKey)
            lastRetryAttemptAt.remove(sessionKey)
        }
    }

    fun markTerminalRejection(
        sessionKey: String,
        reason: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (sessionKey.isNotBlank()) {
            terminalRejections[sessionKey] = reason.ifBlank { "REJECTED" }
            lastResponsiveAt.remove(sessionKey)
            lastRetryAttemptAt[sessionKey] = nowMillis
        }
    }

    fun isTerminallyRejected(sessionKey: String): Boolean =
        sessionKey.isNotBlank() && terminalRejections.containsKey(sessionKey)

    fun terminalRejectionReason(sessionKey: String): String? =
        if (sessionKey.isBlank()) null else terminalRejections[sessionKey]

    fun clearTerminalRejection(sessionKey: String) {
        if (sessionKey.isNotBlank()) {
            terminalRejections.remove(sessionKey)
            lastRetryAttemptAt.remove(sessionKey)
        }
    }

    fun canAttemptRetry(
        sessionKey: String,
        minIntervalMs: Long = 1_200L,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (sessionKey.isBlank() || terminalRejections.containsKey(sessionKey)) return false
        val previous = lastRetryAttemptAt[sessionKey]
        if (previous != null && (nowMillis - previous) < minIntervalMs) return false
        lastRetryAttemptAt[sessionKey] = nowMillis
        return true
    }

    fun shouldHoldSession(sessionKey: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (terminalRejections.containsKey(sessionKey)) return false
        val last = lastResponsiveAt[sessionKey] ?: return false
        return (nowMillis - last) <= graceWindowMs
    }

    fun nextRetryDelayMs(attemptIndex: Int): Long {
        return when (attemptIndex.coerceAtLeast(0)) {
            0 -> 350L
            1 -> 750L
            2 -> 1_400L
            else -> 2_500L
        }
    }

    fun pruneStale(nowMillis: Long = System.currentTimeMillis()): Int {
        var removed = 0
        lastResponsiveAt.entries.removeIf { (_, ts) ->
            val expired = (nowMillis - ts) > staleEntryTtlMs
            if (expired) removed++
            expired
        }
        lastRetryAttemptAt.entries.removeIf { (key, ts) ->
            val expired = !terminalRejections.containsKey(key) && (nowMillis - ts) > staleEntryTtlMs
            if (expired) removed++
            expired
        }
        return removed
    }

    fun clear(sessionKey: String) {
        if (sessionKey.isNotBlank()) {
            lastResponsiveAt.remove(sessionKey)
            lastRetryAttemptAt.remove(sessionKey)
        }
    }

    fun clearAll() {
        lastResponsiveAt.clear()
        lastRetryAttemptAt.clear()
        terminalRejections.clear()
    }
}

class LanConnectivityMonitor(context: Context) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val stabilizer = ConnectivityStabilizer(disconnectGraceMs = 10_000L)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val graceRecheckRunnable = Runnable { refresh() }

    @Volatile
    private var lastSilentInternetProbeResult: Boolean? = null

    @Volatile
    private var lastSilentInternetProbeAtMs: Long = 0L

    private val _connectionInfo = MutableStateFlow(
        stabilizer.stabilize(computeConnectionInfo(), System.currentTimeMillis()).first
    )
    val connectionInfo: StateFlow<LanConnectionInfo> = _connectionInfo.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
    }

    init {
        runCatching {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        }
    }

    /**
     * Silent background network probe (must be called off the main thread).
     * Verifies actual internet reachability via lightweight DNS/TCP handshake and refreshes LAN status.
     */
    fun probeNetworkSilently(forceProbe: Boolean = false) {
        val now = System.currentTimeMillis()
        if (forceProbe || now - lastSilentInternetProbeAtMs >= INTERNET_PROBE_INTERVAL_MS) {
            val reachable = runCatching {
                val targets = listOf("1.1.1.1" to 53, "8.8.8.8" to 53)
                targets.any { (host, port) ->
                    runCatching {
                        Socket().use { socket ->
                            socket.connect(InetSocketAddress(host, port), 850)
                        }
                        true
                    }.getOrDefault(false)
                }
            }.getOrDefault(false)
            lastSilentInternetProbeResult = reachable
            lastSilentInternetProbeAtMs = now
        }
        refresh()
    }

    @Synchronized
    fun refresh() {
        val raw = computeConnectionInfo()
        val (stabilized, pendingGrace) = stabilizer.stabilize(raw, System.currentTimeMillis())
        mainHandler.removeCallbacks(graceRecheckRunnable)
        if (pendingGrace) {
            mainHandler.postDelayed(graceRecheckRunnable, 10_200L)
        }
        if (_connectionInfo.value != stabilized) {
            _connectionInfo.value = stabilized
        }
    }

    private fun computeConnectionInfo(): LanConnectionInfo {
        val lanInterface = findLanIpv4Interface()
        @Suppress("DEPRECATION")
        val allNetworks = runCatching { connectivityManager.allNetworks.toList() }.getOrDefault(emptyList())
        val activeNetwork = connectivityManager.activeNetwork
        val candidateNetworks = (allNetworks + listOfNotNull(activeNetwork)).distinct()

        var hasWifiTransport = false
        var hasEthernetTransport = false
        var hasValidatedInternet = false
        var hasCellularInternet = false
        var hasAnyTransportWithInternetCap = false

        for (net in candidateNetworks) {
            val caps = runCatching { connectivityManager.getNetworkCapabilities(net) }.getOrNull() ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue

            val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val isEth = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            val isCell = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            if (isWifi) hasWifiTransport = true
            if (isEth) hasEthernetTransport = true

            val hasNetCap = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (hasNetCap && (isWifi || isEth || isCell)) {
                hasAnyTransportWithInternetCap = true
            }
            if (hasNetCap && isValidated && (isWifi || isEth || isCell)) {
                hasValidatedInternet = true
            }
            if (isCell && hasNetCap) {
                hasCellularInternet = true
            }
        }

        val now = System.currentTimeMillis()
        val silentProbeFresh = (now - lastSilentInternetProbeAtMs) <= INTERNET_PROBE_STALE_MS
        val silentReachable = if (silentProbeFresh) lastSilentInternetProbeResult else null

        val isInternet = when {
            silentReachable == true && (hasAnyTransportWithInternetCap || lanInterface != null) -> true
            silentReachable == false && !hasValidatedInternet && !hasCellularInternet -> false
            else -> hasValidatedInternet || hasCellularInternet
        }
        val isLan = lanInterface != null || hasWifiTransport || hasEthernetTransport

        val label = when {
            isInternet && isLan -> "وضع هجين ذكي (LAN + إنترنت)"
            hasEthernetTransport -> "شبكة سلكية محلية (LAN)"
            hasWifiTransport -> "Wi-Fi متصل (محلي)"
            lanInterface != null -> "نقطة بث / LAN محلية نشطة"
            isInternet -> "متصل بالإنترنت (بدون LAN)"
            else -> "غير متصل بشبكة"
        }

        val modeLabel = when {
            isInternet && isLan -> "وضع هجين ذكي (LAN + إنترنت)"
            isLan -> "وضع محلي (LAN)"
            isInternet -> "وضع الإنترنت فقط"
            else -> "غير متصل بالشبكة"
        }

        return LanConnectionInfo(
            isLanConnected = isLan,
            statusLabel = label,
            localIp = lanInterface ?: "0.0.0.0",
            isInternetAvailable = isInternet,
            hybridModeLabel = modeLabel
        )
    }

    private fun findLanIpv4Interface(): String? {
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallbackIp: String? = null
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
                        if (name.startsWith("wlan") || name.startsWith("ap") ||
                            name.startsWith("swlan") || name.startsWith("eth") ||
                            name.startsWith("p2p")
                        ) {
                            return ip
                        }
                        if (fallbackIp == null) {
                            fallbackIp = ip
                        }
                    }
                }
            }
            return fallbackIp
        }
        return null
    }

    companion object {
        private const val INTERNET_PROBE_INTERVAL_MS = 10_000L
        private const val INTERNET_PROBE_STALE_MS = 28_000L
    }
}
