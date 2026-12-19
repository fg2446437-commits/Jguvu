package com.example

import com.example.data.network.LanProtocol
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LanProtocolRobolectricTest {

    @Test
    fun chessEventJsonBuildsAndParsesWithRealOrgJson() {
        val inviteJson = LanProtocol.buildChessEventJson(
            senderId = "peer-1",
            senderName = "هاتف سالم",
            chatId = "peer-2",
            action = LanProtocol.CHESS_ACTION_INVITE,
            timestampMillis = 1733120000100L
        )
        val parsedInvite = LanProtocol.parsePacket(inviteJson) as LanProtocol.IncomingPacket.ChessEvent
        assertEquals(LanProtocol.CHESS_ACTION_INVITE, parsedInvite.action)
        assertEquals("peer-1", parsedInvite.senderId)
        assertEquals("هاتف سالم", parsedInvite.senderName)
        assertEquals("peer-2", parsedInvite.chatId)

        val moveJson = LanProtocol.buildChessEventJson(
            senderId = "peer-1",
            senderName = "هاتف سالم",
            chatId = "peer-2",
            action = LanProtocol.CHESS_ACTION_MOVE,
            fromX = 4,
            fromY = 6,
            toX = 4,
            toY = 4,
            promotion = "QUEEN",
            timestampMillis = 1733120000200L
        )
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out -> LanProtocol.writeFramedJson(out, moveJson) }
        val framedMove = DataInputStream(ByteArrayInputStream(baos.toByteArray())).use { input ->
            LanProtocol.readFramedJson(input)
        }
        val parsedMove = LanProtocol.parsePacket(framedMove) as LanProtocol.IncomingPacket.ChessEvent
        assertEquals(LanProtocol.CHESS_ACTION_MOVE, parsedMove.action)
        assertEquals(4, parsedMove.fromX)
        assertEquals(6, parsedMove.fromY)
        assertEquals(4, parsedMove.toX)
        assertEquals(4, parsedMove.toY)
        assertEquals("QUEEN", parsedMove.promotion)

        val resetJson = LanProtocol.buildChessEventJson(
            senderId = "peer-2",
            senderName = "هاتف خالد",
            chatId = "peer-1",
            action = LanProtocol.CHESS_ACTION_RESET,
            hostColor = "BLACK",
            timestampMillis = 1733120000300L
        )
        val parsedReset = LanProtocol.parsePacket(resetJson) as LanProtocol.IncomingPacket.ChessEvent
        assertEquals(LanProtocol.CHESS_ACTION_RESET, parsedReset.action)
        assertEquals("BLACK", parsedReset.hostColor)

        val setupJson = LanProtocol.buildChessEventJson(
            senderId = "peer-1",
            senderName = "هاتف سالم",
            chatId = "peer-2",
            action = LanProtocol.CHESS_ACTION_SETUP,
            hostColor = "BLACK",
            timestampMillis = 1733120000400L
        )
        val parsedSetup = LanProtocol.parsePacket(setupJson) as LanProtocol.IncomingPacket.ChessEvent
        assertEquals(LanProtocol.CHESS_ACTION_SETUP, parsedSetup.action)
        assertEquals("BLACK", parsedSetup.hostColor)
    }
}
