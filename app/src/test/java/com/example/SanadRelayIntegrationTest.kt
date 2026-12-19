package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.IdentityPreferences
import com.example.data.local.SanadClientPreferences
import com.example.data.network.ConnectivityStabilizer
import com.example.data.network.HybridNetworkPolicy
import com.example.data.network.HybridRelayClient
import com.example.data.network.LanProtocol
import com.example.data.network.RelayAuthStatus
import com.example.data.network.SanadConnectionConfig
import com.example.data.network.SanadRelayScheme
import com.example.data.network.SessionStabilityTracker
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class SanadRelayIntegrationTest {

    @Test
    fun sanadConnectionConfigParsesLinksGatewaysAndNormalization() {
        val cfg = SanadConnectionConfig.parse(
            rawAddress = "sanad://192.168.19.1:45465",
            privateNumber = "7701",
            password = "secret-pass"
        )
        assertTrue(cfg.isConfigured)
        assertTrue(cfg.hasCredentials)
        assertEquals(SanadRelayScheme.SANAD_TCP, cfg.scheme)
        assertEquals("192.168.19.1", cfg.host)
        assertEquals(45465, cfg.port)
        assertEquals("sanad://192.168.19.1:45465", cfg.normalizedEndpoint)
        assertEquals("192.168.19.1", cfg.resolvedGatewayIp)
        assertNull(SanadConnectionConfig.validateInput("sanad://192.168.19.1:45465"))
        assertEquals("sanad://192.168.19.1:45465", HybridNetworkPolicy.normalizeRelayServerUrl("sanad://192.168.19.1:45465/"))

        val withQuery = SanadConnectionConfig.parse("sanad://10.20.30.1?gw=192.168.19.1&num=5512")
        assertTrue(withQuery.isConfigured)
        assertEquals(SanadConnectionConfig.DEFAULT_SANAD_PORT, withQuery.port)
        assertEquals("192.168.19.1", withQuery.referenceGateway)
        assertEquals("5512", withQuery.privateNumber)

        val subnets = HybridNetworkPolicy.buildGatewayCandidateSubnets(
            localIp = "10.0.2.15",
            referenceGatewayIp = "192.168.19.1"
        )
        assertTrue(subnets.contains("192.168.19"))
        assertTrue(subnets.contains("10.0.2"))
    }

    @Test
    fun sanadClientPreferencesAndIdentityPreferencesSyncCredentials() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val identityPrefs = IdentityPreferences(context)
        identityPrefs.updateHybridServerConfig(
            serverUrl = "sanad://192.168.19.1:45465",
            clusterCode = "SANAD-NET-1",
            privateNumber = "9001",
            password = "pass-alpha",
            referenceGateway = "192.168.19.1"
        )

        val settings = identityPrefs.settings.value
        assertEquals("sanad://192.168.19.1:45465", settings.hybridServerUrl)
        assertEquals("9001", settings.relayPrivateNumber)
        assertEquals("pass-alpha", settings.relayPassword)
        assertEquals("192.168.19.1", settings.relayReferenceGateway)

        val reloadedClient = SanadClientPreferences(context).config.value
        assertEquals("sanad://192.168.19.1:45465", reloadedClient.normalizedEndpoint)
        assertEquals("9001", reloadedClient.privateNumber)
        assertEquals("pass-alpha", reloadedClient.password)
        assertEquals("192.168.19.1", reloadedClient.referenceGateway)
    }

    @Test
    fun hybridRelayClientAuthenticatesAndHandlesSyncSendQuickSearchOverSanadTcp() = runBlocking {
        val capturedTypes = mutableListOf<String>()
        val capturedNumbers = mutableListOf<String>()
        val capturedPasswords = mutableListOf<String>()

        ServerSocket(0, 16, InetAddress.getByName("127.0.0.1")).use { server ->
            val port = server.localPort
            val serverThread = thread(start = true) {
                repeat(4) {
                    val socket = server.accept()
                    socket.use { s ->
                        val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                        val out = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
                        val req = JSONObject(LanProtocol.readFramedJson(input))
                        val reqType = req.optString("type")
                        val privNum = req.optString("privateNumber")
                        val pass = req.optString("password")
                        synchronized(capturedTypes) {
                            capturedTypes.add(reqType)
                            capturedNumbers.add(privNum)
                            capturedPasswords.add(pass)
                        }

                        val authValid = privNum == "7001" && pass == "sanad-ok"
                        val resp = when (reqType) {
                            HybridRelayClient.PACKET_TYPE_SEND -> JSONObject().apply {
                                put("authenticated", authValid)
                                put("ok", authValid)
                                if (!authValid) put("error", "invalid_credentials")
                            }
                            else -> JSONObject().apply {
                                put("authenticated", authValid)
                                put("referenceGateway", "192.168.19.1/24")
                                put("nextCursor", 42L)
                                if (authValid) {
                                    val clusterHash = HybridNetworkPolicy.computeClusterHash("SANAD-NET-1")
                                    put(
                                        "peers",
                                        JSONArray().apply {
                                            put(
                                                JSONObject().apply {
                                                    put("deviceId", "peer_online")
                                                    put("deviceName", "جهاز العمليات")
                                                    put("clusterHash", clusterHash)
                                                    put("status", "ONLINE")
                                                    put("privateNumber", "7002")
                                                    put("publicKeyBase64", "PUBKEY_ONLINE")
                                                }
                                            )
                                            put(
                                                JSONObject().apply {
                                                    put("deviceId", "peer_offline")
                                                    put("deviceName", "جهاز متوقف")
                                                    put("clusterHash", clusterHash)
                                                    put("status", "OFFLINE")
                                                    put("privateNumber", "7003")
                                                }
                                            )
                                        }
                                    )
                                    put(
                                        "envelopes",
                                        JSONArray().apply {
                                            put(
                                                JSONObject().apply {
                                                    put("relayEventId", "evt_1")
                                                    put("senderId", "peer_online")
                                                    put("clusterHash", clusterHash)
                                                    put("envelopeJson", "{\"type\":\"E2EE_ENVELOPE\"}")
                                                }
                                            )
                                        }
                                    )
                                } else {
                                    put("error", "بيانات التحقق غير صحيحة")
                                }
                            }
                        }
                        LanProtocol.writeFramedJson(out, resp.toString())
                        out.flush()
                    }
                }
            }

            val stabilizer = ConnectivityStabilizer()
            val tracker = SessionStabilityTracker()
            val client = HybridRelayClient(stabilizer, tracker)
            val validConfig = SanadConnectionConfig.parse(
                rawAddress = "sanad://127.0.0.1:$port",
                privateNumber = "7001",
                password = "sanad-ok"
            )

            // 1. SYNC with auth verification + ONLINE/OFFLINE + inbound envelope
            val syncBatch = client.syncPresenceAndPoll(
                config = validConfig,
                myDeviceId = "dev_me",
                myDeviceName = "هاتفي",
                myAvatarColor = 0xFF00A884.toInt(),
                myAvatarIconKey = "DEFAULT",
                myPublicKeyBase64 = "MY_PUB",
                sinceCursor = 0L
            )
            assertTrue(syncBatch != null && syncBatch.authenticated && syncBatch.serverReachable)
            assertEquals("192.168.19.1", client.referenceGateway.value)
            assertEquals(RelayAuthStatus.AUTHENTICATED, client.authState.value.status)
            assertEquals(2, syncBatch!!.peers.size)
            assertTrue(syncBatch.peers.first { it.deviceId == "peer_online" }.isOnline)
            assertFalse(syncBatch.peers.first { it.deviceId == "peer_offline" }.isOnline)
            assertEquals(1, syncBatch.envelopes.size)

            // 2. SEND envelope automatically carries auth credentials
            val sent = client.pushEnvelope(
                config = validConfig,
                senderId = "dev_me",
                targetDeviceId = "peer_online",
                envelopeJson = "{\"type\":\"CHESS_MOVE\",\"move\":\"e2e4\"}"
            )
            assertTrue(sent)

            // 3. QUICK_SEARCH over sanad://IP:Port
            val quickBatch = client.quickSearchPeers(
                config = validConfig,
                myDeviceId = "dev_me",
                myDeviceName = "هاتفي",
                myAvatarColor = 0xFF00A884.toInt(),
                myAvatarIconKey = "DEFAULT",
                myPublicKeyBase64 = "MY_PUB"
            )
            assertTrue(quickBatch != null && quickBatch.authenticated)
            assertEquals(1, quickBatch!!.peers.count { it.isOnline })

            // 4. Invalid credentials mark AUTH_FAILED cleanly
            val badConfig = validConfig.copy(password = "wrong-pass")
            val denied = client.syncPresenceAndPoll(
                config = badConfig,
                myDeviceId = "dev_me",
                myDeviceName = "هاتفي",
                myAvatarColor = 0xFF00A884.toInt(),
                myAvatarIconKey = "DEFAULT",
                myPublicKeyBase64 = "MY_PUB",
                sinceCursor = 0L
            )
            assertTrue(denied != null && !denied.authenticated)
            assertEquals(RelayAuthStatus.AUTH_FAILED, client.authState.value.status)

            serverThread.join(3_000)
        }

        assertEquals(listOf("SYNC", "SEND", "QUICK_SEARCH", "SYNC"), capturedTypes)
        assertEquals(listOf("7001", "7001", "7001", "7001"), capturedNumbers)
        assertEquals(listOf("sanad-ok", "sanad-ok", "sanad-ok", "wrong-pass"), capturedPasswords)
    }

    @Test
    fun quickLinkPayloadParsesUriJsonAndMultilineSnippet() {
        // 1. URI with query parameters
        val uriCfg = SanadConnectionConfig.parseQuickLinkPayload(
            "sanad://192.168.19.1:45465?num=404&pass=pass99&gw=192.168.19.1&expectedGw=192.168.19.1&failover=sanad://192.168.19.1:45466,http://192.168.19.2:8080&cluster=NET-7&strict=true",
            existingFingerprint = "fp_abc123"
        )
        assertTrue(uriCfg != null && uriCfg.isConfigured)
        assertEquals("sanad://192.168.19.1:45465", uriCfg!!.normalizedEndpoint)
        assertEquals("404", uriCfg.privateNumber)
        assertEquals("pass99", uriCfg.password)
        assertEquals("192.168.19.1", uriCfg.expectedGatewayIp)
        assertEquals("NET-7", uriCfg.clusterCode)
        assertEquals("fp_abc123", uriCfg.clientDeviceFingerprint)
        assertTrue(uriCfg.strictApprovedRelayOnly)
        assertEquals(
            listOf("sanad://192.168.19.1:45466", "http://192.168.19.2:8080"),
            uriCfg.failoverEndpoints
        )

        // 2. JSON QR payload
        val jsonPayload = """
            {
              "endpoint": "sanad://192.168.20.1:45465",
              "failoverEndpoints": ["sanad://192.168.20.1:45466"],
              "privateNumber": "808",
              "password": "qr-secret",
              "expectedGatewayIp": "192.168.20.1",
              "clusterCode": "SANAD-QR-1",
              "strictApprovedRelayOnly": true
            }
        """.trimIndent()
        val jsonCfg = SanadConnectionConfig.parseQuickLinkPayload(jsonPayload, existingFingerprint = "fp_qr")
        assertTrue(jsonCfg != null && jsonCfg.isConfigured)
        assertEquals("sanad://192.168.20.1:45465", jsonCfg!!.normalizedEndpoint)
        assertEquals("808", jsonCfg.privateNumber)
        assertEquals("qr-secret", jsonCfg.password)
        assertEquals("192.168.20.1", jsonCfg.expectedGatewayIp)
        assertEquals("SANAD-QR-1", jsonCfg.clusterCode)
        assertEquals(listOf("sanad://192.168.20.1:45466"), jsonCfg.failoverEndpoints)

        // 3. Multi-line Arabic share snippet
        val snippet = """
            رابط الوسيط: sanad://192.168.19.1:45465
            رابط احتياطي: sanad://192.168.19.1:45467
            الرقم الخاص: 5510
            كلمة المرور: my-pin
            البوابة المتوقعة: 192.168.19.1
        """.trimIndent()
        val snippetCfg = SanadConnectionConfig.parseQuickLinkPayload(snippet)
        assertTrue(snippetCfg != null && snippetCfg.isConfigured)
        assertEquals("sanad://192.168.19.1:45465", snippetCfg!!.normalizedEndpoint)
        assertEquals("5510", snippetCfg.privateNumber)
        assertEquals("my-pin", snippetCfg.password)
        assertEquals("192.168.19.1", snippetCfg.expectedGatewayIp)
        assertTrue(snippetCfg.failoverEndpoints.contains("sanad://192.168.19.1:45467"))

        // Invalid payload safely returns null
        assertNull(SanadConnectionConfig.parseQuickLinkPayload("not a valid link"))
    }

    @Test
    fun hybridRelayClientTransitionsToApprovedFailoverAndSendsDeviceFingerprint() = runBlocking {
        // Reserve & immediately close a port so primary fails fast
        val deadPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        var capturedFingerprint = ""

        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { backupServer ->
            val backupPort = backupServer.localPort
            val backupThread = thread(start = true) {
                backupServer.accept().use { s ->
                    val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                    val out = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
                    val req = JSONObject(LanProtocol.readFramedJson(input))
                    capturedFingerprint = req.optString("clientDeviceFingerprint")
                    val resp = JSONObject().apply {
                        put("authenticated", true)
                        put("referenceGateway", "127.0.0.1")
                        put("nextCursor", 10L)
                        put("peers", JSONArray())
                        put("envelopes", JSONArray())
                        put(
                            "servicePermissions",
                            JSONObject().apply {
                                put("MESSAGING", true)
                                put("FILES", false)
                                put("CHESS", true)
                                put("VOICE", false)
                                put("VIDEO", false)
                                put("QUICK_SEARCH", true)
                            }
                        )
                    }
                    LanProtocol.writeFramedJson(out, resp.toString())
                    out.flush()
                }
            }

            val client = HybridRelayClient()
            val cfg = SanadConnectionConfig.parse(
                rawAddress = "sanad://127.0.0.1:$deadPort",
                privateNumber = "1001",
                password = "ok",
                failoverEndpoints = listOf("sanad://127.0.0.1:$backupPort"),
                clientDeviceFingerprint = "fp_device_lock_99",
                strictApprovedRelayOnly = true,
                expectedGatewayIp = "127.0.0.1"
            )

            val batch = client.syncPresenceAndPoll(
                config = cfg,
                myDeviceId = "dev_me",
                myDeviceName = "هاتفي",
                myAvatarColor = 0,
                myAvatarIconKey = "DEFAULT",
                myPublicKeyBase64 = "PUB",
                sinceCursor = 0L
            )

            backupThread.join(3_000)

            assertTrue(batch != null && batch.authenticated)
            assertTrue(batch!!.failoverUsed)
            assertEquals("sanad://127.0.0.1:$backupPort", batch.activeEndpoint)
            assertEquals("sanad://127.0.0.1:$backupPort", client.authState.value.activeEndpoint)
            assertTrue(client.authState.value.failoverUsed)
            assertEquals("fp_device_lock_99", capturedFingerprint)

            val perms = client.servicePermissions.value
            assertTrue(perms.isAllowed(com.example.data.network.SanadRelayService.MESSAGING))
            assertFalse(perms.isAllowed(com.example.data.network.SanadRelayService.FILES))
            assertTrue(perms.isAllowed(com.example.data.network.SanadRelayService.CHESS))
            assertFalse(perms.isAllowed(com.example.data.network.SanadRelayService.VOICE))
            assertFalse(perms.isAllowed(com.example.data.network.SanadRelayService.VIDEO))
            assertTrue(perms.isAllowed(com.example.data.network.SanadRelayService.QUICK_SEARCH))

            val voiceMsg = perms.disabledMessage(com.example.data.network.SanadRelayService.VOICE)
            assertTrue(voiceMsg.contains("الاتصال الصوتي"))
            assertFalse(voiceMsg.contains("تشفير"))
            assertFalse(voiceMsg.contains("مشفر"))
        }
    }

    @Test
    fun hybridRelayClientHaltsImmediatelyOnRevokedByServerAndGatewayMismatch() = runBlocking {
        // Case 1: REVOKED_BY_SERVER stops retries and skips backup endpoint
        var primaryCalls = 0
        var backupCalls = 0
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { primary ->
            ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { backup ->
                val pThread = thread(start = true) {
                    primary.accept().use { s ->
                        primaryCalls++
                        val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                        val out = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
                        LanProtocol.readFramedJson(input)
                        val resp = JSONObject().apply {
                            put("authenticated", false)
                            put("revoked", true)
                            put("rejectionCode", "REVOKED_BY_SERVER")
                        }
                        LanProtocol.writeFramedJson(out, resp.toString())
                        out.flush()
                    }
                }
                backup.soTimeout = 300
                val bThread = thread(start = true) {
                    runCatching {
                        backup.accept().use { backupCalls++ }
                    }
                }

                val client = HybridRelayClient()
                val cfg = SanadConnectionConfig.parse(
                    rawAddress = "sanad://127.0.0.1:${primary.localPort}",
                    privateNumber = "2001",
                    password = "pw",
                    failoverEndpoints = listOf("sanad://127.0.0.1:${backup.localPort}"),
                    clientDeviceFingerprint = "fp_revoked"
                )
                val first = client.syncPresenceAndPoll(
                    config = cfg,
                    myDeviceId = "dev_me",
                    myDeviceName = "هاتفي",
                    myAvatarColor = 0,
                    myAvatarIconKey = "DEFAULT",
                    myPublicKeyBase64 = "PUB",
                    sinceCursor = 0L
                )
                assertTrue(first != null && !first.authenticated)
                assertEquals(RelayAuthStatus.REVOKED_BY_SERVER, client.authState.value.status)
                assertTrue(client.authState.value.status.isTerminalRejection)
                assertTrue(client.isTerminallyRejected(cfg))

                // Second call must return null immediately without hitting network
                val second = client.syncPresenceAndPoll(
                    config = cfg,
                    myDeviceId = "dev_me",
                    myDeviceName = "هاتفي",
                    myAvatarColor = 0,
                    myAvatarIconKey = "DEFAULT",
                    myPublicKeyBase64 = "PUB",
                    sinceCursor = 0L
                )
                assertNull(second)

                pThread.join(2_000)
                bThread.join(2_000)
                assertEquals(1, primaryCalls)
                assertEquals(0, backupCalls)
            }
        }

        // Case 2: Client-side expectedGatewayIp mismatch triggers GATEWAY_MISMATCH and stops auto-reconnect
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { gwServer ->
            val gwThread = thread(start = true) {
                gwServer.accept().use { s ->
                    val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                    val out = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
                    LanProtocol.readFramedJson(input)
                    val resp = JSONObject().apply {
                        put("authenticated", true)
                        put("referenceGateway", "10.0.99.1")
                        put("peers", JSONArray())
                        put("envelopes", JSONArray())
                    }
                    LanProtocol.writeFramedJson(out, resp.toString())
                    out.flush()
                }
            }

            val client = HybridRelayClient()
            val cfg = SanadConnectionConfig.parse(
                rawAddress = "sanad://127.0.0.1:${gwServer.localPort}",
                privateNumber = "2002",
                password = "pw",
                expectedGatewayIp = "192.168.19.1",
                clientDeviceFingerprint = "fp_gw"
            )
            val batch = client.syncPresenceAndPoll(
                config = cfg,
                myDeviceId = "dev_me",
                myDeviceName = "هاتفي",
                myAvatarColor = 0,
                myAvatarIconKey = "DEFAULT",
                myPublicKeyBase64 = "PUB",
                sinceCursor = 0L
            )
            gwThread.join(2_000)

            assertTrue(batch != null && !batch.authenticated)
            assertEquals(RelayAuthStatus.GATEWAY_MISMATCH, client.authState.value.status)
            assertTrue(client.isTerminallyRejected(cfg))
            assertTrue(client.authState.value.statusMessage.contains("192.168.19.1"))
            assertTrue(client.authState.value.statusMessage.contains("10.0.99.1"))
        }
    }

    @Test
    fun hybridRelayClientHaltsOnAuthRejectedAndAccountExpiredAndParsesDisabledServicesArray() = runBlocking {
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val t = thread(start = true) {
                repeat(2) { idx ->
                    server.accept().use { s ->
                        val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                        val out = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
                        LanProtocol.readFramedJson(input)
                        val resp = if (idx == 0) {
                            JSONObject().apply {
                                put("authenticated", false)
                                put("rejectionCode", "AUTH_REJECTED")
                                put("disabledServices", JSONArray(listOf("CHESS", "VIDEO")))
                            }
                        } else {
                            JSONObject().apply {
                                put("authenticated", false)
                                put("expired", true)
                                put("rejectionCode", "ACCOUNT_EXPIRED")
                            }
                        }
                        LanProtocol.writeFramedJson(out, resp.toString())
                        out.flush()
                    }
                }
            }

            val client1 = HybridRelayClient()
            val cfg1 = SanadConnectionConfig.parse(
                rawAddress = "sanad://127.0.0.1:${server.localPort}",
                privateNumber = "3001",
                password = "pw",
                clientDeviceFingerprint = "fp_auth_rej"
            )
            val r1 = client1.syncPresenceAndPoll(cfg1, "dev_me", "هاتفي", 0, "DEFAULT", "PUB", 0L)
            assertTrue(r1 != null && !r1.authenticated)
            assertEquals(RelayAuthStatus.AUTH_REJECTED, client1.authState.value.status)
            assertTrue(client1.isTerminallyRejected(cfg1))
            assertFalse(r1!!.servicePermissions.isAllowed(com.example.data.network.SanadRelayService.CHESS))
            assertFalse(r1.servicePermissions.isAllowed(com.example.data.network.SanadRelayService.VIDEO))
            assertTrue(r1.servicePermissions.isAllowed(com.example.data.network.SanadRelayService.MESSAGING))

            val client2 = HybridRelayClient()
            val cfg2 = cfg1.copy(privateNumber = "3002", clientDeviceFingerprint = "fp_exp")
            val r2 = client2.syncPresenceAndPoll(cfg2, "dev_me", "هاتفي", 0, "DEFAULT", "PUB", 0L)
            assertTrue(r2 != null && !r2.authenticated)
            assertEquals(RelayAuthStatus.ACCOUNT_EXPIRED, client2.authState.value.status)
            assertTrue(client2.isTerminallyRejected(cfg2))

            t.join(2_000)
        }
    }

    @Test
    fun sessionStabilityTrackerSuppressesDuplicateRetriesAndPrunesStaleEntries() {
        val tracker = SessionStabilityTracker(graceWindowMs = 10_000L, staleEntryTtlMs = 5_000L)
        assertTrue(tracker.canAttemptRetry("peer_a", minIntervalMs = 1_200L, nowMillis = 1_000L))
        assertFalse(tracker.canAttemptRetry("peer_a", minIntervalMs = 1_200L, nowMillis = 1_500L))
        assertTrue(tracker.canAttemptRetry("peer_a", minIntervalMs = 1_200L, nowMillis = 2_300L))

        tracker.markResponsive("stale_peer", nowMillis = 100L)
        tracker.markResponsive("fresh_peer", nowMillis = 9_000L)
        val removed = tracker.pruneStale(nowMillis = 10_000L)
        assertTrue(removed >= 1)
        assertFalse(tracker.shouldHoldSession("stale_peer", nowMillis = 10_000L))
        assertTrue(tracker.shouldHoldSession("fresh_peer", nowMillis = 10_000L))

        tracker.markTerminalRejection("relay_key", "REVOKED_BY_SERVER", nowMillis = 10_000L)
        assertTrue(tracker.isTerminallyRejected("relay_key"))
        assertFalse(tracker.canAttemptRetry("relay_key", minIntervalMs = 0L, nowMillis = 50_000L))
        tracker.clearTerminalRejection("relay_key")
        assertFalse(tracker.isTerminallyRejected("relay_key"))

        tracker.clearAll()
        assertFalse(tracker.shouldHoldSession("fresh_peer", nowMillis = 10_000L))
    }

    @Test
    fun identityPreferencesPersistsFailoverExpectedGatewayAndDeviceFingerprint() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = IdentityPreferences(context)
        prefs.updateHybridServerConfig(
            serverUrl = "sanad://192.168.19.1:45465",
            clusterCode = "SANAD-NET-1",
            privateNumber = "5050",
            password = "secret",
            referenceGateway = "192.168.19.1",
            failoverEndpoints = "sanad://192.168.19.1:45466\nhttp://192.168.19.2:8080",
            expectedGatewayIp = "192.168.19.1",
            strictApprovedRelayOnly = true
        )
        val cfg = prefs.currentConnectionConfig()
        assertTrue(cfg.clientDeviceFingerprint.length >= 16)
        assertEquals("192.168.19.1", cfg.expectedGatewayIp)
        assertTrue(cfg.strictApprovedRelayOnly)
        assertEquals(
            listOf(
                "sanad://192.168.19.1:45465",
                "sanad://192.168.19.1:45466",
                "http://192.168.19.2:8080"
            ),
            cfg.orderedEndpoints()
        )
    }
}
