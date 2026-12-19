package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppSettings
import com.example.data.local.MessageEntity
import com.example.data.local.PeerEntity
import com.example.data.network.LanProtocol
import com.example.data.network.QuickOnlineScanState
import com.example.data.local.SanadFeaturePolicy
import com.example.data.network.HybridNetworkPolicy
import com.example.ui.ChatThreadSummary
import com.example.ui.MessengerHomeUiState
import com.example.ui.components.ChatWallpaperBackground
import com.example.ui.components.ChatWallpaperPickerDialog
import com.example.ui.components.ConnectedPeersBottomSheet
import com.example.ui.components.CreateGroupDialog
import com.example.ui.components.PeerAvatar
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HybridCyan
import com.example.ui.theme.StatusOnlineGreen
import com.example.ui.theme.StatusReadBlue
import com.example.ui.theme.WhatsAppDarkSurface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsTabScreen(
    state: MessengerHomeUiState,
    appSettings: AppSettings,
    selectedChatId: String?,
    onOpenChat: (String) -> Unit,
    onOpenIdentity: () -> Unit,
    onOpenGemini: () -> Unit,
    onOpenStatuses: () -> Unit,
    onTogglePinChat: (String) -> Unit,
    onToggleBlockPeer: (String) -> Unit,
    onDeleteChat: (String) -> Unit,
    onCreateCustomGroup: (name: String, iconKey: String, colorInt: Int, peers: List<PeerEntity>) -> Unit,
    onSelectHomeWallpaperPreset: (String) -> Unit,
    onSelectCustomHomeWallpaper: (Uri) -> Unit,
    quickScanState: QuickOnlineScanState = QuickOnlineScanState(),
    onQuickScanPeers: (String?) -> Unit = {},
    featurePolicy: SanadFeaturePolicy = SanadFeaturePolicy.ALL_ENABLED,
    onGroupCreateBlocked: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var showCreateGroup by remember { mutableStateOf(false) }
    var showConnectedPeersSheet by remember { mutableStateOf(false) }
    var showHomeWallpaperDialog by remember { mutableStateOf(false) }
    var selectedThreadForActions by remember { mutableStateOf<ChatThreadSummary?>(null) }
    var confirmDeleteThread by remember { mutableStateOf<ChatThreadSummary?>(null) }

    LaunchedEffect(featurePolicy.allowGroupCreate) {
        if (!featurePolicy.allowGroupCreate) {
            showCreateGroup = false
        }
    }

    val parsedSearch = remember(searchQuery) {
        HybridNetworkPolicy.parsePeerSearchQuery(searchQuery)
    }

    val unifiedThreads = remember(state.customGroupThreads, state.peerThreads, searchQuery) {
        val activePeers = state.peerThreads.filter {
            it.lastMessage != null || it.isPinned || it.unreadCount > 0 || searchQuery.isNotBlank()
        }
        val all = (state.customGroupThreads + activePeers)
            .sortedWith(
                compareByDescending<ChatThreadSummary> { it.isPinned }
                    .thenByDescending { it.lastMessage?.timestamp ?: 0L }
                    .thenByDescending { it.isOnline }
                    .thenByDescending { it.lastSeen }
            )
        if (searchQuery.isBlank()) {
            all
        } else {
            all.filter { thread ->
                thread.title.contains(searchQuery, ignoreCase = true) ||
                    (thread.lastMessage?.content?.contains(searchQuery, ignoreCase = true) == true) ||
                    HybridNetworkPolicy.matchesPeerQuery(
                        rawQuery = searchQuery,
                        deviceId = thread.chatId,
                        deviceName = thread.title,
                        lastIp = thread.ipAddress,
                        privateNumber = thread.privateNumber,
                        serverHost = thread.serverHost,
                        qualifiedAddress = thread.qualifiedAddress
                    )
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                TopAppBar(
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (MaterialTheme.colorScheme.surface == WhatsAppDarkSurface) {
                                    Color.White
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            val networkDotColor by animateColorAsState(
                                targetValue = if (state.isInternetAvailable) StatusOnlineGreen else HybridCyan,
                                animationSpec = tween(250),
                                label = "home_network_dot"
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(networkDotColor)
                                )
                                Text(
                                    text = state.hybridModeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f)
                                )
                            }
                        }
                    },
                    actions = {
                        val onlinePillBg by animateColorAsState(
                            targetValue = if (state.onlineCount > 0) {
                                StatusOnlineGreen.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                            },
                            animationSpec = tween(240),
                            label = "online_pill_bg"
                        )
                        val onlinePillBorder by animateColorAsState(
                            targetValue = if (state.onlineCount > 0) {
                                StatusOnlineGreen.copy(alpha = 0.36f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                            },
                            animationSpec = tween(240),
                            label = "online_pill_border"
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = onlinePillBg,
                            border = BorderStroke(width = 1.dp, color = onlinePillBorder),
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { showConnectedPeersSheet = true }
                                .testTag("top_online_devices_pill")
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .animateContentSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (state.onlineCount > 0) StatusOnlineGreen
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                        )
                                )
                                Text(
                                    text = "${state.onlineCount} متصل",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (state.onlineCount > 0) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (featurePolicy.allowStatusPost) {
                            IconButton(
                                onClick = onOpenStatuses,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("top_camera_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = stringResource(R.string.add_image_status),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("top_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "القائمة",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("خلفية الشاشة الرئيسية") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Wallpaper, contentDescription = null)
                                    },
                                    onClick = {
                                        showMenu = false
                                        showHomeWallpaperDialog = true
                                    },
                                    modifier = Modifier.testTag("menu_home_wallpaper_item")
                                )
                                if (featurePolicy.allowAiAssistant) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ai_assistant_full_name)) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = EmeraldPrimary
                                            )
                                        },
                                        onClick = {
                                            showMenu = false
                                            onOpenGemini()
                                        },
                                        modifier = Modifier.testTag("menu_ai_assistant_item")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.settings_title)) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Settings, contentDescription = null)
                                    },
                                    onClick = {
                                        showMenu = false
                                        onOpenIdentity()
                                    },
                                    modifier = Modifier.testTag("menu_settings_item")
                                )
                            }
                        }
                    }
                )

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                    border = BorderStroke(
                        width = 0.8.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .heightIn(min = 46.dp)
                        .testTag("whatsapp_search_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = if (featurePolicy.allowAiAssistant) {
                                        "اسأل مساعد سند أو ابحث..."
                                    } else {
                                        "ابحث بالاسم أو الرقم@السيرفر..."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(EmeraldPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_search_input")
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "مسح",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clickable { searchQuery = "" }
                            )
                            if (featurePolicy.allowAiAssistant) {
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                        }
                        if (featurePolicy.allowAiAssistant) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF3B82F6), Color(0xFF9333EA), EmeraldPrimary)
                                        )
                                    )
                                    .clickable(onClick = onOpenGemini)
                                    .testTag("search_bar_gemini_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = stringResource(R.string.ai_assistant_short_name),
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        },
        floatingActionButton = {
            if (featurePolicy.allowAiAssistant || featurePolicy.allowGroupCreate) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (featurePolicy.allowAiAssistant) {
                        FloatingActionButton(
                            onClick = onOpenGemini,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = Color(0xFFA855F7),
                            shape = CircleShape,
                            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("gemini_fab")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = stringResource(R.string.ai_assistant_full_name),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    if (featurePolicy.allowGroupCreate) {
                        ExtendedFloatingActionButton(
                            onClick = { showCreateGroup = true },
                            containerColor = EmeraldPrimary,
                            contentColor = Color.White,
                            shape = RoundedCornerShape(16.dp),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.GroupAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            text = {
                                Text(
                                    text = "إنشاء مجموعة",
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.testTag("new_group_fab")
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ChatWallpaperBackground(
                wallpaperId = appSettings.homeWallpaperId,
                customImagePath = appSettings.homeWallpaperPath,
                darkTheme = appSettings.isDarkMode,
                modifier = Modifier.fillMaxSize()
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Transparent)
                    .testTag("chats_list"),
                contentPadding = PaddingValues(top = 6.dp, bottom = 124.dp)
            ) {
                if (unifiedThreads.isNotEmpty()) {
                    items(unifiedThreads, key = { it.chatId }) { thread ->
                        CleanChatRowItem(
                            thread = thread,
                            isTyping = state.typingByChat.containsKey(thread.chatId),
                            isSelected = selectedChatId == thread.chatId,
                            isDarkMode = appSettings.isDarkMode,
                            onClick = { onOpenChat(thread.chatId) },
                            onLongClick = { selectedThreadForActions = thread }
                        )
                    }
                } else {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface.copy(
                                alpha = if (appSettings.isDarkMode) 0.78f else 0.88f
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 28.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (searchQuery.isBlank()) "لا توجد محادثات نشطة حالياً"
                                    else "لا توجد نتائج مطابقة لـ «$searchQuery»",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "تظهر هنا محادثاتك ومجموعاتك الفعلية، ويمكنك استعراض الأجهزة المتصلة من المؤشر العلوي.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                OutlinedButton(
                                    onClick = { showConnectedPeersSheet = true },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Radar,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.browse_online_devices))
                                }
                            }
                        }
                    }
                }

                if (searchQuery.isNotBlank() && (parsedSearch.isQualified || parsedSearch.isNumericPrivateNumber)) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(
                                alpha = if (appSettings.isDarkMode) 0.82f else 0.92f
                            ),
                            border = BorderStroke(
                                width = 0.8.dp,
                                color = HybridCyan.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onQuickScanPeers(searchQuery.trim()) }
                                .testTag("home_direct_server_search_row")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(HybridCyan.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Radar,
                                        contentDescription = null,
                                        tint = HybridCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (parsedSearch.isQualified) {
                                            "بحث مباشر عن «${parsedSearch.normalizedQuery}»"
                                        } else {
                                            "بحث مباشر بالرقم الخاص «${parsedSearch.privateNumber}»"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (quickScanState.isScanning) {
                                            "جاري البحث عبر وسيط سند…"
                                        } else if (quickScanState.statusMessage.isNotBlank()) {
                                            quickScanState.statusMessage
                                        } else {
                                            "اضغط للبحث السريع والربط عبر السيرفر"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (searchQuery.isNotBlank() && featurePolicy.allowAiAssistant) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(
                                alpha = if (appSettings.isDarkMode) 0.8f else 0.9f
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenGemini)
                                .testTag("home_search_ask_ai_row")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(EmeraldPrimary.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Text(
                                    text = "اسأل مساعد سند للذكاء الاصطناعي عن «$searchQuery»",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EmeraldPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConnectedPeersSheet) {
        ConnectedPeersBottomSheet(
            peers = state.allPeers,
            localIp = state.localIp,
            isEngineRunning = state.isEngineRunning,
            onSelectPeer = { peer -> onOpenChat(peer.deviceId) },
            quickScanState = quickScanState,
            onQuickScanPeers = onQuickScanPeers,
            onDismiss = { showConnectedPeersSheet = false }
        )
    }

    if (showHomeWallpaperDialog) {
        ChatWallpaperPickerDialog(
            currentWallpaperId = appSettings.homeWallpaperId,
            customImagePath = appSettings.homeWallpaperPath,
            isDarkTheme = appSettings.isDarkMode,
            onSelectPreset = onSelectHomeWallpaperPreset,
            onSelectCustomImage = onSelectCustomHomeWallpaper,
            onDismiss = { showHomeWallpaperDialog = false },
            dialogTitle = stringResource(R.string.home_wallpaper_title),
            isHomePreview = true
        )
    }

    if (showCreateGroup && featurePolicy.allowGroupCreate) {
        CreateGroupDialog(
            peers = state.allPeers,
            onDismiss = { showCreateGroup = false },
            onCreate = { name, iconKey, colorInt, peers ->
                showCreateGroup = false
                if (featurePolicy.allowGroupCreate) {
                    onCreateCustomGroup(name, iconKey, colorInt, peers)
                } else {
                    onGroupCreateBlocked()
                }
            }
        )
    }

    selectedThreadForActions?.let { thread ->
        AlertDialog(
            onDismissRequest = { selectedThreadForActions = null },
            title = {
                Text(
                    text = thread.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    ListItem(
                        headlineContent = {
                            Text(if (thread.isPinned) "إلغاء تثبيت المحادثة" else "تثبيت في الأعلى")
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = null,
                                tint = if (thread.isPinned) EmeraldPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onTogglePinChat(thread.chatId)
                                selectedThreadForActions = null
                            }
                            .testTag("action_pin_chat")
                    )

                    if (!thread.isGroup) {
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = if (thread.isBlocked) "إلغاء حظر المستخدم" else "حظر المستخدم",
                                    color = if (thread.isBlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                            },
                            leadingContent = {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = null,
                                    tint = if (thread.isBlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onToggleBlockPeer(thread.chatId)
                                    selectedThreadForActions = null
                                }
                                .testTag("action_block_peer")
                        )
                    }

                    ListItem(
                        headlineContent = {
                            Text(
                                text = "حذف المحادثة",
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                confirmDeleteThread = thread
                                selectedThreadForActions = null
                            }
                            .testTag("action_delete_chat")
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedThreadForActions = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    confirmDeleteThread?.let { thread ->
        AlertDialog(
            onDismissRequest = { confirmDeleteThread = null },
            title = { Text("حذف المحادثة") },
            text = { Text("هل أنت متأكد من حذف محادثة «${thread.title}» وجميع رسائلها نهائياً؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteChat(thread.chatId)
                        confirmDeleteThread = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_chat_btn")
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteThread = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CleanChatRowItem(
    thread: ChatThreadSummary,
    isTyping: Boolean,
    isSelected: Boolean,
    isDarkMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = if (isDarkMode) 0.68f else 0.86f)
        },
        animationSpec = tween(180),
        label = "chat_row_bg"
    )

    Surface(
        color = backgroundColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isSelected) EmeraldPrimary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("chat_row_${thread.chatId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(
                name = thread.title,
                avatarColor = thread.avatarColor,
                isOnline = thread.isOnline,
                isGroup = thread.isCustomGroup,
                groupIconKey = thread.groupIconKey,
                size = 52.dp,
                showStatusDot = !thread.isCustomGroup
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = thread.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (thread.isBlocked) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = "محظور",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (thread.isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "مثبتة",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(15.dp)
                                    .padding(end = 4.dp)
                            )
                        }
                        if (thread.lastMessage != null) {
                            Text(
                                text = formatTimeShort(thread.lastMessage.timestamp),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (thread.unreadCount > 0) StatusOnlineGreen
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isTyping) {
                            Text(
                                text = stringResource(R.string.typing_indicator),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = StatusOnlineGreen
                            )
                        } else {
                            val lastMsg = thread.lastMessage
                            if (lastMsg != null && lastMsg.isOutgoing) {
                                MessageStatusIcon(status = lastMsg.status)
                            }
                            if (lastMsg != null) {
                                if (lastMsg.type == LanProtocol.MSG_TYPE_IMAGE) {
                                    Icon(
                                        imageVector = Icons.Rounded.Image,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                } else if (lastMsg.type == LanProtocol.MSG_TYPE_FILE) {
                                    Icon(
                                        imageVector = Icons.Rounded.InsertDriveFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                } else if (lastMsg.type == LanProtocol.MSG_TYPE_VOICE) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = null,
                                        tint = StatusOnlineGreen,
                                        modifier = Modifier.size(15.dp)
                                    )
                                } else if (lastMsg.type == LanProtocol.MSG_TYPE_CALL) {
                                    Icon(
                                        imageVector = Icons.Rounded.Videocam,
                                        contentDescription = null,
                                        tint = StatusOnlineGreen,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = formatMessagePreview(lastMsg, isGroup = thread.isCustomGroup),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = if (thread.isCustomGroup) "مجموعة محلية جديدة"
                                    else if (thread.isOnline) "متصل الآن عبر الشبكة"
                                    else "غير متصل",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = thread.unreadCount > 0,
                        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.8f),
                        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.8f)
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(StatusOnlineGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (thread.unreadCount > 99) "99+" else thread.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MessageStatusIcon(status: String, modifier: Modifier = Modifier) {
    when (status) {
        LanProtocol.STATUS_SENDING -> Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.size(15.dp)
        )
        LanProtocol.STATUS_SENT -> Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.size(15.dp)
        )
        LanProtocol.STATUS_DELIVERED -> Icon(
            imageVector = Icons.Rounded.DoneAll,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.size(15.dp)
        )
        LanProtocol.STATUS_READ -> Icon(
            imageVector = Icons.Rounded.DoneAll,
            contentDescription = null,
            tint = StatusReadBlue,
            modifier = modifier.size(15.dp)
        )
        LanProtocol.STATUS_FAILED -> Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = modifier.size(15.dp)
        )
    }
}

private fun formatMessagePreview(message: MessageEntity, isGroup: Boolean): String {
    val body = when (message.type) {
        LanProtocol.MSG_TYPE_IMAGE -> "صورة: ${message.fileName ?: "مرفق"}"
        LanProtocol.MSG_TYPE_FILE -> "ملف: ${message.fileName ?: "مرفق"}"
        LanProtocol.MSG_TYPE_VOICE -> "رسالة صوتية (${message.content})"
        LanProtocol.MSG_TYPE_CALL -> message.content
        else -> message.content
    }
    return if (isGroup && !message.isOutgoing) {
        "~ ${message.senderName}: $body"
    } else {
        body
    }
}
