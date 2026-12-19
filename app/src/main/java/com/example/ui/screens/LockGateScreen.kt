package com.example.ui.screens

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.data.security.AppLockState
import com.example.data.security.AuthResult
import com.example.ui.components.AuthGateResponsiveScaffold
import com.example.ui.theme.EmeraldPrimary
import kotlinx.coroutines.delay

@Composable
fun LockGateScreen(
    lockState: AppLockState,
    isDarkTheme: Boolean,
    storedUsername: String = "",
    isBiometricEnabled: Boolean = false,
    onSetupCredentials: (username: String, password: String, confirmPassword: String) -> AuthResult,
    onVerifyAndUnlock: (username: String, password: String) -> AuthResult,
    onBiometricUnlock: () -> AuthResult = { AuthResult.Error("التحقق بالبصمة غير مفعّل") },
    modifier: Modifier = Modifier
) {
    val isSetupMode = lockState == AppLockState.NEEDS_SETUP
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val fragmentActivity = context as? FragmentActivity

    var username by rememberSaveable(isSetupMode, storedUsername) {
        mutableStateOf(if (!isSetupMode && storedUsername.isNotBlank()) storedUsername else "")
    }
    var password by rememberSaveable(isSetupMode) { mutableStateOf("") }
    var confirmPassword by rememberSaveable(isSetupMode) { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lockoutSeconds by remember { mutableIntStateOf(0) }
    var autoPromptedThisLock by remember(lockState) { mutableStateOf(false) }

    LaunchedEffect(isSetupMode, storedUsername) {
        if (!isSetupMode && username.isBlank() && storedUsername.isNotBlank()) {
            username = storedUsername
        }
    }

    val canUseBiometric = remember(context) {
        runCatching {
            BiometricManager.from(context).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            ) == BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)
    }
    val biometricReady = !isSetupMode &&
        isBiometricEnabled &&
        canUseBiometric &&
        fragmentActivity != null &&
        lockoutSeconds == 0

    val triggerBiometricPrompt: () -> Unit = {
        val host = fragmentActivity
        if (host != null && biometricReady) {
            val executor = ContextCompat.getMainExecutor(context)
            val prompt = BiometricPrompt(
                host,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        when (val unlockRes = onBiometricUnlock()) {
                            AuthResult.Success -> {
                                errorMessage = null
                                password = ""
                                confirmPassword = ""
                                lockoutSeconds = 0
                            }
                            is AuthResult.Error -> {
                                errorMessage = unlockRes.message
                                if (unlockRes.lockoutSecondsRemaining > 0) {
                                    lockoutSeconds = unlockRes.lockoutSecondsRemaining
                                }
                            }
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        val isUserDismiss = errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                            errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.ERROR_CANCELED
                        if (!isUserDismiss) {
                            errorMessage = errString.toString().ifBlank {
                                "تعذر التحقق بالبصمة، يمكنك الدخول بكلمة المرور."
                            }
                        }
                    }

                    override fun onAuthenticationFailed() {
                        errorMessage = "لم تتطابق البصمة، حاول مرة أخرى أو استخدم كلمة المرور."
                    }
                }
            )
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("فتح تطبيق سند")
                .setSubtitle("تحقق عبر بصمة الإصبع أو الوجه للدخول الآمن")
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                .setNegativeButtonText("استخدام كلمة المرور")
                .build()
            runCatching {
                prompt.authenticate(promptInfo)
            }.onFailure {
                errorMessage = "تعذر تشغيل نافذة البصمة، استخدم كلمة المرور."
            }
        }
    }

    LaunchedEffect(lockState, biometricReady) {
        if (lockState == AppLockState.LOCKED && biometricReady && !autoPromptedThisLock) {
            autoPromptedThisLock = true
            delay(180L)
            triggerBiometricPrompt()
        }
    }

    LaunchedEffect(lockoutSeconds) {
        if (lockoutSeconds > 0) {
            delay(1_000L)
            lockoutSeconds = (lockoutSeconds - 1).coerceAtLeast(0)
            errorMessage = if (lockoutSeconds == 0) {
                null
            } else {
                "تم تقييد المحاولات مؤقتاً لأسباب أمنية. انتظر $lockoutSeconds ثانية."
            }
        }
    }

    val submitAction: () -> Unit = {
        focusManager.clearFocus()
        val result = if (isSetupMode) {
            onSetupCredentials(username, password, confirmPassword)
        } else {
            onVerifyAndUnlock(username, password)
        }
        when (result) {
            AuthResult.Success -> {
                errorMessage = null
                password = ""
                confirmPassword = ""
                lockoutSeconds = 0
            }
            is AuthResult.Error -> {
                errorMessage = result.message
                if (result.lockoutSecondsRemaining > 0) {
                    lockoutSeconds = result.lockoutSecondsRemaining
                }
            }
        }
    }

    AuthGateResponsiveScaffold(
        isDarkTheme = isDarkTheme,
        stepBadge = if (isSetupMode) {
            "الخطوة 2 من 2 • تأمين سند"
        } else {
            "بوابة التحقق الآمنة • سند"
        },
        subtitleTitle = if (isSetupMode) {
            stringResource(R.string.lock_gate_setup_title)
        } else {
            stringResource(R.string.lock_gate_login_title)
        },
        subtitleBody = if (isSetupMode) {
            stringResource(R.string.lock_gate_setup_subtitle)
        } else {
            stringResource(R.string.lock_gate_login_subtitle)
        },
        emblemIcon = if (isSetupMode) Icons.Rounded.Shield else Icons.Rounded.Lock,
        testTag = "lock_gate_screen",
        modifier = modifier,
        footerNotice = "تعمل بياناتك وإعداداتك محلياً بالكامل ولا تغادر جهازك."
    ) {
        OutlinedTextField(
            value = username,
            onValueChange = {
                username = it
                if (lockoutSeconds == 0) errorMessage = null
            },
            label = { Text(stringResource(R.string.username_label)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) }
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("lock_username_input")
        )

        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                if (lockoutSeconds == 0) errorMessage = null
            },
            label = { Text(stringResource(R.string.password_label)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            trailingIcon = {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (passwordVisible) "إخفاء كلمة المرور" else "إظهار كلمة المرور"
                    )
                }
            },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = if (isSetupMode) ImeAction.Next else ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                onDone = { submitAction() }
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("lock_password_input")
        )

        if (isSetupMode) {
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    if (lockoutSeconds == 0) errorMessage = null
                },
                label = { Text(stringResource(R.string.confirm_password_label)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { confirmVisible = !confirmVisible },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (confirmVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (confirmVisible) "إخفاء التأكيد" else "إظهار التأكيد"
                        )
                    }
                },
                visualTransformation = if (confirmVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { submitAction() }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lock_confirm_password_input")
            )
        }

        AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        Button(
            onClick = submitAction,
            enabled = lockoutSeconds == 0,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = EmeraldPrimary,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("lock_submit_button")
        ) {
            Icon(
                imageVector = if (isSetupMode) Icons.Rounded.VerifiedUser else Icons.Rounded.Lock,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isSetupMode) {
                    stringResource(R.string.create_lock_action)
                } else {
                    stringResource(R.string.unlock_app_action)
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        if (biometricReady) {
            OutlinedButton(
                onClick = triggerBiometricPrompt,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("lock_biometric_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = "الفتح بالبصمة",
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "الفتح بالبصمة / الوجه",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = EmeraldPrimary
                )
            }
        }
    }
}
