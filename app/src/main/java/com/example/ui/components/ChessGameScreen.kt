package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.ai.ChessColor
import com.example.data.ai.ChessGameState
import com.example.data.ai.ChessMove
import com.example.data.ai.ChessPiece
import com.example.data.ai.ChessPieceType
import com.example.data.ai.ChessPlayMode
import com.example.data.network.LanChessSession
import com.example.ui.theme.EmeraldPrimary

private enum class ChessCameraPreset(val labelAr: String, val tiltDegrees: Float, val tag: String) {
    TILT_3D("3D مائل", 34f, "chess_tilt_3d"),
    DEEP_3D("منظور عميق", 46f, "chess_tilt_deep"),
    FLAT_2D("علوي 2D", 0f, "chess_tilt_flat")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChessRoomScreen(
    peerName: String,
    isPeerOnline: Boolean,
    session: LanChessSession?,
    isAiThinking: Boolean,
    onSetupMatch: (ChessColor, ChessPlayMode) -> Unit,
    onMakeMove: (ChessMove) -> Unit,
    onUndoMove: () -> Unit,
    onResetGame: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onAcceptInvite: () -> Unit = {},
    onDeclineInvite: () -> Unit = {},
    onCancelInvite: () -> Unit = {}
) {
    val density = LocalDensity.current.density
    val gameState = remember(session?.version) {
        session?.buildGameState() ?: ChessGameState()
    }
    var selectedCoord by remember(session?.version) {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    var cameraPreset by remember { mutableStateOf(ChessCameraPreset.TILT_3D) }
    var pendingPromotionMove by remember { mutableStateOf<Pair<Pair<Int, Int>, Pair<Int, Int>>?>(null) }

    val isAwaitingInvite = session?.playMode == ChessPlayMode.LAN_PVP &&
        session.awaitingInviteAcceptance &&
        !session.isMatchAccepted
    val hasIncomingInvite = !session?.pendingInviteFromName.isNullOrBlank()
    val isSetupConfirmed = session?.isSetupConfirmed == true || hasIncomingInvite
    var showSetupOverlay by remember(session?.isSetupConfirmed, hasIncomingInvite) {
        mutableStateOf(!isSetupConfirmed)
    }
    var draftColor by remember(session?.myColor) {
        mutableStateOf(session?.myColor ?: ChessColor.WHITE)
    }
    var draftMode by remember(session?.playMode) {
        mutableStateOf(
            session?.playMode ?: ChessPlayMode.LAN_PVP
        )
    }

    val myColor = session?.myColor ?: ChessColor.WHITE
    val playMode = session?.playMode ?: ChessPlayMode.SOLO_AI
    val flipBoard = myColor == ChessColor.BLACK

    val isMyTurn = when {
        showSetupOverlay -> false
        hasIncomingInvite || isAwaitingInvite -> false
        gameState.isCheckmate || gameState.isDraw -> false
        playMode == ChessPlayMode.SOLO_AI -> !isAiThinking && gameState.turn == myColor
        session?.isLanMatch == true -> session.isMatchAccepted && gameState.turn == myColor
        else -> true
    }

    val legalTargetsForSelected = remember(selectedCoord, session?.version, showSetupOverlay) {
        val sel = selectedCoord
        if (sel == null || showSetupOverlay) emptySet()
        else gameState.getLegalMovesFrom(sel.first, sel.second).map { it.toX to it.toY }.toSet()
    }

    val lastMove = gameState.moveHistory.lastOrNull()

    val animatedTilt by animateFloatAsState(
        targetValue = cameraPreset.tiltDegrees,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "chess_3d_tilt"
    )

    val checkPulseTransition = rememberInfiniteTransition(label = "king_check_pulse")
    val checkPulseAlpha by checkPulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "check_alpha"
    )

    BackHandler {
        if (showSetupOverlay && isSetupConfirmed) {
            showSetupOverlay = false
        } else {
            onBack()
        }
    }

    val salonBackground = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0A141A),
            Color(0xFF10222A),
            Color(0xFF081016)
        )
    )

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(salonBackground)
            .testTag("chess_room_screen"),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                modifier = Modifier.statusBarsPadding(),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xCC0D1B22),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chess_room_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "رجوع"
                        )
                    }
                },
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ViewInAr,
                                contentDescription = null,
                                tint = Color(0xFFD4AF37),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "غرفة الشطرنج ثلاثية الأبعاد",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val opponentLabel = if (playMode == ChessPlayMode.SOLO_AI) {
                            "ضد الذكاء الاصطناعي الداخلي"
                        } else if (isPeerOnline) {
                            "مواجهة LAN مباشرة مع $peerName"
                        } else {
                            "$peerName (غير متصل حالياً)"
                        }
                        Text(
                            text = opponentLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showSetupOverlay = !showSetupOverlay },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chess_open_setup_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "إعدادات اللون والوضع",
                            tint = Color(0xFFE2E8F0)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Camera tilt presets bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 540.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    ChessCameraPreset.values().forEach { preset ->
                        val selected = cameraPreset == preset
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) EmeraldPrimary.copy(alpha = 0.28f) else Color(0xFF162730),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) EmeraldPrimary else Color(0xFF28424F)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { cameraPreset = preset }
                                .testTag(preset.tag)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = preset.labelAr,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color(0xFF6EE7B7) else Color(0xFFCBD5E1),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Match status & turn banner
                val statusBannerText = when {
                    hasIncomingInvite -> "دعوة شطرنج واردة من ${session?.pendingInviteFromName}"
                    isAwaitingInvite -> "تم إرسال الدعوة إلى $peerName • في انتظار القبول…"
                    gameState.isCheckmate -> {
                        val winner = if (gameState.turn == ChessColor.WHITE) "الأسود" else "الأبيض"
                        "كش مات! فاز اللاعب $winner"
                    }
                    gameState.isDraw -> "انتهت المباراة بالتعادل"
                    isAiThinking -> "الذكاء الاصطناعي يحسب حركته التالية..."
                    gameState.isCheck -> {
                        val checkedSide = if (gameState.turn == ChessColor.WHITE) "الأبيض" else "الأسود"
                        "تنبيه: ملك اللاعب $checkedSide في وضع كش!"
                    }
                    isSetupConfirmed -> {
                        val colorAr = if (myColor == ChessColor.WHITE) "الأبيض" else "الأسود"
                        val turnAr = if (gameState.turn == myColor) {
                            "دورك الآن ($colorAr)"
                        } else if (playMode == ChessPlayMode.SOLO_AI) {
                            "دور الذكاء الاصطناعي"
                        } else {
                            "دور $peerName"
                        }
                        "$turnAr • عدد النقلات: ${gameState.moveHistory.size}"
                    }
                    else -> "اختر لونك ونمط اللعب لبدء المباراة"
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        gameState.isCheckmate || gameState.isCheck -> Color(0x33EF4444)
                        isMyTurn -> Color(0x3300A884)
                        else -> Color(0xFF15242C)
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = when {
                            gameState.isCheckmate || gameState.isCheck -> Color(0xFFEF4444)
                            isMyTurn -> EmeraldPrimary
                            else -> Color(0xFF28424F)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 540.dp)
                        .testTag("chess_status_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isAiThinking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFFD4AF37)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (gameState.turn == ChessColor.WHITE) Color(0xFFF8FAFC) else Color(0xFF1E293B)
                                    )
                                    .border(1.5.dp, Color(0xFFD4AF37), CircleShape)
                            )
                        }
                        Text(
                            text = statusBannerText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Opponent captured pieces strip
                val capturedByMe = remember(session?.version, myColor) {
                    computeCapturedPieces(gameState, capturedColor = if (myColor == ChessColor.WHITE) ChessColor.BLACK else ChessColor.WHITE)
                }
                val capturedByOpponent = remember(session?.version, myColor) {
                    computeCapturedPieces(gameState, capturedColor = myColor)
                }

                CapturedMaterialRow(
                    label = if (playMode == ChessPlayMode.SOLO_AI) "أسر الخصم (AI):" else "أسر $peerName:",
                    pieces = capturedByOpponent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 540.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 3D Perspective Chess Board Stage (LTR internal grid so A..H aligns properly)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val stageSize = maxWidth.coerceAtMost(480.dp)
                        val slabThickness = if (animatedTilt > 5f) 18.dp else 4.dp

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(stageSize)
                                .graphicsLayer {
                                    rotationX = animatedTilt
                                    cameraDistance = 14f * density
                                }
                                .testTag("chess_board")
                        ) {
                            // Outer Walnut & Brass Frame
                            Surface(
                                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                                color = Color(0xFF3B2111),
                                border = BorderStroke(2.dp, Color(0xFFD4AF37)),
                                shadowElevation = 14.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    // Top column letters
                                    CoordinateFileLabels(flipped = flipBoard)

                                    Spacer(modifier = Modifier.height(3.dp))

                                    // 8x8 Grid wrapped with rank numbers
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .border(1.5.dp, Color(0xFFB48836))
                                    ) {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            val rowIndices = if (flipBoard) (7 downTo 0) else (0..7)
                                            val colIndices = if (flipBoard) (7 downTo 0) else (0..7)
                                            for (y in rowIndices) {
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxWidth()
                                                ) {
                                                    for (x in colIndices) {
                                                        val piece = gameState.board[y][x]
                                                        val isDark = (x + y) % 2 == 1
                                                        val isSelected = selectedCoord == (x to y)
                                                        val isLegalTarget = (x to y) in legalTargetsForSelected
                                                        val isLastMoveSquare = lastMove != null &&
                                                            ((lastMove.fromX == x && lastMove.fromY == y) ||
                                                                (lastMove.toX == x && lastMove.toY == y))
                                                        val isCheckedKing = gameState.isCheck &&
                                                            piece?.type == ChessPieceType.KING &&
                                                            piece.color == gameState.turn

                                                        val tileBg = when {
                                                            isSelected -> Color(0xFF10B981).copy(alpha = 0.72f)
                                                            isLastMoveSquare && isDark -> Color(0xFF9C7A3C)
                                                            isLastMoveSquare && !isDark -> Color(0xFFE7D39B)
                                                            isDark -> Color(0xFF6B4226)
                                                            else -> Color(0xFFEEE3CE)
                                                        }

                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxSize()
                                                                .background(tileBg)
                                                                .then(
                                                                    if (isCheckedKing) {
                                                                        Modifier.background(
                                                                            Color(0xFFEF4444).copy(alpha = checkPulseAlpha)
                                                                        )
                                                                    } else {
                                                                        Modifier
                                                                    }
                                                                )
                                                                .clickable(
                                                                    enabled = !gameState.isCheckmate &&
                                                                        !gameState.isDraw &&
                                                                        !showSetupOverlay &&
                                                                        isMyTurn
                                                                ) {
                                                                    val sel = selectedCoord
                                                                    if (sel == null) {
                                                                        if (piece != null && piece.color == gameState.turn) {
                                                                            selectedCoord = x to y
                                                                        }
                                                                    } else if (sel == (x to y)) {
                                                                        selectedCoord = null
                                                                    } else if (piece != null && piece.color == gameState.turn) {
                                                                        selectedCoord = x to y
                                                                    } else {
                                                                        val movingPiece = gameState.board[sel.second][sel.first]
                                                                        val needsPromotion = movingPiece?.type == ChessPieceType.PAWN &&
                                                                            (y == 0 || y == 7)
                                                                        val legalNoPromo = gameState.getLegalMovesFrom(sel.first, sel.second)
                                                                            .any { it.toX == x && it.toY == y }
                                                                        if (legalNoPromo && needsPromotion) {
                                                                            pendingPromotionMove = sel to (x to y)
                                                                        } else if (legalNoPromo) {
                                                                            onMakeMove(ChessMove(sel.first, sel.second, x, y))
                                                                        }
                                                                        selectedCoord = null
                                                                    }
                                                                }
                                                                .testTag("chess_sq_${x}_$y"),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            // Rank number subtle watermark on left column
                                                            val leftmostX = if (flipBoard) 7 else 0
                                                            if (x == leftmostX) {
                                                                Text(
                                                                    text = "${8 - y}",
                                                                    fontSize = 8.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = if (isDark) Color(0xAAEFE3CE) else Color(0xAA6B4226),
                                                                    modifier = Modifier
                                                                        .align(Alignment.TopStart)
                                                                        .padding(start = 2.dp, top = 1.dp)
                                                                )
                                                            }

                                                            // Legal move indicator dot or capture ring
                                                            if (isLegalTarget) {
                                                                if (piece == null) {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .size(13.dp)
                                                                            .clip(CircleShape)
                                                                            .background(Color(0xCC10B981))
                                                                    )
                                                                } else {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .fillMaxSize(0.88f)
                                                                            .border(3.dp, Color(0xFF10B981), CircleShape)
                                                                    )
                                                                }
                                                            }

                                                            if (piece != null) {
                                                                val liftScale by animateFloatAsState(
                                                                    targetValue = if (isSelected) 1.15f else 1f,
                                                                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                                                    label = "piece_lift"
                                                                )
                                                                Sculpted3DChessPiece(
                                                                    piece = piece,
                                                                    modifier = Modifier
                                                                        .fillMaxSize(0.86f)
                                                                        .graphicsLayer {
                                                                            scaleX = liftScale
                                                                            scaleY = liftScale
                                                                            translationY = if (isSelected) -6f else 0f
                                                                        }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(3.dp))
                                    CoordinateFileLabels(flipped = flipBoard)
                                }
                            }

                            // Extruded 3D walnut table slab lip beneath the board
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(slabThickness)
                                    .padding(horizontal = 4.dp)
                                    .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color(0xFF28150A), Color(0xFF150B05))
                                        )
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = Color(0x99D4AF37),
                                        shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
                                    )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                CapturedMaterialRow(
                    label = "أسرك (${if (myColor == ChessColor.WHITE) "الأبيض" else "الأسود"}):",
                    pieces = capturedByMe,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 540.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Action controls footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 540.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (playMode == ChessPlayMode.SOLO_AI) {
                        OutlinedButton(
                            onClick = {
                                selectedCoord = null
                                onUndoMove()
                            },
                            enabled = gameState.moveHistory.isNotEmpty() && !isAiThinking,
                            border = BorderStroke(1.dp, Color(0xFF355362)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("chess_undo_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تراجع", color = Color.White, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            selectedCoord = null
                            onResetGame()
                        },
                        border = BorderStroke(1.dp, Color(0xFFD4AF37)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("chess_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = Color(0xFFD4AF37),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إعادة اللوحة", color = Color(0xFFD4AF37), maxLines = 1)
                    }

                    Button(
                        onClick = { showSetupOverlay = true },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("chess_setup_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SportsEsports,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إعداد جديد", maxLines = 1)
                    }
                }
            }

            // Incoming Invite or Outgoing Awaiting-Acceptance Overlay
            AnimatedVisibility(
                visible = !showSetupOverlay && (hasIncomingInvite || isAwaitingInvite),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xB8060D12))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = Color(0xFF12232D),
                        border = BorderStroke(1.5.dp, Color(0xFFD4AF37)),
                        tonalElevation = 10.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .testTag("chess_invite_gate_panel")
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SportsEsports,
                                contentDescription = null,
                                tint = Color(0xFFD4AF37),
                                modifier = Modifier.size(38.dp)
                            )
                            if (hasIncomingInvite) {
                                Text(
                                    text = "دعوة شطرنج من ${session?.pendingInviteFromName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "هل ترغب في قبول المواجهة المباشرة عبر الشبكة؟",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCBD5E1),
                                    textAlign = TextAlign.Center
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onDeclineInvite,
                                        border = BorderStroke(1.dp, Color(0xFFEF4444)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("chess_decline_invite_button")
                                    ) {
                                        Text("رفض", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                                    }
                                    Button(
                                        onClick = onAcceptInvite,
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("chess_accept_invite_button")
                                    ) {
                                        Text("قبول واللعب", fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    color = EmeraldPrimary,
                                    strokeWidth = 3.dp
                                )
                                Text(
                                    text = "في انتظار قبول $peerName…",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "أُرسلت دعوة اللعب عبر الشبكة المحلية، وستفتح الرقعة فور موافقة الطرف الآخر.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF94A3B8),
                                    textAlign = TextAlign.Center
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onCancelInvite,
                                        border = BorderStroke(1.dp, Color(0xFF475569)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("chess_cancel_invite_button")
                                    ) {
                                        Text("إلغاء الدعوة", color = Color(0xFFCBD5E1))
                                    }
                                    Button(
                                        onClick = { onSetupMatch(myColor, ChessPlayMode.SOLO_AI) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F3B4D)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("chess_switch_ai_button")
                                    ) {
                                        Text("ضد الذكاء", color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Pre-game / Setup Panel Overlay (color, first-mover & LAN vs AI selection)
            AnimatedVisibility(
                visible = showSetupOverlay,
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xCC060D12))
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xFF12232D),
                        border = BorderStroke(1.5.dp, Color(0xFFD4AF37)),
                        tonalElevation = 10.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp)
                            .testTag("chess_setup_panel")
                    ) {
                        Column(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ViewInAr,
                                contentDescription = null,
                                tint = Color(0xFFD4AF37),
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "تجهيز طاولة الشطرنج ثلاثية الأبعاد",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "اختر لون قطعك ومن يبدأ الحركة الأولى ونمط المباراة",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8),
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            // Play Mode Choice
                            Text(
                                text = "نمط المواجهة",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SetupChoiceCard(
                                    title = "عبر الشبكة / عن بُعد",
                                    subtitle = if (isPeerOnline) "مع $peerName (متصل)" else "مع $peerName (شبكة / ترحيل)",
                                    selected = draftMode == ChessPlayMode.LAN_PVP,
                                    enabled = true,
                                    icon = Icons.Rounded.Wifi,
                                    onClick = { draftMode = ChessPlayMode.LAN_PVP },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("chess_mode_lan")
                                )
                                SetupChoiceCard(
                                    title = "ضد الذكاء الآلي",
                                    subtitle = "خصم محلي سريع بدون نت",
                                    selected = draftMode == ChessPlayMode.SOLO_AI,
                                    enabled = true,
                                    icon = Icons.Rounded.SmartToy,
                                    onClick = { draftMode = ChessPlayMode.SOLO_AI },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("chess_mode_ai")
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Color & First Mover Choice
                            Text(
                                text = "اختر لونك وترتيب البدء",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ColorSetupCard(
                                    title = "القطع البيضاء",
                                    subtitle = "تبدأ أنت اللعب أولاً",
                                    pieceColor = ChessColor.WHITE,
                                    selected = draftColor == ChessColor.WHITE,
                                    onClick = { draftColor = ChessColor.WHITE },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("chess_color_white")
                                )
                                ColorSetupCard(
                                    title = "القطع السوداء",
                                    subtitle = "يبدأ الخصم اللعب أولاً",
                                    pieceColor = ChessColor.BLACK,
                                    selected = draftColor == ChessColor.BLACK,
                                    onClick = { draftColor = ChessColor.BLACK },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("chess_color_black")
                                )
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            Button(
                                onClick = {
                                    selectedCoord = null
                                    showSetupOverlay = false
                                    onSetupMatch(draftColor, draftMode)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("chess_start_match_button")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (draftMode == ChessPlayMode.LAN_PVP) {
                                        "إرسال دعوة اللعب المباشر"
                                    } else {
                                        "ابدأ اللعب في الغرفة ثلاثية الأبعاد"
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (isSetupConfirmed) {
                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(
                                    onClick = { showSetupOverlay = false },
                                    modifier = Modifier.testTag("chess_resume_match_button")
                                ) {
                                    Text("العودة للمباراة الحالية", color = Color(0xFF94A3B8))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Pawn Promotion Modal
    pendingPromotionMove?.let { (from, to) ->
        Dialog(onDismissRequest = { pendingPromotionMove = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF14242E),
                border = BorderStroke(1.5.dp, Color(0xFFD4AF37)),
                modifier = Modifier.padding(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFFD4AF37))
                        Text(
                            text = "ترقية البيدق",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        listOf(
                            ChessPieceType.QUEEN,
                            ChessPieceType.ROOK,
                            ChessPieceType.BISHOP,
                            ChessPieceType.KNIGHT
                        ).forEach { promoType ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF1E3442),
                                border = BorderStroke(1.dp, Color(0xFFD4AF37)),
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onMakeMove(
                                            ChessMove(from.first, from.second, to.first, to.second, promoType)
                                        )
                                        pendingPromotionMove = null
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                    Sculpted3DChessPiece(
                                        piece = ChessPiece(promoType, myColor),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoordinateFileLabels(flipped: Boolean) {
    val letters = if (flipped) ('H' downTo 'A') else ('A'..'H')
    Row(modifier = Modifier.fillMaxWidth()) {
        for (ch in letters) {
            Text(
                text = ch.toString(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFD4AF37),
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CapturedMaterialRow(
    label: String,
    pieces: List<ChessPiece>,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0x8813222B),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8)
            )
            if (pieces.isEmpty()) {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF475569)
                )
            } else {
                for (p in pieces.take(12)) {
                    Box(modifier = Modifier.size(18.dp)) {
                        Sculpted3DChessPiece(piece = p, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupChoiceCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = when {
            !enabled -> Color(0xFF0E1920)
            selected -> EmeraldPrimary.copy(alpha = 0.24f)
            else -> Color(0xFF182C37)
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = when {
                !enabled -> Color(0xFF243540)
                selected -> EmeraldPrimary
                else -> Color(0xFF2D4856)
            }
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    !enabled -> Color(0xFF475569)
                    selected -> Color(0xFF6EE7B7)
                    else -> Color(0xFFCBD5E1)
                },
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (enabled) Color.White else Color(0xFF64748B),
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) Color(0xFF94A3B8) else Color(0xFF475569),
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun ColorSetupCard(
    title: String,
    subtitle: String,
    pieceColor: ChessColor,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) Color(0x2AD4AF37) else Color(0xFF182C37),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) Color(0xFFD4AF37) else Color(0xFF2D4856)
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.size(34.dp)) {
                Sculpted3DChessPiece(
                    piece = ChessPiece(ChessPieceType.KING, pieceColor),
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun Sculpted3DChessPiece(
    piece: ChessPiece,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val isWhite = piece.color == ChessColor.WHITE

        val bodyBrush = if (isWhite) {
            Brush.verticalGradient(
                colors = listOf(Color(0xFFFFFDF7), Color(0xFFF3EBD8), Color(0xFFD5C4A1))
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(Color(0xFF334155), Color(0xFF1E293B), Color(0xFF090F17))
            )
        }
        val baseRimColor = if (isWhite) Color(0xFFC2A368) else Color(0xFF94A3B8)
        val strokeColor = if (isWhite) Color(0xFF473722) else Color(0xFFD4AF37)
        val detailColor = if (isWhite) Color(0xFF6B4F2B) else Color(0xFFE2E8F0)

        // Ground contact shadow for 3D depth
        drawOval(
            color = Color(0x66000000),
            topLeft = Offset(w * 0.14f, h * 0.80f),
            size = Size(w * 0.72f, h * 0.16f)
        )

        // 3D pedestal base
        drawOval(
            color = baseRimColor,
            topLeft = Offset(w * 0.18f, h * 0.74f),
            size = Size(w * 0.64f, h * 0.15f)
        )
        drawRoundRect(
            brush = bodyBrush,
            topLeft = Offset(w * 0.21f, h * 0.71f),
            size = Size(w * 0.58f, h * 0.10f),
            cornerRadius = CornerRadius(w * 0.05f, h * 0.05f)
        )
        drawRoundRect(
            color = strokeColor,
            topLeft = Offset(w * 0.21f, h * 0.71f),
            size = Size(w * 0.58f, h * 0.10f),
            cornerRadius = CornerRadius(w * 0.05f, h * 0.05f),
            style = Stroke(width = w * 0.032f)
        )

        when (piece.type) {
            ChessPieceType.PAWN -> drawPawn(w, h, bodyBrush, strokeColor)
            ChessPieceType.ROOK -> drawRook(w, h, bodyBrush, strokeColor, detailColor)
            ChessPieceType.KNIGHT -> drawKnight(w, h, bodyBrush, strokeColor, detailColor)
            ChessPieceType.BISHOP -> drawBishop(w, h, bodyBrush, strokeColor, detailColor)
            ChessPieceType.QUEEN -> drawQueen(w, h, bodyBrush, strokeColor, detailColor)
            ChessPieceType.KING -> drawKing(w, h, bodyBrush, strokeColor, detailColor)
        }
    }
}

private fun DrawScope.drawPawn(w: Float, h: Float, bodyBrush: Brush, strokeColor: Color) {
    val bodyPath = Path().apply {
        moveTo(w * 0.29f, h * 0.72f)
        cubicTo(w * 0.34f, h * 0.56f, w * 0.40f, h * 0.44f, w * 0.42f, h * 0.38f)
        lineTo(w * 0.58f, h * 0.38f)
        cubicTo(w * 0.60f, h * 0.44f, w * 0.66f, h * 0.56f, w * 0.71f, h * 0.72f)
        close()
    }
    drawPath(bodyPath, brush = bodyBrush)
    drawPath(bodyPath, color = strokeColor, style = Stroke(width = w * 0.035f, join = StrokeJoin.Round))

    // Collar ring
    drawRoundRect(
        brush = bodyBrush,
        topLeft = Offset(w * 0.36f, h * 0.35f),
        size = Size(w * 0.28f, h * 0.07f),
        cornerRadius = CornerRadius(w * 0.04f, h * 0.04f)
    )
    drawRoundRect(
        color = strokeColor,
        topLeft = Offset(w * 0.36f, h * 0.35f),
        size = Size(w * 0.28f, h * 0.07f),
        cornerRadius = CornerRadius(w * 0.04f, h * 0.04f),
        style = Stroke(width = w * 0.03f)
    )

    // Head sphere
    drawCircle(brush = bodyBrush, radius = w * 0.145f, center = Offset(w * 0.50f, h * 0.24f))
    drawCircle(
        color = strokeColor,
        radius = w * 0.145f,
        center = Offset(w * 0.50f, h * 0.24f),
        style = Stroke(width = w * 0.035f)
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.42f),
        radius = w * 0.045f,
        center = Offset(w * 0.45f, h * 0.20f)
    )
}

private fun DrawScope.drawRook(w: Float, h: Float, bodyBrush: Brush, strokeColor: Color, detailColor: Color) {
    val towerPath = Path().apply {
        moveTo(w * 0.28f, h * 0.72f)
        lineTo(w * 0.33f, h * 0.33f)
        lineTo(w * 0.26f, h * 0.28f)
        lineTo(w * 0.26f, h * 0.14f)
        lineTo(w * 0.36f, h * 0.14f)
        lineTo(w * 0.36f, h * 0.21f)
        lineTo(w * 0.44f, h * 0.21f)
        lineTo(w * 0.44f, h * 0.14f)
        lineTo(w * 0.56f, h * 0.14f)
        lineTo(w * 0.56f, h * 0.21f)
        lineTo(w * 0.64f, h * 0.21f)
        lineTo(w * 0.64f, h * 0.14f)
        lineTo(w * 0.74f, h * 0.14f)
        lineTo(w * 0.74f, h * 0.28f)
        lineTo(w * 0.67f, h * 0.33f)
        lineTo(w * 0.72f, h * 0.72f)
        close()
    }
    drawPath(towerPath, brush = bodyBrush)
    drawPath(towerPath, color = strokeColor, style = Stroke(width = w * 0.036f, join = StrokeJoin.Round))
    drawLine(
        color = detailColor,
        start = Offset(w * 0.33f, h * 0.33f),
        end = Offset(w * 0.67f, h * 0.33f),
        strokeWidth = w * 0.03f
    )
}

private fun DrawScope.drawKnight(w: Float, h: Float, bodyBrush: Brush, strokeColor: Color, detailColor: Color) {
    val knightPath = Path().apply {
        moveTo(w * 0.27f, h * 0.72f)
        cubicTo(w * 0.30f, h * 0.52f, w * 0.36f, h * 0.44f, w * 0.41f, h * 0.36f)
        lineTo(w * 0.27f, h * 0.38f)
        cubicTo(w * 0.21f, h * 0.37f, w * 0.20f, h * 0.29f, w * 0.29f, h * 0.24f)
        lineTo(w * 0.43f, h * 0.16f)
        lineTo(w * 0.47f, h * 0.10f)
        lineTo(w * 0.55f, h * 0.17f)
        cubicTo(w * 0.71f, h * 0.24f, w * 0.77f, h * 0.46f, w * 0.72f, h * 0.72f)
        close()
    }
    drawPath(knightPath, brush = bodyBrush)
    drawPath(knightPath, color = strokeColor, style = Stroke(width = w * 0.036f, join = StrokeJoin.Round))
    drawCircle(color = detailColor, radius = w * 0.03f, center = Offset(w * 0.39f, h * 0.25f))
}

private fun DrawScope.drawBishop(w: Float, h: Float, bodyBrush: Brush, strokeColor: Color, detailColor: Color) {
    val bishopPath = Path().apply {
        moveTo(w * 0.28f, h * 0.72f)
        cubicTo(w * 0.33f, h * 0.54f, w * 0.34f, h * 0.40f, w * 0.36f, h * 0.32f)
        cubicTo(w * 0.37f, h * 0.21f, w * 0.44f, h * 0.15f, w * 0.50f, h * 0.14f)
        cubicTo(w * 0.56f, h * 0.15f, w * 0.63f, h * 0.21f, w * 0.64f, h * 0.32f)
        cubicTo(w * 0.66f, h * 0.40f, w * 0.67f, h * 0.54f, w * 0.72f, h * 0.72f)
        close()
    }
    drawPath(bishopPath, brush = bodyBrush)
    drawPath(bishopPath, color = strokeColor, style = Stroke(width = w * 0.035f, join = StrokeJoin.Round))
    drawCircle(brush = bodyBrush, radius = w * 0.055f, center = Offset(w * 0.50f, h * 0.105f))
    drawCircle(
        color = strokeColor,
        radius = w * 0.055f,
        center = Offset(w * 0.50f, h * 0.105f),
        style = Stroke(width = w * 0.028f)
    )
    drawLine(
        color = detailColor,
        start = Offset(w * 0.44f, h * 0.23f),
        end = Offset(w * 0.56f, h * 0.32f),
        strokeWidth = w * 0.036f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawQueen(w: Float, h: Float, bodyBrush: Brush, strokeColor: Color, detailColor: Color) {
    val queenPath = Path().apply {
        moveTo(w * 0.26f, h * 0.72f)
        lineTo(w * 0.22f, h * 0.24f)
        lineTo(w * 0.36f, h * 0.40f)
        lineTo(w * 0.50f, h * 0.17f)
        lineTo(w * 0.64f, h * 0.40f)
        lineTo(w * 0.78f, h * 0.24f)
        lineTo(w * 0.74f, h * 0.72f)
        close()
    }
    drawPath(queenPath, brush = bodyBrush)
    drawPath(queenPath, color = strokeColor, style = Stroke(width = w * 0.035f, join = StrokeJoin.Round))
    listOf(
        Offset(w * 0.22f, h * 0.21f),
        Offset(w * 0.50f, h * 0.135f),
        Offset(w * 0.78f, h * 0.21f)
    ).forEach { center ->
        drawCircle(color = Color(0xFFD4AF37), radius = w * 0.042f, center = center)
        drawCircle(color = strokeColor, radius = w * 0.042f, center = center, style = Stroke(width = w * 0.02f))
    }
    drawLine(
        color = detailColor,
        start = Offset(w * 0.32f, h * 0.60f),
        end = Offset(w * 0.68f, h * 0.60f),
        strokeWidth = w * 0.03f
    )
}

private fun DrawScope.drawKing(w: Float, h: Float, bodyBrush: Brush, strokeColor: Color, detailColor: Color) {
    // Royal cross on top
    drawLine(
        color = Color(0xFFD4AF37),
        start = Offset(w * 0.50f, h * 0.06f),
        end = Offset(w * 0.50f, h * 0.21f),
        strokeWidth = w * 0.055f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFFD4AF37),
        start = Offset(w * 0.42f, h * 0.12f),
        end = Offset(w * 0.58f, h * 0.12f),
        strokeWidth = w * 0.055f,
        cap = StrokeCap.Round
    )

    val kingPath = Path().apply {
        moveTo(w * 0.26f, h * 0.72f)
        cubicTo(w * 0.25f, h * 0.50f, w * 0.23f, h * 0.32f, w * 0.32f, h * 0.25f)
        cubicTo(w * 0.39f, h * 0.20f, w * 0.45f, h * 0.22f, w * 0.50f, h * 0.22f)
        cubicTo(w * 0.55f, h * 0.22f, w * 0.61f, h * 0.20f, w * 0.68f, h * 0.25f)
        cubicTo(w * 0.77f, h * 0.32f, w * 0.75f, h * 0.50f, w * 0.74f, h * 0.72f)
        close()
    }
    drawPath(kingPath, brush = bodyBrush)
    drawPath(kingPath, color = strokeColor, style = Stroke(width = w * 0.036f, join = StrokeJoin.Round))
    drawLine(
        color = detailColor,
        start = Offset(w * 0.34f, h * 0.58f),
        end = Offset(w * 0.66f, h * 0.58f),
        strokeWidth = w * 0.032f
    )
}

private fun computeCapturedPieces(state: ChessGameState, capturedColor: ChessColor): List<ChessPiece> {
    val initialCounts = mapOf(
        ChessPieceType.QUEEN to 1,
        ChessPieceType.ROOK to 2,
        ChessPieceType.BISHOP to 2,
        ChessPieceType.KNIGHT to 2,
        ChessPieceType.PAWN to 8
    )
    val presentCounts = HashMap<ChessPieceType, Int>()
    for (y in 0..7) {
        for (x in 0..7) {
            val p = state.board[y][x]
            if (p != null && p.color == capturedColor && p.type != ChessPieceType.KING) {
                presentCounts[p.type] = (presentCounts[p.type] ?: 0) + 1
            }
        }
    }
    val captured = mutableListOf<ChessPiece>()
    for ((type, initial) in initialCounts) {
        val remaining = presentCounts[type] ?: 0
        val missing = (initial - remaining).coerceAtLeast(0)
        repeat(missing) {
            captured.add(ChessPiece(type, capturedColor))
        }
    }
    return captured
}

@Composable
fun ChessInviteCard(
    peerName: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("chess_invite_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = EmeraldPrimary)
                Text(
                    text = "دعوة لغرفة الشطرنج ثلاثية الأبعاد",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "دعاك $peerName لمباراة شطرنج مباشرة عبر الشبكة المحلية (LAN).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(
                    onClick = onDecline,
                    modifier = Modifier.testTag("chess_invite_decline")
                ) {
                    Text("رفض", color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = onAccept,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    modifier = Modifier.testTag("chess_invite_accept")
                ) {
                    Text("دخول الغرفة")
                }
            }
        }
    }
}
