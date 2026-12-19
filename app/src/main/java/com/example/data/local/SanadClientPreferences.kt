package com.example.data.local

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.data.network.SanadConnectionConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.UUID

/**
 * Persistent store for «وسيط سند» client connection parameters
 * (server link/address, failover endpoints, private number, password,
 * expected/reference gateway, cluster code, strict approved relay flag, and device lock fingerprint).
 */
class SanadClientPreferences(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<SanadConnectionConfig> = _config.asStateFlow()

    private fun loadConfig(): SanadConnectionConfig {
        val address = prefs.getString(KEY_SERVER_ADDRESS, "").orEmpty()
        val privateNumber = prefs.getString(KEY_PRIVATE_NUMBER, "").orEmpty()
        val password = prefs.getString(KEY_RELAY_PASSWORD, "").orEmpty()
        val referenceGateway = prefs.getString(KEY_REFERENCE_GATEWAY, "").orEmpty()
        val expectedGatewayIp = prefs.getString(KEY_EXPECTED_GATEWAY_IP, "").orEmpty()
        val failoverRaw = prefs.getString(KEY_FAILOVER_ENDPOINTS, "").orEmpty()
        val strictApproved = prefs.getBoolean(KEY_STRICT_APPROVED_ONLY, true)
        val fingerprint = prefs.getString(KEY_CLIENT_FINGERPRINT, "").orEmpty()
        val clusterCode = prefs.getString(KEY_CLUSTER_CODE, SanadConnectionConfig.DEFAULT_CLUSTER_CODE)
            ?.trim()?.ifBlank { SanadConnectionConfig.DEFAULT_CLUSTER_CODE }
            ?: SanadConnectionConfig.DEFAULT_CLUSTER_CODE
        return SanadConnectionConfig.parse(
            rawAddress = address,
            privateNumber = privateNumber,
            password = password,
            referenceGateway = referenceGateway,
            clusterCode = clusterCode,
            failoverEndpoints = SanadConnectionConfig.parseFailoverList(failoverRaw),
            clientDeviceFingerprint = fingerprint,
            strictApprovedRelayOnly = strictApproved,
            expectedGatewayIp = expectedGatewayIp
        )
    }

    /**
     * Returns a stable SHA-256 device fingerprint sent to «وسيط سند» to support server Device Lock.
     */
    fun getOrCreateDeviceFingerprint(seedDeviceId: String = ""): String {
        val existing = prefs.getString(KEY_CLIENT_FINGERPRINT, "")?.trim().orEmpty()
        if (existing.length >= 16) return existing

        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.trim().orEmpty()
        val seed = buildString {
            append(seedDeviceId.ifBlank { androidId.ifBlank { UUID.randomUUID().toString() } })
            append('|')
            append(Build.MANUFACTURER.orEmpty())
            append('|')
            append(Build.MODEL.orEmpty())
            append('|')
            append(Build.BRAND.orEmpty())
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
        prefs.edit().putString(KEY_CLIENT_FINGERPRINT, hex).apply()
        _config.value = _config.value.copy(clientDeviceFingerprint = hex)
        return hex
    }

    fun saveConfig(
        rawAddress: String,
        privateNumber: String,
        password: String,
        referenceGateway: String = _config.value.referenceGateway,
        clusterCode: String = _config.value.clusterCode,
        failoverEndpoints: List<String> = _config.value.failoverEndpoints,
        expectedGatewayIp: String = _config.value.expectedGatewayIp,
        strictApprovedRelayOnly: Boolean = _config.value.strictApprovedRelayOnly,
        clientDeviceFingerprint: String = _config.value.clientDeviceFingerprint
    ): SanadConnectionConfig {
        val resolvedFingerprint = clientDeviceFingerprint.trim().ifBlank { getOrCreateDeviceFingerprint() }
        val parsed = SanadConnectionConfig.parse(
            rawAddress = rawAddress,
            privateNumber = privateNumber,
            password = password,
            referenceGateway = referenceGateway,
            clusterCode = clusterCode,
            failoverEndpoints = failoverEndpoints,
            clientDeviceFingerprint = resolvedFingerprint,
            strictApprovedRelayOnly = strictApprovedRelayOnly,
            expectedGatewayIp = expectedGatewayIp
        )
        val storedAddress = if (parsed.isConfigured) parsed.normalizedEndpoint else rawAddress.trim()
        val storedFailovers = parsed.failoverRawString
        prefs.edit()
            .putString(KEY_SERVER_ADDRESS, storedAddress)
            .putString(KEY_PRIVATE_NUMBER, parsed.privateNumber)
            .putString(KEY_RELAY_PASSWORD, parsed.password)
            .putString(KEY_REFERENCE_GATEWAY, parsed.referenceGateway)
            .putString(KEY_EXPECTED_GATEWAY_IP, parsed.expectedGatewayIp)
            .putString(KEY_CLUSTER_CODE, parsed.clusterCode)
            .putString(KEY_FAILOVER_ENDPOINTS, storedFailovers)
            .putBoolean(KEY_STRICT_APPROVED_ONLY, parsed.strictApprovedRelayOnly)
            .putString(KEY_CLIENT_FINGERPRINT, resolvedFingerprint)
            .apply()
        val updated = parsed.copy(rawAddress = storedAddress, clientDeviceFingerprint = resolvedFingerprint)
        _config.value = updated
        return updated
    }

    fun applyQuickLink(rawText: String, seedDeviceId: String = ""): SanadConnectionConfig? {
        val fingerprint = getOrCreateDeviceFingerprint(seedDeviceId)
        val parsed = SanadConnectionConfig.parseQuickLinkPayload(rawText, existingFingerprint = fingerprint)
            ?: return null
        val current = _config.value
        return saveConfig(
            rawAddress = parsed.normalizedEndpoint,
            privateNumber = parsed.privateNumber.ifBlank { current.privateNumber },
            password = parsed.password.ifBlank { current.password },
            referenceGateway = parsed.referenceGateway.ifBlank { current.referenceGateway },
            clusterCode = parsed.clusterCode.ifBlank { current.clusterCode },
            failoverEndpoints = parsed.failoverEndpoints.ifEmpty { current.failoverEndpoints },
            expectedGatewayIp = parsed.expectedGatewayIp.ifBlank { current.expectedGatewayIp },
            strictApprovedRelayOnly = parsed.strictApprovedRelayOnly,
            clientDeviceFingerprint = fingerprint
        )
    }

    fun updateReferenceGateway(gatewayIp: String) {
        val clean = SanadConnectionConfig.normalizeGatewayIp(gatewayIp)
        if (clean.isEmpty() || clean == _config.value.referenceGateway) return
        prefs.edit().putString(KEY_REFERENCE_GATEWAY, clean).apply()
        _config.value = _config.value.copy(referenceGateway = clean)
    }

    fun clearCredentials() {
        prefs.edit()
            .remove(KEY_PRIVATE_NUMBER)
            .remove(KEY_RELAY_PASSWORD)
            .apply()
        _config.value = _config.value.copy(privateNumber = "", password = "")
    }

    companion object {
        private const val PREFS_NAME = "sanad_relay_client_prefs"
        private const val KEY_SERVER_ADDRESS = "relay_server_address"
        private const val KEY_PRIVATE_NUMBER = "relay_private_number"
        private const val KEY_RELAY_PASSWORD = "relay_password"
        private const val KEY_REFERENCE_GATEWAY = "relay_reference_gateway"
        private const val KEY_EXPECTED_GATEWAY_IP = "relay_expected_gateway_ip"
        private const val KEY_CLUSTER_CODE = "relay_cluster_code"
        private const val KEY_FAILOVER_ENDPOINTS = "relay_failover_endpoints"
        private const val KEY_STRICT_APPROVED_ONLY = "relay_strict_approved_only"
        private const val KEY_CLIENT_FINGERPRINT = "relay_client_fingerprint"
    }
}
