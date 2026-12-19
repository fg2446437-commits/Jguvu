package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.data.network.LanForegroundService
import com.example.data.security.AppLockState
import com.example.data.security.WatchdogSeverity
import com.example.ui.components.SanadMotionSpecs
import com.example.ui.screens.CallScreenHost
import com.example.ui.screens.CallsTabScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ChatsTabScreen
import com.example.ui.screens.GeminiAssistantScreen
import com.example.ui.screens.IdentityScreen
import com.example.ui.screens.LockGateScreen
import com.example.ui.screens.OrganizationPolicyScreen
import com.example.ui.screens.OversightRouteScreen
import com.example.ui.screens.PeersRadarTabScreen
import com.example.ui.screens.StatusesTabScreen

object Routes {
    const val CHATS = "chats"
    const val STATUSES = "statuses"
    const val PEERS = "peers"
    const val CALLS = "calls"
    const val IDENTITY = "identity"
    const val GEMINI = "gemini"
    const val OVERSIGHT = "oversight"
    const val CHAT = "chat/{chatId}"
    const val CHESS_ROOM = "chess/{chatId}"

    fun chatRoute(chatId: String): String = "chat/${Uri.encode(chatId)}"
    fun chessRoomRoute(chatId: String): String = "chess/${Uri.encode(chatId)}"
}

private data class TopDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TopDestinations = listOf(
    TopDestination(
        route = Routes.CHATS,
        labelRes = R.string.nav_chats,
        selectedIcon = Icons.AutoMirrored.Filled.Chat,
        unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
        testTag = "nav_chats"
    ),
    TopDestination(
        route = Routes.STATUSES,
        labelRes = R.string.nav_statuses,
        selectedIcon = Icons.Filled.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_statuses"
    ),
    TopDestination(
        route = Routes.PEERS,
        labelRes = R.string.nav_peers,
        selectedIcon = Icons.Filled.Radar,
        unselectedIcon = Icons.Outlined.Radar,
        testTag = "nav_peers"
    ),
    TopDestination(
        route = Routes.CALLS,
        labelRes = R.string.nav_calls,
        selectedIcon = Icons.Filled.Call,
        unselectedIcon = Icons.Outlined.Call,
        testTag = "nav_calls"
    )
)

@Composable
fun LanPulseApp(
    viewModel: MessengerViewModel,
    deepLinkChatId: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
    pendingCallAction: String? = null,
    onCallActionConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val state by viewModel.homeUiState.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val orgPolicyAccepted by viewModel.orgPolicyAccepted.collectAsStateWithLifecycle()
    val lockState by viewModel.lockState.collectAsStateWithLifecycle()
    val securitySettings by viewModel.securitySettings.collectAsStateWithLifecycle()
    val storageBreakdown by viewModel.storageBreakdown.collectAsStateWithLifecycle()
    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val remoteVideoFrame by viewModel.remoteVideoFrame.collectAsStateWithLifecycle()
    val chessSessions by viewModel.chessSessions.collectAsStateWithLifecycle()
    val closeFriendsIds by viewModel.closeFriendsIds.collectAsStateWithLifecycle()
    val quickScanState by viewModel.quickScanState.collectAsStateWithLifecycle()
    val relayAuthState by viewModel.relayAuthState.collectAsStateWithLifecycle()
    val relayServicePermissions by viewModel.relayServicePermissions.collectAsStateWithLifecycle()
    val featurePolicy by viewModel.featurePolicy.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var autoAnswerPending by remember { mutableStateOf(false) }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    LaunchedEffect(Unit) {
        viewModel.callToastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.uiToastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(lockState) {
        if (lockState == AppLockState.UNLOCKED) {
            NotificationManagerCompat.from(context).cancel(LanForegroundService.LOCKED_MESSAGE_NOTIFICATION_ID)
        } else {
            viewModel.lockOversight()
        }
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute != null && currentRoute != Routes.OVERSIGHT) {
            viewModel.lockOversight()
        }
    }

    LaunchedEffect(pendingCallAction, lockState) {
        if (lockState == AppLockState.UNLOCKED && !pendingCallAction.isNullOrBlank()) {
            if (pendingCallAction == LanForegroundService.ACTION_ANSWER_CALL) {
                autoAnswerPending = true
            }
            onCallActionConsumed()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.finishMediaPick()
        viewModel.startBackgroundService()
    }

    LaunchedEffect(lockState) {
        if (lockState != AppLockState.UNLOCKED) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.startBackgroundService()
            } else {
                viewModel.startMediaPick()
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            viewModel.startBackgroundService()
        }
    }

    val totalUnread = state.customGroupThreads.sumOf { it.unreadCount } +
        state.peerThreads.sumOf { it.unreadCount }

    LaunchedEffect(deepLinkChatId, lockState) {
        if (lockState == AppLockState.UNLOCKED && !deepLinkChatId.isNullOrBlank()) {
            navController.navigate(Routes.chatRoute(deepLinkChatId)) {
                launchSingleTop = true
            }
            onDeepLinkConsumed()
        }
    }

    if (!orgPolicyAccepted) {
        OrganizationPolicyScreen(
            isDarkTheme = appSettings.isDarkMode,
            onAccept = viewModel::acceptOrganizationPolicy,
            initialRelayUrl = appSettings.hybridServerUrl,
            initialPrivateNumber = appSettings.relayPrivateNumber,
            initialRelayPassword = appSettings.relayPassword,
            initialFailoverEndpoints = appSettings.relayFailoverEndpoints,
            initialExpectedGatewayIp = appSettings.relayExpectedGatewayIp,
            initialStrictApprovedOnly = appSettings.relayStrictApprovedOnly,
            onSaveRelayConfig = viewModel::saveFirstLaunchRelayConfig
        )
        return
    }

    if (lockState != AppLockState.UNLOCKED) {
        LockGateScreen(
            lockState = lockState,
            isDarkTheme = appSettings.isDarkMode,
            storedUsername = securitySettings.storedUsername,
            isBiometricEnabled = securitySettings.isBiometricEnabled,
            onSetupCredentials = viewModel::setupCredentials,
            onVerifyAndUnlock = viewModel::verifyAndUnlock,
            onBiometricUnlock = viewModel::unlockWithBiometric
        )
        return
    }

    val navigateTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openChat: (String) -> Unit = { chatId ->
        navController.navigate(Routes.chatRoute(chatId))
    }

    val showTopNavChrome = currentRoute in setOf(
        Routes.CHATS,
        Routes.STATUSES,
        Routes.PEERS,
        Routes.CALLS
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.systemBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showTopNavChrome) {
                    Column {
                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            TopDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        if (!selected) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            navigateTopLevel(dest.route)
                                        }
                                    },
                                    icon = {
                                        DestinationIcon(
                                            dest = dest,
                                            selected = selected,
                                            totalUnread = totalUnread,
                                            unviewedStatuses = state.unviewedStatusCount,
                                            onlineCount = state.onlineCount
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                val topRoutes = remember {
                    setOf(Routes.CHATS, Routes.STATUSES, Routes.PEERS, Routes.CALLS)
                }
                NavHost(
                    navController = navController,
                    startDestination = Routes.CHATS,
                    enterTransition = {
                        val isTabSwitch = initialState.destination.route in topRoutes &&
                            targetState.destination.route in topRoutes
                        if (isTabSwitch) {
                            fadeIn(tween(SanadMotionSpecs.TAB_FADE_MS, easing = FastOutSlowInEasing))
                        } else {
                            fadeIn(tween(SanadMotionSpecs.NAV_TRANSITION_MS)) +
                                slideIntoContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                                    animationSpec = tween(SanadMotionSpecs.NAV_TRANSITION_MS, easing = FastOutSlowInEasing),
                                    initialOffset = { (it * 0.18f).toInt() }
                                )
                        }
                    },
                    exitTransition = {
                        val isTabSwitch = initialState.destination.route in topRoutes &&
                            targetState.destination.route in topRoutes
                        if (isTabSwitch) {
                            fadeOut(tween(120, easing = FastOutSlowInEasing))
                        } else {
                            fadeOut(tween(160)) +
                                slideOutOfContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                                    animationSpec = tween(SanadMotionSpecs.NAV_TRANSITION_MS, easing = FastOutSlowInEasing),
                                    targetOffset = { (it * 0.08f).toInt() }
                                )
                        }
                    },
                    popEnterTransition = {
                        fadeIn(tween(SanadMotionSpecs.NAV_TRANSITION_MS)) +
                            slideIntoContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.End,
                                animationSpec = tween(SanadMotionSpecs.NAV_TRANSITION_MS, easing = FastOutSlowInEasing),
                                initialOffset = { (it * 0.08f).toInt() }
                            )
                    },
                    popExitTransition = {
                        fadeOut(tween(180)) +
                            slideOutOfContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.End,
                                animationSpec = tween(SanadMotionSpecs.NAV_TRANSITION_MS, easing = FastOutSlowInEasing),
                                targetOffset = { (it * 0.18f).toInt() }
                            )
                    }
                ) {
                    composable(Routes.CHATS) {
                        ChatsTabScreen(
                            state = state,
                            appSettings = appSettings,
                            selectedChatId = null,
                            onOpenChat = openChat,
                            onOpenIdentity = { navController.navigate(Routes.IDENTITY) },
                            onOpenGemini = {
                                if (featurePolicy.allowAiAssistant) {
                                    navController.navigate(Routes.GEMINI)
                                } else {
                                    viewModel.notifyFeatureBlocked(com.example.data.local.SanadFeature.AI_ASSISTANT)
                                }
                            },
                            onOpenStatuses = { navigateTopLevel(Routes.STATUSES) },
                            onTogglePinChat = viewModel::togglePinChat,
                            onToggleBlockPeer = viewModel::toggleBlockPeer,
                            onDeleteChat = viewModel::deleteChat,
                            onCreateCustomGroup = { name, iconKey, colorInt, peers ->
                                if (featurePolicy.allowGroupCreate) {
                                    viewModel.createCustomGroup(name, iconKey, colorInt, peers) { grpId ->
                                        navController.navigate(Routes.chatRoute(grpId))
                                    }
                                } else {
                                    viewModel.notifyFeatureBlocked(com.example.data.local.SanadFeature.GROUP_CREATE)
                                }
                            },
                            onSelectHomeWallpaperPreset = viewModel::selectHomeWallpaperPreset,
                            onSelectCustomHomeWallpaper = viewModel::setCustomHomeWallpaper,
                            quickScanState = quickScanState,
                            onQuickScanPeers = viewModel::quickScanConnectedPeers,
                            featurePolicy = featurePolicy,
                            onGroupCreateBlocked = {
                                viewModel.notifyFeatureBlocked(com.example.data.local.SanadFeature.GROUP_CREATE)
                            }
                        )
                    }

                    composable(Routes.STATUSES) {
                        StatusesTabScreen(
                            state = state,
                            closeFriendsIds = closeFriendsIds,
                            onUpdateCloseFriendsIds = viewModel::updateCloseFriendsIds,
                            onPublishTextStatus = viewModel::publishTextStatus,
                            onPublishEnhancedTextStatus = viewModel::publishEnhancedTextStatus,
                            onPublishVoiceStatus = viewModel::publishVoiceStatus,
                            onPublishImageStatus = viewModel::publishImageStatus,
                            onPublishVideoStatus = viewModel::publishVideoStatus,
                            onPublishEnhancedMediaStatus = viewModel::publishEnhancedMediaStatus,
                            onAnswerStatusQuestion = viewModel::answerStatusQuestion,
                            onToggleFavoriteAnswer = viewModel::toggleFavoriteQuestionAnswer,
                            onRepublishStatus = viewModel::republishStatus,
                            onMarkViewed = viewModel::markStatusViewed,
                            onDeleteStatus = viewModel::deleteStatus,
                            onReplyToStatus = { status, replyText ->
                                viewModel.replyToStatus(status, replyText)
                                openChat(status.authorId)
                            },
                            statusDurationHours = appSettings.statusDurationHours,
                            maxVideoDurationSeconds = appSettings.maxVideoDurationSeconds,
                            allowStatusPost = featurePolicy.allowStatusPost,
                            onStatusPostBlocked = {
                                viewModel.notifyFeatureBlocked(com.example.data.local.SanadFeature.STATUS_POST)
                            }
                        )
                    }

                    composable(Routes.PEERS) {
                        PeersRadarTabScreen(
                            state = state,
                            appSettings = appSettings,
                            onOpenChat = openChat,
                            onCreateCustomGroup = { name, iconKey, colorInt, peers ->
                                if (featurePolicy.allowGroupCreate) {
                                    viewModel.createCustomGroup(name, iconKey, colorInt, peers) { grpId ->
                                        navController.navigate(Routes.chatRoute(grpId))
                                    }
                                } else {
                                    viewModel.notifyFeatureBlocked(com.example.data.local.SanadFeature.GROUP_CREATE)
                                }
                            },
                            quickScanState = quickScanState,
                            onQuickScanPeers = viewModel::quickScanConnectedPeers
                        )
                    }

                    composable(Routes.CALLS) {
                        CallsTabScreen(
                            viewModel = viewModel,
                            onOpenChat = openChat
                        )
                    }

                    composable(Routes.IDENTITY) {
                        IdentityScreen(
                            state = state,
                            appSettings = appSettings,
                            securitySettings = securitySettings,
                            storageBreakdown = storageBreakdown,
                            ownKeyFingerprint = viewModel.getOwnKeyFingerprint(),
                            onUpdateName = viewModel::updateDisplayName,
                            onResetName = viewModel::resetDisplayName,
                            onSelectAvatarColor = viewModel::updateAvatarColor,
                            onSelectAvatarIcon = viewModel::updateAvatarIcon,
                            onUpdateDarkMode = viewModel::updateDarkMode,
                            onUpdateFontSize = viewModel::updateFontSize,
                            onUpdateBoldFont = viewModel::updateBoldFont,
                            onSelectChatWallpaperPreset = viewModel::selectChatWallpaperPreset,
                            onSelectCustomChatWallpaper = viewModel::setCustomChatWallpaper,
                            onSelectHomeWallpaperPreset = viewModel::selectHomeWallpaperPreset,
                            onSelectCustomHomeWallpaper = viewModel::setCustomHomeWallpaper,
                            onToggleService = { enabled ->
                                if (enabled) viewModel.startBackgroundService()
                                else viewModel.stopBackgroundService()
                            },
                            onSetLockEnabled = viewModel::setLockEnabled,
                            onSetAutoLockMode = viewModel::setAutoLockMode,
                            onSetBiometricEnabled = viewModel::setBiometricEnabled,
                            onUpdateSecurityUsername = viewModel::updateSecurityUsername,
                            onChangeCredentials = viewModel::changeCredentials,
                            onLockNow = viewModel::lockNow,
                            onOpenOversight = {
                                viewModel.lockOversight()
                                navController.navigate(Routes.OVERSIGHT)
                            },
                            onUpdateHideNotificationPreviews = viewModel::updateHideNotificationPreviews,
                            onUpdateHybridNetworkEnabled = viewModel::updateHybridNetworkEnabled,
                            relayAuthState = relayAuthState,
                            relayServicePermissions = relayServicePermissions,
                            onUpdateHybridServerConfig = viewModel::updateHybridServerConfig,
                            onUpdateMediaQualityMode = viewModel::updateMediaQualityMode,
                            onUpdateStatusDurationHours = viewModel::updateStatusDurationHours,
                            onUpdateMaxVideoDurationSeconds = viewModel::updateMaxVideoDurationSeconds,
                            onUpdateConnectionAccelerator = viewModel::updateConnectionAccelerator,
                            onPreviewCustomTone = viewModel::previewCustomTone,
                            onStopPreviewTone = viewModel::stopPreviewTone,
                            onSaveCustomRingtone = { cfg ->
                                viewModel.saveCustomRingtone(cfg)
                            },
                            onSetCustomToneEnabled = viewModel::setCustomToneEnabled,
                            onResetCustomRingtone = viewModel::resetCustomRingtone,
                            onStageImportedRingtone = viewModel::stageImportedRingtone,
                            onDiscardStagedRingtone = viewModel::discardStagedRingtone,
                            onSelectRingtoneSource = viewModel::selectRingtoneSource,
                            onClearAiMessages = viewModel::clearAiMessages,
                            onRefreshStorageBreakdown = viewModel::refreshStorageBreakdown,
                            onClearAppCache = viewModel::clearAppCache,
                            onClearGeneratedDocuments = viewModel::clearGeneratedDocuments,
                            onStartMediaPick = viewModel::startMediaPick,
                            onFinishMediaPick = viewModel::finishMediaPick,
                            allowAiAssistant = featurePolicy.allowAiAssistant,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.OVERSIGHT) {
                        OversightRouteScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.GEMINI) {
                        if (featurePolicy.allowAiAssistant) {
                            GeminiAssistantScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        } else {
                            LaunchedEffect(Unit) {
                                viewModel.notifyFeatureBlocked(com.example.data.local.SanadFeature.AI_ASSISTANT)
                                navController.popBackStack()
                            }
                        }
                    }

                    composable(
                        route = Routes.CHAT,
                        arguments = listOf(navArgument("chatId") { type = NavType.StringType })
                    ) { entry ->
                        val rawChatId = entry.arguments?.getString("chatId").orEmpty()
                        val chatId = Uri.decode(rawChatId)
                        ChatScreen(
                            chatId = chatId,
                            viewModel = viewModel,
                            showBackButton = true,
                            onBack = { navController.popBackStack() },
                            onOpenChessRoom = { targetChatId ->
                                navController.navigate(Routes.chessRoomRoute(targetChatId)) {
                                    launchSingleTop = true
                                }
                            },
                            onOpenAiAssistant = {
                                if (featurePolicy.allowAiAssistant) {
                                    navController.navigate(Routes.GEMINI) {
                                        launchSingleTop = true
                                    }
                                } else {
                                    viewModel.notifyFeatureBlocked(com.example.data.local.SanadFeature.AI_ASSISTANT)
                                }
                            },
                            allowAiAssistant = featurePolicy.allowAiAssistant
                        )
                    }

                    composable(
                        route = Routes.CHESS_ROOM,
                        arguments = listOf(navArgument("chatId") { type = NavType.StringType })
                    ) { entry ->
                        val rawChatId = entry.arguments?.getString("chatId").orEmpty()
                        val chatId = Uri.decode(rawChatId)
                        val chessSessions by viewModel.chessSessions.collectAsStateWithLifecycle()
                        val chessAiThinkingChatId by viewModel.chessAiThinkingChatId.collectAsStateWithLifecycle()
                        val peerThread = state.peerThreads.firstOrNull { it.chatId == chatId }
                        val peerName = peerThread?.title ?: "منافس محلي"
                        val isPeerOnline = peerThread?.isOnline == true
                        com.example.ui.components.ChessRoomScreen(
                            peerName = peerName,
                            isPeerOnline = isPeerOnline,
                            session = chessSessions[chatId],
                            isAiThinking = chessAiThinkingChatId == chatId,
                            onSetupMatch = { color, mode ->
                                viewModel.setupChessMatch(chatId, color, mode)
                            },
                            onMakeMove = { move ->
                                viewModel.sendChessMove(chatId, move)
                            },
                            onUndoMove = {
                                viewModel.undoChessMove(chatId)
                            },
                            onResetGame = {
                                viewModel.resetChessGame(chatId)
                            },
                            onAcceptInvite = { viewModel.acceptChessInvite(chatId) },
                            onDeclineInvite = { viewModel.declineChessInvite(chatId) },
                            onCancelInvite = { viewModel.cancelChessInvite(chatId) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }

        val activeChessInvite = chessSessions.values.firstOrNull { !it.pendingInviteFromName.isNullOrBlank() }
        val activeChessArg = backStackEntry?.arguments?.getString("chatId")?.let { Uri.decode(it) }
        val inTargetChessRoom = currentRoute == Routes.CHESS_ROOM && activeChessArg == activeChessInvite?.chatId
        AnimatedVisibility(
            visible = activeChessInvite != null && !inTargetChessRoom,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            activeChessInvite?.let { invite ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xF012232D),
                    border = BorderStroke(1.2.dp, Color(0xFFD4AF37)),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("global_chess_invite_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SportsEsports,
                            contentDescription = null,
                            tint = Color(0xFFD4AF37),
                            modifier = Modifier.size(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "دعوة شطرنج مباشرة",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "يدعوك ${invite.pendingInviteFromName} للعب الآن",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.declineChessInvite(invite.chatId) },
                            border = BorderStroke(1.dp, Color(0xFFEF4444)),
                            modifier = Modifier.testTag("global_chess_decline_button")
                        ) {
                            Text("رفض", color = Color(0xFFFCA5A5))
                        }
                        Button(
                            onClick = {
                                viewModel.acceptChessInvite(invite.chatId)
                                navController.navigate(Routes.chessRoomRoute(invite.chatId)) {
                                    launchSingleTop = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.testTag("global_chess_accept_button")
                        ) {
                            Text("قبول", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        CallScreenHost(
            callState = callState,
            remoteVideoFrame = remoteVideoFrame,
            viewModel = viewModel,
            autoAnswerPending = autoAnswerPending,
            onAutoAnswerConsumed = { autoAnswerPending = false }
        )
    }
}

@Composable
private fun DestinationIcon(
    dest: TopDestination,
    selected: Boolean,
    totalUnread: Int,
    unviewedStatuses: Int,
    onlineCount: Int
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    val badgeCount = when (dest.route) {
        Routes.CHATS -> totalUnread
        Routes.STATUSES -> unviewedStatuses
        else -> 0
    }
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(text = if (badgeCount > 99) "99+" else badgeCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = stringResource(dest.labelRes))
        }
    } else {
        Icon(imageVector = icon, contentDescription = stringResource(dest.labelRes))
    }
}
