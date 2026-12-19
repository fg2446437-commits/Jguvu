package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.LanAppContainer
import com.example.data.network.CallUiState
import com.example.data.network.LanCallManager
import com.example.data.network.LanProtocol
import com.example.ui.MessengerViewModel
import com.example.ui.components.PeerAvatar
import com.example.ui.theme.EmeraldContainerDark
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusOnlineGreen
import kotlin.math.roundToInt

@Composable
fun rememberCallPermissionLauncher(
    onPermissionsGranted: () -> Unit,
    onPermissionsDenied: () -> Unit
): (isVideo: Boolean) -> Unit {
    val context = LocalContext.current
    val currentOnGranted by rememberUpdatedState(onPermissionsGranted)
    val currentOnDenied by rememberUpdatedState(onPermissionsDenied)

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        LanAppContainer.getInstance(context).authLockManager.finishMediaPick()
        val allGranted = results.isNotEmpty() && results.values.all { it }
        if (allGranted) {
            currentOnGranted()
        } else {
            currentOnDenied()
        }
    }

    return { isVideo ->
        val required = if (isVideo) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        val missing = required.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            currentOnGranted()
        } else {
            LanAppContainer.getInstance(context).authLockManager.startMediaPick()
            launcher.launch(missing.toTypedArray())
        }
    }
}

@Composable
fun CallScreenHost(
    callState: CallUiState,
    remoteVideoFrame: Bitmap?,
    viewModel: MessengerViewModel,
    autoAnswerPending: Boolean,
    onAutoAnswerConsumed: () -> Unit
) {
    val context = LocalContext.current
    var showDeniedDialog by remember { mutableStateOf(false) }

    val acceptLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        LanAppContainer.getInstance(context).authLockManager.finishMediaPick()
        if (results.values.all { it }) {
            viewModel.acceptCall()
        } else {
            showDeniedDialog = true
        }
    }

    val attemptAcceptCall: (String) -> Unit = { callType ->
        val needed = if (callType == LanProtocol.CALL_TYPE_VIDEO) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            viewModel.acceptCall()
        } else {
            LanAppContainer.getInstance(context).authLockManager.startMediaPick()
            acceptLauncher.launch(missing.toTypedArray())
        }
    }

    LaunchedEffect(autoAnswerPending, callState) {
        if (autoAnswerPending && callState is CallUiState.IncomingRinging) {
            onAutoAnswerConsumed()
            attemptAcceptCall(callState.callType)
        } else if (autoAnswerPending && callState !is CallUiState.IncomingRinging) {
            onAutoAnswerConsumed()
        }
    }

    if (callState !is CallUiState.Idle) {
        KeepScreenOnEffect()
        BackHandler {
            // Keep active call safe from accidental back dismissal; user ends explicitly via End Call
        }
    }

    when (callState) {
        CallUiState.Idle -> Unit

        is CallUiState.IncomingRinging -> {
            IncomingCallScreen(
                incoming = callState,
                onAccept = { attemptAcceptCall(callState.callType) },
                onReject = viewModel::rejectCall
            )
        }

        is CallUiState.OutgoingRinging -> {
            ActiveCallScreen(
                peerName = callState.peerName,
                peerAvatarColor = callState.peerAvatarColor,
                callType = callState.callType,
                statusText = stringResource(R.string.outgoing_ringing),
                isConnected = false,
                isMuted = false,
                isCameraOff = callState.callType != LanProtocol.CALL_TYPE_VIDEO,
                isFrontCamera = true,
                isSpeakerOn = callState.callType == LanProtocol.CALL_TYPE_VIDEO,
                peerMuted = false,
                peerCameraOff = true,
                remoteVideoFrame = null,
                onToggleMute = {},
                onToggleCamera = {},
                onFlipCamera = {},
                onToggleSpeaker = {},
                onEndCall = viewModel::endCall,
                bindCameraPreview = { _, _, _, _ -> },
                unbindCameraPreview = {}
            )
        }

        is CallUiState.ActiveCall -> {
            ActiveCallScreen(
                peerName = callState.peerName,
                peerAvatarColor = callState.peerAvatarColor,
                callType = callState.callType,
                statusText = LanCallManager.formatCallDuration(callState.durationSeconds),
                isConnected = true,
                isMuted = callState.isMuted,
                isCameraOff = callState.isCameraOff,
                isFrontCamera = callState.isFrontCamera,
                isSpeakerOn = callState.isSpeakerOn,
                peerMuted = callState.peerMuted,
                peerCameraOff = callState.peerCameraOff,
                remoteVideoFrame = remoteVideoFrame,
                onToggleMute = viewModel::toggleCallMute,
                onToggleCamera = viewModel::toggleCallCamera,
                onFlipCamera = viewModel::flipCallCamera,
                onToggleSpeaker = viewModel::toggleCallSpeaker,
                onEndCall = viewModel::endCall,
                bindCameraPreview = viewModel::bindCallCameraPreview,
                unbindCameraPreview = viewModel::unbindCallCameraPreview
            )
        }
    }

    if (showDeniedDialog) {
        AlertDialog(
            onDismissRequest = { showDeniedDialog = false },
            title = { Text(stringResource(R.string.call_permission_denied_title)) },
            text = { Text(stringResource(R.string.call_permission_denied_msg)) },
            confirmButton = {
                TextButton(onClick = { showDeniedDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            dismissButton = if (callState is CallUiState.IncomingRinging) {
                {
                    TextButton(
                        onClick = {
                            showDeniedDialog = false
                            viewModel.rejectCall()
                        }
                    ) {
                        Text(stringResource(R.string.reject_call))
                    }
                }
            } else null
        )
    }
}

@Composable
private fun IncomingCallScreen(
    incoming: CallUiState.IncomingRinging,
    onAccept: () -> Unit,
    onReject: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "incoming_ring")
    val ringScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_scale"
    )
    val ringAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_alpha"
    )

    val isVideo = incoming.callType == LanProtocol.CALL_TYPE_VIDEO
    val backdrop = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF061B17),
            Color(0xFF0B141A),
            Color(0xFF071218)
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdrop)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 28.dp)
            .testTag("incoming_call_screen")
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = EmeraldPrimary.copy(alpha = 0.18f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Wifi,
                        contentDescription = null,
                        tint = StatusOnlineGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isVideo) {
                            stringResource(R.string.incoming_video_call)
                        } else {
                            stringResource(R.string.incoming_voice_call)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(42.dp))

            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(126.dp)
                        .scale(ringScale)
                        .clip(CircleShape)
                        .background(StatusOnlineGreen.copy(alpha = ringAlpha))
                )
                PeerAvatar(
                    name = incoming.peerName,
                    avatarColor = incoming.peerAvatarColor,
                    isOnline = true,
                    size = 112.dp,
                    showStatusDot = false
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = incoming.peerName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "اتصال مباشر عبر الشبكة المحلية",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f)
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 28.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(ErrorCoral)
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onReject)
                        .testTag("reject_call_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CallEnd,
                        contentDescription = stringResource(R.string.reject_call),
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.reject_call),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(StatusOnlineGreen)
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onAccept)
                        .testTag("accept_call_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                        contentDescription = stringResource(R.string.accept_call),
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.accept_call),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ActiveCallScreen(
    peerName: String,
    peerAvatarColor: Int,
    callType: String,
    statusText: String,
    isConnected: Boolean,
    isMuted: Boolean,
    isCameraOff: Boolean,
    isFrontCamera: Boolean,
    isSpeakerOn: Boolean,
    peerMuted: Boolean,
    peerCameraOff: Boolean,
    remoteVideoFrame: Bitmap?,
    onToggleMute: () -> Unit,
    onToggleCamera: () -> Unit,
    onFlipCamera: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onEndCall: () -> Unit,
    bindCameraPreview: (androidx.lifecycle.LifecycleOwner, PreviewView, Boolean, Boolean) -> Unit,
    unbindCameraPreview: () -> Unit
) {
    val isVideoCall = callType == LanProtocol.CALL_TYPE_VIDEO

    val voicePulse = rememberInfiniteTransition(label = "voice_pulse")
    val pulseScale by voicePulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.26f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B141A))
            .testTag("active_call_screen")
    ) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val pipWidthDp = 114.dp
        val pipHeightDp = 160.dp
        val pipWidthPx = with(density) { pipWidthDp.toPx() }
        val pipHeightPx = with(density) { pipHeightDp.toPx() }
        val marginPx = with(density) { 16.dp.toPx() }

        var pipOffsetX by remember(maxWidthPx) {
            mutableFloatStateOf((maxWidthPx - pipWidthPx - marginPx).coerceAtLeast(marginPx))
        }
        var pipOffsetY by remember(maxHeightPx) {
            mutableFloatStateOf(with(density) { 108.dp.toPx() })
        }

        if (isVideoCall && isConnected && !peerCameraOff && remoteVideoFrame != null) {
            Image(
                bitmap = remoteVideoFrame.asImageBitmap(),
                contentDescription = peerName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.55f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.65f)
                            )
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                EmeraldContainerDark.copy(alpha = 0.55f),
                                Color(0xFF0B141A),
                                Color(0xFF091015)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isConnected) {
                            Box(
                                modifier = Modifier
                                    .size(134.dp)
                                    .scale(pulseScale)
                                    .clip(CircleShape)
                                    .background(EmeraldPrimary.copy(alpha = 0.2f))
                            )
                        }
                        PeerAvatar(
                            name = peerName,
                            avatarColor = peerAvatarColor,
                            isOnline = isConnected,
                            size = 114.dp,
                            showStatusDot = false
                        )
                    }
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = peerName,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = statusText,
                        fontFamily = if (isConnected) JetBrainsMonoFontFamily else null,
                        style = MaterialTheme.typography.titleMedium,
                        color = StatusOnlineGreen
                    )
                    if (isVideoCall && isConnected && peerCameraOff) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = stringResource(R.string.peer_camera_off_badge),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // Top call header overlay
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isVideoCall && isConnected && remoteVideoFrame != null && !peerCameraOff) {
                Text(
                    text = peerName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = statusText,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }
            if (peerMuted) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MicOff,
                            contentDescription = null,
                            tint = ErrorCoral,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(R.string.peer_muted_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Draggable local CameraX PIP preview in Video Call mode
        if (isVideoCall && isConnected) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(pipOffsetX.roundToInt(), pipOffsetY.roundToInt()) }
                    .size(pipWidthDp, pipHeightDp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF1F2C34))
                    .border(2.dp, EmeraldPrimary.copy(alpha = 0.85f), RoundedCornerShape(18.dp))
                    .pointerInput(maxWidthPx, maxHeightPx) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            pipOffsetX = (pipOffsetX + dragAmount.x)
                                .coerceIn(marginPx, (maxWidthPx - pipWidthPx - marginPx).coerceAtLeast(marginPx))
                            pipOffsetY = (pipOffsetY + dragAmount.y)
                                .coerceIn(marginPx, (maxHeightPx - pipHeightPx - marginPx * 8).coerceAtLeast(marginPx))
                        }
                    }
                    .testTag("local_video_pip"),
                contentAlignment = Alignment.Center
            ) {
                if (!isCameraOff) {
                    CameraPreviewPip(
                        isFrontCamera = isFrontCamera,
                        isCameraOff = isCameraOff,
                        bindCameraPreview = bindCameraPreview,
                        unbindCameraPreview = unbindCameraPreview
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.VideocamOff,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "الكاميرا متوقفة",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }
            }
        }

        // Bottom WhatsApp-style floating control bar
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            shape = RoundedCornerShape(32.dp),
            color = Color(0xFF1F2C34).copy(alpha = 0.92f),
            tonalElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallControlIconButton(
                    icon = if (isSpeakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.PhoneInTalk,
                    contentDescription = if (isSpeakerOn) {
                        stringResource(R.string.speaker_on)
                    } else {
                        stringResource(R.string.earpiece_on)
                    },
                    isActive = isSpeakerOn,
                    enabled = isConnected,
                    testTag = "call_speaker_button",
                    onClick = onToggleSpeaker
                )

                if (isVideoCall) {
                    CallControlIconButton(
                        icon = if (isCameraOff) Icons.Rounded.VideocamOff else Icons.Rounded.Videocam,
                        contentDescription = if (isCameraOff) {
                            stringResource(R.string.camera_on)
                        } else {
                            stringResource(R.string.camera_off)
                        },
                        isActive = isCameraOff,
                        enabled = isConnected,
                        testTag = "call_camera_toggle_button",
                        onClick = onToggleCamera
                    )

                    CallControlIconButton(
                        icon = Icons.Rounded.Cameraswitch,
                        contentDescription = stringResource(R.string.flip_camera),
                        isActive = false,
                        enabled = isConnected && !isCameraOff,
                        testTag = "call_flip_camera_button",
                        onClick = onFlipCamera
                    )
                }

                CallControlIconButton(
                    icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = if (isMuted) {
                        stringResource(R.string.unmute_mic)
                    } else {
                        stringResource(R.string.mute_mic)
                    },
                    isActive = isMuted,
                    enabled = isConnected,
                    testTag = "call_mute_button",
                    onClick = onToggleMute
                )

                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(ErrorCoral)
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onEndCall)
                        .testTag("end_call_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CallEnd,
                        contentDescription = stringResource(R.string.end_call),
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraPreviewPip(
    isFrontCamera: Boolean,
    isCameraOff: Boolean,
    bindCameraPreview: (androidx.lifecycle.LifecycleOwner, PreviewView, Boolean, Boolean) -> Unit,
    unbindCameraPreview: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(lifecycleOwner, previewView, isFrontCamera, isCameraOff) {
        bindCameraPreview(lifecycleOwner, previewView, isFrontCamera, isCameraOff)
    }

    DisposableEffect(Unit) {
        onDispose {
            unbindCameraPreview()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun CallControlIconButton(
    icon: ImageVector,
    contentDescription: String,
    isActive: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val bgColor = when {
        !enabled -> Color.White.copy(alpha = 0.07f)
        isActive -> Color.White
        else -> Color.White.copy(alpha = 0.16f)
    }
    val iconTint = when {
        !enabled -> Color.White.copy(alpha = 0.35f)
        isActive -> Color(0xFF111B21)
        else -> Color.White
    }

    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(50.dp)
            .clip(CircleShape)
            .background(bgColor)
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun KeepScreenOnEffect() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
