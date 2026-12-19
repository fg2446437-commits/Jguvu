package com.example.data.security

import android.util.Base64
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class SecurityFingerprintInfo(
    val safetyNumberGroups: List<String>,
    val formattedSafetyNumber: String,
    val myKeyDigestShort: String,
    val peerKeyDigestShort: String
)

enum class KeySaveStatus {
    INVALID,
    UNCHANGED,
    NEW_KEY,
    KEY_CHANGED
}

interface Base64Codec {
    fun encodeNoWrap(bytes: ByteArray): String
    fun decodeNoWrap(encoded: String): ByteArray
}

object AndroidBase64Codec : Base64Codec {
    override fun encodeNoWrap(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    override fun decodeNoWrap(encoded: String): ByteArray =
        Base64.decode(encoded, Base64.NO_WRAP)
}

class LanCryptoManager(
    private val vault: SecureStorageBackend,
    private val base64Codec: Base64Codec = AndroidBase64Codec
) {
    private val secureRandom = SecureRandom()
    private val identityLock = Any()

    @Volatile
    private var cachedIdentityKeyPair: KeyPair? = null

    private val peerPubKeyCache = ConcurrentHashMap<String, ByteArray>()
    private val peerAesKeyCache = ConcurrentHashMap<String, ByteArray>()
    private val groupAesKeyCache = ConcurrentHashMap<String, ByteArray>()

    fun getOrCreateIdentityKeyPair(): KeyPair {
        cachedIdentityKeyPair?.let { return it }
        synchronized(identityLock) {
            cachedIdentityKeyPair?.let { return it }
            val existingPriv = vault.getBytes(KEY_LOCAL_EC_PRIV)
            val existingPub = vault.getBytes(KEY_LOCAL_EC_PUB)
            if (existingPriv != null && existingPub != null) {
                val restored = runCatching {
                    val kf = KeyFactory.getInstance(KEY_ALG_EC)
                    val priv = kf.generatePrivate(PKCS8EncodedKeySpec(existingPriv))
                    val pub = kf.generatePublic(X509EncodedKeySpec(existingPub))
                    KeyPair(pub, priv)
                }.getOrNull()
                if (restored != null) {
                    cachedIdentityKeyPair = restored
                    return restored
                }
            }

            val kpg = KeyPairGenerator.getInstance(KEY_ALG_EC)
            kpg.initialize(ECGenParameterSpec(EC_CURVE), secureRandom)
            val generated = kpg.generateKeyPair()
            vault.putBytes(KEY_LOCAL_EC_PRIV, generated.private.encoded)
            vault.putBytes(KEY_LOCAL_EC_PUB, generated.public.encoded)
            cachedIdentityKeyPair = generated
            return generated
        }
    }

    fun getMyPublicKeyBytes(): ByteArray = getOrCreateIdentityKeyPair().public.encoded

    fun getMyPublicKeyBase64(): String =
        base64Codec.encodeNoWrap(getMyPublicKeyBytes())

    fun savePeerPublicKey(peerId: String, pubKeyBase64: String?): Boolean =
        savePeerPublicKeyWithStatus(peerId, pubKeyBase64) != KeySaveStatus.INVALID

    fun savePeerPublicKeyWithStatus(peerId: String, pubKeyBase64: String?): KeySaveStatus {
        if (peerId.isBlank() || pubKeyBase64.isNullOrBlank()) return KeySaveStatus.INVALID
        val decoded = runCatching { base64Codec.decodeNoWrap(pubKeyBase64) }.getOrNull()
            ?: return KeySaveStatus.INVALID
        val valid = runCatching {
            KeyFactory.getInstance(KEY_ALG_EC).generatePublic(X509EncodedKeySpec(decoded))
        }.isSuccess
        if (!valid) return KeySaveStatus.INVALID

        val existing = getPeerPublicKeyBytes(peerId)
        if (existing != null && existing.contentEquals(decoded)) {
            return KeySaveStatus.UNCHANGED
        }
        val status = if (existing == null) KeySaveStatus.NEW_KEY else KeySaveStatus.KEY_CHANGED
        peerPubKeyCache[peerId] = decoded
        peerAesKeyCache.remove(peerId)
        vault.putBytes(peerKeyVaultName(peerId), decoded)
        return status
    }

    fun getPeerPublicKeyBytes(peerId: String): ByteArray? {
        peerPubKeyCache[peerId]?.let { return it }
        val loaded = vault.getBytes(peerKeyVaultName(peerId)) ?: return null
        peerPubKeyCache[peerId] = loaded
        return loaded
    }

    fun hasPeerPublicKey(peerId: String): Boolean = getPeerPublicKeyBytes(peerId) != null

    fun migratePeerKey(oldPeerId: String, newPeerId: String) {
        if (oldPeerId == newPeerId) return
        val oldPub = getPeerPublicKeyBytes(oldPeerId) ?: return
        if (getPeerPublicKeyBytes(newPeerId) == null) {
            peerPubKeyCache[newPeerId] = oldPub
            vault.putBytes(peerKeyVaultName(newPeerId), oldPub)
        }
        peerPubKeyCache.remove(oldPeerId)
        peerAesKeyCache.remove(oldPeerId)
        peerAesKeyCache.remove(newPeerId)
        vault.remove(peerKeyVaultName(oldPeerId))
    }

    fun derivePeerAesKey(myDeviceId: String, peerId: String): ByteArray? {
        peerAesKeyCache[peerId]?.let { return it }
        val peerPubBytes = getPeerPublicKeyBytes(peerId) ?: return null
        return runCatching {
            val myPair = getOrCreateIdentityKeyPair()
            val peerPub = KeyFactory.getInstance(KEY_ALG_EC)
                .generatePublic(X509EncodedKeySpec(peerPubBytes))
            val sharedSecret = performEcdh(myPair.private, peerPub)
            val orderedPair = if (myDeviceId <= peerId) {
                "$myDeviceId|$peerId"
            } else {
                "$peerId|$myDeviceId"
            }
            val info = "LANPulse-SessionKey-v1|$orderedPair".toByteArray(Charsets.UTF_8)
            val derived = hkdfSha256(
                ikm = sharedSecret,
                salt = HKDF_SALT,
                info = info,
                length = AES_KEY_BYTES
            )
            peerAesKeyCache[peerId] = derived
            derived
        }.getOrNull()
    }

    fun getOrCreateGroupKey(groupId: String): ByteArray {
        groupAesKeyCache[groupId]?.let { return it }
        val existing = vault.getBytes(groupKeyVaultName(groupId))
        if (existing != null && existing.size == AES_KEY_BYTES) {
            groupAesKeyCache[groupId] = existing
            return existing
        }
        val fresh = ByteArray(AES_KEY_BYTES).also { secureRandom.nextBytes(it) }
        vault.putBytes(groupKeyVaultName(groupId), fresh)
        groupAesKeyCache[groupId] = fresh
        return fresh
    }

    fun getGroupKeyIfExists(groupId: String): ByteArray? {
        groupAesKeyCache[groupId]?.let { return it }
        val loaded = vault.getBytes(groupKeyVaultName(groupId))
            ?.takeIf { it.size == AES_KEY_BYTES }
            ?: return null
        groupAesKeyCache[groupId] = loaded
        return loaded
    }

    fun storeGroupKey(groupId: String, keyBytes: ByteArray) {
        if (keyBytes.size != AES_KEY_BYTES) return
        val copy = keyBytes.copyOf()
        groupAesKeyCache[groupId] = copy
        vault.putBytes(groupKeyVaultName(groupId), copy)
    }

    fun deleteGroupKey(groupId: String) {
        groupAesKeyCache.remove(groupId)
        vault.remove(groupKeyVaultName(groupId))
    }

    fun encryptAesGcm(
        keyBytes: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray? = null
    ): ByteArray {
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null && aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(iv.size + encrypted.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(encrypted, 0, this, iv.size, encrypted.size)
        }
    }

    fun decryptAesGcm(
        keyBytes: ByteArray,
        ivAndCiphertext: ByteArray,
        aad: ByteArray? = null
    ): ByteArray? {
        if (ivAndCiphertext.size <= GCM_IV_BYTES + GCM_TAG_BYTES) return null
        return runCatching {
            val iv = ivAndCiphertext.copyOfRange(0, GCM_IV_BYTES)
            val cipherBytes = ivAndCiphertext.copyOfRange(GCM_IV_BYTES, ivAndCiphertext.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            if (aad != null && aad.isNotEmpty()) {
                cipher.updateAAD(aad)
            }
            cipher.doFinal(cipherBytes)
        }.getOrNull()
    }

    fun encryptStringWithKey(
        keyBytes: ByteArray,
        plaintext: String,
        aadContext: String
    ): String {
        val sealed = encryptAesGcm(
            keyBytes = keyBytes,
            plaintext = plaintext.toByteArray(Charsets.UTF_8),
            aad = aadContext.toByteArray(Charsets.UTF_8)
        )
        return base64Codec.encodeNoWrap(sealed)
    }

    fun decryptStringWithKey(
        keyBytes: ByteArray,
        encodedPayload: String,
        aadContext: String
    ): String? {
        val raw = runCatching { base64Codec.decodeNoWrap(encodedPayload) }.getOrNull() ?: return null
        val plain = decryptAesGcm(keyBytes, raw, aadContext.toByteArray(Charsets.UTF_8)) ?: return null
        return String(plain, Charsets.UTF_8)
    }

    @Throws(IOException::class)
    fun encryptFileToStream(
        keyBytes: ByteArray,
        streamMessageId: String,
        plainFile: File,
        output: DataOutputStream
    ) {
        val buffer = ByteArray(FILE_CHUNK_PLAIN_BYTES)
        var chunkIndex = 0
        FileInputStream(plainFile).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read == -1) break
                val plainChunk = if (read == buffer.size) buffer else buffer.copyOf(read)
                val aad = "$streamMessageId:$chunkIndex".toByteArray(Charsets.UTF_8)
                val encryptedChunk = encryptAesGcm(keyBytes, plainChunk, aad)
                output.writeInt(encryptedChunk.size)
                output.write(encryptedChunk)
                chunkIndex++
            }
        }
        // Zero-length sentinel terminates encrypted chunk stream cleanly
        output.writeInt(0)
        output.flush()
    }

    @Throws(IOException::class, SecurityException::class)
    fun decryptStreamToFile(
        keyBytes: ByteArray,
        streamMessageId: String,
        input: DataInputStream,
        destFile: File,
        maxPlainBytes: Long
    ) {
        var totalPlainBytes = 0L
        var chunkIndex = 0
        try {
            FileOutputStream(destFile).use { fos ->
                while (true) {
                    val cipherLen = try {
                        input.readInt()
                    } catch (e: EOFException) {
                        throw IOException("Encrypted file stream ended unexpectedly", e)
                    }
                    if (cipherLen == 0) break
                    if (cipherLen < GCM_IV_BYTES + GCM_TAG_BYTES || cipherLen > MAX_ENCRYPTED_CHUNK_BYTES) {
                        throw SecurityException("Invalid encrypted chunk size: $cipherLen")
                    }
                    val cipherBytes = ByteArray(cipherLen)
                    input.readFully(cipherBytes)

                    val aad = "$streamMessageId:$chunkIndex".toByteArray(Charsets.UTF_8)
                    val plainChunk = decryptAesGcm(keyBytes, cipherBytes, aad)
                        ?: throw SecurityException("File chunk authentication failed at chunk $chunkIndex")

                    totalPlainBytes += plainChunk.size
                    if (totalPlainBytes > maxPlainBytes) {
                        throw SecurityException("Decrypted stream exceeds declared max size")
                    }
                    fos.write(plainChunk)
                    chunkIndex++
                }
                fos.flush()
            }
        } catch (t: Throwable) {
            runCatching { destFile.delete() }
            throw t
        }
    }

    fun computePeerFingerprint(peerId: String): SecurityFingerprintInfo? {
        val peerPub = getPeerPublicKeyBytes(peerId) ?: return null
        val myPub = getMyPublicKeyBytes()

        val (first, second) = if (compareBytesUnsigned(myPub, peerPub) <= 0) {
            myPub to peerPub
        } else {
            peerPub to myPub
        }
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(FINGERPRINT_DOMAIN)
            update(first)
            update(second)
        }.digest()

        val groups = toTwelveFiveDigitGroups(digest)
        return SecurityFingerprintInfo(
            safetyNumberGroups = groups,
            formattedSafetyNumber = groups.chunked(4).joinToString("\n") { it.joinToString("  ") },
            myKeyDigestShort = shortKeyFingerprint(myPub),
            peerKeyDigestShort = shortKeyFingerprint(peerPub)
        )
    }

    fun computeOwnKeySummary(): String = shortKeyFingerprint(getMyPublicKeyBytes())

    private fun shortKeyFingerprint(pubKeyBytes: ByteArray): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(pubKeyBytes)
        return hash.take(8).joinToString("") { "%02X".format(it) }
            .chunked(4)
            .joinToString("-")
    }

    private fun toTwelveFiveDigitGroups(sha256: ByteArray): List<String> {
        // Expand 32-byte SHA-256 deterministically to build 12 5-digit blocks (60 digits)
        val extended = ByteArray(64)
        System.arraycopy(sha256, 0, extended, 0, 32)
        val secondHalf = MessageDigest.getInstance("SHA-256").digest(sha256)
        System.arraycopy(secondHalf, 0, extended, 32, 32)

        return (0 until 12).map { idx ->
            val offset = idx * 5
            var value = 0L
            for (b in 0 until 5) {
                value = (value shl 8) or (extended[offset + b].toLong() and 0xFFL)
            }
            val fiveDigits = (value and 0x7FFF_FFFF_FFFF_FFFFL) % 100_000L
            "%05d".format(java.util.Locale.US, fiveDigits)
        }
    }

    private fun performEcdh(privateKey: PrivateKey, publicKey: PublicKey): ByteArray {
        val agreement = KeyAgreement.getInstance(ECDH_ALGORITHM)
        agreement.init(privateKey)
        agreement.doPhase(publicKey, true)
        return agreement.generateSecret()
    }

    private fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int
    ): ByteArray {
        val mac = Mac.getInstance(HMAC_SHA256)
        mac.init(SecretKeySpec(salt, HMAC_SHA256))
        val prk = mac.doFinal(ikm)

        val result = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            mac.init(SecretKeySpec(prk, HMAC_SHA256))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val toCopy = minOf(t.size, length - offset)
            System.arraycopy(t, 0, result, offset, toCopy)
            offset += toCopy
            counter++
        }
        return result
    }

    private fun compareBytesUnsigned(a: ByteArray, b: ByteArray): Int {
        val minLen = minOf(a.size, b.size)
        for (i in 0 until minLen) {
            val ai = a[i].toInt() and 0xFF
            val bi = b[i].toInt() and 0xFF
            if (ai != bi) return ai - bi
        }
        return a.size - b.size
    }

    private fun peerKeyVaultName(peerId: String): String = "peer_pub_${safeKeySuffix(peerId)}"
    private fun groupKeyVaultName(groupId: String): String = "group_key_${safeKeySuffix(groupId)}"

    private fun safeKeySuffix(raw: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return hash.take(16).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val KEY_LOCAL_EC_PRIV = "e2ee_identity_ec_priv"
        private const val KEY_LOCAL_EC_PUB = "e2ee_identity_ec_pub"

        private const val KEY_ALG_EC = "EC"
        private const val EC_CURVE = "secp256r1"
        private const val ECDH_ALGORITHM = "ECDH"
        private const val HMAC_SHA256 = "HmacSHA256"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"

        private const val AES_KEY_BYTES = 32
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private const val FILE_CHUNK_PLAIN_BYTES = 32 * 1024
        private const val MAX_ENCRYPTED_CHUNK_BYTES = FILE_CHUNK_PLAIN_BYTES + 1024

        private val HKDF_SALT = "LANPulse-ECDH-Salt-v1".toByteArray(Charsets.UTF_8)
        private val FINGERPRINT_DOMAIN = "LANPulse-SafetyNumber-v1".toByteArray(Charsets.UTF_8)
    }
}
