package com.example.data.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.Arrays
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

data class OversightSession(
    val sessionId: String,
    val startedAtMillis: Long
)

data class LiveOversightGroupInfo(
    val groupId: String,
    val groupName: String,
    val colorInt: Int,
    val iconKey: String,
    val lastActivityAt: Long,
    val liveMessageCount: Int
)

data class LiveOversightCorrespondentInfo(
    val correspondentId: String,
    val displayName: String,
    val avatarColor: Int,
    val lastActivityAt: Long,
    val messageCount: Int
)

data class LiveOversightEvent(
    val eventId: String,
    val senderId: String,
    val senderName: String,
    val targetId: String,
    val targetName: String,
    val chatType: String,
    val groupId: String?,
    val groupName: String?,
    val messageType: String,
    val contentPreview: String,
    val timestamp: Long,
    val sourceKind: String,
    val fullContent: String = contentPreview,
    val filePath: String? = null,
    val fileName: String? = null,
    val fileSize: Long = 0L,
    val mimeType: String? = null,
    val durationMillis: Long = 0L
)

sealed class OversightAuthResult {
    data class Unlocked(val session: OversightSession) : OversightAuthResult()
    data class Denied(val message: String, val lockoutSecondsRemaining: Int = 0) : OversightAuthResult()
}

class OversightLockManager(
    private val base64Codec: Base64Codec = AndroidBase64Codec
) {
    private val lock = Any()

    @Volatile
    private var failedAttempts: Int = 0

    @Volatile
    private var lockoutUntilMillis: Long = 0L

    private val _session = MutableStateFlow<OversightSession?>(null)
    val session: StateFlow<OversightSession?> = _session.asStateFlow()

    private val _liveEvents = MutableStateFlow<List<LiveOversightEvent>>(emptyList())
    val liveEvents: StateFlow<List<LiveOversightEvent>> = _liveEvents.asStateFlow()

    private val _liveGroups = MutableStateFlow<Map<String, LiveOversightGroupInfo>>(emptyMap())
    val liveGroups: StateFlow<Map<String, LiveOversightGroupInfo>> = _liveGroups.asStateFlow()

    private val _snapshotEvents = MutableStateFlow<List<LiveOversightEvent>>(emptyList())
    val snapshotEvents: StateFlow<List<LiveOversightEvent>> = _snapshotEvents.asStateFlow()

    private val _snapshotGroups = MutableStateFlow<Map<String, LiveOversightGroupInfo>>(emptyMap())
    val snapshotGroups: StateFlow<Map<String, LiveOversightGroupInfo>> = _snapshotGroups.asStateFlow()

    private val _snapshotCorrespondents = MutableStateFlow<Map<String, LiveOversightCorrespondentInfo>>(emptyMap())
    val snapshotCorrespondents: StateFlow<Map<String, LiveOversightCorrespondentInfo>> = _snapshotCorrespondents.asStateFlow()

    fun isUnlocked(): Boolean = _session.value != null

    fun verifyVerifierIntegrity(): Boolean {
        return OVERSIGHT_SALT.size == 16 &&
            OVERSIGHT_PBKDF2_HASH.size == 32 &&
            PBKDF2_ITERATIONS >= 120_000 &&
            !Arrays.equals(OVERSIGHT_PBKDF2_HASH, ByteArray(32))
    }

    fun isSessionValid(candidate: OversightSession?): Boolean {
        val current = _session.value ?: return false
        return candidate != null && candidate.sessionId == current.sessionId
    }

    fun verifyAndUnlock(enteredPassword: String): OversightAuthResult {
        synchronized(lock) {
            if (!verifyVerifierIntegrity()) {
                return OversightAuthResult.Denied("تعذر التحقق من سلامة جلسة الوصول.")
            }
            val now = System.currentTimeMillis()
            if (now < lockoutUntilMillis) {
                val remaining = ((lockoutUntilMillis - now + 999L) / 1000L).toInt().coerceAtLeast(1)
                return OversightAuthResult.Denied(
                    message = "تم تقييد المحاولات مؤقتاً. انتظر $remaining ثانية.",
                    lockoutSecondsRemaining = remaining
                )
            }

            val normalized = enteredPassword.trim()
            if (normalized.isEmpty()) {
                return OversightAuthResult.Denied("يرجى إدخال كلمة المرور.")
            }

            val chars = normalized.toCharArray()
            val derived = pbkdf2HmacSha256Utf8(
                password = chars,
                salt = OVERSIGHT_SALT,
                iterations = PBKDF2_ITERATIONS,
                dkLen = OVERSIGHT_PBKDF2_HASH.size
            )
            Arrays.fill(chars, '\u0000')

            val matches = MessageDigest.isEqual(derived, OVERSIGHT_PBKDF2_HASH)
            Arrays.fill(derived, 0)

            if (matches) {
                failedAttempts = 0
                lockoutUntilMillis = 0L
                val freshSession = OversightSession(
                    sessionId = UUID.randomUUID().toString(),
                    startedAtMillis = System.currentTimeMillis()
                )
                // Reset transient buffers cleanly when a new authenticated oversight session opens
                _liveEvents.value = emptyList()
                _liveGroups.value = emptyMap()
                _snapshotEvents.value = emptyList()
                _snapshotGroups.value = emptyMap()
                _snapshotCorrespondents.value = emptyMap()
                _session.value = freshSession
                return OversightAuthResult.Unlocked(freshSession)
            }

            failedAttempts += 1
            if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
                failedAttempts = 0
                lockoutUntilMillis = now + LOCKOUT_DURATION_MS
                val secs = (LOCKOUT_DURATION_MS / 1000L).toInt()
                return OversightAuthResult.Denied(
                    message = "محاولات غير صحيحة متكررة. يرجى الانتظار $secs ثانية.",
                    lockoutSecondsRemaining = secs
                )
            }

            return OversightAuthResult.Denied("كلمة المرور غير صحيحة.")
        }
    }

    fun lockOversight() {
        synchronized(lock) {
            _session.value = null
            _liveEvents.value = emptyList()
            _liveGroups.value = emptyMap()
            _snapshotEvents.value = emptyList()
            _snapshotGroups.value = emptyMap()
            _snapshotCorrespondents.value = emptyMap()
        }
    }

    fun recordRemoteSnapshot(
        events: List<LiveOversightEvent>,
        groups: List<LiveOversightGroupInfo>,
        correspondents: List<LiveOversightCorrespondentInfo>
    ) {
        synchronized(lock) {
            if (_session.value == null) return

            if (events.isNotEmpty()) {
                val merged = LinkedHashMap<String, LiveOversightEvent>()
                for (ev in _snapshotEvents.value) merged[ev.eventId] = ev
                for (ev in events) merged[ev.eventId] = ev
                _snapshotEvents.value = merged.values
                    .sortedByDescending { it.timestamp }
                    .take(MAX_LIVE_BUFFER_SIZE)
            }

            if (groups.isNotEmpty()) {
                val grpMap = _snapshotGroups.value.toMutableMap()
                for (g in groups) {
                    val prev = grpMap[g.groupId]
                    grpMap[g.groupId] = if (prev == null) g else prev.copy(
                        groupName = g.groupName.ifBlank { prev.groupName },
                        lastActivityAt = maxOf(prev.lastActivityAt, g.lastActivityAt),
                        liveMessageCount = maxOf(prev.liveMessageCount, g.liveMessageCount)
                    )
                }
                _snapshotGroups.value = grpMap
            }

            if (correspondents.isNotEmpty()) {
                val peerMap = _snapshotCorrespondents.value.toMutableMap()
                for (c in correspondents) {
                    val prev = peerMap[c.correspondentId]
                    peerMap[c.correspondentId] = if (prev == null) c else prev.copy(
                        displayName = c.displayName.ifBlank { prev.displayName },
                        lastActivityAt = maxOf(prev.lastActivityAt, c.lastActivityAt),
                        messageCount = maxOf(prev.messageCount, c.messageCount)
                    )
                }
                _snapshotCorrespondents.value = peerMap
            }
        }
    }

    fun recordLiveEvent(
        event: LiveOversightEvent,
        groupColorInt: Int = 0xFF00A884.toInt(),
        groupIconKey: String = "GROUP"
    ) {
        synchronized(lock) {
            val activeSession = _session.value ?: return
            if (event.timestamp < activeSession.startedAtMillis - LIVE_CLOCK_SKEW_TOLERANCE_MS) {
                return
            }

            val currentList = _liveEvents.value
            if (currentList.any { it.eventId == event.eventId }) {
                return
            }

            val updatedList = (listOf(event) + currentList).take(MAX_LIVE_BUFFER_SIZE)
            _liveEvents.value = updatedList

            val grpId = event.groupId
            if (!grpId.isNullOrBlank()) {
                val currentGroups = _liveGroups.value.toMutableMap()
                val prev = currentGroups[grpId]
                val resolvedName = event.groupName?.takeIf { it.isNotBlank() }
                    ?: prev?.groupName
                    ?: "مجموعة محلية"
                currentGroups[grpId] = LiveOversightGroupInfo(
                    groupId = grpId,
                    groupName = resolvedName,
                    colorInt = prev?.colorInt ?: groupColorInt,
                    iconKey = prev?.iconKey ?: groupIconKey,
                    lastActivityAt = maxOf(prev?.lastActivityAt ?: 0L, event.timestamp),
                    liveMessageCount = (prev?.liveMessageCount ?: 0) + 1
                )
                _liveGroups.value = currentGroups
            }
        }
    }

    fun buildHeartbeatProof(
        senderDeviceId: String,
        timestampMillis: Long,
        active: Boolean
    ): String? {
        if (!isUnlocked()) return null
        val hmac = computeProofHmac(senderDeviceId, timestampMillis, active)
        return base64Codec.encodeNoWrap(hmac)
    }

    fun verifyHeartbeatProof(
        senderDeviceId: String,
        timestampMillis: Long,
        active: Boolean,
        proofBase64: String?
    ): Boolean {
        if (senderDeviceId.isBlank() || proofBase64.isNullOrBlank()) return false
        val now = System.currentTimeMillis()
        if (abs(now - timestampMillis) > PROOF_MAX_AGE_MS) return false

        val received = runCatching { base64Codec.decodeNoWrap(proofBase64) }.getOrNull() ?: return false
        val expected = computeProofHmac(senderDeviceId, timestampMillis, active)
        return MessageDigest.isEqual(expected, received)
    }

    private fun computeProofHmac(
        senderDeviceId: String,
        timestampMillis: Long,
        active: Boolean
    ): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(OVERSIGHT_PBKDF2_HASH, "HmacSHA256"))
        val msg = "LANPulse-Oversight-v1|$senderDeviceId|$timestampMillis|$active"
        return mac.doFinal(msg.toByteArray(Charsets.UTF_8))
    }

    companion object {
        private const val PBKDF2_ITERATIONS = 120_000
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 15_000L
        private const val LIVE_CLOCK_SKEW_TOLERANCE_MS = 5_000L
        private const val PROOF_MAX_AGE_MS = 90_000L
        private const val MAX_LIVE_BUFFER_SIZE = 300

        // Salted PBKDF2-HMAC-SHA256 verifier (no plaintext password stored anywhere)
        private val OVERSIGHT_SALT = byteArrayOf(
            0xD3.toByte(), 0x0A.toByte(), 0x30.toByte(), 0x1D.toByte(),
            0x62.toByte(), 0xE3.toByte(), 0xBE.toByte(), 0xDD.toByte(),
            0x46.toByte(), 0x23.toByte(), 0x46.toByte(), 0x01.toByte(),
            0xB4.toByte(), 0xFC.toByte(), 0x01.toByte(), 0xEA.toByte()
        )

        private val OVERSIGHT_PBKDF2_HASH = byteArrayOf(
            0x2B.toByte(), 0x6B.toByte(), 0x58.toByte(), 0x1B.toByte(),
            0x63.toByte(), 0xC9.toByte(), 0x0B.toByte(), 0x08.toByte(),
            0x89.toByte(), 0x62.toByte(), 0x94.toByte(), 0xE1.toByte(),
            0x6A.toByte(), 0x5F.toByte(), 0xE3.toByte(), 0x57.toByte(),
            0xD3.toByte(), 0x16.toByte(), 0xD3.toByte(), 0x76.toByte(),
            0x9C.toByte(), 0x36.toByte(), 0x5F.toByte(), 0x90.toByte(),
            0x29.toByte(), 0x04.toByte(), 0x7E.toByte(), 0x9F.toByte(),
            0x57.toByte(), 0x7F.toByte(), 0xC7.toByte(), 0x08.toByte()
        )

        private fun pbkdf2HmacSha256Utf8(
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
