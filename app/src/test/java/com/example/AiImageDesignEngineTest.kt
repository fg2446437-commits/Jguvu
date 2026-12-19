package com.example

import com.example.data.ai.AiImageDesignEngine
import com.example.data.ai.AiImageDesignStyle
import com.example.data.ai.AssistantNetworkContext
import com.example.data.ai.LocalGeminiEngine
import com.example.data.ai.YemeniDialectNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiImageDesignEngineTest {

    @Test
    fun testDetermineStyleFromPrompt() {
        assertEquals(
            AiImageDesignStyle.STUDIO_BACKDROP,
            AiImageDesignEngine.determineStyleFromPrompt("اعمل لي خلفية استوديو ناعمة")
        )
        assertEquals(
            AiImageDesignStyle.STUDIO_BACKDROP,
            AiImageDesignEngine.determineStyleFromPrompt("عزل الخلفية وبورتريه احترافي")
        )
        assertEquals(
            AiImageDesignStyle.ELEGANT_FRAME,
            AiImageDesignEngine.determineStyleFromPrompt("صممها كبطاقة أنيقة مع شعار وإطار")
        )
        assertEquals(
            AiImageDesignStyle.VIBRANT_ART,
            AiImageDesignEngine.determineStyleFromPrompt("تطبيق نمط فني سينمائي وألوان حيوية")
        )
        assertEquals(
            AiImageDesignStyle.ENHANCE,
            AiImageDesignEngine.determineStyleFromPrompt("تحسين جودة وإضاءة ووضوح الصورة")
        )
    }

    @Test
    fun testGeminiHybridAndPhotoQueries() {
        val replyImage = LocalGeminiEngine.generateReply(
            query = "كيف أصمم صورة بالذكاء الاصطناعي؟",
            context = AssistantNetworkContext(isConnected = true, isServiceRunning = true)
        )
        assertTrue(replyImage.contains("تصميم") || replyImage.contains("صورة"))

        val replyHybrid = LocalGeminiEngine.generateReply(
            query = "ما هو الوضع الهجين في التطبيق؟",
            context = AssistantNetworkContext(isConnected = true, isServiceRunning = true)
        )
        assertTrue(replyHybrid.contains("هجين") || replyHybrid.contains("الشبكة المحلية"))
    }

    @Test
    fun testYemeniDialectComprehensionAndFractions() {
        val clean = YemeniDialectNormalizer.cleanAndNormalize("يا خبير اشتي اعرف كيف اسوي دراسة جدوى لمشروعي")
        assertTrue(clean.contains("دراسه جدوي") || clean.contains("مشروع"))

        val replyGreeting = LocalGeminiEngine.generateReply("حياك الله يا خبير كيفك اليوم")
        assertTrue(replyGreeting.contains("الله يحييك") || replyGreeting.contains("بخير"))

        val replyFraction = LocalGeminiEngine.generateReply("كم ثلث 150؟")
        assertTrue(replyFraction.contains("50"))

        val replyQuarter = LocalGeminiEngine.generateReply("ابسر لي ربع 800")
        assertTrue(replyQuarter.contains("200"))

        val replyTankVolume = LocalGeminiEngine.generateReply("احسب لي حجم خزان طوله 4 وعرضه 3 وارتفاعه 2")
        assertTrue(replyTankVolume.contains("24"))

        val replyTech = LocalGeminiEngine.generateReply("ايش الفرق بين بروتوكول tcp و udp في الشبكة؟")
        assertTrue(replyTech.contains("TCP") || replyTech.contains("UDP") || replyTech.contains("45455"))

        val replyBusiness = LocalGeminiEngine.generateReply("كيف ادرس جدوى مشروعي التجاري؟")
        assertTrue(replyBusiness.contains("التكاليف") || replyBusiness.contains("جدوى"))
    }
}
