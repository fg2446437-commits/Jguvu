package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.audio.VoiceNotePlayer
import com.example.data.audio.VoiceNoteRecorder
import com.example.data.audio.formatDurationMillis
import com.example.data.local.LocalStatusEntity
import com.example.data.local.PeerEntity
import com.example.data.network.LanProtocol
import com.example.ui.PeerStatusBundle
import com.example.ui.components.PeerAvatar
import com.example.ui.components.formatRelativeTimeArabic
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.StatusBgPalette
import com.example.ui.theme.StatusOnlineGreen
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddStatusQuickSheet(
    onOpenTextComposer: () -> Unit,
    onOpenVoiceComposer: () -> Unit,
    onOpenMusicStatus: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenGallery: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF101B21),
        contentColor = Color.White,
        modifier = Modifier.testTag("add_status_quick_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
                }
                Text(
                    text = "إضافة حالة",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.size(48.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                QuickStatusModePill(
                    label = "نص",
                    icon = Icons.Rounded.Edit,
                    onClick = {
                        onDismiss()
                        onOpenTextComposer()
                    },
                    testTag = "quick_mode_text"
                )
                QuickStatusModePill(
                    label = "موسيقى",
                    icon = Icons.Rounded.MusicNote,
                    onClick = {
                        onDismiss()
                        onOpenMusicStatus()
                    },
                    testTag = "quick_mode_music"
                )
                QuickStatusModePill(
                    label = "مخطط",
                    icon = Icons.Rounded.GridView,
                    onClick = {
                        onDismiss()
                        onOpenGallery()
                    },
                    testTag = "quick_mode_layout"
                )
                QuickStatusModePill(
                    label = "صوتية",
                    icon = Icons.Rounded.Mic,
                    onClick = {
                        onDismiss()
                        onOpenVoiceComposer()
                    },
                    testTag = "quick_mode_voice"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF19262E),
                    border = BorderStroke(1.dp, Color(0xFF283C47)),
                    modifier = Modifier
                        .weight(1f)
                        .height(112.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            onDismiss()
                            onOpenCamera()
                        }
                        .testTag("quick_camera_tile")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = "الكاميرا",
                            tint = StatusOnlineGreen,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("الكاميرا", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF19262E),
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(112.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            onDismiss()
                            onOpenGallery()
                        }
                        .testTag("quick_gallery_tile")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "معرض الصور والفيديو",
                            tint = Color(0xFF6EE7B7),
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("المعرض", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun QuickStatusModePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(6.dp)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xFF1C2B33)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

@Composable
fun VoiceStatusComposerDialog(
    identityName: String,
    identityAvatarColor: Int,
    allPeers: List<PeerEntity>,
    closeFriendsIds: Set<String>,
    onUpdateCloseFriendsIds: (Set<String>) -> Unit,
    onSwitchToText: () -> Unit,
    onSwitchToGallery: () -> Unit,
    onDismiss: () -> Unit,
    onPublishVoice: (
        audioFile: File,
        durationMs: Long,
        backgroundColor: Int,
        audienceMode: StatusAudienceMode,
        audiencePeerIds: List<String>,
        questionPrompt: String?
    ) -> Unit
) {
    val context = LocalContext.current
    val recorder = remember { VoiceNoteRecorder(context) }
    val player = remember { VoiceNotePlayer() }
    val isPlaying by player.isPlaying.collectAsStateWithLifecycle()

    var selectedColorIdx by remember { mutableIntStateOf(5) }
    val bgColor = StatusBgPalette[selectedColorIdx % StatusBgPalette.size]

    var isRecording by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var amplitude by remember { mutableFloatStateOf(0.15f) }
    var recordedResult by remember { mutableStateOf<Pair<File, Long>?>(null) }

    var audienceMode by remember { mutableStateOf(StatusAudienceMode.ALL_CONTACTS) }
    var excludedIds by remember { mutableStateOf(emptySet<String>()) }
    var includedIds by remember { mutableStateOf(emptySet<String>()) }
    var closeFriendsDraft by remember(closeFriendsIds) { mutableStateOf(closeFriendsIds) }
    var showAudienceSheet by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            recorder.cancelRecording()
            player.release()
        }
    }

    LaunchedEffect(isRecording) {
        val started = System.currentTimeMillis()
        while (isRecording) {
            elapsedMs = System.currentTimeMillis() - started
            amplitude = recorder.getNormalizedAmplitude().coerceAtLeast(0.12f)
            if (elapsedMs >= 30_000L) {
                recordedResult = recorder.stopRecording()
                isRecording = false
                break
            }
            delay(80L)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            player.stop()
            recordedResult = null
            if (recorder.startRecording()) {
                isRecording = true
            } else {
                Toast.makeText(context, "تعذر تشغيل مسجل الصوت", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "يلزم إذن الميكروفون لتسجيل حالة صوتية", Toast.LENGTH_SHORT).show()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(bgColor))
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("voice_status_composer_dialog")
        ) {
            // Top palette + close controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.35f),
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .clickable { selectedColorIdx = (selectedColorIdx + 1) % StatusBgPalette.size }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Palette, contentDescription = "تبديل لون الخلفية", tint = Color.White)
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.35f),
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                }
            }

            // Center waveform pill matching Screenshot 1
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.24f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .align(Alignment.Center)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val rec = recordedResult
                    if (rec != null && !isRecording) {
                        IconButton(
                            onClick = { player.togglePlay("voice_preview", rec.first.absolutePath, rec.second) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "معاينة",
                                tint = Color.White
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        for (i in 0 until 18) {
                            val barScale = if (isRecording) {
                                ((amplitude * ((i % 4) + 1) / 3.5f) + 0.2f).coerceIn(0.2f, 1f)
                            } else if (rec != null) {
                                (0.28f + ((i * 7) % 5) * 0.14f)
                            } else {
                                0.14f
                            }
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height((28 * barScale).dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = if (isRecording || rec != null) 0.92f else 0.45f))
                            )
                        }
                    }

                    Text(
                        text = when {
                            isRecording -> formatDurationMillis(elapsedMs)
                            rec != null -> formatDurationMillis(rec.second)
                            else -> "0:00"
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )

                    Box(modifier = Modifier.size(48.dp)) {
                        PeerAvatar(
                            name = identityName,
                            avatarColor = identityAvatarColor,
                            isOnline = isRecording,
                            size = 46.dp,
                            showStatusDot = false
                        )
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.5f))
                                .padding(2.dp)
                        )
                    }
                }
            }

            // Bottom control bar + mode switcher + Mic/Send action
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.38f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val rec = recordedResult
                    if (rec != null && !isRecording) {
                        FilledIconButton(
                            onClick = {
                                val targetIds = resolveAudienceIdsForSelection(
                                    audienceMode,
                                    excludedIds,
                                    includedIds,
                                    closeFriendsDraft,
                                    allPeers
                                )
                                onPublishVoice(rec.first, rec.second, bgColor, audienceMode, targetIds, null)
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color(0xFF25D366),
                                contentColor = Color(0xFF042F1E)
                            ),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("publish_voice_status_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "نشر الحالة الصوتية")
                        }
                    } else {
                        FilledIconButton(
                            onClick = {
                                if (isRecording) {
                                    recordedResult = recorder.stopRecording()
                                    isRecording = false
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        player.stop()
                                        recordedResult = null
                                        if (recorder.startRecording()) isRecording = true
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (isRecording) Color(0xFFEF4444) else Color.White,
                                contentColor = if (isRecording) Color.White else Color(0xFF0F172A)
                            ),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("voice_record_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (isRecording) "إيقاف التسجيل" else "بدء التسجيل"
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusModeChip("صوتية", selected = true, onClick = {})
                        StatusModeChip("نص", selected = false, onClick = {
                            onDismiss()
                            onSwitchToText()
                        })
                        StatusModeChip("صورة", selected = false, onClick = {
                            onDismiss()
                            onSwitchToGallery()
                        })
                    }

                    val targetIds = resolveAudienceIdsForSelection(
                        audienceMode,
                        excludedIds,
                        includedIds,
                        closeFriendsDraft,
                        allPeers
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.Black.copy(alpha = 0.35f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showAudienceSheet = true }
                    ) {
                        Text(
                            text = StatusJsonCodec.formatAudienceSummary(audienceMode.key, targetIds.size),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (showAudienceSheet) {
        StatusAudienceSheet(
            selectedMode = audienceMode,
            excludedPeerIds = excludedIds,
            includedPeerIds = includedIds,
            closeFriendsIds = closeFriendsDraft,
            allPeers = allPeers,
            onApplyAudience = { m, ex, inc, cf ->
                audienceMode = m
                excludedIds = ex
                includedIds = inc
                closeFriendsDraft = cf
                onUpdateCloseFriendsIds(cf)
            },
            onDismiss = { showAudienceSheet = false }
        )
    }
}

@Composable
fun TextStatusComposerDialog(
    allPeers: List<PeerEntity>,
    closeFriendsIds: Set<String>,
    onUpdateCloseFriendsIds: (Set<String>) -> Unit,
    onSwitchToVoice: () -> Unit,
    onSwitchToGallery: () -> Unit,
    onDismiss: () -> Unit,
    onPublish: (
        text: String,
        backgroundColor: Int,
        audienceMode: StatusAudienceMode,
        audiencePeerIds: List<String>,
        questionPrompt: String?,
        overlaysJson: String,
        musicLabel: String?
    ) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var selectedColor by remember { mutableIntStateOf(StatusBgPalette.first()) }
    var fontIdx by remember { mutableIntStateOf(0) }
    var questionPrompt by remember { mutableStateOf<String?>(null) }
    var selectedMusic by remember { mutableStateOf<String?>(null) }

    var showQuestionDialog by remember { mutableStateOf(false) }
    var showMusicSheet by remember { mutableStateOf(false) }
    var showAudienceSheet by remember { mutableStateOf(false) }
    var questionInput by remember { mutableStateOf("") }

    var audienceMode by remember { mutableStateOf(StatusAudienceMode.ALL_CONTACTS) }
    var excludedIds by remember { mutableStateOf(emptySet<String>()) }
    var includedIds by remember { mutableStateOf(emptySet<String>()) }
    var closeFriendsDraft by remember(closeFriendsIds) { mutableStateOf(closeFriendsIds) }

    val fontFamily = when (fontIdx % 3) {
        1 -> FontFamily.Serif
        2 -> FontFamily.Monospace
        else -> MaterialTheme.typography.headlineSmall.fontFamily
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(selectedColor))
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.35f),
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { fontIdx = (fontIdx + 1) % 3 }
                            .testTag("text_status_font_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Aa", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.35f),
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { showQuestionDialog = true }
                            .testTag("text_status_question_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Help, contentDescription = "إضافة سؤال", tint = Color.White)
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.35f),
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { showMusicSheet = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = "إضافة موسيقى", tint = Color.White)
                        }
                    }
                }

                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel), tint = Color.White)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                selectedMusic?.let { m ->
                    Surface(shape = RoundedCornerShape(16.dp), color = Color.Black.copy(alpha = 0.3f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(m, color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 240) text = it },
                    placeholder = {
                        Text(
                            text = "اكتب حالة",
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = fontFamily),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    textStyle = MaterialTheme.typography.headlineSmall.copy(
                        color = Color.White,
                        fontFamily = fontFamily,
                        textAlign = TextAlign.Center
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        cursorColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("text_status_input")
                )

                questionPrompt?.let { q ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White,
                        modifier = Modifier.clickable { showQuestionDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Help, contentDescription = null, tint = Color(0xFF00A884), modifier = Modifier.size(18.dp))
                            Text(q, color = Color(0xFF0F172A), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                ) {
                    StatusBgPalette.forEach { bg ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(bg))
                                .border(
                                    width = if (bg == selectedColor) 3.dp else 1.2.dp,
                                    color = Color.White,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = bg }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val targetIds = resolveAudienceIdsForSelection(
                        audienceMode,
                        excludedIds,
                        includedIds,
                        closeFriendsDraft,
                        allPeers
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.Black.copy(alpha = 0.32f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showAudienceSheet = true }
                    ) {
                        Text(
                            text = StatusJsonCodec.formatAudienceSummary(audienceMode.key, targetIds.size),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusModeChip("صوتية", selected = false, onClick = {
                            onDismiss()
                            onSwitchToVoice()
                        })
                        StatusModeChip("نص", selected = true, onClick = {})
                        StatusModeChip("صورة", selected = false, onClick = {
                            onDismiss()
                            onSwitchToGallery()
                        })
                    }

                    FilledIconButton(
                        onClick = {
                            val ids = resolveAudienceIdsForSelection(
                                audienceMode,
                                excludedIds,
                                includedIds,
                                closeFriendsDraft,
                                allPeers
                            )
                            val docJson = StatusJsonCodec.encodeVisualDocument(
                                StatusVisualDocument(fontStyleIndex = fontIdx)
                            )
                            onPublish(text, selectedColor, audienceMode, ids, questionPrompt, docJson, selectedMusic)
                        },
                        enabled = text.isNotBlank() || !questionPrompt.isNullOrBlank(),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color(0xFF25D366),
                            contentColor = Color(0xFF042F1E)
                        ),
                        modifier = Modifier
                            .size(54.dp)
                            .testTag("publish_text_status_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.send_message))
                    }
                }
            }
        }
    }

    if (showQuestionDialog) {
        AlertDialog(
            onDismissRequest = { showQuestionDialog = false },
            title = { Text("إضافة سؤال للحالة") },
            text = {
                OutlinedTextField(
                    value = questionInput,
                    onValueChange = { if (it.length <= 140) questionInput = it },
                    placeholder = { Text("اسأل أصدقاءك…") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        questionPrompt = questionInput.trim().takeIf { it.isNotEmpty() }
                        showQuestionDialog = false
                    }
                ) { Text("تم") }
            },
            dismissButton = {
                TextButton(onClick = { showQuestionDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showMusicSheet) {
        OfflineMusicPickerSheet(
            currentMusicLabel = selectedMusic,
            onSelectMusic = { selectedMusic = it?.titleAr },
            onDismiss = { showMusicSheet = false }
        )
    }

    if (showAudienceSheet) {
        StatusAudienceSheet(
            selectedMode = audienceMode,
            excludedPeerIds = excludedIds,
            includedPeerIds = includedIds,
            closeFriendsIds = closeFriendsDraft,
            allPeers = allPeers,
            onApplyAudience = { m, ex, inc, cf ->
                audienceMode = m
                excludedIds = ex
                includedIds = inc
                closeFriendsDraft = cf
                onUpdateCloseFriendsIds(cf)
            },
            onDismiss = { showAudienceSheet = false }
        )
    }
}

@Composable
private fun StatusModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) Color.White.copy(alpha = 0.28f) else Color.Transparent,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = Color.White,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun StatusViewerDialog(
    bundle: PeerStatusBundle,
    initialIndex: Int = 0,
    onDismiss: () -> Unit,
    onMarkViewed: (String) -> Unit,
    onDeleteStatus: (String) -> Unit,
    onAnswerQuestion: (String, String) -> Unit,
    onToggleFavoriteAnswer: (String, String) -> Unit,
    onReply: (LocalStatusEntity, String) -> Unit
) {
    var index by remember(bundle.authorId, initialIndex) { mutableIntStateOf(initialIndex) }
    val safeIndex = index.coerceIn(0, (bundle.statuses.size - 1).coerceAtLeast(0))
    val currentStatus = bundle.statuses.getOrNull(safeIndex) ?: return
    val context = LocalContext.current
    var replyText by remember { mutableStateOf("") }
    var answerInput by remember(currentStatus.statusId) { mutableStateOf("") }
    var showAnswersSheet by remember { mutableStateOf(false) }

    var currentProgress by remember(safeIndex) { mutableFloatStateOf(0f) }
    var isPaused by remember { mutableStateOf(false) }
    var videoViewRef by remember(safeIndex) { mutableStateOf<VideoView?>(null) }

    val voicePlayer = remember { VoiceNotePlayer() }
    val playingId by voicePlayer.playingMessageId.collectAsStateWithLifecycle()
    val isVoicePlaying by voicePlayer.isPlaying.collectAsStateWithLifecycle()
    val visualDoc = remember(currentStatus.overlaysJson) {
        StatusJsonCodec.decodeVisualDocument(currentStatus.overlaysJson)
    }
    val answers = remember(currentStatus.questionAnswersJson) {
        StatusJsonCodec.parseQuestionAnswers(currentStatus.questionAnswersJson)
    }

    DisposableEffect(Unit) {
        onDispose { voicePlayer.release() }
    }

    LaunchedEffect(currentStatus.statusId) {
        voicePlayer.stop()
        if (!currentStatus.isViewed) {
            onMarkViewed(currentStatus.statusId)
        }
    }

    val isVideo = currentStatus.type == LanProtocol.STATUS_TYPE_VIDEO && !currentStatus.imagePath.isNullOrBlank()
    val totalDurationMs = if (isVideo) {
        if (currentStatus.trimEndMs > currentStatus.trimStartMs) currentStatus.trimEndMs - currentStatus.trimStartMs else 8000L
    } else {
        5000L // 5 seconds per image/text status
    }

    LaunchedEffect(isPaused, videoViewRef) {
        val vv = videoViewRef
        if (vv != null && isVideo) {
            if (isPaused) {
                if (vv.isPlaying) vv.pause()
            } else {
                if (!vv.isPlaying) vv.start()
            }
        }
    }

    LaunchedEffect(safeIndex, isPaused) {
        if (isPaused) return@LaunchedEffect
        val startTime = System.currentTimeMillis() - (currentProgress * totalDurationMs).toLong()
        while (currentProgress < 1f) {
            if (isPaused) break
            val elapsed = System.currentTimeMillis() - startTime
            currentProgress = (elapsed.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)

            if (isVideo) {
                val vv = videoViewRef
                if (vv != null) {
                    val pos = runCatching { vv.currentPosition }.getOrDefault(0)
                    val start = currentStatus.trimStartMs.toInt()
                    val end = if (currentStatus.trimEndMs > start) currentStatus.trimEndMs.toInt() else (vv.duration.takeIf { it > 0 } ?: (start + 6000))
                    if (end > start) {
                        currentProgress = ((pos - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
                        if (pos >= end || (vv.duration > 0 && pos >= vv.duration - 50)) {
                            currentProgress = 1f
                            break
                        }
                    }
                }
            }

            delay(50L)
        }

        if (currentProgress >= 1f && !isPaused) {
            if (safeIndex < bundle.statuses.lastIndex) {
                index = safeIndex + 1
                currentProgress = 0f
            } else {
                onDismiss()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (currentStatus.type == LanProtocol.STATUS_TYPE_TEXT || currentStatus.type == LanProtocol.STATUS_TYPE_VOICE) {
                        Color(currentStatus.backgroundColor)
                    } else {
                        Color.Black
                    }
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .pointerInput(safeIndex) {
                    detectTapGestures(
                        onPress = { offset ->
                            val pressStart = System.currentTimeMillis()
                            isPaused = true
                            val released = try {
                                awaitRelease()
                                true
                            } catch (e: Exception) {
                                false
                            }
                            isPaused = false
                            val pressDuration = System.currentTimeMillis() - pressStart
                            // Only a quick tap (< 280ms) navigates. Holding to pause resumes on release!
                            if (released && pressDuration < 280L) {
                                val screenWidth = size.width.toFloat()
                                if (offset.x < screenWidth / 3f) {
                                    if (safeIndex > 0) {
                                        index = safeIndex - 1
                                        currentProgress = 0f
                                    }
                                } else {
                                    if (safeIndex < bundle.statuses.lastIndex) {
                                        index = safeIndex + 1
                                        currentProgress = 0f
                                    } else {
                                        onDismiss()
                                    }
                                }
                            }
                        }
                    )
                }
                .testTag("status_viewer_dialog")
        ) {
            when {
                currentStatus.type == LanProtocol.STATUS_TYPE_IMAGE && !currentStatus.imagePath.isNullOrBlank() -> {
                    AsyncImage(
                        model = File(currentStatus.imagePath),
                        contentDescription = currentStatus.textContent,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                currentStatus.type == LanProtocol.STATUS_TYPE_VIDEO && !currentStatus.imagePath.isNullOrBlank() -> {
                    val videoFile = File(currentStatus.imagePath)
                    DisposableEffect(videoFile.absolutePath) {
                        onDispose { runCatching { videoViewRef?.stopPlayback() } }
                    }
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoURI(Uri.fromFile(videoFile))
                                setOnPreparedListener { mp ->
                                    mp.isLooping = false
                                    val vol = if (currentStatus.isMuted) 0f else 1f
                                    mp.setVolume(vol, vol)
                                    if (currentStatus.trimStartMs > 0L) {
                                        mp.seekTo(currentStatus.trimStartMs.toInt())
                                    }
                                    if (!isPaused) {
                                        mp.start()
                                    }
                                }
                                setOnCompletionListener {
                                    if (!isPaused) {
                                        if (safeIndex < bundle.statuses.lastIndex) {
                                            index = safeIndex + 1
                                            currentProgress = 0f
                                        } else {
                                            onDismiss()
                                        }
                                    }
                                }
                                videoViewRef = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                currentStatus.type == LanProtocol.STATUS_TYPE_VOICE && !currentStatus.imagePath.isNullOrBlank() -> {
                    val isThisPlaying = playingId == currentStatus.statusId && isVoicePlaying
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.Black.copy(alpha = 0.28f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .align(Alignment.Center)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FilledIconButton(
                                onClick = {
                                    voicePlayer.togglePlay(
                                        currentStatus.statusId,
                                        currentStatus.imagePath,
                                        currentStatus.audioDurationMs
                                    )
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF0F172A)
                                ),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (isThisPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isThisPlaying) "إيقاف" else "تشغيل"
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("حالة صوتية", color = Color.White, fontWeight = FontWeight.Bold)
                                Text(
                                    text = formatDurationMillis(currentStatus.audioDurationMs.coerceAtLeast(1000L)),
                                    color = Color.White.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            PeerAvatar(
                                name = bundle.authorName,
                                avatarColor = bundle.authorAvatarColor,
                                isOnline = isThisPlaying,
                                size = 44.dp,
                                showStatusDot = false
                            )
                        }
                    }
                }
                else -> {
                    val fontFamily = when (visualDoc.fontStyleIndex % 3) {
                        1 -> FontFamily.Serif
                        2 -> FontFamily.Monospace
                        else -> MaterialTheme.typography.headlineSmall.fontFamily
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable {
                                if (safeIndex < bundle.statuses.lastIndex) index = safeIndex + 1
                                else onDismiss()
                            }
                            .padding(horizontal = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = currentStatus.textContent,
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = fontFamily),
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Render saved drawings & visual overlays
            StatusCanvasVisualLayer(document = visualDoc)

            // Top progress segments & author header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    bundle.statuses.forEachIndexed { idx, _ ->
                        val itemProgress = when {
                            idx < safeIndex -> 1f
                            idx == safeIndex -> currentProgress
                            else -> 0f
                        }
                        LinearProgressIndicator(
                            progress = { itemProgress },
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.3f),
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PeerAvatar(
                            name = bundle.authorName,
                            avatarColor = bundle.authorAvatarColor,
                            isOnline = true,
                            size = 38.dp,
                            showStatusDot = false
                        )
                        Column {
                            Text(
                                text = if (bundle.isOutgoing) stringResource(R.string.my_status_title) else bundle.authorName,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White
                            )
                            Text(
                                text = formatRelativeTimeArabic(currentStatus.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (currentStatus.isMuted) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = "فيديو صامت",
                                tint = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                        if (bundle.isOutgoing) {
                            IconButton(
                                onClick = { onDeleteStatus(currentStatus.statusId) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.delete_local_action), tint = Color.White)
                            }
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel), tint = Color.White)
                        }
                    }
                }

                currentStatus.musicLabel?.takeIf { it.isNotBlank() }?.let { music ->
                    Surface(shape = RoundedCornerShape(16.dp), color = Color.Black.copy(alpha = 0.45f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(16.dp))
                            Text(music, color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Bottom interactive Question + Caption + Reply Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                currentStatus.questionPrompt?.takeIf { it.isNotBlank() }?.let { prompt ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF17262F),
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "السؤال: $prompt",
                                    color = Color(0xFF6EE7B7),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { showAnswersSheet = true }) {
                                    Text("الإجابات (${answers.size})", color = Color.White)
                                }
                            }
                            if (!bundle.isOutgoing) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = answerInput,
                                        onValueChange = { answerInput = it },
                                        placeholder = { Text("اكتب إجابتك (تصل بدون إنترنت)…", color = Color.White.copy(alpha = 0.65f)) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(22.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color.White,
                                            focusedBorderColor = EmeraldPrimary,
                                            unfocusedBorderColor = Color.White.copy(alpha = 0.35f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("viewer_question_answer_input")
                                    )
                                    FilledIconButton(
                                        onClick = {
                                            onAnswerQuestion(currentStatus.statusId, answerInput)
                                            answerInput = ""
                                            Toast.makeText(
                                                context,
                                                "تم إرسال إجابتك عبر الشبكة المحلية",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        enabled = answerInput.isNotBlank(),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("viewer_submit_answer_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "إرسال الإجابة")
                                    }
                                }
                            }
                        }
                    }
                }

                if ((currentStatus.type == LanProtocol.STATUS_TYPE_IMAGE || currentStatus.type == LanProtocol.STATUS_TYPE_VIDEO) &&
                    currentStatus.textContent.isNotBlank()
                ) {
                    Text(
                        text = currentStatus.textContent,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!bundle.isOutgoing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            placeholder = { Text("رد مباشر على الحالة…", color = Color.White.copy(alpha = 0.7f)) },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        FilledIconButton(
                            onClick = {
                                onReply(currentStatus, replyText)
                                replyText = ""
                                onDismiss()
                            },
                            enabled = replyText.isNotBlank(),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.send_message))
                        }
                    }
                }
            }
        }
    }

    if (showAnswersSheet) {
        StatusQuestionAnswersSheet(
            status = currentStatus,
            onToggleFavorite = { answerId -> onToggleFavoriteAnswer(currentStatus.statusId, answerId) },
            onDismiss = { showAnswersSheet = false }
        )
    }
}
