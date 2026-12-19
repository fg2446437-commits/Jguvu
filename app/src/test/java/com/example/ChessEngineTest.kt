package com.example

import com.example.data.ai.ChessColor
import com.example.data.ai.ChessGameState
import com.example.data.ai.ChessMove
import com.example.data.ai.ChessPieceType
import com.example.data.network.LanChessSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessEngineTest {

    @Test
    fun initialBoardValidatesTurnsAndLegalMoves() {
        val game = ChessGameState()
        assertEquals(ChessColor.WHITE, game.turn)
        assertFalse(game.isCheck)
        assertFalse(game.isCheckmate)

        // Black cannot move on white's turn
        assertFalse(game.makeMove(ChessMove(4, 1, 4, 3)))

        // White e2 -> e4 succeeds
        assertTrue(game.makeMove(ChessMove(4, 6, 4, 4)))
        assertEquals(ChessColor.BLACK, game.turn)
        assertNull(game.board[6][4])
        assertEquals(ChessPieceType.PAWN, game.board[4][4]?.type)
        assertEquals(ChessColor.WHITE, game.board[4][4]?.color)

        // Illegal backward pawn move for black
        assertFalse(game.makeMove(ChessMove(4, 1, 4, 0)))
    }

    @Test
    fun foolsMateDetectsCheckmateAndResetRestoresBoard() {
        val game = ChessGameState()
        // 1. f3 e5 2. g4 Qh4#
        assertTrue(game.makeMove(ChessMove(5, 6, 5, 5)))
        assertTrue(game.makeMove(ChessMove(4, 1, 4, 3)))
        assertTrue(game.makeMove(ChessMove(6, 6, 6, 4)))
        assertTrue(game.makeMove(ChessMove(3, 0, 7, 4)))

        assertTrue(game.isCheck)
        assertTrue(game.isCheckmate)

        // Moves rejected after checkmate
        assertFalse(game.makeMove(ChessMove(0, 6, 0, 5)))

        game.resetBoard()
        assertEquals(ChessColor.WHITE, game.turn)
        assertFalse(game.isCheck)
        assertFalse(game.isCheckmate)
        assertNotNull(game.board[7][4])
        assertEquals(ChessPieceType.KING, game.board[7][4]?.type)
        assertNull(game.board[4][7])
        assertNull(game.board[5][5])
    }

    @Test
    fun lanChessSessionReplaysMovesDeterministically() {
        val session = LanChessSession(
            chatId = "peer-1",
            moves = listOf(
                ChessMove(4, 6, 4, 4),
                ChessMove(4, 1, 4, 3),
                ChessMove(6, 7, 5, 5)
            ),
            myColor = ChessColor.WHITE,
            isLanMatch = true,
            version = 3L
        )
        val state = session.buildGameState()
        assertEquals(ChessColor.BLACK, state.turn)
        assertEquals(ChessPieceType.KNIGHT, state.board[5][5]?.type)
        assertEquals(3, state.moveHistory.size)
    }

    @Test
    fun getLegalMovesFromAndAiOpponentChooseValidMoves() {
        val game = ChessGameState()
        val pawnMoves = game.getLegalMovesFrom(4, 6)
        assertEquals(2, pawnMoves.size)
        assertTrue(pawnMoves.any { it.toX == 4 && it.toY == 5 })
        assertTrue(pawnMoves.any { it.toX == 4 && it.toY == 4 })

        // AI plays White opening move when user chose Black
        val aiWhiteOpening = com.example.data.ai.ChessAiOpponent.chooseBestMove(game, ChessColor.WHITE, maxDepth = 2)
        assertNotNull(aiWhiteOpening)
        assertTrue(game.makeMove(aiWhiteOpening!!))
        assertEquals(ChessColor.BLACK, game.turn)

        // AI plays Black response
        val aiBlackReply = com.example.data.ai.ChessAiOpponent.chooseBestMove(game, ChessColor.BLACK, maxDepth = 2)
        assertNotNull(aiBlackReply)
        assertTrue(game.makeMove(aiBlackReply!!))
        assertEquals(ChessColor.WHITE, game.turn)
    }
}
