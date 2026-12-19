package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.network.SanadConnectionConfig
import com.example.ui.components.AuthGateResponsiveScaffold
import com.example.ui.theme.EmeraldPrimary

@Composable
fun OrganizationPolicyScreen(
    isDarkTheme: Boolean,
    onAccept: () -> Unit,
    initialRelayUrl: String = "",
    initialPrivateNumber: String = "",
    initialRelayPassword: String = "",
    initialFailoverEndpoints: String = "",
    initialExpectedGatewayIp: String = "",
    initialStrictApprovedOnly: Boolean = true,
    onSaveRelayConfig: (
        serverUrl: String,
        privateNumber: String,
        password: String,
        failoverEndpoints: String,
        expectedGatewayIp: String,
        strictApprovedRelayOnly: Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var relayUrl by remember(initialRelayUrl) { mutableStateOf(initialRelayUrl) }
    var privateNumber by remember(initialPrivateNumber) { mutableStateOf(initialPrivateNumber) }
    var relayPassword by remember(initialRelayPassword) { mutableStateOf(initialRelayPassword) }
    var failoverEndpoints by remember(initialFailoverEndpoints) { mutableStateOf(initialFailoverEndpoints) }
    var expectedGatewayIp by remember(initialExpectedGatewayIp) { mutableStateOf(initialExpectedGatewayIp) }
    var strictApprovedOnly by remember(initialStrictApprovedOnly) { mutableStateOf(initialStrictApprovedOnly) }
    var showAdvanced by remember {
        mutableStateOf(initialFailoverEndpoints.isNotBlank() || initialExpectedGatewayIp.isNotBlank())
    }
    var showQuickLinkDialog by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val applyParsedQuickLink: (SanadConnectionConfig) -> Unit = { parsed ->
        relayUrl = parsed.normalizedEndpoint
        if (parsed.privateNumber.isNotBlank()) privateNumber = parsed.privateNumber
        if (parsed.password.isNotBlank()) relayPassword = parsed.password
        if (parsed.failoverEndpoints.isNotEmpty()) {
            failoverEndpoints = parsed.failoverRawString
            showAdvanced = true
        }
        val gw = parsed.expectedGatewayIp.ifBlank { parsed.referenceGateway }
        if (gw.isNotBlank()) {
            expectedGatewayIp = gw
            showAdvanced = true
        }
        strictApprovedOnly = parsed.strictApprovedRelayOnly
        validationError = null
        Toast.makeText(context, context.getString(R.string.sanad_relay_quick_link_applied), Toast.LENGTH_SHORT).show()
    }

    AuthGateResponsiveScaffold(
        isDarkTheme = isDarkTheme,
        stepBadge = "الخطوة 1 من 2 • السياسة والربط الشبكي",
        subtitleTitle = stringResource(R.string.org_policy_title),
        subtitleBody = "يضع تطبيق «سند» خصوصيتك واستقلالية بياناتك في المقام الأول؛ يمكنك مراجعة ضوابط التشغيل وإدخال بيانات وسيط سند إن وُجدت:",
        emblemIcon = Icons.Rounded.Policy,
        testTag = "organization_policy_screen",
        modifier = modifier
    ) {
        PolicyPointItem(
            icon = Icons.Rounded.Wifi,
            title = "تشغيل محلي معزول + وضع هجين منظم",
            body = "تنتقل مراسلاتك على الشبكة المحلية بدون إنترنت وبفصل تام عن أي مسار خارجي، مع دعم اختياري للربط عبر وسيط سند عند إضافته."
        )
        PolicyPointItem(
            icon = Icons.Rounded.Devices,
            title = "تواصل مباشر بين الأجهزة",
            body = "تعمل المحادثات والرسائل الصوتية والملفات والمكالمات والشطرنج مباشرة بين أطراف المحادثة في شبكتك أو عبر الوسيط."
        )
        PolicyPointItem(
            icon = Icons.Rounded.PrivacyTip,
            title = "خصوصية الجهاز والعنوان والتخزين",
            body = "تظل بياناتك وسجلاتك داخل جهازك مع إخفاء العنوان الشبكي في الواجهة العامة ودعم بوابة الدخول والقفل التلقائي."
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.9.dp, EmeraldPrimary.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.sanad_relay_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = stringResource(R.string.sanad_relay_card_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = {
                        val clip = clipboard.getText()?.text.orEmpty()
                        val parsed = SanadConnectionConfig.parseQuickLinkPayload(clip)
                        if (parsed != null) {
                            applyParsedQuickLink(parsed)
                        } else {
                            showQuickLinkDialog = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("first_run_quick_link_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.sanad_relay_quick_link_action),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedTextField(
                    value = relayUrl,
                    onValueChange = {
                        relayUrl = it
                        validationError = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.sanad_relay_address_label)) },
                    placeholder = { Text(stringResource(R.string.sanad_relay_address_placeholder)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("first_run_relay_url_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = privateNumber,
                        onValueChange = {
                            privateNumber = it
                            validationError = null
                        },
                        singleLine = true,
                        label = { Text(stringResource(R.string.sanad_relay_private_number_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("first_run_private_number_input")
                    )
                    OutlinedTextField(
                        value = relayPassword,
                        onValueChange = {
                            relayPassword = it
                            validationError = null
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
                                modifier = Modifier.testTag("first_run_relay_password_toggle")
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (passwordVisible) "إخفاء كلمة المرور" else "إظهار كلمة المرور"
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("first_run_relay_password_input")
                    )
                }

                TextButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier
                        .align(Alignment.Start)
                        .height(48.dp)
                        .testTag("first_run_relay_advanced_toggle")
                ) {
                    Icon(
                        imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.sanad_relay_advanced_toggle))
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = failoverEndpoints,
                            onValueChange = {
                                failoverEndpoints = it
                                validationError = null
                            },
                            minLines = 2,
                            maxLines = 4,
                            label = { Text(stringResource(R.string.sanad_relay_failover_label)) },
                            placeholder = { Text(stringResource(R.string.sanad_relay_failover_placeholder)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("first_run_failover_endpoints_input")
                        )
                        OutlinedTextField(
                            value = expectedGatewayIp,
                            onValueChange = {
                                expectedGatewayIp = it
                                validationError = null
                            },
                            singleLine = true,
                            label = { Text(stringResource(R.string.sanad_relay_expected_gateway_label)) },
                            placeholder = { Text("192.168.19.1") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("first_run_expected_gateway_input")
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
                                modifier = Modifier.testTag("first_run_strict_approved_switch")
                            )
                        }
                    }
                }

                if (!validationError.isNullOrBlank()) {
                    Text(
                        text = validationError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = {
                val urlErr = SanadConnectionConfig.validateInput(relayUrl)
                val failoverErr = SanadConnectionConfig.validateFailoverList(failoverEndpoints)
                val gwErr = SanadConnectionConfig.validateGatewayIp(expectedGatewayIp)
                when {
                    urlErr != null -> {
                        validationError = urlErr
                        return@Button
                    }
                    failoverErr != null -> {
                        validationError = failoverErr
                        return@Button
                    }
                    gwErr != null -> {
                        validationError = gwErr
                        return@Button
                    }
                }
                if (relayUrl.isNotBlank() || privateNumber.isNotBlank() || relayPassword.isNotBlank() ||
                    failoverEndpoints.isNotBlank() || expectedGatewayIp.isNotBlank()
                ) {
                    onSaveRelayConfig(
                        relayUrl.trim(),
                        privateNumber.trim(),
                        relayPassword.trim(),
                        failoverEndpoints.trim(),
                        expectedGatewayIp.trim(),
                        strictApprovedOnly
                    )
                }
                onAccept()
            },
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = EmeraldPrimary,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("accept_org_policy_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.org_policy_accept_action),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (showQuickLinkDialog) {
        QuickLinkPasteDialog(
            onApply = { parsed ->
                applyParsedQuickLink(parsed)
                showQuickLinkDialog = false
            },
            onDismiss = { showQuickLinkDialog = false }
        )
    }
}

@Composable
internal fun QuickLinkPasteDialog(
    onApply: (SanadConnectionConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var rawText by remember { mutableStateOf(clipboard.getText()?.text.orEmpty()) }
    var parseError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.QrCodeScanner,
                contentDescription = null,
                tint = EmeraldPrimary
            )
        },
        title = {
            Text(
                text = stringResource(R.string.sanad_relay_quick_link_dialog_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.sanad_relay_quick_link_dialog_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = rawText,
                    onValueChange = {
                        rawText = it
                        parseError = null
                    },
                    minLines = 3,
                    maxLines = 6,
                    placeholder = { Text("sanad://192.168.19.1:45465?num=101&pass=…") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_link_payload_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isBlank()) {
                                parseError = context.getString(R.string.sanad_relay_clipboard_empty)
                            } else {
                                rawText = clip
                                parseError = null
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("quick_link_paste_clipboard_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("لصق")
                    }
                    OutlinedButton(
                        onClick = {
                            val scanIntent = Intent("com.google.zxing.client.android.SCAN").apply {
                                putExtra("SCAN_MODE", "QR_CODE_MODE")
                            }
                            if (scanIntent.resolveActivity(context.packageManager) != null) {
                                runCatching { context.startActivity(scanIntent) }
                            } else {
                                Toast.makeText(
                                    context,
                                    "استخدم كاميرا الهاتف لمسح رمز QR ثم الصق النص هنا.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("quick_link_open_scanner_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مسح QR")
                    }
                }
                if (!parseError.isNullOrBlank()) {
                    Text(
                        text = parseError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = SanadConnectionConfig.parseQuickLinkPayload(rawText)
                    if (parsed == null) {
                        parseError = context.getString(R.string.sanad_relay_quick_link_invalid)
                    } else {
                        onApply(parsed)
                    }
                },
                modifier = Modifier.testTag("quick_link_apply_button")
            ) {
                Text(stringResource(R.string.sanad_relay_quick_link_apply))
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
fun OrganizationPolicyDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.PrivacyTip,
                contentDescription = null,
                tint = EmeraldPrimary
            )
        },
        title = {
            Text(
                text = stringResource(R.string.org_policy_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PolicyPointItem(
                    icon = Icons.Rounded.Wifi,
                    title = "فصل المسار المحلي عن الإنترنت",
                    body = "الشبكة المحلية تعمل بدون إنترنت ومعزولة تماماً عن المسار الخارجي."
                )
                PolicyPointItem(
                    icon = Icons.Rounded.Devices,
                    title = "تواصل مباشر ومستقل",
                    body = "تعمل الرسائل والملفات والمكالمات مباشرة عبر شبكتك المحلية أو المسار الهجين المفعّل."
                )
                PolicyPointItem(
                    icon = Icons.Rounded.PrivacyTip,
                    title = "خصوصية الهوية والعنوان",
                    body = "تظل بياناتك داخل جهازك مع إخفاء عنوان IP عند المرسلين ودعم البصمة وكلمة المرور."
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("حسناً")
            }
        }
    )
}

@Composable
private fun PolicyPointItem(
    icon: ImageVector,
    title: String,
    body: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(EmeraldPrimary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
