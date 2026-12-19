package com.example

import com.example.data.network.LanProtocol
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class LanProtocolTest {

    @Test
    fun framingRoundTripPreservesUtf8ArabicPayload() {
        val sampleJson =
            """{"type":"TEXT","messageId":"msg-123","senderId":"peer-1","senderName":"هاتف أحمد","receiverId":"peer-2","chatType":"PRIVATE","content":"مرحباً عبر الشبكة المحلية!","timestamp":1733120000123}"""

        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            LanProtocol.writeFramedJson(out, sampleJson)
        }

        val bytes = baos.toByteArray()
        val expectedLength = sampleJson.toByteArray(Charsets.UTF_8).size
        // Verify 4-byte Big-Endian integer prefix
        assertEquals(4 + expectedLength, bytes.size)

        val decodedJson = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            LanProtocol.readFramedJson(input)
        }

        assertEquals(sampleJson, decodedJson)
    }

    @Test
    fun normalizeTimestampHandlesSecondsAndMillis() {
        assertEquals(1733120000000L, LanProtocol.normalizeTimestampMillis(1733120000L))
        assertEquals(1733120000123L, LanProtocol.normalizeTimestampMillis(1733120000123L))
    }

    @Test
    fun sanitizeFileNameStripsPathTraversal() {
        val cleaned = LanProtocol.sanitizeFileName("../../etc/photo:test?.png")
        assertEquals("photo_test_.png", cleaned)
    }

    @Test
    fun audioUdpPacketRoundTripPreservesPcmFrame() {
        val pcm = ByteArray(640) { (it % 127).toByte() }
        val encoded = LanProtocol.encodeAudioUdpPacket(
            callIdHash = 987654,
            sequenceNumber = 42,
            pcmBytes = pcm
        )
        assertEquals(12 + 640, encoded.size)
        val decoded = LanProtocol.decodeAudioUdpPacket(encoded, encoded.size)!!
        assertEquals(987654, decoded.callIdHash)
        assertEquals(42, decoded.sequenceNumber)
        assertEquals(640, decoded.pcmBytes.size)
        assertEquals(pcm.toList(), decoded.pcmBytes.toList())
    }

    @Test
    fun videoChunkPacketRoundTripPreservesChunkMetadata() {
        val jpegChunk = ByteArray(1150) { ((it * 7) % 120).toByte() }
        val encoded = LanProtocol.encodeVideoChunkPacket(
            callIdHash = -12345,
            frameId = 17,
            chunkIndex = 2,
            totalChunks = 5,
            rotationDegrees = 90,
            chunkBytes = jpegChunk
        )
        assertEquals(18 + 1150, encoded.size)
        val decoded = LanProtocol.decodeVideoChunkPacket(encoded, encoded.size)!!
        assertEquals(-12345, decoded.callIdHash)
        assertEquals(17, decoded.frameId)
        assertEquals(2, decoded.chunkIndex)
        assertEquals(5, decoded.totalChunks)
        assertEquals(90, decoded.rotationDegrees)
        assertEquals(jpegChunk.toList(), decoded.chunkBytes.toList())
    }

    @Test
    fun callDurationAndSummaryFormattingAreAccurate() {
        assertEquals("01:24", com.example.data.network.LanCallManager.formatCallDuration(84))
        assertEquals(
            "مكالمة فيديو • 01:24",
            com.example.data.network.LanCallManager.formatCallSummaryArabic(
                LanProtocol.CALL_TYPE_VIDEO,
                LanProtocol.CALL_OUTCOME_COMPLETED,
                84,
                isOutgoing = true
            )
        )
        assertEquals(
            "مكالمة صوتية فائتة",
            com.example.data.network.LanCallManager.formatCallSummaryArabic(
                LanProtocol.CALL_TYPE_AUDIO,
                LanProtocol.CALL_OUTCOME_MISSED,
                0,
                isOutgoing = false
            )
        )
    }

    @Test(expected = java.io.IOException::class)
    fun framedJsonRejectsInvalidLengthHeader() {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeInt(50 * 1024 * 1024) // exceeds 2 MB safety cap
        }
        DataInputStream(ByteArrayInputStream(baos.toByteArray())).use { input ->
            LanProtocol.readFramedJson(input)
        }
    }

    @Test
    fun udpDecodersRejectInvalidMagicOrOutOfBoundsChunks() {
        val badMagicAudio = LanProtocol.encodeAudioUdpPacket(1, 1, ByteArray(16))
        badMagicAudio[0] = 0x00
        assertEquals(null, LanProtocol.decodeAudioUdpPacket(badMagicAudio, badMagicAudio.size))

        val badVideo = LanProtocol.encodeVideoChunkPacket(
            callIdHash = 1,
            frameId = 1,
            chunkIndex = 4,
            totalChunks = 3,
            rotationDegrees = 0,
            chunkBytes = ByteArray(16)
        )
        assertEquals(null, LanProtocol.decodeVideoChunkPacket(badVideo, badVideo.size))
    }

    @Test
    fun oversightSnapshotWireModelsAndFramingRoundTrip() {
        val ev = LanProtocol.OversightSnapshotEventWire(
            eventId = "ev-1",
            senderId = "peer-device-1",
            senderName = "هاتف سالم",
            targetId = "grp-1",
            targetName = "مجموعة الطوارئ",
            chatType = LanProtocol.CHAT_TYPE_GROUP_CUSTOM,
            groupId = "grp-1",
            groupName = "مجموعة الطوارئ",
            messageType = LanProtocol.MSG_TYPE_TEXT,
            contentPreview = "اختبار التزامن المشفر",
            timestampMillis = 1733120000123L
        )
        val grp = LanProtocol.OversightSnapshotGroupWire(
            groupId = "grp-1",
            groupName = "مجموعة الطوارئ",
            colorInt = 0xFF00A884.toInt(),
            iconKey = "BOLT",
            lastActivityAt = 1733120000123L,
            messageCount = 7
        )
        val corr = LanProtocol.OversightSnapshotCorrespondentWire(
            correspondentId = "peer-2",
            displayName = "جهاز خالد",
            avatarColor = 0xFF1E88E5.toInt(),
            lastActivityAt = 1733120000000L,
            messageCount = 4
        )
        val packet = LanProtocol.IncomingPacket.OversightSnapshot(
            sourceDeviceId = "peer-device-1",
            sourceDeviceName = "هاتف سالم",
            events = listOf(ev),
            groups = listOf(grp),
            correspondents = listOf(corr),
            timestampMillis = 1733120000500L
        )

        assertEquals("OVERSIGHT_SNAPSHOT", LanProtocol.PACKET_OVERSIGHT_SNAPSHOT)
        assertEquals("peer-device-1", packet.sourceDeviceId)
        assertEquals("مجموعة الطوارئ", packet.groups.first().groupName)
        assertEquals("جهاز خالد", packet.correspondents.first().displayName)
        assertEquals("اختبار التزامن المشفر", packet.events.first().contentPreview)

        val wirePayload =
            """{"type":"${LanProtocol.PACKET_OVERSIGHT_SNAPSHOT}","sourceDeviceId":"${packet.sourceDeviceId}","sourceDeviceName":"${packet.sourceDeviceName}","timestamp":${packet.timestampMillis}}"""
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out -> LanProtocol.writeFramedJson(out, wirePayload) }
        val decoded = DataInputStream(ByteArrayInputStream(baos.toByteArray())).use { input ->
            LanProtocol.readFramedJson(input)
        }
        assertEquals(wirePayload, decoded)
    }

    @Test
    fun chessEventWireConstantsAndFramingRoundTrip() {
        assertEquals("CHESS_EVENT", LanProtocol.PACKET_CHESS_EVENT)
        assertEquals("INVITE", LanProtocol.CHESS_ACTION_INVITE)
        assertEquals("MOVE", LanProtocol.CHESS_ACTION_MOVE)
        assertEquals("RESET", LanProtocol.CHESS_ACTION_RESET)

        val wireMove =
            """{"type":"${LanProtocol.PACKET_CHESS_EVENT}","senderId":"peer-1","senderName":"هاتف سالم","chatId":"peer-2","chatType":"PRIVATE","action":"${LanProtocol.CHESS_ACTION_MOVE}","fromX":4,"fromY":6,"toX":4,"toY":4,"promotion":"QUEEN","timestamp":1733120000200}"""
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out -> LanProtocol.writeFramedJson(out, wireMove) }
        val framedMove = DataInputStream(ByteArrayInputStream(baos.toByteArray())).use { input ->
            LanProtocol.readFramedJson(input)
        }
        assertEquals(wireMove, framedMove)
    }
}
