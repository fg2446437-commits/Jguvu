package com.example.data.network

import java.net.URI
import java.security.MessageDigest
import java.util.Collections
import kotlin.math.abs

enum class NetworkRouteChannel {
    LOCAL_LAN,
    INTERNET_RELAY
}

data class PeerTransportMeta(
    val deviceId: String,
    val routeChannel: NetworkRouteChannel,
    val clusterHash: String = "",
    val endpointHint: String = "",
    val rttMs: Long = 0L,
    val lastVerifiedAt: Long = 0L,
    val privateNumber: String = "",
    val serverHost: String = "",
    val qualifiedAddress: String = ""
)

data class ParsedPeerSearchQuery(
    val rawQuery: String,
    val normalizedQuery: String,
    val privateNumber: String,
    val serverHost: String,
    val isQualified: Boolean,
    val isNumericPrivateNumber: Boolean
)

data class QuickOnlineScanState(
    val isScanning: Boolean = false,
    val scannedTargets: Int = 0,
    val totalTargets: Int = 0,
    val foundOnlineCount: Int = 0,
    val foundMultiSubnetCount: Int = 0,
    val relaySynced: Boolean = false,
    val statusMessage: String = "",
    val lastScanAtMillis: Long = 0L
)

object HybridNetworkPolicy {

    /**
     * Strictly validates dotted-quad IPv4 addresses belonging to isolated local networks
     * (RFC 1918 private ranges + 169.254/16 link-local). Public WAN, loopback, CGNAT, and
     * malformed addresses return false so external hosts cannot enter raw local LAN sockets.
     */
    fun isStrictLocalLanIpv4(ip: String): Boolean {
        val octets = parseIpv4Octets(ip) ?: return false
        val a = octets[0]
        val b = octets[1]
        return when {
            a == 10 -> true // 10.0.0.0/8 (Wi-Fi / enterprise LAN / some Android hotspots)
            a == 172 && b in 16..31 -> true // 172.16.0.0/12
            a == 192 && b == 168 -> true // 192.168.0.0/16 (standard LAN & Android hotspot)
            a == 169 && b == 254 -> true // 169.254.0.0/16 (Wi-Fi Direct / link-local)
            else -> false
        }
    }

    fun parseIpv4Octets(ip: String): IntArray? {
        val trimmed = ip.trim()
        val parts = trimmed.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) return null
            val v = part.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            octets[i] = v
        }
        return octets
    }

    fun subnetPrefix24(ip: String): String? {
        if (!isStrictLocalLanIpv4(ip)) return null
        val octets = parseIpv4Octets(ip) ?: return null
        return "${octets[0]}.${octets[1]}.${octets[2]}"
    }

    fun areSameLocalSubnet(ipA: String, ipB: String): Boolean {
        if (!isStrictLocalLanIpv4(ipA) || !isStrictLocalLanIpv4(ipB)) return false
        val a = parseIpv4Octets(ipA) ?: return false
        val b = parseIpv4Octets(ipB) ?: return false
        return a[0] == b[0] && a[1] == b[1] && (a[2] == b[2] || a[0] == 10)
    }

    /**
     * Recognizes peers sitting on separate /24 subnets behind a shared gateway/router
     * (e.g. 7-8 isolated networks such as 192.168.1.x..192.168.8.x, 10.x.x.x, or 172.16-31.x.x).
     */
    fun areBehindSameGatewaySite(
        ipA: String,
        ipB: String,
        subnetSpan: Int = 16
    ): Boolean {
        if (!isStrictLocalLanIpv4(ipA) || !isStrictLocalLanIpv4(ipB)) return false
        val a = parseIpv4Octets(ipA) ?: return false
        val b = parseIpv4Octets(ipB) ?: return false
        return when {
            a[0] == 192 && b[0] == 192 && a[1] == 168 && b[1] == 168 -> abs(a[2] - b[2]) <= subnetSpan
            a[0] == 10 && b[0] == 10 -> abs(a[1] - b[1]) <= 4 && abs(a[2] - b[2]) <= subnetSpan
            a[0] == 172 && b[0] == 172 && a[1] in 16..31 && b[1] in 16..31 ->
                a[1] == b[1] && abs(a[2] - b[2]) <= subnetSpan
            else -> false
        }
    }

    /**
     * Builds ordered /24 subnet prefixes for multi-subnet quick search across separate networks
     * behind a shared gateway:
     * 1) All subnets of previously known/added peers
     * 2) Local interface /24 subnet
     * 3) Neighboring gateway subnets (covering +/- [subnetSpan], plus base 0..8 range)
     */
    fun buildGatewayCandidateSubnets(
        localIp: String,
        knownPeerIps: Collection<String> = emptyList(),
        subnetSpan: Int = 8,
        referenceGatewayIp: String = ""
    ): List<String> {
        val ordered = LinkedHashSet<String>()
        for (peerIp in knownPeerIps) {
            subnetPrefix24(peerIp)?.let { ordered.add(it) }
        }
        val refGatewayOctets = if (isStrictLocalLanIpv4(referenceGatewayIp)) parseIpv4Octets(referenceGatewayIp) else null
        if (refGatewayOctets != null) {
            val ga = refGatewayOctets[0]
            val gb = refGatewayOctets[1]
            val gc = refGatewayOctets[2]
            ordered.add("$ga.$gb.$gc")
            for (delta in 1..subnetSpan) {
                if (gc + delta <= 254) ordered.add("$ga.$gb.${gc + delta}")
                if (gc - delta >= 0) ordered.add("$ga.$gb.${gc - delta}")
            }
        }
        val localOctets = if (isStrictLocalLanIpv4(localIp)) parseIpv4Octets(localIp) else null
        if (localOctets != null) {
            val a = localOctets[0]
            val b = localOctets[1]
            val c = localOctets[2]
            ordered.add("$a.$b.$c")
            for (delta in 1..subnetSpan) {
                if (c + delta <= 254) ordered.add("$a.$b.${c + delta}")
                if (c - delta >= 0) ordered.add("$a.$b.${c - delta}")
            }
            if ((a == 192 && b == 168) || a == 10 || (a == 172 && b in 16..31)) {
                for (baseC in 0..8) {
                    ordered.add("$a.$b.$baseC")
                }
            }
        }
        return ordered.toList()
    }

    /**
     * Produces host IPs (.1..254) in prioritized probe order so active devices (known host octets,
     * common DHCP leases .2..60 and .100..160) are reached first.
     */
    fun buildQuickScanTargetsForSubnet(
        subnetPrefix: String,
        priorityLastOctets: Collection<Int> = emptyList(),
        localLastOctet: Int = -1
    ): List<String> {
        val octets = LinkedHashSet<Int>()
        for (p in priorityLastOctets) {
            if (p in 1..254 && p != localLastOctet) octets.add(p)
        }
        for (host in 2..60) {
            if (host != localLastOctet) octets.add(host)
        }
        for (host in 100..160) {
            if (host != localLastOctet) octets.add(host)
        }
        for (host in 61..99) {
            if (host != localLastOctet) octets.add(host)
        }
        for (host in 161..254) {
            if (host != localLastOctet) octets.add(host)
        }
        if (localLastOctet != 1) octets.add(1)
        return octets.map { "$subnetPrefix.$it" }
    }

    fun isDirectOrRelayRoutable(peerIp: String, hasRelay: Boolean): Boolean {
        return (peerIp.isNotBlank() && isStrictLocalLanIpv4(peerIp)) || hasRelay
    }

    /**
     * Enforces strict separation between offline LAN sockets and authenticated external Internet relay:
     * - Non-relay traffic MUST originate from a verified local LAN IPv4 address.
     * - Relay traffic is strictly tagged as [NetworkRouteChannel.INTERNET_RELAY].
     */
    fun classifyIncomingSource(senderIp: String, fromRelay: Boolean): NetworkRouteChannel? {
        return if (fromRelay) {
            NetworkRouteChannel.INTERNET_RELAY
        } else if (isStrictLocalLanIpv4(senderIp)) {
            NetworkRouteChannel.LOCAL_LAN
        } else {
            null
        }
    }

    fun normalizeRelayServerUrl(rawUrl: String): String? {
        val cleaned = rawUrl.trim().trimEnd('/')
        if (cleaned.isEmpty() || cleaned.any { it.isWhitespace() }) return null
        val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http" && scheme != "sanad") return null
        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty()) return null
        if (scheme == "sanad") {
            val port = if (uri.port in 1..65535) uri.port else SanadConnectionConfig.DEFAULT_SANAD_PORT
            return "sanad://$host:$port"
        }
        return cleaned
    }

    fun computeClusterHash(clusterCode: String): String {
        val normalized = clusterCode.trim().uppercase().ifBlank { "SANAD-NET-1" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("SANAD-HYBRID-CLUSTER:$normalized".toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    /**
     * Extracts a clean host/server identifier from a raw endpoint such as
     * `sanad://192.168.19.1:45465`, `https://relay.example.com:8443/api`, or `192.168.19.1`.
     */
    fun extractServerHost(rawEndpointOrHost: String): String {
        val trimmed = rawEndpointOrHost.trim()
        if (trimmed.isEmpty()) return ""
        val uriHost = runCatching {
            val withScheme = if (trimmed.contains("://")) trimmed else "sanad://$trimmed"
            URI(withScheme).host
        }.getOrNull()?.trim().orEmpty()
        if (uriHost.isNotEmpty()) return uriHost.lowercase()
        return trimmed
            .substringAfter("://")
            .substringBefore('/')
            .substringBefore(':')
            .trim()
            .lowercase()
    }

    fun formatQualifiedAddress(privateNumber: String, serverHost: String): String {
        val num = privateNumber.trim()
        val host = extractServerHost(serverHost)
        return when {
            num.isEmpty() -> ""
            host.isEmpty() -> num
            else -> "$num@$host"
        }
    }

    /**
     * Parses direct lookup queries such as `7001`, `7001@192.168.19.1`, or
     * `7001@sanad://192.168.19.1:45465` so local filtering and server `QUICK_SEARCH`
     * share identical rules.
     */
    fun parsePeerSearchQuery(rawQuery: String): ParsedPeerSearchQuery {
        val cleaned = rawQuery.trim()
        val normalized = cleaned.lowercase()
        val atIdx = cleaned.indexOf('@')
        if (atIdx >= 0) {
            val left = cleaned.substring(0, atIdx).trim()
            val rightRaw = cleaned.substring(atIdx + 1).trim()
            val rightHost = extractServerHost(rightRaw)
            val isNumeric = left.isNotEmpty() && left.all { it.isDigit() }
            return ParsedPeerSearchQuery(
                rawQuery = cleaned,
                normalizedQuery = formatQualifiedAddress(left, rightHost).lowercase().ifBlank { normalized },
                privateNumber = left,
                serverHost = rightHost,
                isQualified = left.isNotEmpty() && rightHost.isNotEmpty(),
                isNumericPrivateNumber = isNumeric
            )
        }
        val isNumeric = cleaned.isNotEmpty() && cleaned.length >= 2 && cleaned.all { it.isDigit() }
        return ParsedPeerSearchQuery(
            rawQuery = cleaned,
            normalizedQuery = normalized,
            privateNumber = if (isNumeric) cleaned else "",
            serverHost = "",
            isQualified = false,
            isNumericPrivateNumber = isNumeric
        )
    }

    fun matchesPeerQuery(
        rawQuery: String,
        deviceId: String,
        deviceName: String,
        lastIp: String,
        privateNumber: String = "",
        serverHost: String = "",
        qualifiedAddress: String = ""
    ): Boolean {
        val parsed = parsePeerSearchQuery(rawQuery)
        if (parsed.rawQuery.isBlank()) return true

        val cleanNum = privateNumber.trim()
        val cleanHost = extractServerHost(serverHost)
        val cleanQualified = qualifiedAddress.trim().lowercase()
            .ifBlank { formatQualifiedAddress(cleanNum, cleanHost).lowercase() }

        if (parsed.isQualified) {
            val numMatch = cleanNum.equals(parsed.privateNumber, ignoreCase = true) ||
                cleanNum.contains(parsed.privateNumber, ignoreCase = true)
            val hostMatch = cleanHost.equals(parsed.serverHost, ignoreCase = true) ||
                cleanHost.contains(parsed.serverHost, ignoreCase = true)
            val directQualifiedMatch = cleanQualified == parsed.normalizedQuery ||
                cleanQualified.contains(parsed.normalizedQuery)
            return directQualifiedMatch || (numMatch && hostMatch)
        }

        val q = parsed.normalizedQuery
        if (parsed.isNumericPrivateNumber && cleanNum.isNotEmpty() && cleanNum.contains(parsed.privateNumber)) {
            return true
        }
        return deviceName.contains(parsed.rawQuery, ignoreCase = true) ||
            deviceId.contains(parsed.rawQuery, ignoreCase = true) ||
            lastIp.contains(parsed.rawQuery, ignoreCase = true) ||
            cleanNum.contains(parsed.rawQuery, ignoreCase = true) ||
            cleanHost.contains(q, ignoreCase = true) ||
            cleanQualified.contains(q, ignoreCase = true)
    }
}

object PortRecoveryPlanner {
    val TCP_PORTS: List<Int> = listOf(LanProtocol.TCP_PORT, 45458, 45459, 45460)
    val UDP_DISCOVERY_PORTS: List<Int> = listOf(LanProtocol.DISCOVERY_PORT, 45464)

    fun nextTcpPort(currentPort: Int): Int {
        val idx = TCP_PORTS.indexOf(currentPort)
        return if (idx < 0) TCP_PORTS.first() else TCP_PORTS[(idx + 1) % TCP_PORTS.size]
    }
}

class IncomingPacketDeduplicator(
    private val maxEntries: Int = 1024,
    private val ttlMs: Long = 5 * 60_000L
) {
    private val seen: MutableMap<String, Long> =
        Collections.synchronizedMap(object : LinkedHashMap<String, Long>(maxEntries, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
                return size > maxEntries
            }
        })

    /**
     * Returns true if `(senderId, packetId)` was already processed within [ttlMs] (duplicate),
     * or false if this packet is fresh (and records it).
     */
    fun isDuplicateAndRecord(
        senderId: String,
        packetId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (packetId.isBlank()) return false
        val key = "${senderId.trim()}|${packetId.trim()}"
        synchronized(seen) {
            val prevTs = seen[key]
            if (prevTs != null && (nowMillis - prevTs) <= ttlMs) {
                return true
            }
            seen[key] = nowMillis
            return false
        }
    }

    fun clear() {
        synchronized(seen) { seen.clear() }
    }
}
