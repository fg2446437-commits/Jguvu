package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.audio.VoiceNotePlayer
import com.example.data.audio.VoiceNoteRecorder
import com.example.data.audio.formatDurationMillis
import com.example.data.audio.parseDurationMillis
import com.example.data.local.MessageEntity
import com.example.data.network.LanProtocol
import com.example.ui.MessengerViewModel
import com.example.ui.components.ChatWallpaperBackground
import com.example.ui.components.ChatWallpaperPickerDialog
import com.example.ui.components.ChessInviteCard
import com.example.ui.components.GroupInfoDialog
import com.example.ui.components.PeerAvatar
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.StatusOnlineGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    chatId: String,
    viewModel: MessengerViewModel,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onOpenChessRoom: (String) -> Unit = {},
    onOpenAiAssistant: () -> Unit = {},
    allowAiAssistant: Boolean = true,
    modifier: Modifier = Modifier
) {
    val homeState by viewModel.homeUiState.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val chessSessions by viewModel.chessSessions.collectAsStateWithLifecycle()
    val chessSession = chessSessions[chatId]
    val messages by viewModel.observeMessages(chatId).collectAsStateWithLifecycle(initialValue = emptyList())
    val customGroup by viewModel.observeGroup(chatId).collectAsStateWithLifecycle(initialValue = null)
    val groupMembers by viewModel.observeGroupMembers(chatId).collectAsStateWithLifecycle(initialValue = emptyList())

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val voiceRecorder = remember(context) { VoiceNoteRecorder(context.applicationContext) }
    val voicePlayer = remember { VoiceNotePlayer() }
    val playingMessageId by voicePlayer.playingMessageId.collectAsStateWithLifecycle()
    val isVoicePlaying by voicePlayer.isPlaying.collectAsStateWithLifecycle()
    val voicePositionMs by voicePlayer.positionMs.collectAsStateWithLifecycle()
    val voiceDurationMs by voicePlayer.durationMs.collectAsStateWithLifecycle()

    val isBroadcastGroup = chatId == LanProtocol.GROUP_CHAT_ID
    val isCustomGroup = customGroup != null
    val isGroup = isBroadcastGroup || isCustomGroup

    val peerThread = homeState.peerThreads.firstOrNull { it.chatId == chatId }
    val title = when {
        isBroadcastGroup -> stringResource(R.string.group_lan_title)
        customGroup != null -> customGroup!!.name
        else -> peerThread?.title ?: "جهاز محلي"
    }
    val isOnline = when {
        isBroadcastGroup -> homeState.onlineCount > 0
        isCustomGroup -> true
        else -> peerThread?.isOnline == true
    }
    val avatarColor = when {
        isBroadcastGroup -> homeState.groupThread.avatarColor
        customGroup != null -> customGroup!!.colorInt
        else -> peerThread?.avatarColor ?: 0xFF0284C7.toInt()
    }

    val typingInfo = homeState.typingByChat[chatId]
    val subtitle = when {
        typingInfo != null -> if (isGroup) "${typingInfo.senderName} يكتب الآن…" else stringResource(R.string.typing_indicator)
        isBroadcastGroup -> "${homeState.onlineCount} أجهزة متصلة عبر الشبكة"
        isCustomGroup -> "${groupMembers.size} أعضاء في المجموعة المحلية"
        isOnline -> "${stringResource(R.string.status_online)} • ${peerThread?.routeLabel ?: "اتصال مباشر"}"
        else -> "${stringResource(R.string.status_offline)} • محفوظ محلياً"
    }

    var inputText by remember(chatId) { mutableStateOf("") }
    var replyingTo by remember(chatId) { mutableStateOf<MessageEntity?>(null) }
    var selectedMessageForActions by remember { mutableStateOf<MessageEntity?>(null) }
    var previewImageMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var previewFileMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var showGroupInfo by remember { mutableStateOf(false) }
    var showCallPermDeniedDialog by remember { mutableStateOf(false) }
    var showMicPermDeniedDialog by remember { mutableStateOf(false) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var pendingCallIsVideo by remember { mutableStateOf(false) }
    var showChatMenu by remember { mutableStateOf(false) }
    var showConfirmDeleteChat by remember { mutableStateOf(false) }
    val uiScope = rememberCoroutineScope()

    var isRecordingVoice by remember(chatId) { mutableStateOf(false) }
    var recordingElapsedMs by remember(chatId) { mutableLongStateOf(0L) }
    var recordingAmplitude by remember(chatId) { mutableFloatStateOf(0f) }

    val listState = rememberLazyListState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.finishMediaPick()
        if (granted) {
            voicePlayer.stop()
            if (voiceRecorder.startRecording()) {
                isRecordingVoice = true
                recordingElapsedMs = 0L
            }
        } else {
            showMicPermDeniedDialog = true
        }
    }

    val startVoiceRecording: () -> Unit = {
        val hasAudioPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasAudioPerm) {
            if (!isRecordingVoice) {
                voicePlayer.stop()
                if (voiceRecorder.startRecording()) {
                    isRecordingVoice = true
                    recordingElapsedMs = 0L
                }
            }
        } else {
            viewModel.startMediaPick()
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val stopAndSendVoiceRecording: () -> Unit = {
        if (isRecordingVoice) {
            isRecordingVoice = false
            val result = voiceRecorder.stopRecording()
            if (result != null) {
                viewModel.sendVoiceNote(chatId, result.first, result.second, replyingTo)
                replyingTo = null
            }
            recordingElapsedMs = 0L
            recordingAmplitude = 0f
        }
    }

    val cancelVoiceRecording: () -> Unit = {
        isRecordingVoice = false
        voiceRecorder.cancelRecording()
        recordingElapsedMs = 0L
        recordingAmplitude = 0f
    }

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            val started = System.currentTimeMillis()
            while (isRecordingVoice) {
                recordingElapsedMs = System.currentTimeMillis() - started
                recordingAmplitude = voiceRecorder.getNormalizedAmplitude()
                delay(80L)
            }
        }
    }

    DisposableEffect(chatId) {
        onDispose {
            voiceRecorder.cancelRecording()
            voicePlayer.release()
        }
    }

    val isPinned = peerThread?.isPinned == true || (isCustomGroup && homeState.customGroupThreads.any { it.chatId == chatId && it.isPinned })
    val isBlocked = !isGroup && (peerThread?.isBlocked == true || viewModel.isPeerBlocked(chatId))

    val requestCallPermissions = rememberCallPermissionLauncher(
        onPermissionsGranted = {
            if (pendingCallIsVideo) {
                viewModel.startVideoCall(chatId)
            } else {
                viewModel.startVoiceCall(chatId)
            }
        },
        onPermissionsDenied = {
            showCallPermDeniedDialog = true
        }
    )

    val initiateCall: (Boolean) -> Unit = { isVideo ->
        if (!isBlocked) {
            pendingCallIsVideo = isVideo
            requestCallPermissions(isVideo)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        viewModel.finishMediaPick()
        uri?.let {
            viewModel.sendMedia(chatId, it, replyingTo)
            replyingTo = null
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        viewModel.finishMediaPick()
        uri?.let {
            viewModel.sendMedia(chatId, it, replyingTo)
            replyingTo = null
        }
    }

    var pendingCameraUriStr by rememberSaveable { mutableStateOf<String?>(null) }

    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        viewModel.finishMediaPick()
        val captured = pendingCameraUriStr?.let { Uri.parse(it) }
        pendingCameraUriStr = null
        if (success && captured != null) {
            viewModel.sendMedia(chatId, captured, replyingTo)
            replyingTo = null
        }
    }

    val launchChatCamera: () -> Unit = {
        val tempDir = File(context.cacheDir, "camera_temp").apply { mkdirs() }
        val photoFile = File(tempDir, "chat_cam_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
        pendingCameraUriStr = uri.toString()
        viewModel.startMediaPick()
        cameraCaptureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.finishMediaPick()
        if (granted) {
            launchChatCamera()
        } else {
            Toast.makeText(context, "يلزم إذن الكاميرا لالتقاط صورة", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(lifecycleOwner, chatId) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isLifecycleResumed = true
                    viewModel.onChatOpened(chatId)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isLifecycleResumed = false
                    viewModel.setActiveChat(null)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setActiveChat(null)
        }
    }

    LaunchedEffect(chatId, messages.size, isLifecycleResumed) {
        if (isLifecycleResumed) {
            viewModel.onChatOpened(chatId)
        }
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chat_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.clickable(enabled = isCustomGroup) {
                            if (isCustomGroup) showGroupInfo = true
                        }
                    ) {
                        PeerAvatar(
                            name = title,
                            avatarColor = avatarColor,
                            isOnline = isOnline && !isBlocked,
                            isGroup = isGroup,
                            groupIconKey = customGroup?.iconKey ?: "HUB",
                            size = 40.dp,
                            showStatusDot = !isGroup && !isBlocked
                        )
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isPinned) {
                                    Icon(
                                        imageVector = Icons.Rounded.PushPin,
                                        contentDescription = "مثبتة",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (isBlocked) "محظور محلياً" else subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    isBlocked -> MaterialTheme.colorScheme.error
                                    typingInfo != null -> StatusOnlineGreen
                                    isOnline -> StatusOnlineGreen
                                    else -> StatusOfflineSlate
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (isCustomGroup) {
                        IconButton(
                            onClick = { showGroupInfo = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("group_info_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Groups,
                                contentDescription = "أعضاء المجموعة",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else if (!isGroup) {
                        IconButton(
                            onClick = { initiateCall(true) },
                            enabled = !isBlocked,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_call_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = stringResource(R.string.video_call_action),
                                tint = when {
                                    isBlocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                    isOnline -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                                }
                            )
                        }
                        IconButton(
                            onClick = { initiateCall(false) },
                            enabled = !isBlocked,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("voice_call_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = stringResource(R.string.voice_call_action),
                                tint = when {
                                    isBlocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                    isOnline -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                                }
                            )
                        }
                        IconButton(
                            onClick = {
                                onOpenChessRoom(chatId)
                            },
                            enabled = !isBlocked,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chess_game_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SportsEsports,
                                contentDescription = "غرفة الشطرنج ثلاثية الأبعاد",
                                tint = if (!isBlocked) EmeraldPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showChatMenu = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chat_more_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "خيارات إضافية"
                            )
                        }
                        DropdownMenu(
                            expanded = showChatMenu,
                            onDismissRequest = { showChatMenu = false }
                        ) {
                            if (allowAiAssistant) {
                                DropdownMenuItem(
                                    text = { Text("تحليل وتلخيص المحادثة (AI)") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = EmeraldPrimary
                                        )
                                    },
                                    onClick = {
                                        showChatMenu = false
                                        viewModel.analyzeChatConversationForAi(chatId, title)
                                        onOpenAiAssistant()
                                    },
                                    modifier = Modifier.testTag("menu_analyze_chat_ai")
                                )
                            }

                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_wallpaper_title)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Wallpaper,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    showChatMenu = false
                                    showWallpaperDialog = true
                                },
                                modifier = Modifier.testTag("menu_chat_wallpaper")
                            )

                            DropdownMenuItem(
                                text = { Text(if (isPinned) "إلغاء التثبيت" else "تثبيت المحادثة") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PushPin,
                                        contentDescription = null,
                                        tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    showChatMenu = false
                                    viewModel.togglePinChat(chatId)
                                },
                                modifier = Modifier.testTag("menu_pin_chat")
                            )

                            if (!isGroup) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isBlocked) "إلغاء حظر المستخدم" else "حظر المستخدم",
                                            color = if (isBlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Block,
                                            contentDescription = null,
                                            tint = if (isBlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        showChatMenu = false
                                        viewModel.toggleBlockPeer(chatId)
                                    },
                                    modifier = Modifier.testTag("menu_block_peer")
                                )
                            }

                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "مسح المحادثة",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    showChatMenu = false
                                    showConfirmDeleteChat = true
                                },
                                modifier = Modifier.testTag("menu_delete_chat")
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ChatWallpaperBackground(
                wallpaperId = appSettings.chatWallpaperId,
                customImagePath = appSettings.chatWallpaperPath,
                darkTheme = appSettings.isDarkMode,
                modifier = Modifier.matchParentSize()
            )
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                if (isBlocked) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "هذا المستخدم محظور محلياً",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            TextButton(
                                onClick = { viewModel.toggleBlockPeer(chatId) }
                            ) {
                                Text("إلغاء الحظر", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                } else if (!isGroup && !isOnline) {
                    Surface(
                        color = AmberPulse.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiOff,
                                contentDescription = null,
                                tint = AmberPulse,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.offline_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (!isGroup && !isBlocked && chessSession?.pendingInviteFromName != null) {
                    ChessInviteCard(
                        peerName = chessSession.pendingInviteFromName,
                        onAccept = {
                            viewModel.acceptChessInvite(chatId)
                            onOpenChessRoom(chatId)
                        },
                        onDecline = {
                            viewModel.declineChessInvite(chatId)
                        }
                    )
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("chat_messages_list"),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (messages.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillParentMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                                ) {
                                    Text(
                                        text = if (isGroup) {
                                            "أرسل رسالة أو صورة لتصل فوراً لأعضاء المجموعة المتصلين بالشبكة المحلية."
                                        } else {
                                            "ابدأ المحادثة مباشرة عبر الشبكة المحلية بدون الحاجة للإنترنت."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        items(messages, key = { it.messageId }) { message ->
                            val isThisVoiceActive = playingMessageId == message.messageId
                            val isThisVoicePlaying = isThisVoiceActive && isVoicePlaying
                            val thisTotalMs = if (isThisVoiceActive && voiceDurationMs > 0L) {
                                voiceDurationMs
                            } else {
                                parseDurationMillis(message.content)
                            }
                            val fraction = if (isThisVoiceActive && thisTotalMs > 0L) {
                                (voicePositionMs.toFloat() / thisTotalMs.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }

                            MessageBubble(
                                message = message,
                                showSenderName = isGroup && !message.isOutgoing,
                                isVoicePlayingThis = isThisVoicePlaying,
                                isVoiceActiveThis = isThisVoiceActive,
                                voicePlaybackFraction = fraction,
                                voiceCurrentPositionMs = if (isThisVoiceActive) voicePositionMs else 0L,
                                onToggleVoicePlay = {
                                    message.filePath?.let { path ->
                                        voicePlayer.togglePlay(
                                            messageId = message.messageId,
                                            filePath = path,
                                            fallbackDurationMs = parseDurationMillis(message.content)
                                        )
                                    }
                                },
                                onVoiceSeek = { newFraction ->
                                    voicePlayer.seekTo(message.messageId, newFraction)
                                },
                                onReply = { msg -> replyingTo = msg },
                                onLongPressOrSelect = { selectedMessageForActions = message },
                                onImageClick = { previewImageMessage = message },
                                onFileClick = { _, _ ->
                                    previewFileMessage = message
                                },
                                onCallLogCallback = { isVideo ->
                                    if (!isGroup && isOnline && !isBlocked) {
                                        initiateCall(isVideo)
                                    }
                                }
                            )
                        }
                    }
                }

                replyingTo?.let { quoted ->
                    ReplyComposerPreview(
                        quotedMessage = quoted,
                        myName = homeState.identity.deviceName,
                        onDismiss = { replyingTo = null }
                    )
                }

                if (isBlocked) {
                    Surface(
                        tonalElevation = 2.dp,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "لا يمكنك إرسال رسائل أو ملفات لأن هذا المستخدم محظور.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    ChatComposerBar(
                        inputText = inputText,
                        isRecordingVoice = isRecordingVoice,
                        recordingElapsedMs = recordingElapsedMs,
                        recordingAmplitude = recordingAmplitude,
                        onInputChanged = {
                            inputText = it
                            viewModel.onTypingChanged(chatId, it.isNotBlank())
                        },
                        onSendClick = {
                            val toSend = inputText.trim()
                            if (toSend.isNotEmpty()) {
                                viewModel.sendText(chatId, toSend, replyingTo)
                                inputText = ""
                                replyingTo = null
                            }
                        },
                        onPickImage = {
                            viewModel.startMediaPick()
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onTakePhoto = {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) {
                                launchChatCamera()
                            } else {
                                viewModel.startMediaPick()
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        onPickFile = {
                            viewModel.startMediaPick()
                            filePickerLauncher.launch(arrayOf("*/*"))
                        },
                        onStartVoiceRecording = startVoiceRecording,
                        onStopAndSendVoiceRecording = stopAndSendVoiceRecording,
                        onCancelVoiceRecording = cancelVoiceRecording
                    )
                }
            }
        }
    }

    if (showConfirmDeleteChat) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteChat = false },
            title = { Text("حذف المحادثة") },
            text = { Text("هل أنت متأكد من رغبتك في حذف هذه المحادثة وجميع رسائلها نهائياً؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmDeleteChat = false
                        viewModel.deleteChat(chatId)
                        onBack()
                    }
                ) {
                    Text("حذف", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteChat = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    selectedMessageForActions?.let { msg ->
        AlertDialog(
            onDismissRequest = { selectedMessageForActions = null },
            title = { Text("خيارات الرسالة") },
            text = {
                Column {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.reply_action)) },
                        leadingContent = {
                            Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                replyingTo = msg
                                selectedMessageForActions = null
                            }
                            .testTag("action_reply_message")
                    )
                    if (allowAiAssistant && (msg.type == LanProtocol.MSG_TYPE_TEXT || msg.type == LanProtocol.MSG_TYPE_VOICE)) {
                        ListItem(
                            headlineContent = {
                                Text(
                                    if (msg.type == LanProtocol.MSG_TYPE_VOICE) {
                                        "تحليل وتفريغ الصوت بالذكاء الاصطناعي"
                                    } else {
                                        "تحليل واستخراج المهام (AI)"
                                    }
                                )
                            },
                            leadingContent = {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = EmeraldPrimary
                                )
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val senderLabel = if (msg.isOutgoing) homeState.identity.deviceName else msg.senderName
                                    selectedMessageForActions = null
                                    viewModel.analyzeChatMessageInAi(msg, senderLabel)
                                    onOpenAiAssistant()
                                }
                                .testTag("action_analyze_message_ai")
                        )
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.copy_action)) },
                        leadingContent = {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val textToCopy = msg.fileName ?: msg.content
                                clipboard.setText(AnnotatedString(textToCopy))
                                selectedMessageForActions = null
                            }
                            .testTag("action_copy_message")
                    )
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(R.string.delete_local_action),
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingContent = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                viewModel.deleteMessageLocally(msg.messageId)
                                selectedMessageForActions = null
                            }
                            .testTag("action_delete_message")
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedMessageForActions = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showGroupInfo && customGroup != null) {
        GroupInfoDialog(
            group = customGroup!!,
            members = groupMembers,
            allPeers = homeState.allPeers,
            myDeviceId = homeState.identity.deviceId,
            onDismiss = { showGroupInfo = false },
            onRenameGroup = { newName -> viewModel.renameCustomGroup(chatId, newName) },
            onAddMembers = { peers -> viewModel.addMembersToGroup(chatId, peers) }
        )
    }

    if (showCallPermDeniedDialog) {
        AlertDialog(
            onDismissRequest = { showCallPermDeniedDialog = false },
            title = { Text(stringResource(R.string.call_permission_denied_title)) },
            text = { Text(stringResource(R.string.call_permission_denied_msg)) },
            confirmButton = {
                TextButton(onClick = { showCallPermDeniedDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    previewImageMessage?.let { imgMsg ->
        val imgPath = imgMsg.filePath
        if (!imgPath.isNullOrBlank()) {
            FullscreenImageViewerDialog(
                message = imgMsg,
                imagePath = imgPath,
                onOpenExternal = {
                    openLocalFile(context, imgPath, imgMsg.mimeType ?: "image/*")
                },
                onDismiss = { previewImageMessage = null }
            )
        }
    }

    if (showMicPermDeniedDialog) {
        AlertDialog(
            onDismissRequest = { showMicPermDeniedDialog = false },
            title = { Text(stringResource(R.string.record_voice_note)) },
            text = { Text(stringResource(R.string.mic_permission_needed)) },
            confirmButton = {
                TextButton(onClick = { showMicPermDeniedDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showWallpaperDialog) {
        ChatWallpaperPickerDialog(
            currentWallpaperId = appSettings.chatWallpaperId,
            customImagePath = appSettings.chatWallpaperPath,
            isDarkTheme = appSettings.isDarkMode,
            onSelectPreset = viewModel::selectChatWallpaperPreset,
            onSelectCustomImage = viewModel::setCustomChatWallpaper,
            onDismiss = { showWallpaperDialog = false }
        )
    }

    previewFileMessage?.let { fileMsg ->
        FullscreenFileViewerDialog(
            message = fileMsg,
            onOpenExternal = {
                fileMsg.filePath?.let { path ->
                    openLocalFile(context, path, fileMsg.mimeType ?: "application/octet-stream")
                } ?: false
            },
            onDismiss = { previewFileMessage = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageEntity,
    showSenderName: Boolean,
    isVoicePlayingThis: Boolean,
    isVoiceActiveThis: Boolean,
    voicePlaybackFraction: Float,
    voiceCurrentPositionMs: Long,
    onToggleVoicePlay: () -> Unit,
    onVoiceSeek: (Float) -> Unit,
    onReply: (MessageEntity) -> Unit,
    onLongPressOrSelect: () -> Unit,
    onImageClick: (String) -> Unit,
    onFileClick: (String, String) -> Unit,
    onCallLogCallback: (Boolean) -> Unit
) {
    val chatPalette = LocalChatPalette.current
    val isOutgoing = message.isOutgoing
    val bubbleShape = if (isOutgoing) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    }

    val bubbleColor = if (isOutgoing) chatPalette.outgoingBubble else chatPalette.incomingBubble
    val textColor = if (isOutgoing) chatPalette.onOutgoingBubble else chatPalette.onIncomingBubble

    val offsetX = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thresholdPx = with(density) { 48.dp.toPx() }
    val maxOffsetPx = with(density) { 76.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(message.messageId) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        coroutineScope.launch {
                            if (kotlin.math.abs(offsetX.value) >= thresholdPx) {
                                onReply(message)
                            }
                            offsetX.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessLow
                                )
                            )
                        }
                    },
                    onDragCancel = {
                        coroutineScope.launch {
                            offsetX.animateTo(0f, animationSpec = spring(stiffness = 500f))
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        coroutineScope.launch {
                            val current = offsetX.value
                            val newOffset = (current + dragAmount * 0.65f).coerceIn(-maxOffsetPx, maxOffsetPx)
                            offsetX.snapTo(newOffset)
                        }
                    }
                )
            }
    ) {
        val currentOffset = offsetX.value
        val absOffset = kotlin.math.abs(currentOffset)
        val progress = (absOffset / thresholdPx).coerceIn(0f, 1f)

        if (progress > 0.06f) {
            val isSlidingRight = currentOffset > 0
            Box(
                modifier = Modifier
                    .align(if (isSlidingRight) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 14.dp)
                    .size(36.dp)
                    .graphicsLayer {
                        scaleX = 0.5f + (progress * 0.5f)
                        scaleY = 0.5f + (progress * 0.5f)
                        alpha = progress
                    }
                    .clip(CircleShape)
                    .background(chatPalette.replyStripe.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Reply,
                    contentDescription = stringResource(R.string.reply_action),
                    tint = chatPalette.replyStripe,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = currentOffset },
            horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 98.dp, max = 300.dp)
                    .clip(bubbleShape)
                    .background(bubbleColor)
                    .combinedClickable(
                        onClick = {
                            when (message.type) {
                                LanProtocol.MSG_TYPE_IMAGE ->
                                    message.filePath?.let(onImageClick) ?: onLongPressOrSelect()
                                LanProtocol.MSG_TYPE_FILE ->
                                    message.filePath?.let {
                                        onFileClick(it, message.mimeType ?: "application/octet-stream")
                                    } ?: onLongPressOrSelect()
                                else -> onLongPressOrSelect()
                            }
                        },
                        onLongClick = onLongPressOrSelect
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                if (showSenderName) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }

                if (!message.replyToPreview.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.08f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(28.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(chatPalette.replyStripe)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = message.replyToSenderName ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = chatPalette.replyStripe,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = message.replyToPreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = textColor.copy(alpha = 0.8f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                when (message.type) {
                    LanProtocol.MSG_TYPE_IMAGE -> {
                        val filePath = message.filePath
                        if (!filePath.isNullOrBlank()) {
                            AsyncImage(
                                model = File(filePath),
                                contentDescription = message.fileName ?: "صورة مرسلة",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        if (!message.fileName.isNullOrBlank()) {
                            Text(
                                text = "${message.fileName} • ${formatFileSize(message.fileSize)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = textColor.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    LanProtocol.MSG_TYPE_FILE -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.InsertDriveFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = message.fileName ?: message.content,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = formatFileSize(message.fileSize),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    LanProtocol.MSG_TYPE_CALL -> {
                        val isVideoCall = message.mimeType == LanProtocol.CALL_TYPE_VIDEO
                        val outcome = message.fileName ?: LanProtocol.CALL_OUTCOME_COMPLETED
                        val isMissedOrRejected = outcome != LanProtocol.CALL_OUTCOME_COMPLETED
                        val accentColor = if (isMissedOrRejected) ErrorCoral else StatusOnlineGreen
                        val directionIcon = when {
                            outcome == LanProtocol.CALL_OUTCOME_MISSED && !isOutgoing -> Icons.Rounded.CallMissed
                            isOutgoing -> Icons.Rounded.CallMade
                            else -> Icons.Rounded.CallReceived
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onCallLogCallback(isVideoCall) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(accentColor.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isVideoCall) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = message.content,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isMissedOrRejected) ErrorCoral else MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = directionIcon,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (isOutgoing) "مكالمة صادرة" else "مكالمة واردة",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    LanProtocol.MSG_TYPE_VOICE -> {
                        val accentColor = if (isOutgoing) chatPalette.replyStripe else MaterialTheme.colorScheme.primary
                        Row(
                            modifier = Modifier
                                .widthIn(min = 215.dp, max = 285.dp)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledIconButton(
                                onClick = onToggleVoicePlay,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = accentColor,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .size(44.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("voice_play_button_${message.messageId}")
                            ) {
                                Icon(
                                    imageVector = if (isVoicePlayingThis) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.voice_note_label)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Slider(
                                    value = voicePlaybackFraction,
                                    onValueChange = onVoiceSeek,
                                    colors = SliderDefaults.colors(
                                        thumbColor = accentColor,
                                        activeTrackColor = accentColor,
                                        inactiveTrackColor = textColor.copy(alpha = 0.24f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(26.dp)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isVoiceActiveThis && voiceCurrentPositionMs > 0L) {
                                            "${formatDurationMillis(voiceCurrentPositionMs)} / ${message.content}"
                                        } else {
                                            message.content
                                        },
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = textColor.copy(alpha = 0.78f)
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatTimeShort(message.timestamp),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.68f)
                    )
                    if (isOutgoing) {
                        MessageStatusIcon(status = message.status)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyComposerPreview(
    quotedMessage: MessageEntity,
    myName: String,
    onDismiss: () -> Unit
) {
    val chatPalette = LocalChatPalette.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(36.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(chatPalette.replyStripe)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (quotedMessage.isOutgoing) myName else quotedMessage.senderName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = chatPalette.replyStripe
                )
                Text(
                    text = when (quotedMessage.type) {
                        LanProtocol.MSG_TYPE_VOICE -> "رسالة صوتية (${quotedMessage.content})"
                        LanProtocol.MSG_TYPE_IMAGE -> "صورة: ${quotedMessage.fileName ?: "مرفق"}"
                        LanProtocol.MSG_TYPE_FILE -> "ملف: ${quotedMessage.fileName ?: "مرفق"}"
                        else -> quotedMessage.content
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel))
            }
        }
    }
}

@Composable
private fun ChatComposerBar(
    inputText: String,
    isRecordingVoice: Boolean,
    recordingElapsedMs: Long,
    recordingAmplitude: Float,
    onInputChanged: (String) -> Unit,
    onSendClick: () -> Unit,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFile: () -> Unit,
    onStartVoiceRecording: () -> Unit,
    onStopAndSendVoiceRecording: () -> Unit,
    onCancelVoiceRecording: () -> Unit
) {
    Surface(
        tonalElevation = 3.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        if (isRecordingVoice) {
            val infiniteTransition = rememberInfiniteTransition(label = "rec_pulse")
            val pulseAlpha by infiniteTransition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 550),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "rec_dot_alpha"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("voice_recording_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onCancelVoiceRecording,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cancel_voice_recording_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cancel),
                        tint = ErrorCoral
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(ErrorCoral.copy(alpha = pulseAlpha))
                    )
                    Text(
                        text = formatDurationMillis(recordingElapsedMs.coerceAtLeast(1000L)),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val weights = listOf(0.45f, 0.85f, 0.6f, 1.0f, 0.7f, 0.9f, 0.5f, 0.8f)
                        weights.forEach { w ->
                            val barScale = (0.28f + recordingAmplitude * w * 0.72f).coerceIn(0.25f, 1f)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height((22f * barScale).dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.82f))
                            )
                        }
                    }
                    Text(
                        text = "جاري التسجيل…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledIconButton(
                    onClick = onStopAndSendVoiceRecording,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("send_voice_note_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.send_message)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onPickImage,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("attach_image_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = stringResource(R.string.attach_image),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = onTakePhoto,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("attach_camera_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = "التقاط صورة",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = onPickFile,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("attach_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AttachFile,
                        contentDescription = stringResource(R.string.attach_file),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputChanged,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.message_placeholder),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("message_input")
                )

                if (inputText.isNotBlank()) {
                    FilledIconButton(
                        onClick = onSendClick,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_message_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.send_message)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    val pressStartedAt = System.currentTimeMillis()
                                    onStartVoiceRecording()
                                    val up = waitForUpOrCancellation()
                                    val heldDuration = System.currentTimeMillis() - pressStartedAt
                                    if (up != null && heldDuration >= 500L) {
                                        onStopAndSendVoiceRecording()
                                    }
                                }
                            }
                            .testTag("record_voice_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = stringResource(R.string.record_voice_note),
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullscreenImageViewerDialog(
    message: MessageEntity,
    imagePath: String,
    onOpenExternal: () -> Boolean,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.95f))
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("fullscreen_image_viewer")
        ) {
            AsyncImage(
                model = File(imagePath),
                contentDescription = message.fileName ?: "معاينة الصورة",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 64.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = message.fileName ?: "صورة مستلمة",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatFileSize(message.fileSize)} • ${formatTimeShort(message.timestamp)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { onOpenExternal() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = stringResource(R.string.open_external_app),
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cancel),
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullscreenFileViewerDialog(
    message: MessageEntity,
    onOpenExternal: () -> Boolean,
    onDismiss: () -> Unit
) {
    val filePath = message.filePath.orEmpty()
    val file = remember(filePath) { File(filePath) }
    val previewText = remember(filePath, message.mimeType) {
        readTextPreviewIfSupported(file, message.mimeType)
    }
    var noExternalAppError by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("fullscreen_file_viewer"),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = message.fileName ?: stringResource(R.string.file_viewer_title),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatFileSize(message.fileSize),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cancel)
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                noExternalAppError = !onOpenExternal()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = stringResource(R.string.open_external_app),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.InsertDriveFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = message.fileName ?: "ملف",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${message.mimeType ?: "application/octet-stream"} • ${formatFileSize(message.fileSize)}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (noExternalAppError) {
                    Surface(
                        color = AmberPulse.copy(alpha = 0.16f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.no_external_app_found),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (previewText != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                shape = MaterialTheme.shapes.medium
                            )
                    ) {
                        Text(
                            text = previewText,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.InsertDriveFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = if (file.exists()) {
                                    "الملف محفوظ محلياً وجاهز للفتح"
                                } else {
                                    "تعذر العثور على الملف محلياً"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Button(
                    onClick = { noExternalAppError = !onOpenExternal() },
                    enabled = file.exists(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.open_external_app))
                }
            }
        }
    }
}

private fun readTextPreviewIfSupported(file: File, mimeType: String?): String? {
    if (!file.exists() || !file.isFile || file.length() > 256 * 1024L) return null
    val ext = file.extension.lowercase()
    val isText = (mimeType?.startsWith("text/") == true) ||
        mimeType == "application/json" ||
        ext in setOf("txt", "json", "xml", "md", "csv", "log", "kt", "java", "yaml", "yml")
    if (!isText) return null
    return runCatching {
        file.readText(Charsets.UTF_8).take(16_384)
    }.getOrNull()
}

private fun openLocalFile(context: Context, filePath: String, mimeType: String): Boolean {
    return runCatching {
        val file = File(filePath)
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, file.name)
        context.startActivity(chooser)
        true
    }.getOrDefault(false)
}
