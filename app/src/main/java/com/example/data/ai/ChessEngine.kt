package com.example.data.ai

import kotlin.math.abs

enum class ChessPieceType(val symbolAr: String, val value: Int) {
    PAWN("♟", 1),
    ROOK("♜", 5),
    KNIGHT("♞", 3),
    BISHOP("♝", 3),
    QUEEN("♛", 9),
    KING("♚", 100)
}

enum class ChessColor { WHITE, BLACK }

data class ChessPiece(
    val type: ChessPieceType,
    val color: ChessColor
) {
    val displaySymbol: String
        get() = when (color) {
            ChessColor.WHITE -> when (type) {
                ChessPieceType.PAWN -> "♙"
                ChessPieceType.ROOK -> "♖"
                ChessPieceType.KNIGHT -> "♘"
                ChessPieceType.BISHOP -> "♗"
                ChessPieceType.QUEEN -> "♕"
                ChessPieceType.KING -> "♔"
            }
            ChessColor.BLACK -> when (type) {
                ChessPieceType.PAWN -> "♟"
                ChessPieceType.ROOK -> "♜"
                ChessPieceType.KNIGHT -> "♞"
                ChessPieceType.BISHOP -> "♝"
                ChessPieceType.QUEEN -> "♛"
                ChessPieceType.KING -> "♚"
            }
        }
}

data class ChessMove(
    val fromX: Int,
    val fromY: Int,
    val toX: Int,
    val toY: Int,
    val promotion: ChessPieceType? = null
)

class ChessGameState {
    val board: Array<Array<ChessPiece?>> = Array(8) { Array(8) { null } }
    var turn: ChessColor = ChessColor.WHITE
    var isCheck: Boolean = false
    var isCheckmate: Boolean = false
    var isDraw: Boolean = false
    var moveHistory: MutableList<ChessMove> = mutableListOf()

    init {
        resetBoard()
    }

    fun resetBoard() {
        turn = ChessColor.WHITE
        isCheck = false
        isCheckmate = false
        isDraw = false
        moveHistory.clear()

        for (y in 0..7) {
            for (x in 0..7) {
                board[y][x] = null
            }
        }

        for (x in 0..7) {
            board[1][x] = ChessPiece(ChessPieceType.PAWN, ChessColor.BLACK)
            board[6][x] = ChessPiece(ChessPieceType.PAWN, ChessColor.WHITE)
        }

        val backRowBlack = arrayOf(
            ChessPieceType.ROOK, ChessPieceType.KNIGHT, ChessPieceType.BISHOP,
            ChessPieceType.QUEEN, ChessPieceType.KING,
            ChessPieceType.BISHOP, ChessPieceType.KNIGHT, ChessPieceType.ROOK
        )
        for (x in 0..7) {
            board[0][x] = ChessPiece(backRowBlack[x], ChessColor.BLACK)
            board[7][x] = ChessPiece(backRowBlack[x], ChessColor.WHITE)
        }
    }

    fun isValidPosition(x: Int, y: Int): Boolean = x in 0..7 && y in 0..7

    fun makeMove(move: ChessMove): Boolean {
        if (isCheckmate || isDraw) return false
        if (!isValidPosition(move.fromX, move.fromY) || !isValidPosition(move.toX, move.toY)) return false

        val piece = board[move.fromY][move.fromX] ?: return false
        if (piece.color != turn) return false

        if (!isPseudoLegalMove(move)) return false

        // Simulate move to check if it leaves king in check
        val targetPiece = board[move.toY][move.toX]
        board[move.toY][move.toX] = piece
        board[move.fromY][move.fromX] = null

        val inCheckAfter = isKingInCheck(turn)
        // Revert simulation
        board[move.fromY][move.fromX] = piece
        board[move.toY][move.toX] = targetPiece

        if (inCheckAfter) return false

        // Execute move
        val finalPiece = if (move.promotion != null && piece.type == ChessPieceType.PAWN && (move.toY == 0 || move.toY == 7)) {
            ChessPiece(move.promotion, piece.color)
        } else {
            piece
        }

        board[move.toY][move.toX] = finalPiece
        board[move.fromY][move.fromX] = null
        moveHistory.add(move)

        turn = if (turn == ChessColor.WHITE) ChessColor.BLACK else ChessColor.WHITE
        isCheck = isKingInCheck(turn)
        isCheckmate = isCheck && !hasAnyLegalMoves(turn)
        isDraw = !isCheckmate && !hasAnyLegalMoves(turn)

        return true
    }

    private fun isPseudoLegalMove(move: ChessMove): Boolean {
        val piece = board[move.fromY][move.fromX] ?: return false
        val target = board[move.toY][move.toX]
        if (target != null && target.color == piece.color) return false

        val dx = move.toX - move.fromX
        val dy = move.toY - move.fromY
        val absDx = abs(dx)
        val absDy = abs(dy)

        return when (piece.type) {
            ChessPieceType.PAWN -> {
                val dir = if (piece.color == ChessColor.WHITE) -1 else 1
                val startRow = if (piece.color == ChessColor.WHITE) 6 else 1
                if (dx == 0 && dy == dir && target == null) true
                else if (dx == 0 && move.fromY == startRow && dy == 2 * dir && target == null && board[move.fromY + dir][move.fromX] == null) true
                else if (absDx == 1 && dy == dir && target != null && target.color != piece.color) true
                else false
            }
            ChessPieceType.KNIGHT -> (absDx == 1 && absDy == 2) || (absDx == 2 && absDy == 1)
            ChessPieceType.BISHOP -> absDx == absDy && isPathClear(move.fromX, move.fromY, move.toX, move.toY)
            ChessPieceType.ROOK -> (dx == 0 || dy == 0) && isPathClear(move.fromX, move.fromY, move.toX, move.toY)
            ChessPieceType.QUEEN -> (absDx == absDy || dx == 0 || dy == 0) && isPathClear(move.fromX, move.fromY, move.toX, move.toY)
            ChessPieceType.KING -> absDx <= 1 && absDy <= 1
        }
    }

    private fun isPathClear(x1: Int, y1: Int, x2: Int, y2: Int): Boolean {
        val stepX = when {
            x2 > x1 -> 1
            x2 < x1 -> -1
            else -> 0
        }
        val stepY = when {
            y2 > y1 -> 1
            y2 < y1 -> -1
            else -> 0
        }
        var cx = x1 + stepX
        var cy = y1 + stepY
        while (cx != x2 || cy != y2) {
            if (board[cy][cx] != null) return false
            cx += stepX
            cy += stepY
        }
        return true
    }

    private fun isKingInCheck(color: ChessColor): Boolean {
        var kingX = -1
        var kingY = -1
        for (y in 0..7) {
            for (x in 0..7) {
                val p = board[y][x]
                if (p != null && p.type == ChessPieceType.KING && p.color == color) {
                    kingX = x
                    kingY = y
                    break
                }
            }
            if (kingX != -1) break
        }
        if (kingX == -1) return false

        val enemyColor = if (color == ChessColor.WHITE) ChessColor.BLACK else ChessColor.WHITE
        for (y in 0..7) {
            for (x in 0..7) {
                val p = board[y][x]
                if (p != null && p.color == enemyColor) {
                    if (isPseudoLegalMove(ChessMove(x, y, kingX, kingY))) {
                        return true
                    }
                }
            }
        }
        return false
    }

    fun getLegalMovesFrom(x: Int, y: Int): List<ChessMove> {
        if (isCheckmate || isDraw || !isValidPosition(x, y)) return emptyList()
        val p = board[y][x] ?: return emptyList()
        if (p.color != turn) return emptyList()
        val legal = mutableListOf<ChessMove>()
        for (ty in 0..7) {
            for (tx in 0..7) {
                val promo = if (p.type == ChessPieceType.PAWN && (ty == 0 || ty == 7)) ChessPieceType.QUEEN else null
                val candidate = ChessMove(x, y, tx, ty, promo)
                if (isPseudoLegalMove(candidate)) {
                    val target = board[ty][tx]
                    board[ty][tx] = p
                    board[y][x] = null
                    val inCheck = isKingInCheck(turn)
                    board[y][x] = p
                    board[ty][tx] = target
                    if (!inCheck) legal.add(candidate)
                }
            }
        }
        return legal
    }

    fun getAllLegalMoves(): List<ChessMove> {
        if (isCheckmate || isDraw) return emptyList()
        val result = mutableListOf<ChessMove>()
        for (y in 0..7) {
            for (x in 0..7) {
                val p = board[y][x]
                if (p != null && p.color == turn) {
                    result.addAll(getLegalMovesFrom(x, y))
                }
            }
        }
        return result
    }

    fun clone(): ChessGameState {
        val copy = ChessGameState()
        for (y in 0..7) {
            for (x in 0..7) {
                copy.board[y][x] = board[y][x]
            }
        }
        copy.turn = turn
        copy.isCheck = isCheck
        copy.isCheckmate = isCheckmate
        copy.isDraw = isDraw
        copy.moveHistory.clear()
        copy.moveHistory.addAll(moveHistory)
        return copy
    }

    private fun hasAnyLegalMoves(color: ChessColor): Boolean {
        for (y in 0..7) {
            for (x in 0..7) {
                val p = board[y][x]
                if (p != null && p.color == color) {
                    for (ty in 0..7) {
                        for (tx in 0..7) {
                            val move = ChessMove(x, y, tx, ty)
                            if (isPseudoLegalMove(move)) {
                                val target = board[ty][tx]
                                board[ty][tx] = p
                                board[y][x] = null
                                val inCheck = isKingInCheck(color)
                                board[y][x] = p
                                board[ty][tx] = target
                                if (!inCheck) return true
                            }
                        }
                    }
                }
            }
        }
        return false
    }
}

enum class ChessPlayMode {
    LAN_PVP,
    SOLO_AI
}

object ChessAiOpponent {

    fun chooseBestMove(
        state: ChessGameState,
        aiColor: ChessColor,
        maxDepth: Int = 2
    ): ChessMove? {
        if (state.isCheckmate || state.isDraw || state.turn != aiColor) return null
        val legalMoves = state.getAllLegalMoves()
        if (legalMoves.isEmpty()) return null

        // Order captures/promotions first to improve alpha-beta pruning efficiency
        val ordered = legalMoves.sortedByDescending { move ->
            val capturedVal = state.board[move.toY][move.toX]?.type?.value ?: 0
            val promoBonus = if (move.promotion != null) 8 else 0
            capturedVal * 10 + promoBonus
        }

        var bestMove = ordered.first()
        var bestScore = Int.MIN_VALUE / 2
        var alpha = Int.MIN_VALUE / 2
        val beta = Int.MAX_VALUE / 2

        for (move in ordered) {
            val next = state.clone()
            next.makeMove(move)
            val score = -negamax(next, maxDepth - 1, -beta, -alpha, otherColor(aiColor))
            if (score > bestScore) {
                bestScore = score
                bestMove = move
            }
            if (score > alpha) alpha = score
        }
        return bestMove
    }

    private fun negamax(
        state: ChessGameState,
        depth: Int,
        alphaInit: Int,
        beta: Int,
        sideToMove: ChessColor
    ): Int {
        if (state.isCheckmate) return -50_000 - depth * 100
        if (state.isDraw) return 0
        if (depth <= 0) return evaluatePosition(state, sideToMove)

        var alpha = alphaInit
        val moves = state.getAllLegalMoves().sortedByDescending { m ->
            state.board[m.toY][m.toX]?.type?.value ?: 0
        }
        if (moves.isEmpty()) return 0

        var maxEval = Int.MIN_VALUE / 2
        for (move in moves) {
            val next = state.clone()
            next.makeMove(move)
            val eval = -negamax(next, depth - 1, -beta, -alpha, otherColor(sideToMove))
            if (eval > maxEval) maxEval = eval
            if (eval > alpha) alpha = eval
            if (alpha >= beta) break
        }
        return maxEval
    }

    private fun evaluatePosition(state: ChessGameState, perspective: ChessColor): Int {
        var score = 0
        for (y in 0..7) {
            for (x in 0..7) {
                val p = state.board[y][x] ?: continue
                val baseValue = when (p.type) {
                    ChessPieceType.PAWN -> 100
                    ChessPieceType.KNIGHT -> 320
                    ChessPieceType.BISHOP -> 335
                    ChessPieceType.ROOK -> 500
                    ChessPieceType.QUEEN -> 900
                    ChessPieceType.KING -> 20_000
                }
                val centerDist = abs(3.5 - x) + abs(3.5 - y)
                val centerBonus = ((7.0 - centerDist) * 4).toInt()
                val advanceBonus = when (p.type) {
                    ChessPieceType.PAWN -> {
                        val rank = if (p.color == ChessColor.WHITE) (7 - y) else y
                        rank * 12
                    }
                    ChessPieceType.KNIGHT, ChessPieceType.BISHOP -> centerBonus
                    else -> centerBonus / 2
                }
                val totalPieceScore = baseValue + advanceBonus
                if (p.color == perspective) score += totalPieceScore else score -= totalPieceScore
            }
        }
        if (state.isCheck) {
            score += if (state.turn == perspective) -45 else 45
        }
        return score
    }

    private fun otherColor(c: ChessColor): ChessColor =
        if (c == ChessColor.WHITE) ChessColor.BLACK else ChessColor.WHITE
}
