package com.example.data.local

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.data.network.SanadConnectionConfig
import com.example.ui.theme.AvatarPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import kotlin.math.abs

data class LocalIdentity(
    val deviceId: String,
    val deviceName: String,
    val avatarColor: Int,
    val avatarIconKey: String = "DEFAULT"
)

data class AppSettings(
    val isDarkMode: Boolean = true,
    val fontSize: String = "normal", // "small", "normal", "large"
    val isBoldFont: Boolean = false,
    val chatWallpaperId: String = "doodle_classic",
    val chatWallpaperPath: String? = null,
    val homeWallpaperId: String = "emerald_mesh",
    val homeWallpaperPath: String? = null,
    val hideNotificationPreviews: Boolean = false,
    val hybridNetworkEnabled: Boolean = true,
    val hybridServerUrl: String = "",
    val hybridClusterCode: String = "SANAD-NET-1",
    val relayPrivateNumber: String = "",
    val relayPassword: String = "",
    val relayReferenceGateway: String = "",
    val relayFailoverEndpoints: String = "",
    val relayExpectedGatewayIp: String = "",
    val relayStrictApprovedOnly: Boolean = true,
    val relayClientFingerprint: String = "",
    val mediaQualityMode: String = "high", // "high", "balanced"
    val statusDurationHours: Int = 24, // 12, 24, 48
    val maxVideoDurationSeconds: Int = 60,
    val connectionAcceleratorEnabled: Boolean = true,
    val acceleratorLevel: String = "turbo", // "turbo", "balanced", "standard"
    val customCallToneEnabled: Boolean = false,
    val customCallToneSourceMode: String = "generated", // "generated", "imported"
    val customCallTonePreset: String = "classic_ring",
    val customCallTonePitchHz: Int = 587,
    val customCallToneTempoBpm: Int = 116,
    val customCallToneName: String = "رنين كلاسيكي متناغم",
    val customCallTonePath: String? = null,
    val customCallToneImportedPath: String? = null,
    val customCallToneImportedName: String? = null,
    val customMessageToneEnabled: Boolean = false,
    val customMessageToneSourceMode: String = "generated", // "generated", "imported"
    val customMessageTonePreset: String = "soft_drop",
    val customMessageTonePitchHz: Int = 740,
    val customMessageToneTempoBpm: Int = 124,
    val customMessageToneRepeat: Int = 1,
    val customMessageToneName: String = "قطرة ناعمة",
    val customMessageTonePath: String? = null,
    val customMessageToneImportedPath: String? = null,
    val customMessageToneImportedName: String? = null
)

class IdentityPreferences(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val sanadClientPreferences = SanadClientPreferences(context)
    val policyCache = PolicyCache(context)

    val featurePolicy: StateFlow<SanadFeaturePolicy> = policyCache.policy

    private val _identity = MutableStateFlow(loadOrInitIdentity())
    val identity: StateFlow<LocalIdentity> = _identity.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _pinnedChatIds = MutableStateFlow(
        prefs.getStringSet(KEY_PINNED_CHATS, emptySet())?.toSet() ?: emptySet()
    )
    val pinnedChatIds: StateFlow<Set<String>> = _pinnedChatIds.asStateFlow()

    private val _blockedPeerIds = MutableStateFlow(
        prefs.getStringSet(KEY_BLOCKED_PEERS, emptySet())?.toSet() ?: emptySet()
    )
    val blockedPeerIds: StateFlow<Set<String>> = _blockedPeerIds.asStateFlow()

    private val _closeFriendsIds = MutableStateFlow(
        prefs.getStringSet(KEY_CLOSE_FRIENDS, emptySet())?.toSet() ?: emptySet()
    )
    val closeFriendsIds: StateFlow<Set<String>> = _closeFriendsIds.asStateFlow()

    private val _orgPolicyAccepted = MutableStateFlow(
        prefs.getBoolean(KEY_ORG_POLICY_ACCEPTED, false)
    )
    val orgPolicyAccepted: StateFlow<Boolean> = _orgPolicyAccepted.asStateFlow()

    private fun loadOrInitIdentity(): LocalIdentity {
        var deviceName = prefs.getString(KEY_DEVICE_NAME, null)
        if (deviceName.isNullOrBlank()) {
            deviceName = resolveSystemDeviceName()
            prefs.edit().putString(KEY_DEVICE_NAME, deviceName).apply()
        }

        var deviceId = prefs.getString(KEY_DEVICE_ID, null)
        if (deviceId.isNullOrBlank()) {
            val androidId = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            }.getOrNull()?.trim()

            deviceId = if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") {
                "dev_$androidId"
            } else {
                "dev_" + abs(deviceName.hashCode()).toString(16) + "_" + UUID.randomUUID().toString().take(6)
            }
            prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
        }

        val defaultColor = colorForDeviceName(deviceName)
        val avatarColor = if (prefs.contains(KEY_AVATAR_COLOR)) {
            prefs.getInt(KEY_AVATAR_COLOR, defaultColor)
        } else {
            prefs.edit().putInt(KEY_AVATAR_COLOR, defaultColor).apply()
            defaultColor
        }

        val avatarIconKey = prefs.getString(KEY_AVATAR_ICON, "DEFAULT") ?: "DEFAULT"

        return LocalIdentity(
            deviceId = deviceId,
            deviceName = deviceName,
            avatarColor = avatarColor,
            avatarIconKey = avatarIconKey
        )
    }

    private fun loadSettings(): AppSettings {
        val isDark = prefs.getBoolean(KEY_IS_DARK_MODE, true)
        val fSize = prefs.getString(KEY_FONT_SIZE, "normal") ?: "normal"
        val isBold = prefs.getBoolean(KEY_IS_BOLD_FONT, false)
        val wallpaperId = prefs.getString(KEY_CHAT_WALLPAPER_ID, "doodle_classic") ?: "doodle_classic"
        val wallpaperPath = prefs.getString(KEY_CHAT_WALLPAPER_PATH, null)
        val homeWallpaperId = prefs.getString(KEY_HOME_WALLPAPER_ID, "emerald_mesh") ?: "emerald_mesh"
        val homeWallpaperPath = prefs.getString(KEY_HOME_WALLPAPER_PATH, null)
        val hidePreviews = prefs.getBoolean(KEY_HIDE_NOTIFICATION_PREVIEWS, false)
        val hybridEnabled = prefs.getBoolean(KEY_HYBRID_NETWORK_ENABLED, true)
        val clientCfg = sanadClientPreferences.config.value
        val hybridServerUrl = prefs.getString(KEY_HYBRID_SERVER_URL, "")?.trim().orEmpty()
            .ifBlank { clientCfg.normalizedEndpoint }
        val hybridClusterCode = prefs.getString(KEY_HYBRID_CLUSTER_CODE, "SANAD-NET-1")
            ?.trim()?.ifBlank { clientCfg.clusterCode.ifBlank { "SANAD-NET-1" } }
            ?: "SANAD-NET-1"
        val relayPrivateNumber = prefs.getString(KEY_RELAY_PRIVATE_NUMBER, "")?.trim().orEmpty()
            .ifBlank { clientCfg.privateNumber }
        val relayPassword = prefs.getString(KEY_RELAY_PASSWORD, "").orEmpty()
            .ifBlank { clientCfg.password }
        val relayReferenceGateway = prefs.getString(KEY_RELAY_REFERENCE_GATEWAY, "")?.trim().orEmpty()
            .ifBlank { clientCfg.referenceGateway }
        val relayFailoverEndpoints = prefs.getString(KEY_RELAY_FAILOVER_ENDPOINTS, "")?.trim().orEmpty()
            .ifBlank { clientCfg.failoverRawString }
        val relayExpectedGatewayIp = prefs.getString(KEY_RELAY_EXPECTED_GATEWAY_IP, "")?.trim().orEmpty()
            .ifBlank { clientCfg.expectedGatewayIp }
        val relayStrictApprovedOnly = if (prefs.contains(KEY_RELAY_STRICT_APPROVED_ONLY)) {
            prefs.getBoolean(KEY_RELAY_STRICT_APPROVED_ONLY, true)
        } else {
            clientCfg.strictApprovedRelayOnly
        }
        val relayClientFingerprint = sanadClientPreferences.getOrCreateDeviceFingerprint(_identity.value.deviceId)
        val mediaQuality = prefs.getString(KEY_MEDIA_QUALITY_MODE, "high") ?: "high"
        val statusHours = prefs.getInt(KEY_STATUS_DURATION_HOURS, 24).coerceIn(12, 48)
        val maxVideoSecs = prefs.getInt(KEY_MAX_VIDEO_DURATION_SECONDS, 60).coerceIn(15, 60)
        val accelEnabled = prefs.getBoolean(KEY_CONNECTION_ACCELERATOR_ENABLED, true)
        val accelLevel = prefs.getString(KEY_ACCELERATOR_LEVEL, "turbo") ?: "turbo"
        val callToneEnabled = prefs.getBoolean(KEY_CUSTOM_CALL_TONE_ENABLED, false)
        val callToneSource = prefs.getString(KEY_CUSTOM_CALL_TONE_SOURCE_MODE, "generated") ?: "generated"
        val callTonePreset = prefs.getString(KEY_CUSTOM_CALL_TONE_PRESET, "classic_ring") ?: "classic_ring"
        val callTonePitch = prefs.getInt(KEY_CUSTOM_CALL_TONE_PITCH, 587).coerceIn(330, 1100)
        val callToneTempo = prefs.getInt(KEY_CUSTOM_CALL_TONE_TEMPO, 116).coerceIn(70, 180)
        val callToneName = prefs.getString(KEY_CUSTOM_CALL_TONE_NAME, "رنين كلاسيكي متناغم") ?: "رنين كلاسيكي متناغم"
        val callTonePath = prefs.getString(KEY_CUSTOM_CALL_TONE_PATH, null)
        val callToneImportedPath = prefs.getString(KEY_CUSTOM_CALL_TONE_IMPORTED_PATH, null)
        val callToneImportedName = prefs.getString(KEY_CUSTOM_CALL_TONE_IMPORTED_NAME, null)
        val msgToneEnabled = prefs.getBoolean(KEY_CUSTOM_MSG_TONE_ENABLED, false)
        val msgToneSource = prefs.getString(KEY_CUSTOM_MSG_TONE_SOURCE_MODE, "generated") ?: "generated"
        val msgTonePreset = prefs.getString(KEY_CUSTOM_MSG_TONE_PRESET, "soft_drop") ?: "soft_drop"
        val msgTonePitch = prefs.getInt(KEY_CUSTOM_MSG_TONE_PITCH, 740).coerceIn(330, 1100)
        val msgToneTempo = prefs.getInt(KEY_CUSTOM_MSG_TONE_TEMPO, 124).coerceIn(70, 180)
        val msgToneRepeat = prefs.getInt(KEY_CUSTOM_MSG_TONE_REPEAT, 1).coerceIn(1, 3)
        val msgToneName = prefs.getString(KEY_CUSTOM_MSG_TONE_NAME, "قطرة ناعمة") ?: "قطرة ناعمة"
        val msgTonePath = prefs.getString(KEY_CUSTOM_MSG_TONE_PATH, null)
        val msgToneImportedPath = prefs.getString(KEY_CUSTOM_MSG_TONE_IMPORTED_PATH, null)
        val msgToneImportedName = prefs.getString(KEY_CUSTOM_MSG_TONE_IMPORTED_NAME, null)
        return AppSettings(
            isDarkMode = isDark,
            fontSize = fSize,
            isBoldFont = isBold,
            chatWallpaperId = wallpaperId,
            chatWallpaperPath = wallpaperPath,
            homeWallpaperId = homeWallpaperId,
            homeWallpaperPath = homeWallpaperPath,
            hideNotificationPreviews = hidePreviews,
            hybridNetworkEnabled = hybridEnabled,
            hybridServerUrl = hybridServerUrl,
            hybridClusterCode = hybridClusterCode,
            relayPrivateNumber = relayPrivateNumber,
            relayPassword = relayPassword,
            relayReferenceGateway = relayReferenceGateway,
            relayFailoverEndpoints = relayFailoverEndpoints,
            relayExpectedGatewayIp = relayExpectedGatewayIp,
            relayStrictApprovedOnly = relayStrictApprovedOnly,
            relayClientFingerprint = relayClientFingerprint,
            mediaQualityMode = mediaQuality,
            statusDurationHours = statusHours,
            maxVideoDurationSeconds = maxVideoSecs,
            connectionAcceleratorEnabled = accelEnabled,
            acceleratorLevel = accelLevel,
            customCallToneEnabled = callToneEnabled,
            customCallToneSourceMode = callToneSource,
            customCallTonePreset = callTonePreset,
            customCallTonePitchHz = callTonePitch,
            customCallToneTempoBpm = callToneTempo,
            customCallToneName = callToneName,
            customCallTonePath = callTonePath,
            customCallToneImportedPath = callToneImportedPath,
            customCallToneImportedName = callToneImportedName,
            customMessageToneEnabled = msgToneEnabled,
            customMessageToneSourceMode = msgToneSource,
            customMessageTonePreset = msgTonePreset,
            customMessageTonePitchHz = msgTonePitch,
            customMessageToneTempoBpm = msgToneTempo,
            customMessageToneRepeat = msgToneRepeat,
            customMessageToneName = msgToneName,
            customMessageTonePath = msgTonePath,
            customMessageToneImportedPath = msgToneImportedPath,
            customMessageToneImportedName = msgToneImportedName
        )
    }

    fun updateDeviceName(newName: String) {
        val cleaned = newName.trim().ifBlank { resolveSystemDeviceName() }
        val newColor = if (!prefs.contains(KEY_AVATAR_COLOR)) {
            colorForDeviceName(cleaned)
        } else {
            _identity.value.avatarColor
        }
        prefs.edit()
            .putString(KEY_DEVICE_NAME, cleaned)
            .putInt(KEY_AVATAR_COLOR, newColor)
            .apply()
        _identity.value = _identity.value.copy(deviceName = cleaned, avatarColor = newColor)
    }

    fun updateAvatarColor(color: Int) {
        prefs.edit().putInt(KEY_AVATAR_COLOR, color).apply()
        _identity.value = _identity.value.copy(avatarColor = color)
    }

    fun updateAvatarIcon(iconKey: String) {
        prefs.edit().putString(KEY_AVATAR_ICON, iconKey).apply()
        _identity.value = _identity.value.copy(avatarIconKey = iconKey)
    }

    fun updateDarkMode(isDark: Boolean) {
        prefs.edit().putBoolean(KEY_IS_DARK_MODE, isDark).apply()
        _settings.value = _settings.value.copy(isDarkMode = isDark)
    }

    fun updateFontSize(size: String) {
        prefs.edit().putString(KEY_FONT_SIZE, size).apply()
        _settings.value = _settings.value.copy(fontSize = size)
    }

    fun updateBoldFont(isBold: Boolean) {
        prefs.edit().putBoolean(KEY_IS_BOLD_FONT, isBold).apply()
        _settings.value = _settings.value.copy(isBoldFont = isBold)
    }

    fun updateChatWallpaper(wallpaperId: String, customImagePath: String? = _settings.value.chatWallpaperPath) {
        val editor = prefs.edit().putString(KEY_CHAT_WALLPAPER_ID, wallpaperId)
        if (customImagePath != null) {
            editor.putString(KEY_CHAT_WALLPAPER_PATH, customImagePath)
        }
        editor.apply()
        _settings.value = _settings.value.copy(
            chatWallpaperId = wallpaperId,
            chatWallpaperPath = customImagePath ?: _settings.value.chatWallpaperPath
        )
    }

    fun updateHomeWallpaper(wallpaperId: String, customImagePath: String? = _settings.value.homeWallpaperPath) {
        val editor = prefs.edit().putString(KEY_HOME_WALLPAPER_ID, wallpaperId)
        if (customImagePath != null) {
            editor.putString(KEY_HOME_WALLPAPER_PATH, customImagePath)
        }
        editor.apply()
        _settings.value = _settings.value.copy(
            homeWallpaperId = wallpaperId,
            homeWallpaperPath = customImagePath ?: _settings.value.homeWallpaperPath
        )
    }

    fun updateHideNotificationPreviews(hide: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_NOTIFICATION_PREVIEWS, hide).apply()
        _settings.value = _settings.value.copy(hideNotificationPreviews = hide)
    }

    fun updateHybridNetworkEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HYBRID_NETWORK_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(hybridNetworkEnabled = enabled)
    }

    fun updateHybridServerConfig(
        serverUrl: String,
        clusterCode: String = _settings.value.hybridClusterCode,
        privateNumber: String = _settings.value.relayPrivateNumber,
        password: String = _settings.value.relayPassword,
        referenceGateway: String = _settings.value.relayReferenceGateway,
        failoverEndpoints: String = _settings.value.relayFailoverEndpoints,
        expectedGatewayIp: String = _settings.value.relayExpectedGatewayIp,
        strictApprovedRelayOnly: Boolean = _settings.value.relayStrictApprovedOnly
    ) {
        val fingerprint = sanadClientPreferences.getOrCreateDeviceFingerprint(_identity.value.deviceId)
        val saved = sanadClientPreferences.saveConfig(
            rawAddress = serverUrl,
            privateNumber = privateNumber,
            password = password,
            referenceGateway = referenceGateway,
            clusterCode = clusterCode,
            failoverEndpoints = SanadConnectionConfig.parseFailoverList(failoverEndpoints),
            expectedGatewayIp = expectedGatewayIp,
            strictApprovedRelayOnly = strictApprovedRelayOnly,
            clientDeviceFingerprint = fingerprint
        )
        val cleanUrl = if (saved.isConfigured) saved.normalizedEndpoint else serverUrl.trim().trimEnd('/')
        val cleanCluster = saved.clusterCode
        val cleanFailovers = saved.failoverRawString
        prefs.edit()
            .putString(KEY_HYBRID_SERVER_URL, cleanUrl)
            .putString(KEY_HYBRID_CLUSTER_CODE, cleanCluster)
            .putString(KEY_RELAY_PRIVATE_NUMBER, saved.privateNumber)
            .putString(KEY_RELAY_PASSWORD, saved.password)
            .putString(KEY_RELAY_REFERENCE_GATEWAY, saved.referenceGateway)
            .putString(KEY_RELAY_FAILOVER_ENDPOINTS, cleanFailovers)
            .putString(KEY_RELAY_EXPECTED_GATEWAY_IP, saved.expectedGatewayIp)
            .putBoolean(KEY_RELAY_STRICT_APPROVED_ONLY, saved.strictApprovedRelayOnly)
            .apply()
        _settings.value = _settings.value.copy(
            hybridServerUrl = cleanUrl,
            hybridClusterCode = cleanCluster,
            relayPrivateNumber = saved.privateNumber,
            relayPassword = saved.password,
            relayReferenceGateway = saved.referenceGateway,
            relayFailoverEndpoints = cleanFailovers,
            relayExpectedGatewayIp = saved.expectedGatewayIp,
            relayStrictApprovedOnly = saved.strictApprovedRelayOnly,
            relayClientFingerprint = fingerprint
        )
    }

    fun applyQuickLinkConfig(rawText: String): SanadConnectionConfig? {
        val saved = sanadClientPreferences.applyQuickLink(rawText, seedDeviceId = _identity.value.deviceId)
            ?: return null
        val cleanUrl = saved.normalizedEndpoint
        val cleanFailovers = saved.failoverRawString
        prefs.edit()
            .putString(KEY_HYBRID_SERVER_URL, cleanUrl)
            .putString(KEY_HYBRID_CLUSTER_CODE, saved.clusterCode)
            .putString(KEY_RELAY_PRIVATE_NUMBER, saved.privateNumber)
            .putString(KEY_RELAY_PASSWORD, saved.password)
            .putString(KEY_RELAY_REFERENCE_GATEWAY, saved.referenceGateway)
            .putString(KEY_RELAY_FAILOVER_ENDPOINTS, cleanFailovers)
            .putString(KEY_RELAY_EXPECTED_GATEWAY_IP, saved.expectedGatewayIp)
            .putBoolean(KEY_RELAY_STRICT_APPROVED_ONLY, saved.strictApprovedRelayOnly)
            .apply()
        _settings.value = _settings.value.copy(
            hybridServerUrl = cleanUrl,
            hybridClusterCode = saved.clusterCode,
            relayPrivateNumber = saved.privateNumber,
            relayPassword = saved.password,
            relayReferenceGateway = saved.referenceGateway,
            relayFailoverEndpoints = cleanFailovers,
            relayExpectedGatewayIp = saved.expectedGatewayIp,
            relayStrictApprovedOnly = saved.strictApprovedRelayOnly,
            relayClientFingerprint = saved.clientDeviceFingerprint
        )
        return saved
    }

    fun currentConnectionConfig(): SanadConnectionConfig {
        val s = _settings.value
        val fingerprint = s.relayClientFingerprint.ifBlank {
            sanadClientPreferences.getOrCreateDeviceFingerprint(_identity.value.deviceId)
        }
        return SanadConnectionConfig.parse(
            rawAddress = s.hybridServerUrl,
            privateNumber = s.relayPrivateNumber,
            password = s.relayPassword,
            referenceGateway = s.relayReferenceGateway,
            clusterCode = s.hybridClusterCode,
            failoverEndpoints = SanadConnectionConfig.parseFailoverList(s.relayFailoverEndpoints),
            clientDeviceFingerprint = fingerprint,
            strictApprovedRelayOnly = s.relayStrictApprovedOnly,
            expectedGatewayIp = s.relayExpectedGatewayIp
        )
    }

    fun updateMediaQualityMode(mode: String) {
        val clean = if (mode == "balanced") "balanced" else "high"
        prefs.edit().putString(KEY_MEDIA_QUALITY_MODE, clean).apply()
        _settings.value = _settings.value.copy(mediaQualityMode = clean)
    }

    fun updateStatusDurationHours(hours: Int) {
        val clean = when (hours) {
            12, 24, 48 -> hours
            else -> 24
        }
        prefs.edit().putInt(KEY_STATUS_DURATION_HOURS, clean).apply()
        _settings.value = _settings.value.copy(statusDurationHours = clean)
    }

    fun updateMaxVideoDurationSeconds(seconds: Int) {
        val clean = seconds.coerceIn(15, 60)
        prefs.edit().putInt(KEY_MAX_VIDEO_DURATION_SECONDS, clean).apply()
        _settings.value = _settings.value.copy(maxVideoDurationSeconds = clean)
    }

    fun updateConnectionAccelerator(enabled: Boolean, level: String) {
        val cleanLevel = when (level) {
            "turbo", "balanced", "standard" -> level
            else -> "turbo"
        }
        prefs.edit()
            .putBoolean(KEY_CONNECTION_ACCELERATOR_ENABLED, enabled)
            .putString(KEY_ACCELERATOR_LEVEL, cleanLevel)
            .apply()
        _settings.value = _settings.value.copy(
            connectionAcceleratorEnabled = enabled,
            acceleratorLevel = cleanLevel
        )
    }

    fun updateCustomCallTone(
        enabled: Boolean,
        sourceMode: String = _settings.value.customCallToneSourceMode,
        presetKey: String,
        pitchHz: Int,
        tempoBpm: Int,
        name: String,
        wavPath: String?,
        importedPath: String? = _settings.value.customCallToneImportedPath,
        importedName: String? = _settings.value.customCallToneImportedName
    ) {
        val cleanPitch = pitchHz.coerceIn(330, 1100)
        val cleanTempo = tempoBpm.coerceIn(70, 180)
        val cleanName = name.trim().ifBlank { "نغمة اتصال مخصصة" }
        val cleanSource = if (sourceMode == "imported" && !importedPath.isNullOrBlank()) "imported" else "generated"
        prefs.edit()
            .putBoolean(KEY_CUSTOM_CALL_TONE_ENABLED, enabled)
            .putString(KEY_CUSTOM_CALL_TONE_SOURCE_MODE, cleanSource)
            .putString(KEY_CUSTOM_CALL_TONE_PRESET, presetKey)
            .putInt(KEY_CUSTOM_CALL_TONE_PITCH, cleanPitch)
            .putInt(KEY_CUSTOM_CALL_TONE_TEMPO, cleanTempo)
            .putString(KEY_CUSTOM_CALL_TONE_NAME, cleanName)
            .putString(KEY_CUSTOM_CALL_TONE_PATH, wavPath)
            .putString(KEY_CUSTOM_CALL_TONE_IMPORTED_PATH, importedPath)
            .putString(KEY_CUSTOM_CALL_TONE_IMPORTED_NAME, importedName)
            .apply()
        _settings.value = _settings.value.copy(
            customCallToneEnabled = enabled,
            customCallToneSourceMode = cleanSource,
            customCallTonePreset = presetKey,
            customCallTonePitchHz = cleanPitch,
            customCallToneTempoBpm = cleanTempo,
            customCallToneName = cleanName,
            customCallTonePath = wavPath,
            customCallToneImportedPath = importedPath,
            customCallToneImportedName = importedName
        )
    }

    fun setCustomCallToneEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CUSTOM_CALL_TONE_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(customCallToneEnabled = enabled)
    }

    fun setCustomCallToneSourceMode(sourceMode: String, enabled: Boolean) {
        val cleanSource = if (sourceMode == "imported" && !_settings.value.customCallToneImportedPath.isNullOrBlank()) {
            "imported"
        } else {
            "generated"
        }
        prefs.edit()
            .putBoolean(KEY_CUSTOM_CALL_TONE_ENABLED, enabled)
            .putString(KEY_CUSTOM_CALL_TONE_SOURCE_MODE, cleanSource)
            .apply()
        _settings.value = _settings.value.copy(
            customCallToneEnabled = enabled,
            customCallToneSourceMode = cleanSource
        )
    }

    fun resetCustomCallTone() {
        prefs.edit()
            .putBoolean(KEY_CUSTOM_CALL_TONE_ENABLED, false)
            .putString(KEY_CUSTOM_CALL_TONE_SOURCE_MODE, "generated")
            .putString(KEY_CUSTOM_CALL_TONE_PRESET, "classic_ring")
            .putInt(KEY_CUSTOM_CALL_TONE_PITCH, 587)
            .putInt(KEY_CUSTOM_CALL_TONE_TEMPO, 116)
            .putString(KEY_CUSTOM_CALL_TONE_NAME, "رنين كلاسيكي متناغم")
            .remove(KEY_CUSTOM_CALL_TONE_PATH)
            .remove(KEY_CUSTOM_CALL_TONE_IMPORTED_PATH)
            .remove(KEY_CUSTOM_CALL_TONE_IMPORTED_NAME)
            .apply()
        _settings.value = _settings.value.copy(
            customCallToneEnabled = false,
            customCallToneSourceMode = "generated",
            customCallTonePreset = "classic_ring",
            customCallTonePitchHz = 587,
            customCallToneTempoBpm = 116,
            customCallToneName = "رنين كلاسيكي متناغم",
            customCallTonePath = null,
            customCallToneImportedPath = null,
            customCallToneImportedName = null
        )
    }

    fun updateCustomMessageTone(
        enabled: Boolean,
        sourceMode: String = _settings.value.customMessageToneSourceMode,
        presetKey: String,
        pitchHz: Int,
        tempoBpm: Int,
        repeatCount: Int,
        name: String,
        wavPath: String?,
        importedPath: String? = _settings.value.customMessageToneImportedPath,
        importedName: String? = _settings.value.customMessageToneImportedName
    ) {
        val cleanPitch = pitchHz.coerceIn(330, 1100)
        val cleanTempo = tempoBpm.coerceIn(70, 180)
        val cleanRepeat = repeatCount.coerceIn(1, 3)
        val cleanName = name.trim().ifBlank { "نغمة رسائل مخصصة" }
        val cleanSource = if (sourceMode == "imported" && !importedPath.isNullOrBlank()) "imported" else "generated"
        prefs.edit()
            .putBoolean(KEY_CUSTOM_MSG_TONE_ENABLED, enabled)
            .putString(KEY_CUSTOM_MSG_TONE_SOURCE_MODE, cleanSource)
            .putString(KEY_CUSTOM_MSG_TONE_PRESET, presetKey)
            .putInt(KEY_CUSTOM_MSG_TONE_PITCH, cleanPitch)
            .putInt(KEY_CUSTOM_MSG_TONE_TEMPO, cleanTempo)
            .putInt(KEY_CUSTOM_MSG_TONE_REPEAT, cleanRepeat)
            .putString(KEY_CUSTOM_MSG_TONE_NAME, cleanName)
            .putString(KEY_CUSTOM_MSG_TONE_PATH, wavPath)
            .putString(KEY_CUSTOM_MSG_TONE_IMPORTED_PATH, importedPath)
            .putString(KEY_CUSTOM_MSG_TONE_IMPORTED_NAME, importedName)
            .apply()
        _settings.value = _settings.value.copy(
            customMessageToneEnabled = enabled,
            customMessageToneSourceMode = cleanSource,
            customMessageTonePreset = presetKey,
            customMessageTonePitchHz = cleanPitch,
            customMessageToneTempoBpm = cleanTempo,
            customMessageToneRepeat = cleanRepeat,
            customMessageToneName = cleanName,
            customMessageTonePath = wavPath,
            customMessageToneImportedPath = importedPath,
            customMessageToneImportedName = importedName
        )
    }

    fun setCustomMessageToneEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CUSTOM_MSG_TONE_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(customMessageToneEnabled = enabled)
    }

    fun setCustomMessageToneSourceMode(sourceMode: String, enabled: Boolean) {
        val cleanSource = if (sourceMode == "imported" && !_settings.value.customMessageToneImportedPath.isNullOrBlank()) {
            "imported"
        } else {
            "generated"
        }
        prefs.edit()
            .putBoolean(KEY_CUSTOM_MSG_TONE_ENABLED, enabled)
            .putString(KEY_CUSTOM_MSG_TONE_SOURCE_MODE, cleanSource)
            .apply()
        _settings.value = _settings.value.copy(
            customMessageToneEnabled = enabled,
            customMessageToneSourceMode = cleanSource
        )
    }

    fun resetCustomMessageTone() {
        prefs.edit()
            .putBoolean(KEY_CUSTOM_MSG_TONE_ENABLED, false)
            .putString(KEY_CUSTOM_MSG_TONE_SOURCE_MODE, "generated")
            .putString(KEY_CUSTOM_MSG_TONE_PRESET, "soft_drop")
            .putInt(KEY_CUSTOM_MSG_TONE_PITCH, 740)
            .putInt(KEY_CUSTOM_MSG_TONE_TEMPO, 124)
            .putInt(KEY_CUSTOM_MSG_TONE_REPEAT, 1)
            .putString(KEY_CUSTOM_MSG_TONE_NAME, "قطرة ناعمة")
            .remove(KEY_CUSTOM_MSG_TONE_PATH)
            .remove(KEY_CUSTOM_MSG_TONE_IMPORTED_PATH)
            .remove(KEY_CUSTOM_MSG_TONE_IMPORTED_NAME)
            .apply()
        _settings.value = _settings.value.copy(
            customMessageToneEnabled = false,
            customMessageToneSourceMode = "generated",
            customMessageTonePreset = "soft_drop",
            customMessageTonePitchHz = 740,
            customMessageToneTempoBpm = 124,
            customMessageToneRepeat = 1,
            customMessageToneName = "قطرة ناعمة",
            customMessageTonePath = null,
            customMessageToneImportedPath = null,
            customMessageToneImportedName = null
        )
    }

    fun togglePinChat(chatId: String) {
        val current = _pinnedChatIds.value.toMutableSet()
        if (current.contains(chatId)) {
            current.remove(chatId)
        } else {
            current.add(chatId)
        }
        prefs.edit().putStringSet(KEY_PINNED_CHATS, current).apply()
        _pinnedChatIds.value = current
    }

    fun isChatPinned(chatId: String): Boolean = _pinnedChatIds.value.contains(chatId)

    fun toggleBlockPeer(peerId: String) {
        val current = _blockedPeerIds.value.toMutableSet()
        if (current.contains(peerId)) {
            current.remove(peerId)
        } else {
            current.add(peerId)
        }
        prefs.edit().putStringSet(KEY_BLOCKED_PEERS, current).apply()
        _blockedPeerIds.value = current
    }

    fun isPeerBlocked(peerId: String): Boolean = _blockedPeerIds.value.contains(peerId)

    fun updateCloseFriendsIds(ids: Set<String>) {
        val clean = ids.filter { it.isNotBlank() }.toSet()
        prefs.edit().putStringSet(KEY_CLOSE_FRIENDS, clean).apply()
        _closeFriendsIds.value = clean
    }

    fun resetToSystemDeviceName() {
        updateDeviceName(resolveSystemDeviceName())
    }

    fun acceptOrganizationPolicy() {
        prefs.edit()
            .putBoolean(KEY_ORG_POLICY_ACCEPTED, true)
            .putLong(KEY_ORG_POLICY_ACCEPTED_AT, System.currentTimeMillis())
            .apply()
        _orgPolicyAccepted.value = true
    }

    fun updateFeaturePolicy(policy: SanadFeaturePolicy) {
        policyCache.updatePolicy(policy)
    }

    fun applyFeaturePolicyJson(obj: org.json.JSONObject): SanadFeaturePolicy? =
        policyCache.applyPolicyJson(obj)

    fun applyFeaturePolicyUpdatePacket(rawJson: String): SanadFeaturePolicy? =
        policyCache.applyPolicyUpdatePacket(rawJson)

    fun isFeatureAllowed(feature: SanadFeature): Boolean =
        policyCache.policy.value.isAllowed(feature)

    companion object {
        private const val PREFS_NAME = "lanpulse_identity_prefs"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_AVATAR_COLOR = "avatar_color"
        private const val KEY_AVATAR_ICON = "avatar_icon"
        private const val KEY_IS_DARK_MODE = "is_dark_mode"
        private const val KEY_FONT_SIZE = "font_size"
        private const val KEY_IS_BOLD_FONT = "is_bold_font"
        private const val KEY_CHAT_WALLPAPER_ID = "chat_wallpaper_id"
        private const val KEY_CHAT_WALLPAPER_PATH = "chat_wallpaper_path"
        private const val KEY_HOME_WALLPAPER_ID = "home_wallpaper_id"
        private const val KEY_HOME_WALLPAPER_PATH = "home_wallpaper_path"
        private const val KEY_PINNED_CHATS = "pinned_chats"
        private const val KEY_BLOCKED_PEERS = "blocked_peers"
        private const val KEY_CLOSE_FRIENDS = "close_friends_ids"
        private const val KEY_ORG_POLICY_ACCEPTED = "org_policy_accepted"
        private const val KEY_ORG_POLICY_ACCEPTED_AT = "org_policy_accepted_at"
        private const val KEY_HIDE_NOTIFICATION_PREVIEWS = "hide_notification_previews"
        private const val KEY_HYBRID_NETWORK_ENABLED = "hybrid_network_enabled"
        private const val KEY_HYBRID_SERVER_URL = "hybrid_server_url"
        private const val KEY_HYBRID_CLUSTER_CODE = "hybrid_cluster_code"
        private const val KEY_RELAY_PRIVATE_NUMBER = "relay_private_number"
        private const val KEY_RELAY_PASSWORD = "relay_password"
        private const val KEY_RELAY_REFERENCE_GATEWAY = "relay_reference_gateway"
        private const val KEY_RELAY_FAILOVER_ENDPOINTS = "relay_failover_endpoints"
        private const val KEY_RELAY_EXPECTED_GATEWAY_IP = "relay_expected_gateway_ip"
        private const val KEY_RELAY_STRICT_APPROVED_ONLY = "relay_strict_approved_only"
        private const val KEY_MEDIA_QUALITY_MODE = "media_quality_mode"
        private const val KEY_STATUS_DURATION_HOURS = "status_duration_hours"
        private const val KEY_MAX_VIDEO_DURATION_SECONDS = "max_video_duration_seconds"
        private const val KEY_CONNECTION_ACCELERATOR_ENABLED = "connection_accelerator_enabled"
        private const val KEY_ACCELERATOR_LEVEL = "accelerator_level"
        private const val KEY_CUSTOM_CALL_TONE_ENABLED = "custom_call_tone_enabled"
        private const val KEY_CUSTOM_CALL_TONE_SOURCE_MODE = "custom_call_tone_source_mode"
        private const val KEY_CUSTOM_CALL_TONE_PRESET = "custom_call_tone_preset"
        private const val KEY_CUSTOM_CALL_TONE_PITCH = "custom_call_tone_pitch_hz"
        private const val KEY_CUSTOM_CALL_TONE_TEMPO = "custom_call_tone_tempo_bpm"
        private const val KEY_CUSTOM_CALL_TONE_NAME = "custom_call_tone_name"
        private const val KEY_CUSTOM_CALL_TONE_PATH = "custom_call_tone_path"
        private const val KEY_CUSTOM_CALL_TONE_IMPORTED_PATH = "custom_call_tone_imported_path"
        private const val KEY_CUSTOM_CALL_TONE_IMPORTED_NAME = "custom_call_tone_imported_name"
        private const val KEY_CUSTOM_MSG_TONE_ENABLED = "custom_msg_tone_enabled"
        private const val KEY_CUSTOM_MSG_TONE_SOURCE_MODE = "custom_msg_tone_source_mode"
        private const val KEY_CUSTOM_MSG_TONE_PRESET = "custom_msg_tone_preset"
        private const val KEY_CUSTOM_MSG_TONE_PITCH = "custom_msg_tone_pitch_hz"
        private const val KEY_CUSTOM_MSG_TONE_TEMPO = "custom_msg_tone_tempo_bpm"
        private const val KEY_CUSTOM_MSG_TONE_REPEAT = "custom_msg_tone_repeat"
        private const val KEY_CUSTOM_MSG_TONE_NAME = "custom_msg_tone_name"
        private const val KEY_CUSTOM_MSG_TONE_PATH = "custom_msg_tone_path"
        private const val KEY_CUSTOM_MSG_TONE_IMPORTED_PATH = "custom_msg_tone_imported_path"
        private const val KEY_CUSTOM_MSG_TONE_IMPORTED_NAME = "custom_msg_tone_imported_name"

        fun colorForDeviceName(name: String): Int {
            val clean = name.trim().lowercase()
            val hash = abs(clean.hashCode())
            return AvatarPalette[hash % AvatarPalette.size]
        }

        fun resolveSystemDeviceName(): String {
            val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
            val model = Build.MODEL?.trim().orEmpty()
            return when {
                model.isBlank() && manufacturer.isBlank() -> "Android Device"
                model.isBlank() -> manufacturer.replaceFirstChar { it.uppercase() }
                manufacturer.isBlank() -> model
                model.startsWith(manufacturer, ignoreCase = true) ->
                    model.replaceFirstChar { it.uppercase() }
                else -> "${manufacturer.replaceFirstChar { it.uppercase() }} $model"
            }
        }
    }
}
