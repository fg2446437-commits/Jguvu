package com.example.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.speech.tts.TextToSpeech
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ai.AiImageDesignStyle
import com.example.data.ai.DocumentExportFormat
import com.example.data.ai.GeminiMessage
import com.example.data.ai.GeneratedDocumentInfo
import com.example.data.ai.OfflineDocumentGenerator
import com.example.data.audio.OfflineSpeechRecognizerEngine
import com.example.data.audio.OfflineSpeechState
import com.example.data.audio.VoiceNoteRecorder
import com.example.data.audio.VoskModelManager
import com.example.data.security.WatchdogSeverity
import com.example.ui.MessengerViewModel
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.ChatPalette
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.StatusOnlineGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiAssistantScreen(
    viewModel: MessengerViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val homeState by viewModel.homeUiState.collectAsStateWithLifecycle()
    val messages by viewModel.aiMessages.collectAsStateWithLifecycle()
    val securityAlerts by viewModel.securityAlerts.collectAsStateWithLifecycle()
    val inputText by viewModel.aiInputText.collectAsStateWithLifecycle()
    val selectedImageUri by viewModel.aiSelectedImageUri.collectAsStateWithLifecycle()
    val selectedDesignStyle by viewModel.aiSelectedDesignStyle.collectAsStateWithLifecycle()
    val isProcessingDesign by viewModel.aiIsProcessingDesign.collectAsStateWithLifecycle()
    val isGeneratingDocument by viewModel.aiIsGeneratingDocument.collectAsStateWithLifecycle()
    val chatPalette = LocalChatPalette.current
    val listState = rememberLazyListState()

    val voskModelManager = remember { VoskModelManager(context) }
    val speechEngine = remember { OfflineSpeechRecognizerEngine(context, voskModelManager) }
    val voiceRecorder = remember(context) { VoiceNoteRecorder(context.applicationContext) }
    var isRecordingVoiceNote by remember { mutableStateOf(false) }
    val speechState by speechEngine.speechState.collectAsStateWithLifecycle()

    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale("ar")
            }
        }
        engine
    }

    val isListeningVoice = speechState is OfflineSpeechState.Listening || speechState is OfflineSpeechState.Ready || isRecordingVoiceNote
    val isLoadingVoiceModel = speechState is OfflineSpeechState.LoadingModel

    DisposableEffect(Unit) {
        onDispose {
            speechEngine.release()
            voiceRecorder.cancelRecording()
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
        }
    }

    var pendingDocForSafSave by remember { mutableStateOf<GeneratedDocumentInfo?>(null) }
    var pendingCameraUriStr by rememberSaveable { mutableStateOf<String?>(null) }

    val safDocumentCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        viewModel.finishMediaPick()
        val doc = pendingDocForSafSave
        pendingDocForSafSave = null
        if (destUri != null && doc != null) {
            coroutineScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val src = File(doc.localFilePath)
                        context.contentResolver.openOutputStream(destUri)?.use { out ->
                            src.inputStream().use { input -> input.copyTo(out) }
                        }
                        true
                    }.getOrDefault(false)
                }
                Toast.makeText(
                    context,
                    if (ok) "تم حفظ الملف بنجاح" else "تعذر حفظ الملف",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        viewModel.finishMediaPick()
        if (uri != null) {
            viewModel.setAiSelectedImage(uri, AiImageDesignStyle.ENHANCE)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        viewModel.finishMediaPick()
        val saved = pendingCameraUriStr?.let { Uri.parse(it) }
        pendingCameraUriStr = null
        if (success && saved != null) {
            viewModel.setAiSelectedImage(saved, AiImageDesignStyle.ENHANCE)
        }
    }

    val launchCameraCapture: () -> Unit = {
        val tempDir = File(context.cacheDir, "camera_temp").apply { mkdirs() }
        val photoFile = File(tempDir, "sanad_cam_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
        pendingCameraUriStr = uri.toString()
        viewModel.startMediaPick()
        cameraLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.finishMediaPick()
        if (granted) {
            launchCameraCapture()
        } else {
            Toast.makeText(context, "يلزم إذن الكاميرا لالتقاط صورة", Toast.LENGTH_SHORT).show()
        }
    }

    val startListeningOffline: () -> Unit = {
        speechEngine.startListening(
            initialSeedText = inputText,
            onPartialResult = { partial ->
                viewModel.setAiInputText(partial)
            },
            onFinalResult = { final ->
                if (final.isNotBlank()) {
                    viewModel.setAiInputText(final)
                    viewModel.submitAiQuery(final)
                }
            },
            onError = { _ -> }
        )
    }

    val stopRecordingAndAnalyze: () -> Unit = {
        if (isListeningVoice) {
            speechEngine.stopListening()
        }
        if (isRecordingVoiceNote) {
            isRecordingVoiceNote = false
            val recorded = voiceRecorder.stopRecording()
            if (recorded != null) {
                val (file, _) = recorded
                viewModel.analyzeAudioFileInAi(Uri.fromFile(file), "تسجيل صوتي للمساعد")
                Toast.makeText(context, "جاري تحليل وتحويل التسجيل الصوتي…", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "لم يتم تسجيل صوت واضح، حاول مجدداً", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val toggleRecordingVoice: () -> Unit = {
        if (isRecordingVoiceNote || isListeningVoice) {
            stopRecordingAndAnalyze()
        } else {
            val started = voiceRecorder.startRecording()
            if (started) {
                isRecordingVoiceNote = true
                startListeningOffline()
                Toast.makeText(context, "جاري الاستماع والتسجيل… انقر مرة أخرى للإيقاف والإرسال", Toast.LENGTH_SHORT).show()
            } else {
                startListeningOffline()
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.finishMediaPick()
        if (isGranted) {
            toggleRecordingVoice()
        } else {
            Toast.makeText(context, "يلزم إذن الميكروفون لتحويل الصوت إلى نص", Toast.LENGTH_SHORT).show()
        }
    }

    val attachedDocUri by viewModel.aiAttachedDocumentUri.collectAsStateWithLifecycle()
    val attachedDocName by viewModel.aiAttachedDocumentName.collectAsStateWithLifecycle()
    val attachedDocPreview by viewModel.aiAttachedDocPreview.collectAsStateWithLifecycle()

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        viewModel.finishMediaPick()
        if (uri != null) {
            val name = runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (cursor.moveToFirst() && nameIdx >= 0) cursor.getString(nameIdx) else null
                }
            }.getOrNull() ?: uri.lastPathSegment ?: "مستند_مرفق"
            val mime = context.contentResolver.getType(uri).orEmpty()
            val isAudio = mime.startsWith("audio/", ignoreCase = true) ||
                listOf(".m4a", ".mp3", ".wav", ".aac", ".ogg", ".3gp").any {
                    name.lowercase().endsWith(it)
                }
            if (isAudio) {
                viewModel.analyzeAudioFileInAi(uri, name)
            } else {
                viewModel.setAiAttachedDocument(uri, name)
            }
        }
    }

    LaunchedEffect(messages.size, isProcessingDesign, isGeneratingDocument) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val quickChips = listOf(
        "أنشئ تقرير PDF للمهام",
        "أنشئ جدول Excel مصاريف",
        "تحويل 20 لبنة عشاري بالمتر",
        "حساب غطاس بئر عمق 100م و50 م3",
        "إجراءات تصفية عهدة وجرد",
        "صياغة عقد اتفاق Word",
        "رتّب أفكاري في خطة عمل",
        "حالة الشبكة والاتصال"
    )

    val handleUserQuery: (String) -> Unit = { query ->
        viewModel.submitAiQuery(query)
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
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("gemini_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(EmeraldPrimary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.ai_assistant_full_name),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (homeState.isInternetAvailable) StatusOnlineGreen else Color(0xFF38BDF8))
                                )
                                Text(
                                    text = if (homeState.isInternetAvailable) {
                                        "وضع هجين نشط • صوت مدمج وتصميم"
                                    } else {
                                        "100% محلي بدون نت • محرك صوتي مدمج"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (homeState.isInternetAvailable) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(chatPalette.chatCanvas)
        ) {

            AnimatedVisibility(visible = isListeningVoice || isLoadingVoiceModel) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("gemini_voice_listening_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isLoadingVoiceModel) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "جاري تجهيز المحرك الصوتي المدمج محلياً...",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color.Red)
                            )
                            Text(
                                text = "تحدث الآن، جاري تفريغ كلامك إلى نص مباشرة…",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    speechEngine.stopListening()
                                }
                            ) {
                                Text("إيقاف", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    GeminiBubble(
                        message = msg,
                        chatPalette = chatPalette,
                        onSaveImage = { bmp ->
                            viewModel.saveImageToGallery(bmp) { ok ->
                                val txt = if (ok) "تم حفظ الصورة في المعرض بنجاح" else "تعذر حفظ الصورة"
                                Toast.makeText(context, txt, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onShareImage = { uri ->
                            viewModel.suppressNextAutoLock()
                            runCatching {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "مشاركة الصورة المصممة"))
                            }
                        },
                        onPublishStatus = { uri ->
                            viewModel.publishImageStatus(uri, "تصميم عبر مساعد سند للذكاء الاصطناعي")
                            Toast.makeText(context, "تم نشر الصورة في الحالات", Toast.LENGTH_SHORT).show()
                        },
                        onOpenDocument = { doc ->
                            viewModel.suppressNextAutoLock()
                            try {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(doc.contentUri, doc.mimeType)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(intent)
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, "لا يوجد تطبيق مثبّت لعرض هذا النوع، يمكنك حفظه أو مشاركته", Toast.LENGTH_LONG).show()
                            } catch (_: Throwable) {
                                Toast.makeText(context, "تعذر فتح الملف مباشرة", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onSaveDocument = { doc ->
                            coroutineScope.launch {
                                val savedUri = withContext(Dispatchers.IO) {
                                    OfflineDocumentGenerator.saveToDeviceDownloads(
                                        context = context,
                                        sourceFile = File(doc.localFilePath),
                                        fileName = doc.fileName,
                                        mimeType = doc.mimeType
                                    )
                                }
                                if (savedUri != null) {
                                    Toast.makeText(
                                        context,
                                        "تم حفظ ${doc.fileName} في مجلد Downloads/Sanad",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } else {
                                    pendingDocForSafSave = doc
                                    viewModel.startMediaPick()
                                    safDocumentCreateLauncher.launch(doc.fileName)
                                }
                            }
                        },
                        onShareDocument = { doc ->
                            viewModel.suppressNextAutoLock()
                            runCatching {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = doc.mimeType
                                    putExtra(Intent.EXTRA_STREAM, doc.contentUri)
                                    putExtra(Intent.EXTRA_TITLE, doc.fileName)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "مشاركة ${doc.fileName}"))
                            }.onFailure {
                                Toast.makeText(context, "تعذر فتح نافذة المشاركة", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onQuickExportFormat = { txt, format ->
                            viewModel.exportAiTextAsDocument(txt, format)
                        }
                    )
                }

                if (isProcessingDesign || isGeneratingDocument) {
                    item(key = "loading_design") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = chatPalette.incomingBubble,
                            modifier = Modifier.widthIn(max = 280.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = EmeraldPrimary
                                )
                                Text(
                                    text = if (isGeneratingDocument) {
                                        "جاري بناء وتنسيق الملف محلياً بدون إنترنت..."
                                    } else {
                                        "جاري تصميم وتعديل الصورة بدقة عالية..."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = chatPalette.onIncomingBubble
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = selectedImageUri != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                ) {
                                    AsyncImage(
                                        model = selectedImageUri,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Column {
                                    Text(
                                        text = "صورة جاهزة للتصميم",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "اختر نمطاً أو اكتب طلبك واضغط إرسال",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    viewModel.setAiSelectedImage(null, null)
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "إلغاء", modifier = Modifier.size(18.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(AiImageDesignStyle.values()) { style ->
                                val isSelected = selectedDesignStyle == style
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                    ),
                                    modifier = Modifier.clickable {
                                        viewModel.setAiSelectedDesignStyle(style)
                                    }
                                ) {
                                    Text(
                                        text = style.titleAr,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selectedImageUri == null) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(quickChips.size) { index ->
                        val chip = quickChips[index]
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            modifier = Modifier
                                .clickable { handleUserQuery(chip) }
                                .testTag("gemini_chip_$index")
                        ) {
                            Text(
                                text = chip,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = attachedDocUri != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = "مستند مرفق: ${attachedDocName ?: "ملف"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = attachedDocPreview?.takeIf { it.isNotBlank() }
                                        ?: "اكتب طلب التعديل أو اقتباس الخانات لهذا المستند واضغط إرسال",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.setAiAttachedDocument(null, null) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "إلغاء المرفق", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Surface(
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = {
                            viewModel.startMediaPick()
                            documentPickerLauncher.launch(
                                arrayOf(
                                    "application/pdf",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "text/plain",
                                    "audio/*",
                                    "*/*"
                                )
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("gemini_attach_doc_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = "إرفاق مستند أو ملف صوتي",
                            tint = EmeraldPrimary
                        )
                    }

                    IconButton(
                        onClick = {
                            viewModel.startMediaPick()
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("gemini_attach_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = "إرفاق صورة من المعرض",
                            tint = EmeraldPrimary
                        )
                    }

                    IconButton(
                        onClick = {
                            val hasCamPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasCamPerm) {
                                launchCameraCapture()
                            } else {
                                viewModel.startMediaPick()
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("gemini_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = "التقاط صورة بالكاميرا",
                            tint = EmeraldPrimary
                        )
                    }

                    IconButton(
                        onClick = {
                            when {
                                isListeningVoice -> speechEngine.stopListening()
                                isLoadingVoiceModel -> Unit
                                else -> {
                                    val hasPerm = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPerm) {
                                        startListeningOffline()
                                    } else {
                                        viewModel.startMediaPick()
                                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("gemini_mic_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (isListeningVoice) Color(0xFFEF4444) else Color.Transparent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "تسجيل صوتي وتحويله لنص محلياً بدون نت",
                                tint = if (isListeningVoice) Color.White else EmeraldPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { viewModel.setAiInputText(it) },
                        placeholder = {
                            Text(
                                text = if (selectedImageUri != null) {
                                    "اكتب طلب التعديل (أو اضغط إرسال للنمط المختار)…"
                                } else if (isListeningVoice) {
                                    "تحدث الآن، جاري تحويل صوتك لنص محلياً…"
                                } else {
                                    "اكتب أو تحدث بالميكروفون بدون نت…"
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        shape = RoundedCornerShape(24.dp),
                        maxLines = 6,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmeraldPrimary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gemini_input")
                    )

                    FilledIconButton(
                        onClick = { handleUserQuery(inputText) },
                        enabled = (inputText.isNotBlank() || selectedImageUri != null) && !isProcessingDesign && !isGeneratingDocument,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("gemini_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.send_message)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GeminiBubble(
    message: GeminiMessage,
    chatPalette: ChatPalette,
    onSaveImage: (Bitmap) -> Unit,
    onShareImage: (Uri) -> Unit,
    onPublishStatus: (Uri) -> Unit,
    onOpenDocument: (GeneratedDocumentInfo) -> Unit,
    onSaveDocument: (GeneratedDocumentInfo) -> Unit,
    onShareDocument: (GeneratedDocumentInfo) -> Unit,
    onQuickExportFormat: (String, DocumentExportFormat) -> Unit
) {
    val isUser = message.isUser
    val bubbleShape = if (isUser) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    }
    val bubbleColor = when {
        message.isSecurityAlert -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.88f)
        isUser -> chatPalette.outgoingBubble
        else -> chatPalette.incomingBubble
    }
    val textColor = when {
        message.isSecurityAlert -> MaterialTheme.colorScheme.onErrorContainer
        isUser -> chatPalette.onOutgoingBubble
        else -> chatPalette.onIncomingBubble
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            border = if (message.isSecurityAlert) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
            } else {
                null
            },
            modifier = Modifier.widthIn(min = 90.dp, max = 325.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (!isUser) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        Icon(
                            imageVector = if (message.isSecurityAlert) Icons.Rounded.Security else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (message.isSecurityAlert) MaterialTheme.colorScheme.error else EmeraldPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (message.isSecurityAlert) "تنبيه حالة الاتصال" else stringResource(R.string.ai_assistant_full_name),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (message.isSecurityAlert) MaterialTheme.colorScheme.error else EmeraldPrimary
                        )
                        if (message.styleBadge != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = EmeraldPrimary.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = message.styleBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                if (message.imageUri != null || message.outputBitmap != null || message.localFilePath != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.05f))
                            .padding(bottom = 6.dp)
                    ) {
                        AsyncImage(
                            model = message.outputBitmap ?: message.imageUri ?: message.localFilePath,
                            contentDescription = "صورة المساعد الذكي",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }

                    if (!isUser && (message.outputBitmap != null || message.imageUri != null)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (message.outputBitmap != null) {
                                OutlinedButton(
                                    onClick = { onSaveImage(message.outputBitmap) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("حفظ", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (message.imageUri != null) {
                                OutlinedButton(
                                    onClick = { onShareImage(message.imageUri) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("مشاركة", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { onPublishStatus(message.imageUri) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.DynamicFeed, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("كحالة", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor
                    )
                }

                val genDoc = message.generatedDocument
                if (genDoc != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val (badgeColor, docIcon) = when (genDoc.format) {
                        DocumentExportFormat.PDF -> Color(0xFFDC2626) to Icons.Rounded.PictureAsPdf
                        DocumentExportFormat.XLSX -> Color(0xFF059669) to Icons.Rounded.TableChart
                        DocumentExportFormat.DOCX -> Color(0xFF2563EB) to Icons.Rounded.Description
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_generated_doc_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(badgeColor.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = docIcon,
                                        contentDescription = genDoc.format.displayAr,
                                        tint = badgeColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = genDoc.fileName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${genDoc.format.displayAr} • ${formatFileSize(genDoc.fileSizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = badgeColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = genDoc.format.badgeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeColor,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = { onOpenDocument(genDoc) },
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("doc_open_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("فتح الملف", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onSaveDocument(genDoc) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("doc_save_button")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("حفظ", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onShareDocument(genDoc) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("doc_share_button")
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("مشاركة", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                if (!isUser && !message.isSecurityAlert && message.id != "msg_welcome" &&
                    genDoc == null && message.outputBitmap == null && message.text.length >= 110
                ) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            DocumentExportFormat.XLSX to "Excel",
                            DocumentExportFormat.DOCX to "Word",
                            DocumentExportFormat.PDF to "PDF"
                        ).forEach { (fmt, shortLabel) ->
                            OutlinedButton(
                                onClick = { onQuickExportFormat(message.text, fmt) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ai_quick_export_${fmt.name.lowercase()}")
                            ) {
                                Text(
                                    text = "تصدير $shortLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = formatTimeShort(message.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}
