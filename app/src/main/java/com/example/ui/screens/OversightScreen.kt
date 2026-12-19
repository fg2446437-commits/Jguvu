package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.audio.VoiceNotePlayer
import com.example.data.audio.formatDurationMillis
import com.example.data.network.CallUiState
import com.example.data.network.LanCallManager
import com.example.data.network.LanProtocol
import com.example.data.network.NetworkRouteChannel
import com.example.data.network.PeerTransportMeta
import com.example.data.security.LiveOversightEvent
import com.example.data.security.OversightAuthResult
import com.example.data.security.OversightConversationThread
import com.example.data.security.OversightThreadAggregator
import com.example.data.security.SecurityWatchdogAlert
import com.example.data.security.WatchdogSeverity
import com.example.ui.MessengerHomeUiState
import com.example.ui.MessengerViewModel
import com.example.ui.OversightFeedUiState
import com.example.ui.components.PeerAvatar
import com.example.ui.components.RadarPulseDot
import com.example.ui.components.avatarIconForKey
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldPrimaryDark
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusOnlineGreen
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class OversightFilterTab {
    ALL,
    GROUPS,
    PRIVATE
}

@Composable
fun OversightRouteScreen(
    viewModel: MessengerViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val homeState by viewModel.homeUiState.collectAsStateWithLifecycle()
    val session by viewModel.oversightSession.collectAsStateWithLifecycle()
    val feedState by viewModel.oversightFeedUiState.collectAsStateWithLifecycle()
    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val remoteVideoFrame by viewModel.remoteVideoFrame.collectAsStateWithLifecycle()
    val securityAlerts by viewModel.securityAlerts.collectAsStateWithLifecycle()
    val peerTransportMeta by viewModel.peerTransportMeta.collectAsStateWithLifecycle()
    val activeTcpPort by viewModel.activeTcpPort.collectAsStateWithLifecycle()
    val hybridRelayReachable by viewModel.hybridRelayReachable.collectAsStateWithLifecycle()
    val voicePlayer = remember { VoiceNotePlayer() }

    // Lock, stop playback, and wipe ephemeral live/mirrored state immediately whenever leaving Oversight screen
    DisposableEffect(Unit) {
        onDispose {
            voicePlayer.release()
            viewModel.lockOversight()
        }
    }

    val exitAndLock: () -> Unit = {
        voicePlayer.stop()
        viewModel.lockOversight()
        onBack()
    }

    BackHandler(onBack = exitAndLock)

    if (session != null && viewModel.isOversightSessionValid(session) && feedState.isUnlocked) {
        LiveOversightDashboard(
            homeState = homeState,
            feedState = feedState,
            callState = callState,
            remoteVideoFrame = remoteVideoFrame,
            securityAlerts = securityAlerts,
            peerTransportMeta = peerTransportMeta,
            activeTcpPort = activeTcpPort,
            hybridRelayReachable = hybridRelayReachable,
            voicePlayer = voicePlayer,
            onClearAlerts = viewModel::clearSecurityAlerts,
            onSuppressAutoLock = viewModel::suppressNextAutoLock,
            onLockAndExit = exitAndLock,
            modifier = modifier
        )
    } else {
        LaunchedEffect(Unit) {
            voicePlayer.stop()
        }
        OversightPasswordGateContent(
            onVerifyPassword = viewModel::unlockOversight,
            onBack = exitAndLock,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OversightPasswordGateContent(
    onVerifyPassword: (String) -> OversightAuthResult,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lockoutSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(lockoutSeconds) {
        if (lockoutSeconds > 0) {
            delay(1_000L)
            lockoutSeconds = (lockoutSeconds - 1).coerceAtLeast(0)
            errorMessage = if (lockoutSeconds == 0) {
                null
            } else {
                "تم تقييد المحاولات مؤقتاً. انتظر $lockoutSeconds ثانية."
            }
        }
    }

    val submitUnlock: () -> Unit = {
        focusManager.clearFocus()
        when (val result = onVerifyPassword(passwordInput)) {
            is OversightAuthResult.Unlocked -> {
                passwordInput = ""
                errorMessage = null
                lockoutSeconds = 0
            }
            is OversightAuthResult.Denied -> {
                passwordInput = ""
                errorMessage = result.message
                if (result.lockoutSecondsRemaining > 0) {
                    lockoutSeconds = result.lockoutSecondsRemaining
                }
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("oversight_password_gate"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("oversight_gate_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.oversight_settings_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(EmeraldPrimary, EmeraldPrimaryDark))
                        )
                        .border(2.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.oversight_gate_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = stringResource(R.string.oversight_gate_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = {
                                passwordInput = it
                                if (lockoutSeconds == 0) errorMessage = null
                            },
                            label = { Text(stringResource(R.string.oversight_password_label)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (passwordVisible) "إخفاء" else "إظهار"
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { submitUnlock() }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("oversight_password_input")
                        )

                        AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }

                        Button(
                            onClick = submitUnlock,
                            enabled = lockoutSeconds == 0,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldPrimary,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("oversight_unlock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.oversight_unlock_action),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveOversightDashboard(
    homeState: MessengerHomeUiState,
    feedState: OversightFeedUiState,
    callState: CallUiState,
    remoteVideoFrame: Bitmap?,
    securityAlerts: List<SecurityWatchdogAlert>,
    peerTransportMeta: Map<String, PeerTransportMeta>,
    activeTcpPort: Int,
    hybridRelayReachable: Boolean,
    voicePlayer: VoiceNotePlayer,
    onClearAlerts: () -> Unit,
    onSuppressAutoLock: () -> Unit,
    onLockAndExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf(OversightFilterTab.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedThreadKey by remember { mutableStateOf<String?>(null) }
    var selectedInspectEvent by remember { mutableStateOf<LiveOversightEvent?>(null) }
    var showDiagnosticsSheet by remember { mutableStateOf(false) }

    val playingMessageId by voicePlayer.playingMessageId.collectAsStateWithLifecycle()
    val isAudioPlaying by voicePlayer.isPlaying.collectAsStateWithLifecycle()
    val audioPositionMs by voicePlayer.positionMs.collectAsStateWithLifecycle()
    val audioDurationMs by voicePlayer.durationMs.collectAsStateWithLifecycle()

    val lockAndCloseAll: () -> Unit = {
        selectedInspectEvent = null
        selectedThreadKey = null
        showDiagnosticsSheet = false
        voicePlayer.stop()
        onLockAndExit()
    }

    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val detailedTimeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val sessionStartLabel = remember(feedState.sessionStartedAtMillis) {
        detailedTimeFormatter.format(Date(feedState.sessionStartedAtMillis))
    }

    val allThreads = remember(
        feedState.events,
        feedState.groups,
        feedState.correspondents,
        homeState.identity.deviceId,
        homeState.identity.deviceName
    ) {
        OversightThreadAggregator.aggregate(
            events = feedState.events,
            groups = feedState.groups,
            correspondents = feedState.correspondents,
            myDeviceId = homeState.identity.deviceId,
            myDeviceName = homeState.identity.deviceName
        )
    }

    val selectedThread = remember(allThreads, selectedThreadKey) {
        selectedThreadKey?.let { key -> allThreads.firstOrNull { it.threadKey == key } }
    }

    val groupCount = remember(allThreads) {
        allThreads.count { it is OversightConversationThread.GroupThread }
    }
    val privateCount = remember(allThreads) {
        allThreads.count { it is OversightConversationThread.PrivatePair }
    }

    val filteredThreads = remember(allThreads, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allThreads.filter { thread ->
            val typeMatch = when (selectedFilter) {
                OversightFilterTab.ALL -> true
                OversightFilterTab.GROUPS -> thread is OversightConversationThread.GroupThread
                OversightFilterTab.PRIVATE -> thread is OversightConversationThread.PrivatePair
            }
            val queryMatch = if (q.isEmpty()) {
                true
            } else {
                thread.title.lowercase().contains(q) ||
                    thread.eventsAscending.any { ev ->
                        ev.senderName.lowercase().contains(q) ||
                            ev.targetName.lowercase().contains(q) ||
                            ev.contentPreview.lowercase().contains(q)
                    }
            }
            typeMatch && queryMatch
        }
    }

    BackHandler(enabled = selectedThread != null) {
        voicePlayer.stop()
        selectedThreadKey = null
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("live_oversight_dashboard"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    if (selectedThread != null) {
                        IconButton(
                            onClick = {
                                voicePlayer.stop()
                                selectedThreadKey = null
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("oversight_thread_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = lockAndCloseAll,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("oversight_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    }
                },
                title = {
                    if (selectedThread == null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadarPulseDot(isActive = homeState.isLanConnected)
                            Column {
                                Text(
                                    text = stringResource(R.string.oversight_live_badge),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "الجلسة: $sessionStartLabel • ${allThreads.size} محادثة (${groupCount} مجموعة)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (homeState.isLanConnected) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Column {
                            Text(
                                text = selectedThread.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when (selectedThread) {
                                    is OversightConversationThread.PrivatePair ->
                                        "اليمين: ${selectedThread.rightParticipantName} • اليسار: ${selectedThread.leftParticipantName}"
                                    is OversightConversationThread.GroupThread ->
                                        "مجموعة مستقلة • ${selectedThread.eventsAscending.size} رسالة"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (selectedThread == null) {
                        IconButton(
                            onClick = { showDiagnosticsSheet = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("oversight_diagnostics_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Dns,
                                contentDescription = "تشخيص الشبكة والتنبيهات",
                                tint = if (securityAlerts.isNotEmpty()) MaterialTheme.colorScheme.error else EmeraldPrimary
                            )
                        }
                    }
                    TextButton(
                        onClick = lockAndCloseAll,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("oversight_lock_exit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.oversight_lock_exit),
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold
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
            AnimatedContent(
                targetState = selectedThread,
                transitionSpec = {
                    if (targetState != null && initialState == null) {
                        (slideIntoContainer(
                            towards = AnimatedContentTransitionScope.SlideDirection.Start,
                            animationSpec = tween(210),
                            initialOffset = { it / 4 }
                        ) + fadeIn(tween(180))) togetherWith
                            (slideOutOfContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.Start,
                                animationSpec = tween(180),
                                targetOffset = { it / 6 }
                            ) + fadeOut(tween(140)))
                    } else if (targetState == null && initialState != null) {
                        (slideIntoContainer(
                            towards = AnimatedContentTransitionScope.SlideDirection.End,
                            animationSpec = tween(210),
                            initialOffset = { it / 6 }
                        ) + fadeIn(tween(180))) togetherWith
                            (slideOutOfContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.End,
                                animationSpec = tween(180),
                                targetOffset = { it / 4 }
                            ) + fadeOut(tween(140)))
                    } else {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                    }
                },
                contentKey = { it?.threadKey ?: "__oversight_list__" },
                label = "oversight_thread_transition"
            ) { activeThread ->
                if (activeThread == null) {
                    OversightConversationListContent(
                        allThreads = filteredThreads,
                        totalCount = allThreads.size,
                        groupCount = groupCount,
                        privateCount = privateCount,
                        selectedFilter = selectedFilter,
                        searchQuery = searchQuery,
                        callState = callState,
                        remoteVideoFrame = remoteVideoFrame,
                        securityAlertCount = securityAlerts.size,
                        onFilterSelected = { selectedFilter = it },
                        onSearchQueryChange = { searchQuery = it },
                        onOpenDiagnostics = { showDiagnosticsSheet = true },
                        onOpenThread = { thread -> selectedThreadKey = thread.threadKey },
                        timeFormatter = timeFormatter
                    )
                } else {
                    OversightConversationDetailContent(
                        thread = activeThread,
                        callState = callState,
                        remoteVideoFrame = remoteVideoFrame,
                        detailedTimeFormatter = detailedTimeFormatter,
                        onInspectEvent = { selectedInspectEvent = it }
                    )
                }
            }
        }
    }

    if (showDiagnosticsSheet) {
        OversightPrivateDiagnosticsSheet(
            homeState = homeState,
            securityAlerts = securityAlerts,
            peerTransportMeta = peerTransportMeta,
            activeTcpPort = activeTcpPort,
            hybridRelayReachable = hybridRelayReachable,
            timeFormatter = detailedTimeFormatter,
            onClearAlerts = onClearAlerts,
            onDismiss = { showDiagnosticsSheet = false }
        )
    }

    selectedInspectEvent?.let { inspectEvent ->
        OversightEventInspectorDialog(
            event = inspectEvent,
            timeLabel = detailedTimeFormatter.format(Date(inspectEvent.timestamp)),
            voicePlayer = voicePlayer,
            playingMessageId = playingMessageId,
            isAudioPlaying = isAudioPlaying,
            audioPositionMs = audioPositionMs,
            audioDurationMs = audioDurationMs,
            onSuppressAutoLock = onSuppressAutoLock,
            onDismiss = {
                voicePlayer.stop()
                selectedInspectEvent = null
            }
        )
    }
}

@Composable
private fun OversightConversationListContent(
    allThreads: List<OversightConversationThread>,
    totalCount: Int,
    groupCount: Int,
    privateCount: Int,
    selectedFilter: OversightFilterTab,
    searchQuery: String,
    callState: CallUiState,
    remoteVideoFrame: Bitmap?,
    securityAlertCount: Int,
    onFilterSelected: (OversightFilterTab) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenThread: (OversightConversationThread) -> Unit,
    timeFormatter: SimpleDateFormat
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = EmeraldPrimary.copy(alpha = 0.10f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.oversight_no_archive_notice),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (securityAlertCount > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenDiagnostics)
                    ) {
                        Text(
                            text = "$securityAlertCount تنبيه",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("ابحث باسم طرف أو مجموعة أو نص رسالة...") },
            leadingIcon = {
                Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
            },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(
                        onClick = { onSearchQueryChange("") },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = "مسح البحث")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .testTag("oversight_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedFilter == OversightFilterTab.ALL,
                onClick = { onFilterSelected(OversightFilterTab.ALL) },
                label = { Text("الكل ($totalCount)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                    selectedLabelColor = EmeraldPrimary
                ),
                modifier = Modifier.testTag("oversight_filter_all")
            )
            FilterChip(
                selected = selectedFilter == OversightFilterTab.GROUPS,
                onClick = { onFilterSelected(OversightFilterTab.GROUPS) },
                label = { Text("المجموعات ($groupCount)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                    selectedLabelColor = EmeraldPrimary
                ),
                modifier = Modifier.testTag("oversight_filter_groups")
            )
            FilterChip(
                selected = selectedFilter == OversightFilterTab.PRIVATE,
                onClick = { onFilterSelected(OversightFilterTab.PRIVATE) },
                label = { Text("الفردية ($privateCount)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                    selectedLabelColor = EmeraldPrimary
                ),
                modifier = Modifier.testTag("oversight_filter_private")
            )
        }

        AnimatedVisibility(visible = callState !is CallUiState.Idle) {
            LiveCallStreamMonitorCard(
                callState = callState,
                remoteVideoFrame = remoteVideoFrame,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        if (allThreads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.widthIn(max = 360.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(EmeraldPrimary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.oversight_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.oversight_empty_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("oversight_threads_list"),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(allThreads, key = { it.threadKey }) { thread ->
                    OversightConversationRowCard(
                        thread = thread,
                        timeLabel = if (thread.lastActivityAt > 0L) {
                            timeFormatter.format(Date(thread.lastActivityAt))
                        } else {
                            ""
                        },
                        onClick = { onOpenThread(thread) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OversightConversationRowCard(
    thread: OversightConversationThread,
    timeLabel: String,
    onClick: () -> Unit
) {
    val lastEv = thread.lastEvent
    val previewLine = when {
        lastEv != null -> "${lastEv.senderName}: ${lastEv.contentPreview}"
        thread is OversightConversationThread.GroupThread -> "مجموعة جاهزة للمتابعة • لا توجد رسائل حالياً"
        else -> "محادثة ثنائية منظمة"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("oversight_thread_row_${thread.threadKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (thread) {
                is OversightConversationThread.GroupThread -> {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Color(thread.colorInt)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = avatarIconForKey(thread.iconKey),
                            contentDescription = thread.groupName,
                            tint = Color.White,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }
                is OversightConversationThread.PrivatePair -> {
                    Box(modifier = Modifier.size(width = 58.dp, height = 48.dp)) {
                        Box(modifier = Modifier.align(Alignment.TopStart)) {
                            PeerAvatar(
                                name = thread.rightParticipantName,
                                avatarColor = thread.rightAvatarColor,
                                isOnline = false,
                                size = 38.dp,
                                showStatusDot = false
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = (-2).dp)
                        ) {
                            PeerAvatar(
                                name = thread.leftParticipantName,
                                avatarColor = thread.leftAvatarColor,
                                isOnline = false,
                                size = 38.dp,
                                showStatusDot = false
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = thread.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            color = EmeraldPrimary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (thread is OversightConversationThread.GroupThread) "مجموعة" else "ثنائية",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (timeLabel.isNotEmpty()) {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = previewLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = if (thread.messageCount > 0) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "${thread.messageCount}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = if (thread.messageCount > 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OversightConversationDetailContent(
    thread: OversightConversationThread,
    callState: CallUiState,
    remoteVideoFrame: Bitmap?,
    detailedTimeFormatter: SimpleDateFormat,
    onInspectEvent: (LiveOversightEvent) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(thread.threadKey, thread.eventsAscending.size) {
        if (thread.eventsAscending.isNotEmpty()) {
            listState.animateScrollToItem(thread.eventsAscending.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (thread is OversightConversationThread.PrivatePair) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(EmeraldPrimary)
                        )
                        Text(
                            text = "يمين: ${thread.rightParticipantName}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldPrimary
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "يسار: ${thread.leftParticipantName}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(thread.leftAvatarColor))
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
        }

        AnimatedVisibility(visible = callState !is CallUiState.Idle) {
            LiveCallStreamMonitorCard(
                callState = callState,
                remoteVideoFrame = remoteVideoFrame,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        if (thread.eventsAscending.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "لا توجد رسائل مسجلة أو جارية في هذه المحادثة حتى الآن.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("oversight_conversation_messages"),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(thread.eventsAscending, key = { it.eventId }) { event ->
                    when (thread) {
                        is OversightConversationThread.PrivatePair -> {
                            val isRight = thread.isRightSideSender(event)
                            OversightThreadedMessageBubble(
                                event = event,
                                alignPhysicalRight = isRight,
                                showSenderHeader = false,
                                timeLabel = detailedTimeFormatter.format(Date(event.timestamp)),
                                onClick = { onInspectEvent(event) }
                            )
                        }
                        is OversightConversationThread.GroupThread -> {
                            OversightGroupMessageBubble(
                                event = event,
                                timeLabel = detailedTimeFormatter.format(Date(event.timestamp)),
                                onClick = { onInspectEvent(event) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OversightThreadedMessageBubble(
    event: LiveOversightEvent,
    alignPhysicalRight: Boolean,
    showSenderHeader: Boolean,
    timeLabel: String,
    onClick: () -> Unit
) {
    val isVideoFile = event.isVideoAttachment()
    val typeIcon = when {
        event.messageType == LanProtocol.MSG_TYPE_IMAGE -> Icons.Rounded.Image
        event.messageType == LanProtocol.MSG_TYPE_VOICE -> Icons.Rounded.Mic
        event.messageType == LanProtocol.MSG_TYPE_CALL -> Icons.Rounded.Call
        isVideoFile -> Icons.Rounded.VideoFile
        event.messageType == LanProtocol.MSG_TYPE_FILE -> Icons.Rounded.AttachFile
        else -> null
    }
    val bubbleShape = RoundedCornerShape(
        topStart = if (alignPhysicalRight) 18.dp else 4.dp,
        topEnd = if (alignPhysicalRight) 4.dp else 18.dp,
        bottomStart = 18.dp,
        bottomEnd = 18.dp
    )
    val bubbleColor = if (alignPhysicalRight) {
        EmeraldPrimary.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (alignPhysicalRight) Arrangement.Absolute.Right else Arrangement.Absolute.Left
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            border = androidx.compose.foundation.BorderStroke(
                width = 1.dp,
                color = if (alignPhysicalRight) EmeraldPrimary.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
            ),
            modifier = Modifier
                .widthIn(min = 120.dp, max = 310.dp)
                .clip(bubbleShape)
                .clickable(onClick = onClick)
                .testTag("oversight_bubble_${event.eventId}")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = if (showSenderHeader) event.senderName else "${event.senderName} • ${if (alignPhysicalRight) "يمين" else "يسار"}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (alignPhysicalRight) EmeraldPrimary else MaterialTheme.colorScheme.primary
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (typeIcon != null) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = event.fullContent.ifBlank { event.contentPreview },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (event.sourceKind == "LOCAL_LIVE" || event.sourceKind == "LAN_MIRROR") "بث حي" else "محلي",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldPrimary
                    )
                    Text(
                        text = timeLabel,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun OversightGroupMessageBubble(
    event: LiveOversightEvent,
    timeLabel: String,
    onClick: () -> Unit
) {
    val senderColor = remember(event.senderName) {
        com.example.data.local.IdentityPreferences.colorForDeviceName(event.senderName)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(modifier = Modifier.padding(top = 2.dp)) {
            PeerAvatar(
                name = event.senderName,
                avatarColor = senderColor,
                isOnline = false,
                size = 34.dp,
                showStatusDot = false
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            OversightThreadedMessageBubble(
                event = event,
                alignPhysicalRight = true,
                showSenderHeader = true,
                timeLabel = timeLabel,
                onClick = onClick
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OversightPrivateDiagnosticsSheet(
    homeState: MessengerHomeUiState,
    securityAlerts: List<SecurityWatchdogAlert>,
    peerTransportMeta: Map<String, PeerTransportMeta>,
    activeTcpPort: Int,
    hybridRelayReachable: Boolean,
    timeFormatter: SimpleDateFormat,
    onClearAlerts: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "تفاصيل الشبكة والعناوين والتنبيهات (خاصة)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("عنوان الجهاز المحلي: ${homeState.localIp}", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.bodySmall)
                    Text("منفذ TCP النشط: $activeTcpPort • UDP: ${LanProtocol.DISCOVERY_PORT}", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.bodySmall)
                    Text("الوضع النشط: ${homeState.hybridModeLabel}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "حالة مسار الإنترنت الهجين: ${if (hybridRelayReachable) "متصل بالسيرفر الموحد" else "معزول / محلي فقط"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hybridRelayReachable) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (homeState.allPeers.isNotEmpty()) {
                Text(
                    text = "الأجهزة وعناوينها (${homeState.allPeers.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EmeraldPrimary
                )
                homeState.allPeers.forEach { peer ->
                    val meta = peerTransportMeta[peer.deviceId]
                    val routeText = if (meta?.routeChannel == NetworkRouteChannel.INTERNET_RELAY) {
                        "مسار الإنترنت (هجين)"
                    } else {
                        "شبكة محلية (${peer.lastIp}:${peer.tcpPort})"
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(peer.deviceName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(routeText, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = if (peer.isOnline) "متصل" else "غير متصل",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (peer.isOnline) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "التنبيهات المرصودة (${securityAlerts.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EmeraldPrimary
                )
                if (securityAlerts.isNotEmpty()) {
                    TextButton(onClick = onClearAlerts) {
                        Text("مسح التنبيهات")
                    }
                }
            }

            if (securityAlerts.isEmpty()) {
                Text(
                    text = "لا توجد تنبيهات أمنية مرصودة حالياً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                securityAlerts.forEach { alert ->
                    val alertColor = when (alert.severity) {
                        WatchdogSeverity.CRITICAL -> MaterialTheme.colorScheme.error
                        WatchdogSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
                        WatchdogSeverity.INFO -> EmeraldPrimary
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = alertColor.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = alertColor, modifier = Modifier.size(18.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(alert.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = alertColor)
                                Text(alert.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                val metaLine = buildString {
                                    append(timeFormatter.format(Date(alert.timestampMillis)))
                                    if (!alert.sourceHint.isNullOrBlank()) {
                                        append(" • ")
                                        append(alert.sourceHint)
                                    }
                                }
                                Text(metaLine, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun LiveCallStreamMonitorCard(
    callState: CallUiState,
    remoteVideoFrame: Bitmap?,
    modifier: Modifier = Modifier
) {
    val (peerName, callType, statusText) = when (callState) {
        is CallUiState.OutgoingRinging -> Triple(
            callState.peerName,
            callState.callType,
            "اتصال صادر قيد الرنين..."
        )
        is CallUiState.IncomingRinging -> Triple(
            callState.peerName,
            callState.callType,
            "مكالمة واردة..."
        )
        is CallUiState.ActiveCall -> Triple(
            callState.peerName,
            callState.callType,
            "جارية • ${LanCallManager.formatCallDuration(callState.durationSeconds)}"
        )
        CallUiState.Idle -> return
    }
    val isVideo = callType == LanProtocol.CALL_TYPE_VIDEO

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("oversight_live_call_monitor"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, StatusOnlineGreen.copy(alpha = 0.6f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RadarPulseDot(isActive = true)
                    Icon(
                        imageVector = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                        contentDescription = null,
                        tint = StatusOnlineGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "نشاط المكالمات الحية",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = StatusOnlineGreen
                        )
                        Text(
                            text = "$peerName • ${if (isVideo) "مكالمة فيديو" else "مكالمة صوتية"}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Surface(
                    color = StatusOnlineGreen.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = StatusOnlineGreen,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (callState is CallUiState.ActiveCall) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (callState.isMuted) "الميكروفون: مكتوم" else "الميكروفون: نشط",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("•", style = MaterialTheme.typography.labelSmall)
                    Text(
                        text = if (callState.peerCameraOff) "كاميرا الطرف الآخر: متوقفة" else "كاميرا الطرف الآخر: نشطة",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (remoteVideoFrame != null) {
                Image(
                    bitmap = remoteVideoFrame.asImageBitmap(),
                    contentDescription = "بث الفيديو المباشر",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, EmeraldPrimary.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                )
            }
        }
    }
}


@Composable
private fun OversightEventInspectorDialog(
    event: LiveOversightEvent,
    timeLabel: String,
    voicePlayer: VoiceNotePlayer,
    playingMessageId: String?,
    isAudioPlaying: Boolean,
    audioPositionMs: Long,
    audioDurationMs: Long,
    onSuppressAutoLock: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val localFile = remember(event.filePath) {
        event.filePath?.let { path -> File(path).takeIf { it.exists() && it.isFile } }
    }
    val isVideo = event.isVideoAttachment()
    val isAudio = event.isAudioPlayable()
    val isImage = event.messageType == LanProtocol.MSG_TYPE_IMAGE ||
        (event.mimeType?.startsWith("image/", ignoreCase = true) == true)
    val readableTextSnippet = remember(localFile, event.mimeType) {
        if (localFile != null) readOversightTextSnippet(localFile, event.mimeType) else null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 560.dp)
                .testTag("oversight_inspector_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (!event.groupName.isNullOrBlank()) {
                                "${event.senderName} • ${event.groupName}"
                            } else {
                                "${event.senderName} ◀ ${event.targetName}"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$timeLabel • ${event.messageType}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close)
                        )
                    }
                }

                // Full untruncated message content
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SelectionContainer {
                        Text(
                            text = event.fullContent.ifBlank { event.contentPreview },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                // File metadata summary when present
                if (!event.fileName.isNullOrBlank() || event.fileSize > 0L || !event.mimeType.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmeraldPrimary.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            event.fileName?.let { name ->
                                Text(
                                    text = "الملف: $name",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (event.fileSize > 0L && event.messageType != LanProtocol.MSG_TYPE_CALL) {
                                    Text(
                                        text = formatOversightBytes(event.fileSize),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                event.mimeType?.let { mime ->
                                    Text(
                                        text = mime,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Image preview
                if (isImage && localFile != null) {
                    AsyncImage(
                        model = localFile,
                        contentDescription = event.fileName ?: "صورة",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 320.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                }

                // Audio / Voice note / Call WAV playback
                if (isAudio) {
                    if (localFile != null) {
                        val isThisPlaying = playingMessageId == event.eventId && isAudioPlaying
                        val effectiveDuration = if (playingMessageId == event.eventId && audioDurationMs > 0L) {
                            audioDurationMs
                        } else {
                            event.durationMillis.coerceAtLeast(1_000L)
                        }
                        val currentPos = if (playingMessageId == event.eventId) audioPositionMs else 0L
                        val fraction = (currentPos.toFloat() / effectiveDuration.toFloat()).coerceIn(0f, 1f)

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = EmeraldPrimary.copy(alpha = 0.12f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("oversight_audio_player")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        voicePlayer.togglePlay(
                                            messageId = event.eventId,
                                            filePath = localFile.absolutePath,
                                            fallbackDurationMs = event.durationMillis
                                        )
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(EmeraldPrimary)
                                        .testTag("oversight_audio_play_button")
                                ) {
                                    Icon(
                                        imageVector = if (isThisPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isThisPlaying) "إيقاف مؤقت" else "تشغيل الصوت",
                                        tint = Color.White
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.GraphicEq,
                                                contentDescription = null,
                                                tint = EmeraldPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = if (event.messageType == LanProtocol.MSG_TYPE_CALL) {
                                                    "تسجيل المكالمة المحلي"
                                                } else {
                                                    "الرسالة الصوتية"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = EmeraldPrimary
                                            )
                                        }
                                        Text(
                                            text = "${formatDurationMillis(currentPos)} / ${formatDurationMillis(effectiveDuration)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Slider(
                                        value = fraction,
                                        onValueChange = { pos ->
                                            voicePlayer.seekTo(event.eventId, pos)
                                        },
                                        colors = SliderDefaults.colors(
                                            thumbColor = EmeraldPrimary,
                                            activeTrackColor = EmeraldPrimary
                                        )
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (event.messageType == LanProtocol.MSG_TYPE_CALL) {
                                    "لا يتوفر ملف تسجيل صوتي محلي لهذه المكالمة على هذا الجهاز."
                                } else {
                                    "المرفق الصوتي غير مخزن محلياً على هذا الجهاز."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // Inline VideoView for local video files
                if (isVideo && localFile != null) {
                    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
                    val videoUri = remember(localFile) { Uri.fromFile(localFile) }

                    DisposableEffect(localFile.absolutePath) {
                        onDispose {
                            runCatching { videoViewRef?.stopPlayback() }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    val controller = MediaController(ctx)
                                    controller.setAnchorView(this)
                                    setMediaController(controller)
                                    setVideoURI(videoUri)
                                    setOnPreparedListener { mp ->
                                        mp.isLooping = false
                                    }
                                    videoViewRef = this
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Readable text snippet for local text/csv/json/md files
                if (!readableTextSnippet.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = readableTextSnippet,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp)
                            )
                        }
                    }
                }

                // File open / share actions
                if (localFile != null) {
                    val resolvedMime = event.mimeType?.takeIf { it.isNotBlank() }
                        ?: guessMimeFromFileName(localFile.name)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onSuppressAutoLock()
                                val opened = openOversightFile(context, localFile, resolvedMime)
                                if (!opened) {
                                    Toast.makeText(context, "لا يوجد تطبيق مناسب لفتح هذا الملف", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("oversight_open_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("فتح الملف")
                        }

                        OutlinedButton(
                            onClick = {
                                onSuppressAutoLock()
                                val shared = shareOversightFile(context, localFile, resolvedMime)
                                if (!shared) {
                                    Toast.makeText(context, "تعذر مشاركة الملف", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("oversight_share_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("مشاركة")
                        }
                    }
                } else if (event.messageType in setOf(LanProtocol.MSG_TYPE_IMAGE, LanProtocol.MSG_TYPE_FILE)) {
                    Text(
                        text = "نسخة الملف المحلية غير متوفرة على هذا الجهاز.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun LiveOversightEvent.isVideoAttachment(): Boolean {
    if (mimeType?.startsWith("video/", ignoreCase = true) == true) return true
    val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
    return ext in setOf("mp4", "mkv", "webm", "3gp", "mov", "avi")
}

private fun LiveOversightEvent.isAudioPlayable(): Boolean {
    if (messageType == LanProtocol.MSG_TYPE_VOICE) return true
    if (messageType == LanProtocol.MSG_TYPE_CALL) return !filePath.isNullOrBlank()
    if (mimeType?.startsWith("audio/", ignoreCase = true) == true) return true
    val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
    return ext in setOf("m4a", "wav", "mp3", "aac", "ogg", "opus")
}

private fun readOversightTextSnippet(file: File, mimeType: String?): String? {
    if (!file.exists() || !file.isFile) return null
    val ext = file.extension.lowercase()
    val isText = (mimeType?.startsWith("text/") == true) ||
        mimeType == "application/json" ||
        ext in setOf("txt", "json", "xml", "md", "csv", "log", "kt", "java", "yaml", "yml")
    if (!isText) return null
    return runCatching {
        file.readText(Charsets.UTF_8).take(16_384)
    }.getOrNull()
}

private fun formatOversightBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}

private fun guessMimeFromFileName(name: String): String {
    return when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "mp4" -> "video/mp4"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "txt" -> "text/plain"
        "csv" -> "text/csv"
        else -> "*/*"
    }
}

private fun openOversightFile(context: Context, file: File, mimeType: String): Boolean {
    return runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, file.name))
        true
    }.getOrDefault(false)
}

private fun shareOversightFile(context: Context, file: File, mimeType: String): Boolean {
    return runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة ${file.name}"))
        true
    }.getOrDefault(false)
}
