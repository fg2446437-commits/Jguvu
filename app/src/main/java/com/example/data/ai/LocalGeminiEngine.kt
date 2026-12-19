package com.example.data.ai

import com.example.data.security.SecurityWatchdogAlert
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

data class AssistantNetworkContext(
    val deviceName: String = "",
    val localIp: String = "0.0.0.0",
    val isConnected: Boolean = false,
    val onlineCount: Int = 0,
    val isServiceRunning: Boolean = false,
    val securityAlerts: List<SecurityWatchdogAlert> = emptyList()
)

object LocalGeminiEngine {

    fun generateReply(
        query: String,
        context: AssistantNetworkContext = AssistantNetworkContext()
    ): String {
        val rawTrimmed = query.trim()
        val rawNormalized = normalizeDigitsAndPunctuation(rawTrimmed)
        if (rawNormalized.isBlank()) {
            return "اكتب سؤالك أو مسألتك وسأساعدك فوراً."
        }

        val dialectCleaned = YemeniDialectNormalizer.cleanAndNormalize(rawNormalized)
        val q = normalizeArabic(rawNormalized)

        // 1. Specialized rural/field engineering calculators & general math, percentages, areas, fractions, volumes, and unit conversions
        RuralAndFieldEngineeringEngine.trySolvePriorityDomainCalculators(rawNormalized, q, dialectCleaned)?.let { return it }
        trySolveCalculationOrConversion(rawNormalized, q)?.let { return it }
        ComprehensiveKnowledgeBase.trySolveFractionsAndVolumes(rawNormalized, q)?.let { return it }
        ComprehensiveKnowledgeBase.trySolveFractionsAndVolumes(rawNormalized, dialectCleaned)?.let { return it }

        // 2. Concise greetings, short messages, & playful/casual banter with Yemeni dialect support
        tryHandleCasualAndShort(q, dialectCleaned)?.let { return it }

        // 3. Explicit network / IP diagnostics (ONLY when asked)
        if (isExplicitNetworkStatusQuery(q) || isExplicitNetworkStatusQuery(dialectCleaned)) {
            val stateLabel = if (context.isConnected) {
                "متصل (${context.onlineCount} جهاز قريب)"
            } else {
                "غير متصل بشبكة محلية حالياً"
            }
            val alertLine = context.securityAlerts.firstOrNull()?.let {
                "\n• تنبيه أمني حديث: ${it.title} — ${it.message}"
            }.orEmpty()
            return "حالة شبكتك الآن:\n" +
                "• الجهاز: ${context.deviceName.ifBlank { "غير محدد" }}\n" +
                "• العنوان المحلي: ${context.localIp}\n" +
                "• الاتصال: $stateLabel\n" +
                "• خدمة الخلفية: ${if (context.isServiceRunning) "نشطة" else "متوقفة"}" +
                alertLine
        }

        // 4. Security & watchdog status inquiry
        if (q.hasAny("مراقب", "تنبيه", "تحذير", "اختراق", "تطفل", "فحص الامان", "الشبكه امنه", "هل الشبكه امنه") ||
            dialectCleaned.hasAny("مراقب", "تنبيه", "اختراق", "تطفل", "فحص الامان", "الشبكه امنه")) {
            return formatSecurityWatchdogSummary(context.securityAlerts)
        }

        // 5. Rural, Agricultural, Solar/Pump, Generator & Field Engineering Intelligence
        if (rawNormalized.length < 220) {
            RuralAndFieldEngineeringEngine.tryAnswer(rawNormalized, q, dialectCleaned)?.let { return it }
        }

        // 6. If user supplied multi-clause notes, explicit organization request, or itemized budget/numbers,
        // prioritize drafting or analyzing their actual content directly rather than returning generic topic blurbs
        val hasExplicitOrganizeCue = Regex("""(?:^|\s)(?:رتب|رتّب|نظم|نظّم|لخص|لخّص|ملخص|قسم|قسّم)(?:\s|$)""")
            .containsMatchIn(q) ||
            Regex("""(?:^|\s)(?:رتب|رتّب|نظم|نظّم|لخص|لخّص|قسم|قسّم)(?:\s|$)""")
                .containsMatchIn(dialectCleaned)
        val itemizedCount = extractItemizedRows(rawNormalized).size
        val hasTranscriptOrActionMarkers = rawNormalized.contains('\n') ||
            q.hasAny(
                "تم اعتماد", "تقرر", "على المهندس", "يتولى", "تقرير ميداني",
                "محضر اجتماع", "كشف مصاريف", "تصفيه عهده", "بلاغ صيانه", "تفريغ", "رساله صوتيه"
            )
        val hasMultiClauseOrItemizedData = splitFreeTextIntoClauses(rawNormalized).size >= 2 ||
            itemizedCount >= 2 ||
            FieldAndEnterpriseAnalyzer.shouldRunDeepAnalysis(rawNormalized, q, dialectCleaned) ||
            hasExplicitOrganizeCue

        if (!hasMultiClauseOrItemizedData) {
            // 7. Comprehensive Encyclopedic Knowledge: Civil, Economic, Military, Strategic, Legal & Geopolitical
            EncyclopedicStrategicEngine.tryAnswer(rawNormalized, q, dialectCleaned)?.let { return it }

            // 8. Comprehensive Knowledge: Business & Projects
            ComprehensiveKnowledgeBase.tryAnswerBusinessAndProjects(dialectCleaned)?.let { return it }
            ComprehensiveKnowledgeBase.tryAnswerBusinessAndProjects(q)?.let { return it }

            // 9. Comprehensive Knowledge: Programming, Tech & Networks
            ComprehensiveKnowledgeBase.tryAnswerProgrammingAndTech(dialectCleaned)?.let { return it }
            ComprehensiveKnowledgeBase.tryAnswerProgrammingAndTech(q)?.let { return it }

            // 10. Comprehensive Knowledge: Study, Summaries & Comparisons
            ComprehensiveKnowledgeBase.tryAnswerStudyAndExplanation(dialectCleaned)?.let { return it }
            ComprehensiveKnowledgeBase.tryAnswerStudyAndExplanation(q)?.let { return it }

            ComprehensiveKnowledgeBase.tryAnswerStrategicAndSecurityPlanning(dialectCleaned)?.let { return it }
            ComprehensiveKnowledgeBase.tryAnswerStrategicAndSecurityPlanning(q)?.let { return it }
        } else if (itemizedCount < 2 && !hasTranscriptOrActionMarkers && !hasExplicitOrganizeCue) {
            EncyclopedicStrategicEngine.tryAnswer(rawNormalized, q, dialectCleaned)?.let { return it }
        }

        // 10. Practical Life, Work, Productivity, Drafting, Finance & Study intelligence
        tryAnswerDailyLifeAndWork(rawNormalized, q, hasMultiClauseOrItemizedData)?.let { return it }
        tryAnswerDailyLifeAndWork(rawNormalized, dialectCleaned, hasMultiClauseOrItemizedData)?.let { return it }

        // 11. LANPulse App guidance (only when genuinely asking about app usage)
        if (!hasMultiClauseOrItemizedData) {
            tryAnswerAppHelp(dialectCleaned)?.let { return it }
            tryAnswerAppHelp(q)?.let { return it }
        }

        // 12. Intelligent free-form analysis, structuring & problem-solving (no static boilerplate or IP dump)
        return analyzeAndRespondFreely(rawNormalized, q, dialectCleaned)
    }

    private fun formatSecurityWatchdogSummary(alerts: List<SecurityWatchdogAlert>): String {
        if (alerts.isEmpty()) {
            return "حالة الشبكة والاتصال مستقرة وتعمل بكفاءة ولا توجد تنبيهات اتصال حالياً."
        }
        val latest = alerts.take(3).joinToString("\n") { "• ${it.title}: ${it.message}" }
        return "سجل تنبيهات الاتصال (${alerts.size}):\n$latest"
    }

    private fun isExplicitNetworkStatusQuery(q: String): Boolean {
        return q.hasAny(
            "عنوان ip", "عنواني", "عنوان الجهاز", "ايش الاي بي", "كم الاي بي", "ما هو الاي بي",
            "حاله الشبكه", "معلومات الشبكه", "فحص الشبكه", "كم متصل", "الاجهزه المتصله",
            "حاله الاتصال المحلي", "رقم الاي بي"
        )
    }

    private fun tryHandleCasualAndShort(q: String, dialect: String = ""): String? {
        // Pure emojis or very short punctuation
        if (q.isBlank() || q.all { !it.isLetterOrDigit() }) {
            return "حاضر معك! كيف أقدر أساعدك؟"
        }

        return when {
            // Warm Yemeni greetings & honorifics
            (q.hasAny("حياك", "ارحب", "قواك الله", "الله يقويك") || dialect.hasAny("حياك", "ارحب", "قواك الله", "الله يقويك")) && q.length <= 40 -> {
                "الله يحييك ويبقيك يا غالي! أهلاً وسهلاً بك، أنا معك وجاهز لأي خدمة أو سؤال."
            }
            (q.hasAny("سابر", "ناهي", "حالي", "قوه", "بيض الله وجهك") || dialect.hasAny("سابر", "ناهي", "حالي", "قوه")) && q.length <= 40 -> {
                "تسلم ويسلم رأسك! بالخدمة دائماً، متى ما احتجت أي شيء أنا موجود."
            }
            q.hasAny("السلام عليكم", "سلام عليكم", "السلام") && q.length <= 36 -> {
                "وعليكم السلام ورحمة الله وبركاته! أهلاً بك، كيف أقدر أساعدك اليوم؟"
            }
            q.hasAny("صباح الخير", "صباح النور", "يسعد صباحك", "صبحك بالخير") && q.length <= 36 -> {
                "صباح النور والبركة! أتمنى لك يوماً مثمراً وموفقاً."
            }
            q.hasAny("مساء الخير", "مساء النور", "يسعد مساك", "مساك بالخير") && q.length <= 36 -> {
                "مساء النور والسرور! كيف أخدمك اليوم؟"
            }
            q in setOf("اهلا", "مرحبا", "هلا", "اهلين", "مراحب", "هاي", "hello", "hi", "الو", "السلام") ||
                (q.hasAny("اهلا", "مرحبا", "هلا", "اهلين") && q.length <= 22 && !q.hasAny("كيف", "احسب", "مشروع")) -> {
                "أهلاً وسهلاً! كيف أقدر أساعدك اليوم؟"
            }
            q.hasAny("كيف حالك", "شلونك", "اخبارك", "كيفك", "عامل ايه", "وش اخبارك", "شخبارك", "علومك", "كيف الامور", "كيف الدنيا معك") -> {
                "بخير ونعمة وعافية والحمد لله! جاهز لمساعدتك في أي حساب أو فكرة أو مهمة — أنت كيف أمورك؟"
            }
            q.hasAny("شكرا", "مشكور", "يعطيك العافيه", "يسلمو", "تسلم", "ما قصرت", "جزاك الله", "الله يحفظك", "يسعدك ربي") -> {
                "العفو، يسعدني مساعدتك دائماً!"
            }
            q.hasAny("مع السلامه", "الى اللقاء", "باي", "وداعا", "تصبح على خير", "في امان الله") -> {
                "في أمان الله وحفظه! موجود متى ما احتجتني."
            }
            q in setOf("تمام", "طيب", "ماشي", "اوكي", "ok", "حلو", "ممتاز", "جميل", "كفو", "عاش") -> {
                "ممتاز! هل هناك شيء آخر تحب ننجزه معاً؟"
            }
            q.hasAny("ايش رايك", "مو رايك", "شورك", "وش تشوف", "انصحني") && q.length <= 30 -> {
                "أبشر برأيي ومشورتي؛ اشرح لي الموضوع أو الخيارات المتاحة وسأعطيك خلاصة عملية تفيدك فوراً."
            }
            q in setOf("اختبار", "تجربه", "تست", "test", "الوو") -> {
                "أسمعك بوضوح وجاهز! جرّب أن تعطيني مسألة حسابية أو فكرة عمل أو سؤالاً سريعاً."
            }
            q.hasAny("ههه", "لول", "ضحك", "مضحك") && q.length <= 24 -> {
                "دوم الضحكة! في إيش نبدأ الآن؟"
            }
            q.hasAny("نكته", "طرفه", "اضحكني", "فرفشه") -> {
                "طلب مهندس من الذكاء الاصطناعي ترتيب غرفته فكتب له: «ابدأ برمي الأكواب الفارغة من المكتب قبل أن تصبح قاعدة بيانات»!"
            }
            q.hasAny("زهقان", "ملل", "طفشان", "ضجران") -> {
                "جرّب قاعدة الـ 5 دقائق: اختر مهمة مؤجلة وتعهّد بالعمل عليها 5 دقائق فقط — غالباً ستكملها بدون ملل، أو اسألني لغزاً حسابياً ننشّط به الذهن!"
            }
            q.hasAny("تعبان", "مرهق", "ارهاق") && !q.hasAny("نوم", "علاج") -> {
                "خذ استراحة قصيرة لـ 10 دقائق بعيداً عن الشاشة، واشرب كوب ماء — التركيز يرجع أسرع بعد راحة قصيرة."
            }
            q.hasAny("من انت", "مين انت", "عرفني بنفسك", "ما اسمك", "وش اسمك", "من تكون", "من صنعك", "من برمجك") -> {
                "أنا «مساعد سند للذكاء الاصطناعي»، أعمل محلياً على جهازك دون الحاجة للإنترنت.\n" +
                    "أساعدك في الحسابات والوحدات، تنظيم العمل والمهام، إنشاء ملفات PDF وExcel وWord، صياغة الرسائل، والاستشارات اليومية."
            }
            else -> null
        }
    }

    private fun tryAnswerDailyLifeAndWork(
        raw: String,
        q: String,
        hasMultiClauseOrItemizedData: Boolean = false
    ): String? {
        return when {
            // Writing & drafting Arabic messages, letters, contracts, proposals (always handle personalized drafting)
            q.hasAny(
                "اكتب رساله", "صياغه", "رساله اعتذار", "دعوه اجتماع", "اعلان",
                "رساله شكر", "رساله عمل", "ايميل", "بريد", "تقرير مختصر",
                "اكتب عقد", "صغ عقد", "صغ لي عقد", "صيغ عقد", "عقد اتفاق", "عرض سعر", "خطاب رسمي"
            ) -> {
                draftContextualLetterOrContract(raw)
            }

            // Let analyzeAndRespondFreely handle multi-clause task lists or itemized calculations
            hasMultiClauseOrItemizedData -> null

            // Productivity, time management & tasks
            q.hasAny("تنظيم الوقت", "اداره الوقت", "اداره المهام", "تنظيم المهام", "جدول يومي", "نظم مهامي", "نظم يومي", "انتاجيه", "تسويف", "تاخير", "اولويات", "تركيز") -> {
                "طريقة عملية وبسيطة لتنظيم يومك بفاعلية:\n" +
                    "1. قاعدة (1-3-5): حدّد مهمة رئيسية واحدة لا بد أن تنجزها، و3 مهام متوسطة، و5 مهام سريعة.\n" +
                    "2. نظام الفترات (25/5): اعمل بتركيز 25 دقيقة دون هاتف ثم 5 دقائق راحة.\n" +
                    "3. ابدأ بأصعب مهمة في أول ساعة عمل قبل الرد على الرسائل.\n" +
                    "إذا كتبت لي مهامك الآن (ولو بشكل عشوائي)، سأرتبها لك في خطة مرقمة أو ملف PDF / Word."
            }

            // Business, projects & commerce
            q.hasAny("مشروع", "تجاره", "بزنس", "فكره عمل", "شغل", "مبيعات", "عملاء", "تسويق", "متجر", "ربح", "تسعير") -> {
                "نصيحة عملية لبداية أو تطوير مشروعك:\n" +
                    "• ابدأ بنسخة مصغّرة تختبر بها الطلب الحقيقي قبل إنفاق رأس مال كبير.\n" +
                    "• حدّد مشكلة واضحة لعميل محدد واجعل عرضك في جملة واحدة مفهومة.\n" +
                    "• احسب التكلفة الثابتة والمتغيرة وهامش الربح بدقة (أرسل بنود التكلفة مثل: إيجار 500، بضاعة 1200 لأحسب الإجمالي وأنظمه في جدول Excel).\n" +
                    "• حافظ على متابعة رضا أول 10 عملاء؛ هم أفضل تسويق لمشروعك."
            }

            // Budgeting & personal finance (only when no itemized multi-number list was supplied)
            q.hasAny("ميزانيه", "ادخار", "توفير", "مصروف", "راتب", "مال", "ديون", "مصاريف") && extractNumbers(raw).size < 2 -> {
                "أبسط قاعدة لإدارة الدخل الشخصي هي قاعدة (50 / 30 / 20):\n" +
                    "• 50% للأساسيات (سكن، طعام، فواتير، نقل).\n" +
                    "• 30% للالتزامات المتغيرة والاحتياجات الشخصية.\n" +
                    "• 20% للادخار أو سداد الديون أولاً فور استلام الدخل.\n" +
                    "أرسل بنود مصاريفك مع أرقامها (مثلاً: سكن 400، فواتير 120، نقل 80) وسأحسب لك المجموع تلقائياً."
            }

            // Study & learning
            q.hasAny("مذاكره", "امتحان", "دراسه", "حفظ", "تعلم", "طالب", "قراءه") -> {
                "أفضل 3 خطوات للمذاكرة السريعة وتثبيت المعلومات:\n" +
                    "1. القراءة النشطة: لخّص كل صفحة في 3 نقاط بأسلوبك بدلاً من إعادة القراءة فقط.\n" +
                    "2. الاستدعاء النشط: أغلق الكتاب وحاول شرح الفكرة بصوت مسموع أو كتابتها من الذاكرة.\n" +
                    "3. المراجعة المتباعدة: راجع الدرس بعد ساعة، ثم في اليوم التالي، ثم بعد أسبوع."
            }

            // Decision making & problem solving
            q.hasAny("قرار", "محتار", "اختار", "مقارنه", "ايهما افضل", "خيارين", "مشكله في العمل") -> {
                "عند الحيرة بين خيارين، قيّم كل خيار من 10 في 3 معايير فقط:\n" +
                    "1. الأثر طويل المدى (بعد سنة من الآن).\n" +
                    "2. الكلفة والجهد المطلوبان الآن.\n" +
                    "3. إمكانية التراجع لو تغيّرت الظروف.\n" +
                    "غالباً الخيار الأعلى في المعيار الأول والأسهل تراجعاً هو القرار الأصح."
            }

            // Travel, health habits & daily routines
            q.hasAny("سفر", "رحله", "حقيبه", "شنطه") -> {
                "قائمة تحقق سريعة قبل السفر:\n" +
                    "• الوثائق (الهوية/الجواز، الحجوزات، نسخة احتياطية محفوظة بالهاتف).\n" +
                    "• الشواحن + بطارية متنقلة + محول كهرباء.\n" +
                    "• حقيبة إسعافات/أدوية شخصية صغيرة وملابس إضافية لليوم الأول في حقيبة اليد."
            }
            q.hasAny("نوم", "ارق", "نشاط", "عاده", "رياضه", "شرب الماء", "صحه") -> {
                "لتحسين جودة النوم والنشاط اليومي:\n" +
                    "• ثبّت وقت الاستيقاظ يومياً قدر الإمكان.\n" +
                    "• أوقف المنبّهات والكافيين قبل النوم بـ 6 ساعات، وخفف إضاءة الشاشات قبلها بنصف ساعة.\n" +
                    "• ابدأ صباحك بكوب ماء وتعرّض لضوء النهار 10 دقائق مع مشي خفيف."
            }

            // Currency prompt notice (offline realism)
            q.hasAny("دولار", "ريال", "يورو", "جنيه", "دينار", "عمله", "صرف") -> {
                "أسعار الصرف تتغير لحظياً وتحتاج اتصالاً بالإنترنت لتحديث السعر الرسمي.\n" +
                    "لكن يمكنك إعطائي سعر الصرف الذي لديك مثلاً: «100 * 3.75» أو «250 * 50» وسأحسب لك القيمة الإجمالية فوراً."
            }

            else -> null
        }
    }

    private fun tryAnswerAppHelp(q: String): String? {
        return when {
            q.hasAny("انترنت", "بدون نت", "اتصل", "اتصال", "هوتسبوت", "نقطه بث", "واي فاي", "ربط", "كيف اتصل") -> {
                "للتواصل عبر «سند» بدون إنترنت:\n" +
                    "1. اربط الأجهزة بنفس شبكة Wi-Fi أو فعّل نقطة البث (Hotspot) من أحد الهواتف.\n" +
                    "2. افتح التطبيق وستظهر الأجهزة القريبة تلقائياً عبر الاكتشاف المحلي.\n" +
                    "3. اختر أي جهاز من نافذة الأجهزة المتصلة وابدأ المراسلة الفورية مباشرة."
            }
            q.hasAny("يظهر", "اختفاء", "ما لقيت", "لا اجد", "مختفي", "ما طلع", "عدم ظهور") -> {
                "إذا لم يظهر الجهاز الآخر:\n" +
                    "1. تأكد من اتصال الجهازين بنفس الشبكة أو نقطة البث.\n" +
                    "2. فعّل «البقاء متصلاً في الخلفية» من قائمة الثلاث نقاط ← الإعدادات.\n" +
                    "3. افتح نافذة «الأجهزة المتصلة» من الشريط السفلي أو الزر العائم لتحديث الاكتشاف."
            }
            q.hasAny("مجموع", "قروب", "اعضاء", "دردشه جماعيه") -> {
                "لإنشاء مجموعة محلية: اضغط زر «إنشاء مجموعة» الموجود أسفل زر المساعد الذكي في الشاشة الرئيسية، ثم اختر الاسم والأيقونة والأعضاء لتتم المراسلة الفورية."
            }
            q.hasAny("مكالم", "صوت", "فيديو", "كاميرا", "مايك", "صوتيه") -> {
                "للمكالمات أو الرسائل الصوتية:\n" +
                    "• داخل أي محادثة اضغط أيقونة الهاتف لمكالمة صوتية أو الكاميرا لمكالمة فيديو مباشرة عبر الشبكة المحلية.\n" +
                    "• لإرسال رسالة صوتية اضغط مطولاً أو انقر أيقونة الميكروفون في شريط الكتابة."
            }
            q.hasAny("حاله", "حالات", "ستوري", "تحديثات", "صور", "ملف", "خلفيه", "ثيم", "اعدادات", "خط", "قفل") -> {
                "• الحالات: من تبويب «الحالات» لنشر حالة نصية أو صورة مع إمكانية اختيار مدة الظهور من الإعدادات.\n" +
                    "• الخلفيات والمظهر: من قائمة ⋮ ← «خلفية الشاشة الرئيسية» أو من داخل «الإعدادات» لتغيير الخط والوضع الداكن وبصمة الفتح."
            }
            q.hasAny("صوره", "صور", "تصميم", "تعديل صوره", "خلفيه صوره", "فوتو", "تصميم صور", "تحسين صوره") -> {
                "لتصميم أو تعديل صورة: اضغط على أيقونة المعرض أو الكاميرا أسفل شاشة «مساعد سند للذكاء الاصطناعي» لاختيار صورتك أو التقاطها، ثم حدد النمط المطلوب (تحسين الجودة والوضوح، خلفية استوديو ناعمة، بطاقة وتصميم عصري، أو نمط فني) أو اكتب طلبك بحرية. تعمل هذه الميزة محلياً على جهازك بالكامل مع إمكانية حفظ النتيجة أو مشاركتها أو نشرها كحالة فوراً."
            }
            q.hasAny("هجين", "وضع هجين", "تكيّف", "تكيف", "انترنت ومحلي", "نت ومحلي") -> {
                "يتكيّف «سند» تلقائياً بنظام هجين ذكي: في غياب الإنترنت يعمل بكامل طاقته عبر الشبكة المحلية (LAN ومنافذ TCP/UDP) وبالمساعد المحلي الذكي. وعند توفر الإنترنت، يمكن تفعيل قدرات التصميم المتقدم للصور والميزات السحابية من الإعدادات مع بقاء المراسلات المحلية بخصوصيتها واستقلاليتها الكاملة."
            }
            q.hasAny("امان", "خصوصي", "تشفير", "سيرفر", "حمايه") -> {
                "تحافظ «سند» على خصوصية بياناتك وبقائها محلياً على جهازك مع دعم بوابة الدخول وكلمة المرور والبصمة وفصل صارم بين الشبكة المحلية والمسار الخارجي."
            }
            else -> null
        }
    }

    // region Math, Percentages, Geometry & Unit Conversions

    private fun trySolveCalculationOrConversion(raw: String, qNormalized: String): String? {
        trySolveAreaOrPerimeter(raw, qNormalized)?.let { return it }
        trySolvePercentage(raw, qNormalized)?.let { return it }
        trySolveUnitConversion(raw, qNormalized)?.let { return it }
        trySolveSpecialMath(raw, qNormalized)?.let { return it }
        tryEvaluateArithmeticQuery(raw, qNormalized)?.let { return it }
        return null
    }

    private fun extractNumbers(text: String): List<Double> {
        val cleaned = normalizeDigitsAndPunctuation(text)
        return NUMBER_REGEX.findAll(cleaned)
            .mapNotNull { it.value.toDoubleOrNull() }
            .toList()
    }

    private fun trySolveAreaOrPerimeter(raw: String, q: String): String? {
        val isArea = q.hasAny("مساحه")
        val isPerimeter = q.hasAny("محيط")
        if (!isArea && !isPerimeter) return null
        val nums = extractNumbers(raw)
        if (nums.isEmpty()) return null

        return when {
            q.hasAny("مربع") && nums.isNotEmpty() -> {
                val side = nums[0]
                if (side < 0) return null
                if (isArea) {
                    val area = side * side
                    "الناتج: ${fmt(area)}\nالتوضيح: مساحة المربع = طول الضلع × نفسه (${fmt(side)} × ${fmt(side)})."
                } else {
                    val peri = 4.0 * side
                    "الناتج: ${fmt(peri)}\nالتوضيح: محيط المربع = 4 × طول الضلع (4 × ${fmt(side)})."
                }
            }
            q.hasAny("مستطيل") && nums.size >= 2 -> {
                val l = nums[0]
                val w = nums[1]
                if (l < 0 || w < 0) return null
                if (isArea) {
                    val area = l * w
                    "الناتج: ${fmt(area)}\nالتوضيح: مساحة المستطيل = الطول × العرض (${fmt(l)} × ${fmt(w)})."
                } else {
                    val peri = 2.0 * (l + w)
                    "الناتج: ${fmt(peri)}\nالتوضيح: محيط المستطيل = 2 × (الطول + العرض) = 2 × (${fmt(l)} + ${fmt(w)})."
                }
            }
            q.hasAny("مثلث") && nums.size >= 2 && isArea -> {
                val base = nums[0]
                val height = nums[1]
                if (base < 0 || height < 0) return null
                val area = 0.5 * base * height
                "الناتج: ${fmt(area)}\nالتوضيح: مساحة المثلث = (القاعدة × الارتفاع) ÷ 2 = (${fmt(base)} × ${fmt(height)}) ÷ 2."
            }
            q.hasAny("دايره") && nums.isNotEmpty() -> {
                val value = nums[0]
                if (value < 0) return null
                val r = if (q.hasAny("نصف قطر", "نق")) value else if (q.hasAny("قطر")) value / 2.0 else value
                if (isArea) {
                    val area = PI * r * r
                    "الناتج: ≈ ${fmt(area)}\nالتوضيح: مساحة الدائرة = ط × نق² ≈ 3.1416 × ${fmt(r)}²."
                } else {
                    val peri = 2.0 * PI * r
                    "الناتج: ≈ ${fmt(peri)}\nالتوضيح: محيط الدائرة = 2 × ط × نق ≈ 2 × 3.1416 × ${fmt(r)}."
                }
            }
            else -> null
        }
    }

    private fun trySolvePercentage(raw: String, q: String): String? {
        val hasPercentIndicator = raw.contains('%') || raw.contains('٪') ||
            q.hasAny("بالميه", "بالمئه", "في الميه", "في المئه", "نسبه")
        if (!hasPercentIndicator) return null

        val nums = extractNumbers(raw)
        if (nums.size < 2) return null

        val a = nums[0]
        val b = nums[1]

        return when {
            q.hasAny("خصم", "بعد الخصم", "تخفيض", "انقص") -> {
                val (pct, total) = detectPercentPair(raw, a, b)
                val discount = total * (pct / 100.0)
                val finalPrice = total - discount
                "الناتج بعد الخصم: ${fmt(finalPrice)}\nالتوضيح: قيمة الخصم (${fmt(pct)}% من ${fmt(total)}) = ${fmt(discount)}، ثم ${fmt(total)} - ${fmt(discount)}."
            }
            q.hasAny("زياده", "اضف", "زود", "ضريبه", "فوق", "بعد الزياده", "مع الضريبه") -> {
                val (pct, total) = detectPercentPair(raw, a, b)
                val increase = total * (pct / 100.0)
                val finalTotal = total + increase
                "الناتج بعد الزيادة: ${fmt(finalTotal)}\nالتوضيح: قيمة الزيادة (${fmt(pct)}% من ${fmt(total)}) = ${fmt(increase)}، ثم ${fmt(total)} + ${fmt(increase)}."
            }
            q.hasAny("كم نسبه", "نسبه ال", "من اصل") && !raw.contains('%') && !raw.contains('٪') -> {
                if (b == 0.0) return "لا يمكن حساب النسبة مع القسمة على صفر."
                val pct = (a / b) * 100.0
                "النسبة: ${fmt(pct)}%\nالتوضيح: (${fmt(a)} ÷ ${fmt(b)}) × 100."
            }
            else -> {
                val (pct, total) = detectPercentPair(raw, a, b)
                val result = total * (pct / 100.0)
                "الناتج: ${fmt(result)}\nالتوضيح: (${fmt(pct)} ÷ 100) × ${fmt(total)} = ${fmt(result)}."
            }
        }
    }

    private fun detectPercentPair(raw: String, first: Double, second: Double): Pair<Double, Double> {
        val norm = normalizeDigitsAndPunctuation(raw)
        val suffixMatch = Regex("""(\d+(?:\.\d+)?)\s*[%٪]""").find(norm)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val prefixMatch = Regex("""[%٪]\s*(\d+(?:\.\d+)?)""").find(norm)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val explicitPct = suffixMatch ?: prefixMatch
        return if (explicitPct != null && abs(explicitPct - second) < 1e-9 && abs(explicitPct - first) > 1e-9) {
            second to first
        } else {
            first to second
        }
    }

    private enum class UnitCategory { LENGTH, WEIGHT, TEMP, TIME, DATA }

    private data class UnitSpec(
        val key: String,
        val displayAr: String,
        val category: UnitCategory,
        val toBaseFactor: Double // base: meter, gram, second, megabyte
    )

    private val unitTokens: List<Pair<String, UnitSpec>> by lazy {
        val km = UnitSpec("km", "كم", UnitCategory.LENGTH, 1_000.0)
        val m = UnitSpec("m", "متر", UnitCategory.LENGTH, 1.0)
        val cm = UnitSpec("cm", "سم", UnitCategory.LENGTH, 0.01)
        val mm = UnitSpec("mm", "ملم", UnitCategory.LENGTH, 0.001)
        val mile = UnitSpec("mile", "ميل", UnitCategory.LENGTH, 1_609.344)
        val foot = UnitSpec("ft", "قدم", UnitCategory.LENGTH, 0.3048)
        val inch = UnitSpec("in", "بوصة", UnitCategory.LENGTH, 0.0254)

        val ton = UnitSpec("ton", "طن", UnitCategory.WEIGHT, 1_000_000.0)
        val kg = UnitSpec("kg", "كجم", UnitCategory.WEIGHT, 1_000.0)
        val g = UnitSpec("g", "جرام", UnitCategory.WEIGHT, 1.0)
        val lb = UnitSpec("lb", "باوند", UnitCategory.WEIGHT, 453.59237)

        val c = UnitSpec("c", "°م", UnitCategory.TEMP, 1.0)
        val f = UnitSpec("f", "°ف", UnitCategory.TEMP, 1.0)
        val k = UnitSpec("k", "كلفن", UnitCategory.TEMP, 1.0)

        val day = UnitSpec("day", "يوم", UnitCategory.TIME, 86_400.0)
        val hour = UnitSpec("hour", "ساعة", UnitCategory.TIME, 3_600.0)
        val min = UnitSpec("min", "دقيقة", UnitCategory.TIME, 60.0)
        val sec = UnitSpec("sec", "ثانية", UnitCategory.TIME, 1.0)

        val tb = UnitSpec("tb", "تيرابايت", UnitCategory.DATA, 1_048_576.0)
        val gb = UnitSpec("gb", "جيجابايت", UnitCategory.DATA, 1_024.0)
        val mb = UnitSpec("mb", "ميجابايت", UnitCategory.DATA, 1.0)
        val kb = UnitSpec("kb", "كيلوبايت", UnitCategory.DATA, 1.0 / 1_024.0)

        listOf(
            "كيلومتر" to km, "كيلو متر" to km, "كم" to km, "km" to km,
            "ميل" to mile, "اميا" to mile, "mile" to mile, "miles" to mile,
            "سنتيمتر" to cm, "سم" to cm, "cm" to cm,
            "مليمتر" to mm, "ملم" to mm, "mm" to mm,
            "قدم" to foot, "اقدام" to foot, "ft" to foot,
            "بوصه" to inch, "انش" to inch, "inch" to inch,
            "امتار" to m, "متر" to m,
            "كيلوجرام" to kg, "كيلو جرام" to kg, "كجم" to kg, "كيلو" to kg, "kg" to kg,
            "طن" to ton, "ton" to ton,
            "باوند" to lb, "رطل" to lb, "lb" to lb,
            "جرامات" to g, "غرام" to g, "جرام" to g,
            "سيلسيوس" to c, "مئويه" to c, "مئوي" to c, "درجه مئويه" to c,
            "فهرنهايت" to f, "fahrenheit" to f,
            "كلفن" to k, "kelvin" to k,
            "ايام" to day, "يوم" to day,
            "ساعات" to hour, "ساعه" to hour,
            "دقائق" to min, "دقيقه" to min,
            "ثواني" to sec, "ثانيه" to sec,
            "تيرابايت" to tb, "تيرا" to tb, "tb" to tb,
            "جيجابايت" to gb, "غيغابايت" to gb, "جيجا" to gb, "gb" to gb,
            "ميجابايت" to mb, "ميغابايت" to mb, "ميجا" to mb, "mb" to mb,
            "كيلوبايت" to kb, "kb" to kb
        ).map { normalizeArabic(it.first) to it.second }
    }

    private fun trySolveUnitConversion(raw: String, q: String): String? {
        val nums = extractNumbers(raw)
        if (nums.size != 1) return null
        val amount = nums[0]

        val found = mutableListOf<Triple<Int, Int, UnitSpec>>()
        val sortedTokens = unitTokens.sortedByDescending { it.first.length }
        for ((token, spec) in sortedTokens) {
            var searchStart = 0
            while (searchStart <= q.length - token.length) {
                val idx = findWholeTokenIndex(q, token, searchStart)
                if (idx < 0) break
                val end = idx + token.length
                val overlaps = found.any { (s, e, _) -> idx < e && end > s }
                val isInterrogativeKam = token == "كم" && !isUnitKamContext(q, idx)
                if (!overlaps && !isInterrogativeKam && found.none { it.third.key == spec.key }) {
                    found.add(Triple(idx, end, spec))
                    break
                }
                searchStart = idx + 1
            }
        }
        val ordered = found.sortedBy { it.first }.map { it.third }
        if (ordered.size < 2) return null

        val from = ordered[0]
        val to = ordered.firstOrNull { it.key != from.key && it.category == from.category } ?: return null

        if (from.category == UnitCategory.TEMP) {
            val celsius = when (from.key) {
                "c" -> amount
                "f" -> (amount - 32.0) * 5.0 / 9.0
                else -> amount - 273.15
            }
            val target = when (to.key) {
                "c" -> celsius
                "f" -> (celsius * 9.0 / 5.0) + 32.0
                else -> celsius + 273.15
            }
            val step = when {
                from.key == "c" && to.key == "f" -> "(${fmt(amount)} × 9/5) + 32"
                from.key == "f" && to.key == "c" -> "(${fmt(amount)} - 32) × 5/9"
                from.key == "c" && to.key == "k" -> "${fmt(amount)} + 273.15"
                else -> "تحويل درجة الحرارة القياسي"
            }
            return "الناتج: ${fmt(target)} ${to.displayAr}\nالتوضيح: $step."
        }

        val inBase = amount * from.toBaseFactor
        val result = inBase / to.toBaseFactor
        val ratio = from.toBaseFactor / to.toBaseFactor
        val ratioHint = if (ratio >= 1.0) {
            "كل 1 ${from.displayAr} = ${fmt(ratio)} ${to.displayAr}"
        } else {
            "كل 1 ${to.displayAr} = ${fmt(1.0 / ratio)} ${from.displayAr}"
        }
        return "الناتج: ${fmt(result)} ${to.displayAr}\nالتوضيح: $ratioHint."
    }

    private fun isUnitKamContext(q: String, idx: Int): Boolean {
        val before = q.substring(0, idx).trimEnd()
        if (before.isEmpty()) return false
        val lastChar = before.last()
        if (lastChar.isDigit()) return true
        return before.endsWith("الي") || before.endsWith("الى") || before.endsWith("ل") || before.endsWith("ب")
    }

    private fun findWholeTokenIndex(haystack: String, token: String, fromIndex: Int = 0): Int {
        var start = fromIndex
        while (start <= haystack.length - token.length) {
            val idx = haystack.indexOf(token, start)
            if (idx < 0) return -1
            val afterIdx = idx + token.length
            val afterOk = afterIdx == haystack.length || !haystack[afterIdx].isLetter()
            val beforeOk = if (idx == 0 || !haystack[idx - 1].isLetter()) {
                true
            } else {
                var wordStart = idx
                while (wordStart > 0 && haystack[wordStart - 1].isLetter()) {
                    wordStart -= 1
                }
                val prefix = haystack.substring(wordStart, idx)
                prefix in VALID_ARABIC_UNIT_PREFIXES
            }
            if (beforeOk && afterOk) return idx
            start = idx + 1
        }
        return -1
    }

    private val VALID_ARABIC_UNIT_PREFIXES = setOf(
        "", "ال", "ب", "ل", "و", "ف", "ك",
        "بال", "وال", "فال", "كال", "لل", "وبال", "ولل"
    )

    private fun trySolveSpecialMath(raw: String, q: String): String? {
        val nums = extractNumbers(raw)
        if (nums.isEmpty()) return null

        // Square root
        if (q.hasAny("جذر", "√") || raw.contains('√')) {
            val n = nums[0]
            if (n < 0) return "لا يوجد جذر تربيعي حقيقي لعدد سالب في الأعداد الحقيقية."
            val res = sqrt(n)
            return "الناتج: ${fmt(res)}\nالتوضيح: √${fmt(n)} = ${fmt(res)} (لأن ${fmt(res)} × ${fmt(res)} = ${fmt(n)})."
        }

        // Square / Cube / Power phrasing
        if (q.hasAny("تربيع", "مربع العدد") && nums.size == 1) {
            val n = nums[0]
            val res = n * n
            return "الناتج: ${fmt(res)}\nالتوضيح: ${fmt(n)}² = ${fmt(n)} × ${fmt(n)}."
        }
        if (q.hasAny("تكعيب") && nums.size == 1) {
            val n = nums[0]
            val res = n * n * n
            return "الناتج: ${fmt(res)}\nالتوضيح: ${fmt(n)}³ = ${fmt(n)} × ${fmt(n)} × ${fmt(n)}."
        }
        if (q.hasAny(" اس ", "^") && nums.size == 2) {
            val base = nums[0]
            val exp = nums[1]
            if (abs(exp) > 100) return "الأس كبير جداً للعرض الدقيق."
            val res = base.pow(exp)
            return "الناتج: ${fmt(res)}\nالتوضيح: ${fmt(base)} مرفوعاً للأس ${fmt(exp)}."
        }

        // Average / Mean
        if (q.hasAny("متوسط", "معدل") && nums.size >= 2) {
            val sum = nums.sum()
            val avg = sum / nums.size
            return "المتوسط الحسابي: ${fmt(avg)}\nالتوضيح: مجموع الأرقام (${fmt(sum)}) ÷ عددها (${nums.size})."
        }

        // Arabic phrasing for basic operations when user writes words instead of symbols
        if (nums.size == 2 && !raw.any { it in setOf('+', '-', '*', '×', '/', '÷') }) {
            val a = nums[0]
            val b = nums[1]
            return when {
                q.hasAny("ضرب", "في", "اضرب") -> {
                    "الناتج: ${fmt(a * b)}\nالتوضيح: ${fmt(a)} × ${fmt(b)} = ${fmt(a * b)}."
                }
                q.hasAny("قسمه", "اقسم", "على") -> {
                    if (b == 0.0) "لا يمكن القسمة على صفر."
                    else "الناتج: ${fmt(a / b)}\nالتوضيح: ${fmt(a)} ÷ ${fmt(b)} = ${fmt(a / b)}."
                }
                q.hasAny("جمع", "اجمع", "زائد", "و ") -> {
                    "الناتج: ${fmt(a + b)}\nالتوضيح: ${fmt(a)} + ${fmt(b)} = ${fmt(a + b)}."
                }
                q.hasAny("طرح", "اطرح", "ناقص") -> {
                    "الناتج: ${fmt(a - b)}\nالتوضيح: ${fmt(a)} - ${fmt(b)} = ${fmt(a - b)}."
                }
                else -> null
            }
        }
        return null
    }

    private fun tryEvaluateArithmeticQuery(raw: String, q: String): String? {
        val normalized = normalizeDigitsAndPunctuation(raw)
        val expr = normalized
            .replace('×', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .replace(Regex("[^0-9.+\\-*/()\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Require at least one binary arithmetic operator so standalone numbers or phone numbers aren't treated as equations
        val hasOperator = expr.any { it in setOf('+', '*', '/') } ||
            expr.drop(1).any { it == '-' }
        if (!hasOperator) return null

        val result = SafeExpressionParser(expr).parseOrNull() ?: return null
        if (result.isNaN() || result.isInfinite()) {
            return "لا يمكن إكمال العملية الحسابية (تحقق من عدم القسمة على صفر)."
        }

        val prettyExpr = expr.replace('*', '×').replace('/', '÷')
        return "الناتج: ${fmt(result)}\nالتوضيح: $prettyExpr = ${fmt(result)}."
    }

    private class SafeExpressionParser(private val input: String) {
        private var pos = -1
        private var ch = 0

        fun parseOrNull(): Double? {
            return runCatching {
                nextChar()
                val value = parseExpression()
                if (pos < input.length) error("Unexpected trailing token")
                value
            }.getOrNull()
        }

        private fun nextChar() {
            pos += 1
            ch = if (pos < input.length) input[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                when {
                    eat('+'.code) -> x += parseTerm()
                    eat('-'.code) -> x -= parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                when {
                    eat('*'.code) -> x *= parseFactor()
                    eat('/'.code) -> {
                        val divisor = parseFactor()
                        if (divisor == 0.0) return Double.NaN
                        x /= divisor
                    }
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()

            val startPos = pos
            val value = when {
                eat('('.code) -> {
                    val inner = parseExpression()
                    if (!eat(')'.code)) error("Missing ')'")
                    inner
                }
                ch in '0'.code..'9'.code || ch == '.'.code -> {
                    while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
                    input.substring(startPos, pos).toDouble()
                }
                else -> error("Unexpected char: ${ch.toChar()}")
            }
            return value
        }
    }

    fun draftContextualLetterOrContract(rawInput: String): String {
        val raw = normalizeDigitsAndPunctuation(rawInput.trim())
        val norm = normalizeArabic(raw)

        val recipientMatch = Regex("""(?:إلى|الى|الأخ|الاخ|الأستاذ|الاستاذ|السيد|العميل|شركة|مؤسسة|لـ|ل)\s+([^\s،,\n.]{2,24}(?:\s+[^\s،,\n.]{2,20})?)""")
            .find(raw)
        val recipient = recipientMatch?.groupValues?.getOrNull(1)?.trim()

        val timeMatch = Regex("""(?:الساعة|ساعة|اليوم|يوم|تاريخ|بتاريخ|خلال|مدة)\s+([^\n،,]{2,24})""")
            .find(raw)
        val timeOrDuration = timeMatch?.groupValues?.getOrNull(1)?.trim()

        val reasonMatch = Regex("""(?:بسبب|بخصوص|حول|عن|لتنفيذ|لعمل|موضوع)\s+([^\n،,]{3,60})""")
            .find(raw)
        val subjectDetail = reasonMatch?.groupValues?.getOrNull(1)?.trim()

        val amounts = extractNumbers(raw)
        val amountNote = amounts.firstOrNull()?.let { amt ->
            val currency = when {
                raw.contains("دولار") -> "دولار"
                raw.contains("سعودي") -> "ريال سعودي"
                raw.contains("ريال") -> "ريال"
                raw.contains("يورو") -> "يورو"
                else -> "وحدة نقدية"
            }
            "${fmt(amt)} $currency"
        }

        val greetingTarget = recipient?.let { "الأستاذ / $it المحترم" } ?: "الأخوة الأفاضل / الجهة المعنية"

        return when {
            norm.hasAny("عقد", "اتفاق", "مبايعه", "ايجار", "توريد", "عمل بين") -> {
                val partyA = Regex("""الطرف الأول[:\s]*([^\n،,]+)""").find(raw)?.groupValues?.getOrNull(1)?.trim()
                    ?: "الطرف الأول (المُكلِّف / البائع)"
                val partyB = Regex("""الطرف الثاني[:\s]*([^\n،,]+)""").find(raw)?.groupValues?.getOrNull(1)?.trim()
                    ?: recipient ?: "الطرف الثاني (المنفّذ / المشتري)"
                val scopeText = subjectDetail ?: raw
                    .replace(Regex("""^(اكتب|صيغ|سوي|جهز|اعمل|انشئ)\s+(عقد|اتفاقية|اتفاق)\s*"""), "")
                    .trim()
                    .ifBlank { "تنفيذ الأعمال أو التوريد المتفق عليه" }
                buildString {
                    appendLine("مسودة عقد اتفاق رسمي جاهزة:")
                    appendLine("تم بعون الله وتوفيقه الاتفاق بين كلٍ من:")
                    appendLine("• الطرف الأول: $partyA")
                    appendLine("• الطرف الثاني: $partyB")
                    appendLine()
                    appendLine("البند الأول — موضوع الاتفاق:")
                    appendLine("يلتزم الطرف الثاني بتنفيذ: $scopeText وفق المواصفات والجودة المتعارف عليها.")
                    appendLine()
                    appendLine("البند الثاني — المقابل المالي والمدة:")
                    appendLine(
                        "• القيمة المتفق عليها: " + (amountNote ?: "تُحدَّد بحسب الفاتورة أو التسعيرة المعتمدة بين الطرفين.")
                    )
                    appendLine(
                        "• المدة والتسليم: " + (timeOrDuration ?: "خلال المدة الزمنية المتفق عليها من تاريخ التوقيع.")
                    )
                    appendLine()
                    appendLine("البند الثالث — أحكام عامة:")
                    appendLine("يسري هذا الاتفاق من تاريخ التوقيع، وأي تعديل جوهري يتم بموافقة خطية من الطرفين.")
                    append("توقيع الطرف الأول: ____________    |    توقيع الطرف الثاني: ____________")
                }
            }

            norm.hasAny("عرض سعر", "تسعيره", "فاتوره") -> {
                val items = extractItemizedRows(raw)
                buildString {
                    appendLine("عرض سعر رسمي — $greetingTarget")
                    appendLine("تحية طيبة وبعد،")
                    appendLine("بناءً على طلبكم، يسرّنا تقديم عرض السعر التالي:")
                    if (items.isNotEmpty()) {
                        var total = 0.0
                        items.forEachIndexed { idx, (label, qtyVal) ->
                            total += qtyVal
                            appendLine("${idx + 1}. $label — القيمة: ${fmt(qtyVal)}")
                        }
                        appendLine("الإجمالي الكلي: ${fmt(total)}")
                    } else {
                        appendLine("• البيان: ${subjectDetail ?: raw}")
                        if (amountNote != null) appendLine("• السعر الإجمالي: $amountNote")
                    }
                    if (timeOrDuration != null) appendLine("• مدة التنفيذ / التوريد: $timeOrDuration")
                    append("يسري العرض لمدة 14 يوماً من تاريخه. وتفضلوا بقبول فائق الاحترام.")
                }
            }

            norm.hasAny("اعتذار", "عذر", "تاخير") -> {
                val excuse = subjectDetail ?: "ظرف عمل طارئ خارج عن الإرادة"
                val promiseTime = timeOrDuration ?: "أقرب وقت ممكن اليوم"
                buildString {
                    appendLine("السلام عليكم $greetingTarget،")
                    appendLine("أرجو أن تكونوا بخير وعافية. أعتذر عن التأخير بخصوص ما تم الاتفاق عليه وذلك بسبب $excuse.")
                    append("وأؤكد حرصي والتزامي الكامل بإنجاز وتسليم المطلوب في $promiseTime. شاكراً لكم سعة صدركم وحسن تفهمكم.")
                }
            }

            norm.hasAny("اجتماع", "دعوه") -> {
                val topic = subjectDetail ?: "متابعة خطة العمل وتوزيع المهام"
                val whenText = timeOrDuration ?: "الموعد المحدد في جدول الفريق"
                buildString {
                    appendLine("دعوة حضور اجتماع — $greetingTarget")
                    appendLine("السلام عليكم ورحمة الله وبركاته،")
                    appendLine("يسرّنا دعوتكم لحضور اجتماع عمل لمناقشة: $topic، وذلك في $whenText.")
                    appendLine("محاور الاجتماع المقترحة:")
                    appendLine("1. استعراض الموقف الحالي وما تم إنجازه.")
                    appendLine("2. معالجة الملاحظات وتحديد الأولويات.")
                    append("3. اعتماد الخطوات التنفيذية القادمة وتوزيع الأدوار.")
                }
            }

            norm.hasAny("شكر", "تقدير") -> {
                val cause = subjectDetail ?: "جهودكم المتميزة وتعاونكم المثمر"
                buildString {
                    appendLine("السيد / $greetingTarget،")
                    appendLine("نتقدم لكم بخالص الشكر وعظيم التقدير على $cause، حيث كان لمبادرتكم ودقتكم الأثر المباشر في إنجاح المهمة.")
                    append("متمنين لكم دوام التوفيق والنجاح.")
                }
            }

            else -> {
                val topic = subjectDetail ?: raw
                    .replace(Regex("""^(اكتب|صغ|صياغه|جهز|حرر)\s+(لي\s+)?(رساله|خطاب|ايميل|بريد|تقرير)\s*"""), "")
                    .trim()
                    .ifBlank { raw }
                buildString {
                    appendLine("السلام عليكم $greetingTarget،")
                    appendLine("تحية طيبة وبعد،")
                    appendLine("بالإشارة إلى موضوع ($topic):")
                    appendLine("نود إفادتكم بجاهزيتنا للمضي قدماً وفق الخطة المتفق عليها" +
                        (amountNote?.let { " وبقيمة إجمالية قدرها $it" } ?: "") +
                        (timeOrDuration?.let { " خلال $it" } ?: "") + ".")
                    append("نرجو التكرم بمراجعتنا بأي ملاحظات لاعتماد الخطوة التالية. مع خالص التقدير والاحترام.")
                }
            }
        }
    }

    private fun extractItemizedRows(rawInput: String): List<Pair<String, Double>> {
        val cleaned = normalizeDigitsAndPunctuation(rawInput)
        val segments = cleaned.split('\n', ';', '؛', ',', '،')
            .flatMap { seg ->
                // Also split on Arabic " و" when it separates itemized label+number pairs
                if (NUMBER_PATTERN_STRICT.findAll(seg).count() >= 2) {
                    seg.split(Regex("""\s+و(?=\S)"""))
                } else {
                    listOf(seg)
                }
            }
            .map { seg ->
                val colonIdx = seg.indexOf(':')
                if (colonIdx > 0) {
                    val before = seg.substring(0, colonIdx)
                    val after = seg.substring(colonIdx + 1)
                    if (!before.any { it.isDigit() } && after.any { it.isDigit() }) {
                        after.trim()
                    } else {
                        seg.trim()
                    }
                } else {
                    seg.trim()
                }
            }
            .filter { it.isNotBlank() }

        val result = mutableListOf<Pair<String, Double>>()
        for (seg in segments) {
            val match = NUMBER_PATTERN_STRICT.find(seg) ?: continue
            val value = match.value.toDoubleOrNull() ?: continue
            val label = seg.removeRange(match.range)
                .replace(Regex("""[:=\-–—]+"""), " ")
                .replace(Regex("""\b(ريال|دولار|يورو|سعر|قيمة|تكلفة|بـ)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (label.isNotBlank()) {
                result.add(label to value)
            }
        }
        return result
    }

    private fun analyzeAndRespondFreely(rawInput: String, q: String, dialect: String): String {
        // 0. Deep Enterprise, Rural & Voice/Transcript/Meeting analysis for substantive multi-part inputs
        if (FieldAndEnterpriseAnalyzer.shouldRunDeepAnalysis(rawInput, q, dialect)) {
            return FieldAndEnterpriseAnalyzer.analyze(rawInput).formatAsAssistantReply()
        }

        // 1. Check if user supplied itemized costs/quantities across text (even without math operators)
        val items = extractItemizedRows(rawInput)
        if (items.size >= 2) {
            val total = items.sumOf { it.second }
            val avg = total / items.size
            val maxItem = items.maxByOrNull { it.second }
            return buildString {
                appendLine("قمت بتحليل وتنظيم البنود والأرقام الواردة في رسالتك:")
                items.forEachIndexed { idx, (label, amount) ->
                    appendLine("${idx + 1}. $label: ${fmt(amount)}")
                }
                appendLine()
                appendLine("• الإجمالي الكلي (${items.size} بنود): ${fmt(total)}")
                appendLine("• المتوسط للبند الواحد: ${fmt(avg)}")
                if (maxItem != null) {
                    appendLine("• أعلى بند قيمة: ${maxItem.first} (${fmt(maxItem.second)})")
                }
                append("تقدر تكتب «صدّرها Excel» أو «أنشئ ملف PDF» لأجهز لك ملفاً منظماً فوراً.")
            }
        }

        // 2. Check if user wants drafting/rewriting/summarizing/organizing free text
        val isExplicitFormattingOrDraft = q.hasAny(
            "رتب", "نظم", "لخص", "ملخص", "قسم", "نقاط", "خطه", "جدول", "صيغ", "اعد كتابه", "حسن النص", "اكتب"
        ) || dialect.hasAny("رتب", "نظم", "لخص", "قسم", "خطه", "صيغ")

        val rawClauses = splitFreeTextIntoClauses(rawInput)
        if (rawClauses.size >= 2 || isExplicitFormattingOrDraft) {
            val meaningful = if (rawClauses.isNotEmpty()) rawClauses else listOf(rawInput.trim())
            val topicPreview = meaningful.first().take(55).let { if (meaningful.first().length > 55) "$it…" else it }
            return buildString {
                appendLine("خلاصة وتنظيم ما ورد في رسالتك حول «$topicPreview»:")
                appendLine()
                appendLine("النقاط والخطوات المرتبة:")
                meaningful.take(10).forEachIndexed { idx, clause ->
                    val roleTag = when {
                        idx == 0 -> "الخطوة الأولى (الأولوية)"
                        idx == meaningful.lastIndex -> "الخطوة الختامية"
                        else -> "بند تنفيذي"
                    }
                    appendLine("${idx + 1}. [$roleTag] $clause")
                }
                if (meaningful.size > 10) {
                    appendLine("• بالإضافة إلى ${meaningful.size - 10} عناصر أخرى.")
                }
                appendLine()
                append("إذا حبيت تحويل هذا التنظيم إلى وثيقة رسمية، اكتب «أنشئ ملف PDF» أو «حوّلها Word».")
            }
        }

        // 3. Analytical / conversational free-form intelligence tailored directly to the user's exact words
        val cleanSubject = rawInput
            .replace(Regex("[؟?!.]"), "")
            .trim()
            .take(80)

        return when {
            q.hasAny("لماذا", "ليش", "ما سبب", "ايش السبب", "وش السبب") -> {
                buildString {
                    appendLine("تحليل الأسباب المحتملة بخصوص «$cleanSubject»:")
                    appendLine("1. السبب المباشر: راجع المدخلات أو الإعدادات التي تغيّرت مؤخراً قبل ظهور الحالة.")
                    appendLine("2. السبب الهيكلي: تأكد من وضوح المتطلبات الأساسية وعدم تعارض الخطوات أو الشروط.")
                    appendLine("3. خطوة التحقق السريعة: جرّب عزل المتغير الأبرز واختباره منفرداً لتحديد موضع الخلل بدقة.")
                    append("إذا أردت تحليلاً أعمق، أرسل لي التفاصيل أو الأرقام المرتبطة بهذا الموضوع.")
                }
            }
            q.hasAny("قارن", "مقارنه", "الفرق بين", "ايهما افضل", "اختار بين") -> {
                buildString {
                    appendLine("إليك إطار مقارنة عملي لتقييم «$cleanSubject»:")
                    appendLine("• الكفاءة والأداء: أيّهما يحقق الهدف الأساسي بجهد وزمن أقل؟")
                    appendLine("• التكلفة والاستدامة: قارن التكلفة الابتدائية مقابل الصيانة أو الالتزام على المدى الطويل.")
                    appendLine("• المرونة وتقليل المخاطر: اختر الخيار الذي يتيح التعديل بسهولة إذا تغيّرت الظروف.")
                    append("اكتب لي اسمي الخيارين ومعاييرك وسأرتب لك جدول مقارنة أو ملف Excel أو PDF بينهما.")
                }
            }
            q.hasAny("كيف", "طريقه", "خطوات", "اسلوب") -> {
                buildString {
                    appendLine("خطة عمل عملية مختصرة لتنفيذ «$cleanSubject»:")
                    appendLine("1. التحديد: اكتب النتيجة النهائية المطلوبة في جملة واحدة واضحة مع معيار النجاح.")
                    appendLine("2. التجهيز: اجمع الأدوات أو المعطيات الأساسية وأزل أي خطوات ثانوية مؤقتاً.")
                    appendLine("3. التنفيذ التدريجي: ابدأ بالجزء الأصغر القابل للاختبار، ثم طوّر الباقي بناءً على النتيجة.")
                    append("أرسل لي المعطيات التفصيلية أو اطلب تصدير الخطة كملف PDF أو Word وسأجهزها فوراً.")
                }
            }
            else -> {
                buildString {
                    appendLine("بخصوص «$cleanSubject»:")
                    appendLine("• التحليل المختصر: الموضوع يرتبط بترتيب المعطيات وتحديد الهدف المباشر ثم التنفيذ المتدرج.")
                    appendLine("• كيف ننجزه عملياً؟")
                    appendLine("  1. حدّد النقطة الأساسية التي تريد حلها أو البت فيها أولاً.")
                    appendLine("  2. إذا كانت لديك بيانات أو مبالغ أو بنود مبعثرة، ألصقها هنا لأرتبها لك في خطة وجدول.")
                    append("  3. كما يمكنني تحويلها فوراً إلى ملف PDF أو Excel أو Word محفوظ على جهازك بدون إنترنت.")
                }
            }
        }
    }

    private fun splitFreeTextIntoClauses(rawInput: String): List<String> {
        val byLinesAndPunct = rawInput.split('\n', '،', ',', ';', '؛', '.')
            .flatMap { chunk ->
                if (chunk.length > 35) {
                    chunk.split(Regex("""\s+(?:ثم|وبعدين|بعدها|وكمان|كمان|وايضا|وأيضاً|بالإضافة إلى|بالاضافه الي)\s+"""))
                } else {
                    listOf(chunk)
                }
            }
            .map { it.replace(Regex("""^(و|ثم|ف)\s+"""), "").trim() }
            .filter { it.length >= 3 }
        return byLinesAndPunct.distinct()
    }

    private val NUMBER_PATTERN_STRICT = Regex("""-?\d+(?:\.\d+)?""")

    private fun fmt(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "غير معرّف"
        val roundedInt = value.roundToLong()
        if (abs(value - roundedInt) < 1e-9 && abs(value) < 1e14) {
            return roundedInt.toString()
        }
        val rounded4 = (value * 10_000.0).roundToLong() / 10_000.0
        val str = String.format(java.util.Locale.US, "%.4f", rounded4)
            .trimEnd('0')
            .trimEnd('.')
        return if (str == "-0") "0" else str
    }

    // endregion

    // region Normalization helpers

    fun normalizeArabic(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in normalizeDigitsAndPunctuation(input).lowercase()) {
            when (ch) {
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ة' -> sb.append('ه')
                'ى' -> sb.append('ي')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                '،' -> sb.append(' ')
                else -> sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun normalizeDigitsAndPunctuation(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                '٫' -> sb.append('.')
                '٪' -> sb.append('%')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun String.hasAny(vararg keywords: String): Boolean =
        keywords.any { this.contains(normalizeArabic(it)) }

    private val NUMBER_REGEX = Regex("""-?\d+(?:\.\d+)?""")

    // endregion
}
