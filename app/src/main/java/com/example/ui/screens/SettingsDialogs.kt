package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.audio.CustomToneConfig
import com.example.data.audio.ImportedToneFile
import com.example.data.audio.SanadToneSynthesizer
import com.example.data.audio.ToneSourceMode
import com.example.data.audio.VoskModelSetupState
import com.example.data.security.AuthResult
import com.example.data.security.SecurityUiSettings
import com.example.ui.components.RingtoneWaveformVisualizer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToInt

@Composable
fun EditSecurityUsernameDialog(
    currentUsername: String,
    onSaveUsername: (String) -> AuthResult,
    onDismiss: () -> Unit
) {
    var draftUsername by remember(currentUsername) { mutableStateOf(currentUsername) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل اسم المستخدم المحفوظ", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "يبقى اسم المستخدم محفوظاً وتلقائي التعبئة في بوابة الدخول عند القفل أو إعادة التشغيل.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = draftUsername,
                    onValueChange = {
                        draftUsername = it
                        errMsg = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.username_label)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_security_username_input")
                )
                if (!errMsg.isNullOrBlank()) {
                    Text(
                        text = errMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (val res = onSaveUsername(draftUsername)) {
                        AuthResult.Success -> onDismiss()
                        is AuthResult.Error -> errMsg = res.message
                    }
                },
                modifier = Modifier.testTag("save_security_username_button")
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
}

@Composable
fun DisableLockConfirmDialog(
    onConfirmDisable: (String) -> AuthResult,
    onDismiss: () -> Unit
) {
    var confirmPass by remember { mutableStateOf("") }
    var errMsg by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعطيل قفل التطبيق") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "أدخل كلمة المرور الحالية لتعطيل بوابة القفل.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = confirmPass,
                    onValueChange = {
                        confirmPass = it
                        errMsg = null
                    },
                    label = { Text(stringResource(R.string.password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("disable_lock_password_input")
                )
                if (!errMsg.isNullOrBlank()) {
                    Text(
                        text = errMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (val res = onConfirmDisable(confirmPass)) {
                        AuthResult.Success -> onDismiss()
                        is AuthResult.Error -> errMsg = res.message
                    }
                },
                modifier = Modifier.testTag("confirm_disable_lock_button")
            ) {
                Text("تعطيل")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun ChangeCredentialsDialog(
    securitySettings: SecurityUiSettings,
    onChangeCredentials: (String, String, String, String) -> AuthResult,
    onDismiss: () -> Unit
) {
    var currentPass by remember { mutableStateOf("") }
    var newUser by remember(securitySettings.storedUsername) {
        mutableStateOf(securitySettings.storedUsername)
    }
    var newPass by remember { mutableStateOf("") }
    var confirmNewPass by remember { mutableStateOf("") }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_credentials_action)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (securitySettings.hasCredentials) {
                    OutlinedTextField(
                        value = currentPass,
                        onValueChange = {
                            currentPass = it
                            errMsg = null
                        },
                        label = { Text("كلمة المرور الحالية") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("change_current_password_input")
                    )
                }
                OutlinedTextField(
                    value = newUser,
                    onValueChange = {
                        newUser = it
                        errMsg = null
                    },
                    label = { Text(stringResource(R.string.username_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("change_new_username_input")
                )
                OutlinedTextField(
                    value = newPass,
                    onValueChange = {
                        newPass = it
                        errMsg = null
                    },
                    label = { Text("كلمة المرور الجديدة") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("change_new_password_input")
                )
                OutlinedTextField(
                    value = confirmNewPass,
                    onValueChange = {
                        confirmNewPass = it
                        errMsg = null
                    },
                    label = { Text(stringResource(R.string.confirm_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("change_confirm_password_input")
                )
                if (!errMsg.isNullOrBlank()) {
                    Text(
                        text = errMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val res = onChangeCredentials(currentPass, newUser, newPass, confirmNewPass)
                    when (res) {
                        AuthResult.Success -> onDismiss()
                        is AuthResult.Error -> errMsg = res.message
                    }
                },
                modifier = Modifier.testTag("save_new_credentials_button")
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
}

@Composable
fun SettingsVoskModelDialog(
    voskSetupState: VoskModelSetupState,
    @Suppress("UNUSED_PARAMETER") onPickZip: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onPickFolder: () -> Unit = {},
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = EmeraldPrimary
            )
        },
        title = {
            Text("محرك الصوت العربي المدمج", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "تم تضمين وتهيئة محرك تحويل الصوت إلى نص داخل «سند» تلقائياً للعمل بسلاسة ودون الحاجة لأي اتصال بالإنترنت أو تنزيلات إضافية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val statusLabel = when (voskSetupState) {
                    is VoskModelSetupState.Ready ->
                        "الحالة: نشط ومُهيّأ محلياً (${voskSetupState.sizeMb} ميجابايت)."
                    is VoskModelSetupState.Extracting ->
                        "الحالة: جاري استكمال التهيئة التلقائية المدمجة..."
                    else ->
                        "الحالة: مُهيّأ وجاهز للاستخدام الفوري عبر الميكروفون."
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

@Composable
fun ConfirmClearDataDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteSweep,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(body, style = MaterialTheme.typography.bodySmall) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun RingtoneCreatorDialog(
    isCallTone: Boolean,
    initialConfig: CustomToneConfig,
    stagedImport: ImportedToneFile? = null,
    onImportFromPhone: () -> Unit = {},
    onPreview: (CustomToneConfig, () -> Unit) -> Unit,
    onStopPreview: () -> Unit,
    onResetDefault: () -> Unit,
    onSaveAndEnable: (CustomToneConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val presets = remember(isCallTone) { SanadToneSynthesizer.presetsFor(isCallTone) }
    var sourceMode by remember(initialConfig, stagedImport) {
        mutableStateOf(
            if (stagedImport != null) ToneSourceMode.IMPORTED
            else if (initialConfig.sourceMode == ToneSourceMode.IMPORTED && !initialConfig.importedPath.isNullOrBlank()) ToneSourceMode.IMPORTED
            else ToneSourceMode.GENERATED
        )
    }
    var importedPath by remember(initialConfig, stagedImport) {
        mutableStateOf(stagedImport?.localFile?.absolutePath ?: initialConfig.importedPath)
    }
    var importedName by remember(initialConfig, stagedImport) {
        mutableStateOf(stagedImport?.displayName ?: initialConfig.importedName)
    }
    var presetKey by remember(initialConfig) { mutableStateOf(initialConfig.presetKey) }
    var pitchHz by remember(initialConfig) { mutableIntStateOf(initialConfig.pitchHz.coerceIn(330, 1100)) }
    var tempoBpm by remember(initialConfig) { mutableIntStateOf(initialConfig.tempoBpm.coerceIn(70, 180)) }
    var repeatCount by remember(initialConfig) { mutableIntStateOf(initialConfig.repeatCount.coerceIn(1, 3)) }
    var toneName by remember(initialConfig, stagedImport) {
        mutableStateOf(
            stagedImport?.displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                ?: initialConfig.customName.ifBlank {
                    SanadToneSynthesizer.presetLabel(initialConfig.presetKey, isCallTone)
                }
        )
    }
    var isPreviewing by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    val stopActivePreview = {
        if (isPreviewing) {
            onStopPreview()
            isPreviewing = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onStopPreview()
        }
    }

    val canUseImported = !importedPath.isNullOrBlank()
    val canPreviewCurrent = sourceMode != ToneSourceMode.IMPORTED || canUseImported
    val canSaveCurrent = sourceMode != ToneSourceMode.IMPORTED || canUseImported

    val buildDraftConfig = {
        val resolvedName = if (sourceMode == ToneSourceMode.IMPORTED) {
            importedName?.takeIf { it.isNotBlank() } ?: toneName.trim().ifBlank {
                if (isCallTone) "نغمة اتصال مستوردة" else "نغمة رسائل مستوردة"
            }
        } else {
            toneName.trim().ifBlank {
                SanadToneSynthesizer.presetLabel(presetKey, isCallTone)
            }
        }
        CustomToneConfig(
            isCallTone = isCallTone,
            enabled = true,
            sourceMode = sourceMode,
            presetKey = presetKey,
            pitchHz = pitchHz,
            tempoBpm = tempoBpm,
            repeatCount = if (isCallTone) 2 else repeatCount,
            customName = resolvedName,
            wavPath = initialConfig.wavPath,
            importedPath = importedPath,
            importedName = importedName
        )
    }

    AlertDialog(
        onDismissRequest = {
            onStopPreview()
            isPreviewing = false
            onDismiss()
        },
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isCallTone) Icons.Rounded.RingVolume else Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (isCallTone) "تخصيص واستيراد نغمة الاتصال" else "تخصيص واستيراد نغمة الرسائل",
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                ) {
                    Text(
                        text = "حفظ محلي آمن • يعمل 100% بدون إنترنت",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("ringtone_creator_dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Mode switch: Generated locally vs Imported from phone
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = sourceMode == ToneSourceMode.GENERATED,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            stopActivePreview()
                            sourceMode = ToneSourceMode.GENERATED
                        },
                        label = {
                            Text(
                                text = "توليد نغمة محلية",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = if (sourceMode == ToneSourceMode.GENERATED) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                            selectedLabelColor = EmeraldPrimary,
                            selectedLeadingIconColor = EmeraldPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("ringtone_mode_generated")
                    )
                    FilterChip(
                        selected = sourceMode == ToneSourceMode.IMPORTED,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            stopActivePreview()
                            sourceMode = ToneSourceMode.IMPORTED
                        },
                        label = {
                            Text(
                                text = "استيراد من الهاتف",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = if (sourceMode == ToneSourceMode.IMPORTED) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                            selectedLabelColor = EmeraldPrimary,
                            selectedLeadingIconColor = EmeraldPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("ringtone_mode_imported")
                    )
                }

                AnimatedContent(
                    targetState = sourceMode == ToneSourceMode.IMPORTED,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    },
                    label = "ringtone_mode_content"
                ) { isImportedPanel ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isImportedPanel) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (canUseImported) EmeraldPrimary.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(EmeraldPrimary.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AudioFile,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (canUseImported) {
                                            importedName?.takeIf { it.isNotBlank() } ?: "ملف صوتي مستورد"
                                        } else {
                                            "لم يتم اختيار ملف صوتي بعد"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("imported_ringtone_filename")
                                    )
                                    Text(
                                        text = if (canUseImported) {
                                            "منسوخة محلياً داخل التطبيق (MP3/WAV/OGG/M4A) — لن تتأثر إذا نُقل الملف الأصلي"
                                        } else {
                                            "اختر ملفاً صوتياً من ذاكرة الهاتف أو مدير الملفات لمعاينته وتفعيله"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    stopActivePreview()
                                    onImportFromPhone()
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldPrimary.copy(alpha = 0.16f),
                                    contentColor = EmeraldPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("dialog_import_ringtone_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (canUseImported) "اختيار نغمة أخرى من الهاتف" else "استيراد نغمة من الهاتف",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = toneName,
                        onValueChange = { toneName = it },
                        singleLine = true,
                        label = { Text("اسم النغمة") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = EmeraldPrimary
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ringtone_name_input")
                    )

                    Text(
                        text = "اختر النمط الإيقاعي",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        presets.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { preset ->
                                    val selected = preset.key == presetKey
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) {
                                            EmeraldPrimary.copy(alpha = 0.16f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                        },
                                        border = BorderStroke(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) {
                                                EmeraldPrimary
                                            } else {
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                            }
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                stopActivePreview()
                                                val oldDefaultLabel = SanadToneSynthesizer.presetLabel(presetKey, isCallTone)
                                                presetKey = preset.key
                                                pitchHz = preset.defaultPitchHz
                                                tempoBpm = preset.defaultTempoBpm
                                                if (toneName.isBlank() || toneName == oldDefaultLabel) {
                                                    toneName = preset.labelAr
                                                }
                                            }
                                            .testTag("ringtone_preset_${preset.key}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = EmeraldPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Text(
                                                text = preset.labelAr,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) EmeraldPrimary else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // Pitch control
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "طبقة الصوت (التردد)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "$pitchHz Hz",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldPrimary
                                )
                            }
                            Slider(
                                value = pitchHz.toFloat(),
                                onValueChange = {
                                    stopActivePreview()
                                    pitchHz = it.roundToInt().coerceIn(330, 1100)
                                },
                                valueRange = 330f..1100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = EmeraldPrimary,
                                    activeTrackColor = EmeraldPrimary
                                ),
                                modifier = Modifier.testTag("ringtone_pitch_slider")
                            )
                        }
                    }

                    // Tempo control
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "سرعة الإيقاع",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "$tempoBpm BPM",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldPrimary
                                )
                            }
                            Slider(
                                value = tempoBpm.toFloat(),
                                onValueChange = {
                                    stopActivePreview()
                                    tempoBpm = it.roundToInt().coerceIn(70, 180)
                                },
                                valueRange = 70f..180f,
                                colors = SliderDefaults.colors(
                                    thumbColor = EmeraldPrimary,
                                    activeTrackColor = EmeraldPrimary
                                ),
                                modifier = Modifier.testTag("ringtone_tempo_slider")
                            )
                        }
                    }

                    if (!isCallTone) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "عدد النبضات عند وصول رسالة",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(1 to "مرة واحدة", 2 to "مرتان", 3 to "3 مرات").forEach { (count, label) ->
                                    FilterChip(
                                        selected = repeatCount == count,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            stopActivePreview()
                                            repeatCount = count
                                        },
                                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                                            selectedLabelColor = EmeraldPrimary
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("ringtone_repeat_$count")
                                    )
                                }
                            }
                        }
                    }
                }
                }
                }

                RingtoneWaveformVisualizer(
                    isPlaying = isPreviewing,
                    pitchHz = pitchHz,
                    tempoBpm = tempoBpm,
                    isImportedMode = sourceMode == ToneSourceMode.IMPORTED
                )

                // Live Preview / Listen Button
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (isPreviewing) {
                            onStopPreview()
                            isPreviewing = false
                        } else if (canPreviewCurrent) {
                            isPreviewing = true
                            onPreview(buildDraftConfig()) {
                                isPreviewing = false
                            }
                        }
                    },
                    enabled = canPreviewCurrent,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (canPreviewCurrent) EmeraldPrimary.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("ringtone_preview_button")
                ) {
                    Icon(
                        imageVector = if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (!canPreviewCurrent) MaterialTheme.colorScheme.outline
                        else if (isPreviewing) MaterialTheme.colorScheme.error else EmeraldPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isPreviewing) "إيقاف المعاينة الصوتية" else "معاينة واستماع للنغمة الآن",
                        color = if (!canPreviewCurrent) MaterialTheme.colorScheme.outline
                        else if (isPreviewing) MaterialTheme.colorScheme.error else EmeraldPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onStopPreview()
                        isPreviewing = false
                        onResetDefault()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("ringtone_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("استعادة النغمة الافتراضية")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStopPreview()
                    isPreviewing = false
                    onSaveAndEnable(buildDraftConfig())
                    onDismiss()
                },
                enabled = canSaveCurrent,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ringtone_save_button")
            ) {
                Text("حفظ وتفعيل", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onStopPreview()
                    isPreviewing = false
                    onDismiss()
                },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

