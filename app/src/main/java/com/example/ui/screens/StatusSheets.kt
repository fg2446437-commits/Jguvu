package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.LanAppContainer
import com.example.data.audio.VoiceNotePlayer
import com.example.data.local.LocalStatusEntity
import com.example.data.local.PeerEntity
import com.example.data.network.LanProtocol
import com.example.ui.PeerStatusBundle
import com.example.ui.components.PeerAvatar
import com.example.ui.components.formatRelativeTimeArabic
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.StatusOnlineGreen
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMusicPickerSheet(
    currentMusicLabel: String?,
    onSelectMusic: (OfflineMusicTrack?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val player = remember { VoiceNotePlayer() }
    val playingId by player.playingMessageId.collectAsStateWithLifecycle()
    val isPlaying by player.isPlaying.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("الاقتراحات") }
    var favoriteIds by remember { mutableStateOf(setOf("trk_calm_chime")) }
    var importedTracks by remember { mutableStateOf<List<OfflineMusicTrack>>(emptyList()) }

    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        LanAppContainer.getInstance(context).authLockManager.finishMediaPick()
        if (uri != null) {
            val musicDir = File(context.filesDir, "status_music").apply { mkdirs() }
            val title = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                ?.substringBeforeLast('.')
                ?.ifBlank { "مقطع صوتي من الجهاز" } ?: "مقطع صوتي من الجهاز"
            val dest = File(musicDir, "imported_${System.currentTimeMillis()}.mp3")
            val copied = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
                dest.exists() && dest.length() > 64L
            }.getOrDefault(false)
            if (copied) {
                val track = OfflineMusicTrack(
                    id = "imp_${System.currentTimeMillis()}",
                    titleAr = title,
                    artistAr = "من ذاكرة الجهاز (بدون إنترنت)",
                    category = "الاقتراحات",
                    presetKey = "calm_chime",
                    pitchHz = 523,
                    tempoBpm = 100,
                    durationText = "محلي",
                    localFilePath = dest.absolutePath
                )
                importedTracks = listOf(track) + importedTracks
                onSelectMusic(track)
                onDismiss()
            } else {
                Toast.makeText(context, "تعذّر قراءة الملف الصوتي", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val allTracks = remember(importedTracks) { importedTracks + OfflineMusicCatalog.BUILTIN_TRACKS }
    val filteredTracks = remember(allTracks, searchQuery, selectedCategory, favoriteIds) {
        allTracks.filter { track ->
            val matchCat = when (selectedCategory) {
                "المميزة بنجمة" -> track.id in favoriteIds
                "الاقتراحات" -> true
                else -> track.category == selectedCategory || track.localFilePath != null
            }
            val matchSearch = searchQuery.isBlank() ||
                track.titleAr.contains(searchQuery, ignoreCase = true) ||
                track.artistAr.contains(searchQuery, ignoreCase = true)
            matchCat && matchSearch
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF101B21),
        contentColor = Color.White,
        modifier = Modifier.testTag("offline_music_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("بحث عن صوت أو مقطع محلي…", color = Color(0xFF94A3B8)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Color(0xFF94A3B8)) },
                singleLine = true,
                shape = RoundedCornerShape(26.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF1A2830),
                    unfocusedContainerColor = Color(0xFF1A2830),
                    focusedBorderColor = EmeraldPrimary,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("music_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OfflineMusicCatalog.CATEGORIES.forEach { cat ->
                    val selected = selectedCategory == cat
                    FilterChip(
                        selected = selected,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF134E4A),
                            selectedLabelColor = Color(0xFF6EE7B7),
                            containerColor = Color(0xFF1A2830),
                            labelColor = Color(0xFFCBD5E1)
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = Color(0xFF2B3E48),
                            selectedBorderColor = EmeraldPrimary
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        LanAppContainer.getInstance(context).authLockManager.startMediaPick()
                        audioPickerLauncher.launch("audio/*")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3A47)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("import_device_audio_button")
                ) {
                    Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("اختيار صوت من الجهاز")
                }
                if (!currentMusicLabel.isNullOrBlank()) {
                    TextButton(
                        onClick = {
                            onSelectMusic(null)
                            onDismiss()
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("إزالة الصوت", color = Color(0xFFFCA5A5))
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredTracks, key = { it.id }) { track ->
                    val isTrackPlaying = playingId == track.id && isPlaying
                    val isFav = track.id in favoriteIds
                    val isSelected = currentMusicLabel == track.titleAr
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) Color(0xFF123632) else Color(0xFF16242C),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) EmeraldPrimary else Color(0xFF243742)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onSelectMusic(track)
                                onDismiss()
                            }
                            .testTag("music_track_${track.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val file = OfflineMusicCatalog.resolveOrSynthesizeAudioFile(context.cacheDir, track)
                                    player.togglePlay(track.id, file.absolutePath, 10_000L)
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(EmeraldPrimary.copy(alpha = 0.22f))
                            ) {
                                Icon(
                                    imageVector = if (isTrackPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isTrackPlaying) "إيقاف المعاينة" else "تشغيل المعاينة",
                                    tint = StatusOnlineGreen
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.titleAr,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${track.artistAr} • ${track.durationText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = {
                                    favoriteIds = if (isFav) favoriteIds - track.id else favoriteIds + track.id
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = "تمييز بنجمة",
                                    tint = if (isFav) Color(0xFFFBBF24) else Color(0xFF94A3B8)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusStickersAndAddonsSheet(
    onAddOverlay: (StatusOverlayItem) -> Unit,
    onSetQuestionPrompt: (String) -> Unit,
    onOpenMusicPicker: () -> Unit,
    onPickOverlayPhoto: () -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf(0) } // 0 stickers/addons, 1 emojis
    var search by remember { mutableStateOf("") }
    var showLocationDialog by remember { mutableStateOf(false) }
    var showQuestionDialog by remember { mutableStateOf(false) }
    var showReactionDialog by remember { mutableStateOf(false) }
    var locationInput by remember { mutableStateOf("") }
    var questionInput by remember { mutableStateOf("") }

    val recentEmojis = remember { listOf("🥰", "😊", "❤️", "💚", "🤲", "✨", "🌙", "🌹", "👍", "🔥") }
    val allEmojis = remember {
        listOf(
            "😀", "😄", "😁", "😂", "🥹", "😍", "🥰", "🤩", "😘", "🤗",
            "🤍", "💚", "❤️", "💛", "💙", "✨", "🌟", "🌙", "☀️", "🌹",
            "🌸", "🎉", "👏", "🙏", "🤲", "💯", "📌", "🎵", "📸", "⚽"
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF101B21),
        contentColor = Color.White,
        modifier = Modifier.testTag("status_stickers_addons_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF1B2B34),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(modifier = Modifier.padding(4.dp)) {
                        listOf(
                            0 to Pair(Icons.Rounded.AddPhotoAlternate, "الملصقات والإضافات"),
                            1 to Pair(Icons.Rounded.EmojiEmotions, "الإيموجي")
                        ).forEach { (idx, pair) ->
                            val selected = activeTab == idx
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (selected) Color(0xFF2B3E4A) else Color.Transparent,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { activeTab = idx }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(pair.first, contentDescription = pair.second, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(pair.second, style = MaterialTheme.typography.labelMedium, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }

            if (activeTab == 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnalogMiniClock(
                        modifier = Modifier
                            .size(46.dp)
                            .clickable {
                                onAddOverlay(
                                    StatusOverlayItem(
                                        id = "clk_${System.currentTimeMillis()}",
                                        kind = StatusOverlayKind.CLOCK,
                                        text = StatusJsonCodec.formatArabicClockTime()
                                    )
                                )
                                onDismiss()
                            }
                    )
                    AddonWhitePill(
                        label = StatusJsonCodec.formatArabicClockTime(),
                        icon = null,
                        onClick = {
                            onAddOverlay(
                                StatusOverlayItem(
                                    id = "clk_${System.currentTimeMillis()}",
                                    kind = StatusOverlayKind.CLOCK,
                                    text = StatusJsonCodec.formatArabicClockTime()
                                )
                            )
                            onDismiss()
                        }
                    )
                    AddonWhitePill(
                        label = "إضافة صورة",
                        icon = Icons.Rounded.CameraAlt,
                        onClick = {
                            onDismiss()
                            onPickOverlayPhoto()
                        },
                        testTag = "addon_add_photo"
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    AddonWhitePill(
                        label = "موسيقى",
                        icon = Icons.Rounded.MusicNote,
                        onClick = {
                            onDismiss()
                            onOpenMusicPicker()
                        },
                        testTag = "addon_music"
                    )
                    AddonWhitePill(
                        label = "صورة",
                        icon = Icons.Rounded.Photo,
                        onClick = {
                            onDismiss()
                            onPickOverlayPhoto()
                        },
                        testTag = "addon_photo"
                    )
                    AddonWhitePill(
                        label = "الموقع",
                        icon = Icons.Rounded.LocationOn,
                        onClick = { showLocationDialog = true },
                        testTag = "addon_location"
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    AddonWhitePill(
                        label = "التفاعل",
                        icon = Icons.Rounded.EmojiEmotions,
                        onClick = { showReactionDialog = true },
                        testTag = "addon_reaction"
                    )
                    AddonWhitePill(
                        label = "السؤال",
                        icon = Icons.Rounded.Help,
                        onClick = { showQuestionDialog = true },
                        testTag = "addon_question"
                    )
                }

                Text(
                    text = "المستخدمة مؤخراً",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFF94A3B8)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    recentEmojis.forEach { emoji ->
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF17252D))
                                .clickable {
                                    onAddOverlay(
                                        StatusOverlayItem(
                                            id = "stk_${System.currentTimeMillis()}",
                                            kind = StatusOverlayKind.STICKER,
                                            text = emoji
                                        )
                                    )
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(emoji, fontSize = 28.sp)
                        }
                    }
                }

                Text(
                    text = "الأشكال",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFF94A3B8)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf(
                        "BUBBLE" to "💬",
                        "CLOUD" to "💭",
                        "SQUARE" to "🟩",
                        "CIRCLE" to "🟢",
                        "ARROW" to "↗️"
                    ).forEach { (shapeKey, symbol) ->
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF17252D))
                                .border(1.dp, EmeraldPrimary.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .clickable {
                                    onAddOverlay(
                                        StatusOverlayItem(
                                            id = "shp_${System.currentTimeMillis()}",
                                            kind = StatusOverlayKind.SHAPE,
                                            text = symbol,
                                            extra = shapeKey
                                        )
                                    )
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(symbol, fontSize = 24.sp)
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("تصفية سريعة…", color = Color(0xFF94A3B8)) },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    allEmojis.chunked(6).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            row.forEach { emoji ->
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            onAddOverlay(
                                                StatusOverlayItem(
                                                    id = "emj_${System.currentTimeMillis()}",
                                                    kind = StatusOverlayKind.STICKER,
                                                    text = emoji
                                                )
                                            )
                                            onDismiss()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(emoji, fontSize = 28.sp)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    if (showLocationDialog) {
        AlertDialog(
            onDismissRequest = { showLocationDialog = false },
            title = { Text("إضافة الموقع") },
            text = {
                OutlinedTextField(
                    value = locationInput,
                    onValueChange = { locationInput = it },
                    placeholder = { Text("مثال: صنعاء، المقر الرئيسي…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val loc = locationInput.trim()
                        if (loc.isNotEmpty()) {
                            onAddOverlay(
                                StatusOverlayItem(
                                    id = "loc_${System.currentTimeMillis()}",
                                    kind = StatusOverlayKind.LOCATION,
                                    text = loc
                                )
                            )
                            showLocationDialog = false
                            onDismiss()
                        }
                    }
                ) { Text("إضافة") }
            },
            dismissButton = {
                TextButton(onClick = { showLocationDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showQuestionDialog) {
        AlertDialog(
            onDismissRequest = { showQuestionDialog = false },
            title = { Text("إضافة سؤال تفاعلي") },
            text = {
                OutlinedTextField(
                    value = questionInput,
                    onValueChange = { if (it.length <= 140) questionInput = it },
                    placeholder = { Text("اكتب سؤالك ليجيب عليه المشاهدون بدون إنترنت…") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("question_prompt_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val q = questionInput.trim()
                        if (q.isNotEmpty()) {
                            onSetQuestionPrompt(q)
                            onAddOverlay(
                                StatusOverlayItem(
                                    id = "q_${System.currentTimeMillis()}",
                                    kind = StatusOverlayKind.QUESTION,
                                    text = q,
                                    yFraction = 0.72f
                                )
                            )
                            showQuestionDialog = false
                            onDismiss()
                        }
                    },
                    modifier = Modifier.testTag("confirm_question_prompt_button")
                ) { Text("اعتماد السؤال") }
            },
            dismissButton = {
                TextButton(onClick = { showQuestionDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showReactionDialog) {
        AlertDialog(
            onDismissRequest = { showReactionDialog = false },
            title = { Text("اختر تفاعلاً سريعاً") },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf("😍", "❤️", "😂", "👏", "🤲").forEach { em ->
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onAddOverlay(
                                        StatusOverlayItem(
                                            id = "rct_${System.currentTimeMillis()}",
                                            kind = StatusOverlayKind.STICKER,
                                            text = em
                                        )
                                    )
                                    showReactionDialog = false
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) { Text(em, fontSize = 28.sp) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReactionDialog = false }) { Text("إغلاق") }
            }
        )
    }
}

@Composable
private fun AddonWhitePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
    testTag: String? = null
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = Color(0xFF00A884), modifier = Modifier.size(18.dp))
            }
            Text(
                text = label,
                color = Color(0xFF0F172A),
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusAudienceSheet(
    selectedMode: StatusAudienceMode,
    excludedPeerIds: Set<String>,
    includedPeerIds: Set<String>,
    closeFriendsIds: Set<String>,
    allPeers: List<PeerEntity>,
    onApplyAudience: (StatusAudienceMode, Set<String>, Set<String>, Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var draftMode by remember(selectedMode) { mutableStateOf(selectedMode) }
    var draftExcluded by remember(excludedPeerIds) { mutableStateOf(excludedPeerIds) }
    var draftIncluded by remember(includedPeerIds) { mutableStateOf(includedPeerIds) }
    var draftCloseFriends by remember(closeFriendsIds) { mutableStateOf(closeFriendsIds) }
    var editingPeerPickerFor by remember { mutableStateOf<StatusAudienceMode?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF101B21),
        contentColor = Color.White,
        modifier = Modifier.testTag("status_audience_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "اختيار جمهور",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.fillMaxWidth()
            )

            AudienceOptionRow(
                title = "جهات اتصالي",
                subtitle = null,
                selected = draftMode == StatusAudienceMode.ALL_CONTACTS,
                icon = Icons.Rounded.PersonOutline,
                iconTint = Color.White,
                onSelect = { draftMode = StatusAudienceMode.ALL_CONTACTS },
                onEdit = null
            )

            AudienceOptionRow(
                title = "جهات اتصالي باستثناء...",
                subtitle = if (draftExcluded.isEmpty()) "لم يتم استثناء أي جهة اتصال" else "تم استثناء ${draftExcluded.size}",
                selected = draftMode == StatusAudienceMode.CONTACTS_EXCEPT,
                icon = Icons.Rounded.PersonOff,
                iconTint = Color.White,
                onSelect = { draftMode = StatusAudienceMode.CONTACTS_EXCEPT },
                onEdit = { editingPeerPickerFor = StatusAudienceMode.CONTACTS_EXCEPT }
            )

            AudienceOptionRow(
                title = "المشاركة فقط مع...",
                subtitle = if (draftIncluded.isEmpty()) "لم يتم تضمين أي جهة اتصال" else "مشاركة مع ${draftIncluded.size}",
                selected = draftMode == StatusAudienceMode.ONLY_SHARE_WITH,
                icon = Icons.Rounded.Group,
                iconTint = Color.White,
                onSelect = { draftMode = StatusAudienceMode.ONLY_SHARE_WITH },
                onEdit = { editingPeerPickerFor = StatusAudienceMode.ONLY_SHARE_WITH }
            )

            AudienceOptionRow(
                title = "الأصدقاء المقربون",
                subtitle = "${draftCloseFriends.size} شخصاً",
                selected = draftMode == StatusAudienceMode.CLOSE_FRIENDS,
                icon = Icons.Rounded.Favorite,
                iconTint = Color(0xFFA855F7),
                onSelect = { draftMode = StatusAudienceMode.CLOSE_FRIENDS },
                onEdit = { editingPeerPickerFor = StatusAudienceMode.CLOSE_FRIENDS }
            )

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = {
                    onApplyAudience(draftMode, draftExcluded, draftIncluded, draftCloseFriends)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366), contentColor = Color(0xFF042F1E)),
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("audience_share_confirm_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("مشاركة", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    editingPeerPickerFor?.let { targetMode ->
        val currentSet = when (targetMode) {
            StatusAudienceMode.CONTACTS_EXCEPT -> draftExcluded
            StatusAudienceMode.ONLY_SHARE_WITH -> draftIncluded
            StatusAudienceMode.CLOSE_FRIENDS -> draftCloseFriends
            else -> emptySet()
        }
        var workingSet by remember(targetMode) { mutableStateOf(currentSet) }

        AlertDialog(
            onDismissRequest = { editingPeerPickerFor = null },
            title = { Text(targetMode.labelAr) },
            text = {
                if (allPeers.isEmpty()) {
                    Text("لا توجد جهات اتصال مكتشفة على الشبكة حالياً.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        items(allPeers, key = { it.deviceId }) { peer ->
                            val checked = peer.deviceId in workingSet
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        workingSet = if (checked) workingSet - peer.deviceId else workingSet + peer.deviceId
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        workingSet = if (it) workingSet + peer.deviceId else workingSet - peer.deviceId
                                    }
                                )
                                PeerAvatar(
                                    name = peer.deviceName,
                                    avatarColor = peer.avatarColor,
                                    isOnline = peer.isOnline,
                                    size = 36.dp,
                                    showStatusDot = false
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(peer.deviceName, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (targetMode) {
                            StatusAudienceMode.CONTACTS_EXCEPT -> draftExcluded = workingSet
                            StatusAudienceMode.ONLY_SHARE_WITH -> draftIncluded = workingSet
                            StatusAudienceMode.CLOSE_FRIENDS -> draftCloseFriends = workingSet
                            else -> Unit
                        }
                        draftMode = targetMode
                        editingPeerPickerFor = null
                    }
                ) { Text("تم") }
            },
            dismissButton = {
                TextButton(onClick = { editingPeerPickerFor = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun AudienceOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    onSelect: () -> Unit,
    onEdit: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color(0xFF1A2A33)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
            if (subtitle != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    if (onEdit != null) {
                        Text(
                            text = "• تعديل",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusOnlineGreen,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onEdit)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
        RadioButton(
            selected = selected,
            onClick = onSelect,
            colors = RadioButtonDefaults.colors(
                selectedColor = StatusOnlineGreen,
                unselectedColor = Color(0xFF64748B)
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyStatusManagementDialog(
    myBundle: PeerStatusBundle,
    statusDurationHours: Int,
    allowStatusPost: Boolean = true,
    onPreviewStatus: (Int) -> Unit,
    onRepublishStatus: (LocalStatusEntity) -> Unit,
    onDeleteStatus: (String) -> Unit,
    onToggleFavoriteAnswer: (String, String) -> Unit,
    onAddTextStatus: () -> Unit,
    onAddGalleryStatus: () -> Unit,
    onDismiss: () -> Unit
) {
    var answersTargetStatus by remember { mutableStateOf<LocalStatusEntity?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("my_status_management_dialog"),
            containerColor = Color(0xFF0B141A),
            topBar = {
                TopAppBar(
                    modifier = Modifier.statusBarsPadding(),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF0B141A),
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White
                    ),
                    navigationIcon = {
                        IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع")
                        }
                    },
                    title = {
                        Text("حالتي", fontWeight = FontWeight.Bold)
                    }
                )
            },
            floatingActionButton = {
                if (allowStatusPost) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                onDismiss()
                                onAddTextStatus()
                            },
                            containerColor = Color(0xFF1F2C34),
                            contentColor = Color.White
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "حالة نصية")
                        }
                        FloatingActionButton(
                            onClick = {
                                onDismiss()
                                onAddGalleryStatus()
                            },
                            containerColor = Color(0xFF25D366),
                            contentColor = Color(0xFF042F1E)
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "إضافة من المعرض")
                        }
                    }
                }
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(myBundle.statuses, key = { it.statusId }) { status ->
                    var menuExpanded by remember { mutableStateOf(false) }
                    val answers = remember(status.questionAnswersJson) {
                        StatusJsonCodec.parseQuestionAnswers(status.questionAnswersJson)
                    }
                    val peerIdsCount = remember(status.audiencePeerIdsJson) {
                        StatusJsonCodec.parseAudiencePeerIds(status.audiencePeerIdsJson).size
                    }
                    val idx = myBundle.statuses.indexOf(status).coerceAtLeast(0)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onPreviewStatus(idx) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(
                                    if (status.type == LanProtocol.STATUS_TYPE_TEXT || status.type == LanProtocol.STATUS_TYPE_VOICE) {
                                        Color(status.backgroundColor)
                                    } else {
                                        Color(0xFF1E293B)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if ((status.type == LanProtocol.STATUS_TYPE_IMAGE || status.type == LanProtocol.STATUS_TYPE_VIDEO) &&
                                !status.imagePath.isNullOrBlank()
                            ) {
                                AsyncImage(
                                    model = File(status.imagePath),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else if (status.type == LanProtocol.STATUS_TYPE_VOICE) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color.White)
                            } else {
                                Text(
                                    text = status.textContent.take(12),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(4.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${status.viewsCount} مشاهدة",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = null,
                                    tint = StatusOnlineGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                if (!status.questionPrompt.isNullOrBlank()) {
                                    Text(
                                        text = "• ${answers.size} إجابة",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF6EE7B7)
                                    )
                                }
                            }
                            Text(
                                text = "${formatRelativeTimeArabic(status.createdAt)} • ${StatusJsonCodec.formatAudienceSummary(status.audienceMode, peerIdsCount)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "خيارات الحالة", tint = Color(0xFF94A3B8))
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("معاينة الحالة") },
                                    leadingIcon = { Icon(Icons.Rounded.Visibility, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onPreviewStatus(idx)
                                    }
                                )
                                if (!status.questionPrompt.isNullOrBlank() || answers.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("إجابات السؤال (${answers.size})") },
                                        leadingIcon = { Icon(Icons.Rounded.Help, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            answersTargetStatus = status
                                        }
                                    )
                                }
                                if (allowStatusPost) {
                                    DropdownMenuItem(
                                        text = { Text("مشاركة الحالة مجدداً") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onRepublishStatus(status)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("حذف", color = Color(0xFFEF4444)) },
                                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color(0xFFEF4444)) },
                                    onClick = {
                                        menuExpanded = false
                                        onDeleteStatus(status.statusId)
                                    }
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = Color(0xFF1B2B34))
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "تختفي الحالات المنشورة تلقائياً بعد مرور $statusDurationHours ساعة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    answersTargetStatus?.let { target ->
        val fresh = myBundle.statuses.firstOrNull { it.statusId == target.statusId } ?: target
        StatusQuestionAnswersSheet(
            status = fresh,
            onToggleFavorite = { answerId -> onToggleFavoriteAnswer(fresh.statusId, answerId) },
            onDismiss = { answersTargetStatus = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusQuestionAnswersSheet(
    status: LocalStatusEntity,
    onToggleFavorite: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val answers = remember(status.questionAnswersJson) {
        StatusJsonCodec.parseQuestionAnswers(status.questionAnswersJson)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101B21),
        contentColor = Color.White,
        modifier = Modifier.testTag("question_answers_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "السؤال: ${status.questionPrompt ?: ""}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF6EE7B7)
            )
            if (answers.isEmpty()) {
                Text(
                    text = "لا توجد إجابات واردة حتى الآن. ستصل الإجابات تلقائياً عبر الشبكة المحلية عند تفاعل المشاهدين.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF94A3B8),
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(answers, key = { it.answerId }) { ans ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF17252D),
                            border = BorderStroke(
                                1.dp,
                                if (ans.isFavorite) Color(0xFFFBBF24) else Color(0xFF263A45)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ans.respondentName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF6EE7B7)
                                    )
                                    Text(
                                        text = ans.answerText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White
                                    )
                                    Text(
                                        text = formatRelativeTimeArabic(ans.timestamp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                                IconButton(
                                    onClick = { onToggleFavorite(ans.answerId) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = if (ans.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = "تفضيل وحفظ الإجابة",
                                        tint = if (ans.isFavorite) Color(0xFFFBBF24) else Color(0xFF94A3B8)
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
