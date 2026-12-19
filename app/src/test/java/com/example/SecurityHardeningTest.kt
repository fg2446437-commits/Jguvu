package com.example

import com.example.data.network.ConnectivityStabilizer
import com.example.data.network.LanConnectionInfo
import com.example.data.network.LanProtocol
import com.example.data.security.AppLockState
import com.example.data.security.AuthLockManager
import com.example.data.security.AuthResult
import com.example.data.security.AutoLockMode
import com.example.data.security.Base64Codec
import com.example.data.security.LanCryptoManager
import com.example.data.security.LiveOversightCorrespondentInfo
import com.example.data.security.LiveOversightEvent
import com.example.data.security.LiveOversightGroupInfo
import com.example.data.security.OversightAuthResult
import com.example.data.security.OversightLockManager
import com.example.data.security.SecureStorageBackend
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64

private object JvmBase64Codec : Base64Codec {
    override fun encodeNoWrap(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    override fun decodeNoWrap(encoded: String): ByteArray =
        Base64.getDecoder().decode(encoded)
}

private class InMemorySecureStorage : SecureStorageBackend {
    private val map = LinkedHashMap<String, ByteArray>()

    override fun putString(key: String, value: String) {
        map[key] = value.toByteArray(Charsets.UTF_8)
    }

    override fun getString(key: String): String? {
        return map[key]?.let { String(it, Charsets.UTF_8) }
    }

    override fun putBytes(key: String, value: ByteArray) {
        map[key] = value.copyOf()
    }

    override fun getBytes(key: String): ByteArray? {
        return map[key]?.copyOf()
    }

    override fun remove(key: String) {
        map.remove(key)
    }

    override fun contains(key: String): Boolean {
        return map.containsKey(key)
    }
}

class SecurityHardeningTest {

    @Test
    fun authLockManagerSetupVerifyLockoutAndAutoLockLifecycle() {
        val vault = InMemorySecureStorage()
        val auth = AuthLockManager(vault)

        assertEquals(AppLockState.NEEDS_SETUP, auth.lockState.value)
        assertTrue(auth.isLocked())

        // Validation checks
        assertTrue(auth.setupCredentials("a", "1234", "1234") is AuthResult.Error)
        assertTrue(auth.setupCredentials("أحمد", "123", "123") is AuthResult.Error)
        assertTrue(auth.setupCredentials("أحمد", "1234", "1235") is AuthResult.Error)

        // Successful first-time setup
        assertEquals(AuthResult.Success, auth.setupCredentials("أحمد", "Pass@2026", "Pass@2026"))
        assertEquals(AppLockState.UNLOCKED, auth.lockState.value)
        assertFalse(auth.isLocked())
        assertTrue(auth.securitySettings.value.hasCredentials)
        assertEquals("أحمد", auth.securitySettings.value.storedUsername)

        // Manual lock
        auth.lockNow()
        assertEquals(AppLockState.LOCKED, auth.lockState.value)
        assertTrue(auth.isLocked())

        // Unlock with correct username & password
        assertEquals(AuthResult.Success, auth.verifyAndUnlock("أحمد", "Pass@2026"))
        assertEquals(AppLockState.UNLOCKED, auth.lockState.value)

        // Immediate auto-lock on background
        auth.setAutoLockMode(AutoLockMode.IMMEDIATE)
        auth.onAppBackgrounded()
        assertEquals(AppLockState.LOCKED, auth.lockState.value)

        // Suppression skips background lock (e.g., system file picker)
        assertEquals(AuthResult.Success, auth.verifyAndUnlock("أحمد", "Pass@2026"))
        auth.suppressNextAutoLock()
        auth.onAppBackgrounded()
        assertEquals(AppLockState.UNLOCKED, auth.lockState.value)
        auth.onAppForegrounded()
        assertEquals(AppLockState.UNLOCKED, auth.lockState.value)

        // Lockout after 5 failed attempts
        auth.lockNow()
        repeat(4) {
            val res = auth.verifyAndUnlock("أحمد", "wrong")
            assertTrue(res is AuthResult.Error)
            assertEquals(0, (res as AuthResult.Error).lockoutSecondsRemaining)
        }
        val fifth = auth.verifyAndUnlock("أحمد", "wrong")
        assertTrue(fifth is AuthResult.Error)
        assertTrue((fifth as AuthResult.Error).lockoutSecondsRemaining > 0)
    }

    @Test
    fun authLockManagerChangeCredentialsAndDisableGateRequireCurrentPassword() {
        val vault = InMemorySecureStorage()
        val auth = AuthLockManager(vault)
        assertEquals(AuthResult.Success, auth.setupCredentials("سارة", "Secret1!", "Secret1!"))

        // Reject disable without current password
        assertTrue(auth.setLockEnabled(false, "wrong") is AuthResult.Error)
        assertTrue(auth.securitySettings.value.isLockEnabled)

        // Disable with correct password
        assertEquals(AuthResult.Success, auth.setLockEnabled(false, "Secret1!"))
        assertFalse(auth.securitySettings.value.isLockEnabled)
        auth.onAppBackgrounded()
        assertEquals(AppLockState.UNLOCKED, auth.lockState.value)

        // Re-enable & change credentials
        assertEquals(AuthResult.Success, auth.setLockEnabled(true))
        assertTrue(auth.changeCredentials("wrong", "سارة_الجديد", "NewPass99", "NewPass99") is AuthResult.Error)
        assertEquals(
            AuthResult.Success,
            auth.changeCredentials("Secret1!", "سارة_الجديد", "NewPass99", "NewPass99")
        )
        auth.lockNow()
        assertTrue(auth.verifyAndUnlock("سارة", "Secret1!") is AuthResult.Error)
        assertEquals(AuthResult.Success, auth.verifyAndUnlock("سارة_الجديد", "NewPass99"))
    }

    @Test
    fun authLockManagerBiometricToggleUnlockAndUsernamePersistence() {
        val vault = InMemorySecureStorage()
        val auth = AuthLockManager(vault)
        assertEquals(AuthResult.Success, auth.setupCredentials("طارق", "Secret#99", "Secret#99"))
        assertFalse(auth.securitySettings.value.isBiometricEnabled)

        // Cannot unlock via biometric while toggle is disabled
        auth.lockNow()
        assertTrue(auth.unlockWithBiometric() is AuthResult.Error)
        assertEquals(AuthResult.Success, auth.verifyAndUnlock("", "Secret#99"))

        // Enable biometric & verify persistence across recreation
        auth.setBiometricEnabled(true)
        assertTrue(auth.securitySettings.value.isBiometricEnabled)
        val recreated = AuthLockManager(vault)
        assertTrue(recreated.securitySettings.value.isBiometricEnabled)
        assertEquals("طارق", recreated.securitySettings.value.storedUsername)

        // Biometric unlock works when locked and biometric enabled
        assertEquals(AuthResult.Success, recreated.unlockWithBiometric())
        assertEquals(AppLockState.UNLOCKED, recreated.lockState.value)

        // Update username independently without breaking existing password
        assertEquals(AuthResult.Success, recreated.updateUsername("طارق_الأمين"))
        assertEquals("طارق_الأمين", recreated.securitySettings.value.storedUsername)
        recreated.lockNow()
        assertEquals(AuthResult.Success, recreated.verifyAndUnlock("طارق_الأمين", "Secret#99"))
    }

    @Test
    fun authLockManagerMediaPickGuardSurvivesRecreation() {
        val vault = InMemorySecureStorage()
        val auth = AuthLockManager(vault)
        assertEquals(AuthResult.Success, auth.setupCredentials("سلمى", "Guard#123", "Guard#123"))
        auth.setAutoLockMode(AutoLockMode.IMMEDIATE)

        // Starting media/camera pick protects both onAppBackgrounded and full activity/process recreation
        auth.startMediaPick()
        assertTrue(auth.isPickingMedia.value)
        auth.onAppBackgrounded()
        assertEquals(AppLockState.UNLOCKED, auth.lockState.value)

        val recreatedDuringPick = AuthLockManager(vault)
        assertEquals(AppLockState.UNLOCKED, recreatedDuringPick.lockState.value)

        // Once media pick finishes, immediate background lock resumes normally
        recreatedDuringPick.finishMediaPick()
        assertFalse(recreatedDuringPick.isPickingMedia.value)
        recreatedDuringPick.onAppBackgrounded()
        assertEquals(AppLockState.LOCKED, recreatedDuringPick.lockState.value)
    }

    @Test
    fun ecdhSessionKeysAesGcmAndSafetyNumbersMatchMutually() {
        val alice = LanCryptoManager(InMemorySecureStorage(), JvmBase64Codec)
        val bob = LanCryptoManager(InMemorySecureStorage(), JvmBase64Codec)

        val aliceId = "device-alice"
        val bobId = "device-bob"

        val alicePub = alice.getMyPublicKeyBase64()
        val bobPub = bob.getMyPublicKeyBase64()
        assertNotEquals(alicePub, bobPub)

        assertTrue(alice.savePeerPublicKey(bobId, bobPub))
        assertTrue(bob.savePeerPublicKey(aliceId, alicePub))

        val aliceKey = alice.derivePeerAesKey(aliceId, bobId)
        val bobKey = bob.derivePeerAesKey(bobId, aliceId)
        assertNotNull(aliceKey)
        assertNotNull(bobKey)
        assertEquals(32, aliceKey!!.size)
        assertArrayEquals(aliceKey, bobKey)

        // Encrypt & decrypt with AAD
        val aad = "PRIVATE|$aliceId|$bobId"
        val secretMsg = "رسالة سرية مشفرة بالكامل على الشبكة المحلية 🔐"
        val sealed = alice.encryptStringWithKey(aliceKey, secretMsg, aad)
        assertFalse(sealed.contains("رسالة"))

        val opened = bob.decryptStringWithKey(bobKey!!, sealed, aad)
        assertEquals(secretMsg, opened)

        // Wrong AAD must fail authentication
        assertNull(bob.decryptStringWithKey(bobKey, sealed, "PRIVATE|$aliceId|intruder"))

        // Tampered ciphertext must fail authentication
        val raw = JvmBase64Codec.decodeNoWrap(sealed)
        raw[raw.lastIndex] = (raw[raw.lastIndex].toInt() xor 0xFF).toByte()
        val tampered = JvmBase64Codec.encodeNoWrap(raw)
        assertNull(bob.decryptStringWithKey(bobKey, tampered, aad))

        // 60-digit mutual Safety Numbers must be identical on both peers
        val aliceFp = alice.computePeerFingerprint(bobId)
        val bobFp = bob.computePeerFingerprint(aliceId)
        assertNotNull(aliceFp)
        assertNotNull(bobFp)
        assertEquals(12, aliceFp!!.safetyNumberGroups.size)
        assertEquals(aliceFp.formattedSafetyNumber, bobFp!!.formattedSafetyNumber)
    }

    @Test
    fun encryptedFileStreamRoundTripAndTamperRejection() {
        val tempDir = Files.createTempDirectory("lanpulse_sec_test").toFile()
        try {
            val crypto = LanCryptoManager(InMemorySecureStorage(), JvmBase64Codec)
            val key = crypto.getOrCreateGroupKey("grp-alpha")
            val originalBytes = ByteArray(100_000) { ((it * 31) % 251).toByte() }
            val srcFile = File(tempDir, "voice_sample.m4a").apply { writeBytes(originalBytes) }
            val dstFile = File(tempDir, "voice_decrypted.m4a")

            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).use { dos ->
                crypto.encryptFileToStream(key, "msg-file-1", srcFile, dos)
            }
            val wireBytes = baos.toByteArray()
            assertTrue(wireBytes.size > originalBytes.size)

            DataInputStream(ByteArrayInputStream(wireBytes)).use { dis ->
                crypto.decryptStreamToFile(key, "msg-file-1", dis, dstFile, maxPlainBytes = 1024L * 1024L)
            }
            assertArrayEquals(originalBytes, dstFile.readBytes())

            // Corrupt a byte in encrypted chunk payload -> must throw SecurityException and delete output
            val corrupted = wireBytes.copyOf()
            corrupted[40] = (corrupted[40].toInt() xor 0x55).toByte()
            val badDest = File(tempDir, "voice_tampered.m4a")
            var threwSecurity = false
            try {
                DataInputStream(ByteArrayInputStream(corrupted)).use { dis ->
                    crypto.decryptStreamToFile(key, "msg-file-1", dis, badDest, maxPlainBytes = 1024L * 1024L)
                }
            } catch (_: SecurityException) {
                threwSecurity = true
            }
            assertTrue(threwSecurity)
            assertFalse(badDest.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun groupKeyIsolationAndPeerKeyMigrationWorkCorrectly() {
        val vault = InMemorySecureStorage()
        val crypto = LanCryptoManager(vault, JvmBase64Codec)
        val bob = LanCryptoManager(InMemorySecureStorage(), JvmBase64Codec)

        // Group key persistence and deletion
        val groupKey1 = crypto.getOrCreateGroupKey("group-private-1")
        val groupKey2 = crypto.getOrCreateGroupKey("group-private-2")
        assertEquals(32, groupKey1.size)
        assertFalse(groupKey1.contentEquals(groupKey2))
        assertArrayEquals(groupKey1, crypto.getGroupKeyIfExists("group-private-1"))

        crypto.deleteGroupKey("group-private-1")
        assertNull(crypto.getGroupKeyIfExists("group-private-1"))
        assertNotNull(crypto.getGroupKeyIfExists("group-private-2"))

        // Peer key migration moves trust record to stable device ID cleanly
        assertTrue(crypto.savePeerPublicKey("legacy-peer-id", bob.getMyPublicKeyBase64()))
        crypto.migratePeerKey("legacy-peer-id", "stable-peer-id")
        assertFalse(crypto.hasPeerPublicKey("legacy-peer-id"))
        assertTrue(crypto.hasPeerPublicKey("stable-peer-id"))
        assertNotNull(crypto.derivePeerAesKey("my-device", "stable-peer-id"))
    }

    @Test
    fun oversightLockManagerStrictGateAndLiveOnlyBehavior() {
        val manager = OversightLockManager(JvmBase64Codec)
        assertFalse(manager.isUnlocked())
        assertNull(manager.session.value)
        assertTrue(manager.liveEvents.value.isEmpty())
        assertTrue(manager.liveGroups.value.isEmpty())

        // Closed path: recording events or building proofs while locked must fail cleanly
        manager.recordLiveEvent(
            LiveOversightEvent(
                eventId = "ev-locked",
                senderId = "p1",
                senderName = "Alice",
                targetId = "p2",
                targetName = "Bob",
                chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                groupId = null,
                groupName = null,
                messageType = LanProtocol.MSG_TYPE_TEXT,
                contentPreview = "should not appear",
                timestamp = System.currentTimeMillis(),
                sourceKind = "LOCAL"
            )
        )
        assertTrue(manager.liveEvents.value.isEmpty())
        assertNull(manager.buildHeartbeatProof("dev-1", System.currentTimeMillis(), true))

        // Reject wrong passwords without leaking any details, and enforce cooldown on 5th non-empty failure
        assertTrue(manager.verifyAndUnlock("") is OversightAuthResult.Denied)
        assertTrue(manager.verifyAndUnlock("admin") is OversightAuthResult.Denied)
        assertTrue(manager.verifyAndUnlock("123456") is OversightAuthResult.Denied)
        assertTrue(manager.verifyAndUnlock("سيف") is OversightAuthResult.Denied)
        assertTrue(manager.verifyAndUnlock("سيف الله") is OversightAuthResult.Denied)
        val lockedOut = manager.verifyAndUnlock("كلمة مرور خاطئة")
        assertTrue(lockedOut is OversightAuthResult.Denied)
        assertTrue((lockedOut as OversightAuthResult.Denied).lockoutSecondsRemaining > 0)

        // Fresh manager with exact Unicode phrase unlocks cleanly
        val manager2 = OversightLockManager(JvmBase64Codec)
        val exactPhrase = "\u0633\u064a\u0641 \u0627\u0644\u0644\u0647 \u0627\u0644\u0645\u0633\u0644\u0648\u0644"
        val unlocked = manager2.verifyAndUnlock(" $exactPhrase ")
        assertTrue(unlocked is OversightAuthResult.Unlocked)
        assertTrue(manager2.isUnlocked())
        val session = (unlocked as OversightAuthResult.Unlocked).session
        assertTrue(manager2.isSessionValid(session))
        assertTrue(manager2.liveEvents.value.isEmpty())

        // Old archived timestamps BEFORE session start are strictly rejected
        manager2.recordLiveEvent(
            LiveOversightEvent(
                eventId = "ev-old-archive",
                senderId = "p1",
                senderName = "Alice",
                targetId = "p2",
                targetName = "Bob",
                chatType = LanProtocol.CHAT_TYPE_PRIVATE,
                groupId = null,
                groupName = null,
                messageType = LanProtocol.MSG_TYPE_TEXT,
                contentPreview = "archived message",
                timestamp = session.startedAtMillis - 120_000L,
                sourceKind = "LOCAL"
            )
        )
        assertTrue(manager2.liveEvents.value.isEmpty())

        // Live group message at/after session start dynamically populates group card + feed
        manager2.recordLiveEvent(
            LiveOversightEvent(
                eventId = "ev-live-grp-1",
                senderId = "p2",
                senderName = "خالد",
                targetId = "grp-ops",
                targetName = "غرفة العمليات",
                chatType = LanProtocol.CHAT_TYPE_GROUP_CUSTOM,
                groupId = "grp-ops",
                groupName = "غرفة العمليات",
                messageType = LanProtocol.MSG_TYPE_TEXT,
                contentPreview = "رسالة جديدة متزامنة الآن",
                timestamp = System.currentTimeMillis(),
                sourceKind = "LAN_MIRROR"
            )
        )
        assertEquals(1, manager2.liveEvents.value.size)
        assertEquals(1, manager2.liveGroups.value.size)
        assertEquals("غرفة العمليات", manager2.liveGroups.value["grp-ops"]?.groupName)

        // Heartbeat HMAC proof validates while unlocked and rejects forged proofs
        val ts = System.currentTimeMillis()
        val proof = manager2.buildHeartbeatProof("admin-dev", ts, active = true)
        assertNotNull(proof)
        assertTrue(manager2.verifyHeartbeatProof("admin-dev", ts, active = true, proof))
        assertFalse(manager2.verifyHeartbeatProof("rogue-dev", ts, active = true, proof))
        assertFalse(manager2.verifyHeartbeatProof("admin-dev", ts, active = false, proof))

        // Locking wipes session and all ephemeral live state completely
        manager2.lockOversight()
        assertFalse(manager2.isUnlocked())
        assertFalse(manager2.isSessionValid(session))
        assertTrue(manager2.liveEvents.value.isEmpty())
        assertTrue(manager2.liveGroups.value.isEmpty())
    }

    @Test
    fun oversightLockManagerRemoteSnapshotRespectsLockLifecycle() {
        val manager = OversightLockManager(JvmBase64Codec)
        val sampleEvent = LiveOversightEvent(
            eventId = "snap-ev-1",
            senderId = "peer-a",
            senderName = "هاتف أ",
            targetId = "peer-b",
            targetName = "هاتف ب",
            chatType = LanProtocol.CHAT_TYPE_PRIVATE,
            groupId = null,
            groupName = null,
            messageType = LanProtocol.MSG_TYPE_TEXT,
            contentPreview = "رسالة متزامنة من الشبكة",
            timestamp = System.currentTimeMillis() - 60_000L,
            sourceKind = "LAN_SNAPSHOT"
        )
        val sampleGroup = LiveOversightGroupInfo(
            groupId = "grp-lan-1",
            groupName = "فريق الميدان",
            colorInt = 0xFF00A884.toInt(),
            iconKey = "GROUP",
            lastActivityAt = System.currentTimeMillis(),
            liveMessageCount = 5
        )
        val sampleCorrespondent = LiveOversightCorrespondentInfo(
            correspondentId = "peer-a",
            displayName = "هاتف أ",
            avatarColor = 0xFF00A884.toInt(),
            lastActivityAt = System.currentTimeMillis(),
            messageCount = 3
        )

        // Rejected cleanly while locked
        manager.recordRemoteSnapshot(
            events = listOf(sampleEvent),
            groups = listOf(sampleGroup),
            correspondents = listOf(sampleCorrespondent)
        )
        assertTrue(manager.snapshotEvents.value.isEmpty())
        assertTrue(manager.snapshotGroups.value.isEmpty())
        assertTrue(manager.snapshotCorrespondents.value.isEmpty())

        // Retained while unlocked
        val exactPhrase = "\u0633\u064a\u0641 \u0627\u0644\u0644\u0647 \u0627\u0644\u0645\u0633\u0644\u0648\u0644"
        assertTrue(manager.verifyAndUnlock(exactPhrase) is OversightAuthResult.Unlocked)

        manager.recordRemoteSnapshot(
            events = listOf(sampleEvent),
            groups = listOf(sampleGroup),
            correspondents = listOf(sampleCorrespondent)
        )
        assertEquals(1, manager.snapshotEvents.value.size)
        assertEquals("رسالة متزامنة من الشبكة", manager.snapshotEvents.value[0].contentPreview)
        assertEquals("فريق الميدان", manager.snapshotGroups.value["grp-lan-1"]?.groupName)
        assertEquals("هاتف أ", manager.snapshotCorrespondents.value["peer-a"]?.displayName)

        // Completely wiped on lockOversight()
        manager.lockOversight()
        assertTrue(manager.snapshotEvents.value.isEmpty())
        assertTrue(manager.snapshotGroups.value.isEmpty())
        assertTrue(manager.snapshotCorrespondents.value.isEmpty())
    }

    @Test
    fun connectivityStabilizerHoldsBriefDropsAndCommitsSustainedDisconnect() {
        val stabilizer = ConnectivityStabilizer(disconnectGraceMs = 4_500L)
        val connected = LanConnectionInfo(
            isLanConnected = true,
            statusLabel = "Wi-Fi متصل (محلي)",
            localIp = "192.168.1.44",
            isInternetAvailable = false
        )
        val disconnected = LanConnectionInfo(
            isLanConnected = false,
            statusLabel = "غير متصل بشبكة",
            localIp = "0.0.0.0",
            isInternetAvailable = false
        )

        val (initial, grace0) = stabilizer.stabilize(connected, nowMillis = 1_000L)
        assertTrue(initial.isLanConnected)
        assertFalse(grace0)

        // Brief disconnect inside grace window stays connected
        val (duringGrace, grace1) = stabilizer.stabilize(disconnected, nowMillis = 3_500L)
        assertTrue(duringGrace.isLanConnected)
        assertEquals("192.168.1.44", duringGrace.localIp)
        assertTrue(grace1)

        // Sustained disconnect past 4.5s transitions cleanly
        val (afterGrace, grace2) = stabilizer.stabilize(disconnected, nowMillis = 8_200L)
        assertFalse(afterGrace.isLanConnected)
        assertFalse(grace2)

        // Reconnect recovers immediately
        val (reconnected, grace3) = stabilizer.stabilize(connected, nowMillis = 8_500L)
        assertTrue(reconnected.isLanConnected)
        assertFalse(grace3)
    }

    @Test
    fun oversightMediaAndCallEventMetadataAndWipeOnLock() {
        val wireSnapshot = LanProtocol.OversightSnapshotEventWire(
            eventId = "call_123_PRIVATE",
            senderId = "peer-1",
            senderName = "خالد",
            targetId = "peer-2",
            targetName = "فهد",
            chatType = LanProtocol.CHAT_TYPE_PRIVATE,
            groupId = null,
            groupName = null,
            messageType = LanProtocol.MSG_TYPE_CALL,
            contentPreview = "مكالمة صوتية • 01:15",
            timestampMillis = 1_750_000_000_000L,
            fullContent = "مكالمة صوتية • 01:15 (مسجلة)",
            fileName = "call_123.wav",
            fileSize = 75L,
            mimeType = "audio/wav",
            durationMillis = 75_000L
        )

        val manager = OversightLockManager(JvmBase64Codec)
        val exactPhrase = "\u0633\u064a\u0641 \u0627\u0644\u0644\u0647 \u0627\u0644\u0645\u0633\u0644\u0648\u0644"
        assertTrue(manager.verifyAndUnlock(exactPhrase) is OversightAuthResult.Unlocked)

        manager.recordLiveEvent(
            LiveOversightEvent(
                eventId = wireSnapshot.eventId,
                senderId = wireSnapshot.senderId,
                senderName = wireSnapshot.senderName,
                targetId = wireSnapshot.targetId,
                targetName = wireSnapshot.targetName,
                chatType = wireSnapshot.chatType,
                groupId = wireSnapshot.groupId,
                groupName = wireSnapshot.groupName,
                messageType = wireSnapshot.messageType,
                contentPreview = wireSnapshot.contentPreview,
                timestamp = System.currentTimeMillis(),
                sourceKind = "LOCAL",
                fullContent = wireSnapshot.fullContent,
                filePath = "/data/user/0/app/files/call_recordings/call_123.wav",
                fileName = wireSnapshot.fileName,
                fileSize = wireSnapshot.fileSize,
                mimeType = wireSnapshot.mimeType,
                durationMillis = wireSnapshot.durationMillis
            )
        )
        assertEquals(1, manager.liveEvents.value.size)
        val recorded = manager.liveEvents.value[0]
        assertEquals("audio/wav", recorded.mimeType)
        assertEquals("call_123.wav", recorded.fileName)
        assertEquals(75_000L, recorded.durationMillis)
        assertEquals("مكالمة صوتية • 01:15 (مسجلة)", recorded.fullContent)

        manager.lockOversight()
        assertTrue(manager.liveEvents.value.isEmpty())
    }
}
