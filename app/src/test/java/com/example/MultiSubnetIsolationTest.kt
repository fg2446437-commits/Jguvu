package com.example

import com.example.data.ai.ChessColor
import com.example.data.ai.ChessGameState
import com.example.data.ai.ChessMove
import com.example.data.ai.ChessPlayMode
import com.example.data.network.ConnectivityStabilizer
import com.example.data.network.HybridNetworkPolicy
import com.example.data.network.IncomingPacketDeduplicator
import com.example.data.network.LanConnectionInfo
import com.example.data.network.LanProtocol
import com.example.data.network.NetworkRouteChannel
import com.example.data.network.PortRecoveryPlanner
import com.example.data.network.QuickOnlineScanState
import com.example.data.network.SessionStabilityTracker
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

class MultiSubnetIsolationTest {

    @Test
    fun eightSeparateSubnetsBehindOneGatewayAreDetectedAndPrioritized() {
        val localIp = "192.168.4.25"
        val remoteDevicesAcrossEightSubnets = listOf(
            "192.168.1.12",
            "192.168.2.34",
            "192.168.3.48",
            "192.168.5.19",
            "192.168.6.77",
            "192.168.7.40",
            "192.168.8.105"
        )

        // All 7 remote subnets differ from 192.168.4.x on /24 check, yet belong to the same gateway site
        for (remoteIp in remoteDevicesAcrossEightSubnets) {
            assertFalse("Expected separate /24 subnet for $remoteIp", HybridNetworkPolicy.areSameLocalSubnet(localIp, remoteIp))
            assertTrue("Expected shared gateway site for $remoteIp", HybridNetworkPolicy.areBehindSameGatewaySite(localIp, remoteIp))
            assertTrue("Expected routable direct or relay for $remoteIp", HybridNetworkPolicy.isDirectOrRelayRoutable(remoteIp, hasRelay = false))
        }

        // Enterprise 10.x.x.x and 172.16.x.x multi-subnet setups behind a shared gateway also match
        assertTrue(HybridNetworkPolicy.areBehindSameGatewaySite("10.1.10.5", "10.3.14.20"))
        assertTrue(HybridNetworkPolicy.areBehindSameGatewaySite("172.16.1.9", "172.16.7.22"))
        assertFalse(HybridNetworkPolicy.areBehindSameGatewaySite("172.16.1.9", "172.17.1.9"))

        // Known peer subnet (192.168.7) is probed first, and all 8 gateway subnets (192.168.1..8) are included
        val candidateSubnets = HybridNetworkPolicy.buildGatewayCandidateSubnets(
            localIp = localIp,
            knownPeerIps = listOf("192.168.7.40"),
            subnetSpan = 8
        )
        assertEquals("192.168.7", candidateSubnets.first())
        for (subnetIdx in 1..8) {
            assertTrue(
                "Candidate subnets must cover 192.168.$subnetIdx",
                candidateSubnets.contains("192.168.$subnetIdx")
            )
        }

        // Quick scan targets prioritize known host octets and exclude self IP on local subnet
        val subnet7Targets = HybridNetworkPolicy.buildQuickScanTargetsForSubnet(
            subnetPrefix = "192.168.7",
            priorityLastOctets = listOf(40, 88),
            localLastOctet = -1
        )
        assertEquals("192.168.7.40", subnet7Targets[0])
        assertEquals("192.168.7.88", subnet7Targets[1])
        assertEquals(254, subnet7Targets.distinct().size)

        val localSubnetTargets = HybridNetworkPolicy.buildQuickScanTargetsForSubnet(
            subnetPrefix = "192.168.4",
            priorityLastOctets = listOf(25, 19),
            localLastOctet = 25
        )
        assertFalse(localSubnetTargets.contains(localIp))
        assertEquals("192.168.4.19", localSubnetTargets.first())
        assertEquals(253, localSubnetTargets.distinct().size)

        // Previously added peer with blank IP under strict client isolation stays routable when relay is enabled
        assertTrue(HybridNetworkPolicy.isDirectOrRelayRoutable("", hasRelay = true))
        assertFalse(HybridNetworkPolicy.isDirectOrRelayRoutable("", hasRelay = false))
    }

    @Test
    fun connectivityStabilizerAndSessionTrackerHoldSessionsDuringIsolationHandoffs() {
        val stabilizer = ConnectivityStabilizer(disconnectGraceMs = 10_000L)
        val initialLan = LanConnectionInfo(
            isLanConnected = true,
            statusLabel = "Wi-Fi متصل (محلي)",
            localIp = "192.168.4.25",
            isInternetAvailable = false,
            hybridModeLabel = "وضع محلي (LAN)"
        )
        val (s1, grace1) = stabilizer.stabilize(initialLan, nowMillis = 1_000L)
        assertTrue(s1.isLanConnected)
        assertFalse(grace1)

        // Simulate transient isolation / subnet drop while internet relay is available
        val rawDropWithRelay = LanConnectionInfo(
            isLanConnected = false,
            statusLabel = "متصل بالإنترنت (بدون LAN)",
            localIp = "0.0.0.0",
            isInternetAvailable = true,
            hybridModeLabel = "وضع الإنترنت فقط"
        )
        val (s2, grace2) = stabilizer.stabilize(rawDropWithRelay, nowMillis = 5_000L)
        assertTrue("Grace window should hold stable session", s2.isLanConnected)
        assertTrue(grace2)
        assertTrue(s2.isInternetAvailable)

        // Peer online status grace extension when relay fallback is active
        assertTrue(
            stabilizer.shouldHoldPeerOnline(
                lastSeenMillis = 1_000L,
                nowMillis = 25_000L,
                timeoutMillis = 18_000L,
                hasRelayFallback = true
            )
        )
        assertFalse(
            stabilizer.shouldHoldPeerOnline(
                lastSeenMillis = 1_000L,
                nowMillis = 32_000L,
                timeoutMillis = 18_000L,
                hasRelayFallback = true
            )
        )

        // Active call/chess SessionStabilityTracker grace window + backoff
        val tracker = SessionStabilityTracker(graceWindowMs = 18_000L)
        tracker.markResponsive("call_isolated_1", nowMillis = 10_000L)
        assertTrue(tracker.shouldHoldSession("call_isolated_1", nowMillis = 25_000L))
        assertFalse(tracker.shouldHoldSession("call_isolated_1", nowMillis = 30_000L))
        assertEquals(350L, tracker.nextRetryDelayMs(0))
        assertEquals(750L, tracker.nextRetryDelayMs(1))
        assertEquals(1_400L, tracker.nextRetryDelayMs(2))
        assertEquals(2_500L, tracker.nextRetryDelayMs(3))
        tracker.clear("call_isolated_1")
        assertFalse(tracker.shouldHoldSession("call_isolated_1", nowMillis = 11_000L))
    }

    @Test
    fun quickScanFramedTcpProbeAndMultiSubnetHandshakesWorkEndToEnd() {
        val executor = Executors.newSingleThreadExecutor()
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val receivedOnServer = CopyOnWriteArrayList<String>()

        try {
            val serverFuture = executor.submit {
                server.accept().use { client ->
                    val input = DataInputStream(client.getInputStream())
                    val output = DataOutputStream(client.getOutputStream())
                    val probePayload = LanProtocol.readFramedJson(input)
                    receivedOnServer.add(probePayload)
                    val ackPayload = """{"type":"KEY_EXCHANGE","deviceId":"peer_subnet_7","deviceName":"جهاز الشبكة 7"}"""
                    LanProtocol.writeFramedJson(output, ackPayload)
                }
            }

            val probeStateStart = QuickOnlineScanState(
                isScanning = true,
                scannedTargets = 0,
                totalTargets = 254,
                statusMessage = "جاري البحث السريع عبر الشبكات..."
            )
            assertTrue(probeStateStart.isScanning)

            val response = Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", server.localPort), 1_500)
                val out = DataOutputStream(socket.getOutputStream())
                val inp = DataInputStream(socket.getInputStream())
                LanProtocol.writeFramedJson(
                    out,
                    """{"type":"KEY_EXCHANGE","deviceId":"peer_subnet_4","deviceName":"جهاز الشبكة 4"}"""
                )
                LanProtocol.readFramedJson(inp)
            }

            serverFuture.get()
            assertEquals(1, receivedOnServer.size)
            assertTrue(receivedOnServer[0].contains("peer_subnet_4"))
            assertTrue(response.contains("peer_subnet_7"))
        } finally {
            runCatching { server.close() }
            executor.shutdownNow()
        }
    }

    @Test
    fun isolatedRelayDeliversMessagingChessVoiceAndVideoAndDeduplicatesReplays() {
        val queuedPayloads = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val clusterHash = HybridNetworkPolicy.computeClusterHash("SANAD-NET-1")

        server.createContext("/api/v1/sanad/send") { exchange ->
            val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
            queuedPayloads.add(body)
            val resp = """{"ok":true}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.createContext("/api/v1/sanad/sync") { exchange ->
            val joined = queuedPayloads.joinToString(prefix = "[", postfix = "]", separator = ",")
            val resp = """{"ok":true,"nextCursor":${queuedPayloads.size},"envelopes":$joined}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.executor = Executors.newCachedThreadPool()
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val packets = listOf(
                """{"type":"TEXT","packetId":"msg_iso_1","content":"رسالة عبر شبكة معزولة"}""",
                """{"type":"CHESS_EVENT","packetId":"chess_iso_1","action":"MOVE","fromX":4,"fromY":6,"toX":4,"toY":4}""",
                """{"type":"CALL_INVITE","packetId":"voice_iso_1","callType":"AUDIO","callId":"call_v1"}""",
                """{"type":"CALL_MEDIA_FRAME","packetId":"voice_frame_1","callId":"call_v1","mediaKind":"AUDIO","seq":1}""",
                """{"type":"CALL_INVITE","packetId":"video_iso_1","callType":"VIDEO","callId":"call_vid1"}""",
                """{"type":"CALL_MEDIA_FRAME","packetId":"video_frame_1","callId":"call_vid1","mediaKind":"VIDEO","seq":1}"""
            )

            for ((idx, pkt) in packets.withIndex()) {
                val conn = (URL("$baseUrl/api/v1/sanad/send").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("X-Sanad-Cluster", clusterHash)
                }
                conn.outputStream.use { os ->
                    val payload = """{"senderId":"peer_a","targetDeviceId":"peer_b","seq":$idx,"envelope":$pkt}"""
                    os.write(payload.toByteArray(Charsets.UTF_8))
                }
                assertEquals(200, conn.responseCode)
                conn.disconnect()
            }

            val syncConn = (URL("$baseUrl/api/v1/sanad/sync").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("X-Sanad-Cluster", clusterHash)
            }
            syncConn.outputStream.use { it.write("""{"deviceId":"peer_b"}""".toByteArray(Charsets.UTF_8)) }
            assertEquals(200, syncConn.responseCode)
            val syncBody = syncConn.inputStream.bufferedReader(Charsets.UTF_8).readText()
            syncConn.disconnect()

            assertTrue(syncBody.contains("TEXT"))
            assertTrue(syncBody.contains("CHESS_EVENT"))
            assertTrue(syncBody.contains("AUDIO"))
            assertTrue(syncBody.contains("VIDEO"))
            assertTrue(syncBody.contains("CALL_MEDIA_FRAME"))

            // Audio and Video binary media frame round-trip + Deduplication across LAN & Relay
            val pcmSample = ByteArray(640) { (it % 127).toByte() }
            val encodedAudio = LanProtocol.encodeAudioUdpPacket(callIdHash = 99123, sequenceNumber = 7, pcmBytes = pcmSample)
            val decodedAudio = LanProtocol.decodeAudioUdpPacket(encodedAudio, encodedAudio.size)
            assertNotNull(decodedAudio)
            assertEquals(7, decodedAudio?.sequenceNumber)
            assertArrayEquals(pcmSample, decodedAudio?.pcmBytes)

            val videoFrame = ByteArray(1024) { ((it * 3) % 251).toByte() }
            val encodedVideo = LanProtocol.encodeVideoChunkPacket(
                callIdHash = 99124,
                frameId = 12,
                chunkIndex = 0,
                totalChunks = 1,
                rotationDegrees = 90,
                chunkBytes = videoFrame
            )
            val decodedVideo = LanProtocol.decodeVideoChunkPacket(encodedVideo, encodedVideo.size)
            assertNotNull(decodedVideo)
            assertEquals(12, decodedVideo?.frameId)
            assertEquals(90, decodedVideo?.rotationDegrees)
            assertArrayEquals(videoFrame, decodedVideo?.chunkBytes)

            val dedup = IncomingPacketDeduplicator()
            assertEquals(NetworkRouteChannel.INTERNET_RELAY, HybridNetworkPolicy.classifyIncomingSource("relay", true))
            assertFalse(dedup.isDuplicateAndRecord("peer_a", "msg_iso_1", 10_000L))
            // Re-delivery via direct cross-subnet path is deduplicated cleanly
            assertTrue(dedup.isDuplicateAndRecord("peer_a", "msg_iso_1", 10_500L))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun crossSubnetChessMatchSynchronizesMovesAndPortsRecover() {
        var hostBoard = ChessGameState()
        var guestBoard = ChessGameState()
        val openingMoves = listOf(
            ChessMove(4, 6, 4, 4), // e2 -> e4
            ChessMove(4, 1, 4, 3), // e7 -> e5
            ChessMove(6, 7, 5, 5), // g1 -> f3
            ChessMove(1, 0, 2, 2)  // b8 -> c6
        )

        for (mv in openingMoves) {
            assertTrue("Host move $mv should be legal", hostBoard.makeMove(mv))
            assertTrue("Guest synced move $mv should be legal", guestBoard.makeMove(mv))
        }

        assertEquals(ChessPlayMode.LAN_PVP.name, "LAN_PVP")
        assertEquals(ChessColor.WHITE, hostBoard.turn)
        assertEquals(ChessColor.WHITE, guestBoard.turn)
        assertEquals(4, hostBoard.moveHistory.size)
        assertEquals(4, guestBoard.moveHistory.size)

        // Port recovery planner cycles through fallback ports if primary TCP port is blocked by isolation rule
        val fallback1 = PortRecoveryPlanner.nextTcpPort(LanProtocol.TCP_PORT)
        assertTrue(fallback1 in PortRecoveryPlanner.TCP_PORTS)
    }
}
