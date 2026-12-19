package com.example.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class SanadFeature {
    GROUP_CREATE,
    AI_ASSISTANT,
    STATUS_POST
}

data class SanadFeaturePolicy(
    val allowGroupCreate: Boolean = true,
    val allowAiAssistant: Boolean = true,
    val allowStatusPost: Boolean = true,
    val updatedAt: Long = 0L
) {
    fun isAllowed(feature: SanadFeature): Boolean = when (feature) {
        SanadFeature.GROUP_CREATE -> allowGroupCreate
        SanadFeature.AI_ASSISTANT -> allowAiAssistant
        SanadFeature.STATUS_POST -> allowStatusPost
    }

    fun disabledMessage(feature: SanadFeature): String = when (feature) {
        SanadFeature.GROUP_CREATE -> "ميزة إنشاء المجموعات موقوفة حالياً من قِبل وسيط سند"
        SanadFeature.AI_ASSISTANT -> "ميزة الذكاء الاصطناعي موقوفة حالياً من قِبل وسيط سند"
        SanadFeature.STATUS_POST -> "ميزة إضافة الحالات موقوفة حالياً من قِبل وسيط سند"
    }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("allowGroupCreate", allowGroupCreate)
        put("allowAiAssistant", allowAiAssistant)
        put("allowStatusPost", allowStatusPost)
        put("updatedAt", updatedAt)
    }

    companion object {
        val ALL_ENABLED = SanadFeaturePolicy()

        const val PACKET_TYPE_POLICY_UPDATE = "POLICY_UPDATE"

        private val GROUP_KEYS = setOf(
            "GROUP_CREATE", "CREATE_GROUP", "ALLOW_GROUP_CREATE",
            "GROUPS", "GROUP", "ADD_GROUP"
        )
        private val AI_KEYS = setOf(
            "AI_ASSISTANT", "ALLOW_AI_ASSISTANT", "AI", "GEMINI", "ASSISTANT"
        )
        private val STATUS_KEYS = setOf(
            "STATUS_POST", "ALLOW_STATUS_POST", "ADD_STATUS", "STATUS", "STATUSES"
        )

        /**
         * Parses server-controlled feature visibility policy from any JSON response or
         * `POLICY_UPDATE` payload. Returns null if no policy fields are present so unrelated
         * responses never overwrite cached flags.
         */
        fun parseFromJson(
            root: JSONObject,
            fallback: SanadFeaturePolicy = ALL_ENABLED
        ): SanadFeaturePolicy? {
            val isPolicyPacket = root.optString("type").trim().equals(PACKET_TYPE_POLICY_UPDATE, ignoreCase = true) ||
                root.optString("event").trim().equals(PACKET_TYPE_POLICY_UPDATE, ignoreCase = true)

            val nested = root.optJSONObject("featurePolicy")
                ?: root.optJSONObject("uiPolicy")
                ?: root.optJSONObject("clientPolicy")
                ?: root.optJSONObject("visibilityPolicy")
                ?: root.optJSONObject("featureFlags")
                ?: root.optJSONObject("policy")
                ?: root.optJSONObject("features")

            val source = nested ?: if (isPolicyPacket || hasDirectPolicyFields(root)) root else return null

            var allowGroup = fallback.allowGroupCreate
            var allowAi = fallback.allowAiAssistant
            var allowStatus = fallback.allowStatusPost
            var matched = false

            readOptionalBool(
                source,
                "allowGroupCreate", "allow_group_create",
                "groupCreate", "group_create",
                "enableGroupCreate", "enable_group_create",
                "addGroup", "add_group"
            )?.let {
                allowGroup = it
                matched = true
            }

            readOptionalBool(
                source,
                "allowAiAssistant", "allow_ai_assistant",
                "aiAssistant", "ai_assistant",
                "enableAiAssistant", "enable_ai_assistant",
                "allowAi", "allow_ai"
            )?.let {
                allowAi = it
                matched = true
            }

            readOptionalBool(
                source,
                "allowStatusPost", "allow_status_post",
                "statusPost", "status_post",
                "enableStatusPost", "enable_status_post",
                "allowStatus", "allow_status",
                "addStatus", "add_status"
            )?.let {
                allowStatus = it
                matched = true
            }

            // Support array-based disabled/hidden/enabled feature lists at either root or nested object
            val disabledArr = source.optJSONArray("disabledFeatures")
                ?: source.optJSONArray("hiddenFeatures")
                ?: source.optJSONArray("disabled_features")
                ?: source.optJSONArray("hidden_features")
                ?: root.optJSONArray("disabledFeatures")
                ?: root.optJSONArray("hiddenFeatures")
                ?: root.optJSONArray("disabled_features")
                ?: root.optJSONArray("hidden_features")
            if (disabledArr != null) {
                val disabled = readUpperSet(disabledArr)
                if (disabled.any { it in GROUP_KEYS } || !matched) {
                    allowGroup = disabled.none { it in GROUP_KEYS }
                }
                if (disabled.any { it in AI_KEYS } || !matched) {
                    allowAi = disabled.none { it in AI_KEYS }
                }
                if (disabled.any { it in STATUS_KEYS } || !matched) {
                    allowStatus = disabled.none { it in STATUS_KEYS }
                }
                matched = true
            }

            val enabledArr = source.optJSONArray("enabledFeatures")
                ?: source.optJSONArray("allowedFeatures")
                ?: source.optJSONArray("enabled_features")
                ?: source.optJSONArray("allowed_features")
                ?: root.optJSONArray("enabledFeatures")
                ?: root.optJSONArray("allowedFeatures")
                ?: root.optJSONArray("enabled_features")
                ?: root.optJSONArray("allowed_features")
            if (enabledArr != null) {
                val enabled = readUpperSet(enabledArr)
                allowGroup = enabled.any { it in GROUP_KEYS }
                allowAi = enabled.any { it in AI_KEYS }
                allowStatus = enabled.any { it in STATUS_KEYS }
                matched = true
            }

            if (!matched) {
                return if (isPolicyPacket) {
                    SanadFeaturePolicy(
                        allowGroupCreate = allowGroup,
                        allowAiAssistant = allowAi,
                        allowStatusPost = allowStatus,
                        updatedAt = extractTimestamp(source, root)
                    )
                } else {
                    null
                }
            }

            return SanadFeaturePolicy(
                allowGroupCreate = allowGroup,
                allowAiAssistant = allowAi,
                allowStatusPost = allowStatus,
                updatedAt = extractTimestamp(source, root)
            )
        }

        fun parsePolicyUpdateJson(
            rawJson: String,
            fallback: SanadFeaturePolicy = ALL_ENABLED
        ): SanadFeaturePolicy? {
            if (rawJson.isBlank()) return null
            val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val isPolicyPacket = obj.optString("type").trim().equals(PACKET_TYPE_POLICY_UPDATE, ignoreCase = true) ||
                obj.optString("event").trim().equals(PACKET_TYPE_POLICY_UPDATE, ignoreCase = true)
            if (!isPolicyPacket && !hasPolicyContainer(obj)) return null
            return parseFromJson(obj, fallback)
        }

        private fun hasPolicyContainer(obj: JSONObject): Boolean =
            obj.has("featurePolicy") || obj.has("uiPolicy") || obj.has("clientPolicy") ||
                obj.has("visibilityPolicy") || obj.has("featureFlags")

        private fun hasDirectPolicyFields(obj: JSONObject): Boolean =
            listOf(
                "allowGroupCreate", "allow_group_create",
                "allowAiAssistant", "allow_ai_assistant",
                "allowStatusPost", "allow_status_post",
                "disabledFeatures", "hiddenFeatures",
                "disabled_features", "hidden_features",
                "enabledFeatures", "allowedFeatures"
            ).any { obj.has(it) }

        private fun readOptionalBool(obj: JSONObject, vararg keys: String): Boolean? {
            for (key in keys) {
                if (obj.has(key) && !obj.isNull(key)) {
                    val value = obj.opt(key)
                    return when (value) {
                        is Boolean -> value
                        is Number -> value.toInt() != 0
                        is String -> when (value.trim().lowercase()) {
                            "true", "1", "yes", "on", "enabled", "allow", "allowed", "show" -> true
                            "false", "0", "no", "off", "disabled", "deny", "denied", "hide", "hidden" -> false
                            else -> continue
                        }
                        else -> continue
                    }
                }
            }
            return null
        }

        private fun readUpperSet(arr: JSONArray): Set<String> {
            val out = HashSet<String>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim().uppercase().replace('-', '_')
                if (item.isNotEmpty()) out.add(item)
            }
            return out
        }

        private fun extractTimestamp(primary: JSONObject, root: JSONObject): Long {
            val ts = primary.optLong("updatedAt", 0L)
                .takeIf { it > 0L }
                ?: primary.optLong("updated_at", 0L).takeIf { it > 0L }
                ?: root.optLong("updatedAt", 0L).takeIf { it > 0L }
                ?: root.optLong("serverTimestamp", 0L).takeIf { it > 0L }
                ?: root.optLong("timestamp", 0L).takeIf { it > 0L }
            return ts ?: System.currentTimeMillis()
        }
    }
}

class PolicyCache(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _policy = MutableStateFlow(loadPolicy())
    val policy: StateFlow<SanadFeaturePolicy> = _policy.asStateFlow()

    private val _peerAddresses = MutableStateFlow(loadPeerAddresses())
    val peerAddresses: StateFlow<Map<String, Pair<String, String>>> = _peerAddresses.asStateFlow()

    private fun loadPolicy(): SanadFeaturePolicy = SanadFeaturePolicy(
        allowGroupCreate = prefs.getBoolean(KEY_ALLOW_GROUP_CREATE, true),
        allowAiAssistant = prefs.getBoolean(KEY_ALLOW_AI_ASSISTANT, true),
        allowStatusPost = prefs.getBoolean(KEY_ALLOW_STATUS_POST, true),
        updatedAt = prefs.getLong(KEY_POLICY_UPDATED_AT, 0L)
    )

    fun updatePolicy(newPolicy: SanadFeaturePolicy) {
        val ts = if (newPolicy.updatedAt > 0L) newPolicy.updatedAt else System.currentTimeMillis()
        val finalPolicy = newPolicy.copy(updatedAt = ts)
        prefs.edit()
            .putBoolean(KEY_ALLOW_GROUP_CREATE, finalPolicy.allowGroupCreate)
            .putBoolean(KEY_ALLOW_AI_ASSISTANT, finalPolicy.allowAiAssistant)
            .putBoolean(KEY_ALLOW_STATUS_POST, finalPolicy.allowStatusPost)
            .putLong(KEY_POLICY_UPDATED_AT, finalPolicy.updatedAt)
            .apply()
        _policy.value = finalPolicy
    }

    fun updateFlags(
        allowGroupCreate: Boolean = _policy.value.allowGroupCreate,
        allowAiAssistant: Boolean = _policy.value.allowAiAssistant,
        allowStatusPost: Boolean = _policy.value.allowStatusPost,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        updatePolicy(
            SanadFeaturePolicy(
                allowGroupCreate = allowGroupCreate,
                allowAiAssistant = allowAiAssistant,
                allowStatusPost = allowStatusPost,
                updatedAt = updatedAt
            )
        )
    }

    fun applyPolicyJson(root: JSONObject): SanadFeaturePolicy? {
        val parsed = SanadFeaturePolicy.parseFromJson(root, fallback = _policy.value) ?: return null
        updatePolicy(parsed)
        return parsed
    }

    fun applyPolicyUpdatePacket(rawJson: String): SanadFeaturePolicy? {
        val parsed = SanadFeaturePolicy.parsePolicyUpdateJson(rawJson, fallback = _policy.value) ?: return null
        updatePolicy(parsed)
        return parsed
    }

    fun resetToDefaults() {
        updatePolicy(SanadFeaturePolicy.ALL_ENABLED.copy(updatedAt = 0L))
    }

    fun recordPeerAddress(deviceId: String, privateNumber: String, serverHost: String) {
        val id = deviceId.trim()
        val num = privateNumber.trim()
        val host = serverHost.trim()
        if (id.isEmpty() || (num.isEmpty() && host.isEmpty())) return

        val current = _peerAddresses.value
        val existing = current[id]
        val finalNum = num.ifBlank { existing?.first.orEmpty() }
        val finalHost = host.ifBlank { existing?.second.orEmpty() }
        if (existing?.first == finalNum && existing.second == finalHost) return

        val updated = current + (id to (finalNum to finalHost))
        _peerAddresses.value = updated
        savePeerAddresses(updated)
    }

    fun getPeerAddress(deviceId: String): Pair<String, String>? = _peerAddresses.value[deviceId]

    fun getAllPeerAddresses(): Map<String, Pair<String, String>> = _peerAddresses.value

    private fun loadPeerAddresses(): Map<String, Pair<String, String>> {
        val raw = prefs.getString(KEY_PEER_ADDRESSES_JSON, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = LinkedHashMap<String, Pair<String, String>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val entry = obj.optJSONObject(id) ?: continue
                map[id] = entry.optString("n", "") to entry.optString("h", "")
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun savePeerAddresses(map: Map<String, Pair<String, String>>) {
        val obj = JSONObject()
        for ((id, pair) in map) {
            obj.put(
                id,
                JSONObject().apply {
                    put("n", pair.first)
                    put("h", pair.second)
                }
            )
        }
        prefs.edit().putString(KEY_PEER_ADDRESSES_JSON, obj.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "sanad_policy_cache"
        private const val KEY_ALLOW_GROUP_CREATE = "allow_group_create"
        private const val KEY_ALLOW_AI_ASSISTANT = "allow_ai_assistant"
        private const val KEY_ALLOW_STATUS_POST = "allow_status_post"
        private const val KEY_POLICY_UPDATED_AT = "policy_updated_at"
        private const val KEY_PEER_ADDRESSES_JSON = "peer_addresses_json"
    }
}
