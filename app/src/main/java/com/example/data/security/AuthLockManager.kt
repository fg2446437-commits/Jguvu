package com.example.data.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class AutoLockMode(val id: String, val timeoutMs: Long) {
    IMMEDIATE("immediate", 0L),
    ONE_MINUTE("one_minute", 60_000L),
    OFF("off", -1L);

    companion object {
        fun fromId(id: String?): AutoLockMode {
            return entries.firstOrNull { it.id == id } ?: IMMEDIATE
        }
    }
}

enum class AppLockState {
    NEEDS_SETUP,
    LOCKED,
    UNLOCKED
}

data class SecurityUiSettings(
    val hasCredentials: Boolean,
    val storedUsername: String,
    val isLockEnabled: Boolean,
    val autoLockMode: AutoLockMode,
    val isBiometricEnabled: Boolean = false
)

sealed class AuthResult {
    data object Success : AuthResult()
    data class Error(val message: String, val lockoutSecondsRemaining: Int = 0) : AuthResult()
}

class AuthLockManager(
    private val vault: SecureStorageBackend
) {
    private val random = SecureRandom()

    @Volatile
    private var lastBackgroundedAtMillis: Long = 0L

    @Volatile
    private var suppressNextBackgroundLock: Boolean = false

    private val _isPickingMedia = MutableStateFlow(false)
    val isPickingMedia: StateFlow<Boolean> = _isPickingMedia.asStateFlow()

    private val _lockState = MutableStateFlow(computeInitialState())
    val lockState: StateFlow<AppLockState> = _lockState.asStateFlow()

    private val _securitySettings = MutableStateFlow(readSettingsSnapshot())
    val securitySettings: StateFlow<SecurityUiSettings> = _securitySettings.asStateFlow()

    fun isLocked(): Boolean = _lockState.value != AppLockState.UNLOCKED

    fun suppressNextAutoLock() {
        suppressNextBackgroundLock = true
        val until = System.currentTimeMillis() + EXTERNAL_INTENT_SUPPRESS_WINDOW_MS
        vault.putString(KEY_MEDIA_PICK_SUPPRESS_UNTIL, until.toString())
    }

    fun startMediaPick() {
        _isPickingMedia.value = true
        suppressNextBackgroundLock = true
        val until = System.currentTimeMillis() + MEDIA_PICK_SUPPRESS_WINDOW_MS
        vault.putString(KEY_MEDIA_PICK_SUPPRESS_UNTIL, until.toString())
    }

    fun finishMediaPick() {
        _isPickingMedia.value = false
        suppressNextBackgroundLock = false
        lastBackgroundedAtMillis = 0L
        vault.remove(KEY_MEDIA_PICK_SUPPRESS_UNTIL)
    }

    fun clearAutoLockSuppression() {
        finishMediaPick()
    }

    private fun isMediaPickSuppressionActive(now: Long = System.currentTimeMillis()): Boolean {
        if (_isPickingMedia.value || suppressNextBackgroundLock) return true
        val until = vault.getString(KEY_MEDIA_PICK_SUPPRESS_UNTIL)?.toLongOrNull() ?: 0L
        if (now < until) return true
        if (until > 0L) {
            vault.remove(KEY_MEDIA_PICK_SUPPRESS_UNTIL)
        }
        return false
    }

    private fun computeInitialState(): AppLockState {
        val lockEnabled = readLockEnabled()
        if (!lockEnabled) return AppLockState.UNLOCKED
        if (!hasStoredCredentials()) return AppLockState.NEEDS_SETUP
        val until = vault.getString(KEY_MEDIA_PICK_SUPPRESS_UNTIL)?.toLongOrNull() ?: 0L
        if (System.currentTimeMillis() < until) {
            return AppLockState.UNLOCKED
        }
        return AppLockState.LOCKED
    }

    private fun hasStoredCredentials(): Boolean {
        return vault.contains(KEY_USERNAME) &&
            vault.contains(KEY_SALT) &&
            vault.contains(KEY_PASSWORD_HASH)
    }

    private fun readLockEnabled(): Boolean {
        return vault.getString(KEY_LOCK_ENABLED)?.toBooleanStrictOrNull() ?: true
    }

    private fun readAutoLockMode(): AutoLockMode {
        return AutoLockMode.fromId(vault.getString(KEY_AUTO_LOCK_MODE))
    }

    private fun readBiometricEnabled(): Boolean {
        return vault.getString(KEY_BIOMETRIC_ENABLED)?.toBooleanStrictOrNull() ?: false
    }

    private fun readSettingsSnapshot(): SecurityUiSettings {
        return SecurityUiSettings(
            hasCredentials = hasStoredCredentials(),
            storedUsername = vault.getString(KEY_USERNAME).orEmpty(),
            isLockEnabled = readLockEnabled(),
            autoLockMode = readAutoLockMode(),
            isBiometricEnabled = readBiometricEnabled()
        )
    }

    private fun refreshSettings() {
        _securitySettings.value = readSettingsSnapshot()
    }

    fun setupCredentials(
        username: String,
        password: String,
        confirmPassword: String
    ): AuthResult {
        val cleanUser = username.trim()
        if (cleanUser.length < 2) {
            return AuthResult.Error("يرجى إدخال اسم مستخدم مكوّن من حرفين على الأقل.")
        }
        if (password.length < 4) {
            return AuthResult.Error("يجب أن تتكوّن كلمة المرور من 4 أحرف أو أرقام على الأقل.")
        }
        if (password != confirmPassword) {
            return AuthResult.Error("كلمتا المرور غير متطابقتين.")
        }

        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val chars = password.toCharArray()
        val hash = pbkdf2Sha256(chars, salt, PBKDF2_ITERATIONS, HASH_BYTES * 8)
        Arrays.fill(chars, '\u0000')

        vault.putString(KEY_USERNAME, cleanUser)
        vault.putBytes(KEY_SALT, salt)
        vault.putBytes(KEY_PASSWORD_HASH, hash)
        vault.putString(KEY_LOCK_ENABLED, "true")
        if (!vault.contains(KEY_AUTO_LOCK_MODE)) {
            vault.putString(KEY_AUTO_LOCK_MODE, AutoLockMode.IMMEDIATE.id)
        }
        resetFailedAttempts()
        lastBackgroundedAtMillis = 0L
        refreshSettings()
        _lockState.value = AppLockState.UNLOCKED
        return AuthResult.Success
    }

    fun verifyAndUnlock(username: String, password: String): AuthResult {
        val now = System.currentTimeMillis()
        val lockoutUntil = vault.getString(KEY_LOCKOUT_UNTIL)?.toLongOrNull() ?: 0L
        if (now < lockoutUntil) {
            val remaining = ((lockoutUntil - now + 999L) / 1000L).toInt().coerceAtLeast(1)
            return AuthResult.Error(
                message = "تم تقييد المحاولات مؤقتاً لأسباب أمنية. انتظر $remaining ثانية.",
                lockoutSecondsRemaining = remaining
            )
        }

        val storedUser = vault.getString(KEY_USERNAME).orEmpty()
        val salt = vault.getBytes(KEY_SALT)
        val storedHash = vault.getBytes(KEY_PASSWORD_HASH)
        if (storedUser.isEmpty() || salt == null || storedHash == null) {
            _lockState.value = AppLockState.NEEDS_SETUP
            return AuthResult.Error("لم يتم إعداد بيانات الدخول بعد.")
        }

        val cleanUser = username.trim().ifBlank { storedUser }
        if (password.isEmpty()) {
            return AuthResult.Error("يرجى إدخال كلمة المرور.")
        }

        val chars = password.toCharArray()
        val candidateHash = pbkdf2Sha256(chars, salt, PBKDF2_ITERATIONS, storedHash.size * 8)
        Arrays.fill(chars, '\u0000')

        val userMatches = cleanUser.equals(storedUser, ignoreCase = true)
        val passwordMatches = MessageDigest.isEqual(candidateHash, storedHash)

        if (userMatches && passwordMatches) {
            resetFailedAttempts()
            lastBackgroundedAtMillis = 0L
            _lockState.value = AppLockState.UNLOCKED
            return AuthResult.Success
        }

        val fails = (vault.getString(KEY_FAILED_ATTEMPTS)?.toIntOrNull() ?: 0) + 1
        vault.putString(KEY_FAILED_ATTEMPTS, fails.toString())
        if (fails >= MAX_FAILED_ATTEMPTS) {
            val until = now + LOCKOUT_DURATION_MS
            vault.putString(KEY_LOCKOUT_UNTIL, until.toString())
            vault.putString(KEY_FAILED_ATTEMPTS, "0")
            val secs = (LOCKOUT_DURATION_MS / 1000L).toInt()
            return AuthResult.Error(
                message = "محاولات دخول خاطئة متكررة. تم تفعيل الانتظار لمدة $secs ثانية.",
                lockoutSecondsRemaining = secs
            )
        }

        return AuthResult.Error("اسم المستخدم أو كلمة المرور غير صحيحة.")
    }

    fun updateUsername(newUsername: String): AuthResult {
        val clean = newUsername.trim()
        if (clean.length < 2) {
            return AuthResult.Error("يجب أن يتكون اسم المستخدم من حرفين على الأقل.")
        }
        vault.putString(KEY_USERNAME, clean)
        refreshSettings()
        return AuthResult.Success
    }

    fun setBiometricEnabled(enabled: Boolean) {
        vault.putString(KEY_BIOMETRIC_ENABLED, enabled.toString())
        refreshSettings()
    }

    fun unlockWithBiometric(): AuthResult {
        val now = System.currentTimeMillis()
        val lockoutUntil = vault.getString(KEY_LOCKOUT_UNTIL)?.toLongOrNull() ?: 0L
        if (now < lockoutUntil) {
            val remaining = ((lockoutUntil - now + 999L) / 1000L).toInt().coerceAtLeast(1)
            return AuthResult.Error(
                message = "تم تقييد المحاولات مؤقتاً لأسباب أمنية. انتظر $remaining ثانية.",
                lockoutSecondsRemaining = remaining
            )
        }
        if (!hasStoredCredentials()) {
            _lockState.value = AppLockState.NEEDS_SETUP
            return AuthResult.Error("لم يتم إعداد بيانات الدخول بعد.")
        }
        if (!readBiometricEnabled()) {
            return AuthResult.Error("الفتح بالبصمة غير مفعّل في الإعدادات.")
        }
        resetFailedAttempts()
        lastBackgroundedAtMillis = 0L
        _lockState.value = AppLockState.UNLOCKED
        return AuthResult.Success
    }

    fun changeCredentials(
        currentPassword: String,
        newUsername: String,
        newPassword: String,
        confirmNewPassword: String
    ): AuthResult {
        if (hasStoredCredentials() && !verifyCurrentPassword(currentPassword)) {
            return AuthResult.Error("كلمة المرور الحالية غير صحيحة.")
        }
        return setupCredentials(newUsername, newPassword, confirmNewPassword)
    }

    fun setLockEnabled(enabled: Boolean, currentPassword: String = ""): AuthResult {
        if (enabled) {
            vault.putString(KEY_LOCK_ENABLED, "true")
            refreshSettings()
            if (!hasStoredCredentials()) {
                _lockState.value = AppLockState.NEEDS_SETUP
            }
            return AuthResult.Success
        }

        if (hasStoredCredentials() && !verifyCurrentPassword(currentPassword)) {
            return AuthResult.Error("أدخل كلمة المرور الحالية لتعطيل قفل التطبيق.")
        }
        vault.putString(KEY_LOCK_ENABLED, "false")
        lastBackgroundedAtMillis = 0L
        refreshSettings()
        _lockState.value = AppLockState.UNLOCKED
        return AuthResult.Success
    }

    fun setAutoLockMode(mode: AutoLockMode) {
        vault.putString(KEY_AUTO_LOCK_MODE, mode.id)
        refreshSettings()
    }

    fun lockNow() {
        finishMediaPick()
        if (!hasStoredCredentials()) {
            vault.putString(KEY_LOCK_ENABLED, "true")
            refreshSettings()
            _lockState.value = AppLockState.NEEDS_SETUP
            return
        }
        vault.putString(KEY_LOCK_ENABLED, "true")
        refreshSettings()
        _lockState.value = AppLockState.LOCKED
    }

    fun onAppBackgrounded() {
        if (isMediaPickSuppressionActive()) {
            return
        }
        if (!readLockEnabled() || !hasStoredCredentials()) return
        val mode = readAutoLockMode()
        lastBackgroundedAtMillis = System.currentTimeMillis()
        if (mode == AutoLockMode.IMMEDIATE && _lockState.value == AppLockState.UNLOCKED) {
            _lockState.value = AppLockState.LOCKED
        }
    }

    fun onAppForegrounded() {
        if (isMediaPickSuppressionActive()) {
            suppressNextBackgroundLock = false
            lastBackgroundedAtMillis = 0L
            if (!_isPickingMedia.value) {
                vault.remove(KEY_MEDIA_PICK_SUPPRESS_UNTIL)
            }
            return
        }
        if (!readLockEnabled()) {
            _lockState.value = AppLockState.UNLOCKED
            return
        }
        if (!hasStoredCredentials()) {
            _lockState.value = AppLockState.NEEDS_SETUP
            return
        }
        val mode = readAutoLockMode()
        if (_lockState.value == AppLockState.UNLOCKED &&
            mode == AutoLockMode.ONE_MINUTE &&
            lastBackgroundedAtMillis > 0L
        ) {
            val elapsed = System.currentTimeMillis() - lastBackgroundedAtMillis
            if (elapsed >= mode.timeoutMs) {
                _lockState.value = AppLockState.LOCKED
            }
        }
        lastBackgroundedAtMillis = 0L
    }

    private fun verifyCurrentPassword(password: String): Boolean {
        if (password.isEmpty()) return false
        val salt = vault.getBytes(KEY_SALT) ?: return false
        val storedHash = vault.getBytes(KEY_PASSWORD_HASH) ?: return false
        val chars = password.toCharArray()
        val candidate = pbkdf2Sha256(chars, salt, PBKDF2_ITERATIONS, storedHash.size * 8)
        Arrays.fill(chars, '\u0000')
        return MessageDigest.isEqual(candidate, storedHash)
    }

    private fun resetFailedAttempts() {
        vault.remove(KEY_FAILED_ATTEMPTS)
        vault.remove(KEY_LOCKOUT_UNTIL)
    }

    companion object {
        private const val KEY_USERNAME = "auth_username"
        private const val KEY_SALT = "auth_salt"
        private const val KEY_PASSWORD_HASH = "auth_password_hash"
        private const val KEY_LOCK_ENABLED = "auth_lock_enabled"
        private const val KEY_AUTO_LOCK_MODE = "auth_auto_lock_mode"
        private const val KEY_BIOMETRIC_ENABLED = "auth_biometric_enabled"
        private const val KEY_MEDIA_PICK_SUPPRESS_UNTIL = "auth_media_pick_suppress_until"
        private const val KEY_FAILED_ATTEMPTS = "auth_failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "auth_lockout_until"

        private const val SALT_BYTES = 16
        private const val HASH_BYTES = 32
        private const val PBKDF2_ITERATIONS = 120_000
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 15_000L
        private const val MEDIA_PICK_SUPPRESS_WINDOW_MS = 600_000L
        private const val EXTERNAL_INTENT_SUPPRESS_WINDOW_MS = 180_000L

        fun pbkdf2Sha256(
            password: CharArray,
            salt: ByteArray,
            iterations: Int,
            keyLengthBits: Int
        ): ByteArray {
            return try {
                val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                val spec = PBEKeySpec(password, salt, iterations, keyLengthBits)
                factory.generateSecret(spec).encoded
            } catch (_: NoSuchAlgorithmException) {
                rfc2898Pbkdf2HmacSha256(password, salt, iterations, keyLengthBits / 8)
            }
        }

        private fun rfc2898Pbkdf2HmacSha256(
            password: CharArray,
            salt: ByteArray,
            iterations: Int,
            dkLen: Int
        ): ByteArray {
            val passwordBytes = Charsets.UTF_8.encode(java.nio.CharBuffer.wrap(password)).let { bb ->
                ByteArray(bb.remaining()).also { bb.get(it) }
            }
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(passwordBytes, "HmacSHA256"))
            Arrays.fill(passwordBytes, 0)

            val hLen = mac.macLength
            val blocks = (dkLen + hLen - 1) / hLen
            val output = ByteArray(dkLen)
            var outOffset = 0

            for (blockIndex in 1..blocks) {
                val intBlock = byteArrayOf(
                    ((blockIndex ushr 24) and 0xFF).toByte(),
                    ((blockIndex ushr 16) and 0xFF).toByte(),
                    ((blockIndex ushr 8) and 0xFF).toByte(),
                    (blockIndex and 0xFF).toByte()
                )
                mac.update(salt)
                var u = mac.doFinal(intBlock)
                val t = u.copyOf()
                for (i in 2..iterations) {
                    u = mac.doFinal(u)
                    for (j in t.indices) {
                        t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                    }
                }
                val toCopy = minOf(hLen, dkLen - outOffset)
                System.arraycopy(t, 0, output, outOffset, toCopy)
                outOffset += toCopy
            }
            return output
        }
    }
}
