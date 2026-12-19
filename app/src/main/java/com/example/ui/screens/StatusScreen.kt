package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.LanAppContainer
import com.example.data.local.LocalStatusEntity
import com.example.ui.MessengerHomeUiState
import com.example.ui.PeerStatusBundle
import com.example.ui.components.PeerAvatar
import com.example.ui.components.SanadStaggeredReveal
import com.example.ui.components.formatRelativeTimeArabic
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.StatusOnlineGreen
import java.io.File

@Composable
fun StatusesTabScreen(
    state: MessengerHomeUiState,
    closeFriendsIds: Set<String> = emptySet(),
    onUpdateCloseFriendsIds: (Set<String>) -> Unit = {},
    onPublishTextStatus: (String, Int) -> Unit,
    onPublishEnhancedTextStatus: (
        text: String,
        backgroundColor: Int,
        audienceMode: String,
        audiencePeerIds: List<String>,
        questionPrompt: String?,
        overlaysJson: String,
        musicLabel: String?
    ) -> Unit = { txt, bg, _, _, _, _, _ -> onPublishTextStatus(txt, bg) },
    onPublishVoiceStatus: (
        audioFile: File,
        durationMs: Long,
        backgroundColor: Int,
        audienceMode: String,
        audiencePeerIds: List<String>,
        questionPrompt: String?
    ) -> Unit = { _, _, _, _, _, _ -> },
    onPublishImageStatus: (Uri, String) -> Unit,
    onPublishVideoStatus: (Uri, String) -> Unit,
    onPublishEnhancedMediaStatus: (
        uri: Uri,
        caption: String,
        isVideo: Boolean,
        audienceMode: String,
        audiencePeerIds: List<String>,
        questionPrompt: String?,
        overlaysJson: String,
        trimStartMs: Long,
        trimEndMs: Long,
        isMuted: Boolean,
        musicLabel: String?
    ) -> Unit = { uri, cap, isVid, _, _, _, _, _, _, _, _ ->
        if (isVid) onPublishVideoStatus(uri, cap) else onPublishImageStatus(uri, cap)
    },
    onAnswerStatusQuestion: (String, String) -> Unit = { _, _ -> },
    onToggleFavoriteAnswer: (String, String) -> Unit = { _, _ -> },
    onRepublishStatus: (LocalStatusEntity) -> Unit = {},
    onMarkViewed: (String) -> Unit,
    onDeleteStatus: (String) -> Unit,
    onReplyToStatus: (LocalStatusEntity, String) -> Unit,
    statusDurationHours: Int = 24,
    maxVideoDurationSeconds: Int = 60,
    allowStatusPost: Boolean = true,
    onStatusPostBlocked: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showQuickAddSheet by remember { mutableStateOf(false) }
    var showTextComposer by remember { mutableStateOf(false) }
    var showVoiceComposer by remember { mutableStateOf(false) }
    var showStandaloneMusicPicker by remember { mutableStateOf(false) }
    var showMyStatusManager by remember { mutableStateOf(false) }

    var pendingMediaUri by remember { mutableStateOf<Pair<Uri, Boolean>?>(null) }
    var pendingMusicLabel by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    var activeBundle by remember { mutableStateOf<PeerStatusBundle?>(null) }
    var activeInitialIndex by remember { mutableIntStateOf(0) }

    androidx.compose.runtime.LaunchedEffect(allowStatusPost) {
        if (!allowStatusPost) {
            showQuickAddSheet = false
            showTextComposer = false
            showVoiceComposer = false
            showStandaloneMusicPicker = false
            pendingMediaUri = null
            pendingMusicLabel = null
        }
    }

    // Direct system Gallery picker launching ACTION_PICK directly
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        LanAppContainer.getInstance(context).authLockManager.finishMediaPick()
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                val mimeType = context.contentResolver.getType(uri) ?: ""
                val isVideo = mimeType.startsWith("video/", ignoreCase = true) ||
                    uri.toString().contains("video", true) ||
                    uri.toString().endsWith(".mp4", true) ||
                    uri.toString().endsWith(".mkv", true)
                pendingMediaUri = uri to isVideo
            }
        }
    }

    val launchGallery: () -> Unit = {
        LanAppContainer.getInstance(context).authLockManager.startMediaPick()
        val intent = android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            putExtra(android.content.Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
        }
        val chooser = android.content.Intent.createChooser(intent, "اختر صورة أو فيديو")
        mediaPickerLauncher.launch(chooser)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        LanAppContainer.getInstance(context).authLockManager.finishMediaPick()
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            pendingMediaUri = uri to false
        }
    }

    val launchCameraCapture: () -> Unit = {
        val dir = File(context.cacheDir, "camera_temp").apply { mkdirs() }
        val file = File(dir, "status_cam_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCameraUri = uri
        LanAppContainer.getInstance(context).authLockManager.startMediaPick()
        cameraLauncher.launch(uri)
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            Toast.makeText(context, "يلزم إذن الكاميرا لالتقاط صورة الحالة", Toast.LENGTH_SHORT).show()
        }
    }

    val launchCameraWithPermission: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) launchCameraCapture()
        else cameraPermLauncher.launch(Manifest.permission.CAMERA)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            if (allowStatusPost) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = { showTextComposer = true },
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("add_text_status_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.add_text_status)
                        )
                    }
                    FloatingActionButton(
                        onClick = launchGallery,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("add_image_status_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = stringResource(R.string.add_image_status)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("statuses_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (allowStatusPost || state.myStatusBundle != null) {
                item {
                    SanadStaggeredReveal(index = 0) {
                        MyStatusCard(
                            state = state,
                            myBundle = state.myStatusBundle,
                            allowStatusPost = allowStatusPost,
                            onOpenMyStatuses = {
                                if (state.myStatusBundle != null) {
                                    showMyStatusManager = true
                                } else if (allowStatusPost) {
                                    showQuickAddSheet = true
                                } else {
                                    onStatusPostBlocked()
                                }
                            },
                            onAddText = {
                                if (allowStatusPost) showTextComposer = true else onStatusPostBlocked()
                            },
                            onAddVoice = {
                                if (allowStatusPost) showVoiceComposer = true else onStatusPostBlocked()
                            },
                            onAddGallery = {
                                if (allowStatusPost) launchGallery() else onStatusPostBlocked()
                            }
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.network_statuses_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                )
            }

            if (state.peerStatusBundles.isEmpty()) {
                item {
                    SanadStaggeredReveal(index = 1) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "لا توجد حالات منشورة في الشبكة الآن",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "انشر حالة نصية أو صوتية أو صورة/فيديو من المعرض ليراها المختارون خلال $statusDurationHours ساعة بدون إنترنت.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(state.peerStatusBundles, key = { _, bundle -> bundle.authorId }) { index, bundle ->
                    SanadStaggeredReveal(index = index + 1) {
                        PeerStatusRowCard(
                            bundle = bundle,
                            onClick = {
                                activeInitialIndex = 0
                                activeBundle = bundle
                            }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "تختفي الحالات المنشورة تلقائياً بعد مرور $statusDurationHours ساعة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    if (showQuickAddSheet && allowStatusPost) {
        AddStatusQuickSheet(
            onOpenTextComposer = { showTextComposer = true },
            onOpenVoiceComposer = { showVoiceComposer = true },
            onOpenMusicStatus = { showStandaloneMusicPicker = true },
            onOpenCamera = launchCameraWithPermission,
            onOpenGallery = launchGallery,
            onDismiss = { showQuickAddSheet = false }
        )
    }

    if (showStandaloneMusicPicker && allowStatusPost) {
        OfflineMusicPickerSheet(
            currentMusicLabel = pendingMusicLabel,
            onSelectMusic = { track ->
                if (track != null) {
                    pendingMusicLabel = track.titleAr
                    launchGallery()
                }
            },
            onDismiss = { showStandaloneMusicPicker = false }
        )
    }

    if (showTextComposer && allowStatusPost) {
        TextStatusComposerDialog(
            allPeers = state.allPeers,
            closeFriendsIds = closeFriendsIds,
            onUpdateCloseFriendsIds = onUpdateCloseFriendsIds,
            onSwitchToVoice = { showVoiceComposer = true },
            onSwitchToGallery = launchGallery,
            onDismiss = { showTextComposer = false },
            onPublish = { text, bgColor, audienceMode, audienceIds, question, overlaysJson, musicLabel ->
                if (allowStatusPost) {
                    onPublishEnhancedTextStatus(
                        text,
                        bgColor,
                        audienceMode.key,
                        audienceIds,
                        question,
                        overlaysJson,
                        musicLabel
                    )
                } else {
                    onStatusPostBlocked()
                }
                showTextComposer = false
            }
        )
    }

    if (showVoiceComposer && allowStatusPost) {
        VoiceStatusComposerDialog(
            identityName = state.identity.deviceName,
            identityAvatarColor = state.identity.avatarColor,
            allPeers = state.allPeers,
            closeFriendsIds = closeFriendsIds,
            onUpdateCloseFriendsIds = onUpdateCloseFriendsIds,
            onSwitchToText = { showTextComposer = true },
            onSwitchToGallery = launchGallery,
            onDismiss = { showVoiceComposer = false },
            onPublishVoice = { file, durationMs, bgColor, audienceMode, audienceIds, question ->
                if (allowStatusPost) {
                    onPublishVoiceStatus(file, durationMs, bgColor, audienceMode.key, audienceIds, question)
                } else {
                    onStatusPostBlocked()
                }
                showVoiceComposer = false
            }
        )
    }

    if (allowStatusPost) {
        pendingMediaUri?.let { (uri, isVideo) ->
            StatusMediaEditorDialog(
                mediaUri = uri,
                isVideo = isVideo,
                allPeers = state.allPeers,
                initialAudienceMode = StatusAudienceMode.ALL_CONTACTS,
                initialExcludedIds = emptySet(),
                initialIncludedIds = emptySet(),
                closeFriendsIds = closeFriendsIds,
                maxVideoDurationSeconds = maxVideoDurationSeconds,
                initialMusicLabel = pendingMusicLabel,
                onUpdateCloseFriendsIds = onUpdateCloseFriendsIds,
                onDismiss = {
                    pendingMediaUri = null
                    pendingMusicLabel = null
                },
                onPublish = { caption, audienceMode, audienceIds, question, overlaysJson, trimStartMs, trimEndMs, isMuted, musicLabel ->
                    if (allowStatusPost) {
                        onPublishEnhancedMediaStatus(
                            uri,
                            caption,
                            isVideo,
                            audienceMode.key,
                            audienceIds,
                            question,
                            overlaysJson,
                            trimStartMs,
                            trimEndMs,
                            isMuted,
                            musicLabel
                        )
                    } else {
                        onStatusPostBlocked()
                    }
                    pendingMediaUri = null
                    pendingMusicLabel = null
                }
            )
        }
    }

    if (showMyStatusManager) {
        val myBundle = state.myStatusBundle
        if (myBundle == null || myBundle.statuses.isEmpty()) {
            showMyStatusManager = false
        } else {
            MyStatusManagementDialog(
                myBundle = myBundle,
                statusDurationHours = statusDurationHours,
                allowStatusPost = allowStatusPost,
                onPreviewStatus = { idx ->
                    activeInitialIndex = idx
                    activeBundle = myBundle
                },
                onRepublishStatus = { status ->
                    if (allowStatusPost) onRepublishStatus(status) else onStatusPostBlocked()
                },
                onDeleteStatus = onDeleteStatus,
                onToggleFavoriteAnswer = onToggleFavoriteAnswer,
                onAddTextStatus = {
                    if (allowStatusPost) showTextComposer = true else onStatusPostBlocked()
                },
                onAddGalleryStatus = {
                    if (allowStatusPost) launchGallery() else onStatusPostBlocked()
                },
                onDismiss = { showMyStatusManager = false }
            )
        }
    }

    activeBundle?.let { bundle ->
        val freshBundle = if (bundle.isOutgoing) {
            state.myStatusBundle
        } else {
            state.peerStatusBundles.firstOrNull { it.authorId == bundle.authorId }
        }
        if (freshBundle == null || freshBundle.statuses.isEmpty()) {
            activeBundle = null
        } else {
            StatusViewerDialog(
                bundle = freshBundle,
                initialIndex = activeInitialIndex,
                onDismiss = { activeBundle = null },
                onMarkViewed = onMarkViewed,
                onDeleteStatus = onDeleteStatus,
                onAnswerQuestion = onAnswerStatusQuestion,
                onToggleFavoriteAnswer = onToggleFavoriteAnswer,
                onReply = onReplyToStatus
            )
        }
    }
}

@Composable
private fun MyStatusCard(
    state: MessengerHomeUiState,
    myBundle: PeerStatusBundle?,
    allowStatusPost: Boolean = true,
    onOpenMyStatuses: () -> Unit,
    onAddText: () -> Unit,
    onAddVoice: () -> Unit,
    onAddGallery: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onOpenMyStatuses)
            .testTag("my_status_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shape = MaterialTheme.shapes.large
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(56.dp)) {
                PeerAvatar(
                    name = state.identity.deviceName,
                    avatarColor = state.identity.avatarColor,
                    isOnline = myBundle != null,
                    size = 54.dp,
                    showStatusDot = false
                )
                if (allowStatusPost) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.my_status_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (myBundle != null) {
                        "${myBundle.statuses.size} حالة نشطة • ${formatRelativeTimeArabic(myBundle.latestTimestamp)}"
                    } else {
                        "اضغط لإضافة حالة أو إدارة حالاتك"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (allowStatusPost) {
                IconButton(
                    onClick = onAddVoice,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("my_status_voice_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "حالة صوتية",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onAddText,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.add_text_status),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onAddGallery,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("my_status_gallery_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = stringResource(R.string.add_image_status),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun PeerStatusRowCard(
    bundle: PeerStatusBundle,
    onClick: () -> Unit
) {
    val ringColor = if (bundle.hasUnviewed) StatusOnlineGreen else StatusOfflineSlate.copy(alpha = 0.5f)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("peer_status_${bundle.authorId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .border(2.5.dp, ringColor, CircleShape)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                PeerAvatar(
                    name = bundle.authorName,
                    avatarColor = bundle.authorAvatarColor,
                    isOnline = bundle.hasUnviewed,
                    size = 48.dp,
                    showStatusDot = false
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bundle.authorName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${bundle.statuses.size} حالة • ${formatRelativeTimeArabic(bundle.latestTimestamp)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
