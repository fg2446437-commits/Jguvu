package com.example

import com.example.data.ai.AssistantNetworkContext
import com.example.data.ai.DocumentExportFormat
import com.example.data.ai.DocumentPlanBuilder
import com.example.data.ai.FieldAndEnterpriseAnalyzer
import com.example.data.ai.LocalGeminiEngine
import com.example.data.ai.OoxmlSpreadsheetWriter
import com.example.data.ai.OoxmlWordWriter
import com.example.data.ai.VoiceAndChatIntelligence
import com.example.data.local.MessageEntity
import com.example.data.network.LanProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class RuralAndEnterpriseAiTest {

    private val netCtx = AssistantNetworkContext(
        deviceName = "Field-Device-01",
        localIp = "192.168.43.10",
        isConnected = true,
        onlineCount = 2,
        isServiceRunning = true
    )

    @Test
    fun ruralLandPumpGeneratorAndFleetCalculationsWorkOffline() {
        val landReply = LocalGeminiEngine.generateReply("حوّل 20 لبنة عشاري بالمتر المربع", netCtx)
        assertTrue(landReply.contains("888.89"))
        assertTrue(landReply.contains("فدان"))

        val pumpReply = LocalGeminiEngine.generateReply("حساب غطاس بئر عمق 100 متر و50 م3", netCtx)
        assertTrue(pumpReply.contains("غطاس"))
        assertTrue(pumpReply.contains("لوحاً شمسياً"))

        val genReply = LocalGeminiEngine.generateReply("مولد 100 KVA تحميل 75% وخزان 200 لتر", netCtx)
        assertTrue(genReply.contains("80 كيلوواط"))
        assertTrue(genReply.contains("لتر/ساعة"))
        assertTrue(genReply.contains("ساعة تشغيل"))

        val concreteReply = LocalGeminiEngine.generateReply("احسب مواد خرسانة 6 متر مكعب", netCtx)
        assertTrue(concreteReply.contains("42 كيس"))

        val fleetReply = LocalGeminiEngine.generateReply("وقود سيارة مسافة 240 كم استهلكت 20 لتر بسعر 1200", netCtx)
        assertTrue(fleetReply.contains("12 كم/لتر"))
        assertTrue(fleetReply.contains("24000"))
    }

    @Test
    fun deepEnterpriseFieldTranscriptExtractsDecisionsTasksTotalsAndExportsValidArchives() {
        val longTranscript = """
            تقرير زيارة مشروع بئر الوادي الغربي والاجتماع الميداني:
            تم اعتماد خطة الصيانة الأسبوعية لشبكة الري الرئيسية.
            تقرر شراء كابلات نحاسية عازلة غداً.
            على المهندس خالد فحص لوحة الانفرتر عاجل اليوم لوجود ضعف في الفولتية.
            يتولى المشرف سالم متابعة نقص المخزون في قطع غيار الفلاتر نهاية الأسبوع.
            المصاريف الفعلية:
            ديزل: 45000
            أجور عمال: 60000
            إسمنت: 15000
        """.trimIndent()

        val analysis = FieldAndEnterpriseAnalyzer.analyze(longTranscript)
        assertTrue(analysis.decisions.size >= 2)
        assertTrue(analysis.actionItems.isNotEmpty())
        assertTrue(analysis.actionItems.any { it.owner.contains("خالد") || it.owner.contains("سالم") })
        assertTrue(analysis.risks.isNotEmpty())
        assertNotNull(analysis.totalNumericValue)
        // 45000 + 60000 + 15000 = 120000
        assertEquals(120_000.0, analysis.totalNumericValue ?: 0.0, 0.01)

        val reply = LocalGeminiEngine.generateReply(longTranscript, netCtx)
        assertTrue(reply.contains("120000"))
        assertTrue(reply.contains("القرارات"))
        assertTrue(reply.contains("المهام"))
        assertFalse(reply.contains(netCtx.localIp))

        val xlsxPlan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = "صدّره Excel",
            format = DocumentExportFormat.XLSX,
            contextReply = longTranscript
        )
        assertTrue(xlsxPlan.tableRows.size >= 3)
        val xlsxBytes = OoxmlSpreadsheetWriter.writeXlsxToBytes(xlsxPlan)
        assertTrue(xlsxBytes.size > 600)

        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertTrue(entries.getValue("xl/worksheets/sheet1.xml").contains("<f>SUM("))

        val docxPlan = analysis.toStructuredDocumentData(DocumentExportFormat.DOCX)
        val docxBytes = OoxmlWordWriter.writeDocxToBytes(docxPlan)
        assertTrue(docxBytes.size > 600)
    }

    @Test
    fun chatThreadIntelligenceSummarizesMultiSenderMessagesAndVoiceCounts() {
        val now = 1_730_000_000_000L
        val msgs = listOf(
            MessageEntity(
                messageId = "m1",
                chatId = "grp_1",
                senderId = "u1",
                senderName = "المشرف أحمد",
                receiverId = "grp_1",
                chatType = LanProtocol.CHAT_TYPE_GROUP_CUSTOM,
                type = LanProtocol.MSG_TYPE_TEXT,
                content = "تم اعتماد توريد البذور والسماد للقرية الشمالية اليوم.",
                timestamp = now - 3000L,
                status = LanProtocol.STATUS_DELIVERED,
                isOutgoing = false
            ),
            MessageEntity(
                messageId = "m2",
                chatId = "grp_1",
                senderId = "u2",
                senderName = "أنا",
                receiverId = "grp_1",
                chatType = LanProtocol.CHAT_TYPE_GROUP_CUSTOM,
                type = LanProtocol.MSG_TYPE_TEXT,
                content = "على الأخ طارق تسليم فاتورة الديزل 25000 ريال وفحص عطل المولد عاجل.",
                timestamp = now - 2000L,
                status = LanProtocol.STATUS_SENT,
                isOutgoing = true
            ),
            MessageEntity(
                messageId = "m3",
                chatId = "grp_1",
                senderId = "u1",
                senderName = "المشرف أحمد",
                receiverId = "grp_1",
                chatType = LanProtocol.CHAT_TYPE_GROUP_CUSTOM,
                type = LanProtocol.MSG_TYPE_VOICE,
                content = "0:42",
                timestamp = now - 1000L,
                status = LanProtocol.STATUS_DELIVERED,
                isOutgoing = false
            )
        )

        val report = VoiceAndChatIntelligence.analyzeConversationMessages(
            chatTitle = "فريق الريف الميداني",
            messages = msgs,
            myDeviceName = "مكتب الشركة"
        )
        assertEquals(3, report.totalMessages)
        assertEquals(2, report.textCount)
        assertEquals(1, report.voiceCount)
        assertTrue(report.participants.contains("المشرف أحمد"))
        assertTrue(report.participants.contains("مكتب الشركة"))
        assertTrue(report.analysis.decisions.isNotEmpty())
        assertTrue(report.analysis.risks.isNotEmpty())
        assertTrue(report.assistantSummary.contains("25000"))
    }

    @Test
    fun encyclopedicCivilMilitaryAndGeopoliticalIntelligenceWorksOffline() {
        val militaryReply = LocalGeminiEngine.generateReply("ما هي مبادئ الحرب والاستراتيجية العسكرية وتكتيكات OCOKA؟", netCtx)
        assertTrue(militaryReply.contains("فن الحرب") || militaryReply.contains("OCOKA"))
        assertTrue(militaryReply.contains("حشد القوة") || militaryReply.contains("المناورة"))
        assertFalse(militaryReply.contains(netCtx.localIp))

        val geoReply = LocalGeminiEngine.generateReply("التحليل الجيوسياسي لموقع اليمن ومضيق باب المندب والبحر الأحمر", netCtx)
        assertTrue(geoReply.contains("باب المندب"))
        assertTrue(geoReply.contains("التجارة العالمية") || geoReply.contains("البحر الأحمر"))
        assertFalse(geoReply.contains(netCtx.localIp))

        val civilProtectionReply = LocalGeminiEngine.generateReply("خطة طوارئ وحماية مدنية وتأمين منشأة عند انقطاع الاتصالات", netCtx)
        assertTrue(civilProtectionReply.contains("الحماية المدنية") || civilProtectionReply.contains("طوارئ"))
        assertTrue(civilProtectionReply.contains("سند") || civilProtectionReply.contains("الملجأ") || civilProtectionReply.contains("الإخلاء"))

        val econReply = LocalGeminiEngine.generateReply("كيف أحمي تجارتي من التضخم وتقلبات سعر الصرف؟", netCtx)
        assertTrue(econReply.contains("التضخم") || econReply.contains("التحوط") || econReply.contains("السيولة"))

        val communityReply = LocalGeminiEngine.generateReply("كيف ننظم صندوق تكافل اجتماعي وحل النزاعات؟", netCtx)
        assertTrue(communityReply.contains("التكافل") || communityReply.contains("الصلح") || communityReply.contains("التحكيم"))

        val internationalReply = LocalGeminiEngine.generateReply("ما هي تحولات النظام العالمي متعدد الأقطاب وممرات الملاحة والدبلوماسية؟", netCtx)
        assertTrue(internationalReply.contains("متعدد الأقطاب"))
        assertTrue(internationalReply.contains("BATNA") || internationalReply.contains("الممرات البحرية"))

        val legalCyberReply = LocalGeminiEngine.generateReply("كيف نضمن التوثيق القانوني والأمن السيبراني وحماية البيانات؟", netCtx)
        assertTrue(legalCyberReply.contains("عقود مؤرخة") || legalCyberReply.contains("التوثيق"))
        assertTrue(legalCyberReply.contains("AES-256-GCM"))

        val horizonReply = LocalGeminiEngine.generateReply("ساعدني على توسيع المدارك وتطوير الأفكار وبناء خطة شاملة بالمبادئ الأولى", netCtx)
        assertTrue(horizonReply.contains("المبادئ الأولى") || horizonReply.contains("First Principles"))
        assertTrue(horizonReply.contains("السيناريوهات"))

        val multiDomainReply = LocalGeminiEngine.generateReply(
            "حلل لي أحداث اليمن، والوضع الدولي، والاقتصاد، والجانب العسكري، وخطط الحماية المدنية، وتوسيع المدارك",
            netCtx
        )
        assertTrue(multiDomainReply.contains("متعددة الأبعاد"))
        assertTrue(multiDomainReply.contains("باب المندب"))
        assertTrue(multiDomainReply.contains("التضخم") || multiDomainReply.contains("الإمداد"))
        assertTrue(multiDomainReply.contains("OCOKA") || multiDomainReply.contains("الحرب"))
        assertTrue(multiDomainReply.contains("الحماية المدنية"))
        assertFalse(multiDomainReply.contains(netCtx.localIp))
    }
}
