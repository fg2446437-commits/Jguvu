package com.example.ui.screens

import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.LanAppContainer
import com.example.data.local.PeerEntity
import com.example.ui.theme.EmeraldPrimary
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream

private enum class MediaEditorToolMode {
    VIEW,
    DRAW,
    TEXT
}

@Composable
fun StatusMediaEditorDialog(
    mediaUri: Uri,
    isVideo: Boolean,
    allPeers: List<PeerEntity>,
    initialAudienceMode: StatusAudienceMode,
    initialExcludedIds: Set<String>,
    initialIncludedIds: Set<String>,
    closeFriendsIds: Set<String>,
    maxVideoDurationSeconds: Int,
    initialMusicLabel: String? = null,
    onUpdateCloseFriendsIds: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    onPublish: (
        caption: String,
        audienceMode: StatusAudienceMode,
        audiencePeerIds: List<String>,
        questionPrompt: String?,
        overlaysJson: String,
        trimStartMs: Long,
        trimEndMs: Long,
        isMuted: Boolean,
        musicLabel: String?
    ) -> Unit
) {
    val context = LocalContext.current

    var toolMode by remember { mutableStateOf(MediaEditorToolMode.VIEW) }
    var caption by remember { mutableStateOf("") }
    var showMentionBar by remember { mutableStateOf(false) }

    var visualDoc by remember { mutableStateOf(StatusVisualDocument()) }
    var activeStrokePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var activeColorFraction by remember { mutableFloatStateOf(0.42f) }
    val activeDrawColor = remember(activeColorFraction) {
        StatusJsonCodec.rainbowColorAtFraction(activeColorFraction)
    }
    var strokeThicknessDp by remember { mutableFloatStateOf(9f) }

    var draftTextOverlay by remember { mutableStateOf("") }
    var textHighlightBg by remember { mutableStateOf(false) }
    var textAlignCenter by remember { mutableStateOf(true) }

    var questionPrompt by remember { mutableStateOf<String?>(null) }
    var selectedMusicLabel by remember { mutableStateOf(initialMusicLabel) }

    var audienceMode by remember { mutableStateOf(initialAudienceMode) }
    var excludedIds by remember { mutableStateOf(initialExcludedIds) }
    var includedIds by remember { mutableStateOf(initialIncludedIds) }
    var closeFriendsDraft by remember(closeFriendsIds) { mutableStateOf(closeFriendsIds) }

    var showStickersSheet by remember { mutableStateOf(false) }
    var showMusicSheet by remember { mutableStateOf(false) }
    var showAudienceSheet by remember { mutableStateOf(false) }

    // Video metadata & trim state
    var videoDurationMs by remember { mutableLongStateOf(0L) }
    var mediaSizeBytes by remember { mutableLongStateOf(0L) }
    var trimStartFraction by remember { mutableFloatStateOf(0f) }
    var trimEndFraction by remember { mutableFloatStateOf(1f) }
    var isVideoMuted by remember { mutableStateOf(false) }
    var isVideoPlaying by remember { mutableStateOf(true) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }

    LaunchedEffect(mediaUri, isVideo) {
        mediaSizeBytes = runCatching {
            context.contentResolver.query(mediaUri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)

        if (isVideo) {
            val dur = runCatching {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(context, mediaUri)
                    r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } finally {
                    runCatching { r.release() }
                }
            }.getOrDefault(0L)
            videoDurationMs = dur.coerceAtLeast(1_000L)
            val maxAllowedMs = maxVideoDurationSeconds.coerceIn(10, 180) * 1000L
            if (dur > maxAllowedMs && dur > 0L) {
                trimEndFraction = (maxAllowedMs.toFloat() / dur.toFloat()).coerceIn(0.1f, 1f)
            }
        }
    }

    DisposableEffect(mediaUri) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
        }
    }

    LaunchedEffect(isVideoMuted) {
        runCatching {
            val vol = if (isVideoMuted) 0f else 1f
            mediaPlayerRef?.setVolume(vol, vol)
        }
    }

    LaunchedEffect(isVideo, trimStartFraction, trimEndFraction, isVideoPlaying, videoDurationMs) {
        if (!isVideo || videoDurationMs <= 0L) return@LaunchedEffect
        val startMs = (trimStartFraction * videoDurationMs).toInt()
        val endMs = (trimEndFraction * videoDurationMs).toInt().coerceAtLeast(startMs + 500)
        while (true) {
            val vv = videoViewRef
            if (vv != null && isVideoPlaying) {
                val pos = runCatching { vv.currentPosition }.getOrDefault(0)
                if (pos < startMs || pos >= endMs) {
                    runCatching { vv.seekTo(startMs) }
                }
            }
            delay(250L)
        }
    }

    val overlayPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        LanAppContainer.getInstance(context).authLockManager.finishMediaPick()
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                val dir = File(context.filesDir, "status_overlays").apply { mkdirs() }
                val dest = File(dir, "ov_${System.currentTimeMillis()}.jpg")
                val ok = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(dest).use { out -> input.copyTo(out) }
                    }
                    dest.exists() && dest.length() > 64L
                }.getOrDefault(false)
                if (ok) {
                    visualDoc = visualDoc.copy(
                        overlays = visualDoc.overlays + StatusOverlayItem(
                            id = "ph_${System.currentTimeMillis()}",
                            kind = StatusOverlayKind.PHOTO_BADGE,
                            text = "صورة مضافة",
                            extra = dest.absolutePath
                        )
                    )
                }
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
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .testTag("status_media_editor_dialog")
        ) {
            // 1. Media Canvas Stage
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (toolMode == MediaEditorToolMode.DRAW) {
                            Modifier.pointerInput(activeDrawColor, strokeThicknessDp) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val nx = (start.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        val ny = (start.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        activeStrokePoints = listOf(nx to ny)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val nx = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        val ny = (change.position.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        activeStrokePoints = activeStrokePoints + (nx to ny)
                                    },
                                    onDragEnd = {
                                        if (activeStrokePoints.isNotEmpty()) {
                                            visualDoc = visualDoc.copy(
                                                paths = visualDoc.paths + StatusDrawingPath(
                                                    colorArgb = activeDrawColor,
                                                    strokeWidthDp = strokeThicknessDp,
                                                    points = activeStrokePoints
                                                )
                                            )
                                        }
                                        activeStrokePoints = emptyList()
                                    },
                                    onDragCancel = {
                                        activeStrokePoints = emptyList()
                                    }
                                )
                            }
                        } else {
                            Modifier
                        }
                    )
            ) {
                if (isVideo) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoURI(mediaUri)
                                setOnPreparedListener { mp ->
                                    mediaPlayerRef = mp
                                    mp.isLooping = true
                                    val vol = if (isVideoMuted) 0f else 1f
                                    mp.setVolume(vol, vol)
                                    mp.start()
                                }
                                videoViewRef = this
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(enabled = toolMode == MediaEditorToolMode.VIEW) {
                                val vv = videoViewRef
                                if (vv != null) {
                                    if (isVideoPlaying) {
                                        runCatching { vv.pause() }
                                        isVideoPlaying = false
                                    } else {
                                        runCatching { vv.start() }
                                        isVideoPlaying = true
                                    }
                                }
                            }
                    )
                    if (!isVideoPlaying && toolMode == MediaEditorToolMode.VIEW) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .clickable {
                                    runCatching { videoViewRef?.start() }
                                    isVideoPlaying = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "تشغيل", tint = Color.White, modifier = Modifier.size(36.dp))
                        }
                    }
                } else {
                    AsyncImage(
                        model = mediaUri,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Visual overlays & freehand drawing canvas
                val liveStroke = remember(activeStrokePoints, activeDrawColor, strokeThicknessDp) {
                    if (activeStrokePoints.isNotEmpty()) {
                        StatusDrawingPath(activeDrawColor, strokeThicknessDp, activeStrokePoints)
                    } else {
                        null
                    }
                }
                StatusCanvasVisualLayer(
                    document = visualDoc,
                    liveStroke = liveStroke,
                    isDraggable = toolMode == MediaEditorToolMode.VIEW,
                    onMoveOverlay = { id, nx, ny ->
                        visualDoc = visualDoc.copy(
                            overlays = visualDoc.overlays.map {
                                if (it.id == id) it.copy(xFraction = nx, yFraction = ny) else it
                            }
                        )
                    },
                    onTapOverlay = null
                )
            }

            // 2. Top Toolbar
            when (toolMode) {
                MediaEditorToolMode.VIEW -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EditorTopCircleButton(
                                    onClick = { toolMode = MediaEditorToolMode.DRAW },
                                    testTag = "editor_draw_button"
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "رسم", tint = Color.White)
                                }
                                EditorTopCircleButton(
                                    onClick = {
                                        draftTextOverlay = ""
                                        toolMode = MediaEditorToolMode.TEXT
                                    },
                                    testTag = "editor_text_button"
                                ) {
                                    Text("Aa", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                }
                                EditorTopCircleButton(
                                    onClick = { showStickersSheet = true },
                                    testTag = "editor_stickers_button"
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = "ملصقات وإضافات", tint = Color.White)
                                }
                                EditorTopCircleButton(
                                    onClick = { showMusicSheet = true },
                                    testTag = "editor_music_button"
                                ) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = "موسيقى", tint = Color.White)
                                }
                            }
                            EditorTopCircleButton(
                                onClick = onDismiss,
                                testTag = "editor_close_button"
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
                            }
                        }

                        if (isVideo && videoDurationMs > 0L) {
                            val clippedMs = ((trimEndFraction - trimStartFraction).coerceAtLeast(0.05f) * videoDurationMs).toLong()
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.Black.copy(alpha = 0.62f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    RangeSlider(
                                        value = trimStartFraction..trimEndFraction,
                                        onValueChange = { range ->
                                            val start = range.start.coerceIn(0f, 0.95f)
                                            val end = range.endInclusive.coerceIn((start + 0.05f).coerceAtMost(1f), 1f)
                                            trimStartFraction = start
                                            trimEndFraction = end
                                        },
                                        colors = SliderDefaults.colors(
                                            thumbColor = Color.White,
                                            activeTrackColor = Color(0xFF25D366),
                                            inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${StatusJsonCodec.formatCompactDuration(clippedMs)} • ${StatusJsonCodec.formatMegabytesArabic(mediaSizeBytes)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    val vv = videoViewRef
                                                    if (vv != null) {
                                                        if (isVideoPlaying) {
                                                            runCatching { vv.pause() }
                                                            isVideoPlaying = false
                                                        } else {
                                                            runCatching { vv.start() }
                                                            isVideoPlaying = true
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isVideoPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                    contentDescription = "تشغيل/إيقاف",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { isVideoMuted = !isVideoMuted },
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .testTag("video_mute_toggle")
                                            ) {
                                                Icon(
                                                    imageVector = if (isVideoMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                                    contentDescription = if (isVideoMuted) "إلغاء كتم الصوت" else "كتم الصوت",
                                                    tint = if (isVideoMuted) Color(0xFFFCA5A5) else Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!selectedMusicLabel.isNullOrBlank() || !questionPrompt.isNullOrBlank()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                selectedMusicLabel?.let { lbl ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = Color(0xCC0F172A),
                                        border = BorderStroke(1.dp, EmeraldPrimary),
                                        modifier = Modifier.clickable { showMusicSheet = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(16.dp))
                                            Text(lbl, color = Color.White, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                questionPrompt?.let { q ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = Color.White,
                                        modifier = Modifier.clickable { showStickersSheet = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(Icons.Rounded.Help, contentDescription = null, tint = Color(0xFF00A884), modifier = Modifier.size(16.dp))
                                            Text("سؤال: $q", color = Color(0xFF0F172A), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                MediaEditorToolMode.DRAW -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF25D366),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "القلم نشط", tint = Color(0xFF042F1E))
                                }
                            }
                            EditorTopCircleButton(
                                onClick = {
                                    if (visualDoc.paths.isNotEmpty()) {
                                        visualDoc = visualDoc.copy(paths = visualDoc.paths.dropLast(1))
                                    }
                                },
                                testTag = "draw_undo_button"
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "تراجع", tint = Color.White)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { toolMode = MediaEditorToolMode.VIEW }
                                .testTag("draw_done_button")
                        ) {
                            Text(
                                text = "تم",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                            )
                        }
                    }

                    // Side rainbow color slider
                    RainbowColorSlider(
                        colorFraction = activeColorFraction,
                        onFractionChange = { activeColorFraction = it },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 18.dp, top = 76.dp)
                    )

                    // Bottom 3 wavy stroke thickness selectors
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 22.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(4f, 9f, 16f).forEach { w ->
                            val selected = strokeThicknessDp == w
                            Surface(
                                shape = CircleShape,
                                color = if (selected) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.45f),
                                border = BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .clickable { strokeThicknessDp = w }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Gesture,
                                        contentDescription = "سمك الخط",
                                        tint = Color(activeDrawColor),
                                        modifier = Modifier.size((18 + w * 0.7f).dp)
                                    )
                                }
                            }
                        }
                    }
                }

                MediaEditorToolMode.TEXT -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EditorTopCircleButton(
                                onClick = { textHighlightBg = !textHighlightBg }
                            ) {
                                Text(
                                    text = "A",
                                    color = if (textHighlightBg) Color(0xFF0F172A) else Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = if (textHighlightBg) {
                                        Modifier
                                            .background(Color.White, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    } else {
                                        Modifier
                                    }
                                )
                            }
                            EditorTopCircleButton(
                                onClick = { textAlignCenter = !textAlignCenter }
                            ) {
                                Icon(
                                    imageVector = if (textAlignCenter) Icons.Rounded.FormatAlignCenter else Icons.AutoMirrored.Rounded.FormatAlignLeft,
                                    contentDescription = "محاذاة النص",
                                    tint = Color.White
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    val clean = draftTextOverlay.trim()
                                    if (clean.isNotEmpty()) {
                                        visualDoc = visualDoc.copy(
                                            overlays = visualDoc.overlays + StatusOverlayItem(
                                                id = "txt_${System.currentTimeMillis()}",
                                                kind = StatusOverlayKind.TEXT,
                                                text = clean,
                                                colorArgb = activeDrawColor,
                                                hasHighlightBg = textHighlightBg,
                                                alignCenter = textAlignCenter
                                            )
                                        )
                                    }
                                    toolMode = MediaEditorToolMode.VIEW
                                }
                                .testTag("text_overlay_done_button")
                        ) {
                            Text(
                                text = "تم",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                            )
                        }
                    }

                    RainbowColorSlider(
                        colorFraction = activeColorFraction,
                        onFractionChange = { activeColorFraction = it },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 18.dp, top = 76.dp)
                    )

                    OutlinedTextField(
                        value = draftTextOverlay,
                        onValueChange = { if (it.length <= 160) draftTextOverlay = it },
                        placeholder = {
                            Text(
                                text = "اكتب نصاً على الحالة…",
                                color = Color.White.copy(alpha = 0.65f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            color = Color(activeDrawColor),
                            fontWeight = FontWeight.Bold,
                            textAlign = if (textAlignCenter) TextAlign.Center else TextAlign.Start
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            cursorColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 42.dp)
                            .align(Alignment.Center)
                            .testTag("editor_text_overlay_input")
                    )
                }
            }

            // 3. Bottom Caption + Mentions + Audience + Send Bar
            if (toolMode == MediaEditorToolMode.VIEW) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showMentionBar && allPeers.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            allPeers.forEach { peer ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF1E2D36),
                                    modifier = Modifier.clickable {
                                        caption = if (caption.isBlank()) "@${peer.deviceName} " else "$caption @${peer.deviceName} "
                                        showMentionBar = false
                                    }
                                ) {
                                    Text(
                                        text = "@${peer.deviceName}",
                                        color = Color(0xFF6EE7B7),
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = caption,
                            onValueChange = { caption = it },
                            placeholder = { Text("إضافة شرح توضيحي…", color = Color.White.copy(alpha = 0.72f)) },
                            leadingIcon = {
                                IconButton(onClick = { showMentionBar = !showMentionBar }) {
                                    Icon(Icons.Rounded.AlternateEmail, contentDescription = "إشارة لجهة اتصال", tint = Color.White)
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(26.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color(0xCC18252D),
                                unfocusedContainerColor = Color(0xCC18252D),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = EmeraldPrimary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("media_editor_caption_input")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val audiencePeerIds = resolveAudienceIdsForSelection(
                            mode = audienceMode,
                            excludedIds = excludedIds,
                            includedIds = includedIds,
                            closeFriendsIds = closeFriendsDraft,
                            allPeers = allPeers
                        )
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = Color(0xFF1A2830),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { showAudienceSheet = true }
                                .testTag("editor_audience_chip")
                        ) {
                            Text(
                                text = "الحالة (${StatusJsonCodec.formatAudienceSummary(audienceMode.key, audiencePeerIds.size)})",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }

                        FilledIconButton(
                            onClick = {
                                val targetIds = resolveAudienceIdsForSelection(
                                    mode = audienceMode,
                                    excludedIds = excludedIds,
                                    includedIds = includedIds,
                                    closeFriendsIds = closeFriendsDraft,
                                    allPeers = allPeers
                                )
                                val trimStartMs = if (isVideo) (trimStartFraction * videoDurationMs).toLong() else 0L
                                val trimEndMs = if (isVideo) (trimEndFraction * videoDurationMs).toLong() else 0L
                                onPublish(
                                    caption,
                                    audienceMode,
                                    targetIds,
                                    questionPrompt,
                                    StatusJsonCodec.encodeVisualDocument(visualDoc),
                                    trimStartMs,
                                    trimEndMs,
                                    isVideoMuted,
                                    selectedMusicLabel
                                )
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color(0xFF25D366),
                                contentColor = Color(0xFF042F1E)
                            ),
                            modifier = Modifier
                                .size(54.dp)
                                .testTag("publish_edited_media_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "نشر الحالة")
                        }
                    }
                }
            }
        }
    }

    if (showStickersSheet) {
        StatusStickersAndAddonsSheet(
            onAddOverlay = { item ->
                visualDoc = visualDoc.copy(overlays = visualDoc.overlays + item)
            },
            onSetQuestionPrompt = { q -> questionPrompt = q },
            onOpenMusicPicker = { showMusicSheet = true },
            onPickOverlayPhoto = {
                LanAppContainer.getInstance(context).authLockManager.startMediaPick()
                val intent = android.content.Intent(android.content.Intent.ACTION_PICK, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                val chooser = android.content.Intent.createChooser(intent, "اختر صورة")
                overlayPhotoLauncher.launch(chooser)
            },
            onDismiss = { showStickersSheet = false }
        )
    }

    if (showMusicSheet) {
        OfflineMusicPickerSheet(
            currentMusicLabel = selectedMusicLabel,
            onSelectMusic = { track -> selectedMusicLabel = track?.titleAr },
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
            onApplyAudience = { newMode, newExcl, newIncl, newClose ->
                audienceMode = newMode
                excludedIds = newExcl
                includedIds = newIncl
                closeFriendsDraft = newClose
                onUpdateCloseFriendsIds(newClose)
            },
            onDismiss = { showAudienceSheet = false }
        )
    }
}

@Composable
private fun EditorTopCircleButton(
    onClick: () -> Unit,
    testTag: String? = null,
    content: @Composable () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.52f),
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun RainbowColorSlider(
    colorFraction: Float,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val rainbowColors = remember {
        listOf(
            Color.White,
            Color(0xFFFF1744),
            Color(0xFFFF9100),
            Color(0xFFFFEA00),
            Color(0xFF00E676),
            Color(0xFF00B0FF),
            Color(0xFF651FFF),
            Color(0xFFD500F9)
        )
    }
    Box(
        modifier = modifier
            .width(18.dp)
            .height(210.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { pos ->
                        onFractionChange((pos.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f))
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        onFractionChange((change.position.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f))
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(
                brush = Brush.verticalGradient(rainbowColors),
                cornerRadius = CornerRadius(24f, 24f)
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (colorFraction * 192).dp)
                .size(16.dp)
                .clip(CircleShape)
                .background(Color(StatusJsonCodec.rainbowColorAtFraction(colorFraction)))
                .border(2.dp, Color.White, CircleShape)
        )
    }
}
