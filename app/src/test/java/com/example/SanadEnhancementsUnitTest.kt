package com.example

import com.example.data.network.ConnectivityStabilizer
import com.example.data.network.LanConnectionInfo
import com.example.data.network.LanProtocol
import com.example.ui.screens.OfflineMusicCatalog
import com.example.ui.screens.StatusAudienceMode
import com.example.ui.screens.StatusJsonCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class SanadEnhancementsUnitTest {

    @Test
    fun connectivityStabilizerHoldsConnectedStateInside10SecondWindow() {
        val stabilizer = ConnectivityStabilizer(disconnectGraceMs = 10_000L)
        val connected = LanConnectionInfo(
            isLanConnected = true,
            statusLabel = "متصل بالشبكة المحلية",
            localIp = "192.168.1.25",
            isInternetAvailable = false
        )
        val disconnected = LanConnectionInfo(
            isLanConnected = false,
            statusLabel = "غير متصل",
            localIp = "0.0.0.0",
            isInternetAvailable = false
        )

        val (first, firstHeld) = stabilizer.stabilize(connected, nowMillis = 1_000L)
        assertTrue(first.isLanConnected)
        assertFalse(firstHeld)

        // At +2.5s and +9.5s brief dropouts must NOT flicker offline
        val (at2500, held2500) = stabilizer.stabilize(disconnected, nowMillis = 3_500L)
        assertTrue(at2500.isLanConnected)
        assertTrue(held2500)
        assertEquals("192.168.1.25", at2500.localIp)

        val (at9500, held9500) = stabilizer.stabilize(disconnected, nowMillis = 13_400L)
        assertTrue(at9500.isLanConnected)
        assertTrue(held9500)

        // At >= 10s genuine network disconnect transitions to offline
        val (at10s, held10s) = stabilizer.stabilize(disconnected, nowMillis = 13_600L)
        assertFalse(at10s.isLanConnected)
        assertFalse(held10s)
    }

    @Test
    fun connectivityStabilizerResetsGraceTimerOnReconnect() {
        val stabilizer = ConnectivityStabilizer(disconnectGraceMs = 10_000L)
        val connected = LanConnectionInfo(
            isLanConnected = true,
            statusLabel = "متصل بالشبكة المحلية",
            localIp = "192.168.43.8"
        )
        val disconnected = LanConnectionInfo(
            isLanConnected = false,
            statusLabel = "غير متصل",
            localIp = "0.0.0.0"
        )

        stabilizer.stabilize(connected, nowMillis = 10_000L)
        val (held1, _) = stabilizer.stabilize(disconnected, nowMillis = 15_000L)
        assertTrue(held1.isLanConnected)

        // Reconnect resets pending disconnect window
        val (reconnected, heldReconn) = stabilizer.stabilize(connected, nowMillis = 16_000L)
        assertTrue(reconnected.isLanConnected)
        assertFalse(heldReconn)

        // New drop starts fresh 10s window from 17_000L
        val (held2, isHeld2) = stabilizer.stabilize(disconnected, nowMillis = 26_000L)
        assertTrue(held2.isLanConnected)
        assertTrue(isHeld2)
    }

    @Test
    fun protocolTimeoutAndChessAndProbeConstantsMatchStabilityRequirements() {
        assertTrue(LanProtocol.PEER_TIMEOUT_MS >= 30_000L)
        assertEquals("PEER_PROBE", LanProtocol.PACKET_PEER_PROBE)
        assertEquals("STATUS_QUESTION_ANSWER", LanProtocol.PACKET_STATUS_QUESTION_ANSWER)
        assertEquals("ACCEPT", LanProtocol.CHESS_ACTION_ACCEPT)
        assertEquals("DECLINE", LanProtocol.CHESS_ACTION_DECLINE)
        assertEquals("VOICE", LanProtocol.STATUS_TYPE_VOICE)

        val wireJson = """{"type":"${LanProtocol.PACKET_STATUS_QUESTION_ANSWER}","statusId":"st-1","answerText":"نعم"}"""
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { LanProtocol.writeFramedJson(it, wireJson) }
        val decoded = DataInputStream(ByteArrayInputStream(baos.toByteArray())).use { LanProtocol.readFramedJson(it) }
        assertEquals(wireJson, decoded)
    }

    @Test
    fun statusAudienceSummaryAndOfflineMusicCatalogContainNoBrandingOrEncryptionCopy() {
        assertEquals("جهات اتصالي", StatusJsonCodec.formatAudienceSummary(StatusAudienceMode.ALL_CONTACTS.key, 0))
        assertEquals("باستثناء 3", StatusJsonCodec.formatAudienceSummary(StatusAudienceMode.CONTACTS_EXCEPT.key, 3))
        assertEquals("فقط مع 2", StatusJsonCodec.formatAudienceSummary(StatusAudienceMode.ONLY_SHARE_WITH.key, 2))
        assertEquals("الأصدقاء المقربون (5)", StatusJsonCodec.formatAudienceSummary(StatusAudienceMode.CLOSE_FRIENDS.key, 5))

        assertEquals("0:17", StatusJsonCodec.formatCompactDuration(17_000L))
        assertEquals("1:05", StatusJsonCodec.formatCompactDuration(65_000L))

        assertTrue(OfflineMusicCatalog.BUILTIN_TRACKS.isNotEmpty())
        OfflineMusicCatalog.BUILTIN_TRACKS.forEach { track ->
            assertFalse(track.titleAr.contains("واتساب"))
            assertFalse(track.artistAr.contains("واتساب"))
            assertFalse(track.titleAr.contains("مشفر"))
        }
    }
}
