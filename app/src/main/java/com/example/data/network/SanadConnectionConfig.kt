package com.example.data.network

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

enum class SanadRelayScheme {
    SANAD_TCP,
    HTTP,
    HTTPS
}

/**
 * Unified client configuration for connecting to «وسيط سند» relay server via
 * `sanad://IP:Port`, `http://...`, or `https://...`, carrying verification credentials
 * (private number + password), ordered approved failover endpoints, device lock fingerprint,
 * and expected reference gateway IP.
 */
data class SanadConnectionConfig(
    val rawAddress: String = "",
    val scheme: SanadRelayScheme = SanadRelayScheme.SANAD_TCP,
    val host: String = "",
    val port: Int = DEFAULT_SANAD_PORT,
    val privateNumber: String = "",
    val password: String = "",
    val referenceGateway: String = "",
    val clusterCode: String = DEFAULT_CLUSTER_CODE,
    val failoverEndpoints: List<String> = emptyList(),
    val clientDeviceFingerprint: String = "",
    val strictApprovedRelayOnly: Boolean = true,
    val expectedGatewayIp: String = ""
) {
    val isConfigured: Boolean
        get() = host.isNotBlank() && port in 1..65535

    val hasCredentials: Boolean
        get() = privateNumber.isNotBlank() && password.isNotBlank()

    val clusterHash: String
        get() = HybridNetworkPolicy.computeClusterHash(clusterCode)

    val normalizedEndpoint: String
        get() = when {
            !isConfigured -> ""
            scheme == SanadRelayScheme.SANAD_TCP -> "sanad://$host:$port"
            scheme == SanadRelayScheme.HTTPS -> if (port == 443) "https://$host" else "https://$host:$port"
            else -> if (port == 80) "http://$host" else "http://$host:$port"
        }

    val httpBaseUrl: String
        get() = when {
            !isConfigured -> ""
            scheme == SanadRelayScheme.HTTPS -> if (port == 443) "https://$host" else "https://$host:$port"
            else -> "http://$host:$port"
        }

    val resolvedGatewayIp: String
        get() = expectedGatewayIp.trim().substringBefore('/').takeIf { HybridNetworkPolicy.isStrictLocalLanIpv4(it) }
            ?: referenceGateway.trim().substringBefore('/').takeIf { HybridNetworkPolicy.isStrictLocalLanIpv4(it) }
            ?: host.trim().takeIf { HybridNetworkPolicy.isStrictLocalLanIpv4(it) }
            ?: ""

    val failoverRawString: String
        get() = failoverEndpoints.joinToString("\n")

    /**
     * Ordered unique list of approved endpoints: primary first, followed by normalized failover entries.
     */
    fun orderedEndpoints(): List<String> {
        val result = LinkedHashSet<String>()
        if (isConfigured) {
            result.add(normalizedEndpoint)
        }
        failoverEndpoints.forEach { raw ->
            val parsed = parseSingleEndpoint(raw)
            if (parsed.isConfigured) {
                result.add(parsed.normalizedEndpoint)
            }
        }
        return result.toList()
    }

    /**
     * Returns a copy of this configuration targeting one specific approved endpoint.
     */
    fun endpointConfig(endpointUrl: String): SanadConnectionConfig {
        val parsed = parseSingleEndpoint(endpointUrl)
        if (!parsed.isConfigured) return this
        return copy(
            rawAddress = parsed.normalizedEndpoint,
            scheme = parsed.scheme,
            host = parsed.host,
            port = parsed.port
        )
    }

    companion object {
        const val DEFAULT_SANAD_PORT = 45465
        const val DEFAULT_CLUSTER_CODE = "SANAD-NET-1"

        private val ENDPOINT_TOKEN_REGEX = Regex("""(?:sanad|https?)://[^\s"'<>,;]+""", RegexOption.IGNORE_CASE)

        fun normalizeGatewayIp(rawGateway: String): String {
            val cleaned = rawGateway.trim().substringBefore('/').trim()
            return cleaned.takeIf { HybridNetworkPolicy.isStrictLocalLanIpv4(it) }.orEmpty()
        }

        fun parseFailoverList(raw: String): List<String> {
            if (raw.isBlank()) return emptyList()
            val tokens = raw.split(Regex("""[\n\r,;]+"""))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val out = LinkedHashSet<String>()
            for (token in tokens) {
                val parsed = parseSingleEndpoint(token)
                if (parsed.isConfigured) {
                    out.add(parsed.normalizedEndpoint)
                }
            }
            return out.toList()
        }

        fun validateFailoverList(raw: String): String? {
            if (raw.isBlank()) return null
            val tokens = raw.split(Regex("""[\n\r,;]+"""))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            for (token in tokens) {
                val parsed = parseSingleEndpoint(token)
                if (!parsed.isConfigured) {
                    return "الرابط الاحتياطي غير صحيح: $token"
                }
            }
            return null
        }

        fun validateGatewayIp(rawGateway: String): String? {
            val trimmed = rawGateway.trim()
            if (trimmed.isEmpty()) return null
            return if (normalizeGatewayIp(trimmed).isBlank()) {
                "يرجى إدخال عنوان بوابة محلية صحيح مثل 192.168.19.1"
            } else {
                null
            }
        }

        private fun parseSingleEndpoint(rawAddress: String): SanadConnectionConfig {
            val cleaned = rawAddress.trim().trimEnd('/')
            if (cleaned.isEmpty() || cleaned.any { it.isWhitespace() }) {
                return SanadConnectionConfig(rawAddress = "")
            }
            val withScheme = if (cleaned.contains("://")) cleaned else "sanad://$cleaned"
            val uri = runCatching { URI(withScheme) }.getOrNull() ?: return SanadConnectionConfig(rawAddress = cleaned)
            val schemeEnum = when (uri.scheme?.lowercase()) {
                "sanad" -> SanadRelayScheme.SANAD_TCP
                "http" -> SanadRelayScheme.HTTP
                "https" -> SanadRelayScheme.HTTPS
                else -> return SanadConnectionConfig(rawAddress = cleaned)
            }
            val parsedHost = uri.host?.trim().orEmpty()
            if (parsedHost.isEmpty()) return SanadConnectionConfig(rawAddress = cleaned, scheme = schemeEnum)
            val explicitPort = uri.port
            val resolvedPort = when {
                explicitPort in 1..65535 -> explicitPort
                explicitPort == -1 && schemeEnum == SanadRelayScheme.SANAD_TCP -> DEFAULT_SANAD_PORT
                explicitPort == -1 && schemeEnum == SanadRelayScheme.HTTP -> 80
                explicitPort == -1 && schemeEnum == SanadRelayScheme.HTTPS -> 443
                else -> return SanadConnectionConfig(rawAddress = cleaned, scheme = schemeEnum)
            }
            val canonical = when (schemeEnum) {
                SanadRelayScheme.SANAD_TCP -> "sanad://$parsedHost:$resolvedPort"
                SanadRelayScheme.HTTPS -> if (resolvedPort == 443) "https://$parsedHost" else "https://$parsedHost:$resolvedPort"
                SanadRelayScheme.HTTP -> if (resolvedPort == 80) "http://$parsedHost" else "http://$parsedHost:$resolvedPort"
            }
            return SanadConnectionConfig(
                rawAddress = canonical,
                scheme = schemeEnum,
                host = parsedHost,
                port = resolvedPort
            )
        }

        fun parse(
            rawAddress: String,
            privateNumber: String = "",
            password: String = "",
            referenceGateway: String = "",
            clusterCode: String = DEFAULT_CLUSTER_CODE,
            failoverEndpoints: List<String> = emptyList(),
            clientDeviceFingerprint: String = "",
            strictApprovedRelayOnly: Boolean = true,
            expectedGatewayIp: String = ""
        ): SanadConnectionConfig {
            val cleaned = rawAddress.trim().trimEnd('/')
            val cleanNumber = privateNumber.trim()
            val cleanPassword = password.trim()
            val cleanCluster = clusterCode.trim().ifBlank { DEFAULT_CLUSTER_CODE }
            var cleanGateway = normalizeGatewayIp(referenceGateway)
            var cleanExpectedGateway = normalizeGatewayIp(expectedGatewayIp)
            var cleanStrict = strictApprovedRelayOnly
            val cleanFailovers = LinkedHashSet<String>()
            failoverEndpoints.forEach { raw ->
                val ep = parseSingleEndpoint(raw)
                if (ep.isConfigured) cleanFailovers.add(ep.normalizedEndpoint)
            }

            if (cleaned.isEmpty() || cleaned.any { it.isWhitespace() }) {
                return SanadConnectionConfig(
                    rawAddress = "",
                    privateNumber = cleanNumber,
                    password = cleanPassword,
                    referenceGateway = cleanGateway,
                    clusterCode = cleanCluster,
                    failoverEndpoints = cleanFailovers.toList(),
                    clientDeviceFingerprint = clientDeviceFingerprint.trim(),
                    strictApprovedRelayOnly = cleanStrict,
                    expectedGatewayIp = cleanExpectedGateway
                )
            }

            val withScheme = if (cleaned.contains("://")) {
                cleaned
            } else {
                "sanad://$cleaned"
            }

            val uri = runCatching { URI(withScheme) }.getOrNull()
                ?: return SanadConnectionConfig(
                    rawAddress = cleaned,
                    privateNumber = cleanNumber,
                    password = cleanPassword,
                    referenceGateway = cleanGateway,
                    clusterCode = cleanCluster,
                    failoverEndpoints = cleanFailovers.toList(),
                    clientDeviceFingerprint = clientDeviceFingerprint.trim(),
                    strictApprovedRelayOnly = cleanStrict,
                    expectedGatewayIp = cleanExpectedGateway
                )

            val schemeEnum = when (uri.scheme?.lowercase()) {
                "sanad" -> SanadRelayScheme.SANAD_TCP
                "http" -> SanadRelayScheme.HTTP
                "https" -> SanadRelayScheme.HTTPS
                else -> return SanadConnectionConfig(
                    rawAddress = cleaned,
                    privateNumber = cleanNumber,
                    password = cleanPassword,
                    referenceGateway = cleanGateway,
                    clusterCode = cleanCluster,
                    failoverEndpoints = cleanFailovers.toList(),
                    clientDeviceFingerprint = clientDeviceFingerprint.trim(),
                    strictApprovedRelayOnly = cleanStrict,
                    expectedGatewayIp = cleanExpectedGateway
                )
            }

            val parsedHost = uri.host?.trim().orEmpty()
            if (parsedHost.isEmpty()) {
                return SanadConnectionConfig(
                    rawAddress = cleaned,
                    scheme = schemeEnum,
                    privateNumber = cleanNumber,
                    password = cleanPassword,
                    referenceGateway = cleanGateway,
                    clusterCode = cleanCluster,
                    failoverEndpoints = cleanFailovers.toList(),
                    clientDeviceFingerprint = clientDeviceFingerprint.trim(),
                    strictApprovedRelayOnly = cleanStrict,
                    expectedGatewayIp = cleanExpectedGateway
                )
            }

            val explicitPort = uri.port
            val resolvedPort = when {
                explicitPort in 1..65535 -> explicitPort
                explicitPort == -1 && schemeEnum == SanadRelayScheme.SANAD_TCP -> DEFAULT_SANAD_PORT
                explicitPort == -1 && schemeEnum == SanadRelayScheme.HTTP -> 80
                explicitPort == -1 && schemeEnum == SanadRelayScheme.HTTPS -> 443
                else -> return SanadConnectionConfig(
                    rawAddress = cleaned,
                    scheme = schemeEnum,
                    privateNumber = cleanNumber,
                    password = cleanPassword,
                    referenceGateway = cleanGateway,
                    clusterCode = cleanCluster,
                    failoverEndpoints = cleanFailovers.toList(),
                    clientDeviceFingerprint = clientDeviceFingerprint.trim(),
                    strictApprovedRelayOnly = cleanStrict,
                    expectedGatewayIp = cleanExpectedGateway
                )
            }

            // Extract optional query parameters like:
            // sanad://192.168.19.1:45465?num=101&pass=secret&gw=192.168.19.1&failover=sanad://192.168.19.1:45466
            var resolvedNumber = cleanNumber
            var resolvedPassword = cleanPassword
            var resolvedCluster = cleanCluster
            val query = uri.rawQuery.orEmpty()
            if (query.isNotBlank()) {
                query.split('&').forEach { pair ->
                    val idx = pair.indexOf('=')
                    if (idx > 0) {
                        val k = decodeQueryComponent(pair.substring(0, idx)).lowercase()
                        val v = decodeQueryComponent(pair.substring(idx + 1)).trim()
                        if (v.isNotEmpty()) {
                            when (k) {
                                "gw", "gateway", "refgw", "referencegateway" -> {
                                    val normalized = normalizeGatewayIp(v)
                                    if (cleanGateway.isBlank() && normalized.isNotBlank()) {
                                        cleanGateway = normalized
                                    }
                                }
                                "expectedgw", "expectedgateway", "expectedgatewayip" -> {
                                    val normalized = normalizeGatewayIp(v)
                                    if (cleanExpectedGateway.isBlank() && normalized.isNotBlank()) {
                                        cleanExpectedGateway = normalized
                                    }
                                }
                                "num", "number", "privatenumber", "private_number", "id" -> {
                                    if (resolvedNumber.isBlank()) resolvedNumber = v
                                }
                                "pass", "password", "pwd", "secret" -> {
                                    if (resolvedPassword.isBlank()) resolvedPassword = v
                                }
                                "cluster", "clustercode", "cluster_code" -> {
                                    if (clusterCode == DEFAULT_CLUSTER_CODE) resolvedCluster = v
                                }
                                "failover", "fallback", "backups", "backup", "alt" -> {
                                    parseFailoverList(v).forEach { cleanFailovers.add(it) }
                                }
                                "strict", "strictapprovedrelayonly", "strict_approved_only" -> {
                                    cleanStrict = parseBooleanFlag(v, cleanStrict)
                                }
                            }
                        }
                    }
                }
            }

            if (cleanGateway.isBlank() && HybridNetworkPolicy.isStrictLocalLanIpv4(parsedHost)) {
                cleanGateway = parsedHost
            }

            val canonicalEndpoint = when (schemeEnum) {
                SanadRelayScheme.SANAD_TCP -> "sanad://$parsedHost:$resolvedPort"
                SanadRelayScheme.HTTPS -> if (resolvedPort == 443) "https://$parsedHost" else "https://$parsedHost:$resolvedPort"
                SanadRelayScheme.HTTP -> if (resolvedPort == 80) "http://$parsedHost" else "http://$parsedHost:$resolvedPort"
            }
            cleanFailovers.remove(canonicalEndpoint)

            return SanadConnectionConfig(
                rawAddress = canonicalEndpoint,
                scheme = schemeEnum,
                host = parsedHost,
                port = resolvedPort,
                privateNumber = resolvedNumber,
                password = resolvedPassword,
                referenceGateway = cleanGateway,
                clusterCode = resolvedCluster,
                failoverEndpoints = cleanFailovers.toList(),
                clientDeviceFingerprint = clientDeviceFingerprint.trim(),
                strictApprovedRelayOnly = cleanStrict,
                expectedGatewayIp = cleanExpectedGateway
            )
        }

        /**
         * Parses a Quick-Link / QR payload into a [SanadConnectionConfig].
         * Supports:
         * 1. JSON QR payloads (from «وسيط سند» server QR dialog)
         * 2. Direct URI (`sanad://...`, `http://...`, `https://...`) with optional query params
         * 3. Multi-line Arabic/English share snippets containing the URI, private number, password,
         *    failover links, gateway IP, and cluster code.
         */
        fun parseQuickLinkPayload(
            rawText: String,
            existingFingerprint: String = ""
        ): SanadConnectionConfig? {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) return null

            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                parseJsonQuickLink(trimmed, existingFingerprint)?.let { return it }
            }

            val directParsed = parse(
                rawAddress = trimmed,
                clientDeviceFingerprint = existingFingerprint
            )
            if (directParsed.isConfigured) {
                return directParsed
            }

            // Multi-line text snippet extraction
            val endpointMatches = ENDPOINT_TOKEN_REGEX.findAll(trimmed)
                .map { it.value.trim().trimEnd('.', ',', ';', ')') }
                .toList()
            val primaryRaw = endpointMatches.firstOrNull() ?: return null
            val extraFailovers = LinkedHashSet<String>()
            endpointMatches.drop(1).forEach { extraFailovers.add(it) }

            var privateNumber = ""
            var password = ""
            var referenceGateway = ""
            var expectedGateway = ""
            var clusterCode = DEFAULT_CLUSTER_CODE
            var strictApproved = true

            trimmed.lineSequence().forEach { line ->
                val clean = line.trim()
                val separatorIdx = when {
                    clean.contains(':') && !clean.startsWith("sanad:", true) &&
                        !clean.startsWith("http:", true) && !clean.startsWith("https:", true) -> clean.indexOf(':')
                    clean.contains('=') -> clean.indexOf('=')
                    else -> -1
                }
                if (separatorIdx <= 0) return@forEach
                val key = clean.substring(0, separatorIdx).trim().lowercase()
                val value = clean.substring(separatorIdx + 1).trim()
                if (value.isEmpty()) return@forEach
                when {
                    key.contains("private") || key.contains("number") ||
                        key.contains("الرقم الخاص") || key == "الرقم" || key == "رقم" -> {
                        if (privateNumber.isBlank()) privateNumber = value
                    }
                    key.contains("password") || key.contains("pass") || key.contains("pwd") ||
                        key.contains("كلمة المرور") || key.contains("الرمز") -> {
                        if (password.isBlank()) password = value
                    }
                    key.contains("expected") || key.contains("البوابة المتوقعة") -> {
                        val norm = normalizeGatewayIp(value)
                        if (norm.isNotBlank()) expectedGateway = norm
                    }
                    key.contains("gateway") || key.contains("gw") || key.contains("البوابة") -> {
                        val norm = normalizeGatewayIp(value)
                        if (norm.isNotBlank()) referenceGateway = norm
                    }
                    key.contains("cluster") || key.contains("المجموعة") || key.contains("الرمز الشبكي") -> {
                        clusterCode = value
                    }
                    key.contains("failover") || key.contains("fallback") ||
                        key.contains("بديل") || key.contains("احتياط") -> {
                        parseFailoverList(value).forEach { extraFailovers.add(it) }
                    }
                    key.contains("strict") || key.contains("معتمد فقط") -> {
                        strictApproved = parseBooleanFlag(value, strictApproved)
                    }
                }
            }

            val parsed = parse(
                rawAddress = primaryRaw,
                privateNumber = privateNumber,
                password = password,
                referenceGateway = referenceGateway,
                clusterCode = clusterCode,
                failoverEndpoints = extraFailovers.toList(),
                clientDeviceFingerprint = existingFingerprint,
                strictApprovedRelayOnly = strictApproved,
                expectedGatewayIp = expectedGateway
            )
            return parsed.takeIf { it.isConfigured }
        }

        private fun parseJsonQuickLink(
            rawJson: String,
            existingFingerprint: String
        ): SanadConnectionConfig? {
            val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val endpoint = obj.optString("endpoint")
                .ifBlank { obj.optString("url") }
                .ifBlank { obj.optString("serverUrl") }
                .ifBlank { obj.optString("address") }
                .ifBlank {
                    val host = obj.optString("host").trim()
                    val port = obj.optInt("port", DEFAULT_SANAD_PORT)
                    if (host.isNotBlank()) "sanad://$host:$port" else ""
                }
                .trim()
            if (endpoint.isEmpty()) return null

            val failovers = LinkedHashSet<String>()
            val arrayField = obj.optJSONArray("failoverEndpoints")
                ?: obj.optJSONArray("failovers")
                ?: obj.optJSONArray("fallbackEndpoints")
                ?: obj.optJSONArray("backupEndpoints")
                ?: obj.optJSONArray("endpoints")
            if (arrayField != null) {
                readStringArray(arrayField).forEach { failovers.add(it) }
            }
            val stringFailover = obj.optString("failover")
                .ifBlank { obj.optString("failoverEndpointsRaw") }
                .ifBlank { obj.optString("fallback") }
            if (stringFailover.isNotBlank()) {
                parseFailoverList(stringFailover).forEach { failovers.add(it) }
            }

            val privateNumber = obj.optString("privateNumber")
                .ifBlank { obj.optString("number") }
                .ifBlank { obj.optString("num") }
                .trim()
            val password = obj.optString("password")
                .ifBlank { obj.optString("pass") }
                .ifBlank { obj.optString("secret") }
                .trim()
            val refGateway = obj.optString("referenceGateway")
                .ifBlank { obj.optString("gateway") }
                .ifBlank { obj.optString("gw") }
                .trim()
            val expectedGateway = obj.optString("expectedGatewayIp")
                .ifBlank { obj.optString("expectedGateway") }
                .trim()
            val clusterCode = obj.optString("clusterCode")
                .ifBlank { obj.optString("cluster") }
                .ifBlank { DEFAULT_CLUSTER_CODE }
                .trim()
            val strictApproved = when {
                obj.has("strictApprovedRelayOnly") -> obj.optBoolean("strictApprovedRelayOnly", true)
                obj.has("strict") -> obj.optBoolean("strict", true)
                else -> true
            }

            val parsed = parse(
                rawAddress = endpoint,
                privateNumber = privateNumber,
                password = password,
                referenceGateway = refGateway,
                clusterCode = clusterCode,
                failoverEndpoints = failovers.toList(),
                clientDeviceFingerprint = existingFingerprint,
                strictApprovedRelayOnly = strictApproved,
                expectedGatewayIp = expectedGateway
            )
            return parsed.takeIf { it.isConfigured }
        }

        private fun readStringArray(arr: JSONArray): List<String> = buildList {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i).trim()
                if (value.isNotEmpty()) add(value)
            }
        }

        private fun decodeQueryComponent(raw: String): String =
            runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

        private fun parseBooleanFlag(raw: String, fallback: Boolean): Boolean = when (raw.trim().lowercase()) {
            "1", "true", "yes", "on", "نعم" -> true
            "0", "false", "no", "off", "لا" -> false
            else -> fallback
        }

        fun validateInput(rawAddress: String): String? {
            val trimmed = rawAddress.trim()
            if (trimmed.isEmpty()) return null
            val parsed = parse(trimmed)
            return if (!parsed.isConfigured) {
                "يرجى إدخال رابط أو عنوان صحيح مثل sanad://192.168.19.1:45465 أو http(s)://..."
            } else {
                null
            }
        }
    }
}
