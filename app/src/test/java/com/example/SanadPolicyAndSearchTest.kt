package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.IdentityPreferences
import com.example.data.local.PolicyCache
import com.example.data.local.SanadFeature
import com.example.data.local.SanadFeaturePolicy
import com.example.data.network.HybridNetworkPolicy
import com.example.data.network.HybridRelayClient
import com.example.data.network.LanProtocol
import com.example.data.network.SanadConnectionConfig
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SanadPolicyAndSearchTest {

    @Test
    fun policyCachePersistsHidingAndReshowingFlags() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = PolicyCache(context)
        cache.resetToDefaults()

        // Default state enables all three features
        assertTrue(cache.policy.value.allowGroupCreate)
        assertTrue(cache.policy.value.allowAiAssistant)
        assertTrue(cache.policy.value.allowStatusPost)

        // Hide all three features and verify persistence across reload
        cache.updateFlags(
            allowGroupCreate = false,
            allowAiAssistant = false,
            allowStatusPost = false,
            updatedAt = 100_000L
        )
        val reloadedHidden = PolicyCache(context).policy.value
        assertFalse(reloadedHidden.allowGroupCreate)
        assertFalse(reloadedHidden.allowAiAssistant)
        assertFalse(reloadedHidden.allowStatusPost)
        assertFalse(reloadedHidden.isAllowed(SanadFeature.GROUP_CREATE))
        assertFalse(reloadedHidden.isAllowed(SanadFeature.AI_ASSISTANT))
        assertFalse(reloadedHidden.isAllowed(SanadFeature.STATUS_POST))

        // Re-enable selectively and verify automatic re-appearance
        cache.updateFlags(
            allowGroupCreate = true,
            allowAiAssistant = false,
            allowStatusPost = true,
            updatedAt = 200_000L
        )
        val reloadedMixed = PolicyCache(context).policy.value
        assertTrue(reloadedMixed.allowGroupCreate)
        assertFalse(reloadedMixed.allowAiAssistant)
        assertTrue(reloadedMixed.allowStatusPost)

        // Ensure blocked Arabic messages contain zero encryption wording
        val forbiddenTerms = listOf("مشفر", "تشفير", "E2EE")
        for (feature in SanadFeature.entries) {
            val msg = reloadedMixed.disabledMessage(feature)
            assertTrue(msg.isNotBlank())
            forbiddenTerms.forEach { term ->
                assertFalse("Message must not contain $term: $msg", msg.contains(term, ignoreCase = true))
            }
        }
    }

    @Test
    fun policyParserHandlesCamelCaseSnakeCaseArraysAndIgnoresUnrelatedJson() {
        // Unrelated JSON returns null so cached policy is never overwritten
        val unrelated = JSONObject().put("ok", true).put("nextCursor", 12L)
        assertNull(SanadFeaturePolicy.parseFromJson(unrelated))

        // Nested featurePolicy camelCase
        val nested = JSONObject().put(
            "featurePolicy",
            JSONObject()
                .put("allowGroupCreate", false)
                .put("allowAiAssistant", true)
                .put("allowStatusPost", false)
        )
        val p1 = SanadFeaturePolicy.parseFromJson(nested)
        assertNotNull(p1)
        assertFalse(p1!!.allowGroupCreate)
        assertTrue(p1.allowAiAssistant)
        assertFalse(p1.allowStatusPost)

        // POLICY_UPDATE snake_case payload
        val snakeUpdate = JSONObject()
            .put("type", "POLICY_UPDATE")
            .put("allow_group_create", true)
            .put("allow_ai_assistant", false)
            .put("allow_status_post", true)
            .put("updated_at", 555_000L)
        val p2 = SanadFeaturePolicy.parsePolicyUpdateJson(snakeUpdate.toString())
        assertNotNull(p2)
        assertTrue(p2!!.allowGroupCreate)
        assertFalse(p2.allowAiAssistant)
        assertTrue(p2.allowStatusPost)
        assertEquals(555_000L, p2.updatedAt)

        // Array-based hiddenFeatures / disabledFeatures
        val arrJson = JSONObject()
            .put("type", "POLICY_UPDATE")
            .put("hiddenFeatures", JSONArray().put("GROUP_CREATE").put("STATUS_POST"))
        val p3 = SanadFeaturePolicy.parsePolicyUpdateJson(arrJson.toString())
        assertNotNull(p3)
        assertFalse(p3!!.allowGroupCreate)
        assertTrue(p3.allowAiAssistant)
        assertFalse(p3.allowStatusPost)
    }

    @Test
    fun livePolicyUpdateThroughRelayClientAndIdentityPreferencesUpdatesImmediately() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val identityPrefs = IdentityPreferences(context)
        identityPrefs.policyCache.resetToDefaults()

        val client = HybridRelayClient()
        client.onPolicyUpdated = { updated -> identityPrefs.updateFeaturePolicy(updated) }

        val disablePacket = JSONObject()
            .put("type", "POLICY_UPDATE")
            .put("allowGroupCreate", false)
            .put("allowAiAssistant", false)
            .put("allowStatusPost", false)
            .toString()

        val disabled = client.ingestPolicyUpdateJson(disablePacket)
        assertNotNull(disabled)
        assertFalse(identityPrefs.isFeatureAllowed(SanadFeature.GROUP_CREATE))
        assertFalse(identityPrefs.isFeatureAllowed(SanadFeature.AI_ASSISTANT))
        assertFalse(identityPrefs.isFeatureAllowed(SanadFeature.STATUS_POST))

        val reEnablePacket = JSONObject()
            .put("type", "POLICY_UPDATE")
            .put("featurePolicy", JSONObject()
                .put("allowGroupCreate", true)
                .put("allowAiAssistant", true)
                .put("allowStatusPost", true)
            )
            .toString()

        val reEnabled = client.ingestPolicyUpdateJson(reEnablePacket)
        assertNotNull(reEnabled)
        assertTrue(identityPrefs.isFeatureAllowed(SanadFeature.GROUP_CREATE))
        assertTrue(identityPrefs.isFeatureAllowed(SanadFeature.AI_ASSISTANT))
        assertTrue(identityPrefs.isFeatureAllowed(SanadFeature.STATUS_POST))
    }

    @Test
    fun directSearchMatchesPrivateNumberAndNumberAtServerFormats() {
        val parsedNum = HybridNetworkPolicy.parsePeerSearchQuery("7001")
        assertTrue(parsedNum.isNumericPrivateNumber)
        assertFalse(parsedNum.isQualified)
        assertEquals("7001", parsedNum.privateNumber)

        val parsedQual = HybridNetworkPolicy.parsePeerSearchQuery("7001@192.168.19.1")
        assertTrue(parsedQual.isQualified)
        assertTrue(parsedQual.isNumericPrivateNumber)
        assertEquals("7001", parsedQual.privateNumber)
        assertEquals("192.168.19.1", parsedQual.serverHost)
        assertEquals("7001@192.168.19.1", parsedQual.normalizedQuery)

        val parsedUrlQual = HybridNetworkPolicy.parsePeerSearchQuery("7001@sanad://192.168.19.1:45465")
        assertTrue(parsedUrlQual.isQualified)
        assertEquals("7001", parsedUrlQual.privateNumber)
        assertEquals("192.168.19.1", parsedUrlQual.serverHost)

        // Exact & partial matching against peer metadata
        assertTrue(
            HybridNetworkPolicy.matchesPeerQuery(
                rawQuery = "7001",
                deviceId = "dev_a",
                deviceName = "أحمد",
                lastIp = "",
                privateNumber = "7001",
                serverHost = "192.168.19.1"
            )
        )
        assertTrue(
            HybridNetworkPolicy.matchesPeerQuery(
                rawQuery = "7001@192.168.19.1",
                deviceId = "dev_a",
                deviceName = "أحمد",
                lastIp = "",
                privateNumber = "7001",
                serverHost = "192.168.19.1"
            )
        )
        assertTrue(
            HybridNetworkPolicy.matchesPeerQuery(
                rawQuery = "7001@sanad://192.168.19.1:45465",
                deviceId = "dev_a",
                deviceName = "أحمد",
                lastIp = "",
                privateNumber = "7001",
                serverHost = "192.168.19.1"
            )
        )
        assertFalse(
            HybridNetworkPolicy.matchesPeerQuery(
                rawQuery = "7001@10.0.0.99",
                deviceId = "dev_a",
                deviceName = "أحمد",
                lastIp = "",
                privateNumber = "7001",
                serverHost = "192.168.19.1"
            )
        )
        assertTrue(
            HybridNetworkPolicy.matchesPeerQuery(
                rawQuery = "أحمد",
                deviceId = "dev_a",
                deviceName = "أحمد محمد",
                lastIp = "",
                privateNumber = "7001",
                serverHost = "192.168.19.1"
            )
        )

        // Directory cache persists privateNumber + serverHost across instances
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = PolicyCache(context)
        cache.recordPeerAddress("dev_persist_7001", "7001", "192.168.19.1")
        val reloadedAddr = PolicyCache(context).getPeerAddress("dev_persist_7001")
        assertEquals("7001" to "192.168.19.1", reloadedAddr)
    }

    @Test
    fun relayQuickSearchSendsQualifiedFieldsAndAppliesSyncPolicyUpdate() = runBlocking {
        val capturedPayloads = mutableListOf<JSONObject>()
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort

        val worker = thread {
            repeat(2) { callIdx ->
                runCatching {
                    server.accept().use { sock ->
                        val input = DataInputStream(BufferedInputStream(sock.getInputStream()))
                        val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
                        val req = JSONObject(LanProtocol.readFramedJson(input))
                        synchronized(capturedPayloads) { capturedPayloads.add(req) }

                        val resp = if (callIdx == 0) {
                            JSONObject()
                                .put("authenticated", true)
                                .put("referenceGateway", "192.168.19.1")
                                .put("nextCursor", 10L)
                                .put(
                                    "featurePolicy",
                                    JSONObject()
                                        .put("allowGroupCreate", false)
                                        .put("allowAiAssistant", false)
                                        .put("allowStatusPost", true)
                                )
                                .put(
                                    "peers",
                                    JSONArray().put(
                                        JSONObject()
                                            .put("deviceId", "dev_7001")
                                            .put("deviceName", "مكتب 7001")
                                            .put("privateNumber", "7001")
                                            .put("serverHost", "192.168.19.1")
                                            .put("clusterHash", HybridNetworkPolicy.computeClusterHash("SANAD-NET-1"))
                                            .put("isOnline", true)
                                    )
                                )
                                .put("envelopes", JSONArray())
                        } else {
                            JSONObject()
                                .put("authenticated", true)
                                .put("referenceGateway", "192.168.19.1")
                                .put("nextCursor", 11L)
                                .put(
                                    "featurePolicy",
                                    JSONObject()
                                        .put("allowGroupCreate", true)
                                        .put("allowAiAssistant", true)
                                        .put("allowStatusPost", true)
                                )
                                .put("peers", JSONArray())
                                .put("envelopes", JSONArray())
                        }
                        LanProtocol.writeFramedJson(out, resp.toString())
                        out.flush()
                    }
                }
            }
        }

        try {
            val client = HybridRelayClient()
            val config = SanadConnectionConfig.parse(
                rawAddress = "sanad://127.0.0.1:$port",
                privateNumber = "7000",
                password = "pw",
                referenceGateway = "192.168.19.1",
                clusterCode = "SANAD-NET-1"
            )

            // 1) QUICK_SEARCH carries <number>@<server> breakdown and applies disabled policy
            val qsBatch = client.quickSearchPeers(
                config = config,
                myDeviceId = "dev_me",
                myDeviceName = "Me",
                myAvatarColor = 0,
                myAvatarIconKey = "DEFAULT",
                myPublicKeyBase64 = "pk_me",
                query = "7001@192.168.19.1"
            )
            assertNotNull(qsBatch)
            assertEquals("7001", qsBatch!!.peers.single().privateNumber)
            assertEquals("192.168.19.1", qsBatch.peers.single().serverHost)
            assertFalse(client.featurePolicy.value.allowGroupCreate)
            assertFalse(client.featurePolicy.value.allowAiAssistant)
            assertTrue(client.featurePolicy.value.allowStatusPost)

            // 2) Reconnect SYNC re-enables features automatically
            val syncBatch = client.syncPresenceAndPoll(
                config = config,
                myDeviceId = "dev_me",
                myDeviceName = "Me",
                myAvatarColor = 0,
                myAvatarIconKey = "DEFAULT",
                myPublicKeyBase64 = "pk_me",
                sinceCursor = 10L
            )
            assertNotNull(syncBatch)
            assertTrue(client.featurePolicy.value.allowGroupCreate)
            assertTrue(client.featurePolicy.value.allowAiAssistant)
            assertTrue(client.featurePolicy.value.allowStatusPost)

            val firstReq = capturedPayloads.first()
            assertEquals("QUICK_SEARCH", firstReq.optString("type"))
            assertEquals("7001@192.168.19.1", firstReq.optString("query"))
            assertEquals("7001", firstReq.optString("privateNumberQuery"))
            assertEquals("192.168.19.1", firstReq.optString("serverHostQuery"))
            assertEquals("7001@192.168.19.1", firstReq.optString("qualifiedQuery"))
        } finally {
            server.close()
            worker.join(2_000L)
        }
    }
}
