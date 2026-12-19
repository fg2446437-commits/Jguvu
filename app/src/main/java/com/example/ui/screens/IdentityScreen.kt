package com.example.ui.screens

import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.audio.CustomToneConfig
import com.example.data.audio.ImportedToneFile
import com.example.data.audio.ToneSourceMode
import com.example.data.audio.VoskModelManager
import com.example.data.audio.VoskModelSetupState
import com.example.data.local.AppSettings
import com.example.data.network.HybridNetworkPolicy
import com.example.data.network.LanProtocol
import com.example.data.network.RelayAuthState
import com.example.data.network.RelayAuthStatus
import com.example.data.network.RelayServicePermissions
import com.example.data.network.SanadConnectionConfig
import com.example.data.repository.StorageBreakdown
import com.example.data.security.AuthResult
import com.example.data.security.AutoLockMode
import com.example.data.security.SecurityUiSettings
import com.example.ui.MessengerHomeUiState
import com.example.ui.components.ChatWallpaperBackground
import com.example.ui.components.ChatWallpaperPickerDialog
import com.example.ui.components.HybridConnectivityPulseBadge
import com.example.ui.components.PeerAvatar
import com.example.ui.components.RadarPulseDot
import com.example.ui.components.RingtoneWaveformVisualizer
import com.example.ui.components.SanadStaggeredReveal
import com.example.ui.components.avatarIconForKey
import com.example.ui.components.formatFileSize
import com.example.ui.components.wallpaperTitleForId
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.StatusOnlineGreen
import kotlinx.coroutines.launch

private val AvatarIconKeys = listOf("DEFAULT", "PERSON", "FACE", "ROCKET", "BOLT", "STAR")
internal const val OVERSIGHT_HOLD_DURATION_MS = 2_000L

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun IdentityScreen(
    state: MessengerHomeUiState,
    appSettings: AppSettings,
    securitySettings: SecurityUiSettings,
    storageBreakdown: StorageBreakdown,
    @Suppress("UNUSED_PARAMETER") ownKeyFingerprint: String = "",
    onUpdateName: (String) -> Unit,
    onResetName: () -> Unit,
    onSelectAvatarColor: (Int) -> Unit,
    onSelectAvatarIcon: (String) -> Unit,
    onUpdateDarkMode: (Boolean) -> Unit,
    onUpdateFontSize: (String) -> Unit,
    onUpdateBoldFont: (Boolean) -> Unit,
    onSelectChatWallpaperPreset: (String) -> Unit,
    onSelectCustomChatWallpaper: (Uri) -> Unit,
    onSelectHomeWallpaperPreset: (String) -> Unit,
    onSelectCustomHomeWallpaper: (Uri) -> Unit,
    onToggleService: (Boolean) -> Unit,
    onSetLockEnabled: (Boolean, String) -> AuthResult,
    onSetAutoLockMode: (AutoLockMode) -> Unit,
    onSetBiometricEnabled: (Boolean) -> Unit,
    onUpdateSecurityUsername: (String) -> AuthResult,
    onChangeCredentials: (String, String, String, String) -> AuthResult,
    onLockNow: () -> Unit,
    onOpenOversight: () -> Unit,
    onUpdateHideNotificationPreviews: (Boolean) -> Unit,
    onUpdateHybridNetworkEnabled: (Boolean) -> Unit,
    relayAuthState: RelayAuthState = RelayAuthState(),
    relayServicePermissions: RelayServicePermissions = RelayServicePermissions.ALL_ALLOWED,
    onUpdateHybridServerConfig: (
        serverUrl: String,
        clusterCode: String,
        privateNumber: String,
        password: String,
        referenceGateway: String,
        failoverEndpoints: String,
        expectedGatewayIp: String,
        strictApprovedRelayOnly: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onUpdateMediaQualityMode: (String) -> Unit,
    onUpdateStatusDurationHours: (Int) -> Unit,
    onUpdateMaxVideoDurationSeconds: (Int) -> Unit,
    onUpdateConnectionAccelerator: (Boolean, String) -> Unit = { _, _ -> },
    onPreviewCustomTone: (CustomToneConfig, () -> Unit) -> Unit = { _, onDone -> onDone() },
    onStopPreviewTone: () -> Unit = {},
    onSaveCustomRingtone: (CustomToneConfig) -> Unit = {},
    onSetCustomToneEnabled: (Boolean, Boolean) -> Unit = { _, _ -> },
    onResetCustomRingtone: (Boolean) -> Unit = {},
    onStageImportedRingtone: (Uri, Boolean, (ImportedToneFile?) -> Unit) -> Unit = { _, _, cb -> cb(null) },
    onDiscardStagedRingtone: (Boolean) -> Unit = {},
    onSelectRingtoneSource: (Boolean, String) -> Unit = { _, _ -> },
    onClearAiMessages: () -> Unit,
    onRefreshStorageBreakdown: () -> Unit,
    onClearAppCache: (onDone: () -> Unit) -> Unit,
    onClearGeneratedDocuments: (onDone: () -> Unit) -> Unit,
    onStartMediaPick: () -> Unit,
    onFinishMediaPick: () -> Unit,
    allowAiAssistant: Boolean = true,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val voskModelManager = remember { VoskModelManager(context) }
    val voskSetupState by voskModelManager.setupState.collectAsStateWithLifecycle()

    val canDeviceUseBiometric = remember(context) {
        runCatching {
            BiometricManager.from(context).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            ) == BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)
    }

    var showEditDialog by remember { mutableStateOf(false) }
    var showEditUsernameDialog by remember { mutableStateOf(false) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var showHomeWallpaperDialog by remember { mutableStateOf(false) }
    var showChangeCredentialsDialog by remember { mutableStateOf(false) }
    var showDisableLockDialog by remember { mutableStateOf(false) }
    var showOrgPolicyDialog by remember { mutableStateOf(false) }
    var showVoskDialog by remember { mutableStateOf(false) }
    var showHybridConfigDialog by remember { mutableStateOf(false) }
    var showConfirmClearAiDialog by remember { mutableStateOf(false) }
    var showConfirmClearDocsDialog by remember { mutableStateOf(false) }
    var editingRingtoneIsCall by remember { mutableStateOf<Boolean?>(null) }
    var stagedCallImport by remember { mutableStateOf<ImportedToneFile?>(null) }
    var stagedMessageImport by remember { mutableStateOf<ImportedToneFile?>(null) }
    var previewingBlockIsCall by remember { mutableStateOf<Boolean?>(null) }

    val callTonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        onFinishMediaPick()
        if (uri != null) {
            onStageImportedRingtone(uri, true) { imported ->
                if (imported != null) {
                    stagedCallImport = imported
                    editingRingtoneIsCall = true
                    Toast.makeText(
                        context,
                        "تم استيراد النغمة للمعاينة: ${imported.displayName}",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "تعذر قراءة الملف الصوتي المختار، جرّب صيغة MP3 أو WAV أو M4A",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val messageTonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        onFinishMediaPick()
        if (uri != null) {
            onStageImportedRingtone(uri, false) { imported ->
                if (imported != null) {
                    stagedMessageImport = imported
                    editingRingtoneIsCall = false
                    Toast.makeText(
                        context,
                        "تم استيراد نغمة الرسائل للمعاينة: ${imported.displayName}",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "تعذر قراءة الملف الصوتي المختار، جرّب صيغة MP3 أو WAV أو M4A",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val launchRingtonePicker: (Boolean) -> Unit = { isCall ->
        onStopPreviewTone()
        previewingBlockIsCall = null
        onStartMediaPick()
        if (isCall) {
            callTonePickerLauncher.launch(arrayOf("audio/*"))
        } else {
            messageTonePickerLauncher.launch(arrayOf("audio/*"))
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onStopPreviewTone()
        }
    }

    var headerTapCount by remember { mutableIntStateOf(0) }
    var lastHeaderTapMs by remember { mutableStateOf(0L) }
    var footerTapCount by remember { mutableIntStateOf(0) }
    var lastFooterTapMs by remember { mutableStateOf(0L) }

    var draftName by remember(state.identity.deviceName) {
        mutableStateOf(state.identity.deviceName)
    }

    LaunchedEffect(Unit) {
        voskModelManager.refreshState()
        onRefreshStorageBreakdown()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    }
                },
                title = {
                    Column(
                        modifier = Modifier.clickable(
                            interactionSource = null,
                            indication = null
                        ) {
                            val now = System.currentTimeMillis()
                            headerTapCount = if (now - lastHeaderTapMs <= 1800L) headerTapCount + 1 else 1
                            lastHeaderTapMs = now
                            if (headerTapCount >= 5) {
                                headerTapCount = 0
                                onOpenOversight()
                            }
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldPrimary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surface)
                .testTag("identity_screen"),
            contentPadding = PaddingValues(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. الحساب والهوية
            item {
                SanadStaggeredReveal(index = 0) {
                SettingsSectionCard(
                    title = "1. الحساب والهوية",
                    icon = Icons.Rounded.Person
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                draftName = state.identity.deviceName
                                showEditDialog = true
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PeerAvatar(
                            name = state.identity.deviceName,
                            avatarColor = state.identity.avatarColor,
                            isOnline = state.isEngineRunning,
                            avatarIconKey = state.identity.avatarIconKey,
                            size = 64.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.identity.deviceName,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                RadarPulseDot(isActive = state.isEngineRunning)
                                Text(
                                    text = if (state.isEngineRunning) {
                                        "متاح محلياً • ${state.onlineCount} أجهزة قريبة"
                                    } else {
                                        "الخدمة المحلية متوقفة"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.isEngineRunning) StatusOnlineGreen else StatusOfflineSlate
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                draftName = state.identity.deviceName
                                showEditDialog = true
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("edit_name_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.edit_name),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                draftName = state.identity.deviceName
                                showEditDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.edit_name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onResetName,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reset_name_button")
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "الاسم الافتراضي", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "لون الأفاتار",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AvatarPalette.forEach { colorInt ->
                                val isSelected = colorInt == state.identity.avatarColor
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(colorInt))
                                        .border(
                                            width = if (isSelected) 2.5.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.onSurface
                                            else Color.White.copy(alpha = 0.35f),
                                            shape = CircleShape
                                        )
                                        .clickable { onSelectAvatarColor(colorInt) }
                                        .testTag("avatar_color_$colorInt"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "أيقونة الهوية",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AvatarIconKeys.forEach { iconKey ->
                                val isSelected = iconKey == state.identity.avatarIconKey
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) Color(state.identity.avatarColor)
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .border(
                                            width = if (isSelected) 2.5.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                                            shape = CircleShape
                                        )
                                        .clickable { onSelectAvatarIcon(iconKey) }
                                        .testTag("avatar_icon_$iconKey"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (iconKey == "DEFAULT") {
                                        Text(
                                            text = "أب",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                    } else {
                                        Icon(
                                            imageVector = avatarIconForKey(iconKey),
                                            contentDescription = iconKey,
                                            tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingsActionRow(
                        icon = Icons.Rounded.Badge,
                        title = "اسم المستخدم في بوابة الدخول",
                        subtitle = if (securitySettings.storedUsername.isNotBlank()) {
                            "محفوظ حالياً: ${securitySettings.storedUsername} (تعبئة تلقائية عند القفل)"
                        } else {
                            "لم يتم تعيين اسم مستخدم محفوظ بعد"
                        },
                        onClick = { showEditUsernameDialog = true },
                        trailingIcon = Icons.Rounded.Edit,
                        testTag = "edit_security_username_row"
                    )
                }
                }
            }

            // 2. الخصوصية والحماية
            item {
                SanadStaggeredReveal(index = 1) {
                SettingsSectionCard(
                    title = "2. الخصوصية والحماية",
                    icon = Icons.Rounded.Shield
                ) {
                    SettingsToggleRow(
                        icon = Icons.Rounded.Lock,
                        title = "قفل التطبيق بكلمة مرور",
                        subtitle = if (securitySettings.isLockEnabled) {
                            "بوابة الدخول الآمنة مفعّلة"
                        } else {
                            "قفل التطبيق متوقف حالياً"
                        },
                        checked = securitySettings.isLockEnabled,
                        onCheckedChange = { enable ->
                            if (enable) {
                                onSetLockEnabled(true, "")
                            } else if (securitySettings.hasCredentials) {
                                showDisableLockDialog = true
                            } else {
                                onSetLockEnabled(false, "")
                            }
                        },
                        testTag = "app_lock_switch"
                    )

                    if (securitySettings.isLockEnabled) {
                        SettingsToggleRow(
                            icon = Icons.Rounded.Fingerprint,
                            title = "تفعيل الفتح بالبصمة / الوجه",
                            subtitle = if (!securitySettings.hasCredentials) {
                                "أنشئ كلمة مرور أولاً لتفعيل الفتح السريع بالبصمة"
                            } else if (!canDeviceUseBiometric) {
                                "لا توجد بصمة مسجلة أو مدعومة في إعدادات هذا الجهاز"
                            } else if (securitySettings.isBiometricEnabled) {
                                "مفعّل — يمكنك الفتح بالبصمة أو كلمة المرور"
                            } else {
                                "فتح فوري ببصمة الإصبع أو الوجه من بوابة الدخول"
                            },
                            checked = securitySettings.isBiometricEnabled && canDeviceUseBiometric,
                            enabled = securitySettings.hasCredentials && canDeviceUseBiometric,
                            onCheckedChange = { enabled ->
                                onSetBiometricEnabled(enabled)
                            },
                            testTag = "biometric_lock_switch"
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockClock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "القفل التلقائي عند مغادرة التطبيق",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FontSizeChip(
                                        label = stringResource(R.string.auto_lock_immediate),
                                        selected = securitySettings.autoLockMode == AutoLockMode.IMMEDIATE,
                                        onClick = { onSetAutoLockMode(AutoLockMode.IMMEDIATE) },
                                        testTag = "autolock_immediate"
                                    )
                                    FontSizeChip(
                                        label = stringResource(R.string.auto_lock_one_minute),
                                        selected = securitySettings.autoLockMode == AutoLockMode.ONE_MINUTE,
                                        onClick = { onSetAutoLockMode(AutoLockMode.ONE_MINUTE) },
                                        testTag = "autolock_one_minute"
                                    )
                                    FontSizeChip(
                                        label = stringResource(R.string.auto_lock_off),
                                        selected = securitySettings.autoLockMode == AutoLockMode.OFF,
                                        onClick = { onSetAutoLockMode(AutoLockMode.OFF) },
                                        testTag = "autolock_off"
                                    )
                                }
                            }
                        }
                    }

                    SettingsToggleRow(
                        icon = Icons.Rounded.NotificationsOff,
                        title = "إخفاء معاينة الإشعارات",
                        subtitle = "عدم إظهار نص الرسائل الواردة في الإشعارات الخارجية لحماية الخصوصية",
                        checked = appSettings.hideNotificationPreviews,
                        onCheckedChange = onUpdateHideNotificationPreviews,
                        testTag = "hide_notif_previews_switch"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showChangeCredentialsDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("change_credentials_button")
                        ) {
                            Icon(Icons.Rounded.Password, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "تغيير كلمة المرور", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onLockNow,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("lock_now_button")
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.lock_app_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )

                    SettingsActionRow(
                        icon = Icons.Rounded.Policy,
                        title = stringResource(R.string.org_policy_settings_title),
                        subtitle = "عرض ضوابط العمل المحلي والخصوصية في سند",
                        onClick = { showOrgPolicyDialog = true },
                        onTwoSecondHold = onOpenOversight,
                        testTag = "settings_org_policy_row"
                    )
                }
                }
            }

            // 3. الشبكة والاتصال
            item {
                SanadStaggeredReveal(index = 2) {
                SettingsSectionCard(
                    title = "3. الشبكة والاتصال",
                    icon = Icons.Rounded.Router,
                    headerTrailing = {
                        HybridConnectivityPulseBadge(
                            isLanConnected = state.isLanConnected,
                            isInternetAvailable = state.isInternetAvailable,
                            hybridEnabled = appSettings.hybridNetworkEnabled,
                            hybridReachable = appSettings.hybridNetworkEnabled && state.isInternetAvailable && appSettings.hybridServerUrl.isNotBlank(),
                            statusText = when {
                                state.isLanConnected -> "متصل بالشبكة"
                                appSettings.hybridNetworkEnabled && state.isInternetAvailable -> "هجين نشط"
                                else -> "وضع محلي"
                            }
                        )
                    }
                ) {
                    SettingsToggleRow(
                        icon = Icons.Rounded.Router,
                        title = "البقاء متصلاً في الخلفية",
                        subtitle = "تشغيل خدمة الخلفية لاكتشاف الأجهزة واستقبال الرسائل والمكالمات عبر LAN",
                        checked = state.isEngineRunning,
                        onCheckedChange = onToggleService,
                        testTag = "background_service_switch"
                    )

                    SettingsToggleRow(
                        icon = Icons.Rounded.SyncAlt,
                        title = "الوضع الهجين المنظم",
                        subtitle = "فصل مسار الشبكة الداخلية بدون إنترنت عن مسار الربط الخارجي عبر الإنترنت عند تفعيله",
                        checked = appSettings.hybridNetworkEnabled,
                        onCheckedChange = onUpdateHybridNetworkEnabled,
                        testTag = "hybrid_network_switch"
                    )

                    SettingsActionRow(
                        icon = Icons.Rounded.Hub,
                        title = stringResource(R.string.sanad_relay_settings_title),
                        subtitle = buildString {
                            if (appSettings.hybridServerUrl.isNotBlank()) {
                                val displayedEndpoint = relayAuthState.activeEndpoint.ifBlank { appSettings.hybridServerUrl }
                                append(displayedEndpoint)
                                if (relayAuthState.failoverUsed) {
                                    append(" (احتياطي)")
                                }
                                if (appSettings.relayPrivateNumber.isNotBlank()) {
                                    append(" • الرقم: ${appSettings.relayPrivateNumber}")
                                }
                                val gw = relayAuthState.referenceGateway.ifBlank { appSettings.relayReferenceGateway }
                                if (gw.isNotBlank()) {
                                    append(" • البوابة: $gw")
                                }
                                when {
                                    relayAuthState.status == RelayAuthStatus.AUTHENTICATED ->
                                        append(" • موثّق ومتصل")
                                    relayAuthState.status.isTerminalRejection ->
                                        append("\n${relayAuthState.statusMessage}")
                                    relayAuthState.status == RelayAuthStatus.AUTH_FAILED ->
                                        append(" • تعذر التحقق")
                                    relayAuthState.status == RelayAuthStatus.AUTHENTICATING ||
                                        relayAuthState.status == RelayAuthStatus.RETRYING ->
                                        append(" • جاري الربط…")
                                    else -> append(" • المجموعة: ${appSettings.hybridClusterCode}")
                                }
                                val disabledList = relayServicePermissions.disabledServices()
                                if (disabledList.isNotEmpty()) {
                                    append("\n${stringResource(R.string.sanad_relay_disabled_services_prefix)} ")
                                    append(disabledList.joinToString("، ") { RelayServicePermissions.shortArabicLabel(it) })
                                }
                            } else {
                                append("غير مضبوط — الشبكة الداخلية (LAN) تعمل مستقلة 100% بدون إنترنت")
                            }
                        },
                        iconTint = when {
                            relayAuthState.status == RelayAuthStatus.AUTHENTICATED -> StatusOnlineGreen
                            relayAuthState.status.isTerminalRejection || relayAuthState.status == RelayAuthStatus.AUTH_FAILED ->
                                MaterialTheme.colorScheme.error
                            else -> EmeraldPrimary
                        },
                        trailingIcon = Icons.Rounded.Edit,
                        onClick = { showHybridConfigDialog = true },
                        testTag = "hybrid_server_config_row"
                    )

                    SettingsToggleRow(
                        icon = Icons.Rounded.Speed,
                        title = "مسرّع الاتصال وجودة البث والوسائط",
                        subtitle = "تقليل التأخير وتحسين نقاء المكالمات الصوتية وسلاسة الفيديو وسرعة الرسائل في المسارين",
                        checked = appSettings.connectionAcceleratorEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateConnectionAccelerator(enabled, appSettings.acceleratorLevel)
                        },
                        testTag = "connection_accelerator_switch"
                    )

                    if (appSettings.connectionAcceleratorEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .padding(bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(modifier = Modifier.width(40.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "مستوى التسريع والاستقرار",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FontSizeChip(
                                        label = "أقصى تسريع",
                                        selected = appSettings.acceleratorLevel == "turbo",
                                        onClick = { onUpdateConnectionAccelerator(true, "turbo") },
                                        testTag = "accelerator_level_turbo"
                                    )
                                    FontSizeChip(
                                        label = "متوازن",
                                        selected = appSettings.acceleratorLevel == "balanced",
                                        onClick = { onUpdateConnectionAccelerator(true, "balanced") },
                                        testTag = "accelerator_level_balanced"
                                    )
                                    FontSizeChip(
                                        label = "قياسي",
                                        selected = appSettings.acceleratorLevel == "standard",
                                        onClick = { onUpdateConnectionAccelerator(true, "standard") },
                                        testTag = "accelerator_level_standard"
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (state.isLanConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = if (state.isLanConnected) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DiagnosticRow("حالة الشبكة", state.lanStatusLabel)
                            DiagnosticRow("المسار النشط", state.hybridModeLabel)
                            DiagnosticRow("الخصوصية الشبكية", "العنوان مخفي عن الأطراف")
                            DiagnosticRow("الأجهزة والمجموعات", "${state.onlineCount} متصل • ${state.customGroupThreads.size + 1} مجموعة")
                            DiagnosticRow(stringResource(R.string.discovery_port_label), "UDP ${LanProtocol.DISCOVERY_PORT}")
                            DiagnosticRow(stringResource(R.string.tcp_port_label), "TCP ${LanProtocol.TCP_PORT}")
                            DiagnosticRow("منافذ المكالمات الحية", "Audio ${LanProtocol.AUDIO_UDP_PORT} • Video ${LanProtocol.VIDEO_UDP_PORT}")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.device_id_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = state.identity.deviceId,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(state.identity.deviceId))
                                Toast.makeText(context, "تم نسخ معرّف الجهاز", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ المعرف", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                }
            }

            // 4. مساعد سند والملفات
            item {
                SanadStaggeredReveal(index = 3) {
                SettingsSectionCard(
                    title = if (allowAiAssistant) "4. مساعد سند والملفات" else "4. الملفات والأدوات المحلية",
                    icon = if (allowAiAssistant) Icons.Rounded.AutoAwesome else Icons.Rounded.FolderCopy
                ) {
                    val voskStatusText = when (val st = voskSetupState) {
                        is VoskModelSetupState.Ready -> "نشط ومُضمّن محلياً بدون إنترنت (${st.sizeMb} ميجابايت)"
                        is VoskModelSetupState.Extracting -> "جاري التهيئة التلقائية المدمجة..."
                        else -> "مُهيّأ وجاهز تلقائياً للعمل بدون إنترنت"
                    }

                    SettingsActionRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = "تحويل الصوت إلى نص (محرك مدمج)",
                        subtitle = voskStatusText,
                        iconTint = EmeraldPrimary,
                        onClick = { showVoskDialog = true },
                        testTag = "vosk_setup_row"
                    )

                    SettingsActionRow(
                        icon = Icons.Rounded.FolderCopy,
                        title = "مسار حفظ الوثائق والتصاميم",
                        subtitle = "المستندات (PDF/Excel/Word) في Downloads/Sanad والصور في Pictures/Sanad",
                        onClick = {
                            Toast.makeText(context, "Downloads/Sanad • Pictures/Sanad", Toast.LENGTH_SHORT).show()
                        }
                    )

                    if (allowAiAssistant) {
                        SettingsActionRow(
                            icon = Icons.Rounded.DeleteSweep,
                            title = "مسح سجل محادثة ${stringResource(R.string.ai_assistant_short_name)}",
                            subtitle = "تصفير رسائل المساعد في الجلسة الحالية والبدء من جديد",
                            iconTint = MaterialTheme.colorScheme.error,
                            onClick = { showConfirmClearAiDialog = true },
                            testTag = "clear_ai_history_button"
                        )
                    }
                }
                }
            }

            // 5. الحالات والوسائط والمظهر
            item {
                SanadStaggeredReveal(index = 4) {
                SettingsSectionCard(
                    title = "5. الحالات والوسائط والمظهر",
                    icon = Icons.Rounded.Palette
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "مدة بقاء الحالات المنشورة",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FontSizeChip(
                                    label = "12 ساعة",
                                    selected = appSettings.statusDurationHours == 12,
                                    onClick = { onUpdateStatusDurationHours(12) },
                                    testTag = "status_duration_12"
                                )
                                FontSizeChip(
                                    label = "24 ساعة",
                                    selected = appSettings.statusDurationHours == 24,
                                    onClick = { onUpdateStatusDurationHours(24) },
                                    testTag = "status_duration_24"
                                )
                                FontSizeChip(
                                    label = "48 ساعة",
                                    selected = appSettings.statusDurationHours == 48,
                                    onClick = { onUpdateStatusDurationHours(48) },
                                    testTag = "status_duration_48"
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "الحد الأقصى لمدة مقاطع الفيديو",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FontSizeChip(
                                    label = "30 ثانية",
                                    selected = appSettings.maxVideoDurationSeconds == 30,
                                    onClick = { onUpdateMaxVideoDurationSeconds(30) },
                                    testTag = "video_limit_30"
                                )
                                FontSizeChip(
                                    label = "60 ثانية (دقيقة)",
                                    selected = appSettings.maxVideoDurationSeconds != 30,
                                    onClick = { onUpdateMaxVideoDurationSeconds(60) },
                                    testTag = "video_limit_60"
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HighQuality,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "جودة الصور والملفات والمكالمات",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FontSizeChip(
                                    label = "جودة عالية",
                                    selected = appSettings.mediaQualityMode == "high",
                                    onClick = { onUpdateMediaQualityMode("high") },
                                    testTag = "media_quality_high"
                                )
                                FontSizeChip(
                                    label = "متوازنة (أسرع نقلاً)",
                                    selected = appSettings.mediaQualityMode == "balanced",
                                    onClick = { onUpdateMediaQualityMode("balanced") },
                                    testTag = "media_quality_balanced"
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    val activeCallToneConfig = CustomToneConfig(
                        isCallTone = true,
                        enabled = appSettings.customCallToneEnabled,
                        sourceMode = appSettings.customCallToneSourceMode,
                        presetKey = appSettings.customCallTonePreset,
                        pitchHz = appSettings.customCallTonePitchHz,
                        tempoBpm = appSettings.customCallToneTempoBpm,
                        repeatCount = 2,
                        customName = appSettings.customCallToneName,
                        wavPath = appSettings.customCallTonePath,
                        importedPath = appSettings.customCallToneImportedPath,
                        importedName = appSettings.customCallToneImportedName
                    )

                    CustomRingtonePreferenceBlock(
                        icon = Icons.Rounded.RingVolume,
                        title = "نغمة الاتصال المخصصة",
                        sourceMode = appSettings.customCallToneSourceMode,
                        toneName = appSettings.customCallToneName,
                        importedName = appSettings.customCallToneImportedName,
                        hasImportedFile = !appSettings.customCallToneImportedPath.isNullOrBlank(),
                        details = "${appSettings.customCallTonePitchHz} Hz • ${appSettings.customCallToneTempoBpm} BPM",
                        pitchHz = appSettings.customCallTonePitchHz,
                        tempoBpm = appSettings.customCallToneTempoBpm,
                        enabled = appSettings.customCallToneEnabled,
                        isPreviewing = previewingBlockIsCall == true,
                        onEnabledChange = { enable ->
                            onStopPreviewTone()
                            previewingBlockIsCall = null
                            onSetCustomToneEnabled(true, enable)
                        },
                        onSelectSource = { mode ->
                            onStopPreviewTone()
                            previewingBlockIsCall = null
                            if (mode == ToneSourceMode.IMPORTED && appSettings.customCallToneImportedPath.isNullOrBlank()) {
                                launchRingtonePicker(true)
                            } else {
                                onSelectRingtoneSource(true, mode)
                            }
                        },
                        onImportFromPhone = { launchRingtonePicker(true) },
                        onCustomize = {
                            onStopPreviewTone()
                            previewingBlockIsCall = null
                            editingRingtoneIsCall = true
                        },
                        onTogglePreview = {
                            if (previewingBlockIsCall == true) {
                                onStopPreviewTone()
                                previewingBlockIsCall = null
                            } else {
                                previewingBlockIsCall = true
                                onPreviewCustomTone(activeCallToneConfig) {
                                    if (previewingBlockIsCall == true) {
                                        previewingBlockIsCall = null
                                    }
                                }
                            }
                        },
                        onResetDefault = {
                            onStopPreviewTone()
                            previewingBlockIsCall = null
                            stagedCallImport = null
                            onResetCustomRingtone(true)
                            Toast.makeText(context, "تمت استعادة نغمة الاتصال الافتراضية", Toast.LENGTH_SHORT).show()
                        },
                        switchTestTag = "custom_call_tone_switch",
                        importTestTag = "import_call_tone_button",
                        customizeTestTag = "customize_call_tone_button",
                        previewTestTag = "preview_call_tone_button",
                        resetTestTag = "reset_call_tone_button"
                    )

                    val activeMsgToneConfig = CustomToneConfig(
                        isCallTone = false,
                        enabled = appSettings.customMessageToneEnabled,
                        sourceMode = appSettings.customMessageToneSourceMode,
                        presetKey = appSettings.customMessageTonePreset,
                        pitchHz = appSettings.customMessageTonePitchHz,
                        tempoBpm = appSettings.customMessageToneTempoBpm,
                        repeatCount = appSettings.customMessageToneRepeat,
                        customName = appSettings.customMessageToneName,
                        wavPath = appSettings.customMessageTonePath,
                        importedPath = appSettings.customMessageToneImportedPath,
                        importedName = appSettings.customMessageToneImportedName
                    )

                    CustomRingtonePreferenceBlock(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "نغمة الرسائل المخصصة",
                        sourceMode = appSettings.customMessageToneSourceMode,
                        toneName = appSettings.customMessageToneName,
                        importedName = appSettings.customMessageToneImportedName,
                        hasImportedFile = !appSettings.customMessageToneImportedPath.isNullOrBlank(),
                        details = "${appSettings.customMessageTonePitchHz} Hz • ${appSettings.customMessageToneRepeat}x",
                        pitchHz = appSettings.customMessageTonePitchHz,
                        tempoBpm = appSettings.customMessageToneTempoBpm,
                        enabled = appSettings.customMessageToneEnabled,
                        isPreviewing = previewingBlockIsCall == false,
                        onEnabledChange = { enable ->
                            onStopPreviewTone()
                            previewingBlockIsCall = null
                            onSetCustomToneEnabled(false, enable)
                        },
                        onSelectSource = { mode ->
                            onStopPreviewTone()
                            previewingBlockIsCall = null
                            if (mode == ToneSourceMode.IMPORTED && appSettings.customMessageToneImportedPath.isNullOrBlank()) {
                                launchRingtonePicker(false)
                            } else {
                                onSelectRingtoneSource(false, mode)
                            }
                        },
                        onImportFromPhone = { launchRingtonePicker(false) },
                        onCustomize = {
                            onStopPreviewTone()
                            previewingBlockIsCall = null
                            editingRingtoneIsCall = false
                        },
                        onTogglePreview = {
                            if (previewingBlockIsCall == false) {
                                onStopPreviewTone()
                                previewingBlockIsCall = null
                            } else {
                                previewingBlockIsCall = false
                                onPreviewCustomTone(activeMsgToneConfig) {
                                    if (previewingBlockIsCall == false) {
                                        previewingBlockIsCall = null
                                    }
                                }
                            }
                        },
                        onResetDefault = {
                            onStopPreviewTone()
                            previewingBlockIsCall = null
                            stagedMessageImport = null
                            onResetCustomRingtone(false)
                            Toast.makeText(context, "تمت استعادة نغمة الرسائل الافتراضية", Toast.LENGTH_SHORT).show()
                        },
                        switchTestTag = "custom_message_tone_switch",
                        importTestTag = "import_message_tone_button",
                        customizeTestTag = "customize_message_tone_button",
                        previewTestTag = "preview_message_tone_button",
                        resetTestTag = "reset_message_tone_button"
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    SettingsToggleRow(
                        icon = if (appSettings.isDarkMode) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                        title = "المظهر (الوضع الداكن / الفاتح)",
                        subtitle = if (appSettings.isDarkMode) "الوضع الداكن مفعّل حالياً" else "الوضع الفاتح مفعّل حالياً",
                        checked = appSettings.isDarkMode,
                        onCheckedChange = onUpdateDarkMode,
                        testTag = "dark_mode_switch"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatSize,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "حجم الخط في التطبيق",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FontSizeChip("صغير", appSettings.fontSize == "small", { onUpdateFontSize("small") }, "font_size_small")
                                FontSizeChip("متوسط", appSettings.fontSize == "normal", { onUpdateFontSize("normal") }, "font_size_normal")
                                FontSizeChip("كبير", appSettings.fontSize == "large", { onUpdateFontSize("large") }, "font_size_large")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatBold,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "نمط الخط",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FontSizeChip("افتراضي", !appSettings.isBoldFont, { onUpdateBoldFont(false) }, "font_style_regular")
                                FontSizeChip("عريض واضح", appSettings.isBoldFont, { onUpdateBoldFont(true) }, "font_style_bold")
                            }
                        }
                    }

                    WallpaperPreferenceRow(
                        title = stringResource(R.string.chat_wallpaper_title),
                        wallpaperId = appSettings.chatWallpaperId,
                        customImagePath = appSettings.chatWallpaperPath,
                        isDarkMode = appSettings.isDarkMode,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = { showWallpaperDialog = true },
                        testTag = "settings_chat_wallpaper_row"
                    )

                    WallpaperPreferenceRow(
                        title = stringResource(R.string.home_wallpaper_title),
                        wallpaperId = appSettings.homeWallpaperId,
                        customImagePath = appSettings.homeWallpaperPath,
                        isDarkMode = appSettings.isDarkMode,
                        iconTint = EmeraldPrimary,
                        onClick = { showHomeWallpaperDialog = true },
                        testTag = "settings_home_wallpaper_row"
                    )
                }
                }
            }

            // 6. البيانات والتخزين
            item {
                SanadStaggeredReveal(index = 5) {
                SettingsSectionCard(
                    title = "6. البيانات والتخزين",
                    icon = Icons.Rounded.Storage,
                    headerTrailing = {
                        IconButton(
                            onClick = onRefreshStorageBreakdown,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("refresh_storage_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "تحديث المساحة",
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StorageStatRow("الذاكرة المؤقتة (Cache)", formatFileSize(storageBreakdown.cacheBytes))
                        StorageStatRow("الوثائق والتصاميم المُنشأة", formatFileSize(storageBreakdown.generatedDocsBytes))
                        StorageStatRow("وسائط المحادثات والصوتيات", formatFileSize(storageBreakdown.mediaAndVoiceBytes))
                        StorageStatRow("نموذج الصوت المحلي (Vosk)", formatFileSize(storageBreakdown.voskModelBytes))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                        StorageStatRow("الإجمالي المستخدم محلياً", formatFileSize(storageBreakdown.totalBytes), emphasize = true)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onClearAppCache {
                                    Toast.makeText(context, "تم مسح الذاكرة المؤقتة بنجاح", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("clear_cache_button")
                        ) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("مسح المؤقت", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { showConfirmClearDocsDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("clear_docs_button")
                        ) {
                            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("حذف المُنشآت", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .clickable(
                                interactionSource = null,
                                indication = null
                            ) {
                                val now = System.currentTimeMillis()
                                footerTapCount = if (now - lastFooterTapMs <= 1800L) footerTapCount + 1 else 1
                                lastFooterTapMs = now
                                if (footerTapCount >= 5) {
                                    footerTapCount = 0
                                    onOpenOversight()
                                }
                            }
                    ) {
                        Text(
                            text = "تطبيق «سند» يعمل محلياً بالكامل عبر الشبكة الداخلية بدون إنترنت مع وضع هجين معزول ومستقل، وجميع بياناتك محفوظة على جهازك فقط.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                }
            }
        }
    }

    if (showEditDialog) {
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text(text = stringResource(R.string.edit_name)) },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    label = { Text("الاسم الظاهر للأجهزة القريبة") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_name_field")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateName(draftName)
                        showEditDialog = false
                    },
                    modifier = Modifier.testTag("save_name_button")
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showEditUsernameDialog) {
        EditSecurityUsernameDialog(
            currentUsername = securitySettings.storedUsername,
            onSaveUsername = onUpdateSecurityUsername,
            onDismiss = { showEditUsernameDialog = false }
        )
    }

    if (showWallpaperDialog) {
        ChatWallpaperPickerDialog(
            currentWallpaperId = appSettings.chatWallpaperId,
            customImagePath = appSettings.chatWallpaperPath,
            isDarkTheme = appSettings.isDarkMode,
            onSelectPreset = onSelectChatWallpaperPreset,
            onSelectCustomImage = { uri ->
                onSelectCustomChatWallpaper(uri)
            },
            onDismiss = { showWallpaperDialog = false }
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

    if (showOrgPolicyDialog) {
        OrganizationPolicyDialog(onDismiss = { showOrgPolicyDialog = false })
    }

    editingRingtoneIsCall?.let { isCallTone ->
        val initialCfg = if (isCallTone) {
            CustomToneConfig(
                isCallTone = true,
                enabled = appSettings.customCallToneEnabled,
                sourceMode = appSettings.customCallToneSourceMode,
                presetKey = appSettings.customCallTonePreset,
                pitchHz = appSettings.customCallTonePitchHz,
                tempoBpm = appSettings.customCallToneTempoBpm,
                repeatCount = 2,
                customName = appSettings.customCallToneName,
                wavPath = appSettings.customCallTonePath,
                importedPath = appSettings.customCallToneImportedPath,
                importedName = appSettings.customCallToneImportedName
            )
        } else {
            CustomToneConfig(
                isCallTone = false,
                enabled = appSettings.customMessageToneEnabled,
                sourceMode = appSettings.customMessageToneSourceMode,
                presetKey = appSettings.customMessageTonePreset,
                pitchHz = appSettings.customMessageTonePitchHz,
                tempoBpm = appSettings.customMessageToneTempoBpm,
                repeatCount = appSettings.customMessageToneRepeat,
                customName = appSettings.customMessageToneName,
                wavPath = appSettings.customMessageTonePath,
                importedPath = appSettings.customMessageToneImportedPath,
                importedName = appSettings.customMessageToneImportedName
            )
        }
        val currentStaged = if (isCallTone) stagedCallImport else stagedMessageImport
        RingtoneCreatorDialog(
            isCallTone = isCallTone,
            initialConfig = initialCfg,
            stagedImport = currentStaged,
            onImportFromPhone = { launchRingtonePicker(isCallTone) },
            onPreview = onPreviewCustomTone,
            onStopPreview = onStopPreviewTone,
            onResetDefault = {
                if (isCallTone) stagedCallImport = null else stagedMessageImport = null
                onDiscardStagedRingtone(isCallTone)
                onResetCustomRingtone(isCallTone)
                Toast.makeText(
                    context,
                    if (isCallTone) "تمت استعادة نغمة الاتصال الافتراضية" else "تمت استعادة نغمة الرسائل الافتراضية",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onSaveAndEnable = { cfg ->
                if (isCallTone) stagedCallImport = null else stagedMessageImport = null
                onSaveCustomRingtone(cfg)
                Toast.makeText(
                    context,
                    if (isCallTone) "تم حفظ وتفعيل نغمة الاتصال" else "تم حفظ وتفعيل نغمة الرسائل",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismiss = {
                onStopPreviewTone()
                if (isCallTone) stagedCallImport = null else stagedMessageImport = null
                onDiscardStagedRingtone(isCallTone)
                editingRingtoneIsCall = null
            }
        )
    }

    if (showDisableLockDialog) {
        DisableLockConfirmDialog(
            onConfirmDisable = { pass -> onSetLockEnabled(false, pass) },
            onDismiss = { showDisableLockDialog = false }
        )
    }

    if (showChangeCredentialsDialog) {
        ChangeCredentialsDialog(
            securitySettings = securitySettings,
            onChangeCredentials = onChangeCredentials,
            onDismiss = { showChangeCredentialsDialog = false }
        )
    }

    if (showVoskDialog) {
        SettingsVoskModelDialog(
            voskSetupState = voskSetupState,
            onDismiss = { showVoskDialog = false }
        )
    }

    if (showConfirmClearAiDialog) {
        ConfirmClearDataDialog(
            title = "مسح محادثة مساعد سند",
            body = "سيتم حذف رسائل المحادثة المؤقتة مع المساعد الذكي والعودة لبداية نظيفة دون التأثير على الملفات المحفوظة في جهازك.",
            confirmLabel = "مسح المحادثة",
            onConfirm = {
                onClearAiMessages()
                showConfirmClearAiDialog = false
                Toast.makeText(context, "تم مسح سجل المساعد المؤقت", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showConfirmClearAiDialog = false }
        )
    }

    if (showConfirmClearDocsDialog) {
        ConfirmClearDataDialog(
            title = "حذف الوثائق والتصاميم الداخلية",
            body = "سيتم حذف نسخ ملفات PDF وExcel وWord والصور المصممة المحفوظة داخل مساحة التطبيق الداخلية لتوفير المساحة.",
            confirmLabel = "حذف الآن",
            onConfirm = {
                onClearGeneratedDocuments {
                    showConfirmClearDocsDialog = false
                    Toast.makeText(context, "تم تنظيف الملفات المُنشأة بنجاح", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showConfirmClearDocsDialog = false }
        )
    }

    if (showHybridConfigDialog) {
        HybridServerConfigDialog(
            initialServerUrl = appSettings.hybridServerUrl,
            initialClusterCode = appSettings.hybridClusterCode,
            initialPrivateNumber = appSettings.relayPrivateNumber,
            initialPassword = appSettings.relayPassword,
            initialReferenceGateway = relayAuthState.referenceGateway.ifBlank { appSettings.relayReferenceGateway },
            initialFailoverEndpoints = appSettings.relayFailoverEndpoints,
            initialExpectedGatewayIp = appSettings.relayExpectedGatewayIp,
            initialStrictApprovedOnly = appSettings.relayStrictApprovedOnly,
            deviceFingerprint = appSettings.relayClientFingerprint,
            relayStatus = relayAuthState.status,
            authStatusMessage = relayAuthState.statusMessage,
            onSave = { serverUrl, clusterCode, privateNumber, password, referenceGateway, failoverEndpoints, expectedGatewayIp, strictApprovedOnly ->
                onUpdateHybridServerConfig(
                    serverUrl,
                    clusterCode,
                    privateNumber,
                    password,
                    referenceGateway,
                    failoverEndpoints,
                    expectedGatewayIp,
                    strictApprovedOnly
                )
                showHybridConfigDialog = false
                Toast.makeText(context, "تم حفظ بيانات وسيط سند وإرسال طلب التحقق", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showHybridConfigDialog = false }
        )
    }
}

@Composable
private fun HybridServerConfigDialog(
    initialServerUrl: String,
    initialClusterCode: String,
    initialPrivateNumber: String,
    initialPassword: String,
    initialReferenceGateway: String,
    initialFailoverEndpoints: String,
    initialExpectedGatewayIp: String,
    initialStrictApprovedOnly: Boolean,
    deviceFingerprint: String,
    relayStatus: RelayAuthStatus,
    authStatusMessage: String,
    onSave: (String, String, String, String, String, String, String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var serverUrl by remember(initialServerUrl) { mutableStateOf(initialServerUrl) }
    var privateNumber by remember(initialPrivateNumber) { mutableStateOf(initialPrivateNumber) }
    var password by remember(initialPassword) { mutableStateOf(initialPassword) }
    var referenceGateway by remember(initialReferenceGateway) { mutableStateOf(initialReferenceGateway) }
    var failoverEndpoints by remember(initialFailoverEndpoints) { mutableStateOf(initialFailoverEndpoints) }
    var expectedGatewayIp by remember(initialExpectedGatewayIp) { mutableStateOf(initialExpectedGatewayIp) }
    var strictApprovedOnly by remember(initialStrictApprovedOnly) { mutableStateOf(initialStrictApprovedOnly) }
    var clusterCode by remember(initialClusterCode) { mutableStateOf(initialClusterCode) }
    var passwordVisible by remember { mutableStateOf(false) }
    var showQuickLinkDialog by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val applyParsed: (SanadConnectionConfig) -> Unit = { parsed ->
        serverUrl = parsed.normalizedEndpoint
        if (parsed.privateNumber.isNotBlank()) privateNumber = parsed.privateNumber
        if (parsed.password.isNotBlank()) password = parsed.password
        if (parsed.failoverEndpoints.isNotEmpty()) failoverEndpoints = parsed.failoverRawString
        if (parsed.referenceGateway.isNotBlank()) referenceGateway = parsed.referenceGateway
        if (parsed.expectedGatewayIp.isNotBlank()) expectedGatewayIp = parsed.expectedGatewayIp
        if (parsed.clusterCode.isNotBlank()) clusterCode = parsed.clusterCode
        strictApprovedOnly = parsed.strictApprovedRelayOnly
        errorMsg = null
        Toast.makeText(context, context.getString(R.string.sanad_relay_quick_link_applied), Toast.LENGTH_SHORT).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sanad_relay_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "أدخل رابط وسيط سند (sanad://IP:Port أو http(s)://...) والروابط الاحتياطية والرقم الخاص وكلمة المرور للتحقق وتمرير الرسائل والشطرنج والمكالمات عبر الشبكات المعزولة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (authStatusMessage.isNotBlank()) {
                    Text(
                        text = authStatusMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (relayStatus.isTerminalRejection || relayStatus == RelayAuthStatus.AUTH_FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            EmeraldPrimary
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
                OutlinedButton(
                    onClick = {
                        val clip = clipboard.getText()?.text.orEmpty()
                        val parsed = SanadConnectionConfig.parseQuickLinkPayload(clip, deviceFingerprint)
                        if (parsed != null) {
                            applyParsed(parsed)
                        } else {
                            showQuickLinkDialog = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_quick_link_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.sanad_relay_quick_link_action))
                }
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = {
                        serverUrl = it
                        errorMsg = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.sanad_relay_address_label)) },
                    placeholder = { Text(stringResource(R.string.sanad_relay_address_placeholder)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hybrid_server_url_field")
                )
                OutlinedTextField(
                    value = failoverEndpoints,
                    onValueChange = {
                        failoverEndpoints = it
                        errorMsg = null
                    },
                    minLines = 2,
                    maxLines = 4,
                    label = { Text(stringResource(R.string.sanad_relay_failover_label)) },
                    placeholder = { Text(stringResource(R.string.sanad_relay_failover_placeholder)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hybrid_failover_endpoints_field")
                )
                OutlinedTextField(
                    value = privateNumber,
                    onValueChange = {
                        privateNumber = it
                        errorMsg = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.sanad_relay_private_number_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hybrid_private_number_field")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMsg = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.sanad_relay_password_label)) },
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.testTag("hybrid_password_visibility_toggle")
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (passwordVisible) "إخفاء كلمة المرور" else "إظهار كلمة المرور"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hybrid_relay_password_field")
                )
                OutlinedTextField(
                    value = referenceGateway,
                    onValueChange = {
                        referenceGateway = it
                        errorMsg = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.sanad_relay_gateway_label)) },
                    placeholder = { Text("192.168.19.1") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hybrid_gateway_field")
                )
                OutlinedTextField(
                    value = expectedGatewayIp,
                    onValueChange = {
                        expectedGatewayIp = it
                        errorMsg = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.sanad_relay_expected_gateway_label)) },
                    placeholder = { Text("192.168.19.1") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hybrid_expected_gateway_field")
                )
                OutlinedTextField(
                    value = clusterCode,
                    onValueChange = { clusterCode = it },
                    singleLine = true,
                    label = { Text("رمز المجموعة الشبكية الموحد") },
                    placeholder = { Text("SANAD-NET-1") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hybrid_cluster_code_field")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = stringResource(R.string.sanad_relay_strict_approved_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.sanad_relay_strict_approved_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = strictApprovedOnly,
                        onCheckedChange = { strictApprovedOnly = it },
                        modifier = Modifier.testTag("hybrid_strict_approved_switch")
                    )
                }
                if (deviceFingerprint.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = stringResource(R.string.sanad_relay_device_fingerprint_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = deviceFingerprint.take(12) + "…",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedUrl = serverUrl.trim()
                    val urlError = SanadConnectionConfig.validateInput(trimmedUrl)
                    val failoverError = SanadConnectionConfig.validateFailoverList(failoverEndpoints)
                    val trimmedGateway = referenceGateway.trim().substringBefore('/')
                    val expectedGwError = SanadConnectionConfig.validateGatewayIp(expectedGatewayIp)
                    when {
                        urlError != null -> errorMsg = urlError
                        failoverError != null -> errorMsg = failoverError
                        trimmedGateway.isNotEmpty() && !HybridNetworkPolicy.isStrictLocalLanIpv4(trimmedGateway) ->
                            errorMsg = "يرجى إدخال عنوان بوابة محلي صحيح مثل 192.168.19.1"
                        expectedGwError != null -> errorMsg = expectedGwError
                        else -> onSave(
                            trimmedUrl,
                            clusterCode.trim().ifBlank { SanadConnectionConfig.DEFAULT_CLUSTER_CODE },
                            privateNumber.trim(),
                            password.trim(),
                            trimmedGateway,
                            failoverEndpoints.trim(),
                            expectedGatewayIp.trim().substringBefore('/'),
                            strictApprovedOnly
                        )
                    }
                },
                modifier = Modifier.testTag("save_hybrid_config_button")
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )

    if (showQuickLinkDialog) {
        QuickLinkPasteDialog(
            onApply = { parsed ->
                applyParsed(parsed)
                showQuickLinkDialog = false
            },
            onDismiss = { showQuickLinkDialog = false }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    headerTrailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (headerTrailing != null) {
                    headerTrailing()
                }
            }
            content()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onTwoSecondHold: (() -> Unit)? = null,
    testTag: String? = null
) {
    val latestOnTwoSecondHold by rememberUpdatedState(onTwoSecondHold)
    val suppressClickUntilMs = remember { mutableLongStateOf(0L) }

    val holdModifier = if (onTwoSecondHold != null) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                suppressClickUntilMs.longValue = 0L
                val downPos = down.position
                val touchSlop = viewConfiguration.touchSlop
                var cancelledEarly = false

                val timedOut = withTimeoutOrNull(OVERSIGHT_HOLD_DURATION_MS) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val tracked = event.changes.firstOrNull { it.id == down.id }
                        if (tracked == null || !tracked.pressed) {
                            cancelledEarly = true
                            break
                        }
                        val moved = (tracked.position - downPos).getDistance()
                        if (moved > touchSlop || (event.type == PointerEventType.Move && tracked.isConsumed)) {
                            cancelledEarly = true
                            break
                        }
                    }
                } == null

                if (timedOut && !cancelledEarly) {
                    suppressClickUntilMs.longValue = SystemClock.uptimeMillis() + 2_500L
                    latestOnTwoSecondHold?.invoke()
                    while (true) {
                        val endEvent = awaitPointerEvent(PointerEventPass.Initial)
                        endEvent.changes.forEach { if (it.id == down.id) it.consume() }
                        if (endEvent.changes.none { it.id == down.id && it.pressed }) break
                    }
                }
            }
        }
    } else {
        Modifier
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(holdModifier)
            .combinedClickable(
                onClick = {
                    if (SystemClock.uptimeMillis() > suppressClickUntilMs.longValue) {
                        onClick()
                    }
                },
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconTint)
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outline
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun WallpaperPreferenceRow(
    title: String,
    wallpaperId: String,
    customImagePath: String?,
    isDarkMode: Boolean,
    iconTint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = Icons.Rounded.Wallpaper, contentDescription = null, tint = iconTint)
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = wallpaperTitleForId(wallpaperId),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            ChatWallpaperBackground(
                wallpaperId = wallpaperId,
                customImagePath = customImagePath,
                darkTheme = isDarkMode,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun FontSizeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
            selectedLabelColor = EmeraldPrimary
        ),
        modifier = Modifier.testTag(testTag)
    )
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun StorageStatRow(label: String, sizeLabel: String, emphasize: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (emphasize) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Normal,
            color = if (emphasize) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = sizeLabel,
            fontFamily = JetBrainsMonoFontFamily,
            style = if (emphasize) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium,
            color = if (emphasize) EmeraldPrimary else MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun CustomRingtonePreferenceBlock(
    icon: ImageVector,
    title: String,
    sourceMode: String,
    toneName: String,
    importedName: String?,
    hasImportedFile: Boolean,
    details: String,
    pitchHz: Int,
    tempoBpm: Int,
    enabled: Boolean,
    isPreviewing: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onSelectSource: (String) -> Unit,
    onImportFromPhone: () -> Unit,
    onCustomize: () -> Unit,
    onTogglePreview: () -> Unit,
    onResetDefault: () -> Unit,
    switchTestTag: String,
    importTestTag: String,
    customizeTestTag: String,
    previewTestTag: String,
    resetTestTag: String
) {
    val haptic = LocalHapticFeedback.current
    val blockBorderColor by animateColorAsState(
        targetValue = when {
            isPreviewing -> EmeraldPrimary
            enabled -> EmeraldPrimary.copy(alpha = 0.38f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = tween(durationMillis = 200),
        label = "ringtone_block_border"
    )
    val activeSubtitle = when {
        !enabled && hasImportedFile && !importedName.isNullOrBlank() ->
            "افتراضية (النظام) • محفوظة للاستيراد: $importedName"
        !enabled ->
            "افتراضية (نغمة النظام) • جاهزة للتخصيص أو الاستيراد"
        sourceMode == ToneSourceMode.IMPORTED && !importedName.isNullOrBlank() ->
            "مستوردة من الهاتف: $importedName • محفوظة محلياً"
        else ->
            "منشأة محلياً: $toneName ($details)"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f),
        border = BorderStroke(
            width = if (isPreviewing) 1.3.dp else 0.9.dp,
            color = blockBorderColor
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = activeSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (enabled) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onEnabledChange(checked)
                    },
                    modifier = Modifier.testTag(switchTestTag)
                )
            }

            // Quick source switcher: Default vs Generated vs Imported
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = !enabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectSource(ToneSourceMode.DEFAULT)
                    },
                    label = {
                        Text(
                            text = "افتراضية",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                        selectedLabelColor = EmeraldPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = enabled && sourceMode != ToneSourceMode.IMPORTED,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectSource(ToneSourceMode.GENERATED)
                    },
                    label = {
                        Text(
                            text = "منشأة محلياً",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                        selectedLabelColor = EmeraldPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = enabled && sourceMode == ToneSourceMode.IMPORTED,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectSource(ToneSourceMode.IMPORTED)
                    },
                    label = {
                        Text(
                            text = if (hasImportedFile) "مستوردة" else "من الهاتف",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                        selectedLabelColor = EmeraldPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            AnimatedVisibility(
                visible = isPreviewing,
                enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(160))
            ) {
                RingtoneWaveformVisualizer(
                    isPlaying = isPreviewing,
                    pitchHz = pitchHz,
                    tempoBpm = tempoBpm,
                    isImportedMode = sourceMode == ToneSourceMode.IMPORTED
                )
            }

            // Row 1: Import from phone + Customize / Create
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onImportFromPhone()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag(importTestTag)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "استيراد نغمة من الهاتف",
                        color = EmeraldPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCustomize()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag(customizeTestTag)
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إنشاء / تخصيص", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // Row 2: Live Preview / Stop + Restore Default
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePreview()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag(previewTestTag)
                ) {
                    Icon(
                        imageVector = if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (isPreviewing) MaterialTheme.colorScheme.error else EmeraldPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isPreviewing) "إيقاف المعاينة" else "معاينة النغمة",
                        color = if (isPreviewing) MaterialTheme.colorScheme.error else EmeraldPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onResetDefault()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag(resetTestTag)
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("العودة للافتراضي", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

