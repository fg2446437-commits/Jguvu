package com.example

import com.example.data.network.HybridNetworkPolicy
import com.example.data.network.IncomingPacketDeduplicator
import com.example.data.network.LanProtocol
import com.example.data.network.NetworkRouteChannel
import com.example.data.network.PortRecoveryPlanner
import com.example.data.security.Base64Codec
import com.example.data.security.LiveOversightCorrespondentInfo
import com.example.data.security.LiveOversightEvent
import com.example.data.security.LiveOversightGroupInfo
import com.example.data.security.OversightAuthResult
import com.example.data.security.OversightConversationThread
import com.example.data.security.OversightLockManager
import com.example.data.security.OversightThreadAggregator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

private object TestBase64Codec : Base64Codec {
    override fun encodeNoWrap(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    override fun decodeNoWrap(encoded: String): ByteArray =
        Base64.getDecoder().decode(encoded)
}

class HybridNetworkAndOversightTest {

    @Test
    fun oversightFixedSecretUnlocksAndEnforcesLockout() {
        val manager = OversightLockManager(TestBase64Codec)
        assertTrue(manager.verifyVerifierIntegrity())
        assertFalse(manager.isUnlocked())

        // Wrong passwords rejected and trigger temporary lockout on 5th failure
        repeat(4) {
            val res = manager.verifyAndUnlock("كلمة خاطئة")
            assertTrue(res is OversightAuthResult.Denied)
            assertEquals(0, (res as OversightAuthResult.Denied).lockoutSecondsRemaining)
        }
        val locked = manager.verifyAndUnlock("محاولة خامسة")
        assertTrue(locked is OversightAuthResult.Denied)
        assertTrue((locked as OversightAuthResult.Denied).lockoutSecondsRemaining > 0)

        // Fresh manager unlocks with exact fixed secret "سيف الله المسلول"
        val freshManager = OversightLockManager(TestBase64Codec)
        val unlocked = freshManager.verifyAndUnlock("سيف الله المسلول")
        assertTrue(unlocked is OversightAuthResult.Unlocked)
        assertTrue(freshManager.isUnlocked())

        freshManager.lockOversight()
        assertFalse(freshManager.isUnlocked())
    }

    @Test
    fun hybridNetworkPolicyEnforcesStrictLanVsInternetIsolation() {
        // Strict local RFC1918 + link-local IPv4 ranges
        assertTrue(HybridNetworkPolicy.isStrictLocalLanIpv4("192.168.1.42"))
        assertTrue(HybridNetworkPolicy.isStrictLocalLanIpv4("10.0.5.12"))
        assertTrue(HybridNetworkPolicy.isStrictLocalLanIpv4("172.16.0.10"))
        assertTrue(HybridNetworkPolicy.isStrictLocalLanIpv4("172.31.255.254"))
        assertTrue(HybridNetworkPolicy.isStrictLocalLanIpv4("169.254.12.34"))

        // Reject external WAN, loopback, CGNAT, and malformed values on raw local sockets
        assertFalse(HybridNetworkPolicy.isStrictLocalLanIpv4("8.8.8.8"))
        assertFalse(HybridNetworkPolicy.isStrictLocalLanIpv4("127.0.0.1"))
        assertFalse(HybridNetworkPolicy.isStrictLocalLanIpv4("100.64.1.1"))
        assertFalse(HybridNetworkPolicy.isStrictLocalLanIpv4("172.32.0.1"))
        assertFalse(HybridNetworkPolicy.isStrictLocalLanIpv4("not.an.ip"))

        // Strict source classification prevents mixing Internet & LAN paths
        assertEquals(
            NetworkRouteChannel.LOCAL_LAN,
            HybridNetworkPolicy.classifyIncomingSource("192.168.43.10", fromRelay = false)
        )
        assertNull(
            HybridNetworkPolicy.classifyIncomingSource("8.8.4.4", fromRelay = false)
        )
        assertEquals(
            NetworkRouteChannel.INTERNET_RELAY,
            HybridNetworkPolicy.classifyIncomingSource("relay", fromRelay = true)
        )

        // Subnet recognition
        assertTrue(HybridNetworkPolicy.areSameLocalSubnet("192.168.1.10", "192.168.1.99"))
        assertFalse(HybridNetworkPolicy.areSameLocalSubnet("192.168.1.10", "192.168.2.10"))

        // URL normalization & cluster hashing
        assertEquals(
            "https://sanad.relay.org",
            HybridNetworkPolicy.normalizeRelayServerUrl("  https://sanad.relay.org/  ")
        )
        assertNull(HybridNetworkPolicy.normalizeRelayServerUrl("ftp://invalid.example.com"))
        assertEquals(
            HybridNetworkPolicy.computeClusterHash(" sanad-net-1 "),
            HybridNetworkPolicy.computeClusterHash("SANAD-NET-1")
        )
        assertNotEquals(
            HybridNetworkPolicy.computeClusterHash("SANAD-NET-1"),
            HybridNetworkPolicy.computeClusterHash("SANAD-NET-2")
        )
    }

    @Test
    fun portRecoveryPlannerAndDeduplicatorPreventDropsAndDuplicates() {
        val firstNext = PortRecoveryPlanner.nextTcpPort(LanProtocol.TCP_PORT)
        assertNotEquals(LanProtocol.TCP_PORT, firstNext)
        var current = LanProtocol.TCP_PORT
        repeat(PortRecoveryPlanner.TCP_PORTS.size) {
            current = PortRecoveryPlanner.nextTcpPort(current)
        }
        assertEquals(LanProtocol.TCP_PORT, current)

        val dedup = IncomingPacketDeduplicator(maxEntries = 16, ttlMs = 5_000L)
        assertFalse(dedup.isDuplicateAndRecord("peer_a", "pkt_1", nowMillis = 1_000L))
        assertTrue(dedup.isDuplicateAndRecord("peer_a", "pkt_1", nowMillis = 2_000L))
        // Different sender with same ID must not collide
        assertFalse(dedup.isDuplicateAndRecord("peer_b", "pkt_1", nowMillis = 2_000L))
        // After TTL expires, entry can be processed cleanly again
        assertFalse(dedup.isDuplicateAndRecord("peer_a", "pkt_1", nowMillis = 8_000L))
    }

    @Test
    fun oversightThreadAggregatorBuildsOrganizedPairsAndGroups() {
        val events = listOf(
            LiveOversightEvent(
                eventId = "e2",
                senderId = "dev_b",
                senderName = "خالد",
                targetId = "dev_a",
                targetName = "أحمد",
                chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                groupId = null,
                groupName = null,
                messageType = LanProtocol.MSG_TYPE_TEXT,
                contentPreview = "وعليكم السلام",
                timestamp = 2_000L,
                sourceKind = "LAN_MIRROR"
            ),
            LiveOversightEvent(
                eventId = "e1",
                senderId = "dev_a",
                senderName = "أحمد",
                targetId = "dev_b",
                targetName = "خالد",
                chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                groupId = null,
                groupName = null,
                messageType = LanProtocol.MSG_TYPE_TEXT,
                contentPreview = "السلام عليكم",
                timestamp = 1_000L,
                sourceKind = "LAN_MIRROR"
            ),
            LiveOversightEvent(
                eventId = "g1",
                senderId = "dev_b",
                senderName = "خالد",
                targetId = "grp_ops",
                targetName = "فريق الميدان",
                chatType = LanProtocol.CHAT_TYPE_GROUP_CUSTOM,
                groupId = "grp_ops",
                groupName = "فريق الميدان",
                messageType = LanProtocol.MSG_TYPE_TEXT,
                contentPreview = "تم التحرك",
                timestamp = 3_000L,
                sourceKind = "LAN_MIRROR"
            ),
            LiveOversightEvent(
                eventId = "g2",
                senderId = "dev_c",
                senderName = "سالم",
                targetId = "grp_ops",
                targetName = "فريق الميدان",
                chatType = LanProtocol.CHAT_TYPE_GROUP_CUSTOM,
                groupId = "grp_ops",
                groupName = "فريق الميدان",
                messageType = LanProtocol.MSG_TYPE_TEXT,
                contentPreview = "ممتاز",
                timestamp = 3_500L,
                sourceKind = "LAN_MIRROR"
            )
        )

        val groups = listOf(
            LiveOversightGroupInfo(
                groupId = "grp_ops",
                groupName = "فريق الميدان",
                colorInt = 0xFF00A884.toInt(),
                iconKey = "GROUP",
                lastActivityAt = 3_500L,
                liveMessageCount = 2
            ),
            LiveOversightGroupInfo(
                groupId = "grp_empty",
                groupName = "مجموعة الاحتياط",
                colorInt = 0xFF1E88E5.toInt(),
                iconKey = "STAR",
                lastActivityAt = 500L,
                liveMessageCount = 0
            )
        )

        val correspondents = listOf(
            LiveOversightCorrespondentInfo("dev_a", "أحمد", 0xFF00A884.toInt(), 1_000L, 1),
            LiveOversightCorrespondentInfo("dev_b", "خالد", 0xFF1E88E5.toInt(), 3_000L, 2),
            LiveOversightCorrespondentInfo("dev_c", "سالم", 0xFF8E24AA.toInt(), 3_500L, 1)
        )

        val threads = OversightThreadAggregator.aggregate(
            events = events,
            groups = groups,
            correspondents = correspondents,
            myDeviceId = "dev_observer",
            myDeviceName = "المشرف"
        )

        // Should yield exactly 3 threads: grp_ops, PrivatePair(أحمد ↔ خالد), grp_empty
        assertEquals(3, threads.size)
        assertTrue(threads[0] is OversightConversationThread.GroupThread)
        val opsGroup = threads[0] as OversightConversationThread.GroupThread
        assertEquals("grp_ops", opsGroup.groupId)
        assertEquals(listOf("g1", "g2"), opsGroup.eventsAscending.map { it.eventId })

        val pair = threads[1] as OversightConversationThread.PrivatePair
        // Chronological order ascending: e1 (1000ms) before e2 (2000ms)
        assertEquals(listOf("e1", "e2"), pair.eventsAscending.map { it.eventId })
        assertTrue(pair.rightParticipantId != pair.leftParticipantId)
        // Party 1 on Right, Party 2 on Left — never both on same side
        assertNotEquals(
            pair.isRightSideSender(pair.eventsAscending[0]),
            pair.isRightSideSender(pair.eventsAscending[1])
        )

        val emptyGroup = threads[2] as OversightConversationThread.GroupThread
        assertEquals("grp_empty", emptyGroup.groupId)
        assertNotNull(emptyGroup.title)
    }
}
