package com.example

import com.example.data.ai.AssistantNetworkContext
import com.example.data.ai.LocalGeminiEngine
import com.example.data.security.Base64Codec
import com.example.data.security.KeySaveStatus
import com.example.data.security.LanCryptoManager
import com.example.data.security.SecureStorageBackend
import com.example.data.security.SecurityWatchdog
import com.example.data.security.WatchdogSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class LocalGeminiEngineTest {

    private val defaultContext = AssistantNetworkContext(
        deviceName = "Samsung-S24-Test",
        localIp = "192.168.43.88",
        isConnected = true,
        onlineCount = 3,
        isServiceRunning = true
    )

    @Test
    fun mathPercentagesAreasAndConversionsReturnClearResultWithStep() {
        val pctReply = LocalGeminiEngine.generateReply("احسب 15% من 480", defaultContext)
        assertTrue(pctReply.contains("72"))
        assertTrue(pctReply.contains("التوضيح"))

        val discountReply = LocalGeminiEngine.generateReply("خصم 25% من 800", defaultContext)
        assertTrue(discountReply.contains("600"))

        val exprReply = LocalGeminiEngine.generateReply("(١٢٠ + ٨٠) × ٣ ÷ ٤", defaultContext)
        assertTrue(exprReply.contains("150"))

        val sqrtReply = LocalGeminiEngine.generateReply("ما هو جذر 144؟", defaultContext)
        assertTrue(sqrtReply.contains("12"))

        val areaReply = LocalGeminiEngine.generateReply("احسب مساحة مستطيل طوله 10 وعرضه 5", defaultContext)
        assertTrue(areaReply.contains("50"))

        val kmToMile = LocalGeminiEngine.generateReply("حوّل 25 كم إلى ميل", defaultContext)
        assertTrue(kmToMile.contains("15.534"))
        assertTrue(kmToMile.contains("ميل"))

        val kamInterrogative = LocalGeminiEngine.generateReply("كم تساوي 5 كيلو جرام بالجرام؟", defaultContext)
        assertTrue(kamInterrogative.contains("5000"))
        assertTrue(kamInterrogative.contains("جرام"))

        val tempReply = LocalGeminiEngine.generateReply("حول 30 مئوية إلى فهرنهايت", defaultContext)
        assertTrue(tempReply.contains("86"))
    }

    @Test
    fun casualWorkAndFallbackRepliesAvoidIpAndDeviceBoilerplate() {
        val queries = listOf(
            "السلام عليكم",
            "أهلاً",
            "ههه",
            "اختبار",
            "نظّم مهام يومي للعمل",
            "اكتب رسالة اعتذار رسمية",
            "عندي فكرة مشروع تجاري بسيط",
            "كلمات غير مفهومة عشوائية تماماً"
        )

        for (q in queries) {
            val reply = LocalGeminiEngine.generateReply(q, defaultContext)
            assertFalse("Reply for '$q' leaked IP: $reply", reply.contains(defaultContext.localIp))
            assertFalse("Reply for '$q' leaked device name: $reply", reply.contains(defaultContext.deviceName))
            assertFalse("Reply for '$q' used old static fallback: $reply", reply.contains("لم ألتقط موضوعاً محدداً"))
        }
    }

    @Test
    fun arbitraryFreeFormDialectAndBudgetTextProducesStructuredHelpfulOutput() {
        val messyNotes = "أشتي أرتب شغلي بكرة الصبح أراجع الموردين، وبعدين أضبط حسابات المحل، وأشوف العمال"
        val organized = LocalGeminiEngine.generateReply(messyNotes, defaultContext)
        assertFalse(organized.contains("لم ألتقط موضوعاً محدداً"))
        assertFalse(organized.contains(defaultContext.localIp))
        assertTrue(organized.contains("الموردين") || organized.contains("حسابات"))

        val budgetPrompt = "احسب لي التكاليف: إيجار 500، كهرباء 150، إنترنت 50"
        val budgetReply = LocalGeminiEngine.generateReply(budgetPrompt, defaultContext)
        assertTrue("Expected total 700 in budget reply: $budgetReply", budgetReply.contains("700"))

        val contractReply = LocalGeminiEngine.generateReply("صغ لي عقد اتفاق صيانة بين شركة النور وورشة الأمل", defaultContext)
        assertFalse(contractReply.contains(defaultContext.localIp))
        assertTrue(contractReply.contains("الاتفاق") || contractReply.contains("عقد"))
    }

    @Test
    fun explicitNetworkQueryShowsIpAndSecurityAlertsSurfaceCleanly() {
        val netReply = LocalGeminiEngine.generateReply("ما هو عنوان IP وحالة الشبكة؟", defaultContext)
        assertTrue(netReply.contains(defaultContext.localIp))
        assertTrue(netReply.contains(defaultContext.deviceName))

        val watchdog = SecurityWatchdog()
        val first = watchdog.reportAlert(
            dedupKey = "non_e2ee:192.168.43.99",
            title = "محاولة دخول غير مشفرة",
            message = "تم صد محاولة اتصال غير مشفرة من 192.168.43.99.",
            severity = WatchdogSeverity.WARNING,
            sourceHint = "192.168.43.99",
            cooldownMs = 25_000L,
            nowMillis = 10_000L
        )
        assertNotNull(first)

        // Duplicate within cooldown window is suppressed
        val duplicate = watchdog.reportAlert(
            dedupKey = "non_e2ee:192.168.43.99",
            title = "محاولة دخول غير مشفرة",
            message = "تكرار",
            severity = WatchdogSeverity.WARNING,
            cooldownMs = 25_000L,
            nowMillis = 15_000L
        )
        assertNull(duplicate)

        val secReply = LocalGeminiEngine.generateReply(
            "هل الشبكة آمنة؟",
            defaultContext.copy(securityAlerts = watchdog.alerts.value)
        )
        assertTrue(secReply.contains("محاولة دخول غير مشفرة"))
        assertTrue(secReply.contains("192.168.43.99"))
    }

    @Test
    fun cryptoManagerDetectsUnexpectedPeerKeyChange() {
        val codec = object : Base64Codec {
            override fun encodeNoWrap(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
            override fun decodeNoWrap(encoded: String): ByteArray = Base64.getDecoder().decode(encoded)
        }
        val map = LinkedHashMap<String, ByteArray>()
        val vault = object : SecureStorageBackend {
            override fun putString(key: String, value: String) { map[key] = value.toByteArray() }
            override fun getString(key: String): String? = map[key]?.let { String(it) }
            override fun putBytes(key: String, value: ByteArray) { map[key] = value.copyOf() }
            override fun getBytes(key: String): ByteArray? = map[key]?.copyOf()
            override fun remove(key: String) { map.remove(key) }
            override fun contains(key: String): Boolean = map.containsKey(key)
        }
        val alice = LanCryptoManager(vault, codec)
        val bob1 = LanCryptoManager(object : SecureStorageBackend {
            private val m = LinkedHashMap<String, ByteArray>()
            override fun putString(key: String, value: String) { m[key] = value.toByteArray() }
            override fun getString(key: String): String? = m[key]?.let { String(it) }
            override fun putBytes(key: String, value: ByteArray) { m[key] = value.copyOf() }
            override fun getBytes(key: String): ByteArray? = m[key]?.copyOf()
            override fun remove(key: String) { m.remove(key) }
            override fun contains(key: String): Boolean = m.containsKey(key)
        }, codec)
        val bob2 = LanCryptoManager(object : SecureStorageBackend {
            private val m = LinkedHashMap<String, ByteArray>()
            override fun putString(key: String, value: String) { m[key] = value.toByteArray() }
            override fun getString(key: String): String? = m[key]?.let { String(it) }
            override fun putBytes(key: String, value: ByteArray) { m[key] = value.copyOf() }
            override fun getBytes(key: String): ByteArray? = m[key]?.copyOf()
            override fun remove(key: String) { m.remove(key) }
            override fun contains(key: String): Boolean = m.containsKey(key)
        }, codec)

        assertEquals(KeySaveStatus.NEW_KEY, alice.savePeerPublicKeyWithStatus("peer-bob", bob1.getMyPublicKeyBase64()))
        assertEquals(KeySaveStatus.UNCHANGED, alice.savePeerPublicKeyWithStatus("peer-bob", bob1.getMyPublicKeyBase64()))
        assertEquals(KeySaveStatus.KEY_CHANGED, alice.savePeerPublicKeyWithStatus("peer-bob", bob2.getMyPublicKeyBase64()))
    }
}
