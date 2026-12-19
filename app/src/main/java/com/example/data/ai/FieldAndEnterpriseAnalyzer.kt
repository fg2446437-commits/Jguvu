package com.example.data.ai

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class ExtractedActionTask(
    val description: String,
    val owner: String,
    val deadline: String,
    val priority: String
)

data class ExtractedNumericEntry(
    val label: String,
    val value: Double,
    val unitHint: String,
    val rawContext: String
)

data class EnterpriseAnalysisResult(
    val title: String,
    val categoryLabel: String,
    val executiveSummary: String,
    val keyPoints: List<String>,
    val decisions: List<String>,
    val actionItems: List<ExtractedActionTask>,
    val numericEntries: List<ExtractedNumericEntry>,
    val totalNumericValue: Double?,
    val risks: List<String>,
    val recommendations: List<String>,
    val wordCount: Int,
    val clauseCount: Int
) {
    fun formatAsAssistantReply(): String = buildString {
        appendLine("التحليل المؤسسي والميداني العميق ($categoryLabel)")
        appendLine("العنوان المقترح: $title")
        appendLine()
        appendLine("1) الملخص التنفيذي:")
        appendLine(executiveSummary)

        if (decisions.isNotEmpty()) {
            appendLine()
            appendLine("2) القرارات والاعتمادات المستخلصة:")
            decisions.take(8).forEachIndexed { i, d ->
                appendLine("  ${i + 1}. $d")
            }
        }

        if (actionItems.isNotEmpty()) {
            appendLine()
            appendLine("3) المهام والتكليفات التنفيذية:")
            actionItems.take(10).forEachIndexed { i, task ->
                val meta = buildList {
                    if (task.owner != "غير محدد") add("المسؤول: ${task.owner}")
                    if (task.deadline != "حسب الأولوية") add("الموعد: ${task.deadline}")
                    if (task.priority != "عادي") add("الأولوية: ${task.priority}")
                }.joinToString(" | ")
                if (meta.isNotBlank()) {
                    appendLine("  ${i + 1}. ${task.description} ($meta)")
                } else {
                    appendLine("  ${i + 1}. ${task.description}")
                }
            }
        }

        if (numericEntries.isNotEmpty()) {
            appendLine()
            appendLine("4) القيم والأرقام والبنود المالية/الكمية (${numericEntries.size} بنود):")
            numericEntries.take(12).forEachIndexed { i, item ->
                val unit = if (item.unitHint.isNotBlank()) " ${item.unitHint}" else ""
                appendLine("  ${i + 1}. ${item.label}: ${fmt(item.value)}$unit")
            }
            if (totalNumericValue != null && numericEntries.size >= 2) {
                val avg = totalNumericValue / numericEntries.size
                val top = numericEntries.maxByOrNull { it.value }
                appendLine("  • الإجمالي الكلي: ${fmt(totalNumericValue)}")
                appendLine("  • المتوسط: ${fmt(avg)}")
                if (top != null) {
                    appendLine("  • أعلى بند: ${top.label} (${fmt(top.value)})")
                }
            }
        }

        if (keyPoints.isNotEmpty() && actionItems.isEmpty() && decisions.isEmpty()) {
            appendLine()
            appendLine("• النقاط والبنود الرئيسية:")
            keyPoints.take(10).forEachIndexed { i, pt ->
                appendLine("  ${i + 1}. $pt")
            }
        } else if (keyPoints.size > actionItems.size + decisions.size) {
            val extra = keyPoints.filter { pt ->
                decisions.none { it == pt } && actionItems.none { it.description == pt }
            }.take(5)
            if (extra.isNotEmpty()) {
                appendLine()
                appendLine("• نقاط وملاحظات إضافية:")
                extra.forEach { appendLine("  - $it") }
            }
        }

        if (risks.isNotEmpty()) {
            appendLine()
            appendLine("5) التنبيهات والمخاطر الميدانية المرصودة:")
            risks.take(6).forEach { r ->
                appendLine("  ⚠ $r")
            }
        }

        if (recommendations.isNotEmpty()) {
            appendLine()
            appendLine("6) التوصيات العملية التالية:")
            recommendations.take(4).forEachIndexed { i, rec ->
                appendLine("  ${i + 1}. $rec")
            }
        }

        appendLine()
        append("💡 للتصدير الفوري لهذا التحليل، اكتب: «صدّره Excel» أو «أنشئه Word» أو «حوّله PDF».")
    }.trim()

    fun toStructuredDocumentData(
        format: DocumentExportFormat,
        nowMillis: Long = System.currentTimeMillis()
    ): StructuredDocumentData {
        val dateLabel = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
        val fileBaseName = DocumentPlanBuilder.sanitizeFileBaseName(title)
        val subtitle = "$categoryLabel • تحليل محلي بدون إنترنت • $dateLabel"

        val sections = mutableListOf<DocumentSection>()
        sections.add(
            DocumentSection(
                heading = "الملخص التنفيذي",
                paragraphs = listOf(executiveSummary),
                isBoxedCard = true
            )
        )

        if (decisions.isNotEmpty()) {
            sections.add(
                DocumentSection(
                    heading = "القرارات والاعتمادات",
                    bullets = decisions,
                    isBoxedCard = true
                )
            )
        }

        if (risks.isNotEmpty()) {
            sections.add(
                DocumentSection(
                    heading = "التحديات والمخاطر المرصودة",
                    bullets = risks,
                    isBoxedCard = true
                )
            )
        }

        if (recommendations.isNotEmpty()) {
            sections.add(
                DocumentSection(
                    heading = "التوصيات التنفيذية",
                    bullets = recommendations
                )
            )
        }

        val headers: List<String>
        val rows: List<List<String>>
        val numColIdx: Int?

        when {
            numericEntries.size >= 2 || (numericEntries.isNotEmpty() && format == DocumentExportFormat.XLSX) -> {
                headers = listOf("م", "البند / البيان", "القيمة / الكمية", "الوحدة / الملاحظات")
                rows = numericEntries.mapIndexed { idx, e ->
                    listOf(
                        (idx + 1).toString(),
                        e.label,
                        fmt(e.value),
                        e.unitHint.ifBlank { e.rawContext.take(42) }
                    )
                }
                numColIdx = 2
            }
            actionItems.isNotEmpty() -> {
                headers = listOf("م", "المهمة / الإجراء", "المسؤول", "الموعد / الأولوية")
                rows = actionItems.mapIndexed { idx, task ->
                    listOf(
                        (idx + 1).toString(),
                        task.description,
                        task.owner,
                        "${task.deadline} (${task.priority})"
                    )
                }
                numColIdx = null
            }
            else -> {
                headers = if (format == DocumentExportFormat.XLSX) listOf("م", "النقطة / البيان", "التصنيف") else emptyList()
                rows = if (format == DocumentExportFormat.XLSX) {
                    keyPoints.mapIndexed { idx, pt -> listOf((idx + 1).toString(), pt, categoryLabel) }
                } else {
                    emptyList()
                }
                numColIdx = null
            }
        }

        return StructuredDocumentData(
            title = title,
            subtitle = subtitle,
            fileBaseName = fileBaseName,
            sections = sections,
            tableHeaders = headers,
            tableRows = rows,
            numericColumnIndex = numColIdx
        )
    }

    private fun fmt(value: Double): String {
        val roundedInt = value.roundToLong()
        if (abs(value - roundedInt) < 1e-9 && abs(value) < 1e14) {
            return roundedInt.toString()
        }
        return String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }
}

object FieldAndEnterpriseAnalyzer {

    private val NUM_PATTERN = Regex("""-?\d+(?:\.\d+)?""")

    /**
     * يحدد إن كان النص يحتوي على سياق غني (ملاحظات عمل، نص طويل، محضر اجتماع، تقرير ميداني،
     * رسالة صوتية مفرّغة، أو سجل محادثة) يستحق التحليل العميق المتكامل.
     */
    fun shouldRunDeepAnalysis(rawInput: String, qNorm: String, dialectNorm: String): Boolean {
        val clauses = splitClauses(rawInput)
        val merged = "$qNorm $dialectNorm"
        val hasEnterpriseCue = merged.hasAny(
            "تقرير ميداني", "محضر اجتماع", "تلخيص", "لخص", "استخرج المهام", "استخرج القرارات",
            "تحليل النص", "تحليل البيانات", "خطه عمل", "تقرير عمل", "كشف مصاريف", "تصفيه عهده",
            "بلاغ صيانه", "حصر المهام", "توزيع المهام", "تفريغ", "رساله صوتيه", "تحليل المحادثه"
        )
        return rawInput.length >= 110 || clauses.size >= 3 || hasEnterpriseCue
    }

    fun analyze(
        rawInput: String,
        overrideTitle: String? = null
    ): EnterpriseAnalysisResult {
        val trimmedInput = rawInput.trim()
        val cleaned = YemeniDialectNormalizer.normalizeDigitsAndPunctuation(trimmedInput)
        val norm = LocalGeminiEngine.normalizeArabic(cleaned)
        val dialect = YemeniDialectNormalizer.cleanAndNormalize(cleaned)
        val merged = "$norm $dialect"

        val category = classifyCategory(merged)
        val clauses = splitClauses(trimmedInput)
            .map { YemeniDialectNormalizer.normalizeDigitsAndPunctuation(it).trim() }
            .filter { it.length >= 4 }
            .distinct()
        val title = overrideTitle?.takeIf { it.isNotBlank() } ?: deriveSmartTitle(clauses, category)

        val decisions = extractDecisions(clauses)
        val actionItems = extractActionTasks(clauses)
        val numericEntries = extractNumericEntries(clauses)
        val totalNumeric = numericEntries.takeIf { it.isNotEmpty() }?.sumOf { it.value }
        val risks = extractRisks(clauses)
        val wordCount = cleaned.split(Regex("""\s+""")).count { it.isNotBlank() }

        val recommendations = buildRecommendations(
            category = category,
            decisionsCount = decisions.size,
            tasksCount = actionItems.size,
            risksCount = risks.size,
            hasNumbers = numericEntries.isNotEmpty()
        )

        val summary = buildExecutiveSummary(
            category = category,
            clauses = clauses,
            decisions = decisions,
            tasks = actionItems,
            numericEntries = numericEntries,
            totalNumeric = totalNumeric,
            risks = risks
        )

        return EnterpriseAnalysisResult(
            title = title,
            categoryLabel = category,
            executiveSummary = summary,
            keyPoints = clauses.take(25),
            decisions = decisions,
            actionItems = actionItems,
            numericEntries = numericEntries,
            totalNumericValue = totalNumeric,
            risks = risks,
            recommendations = recommendations,
            wordCount = wordCount,
            clauseCount = clauses.size
        )
    }

    private fun classifyCategory(mergedNorm: String): String = when {
        mergedNorm.hasAny("اجتماع", "محضر", "الحضور", "نقاط النقاش", "تقرر", "اتفقنا") ->
            "محضر اجتماع ومتابعة قرارات"
        mergedNorm.hasAny("عهده", "فاتوره", "مصاريف", "مصروف", "شراء", "مشتريات", "سند", "تكلفه", "ميزانيه", "ريال", "دولار") ->
            "كشف عهدة ومصروفات ومشتريات"
        mergedNorm.hasAny("دوام", "موظف", "عمال", "ورديه", "اجازه", "اضافي", "راتب", "رواتب", "حضور وانصراف") ->
            "سجل دوام وموارد بشرية"
        mergedNorm.hasAny("مخزون", "جرد", "مستودع", "وارد", "منصرف", "صنف", "اصناف", "كميه") ->
            "جرد مخزون ومستودعات"
        mergedNorm.hasAny("عطل", "صيانه", "خراب", "توقف", "اصلاح", "غطاس", "مولد", "معده", "طارئ") ->
            "بلاغ عطل وصيانة ميدانية"
        mergedNorm.hasAny("حقل", "مزرعه", "بئر", "محصول", "ري", "قريه", "موقع", "زياره ميدانيه", "مشروع ريفي") ->
            "تقرير ميداني وعمليات ريفية"
        mergedNorm.hasAny("محادثه", "دردشه", "رسائل", "قروب", "مجموعه") ->
            "تحليل وتلخيص محادثة"
        else -> "خطة عمل ومهام تنفيذية"
    }

    private fun splitClauses(raw: String): List<String> {
        val sanitized = raw
            .replace("؛", "\n")
            .replace("،", "\n")
            .replace(",", "\n")
            .replace(Regex("""\b\d+\."""), " ")
            .replace(Regex("""\.\s+(?=[أ-يئؤآإأa-zA-Z])"""), "\n")
        val preSplit = sanitized
            .split('\n')
            .flatMap { chunk ->
                if (chunk.length > 48) {
                    chunk.split(Regex("""\s+(?:ثم|وبعدين|بعدها|كمان|وكمان|بالإضافة إلى|بالاضافه الي|وأيضاً|وايضا)\s+"""))
                } else {
                    listOf(chunk)
                }
            }
            .map { line ->
                line.trim()
                    .trimStart('-', '•', '*', ' ')
                    .replace(Regex("""^(?:و|ف|ثم)\s+(?=\S{3,})"""), "")
                    .trim()
            }
            .filter { it.length >= 4 }
        return preSplit.distinct()
    }

    private fun deriveSmartTitle(clauses: List<String>, category: String): String {
        val firstLine = clauses.firstOrNull().orEmpty()
            .replace(Regex("""^(?:تقرير|ملخص|لخص|رتب|نظم|تحليل|حلل|اكتب|جهز)\s+"""), "")
            .trim()
        return when {
            firstLine.length in 5..55 -> firstLine
            else -> category
        }
    }

    private fun extractDecisions(clauses: List<String>): List<String> {
        val markers = listOf(
            "تقرر", "تم اعتماد", "اعتمدنا", "الموافقه", "موافقه", "اتفقنا",
            "يعتمد", "يلتزم", "توجيه ب", "اقرار", "تم الاتفاق", "قررت", "القرار"
        )
        return clauses.filter { c ->
            val n = LocalGeminiEngine.normalizeArabic(c)
            markers.any { n.contains(it) }
        }.distinct()
    }

    private fun extractActionTasks(clauses: List<String>): List<ExtractedActionTask> {
        val taskVerbs = listOf(
            "يجب", "لازم", "ينبغي", "المطلوب", "تنفيذ", "تجهيز", "شراء", "توريد", "ارسال", "ارسل",
            "مراجعه", "فحص", "صيانه", "اصلاح", "تسليم", "متابعه", "تنظيف", "تركيب", "اعداد", "رفع",
            "التنسيق", "توزيع", "صرف", "التاكد", "تواصل", "مقابله", "عمل"
        )
        val results = mutableListOf<ExtractedActionTask>()
        for (clause in clauses) {
            val n = LocalGeminiEngine.normalizeArabic(clause)
            val looksLikeAction = taskVerbs.any { n.contains(it) } ||
                Regex("""^(?:مهمة|بند|إجراء|أولاً|ثانياً|\d+[.)\-])""").containsMatchIn(clause)
            if (!looksLikeAction) continue

            val owner = detectOwner(clause)
            val deadline = detectDeadline(clause, n)
            val priority = when {
                n.hasAny("عاجل", "فورا", "طارئ", "حرج", "اليوم", "ضروري جدا") -> "عاجل"
                n.hasAny("مهم", "اولويه", "رئيسي") -> "مهم"
                else -> "عادي"
            }
            results.add(
                ExtractedActionTask(
                    description = clause,
                    owner = owner,
                    deadline = deadline,
                    priority = priority
                )
            )
        }
        return results.distinctBy { it.description }
    }

    private fun detectOwner(clause: String): String {
        val patterns = listOf(
            Regex("""(?:المسؤول|المكلف|بواسطة|يتولى|على)\s*(?:الأخ|الاخ|الأستاذ|الاستاذ|المهندس|المشرف|م\.)?\s*[:\-]?\s*([\u0600-\u06FFa-zA-Z]{2,20}(?:\s+[\u0600-\u06FFa-zA-Z]{2,18})?)"""),
            Regex("""(?:الأخ|المهندس|المشرف|الأستاذ|المدير)\s+([\u0600-\u06FF]{2,18})""")
        )
        for (p in patterns) {
            val match = p.find(clause)?.groupValues?.getOrNull(1)?.trim()
            if (!match.isNullOrBlank() && match !in setOf("ان", "أن", "عمل", "تنفيذ", "كل", "جميع")) {
                return match
            }
        }
        return "غير محدد"
    }

    private fun detectDeadline(clause: String, norm: String): String {
        val explicitDate = Regex("""\d{4}[/-]\d{1,2}[/-]\d{1,2}|\d{1,2}[/-]\d{1,2}""").find(clause)?.value
        if (explicitDate != null) return explicitDate
        return when {
            norm.contains("فورا") || norm.contains("عاجل") -> "فوراً"
            norm.contains("اليوم") || norm.contains("الليله") -> "اليوم"
            norm.contains("غدا") || norm.contains("بكره") -> "غداً"
            norm.contains("بعد بكره") -> "بعد غد"
            norm.contains("الاسبوع") -> "نهاية الأسبوع"
            norm.contains("الشهر") -> "نهاية الشهر"
            else -> "حسب الأولوية"
        }
    }

    private fun extractNumericEntries(clauses: List<String>): List<ExtractedNumericEntry> {
        val items = mutableListOf<ExtractedNumericEntry>()
        for (clause in clauses) {
            val clauseWithoutPrefix = clause.replace(Regex("""^\s*(?:\d+[.)]|[•\-*])\s*"""), "").trim()
            val normalizedText = YemeniDialectNormalizer.normalizeDigitsAndPunctuation(clauseWithoutPrefix)
            // تجنّب خلط التواريخ وأرقام الهواتف مع المبالغ والكميات
            if (Regex("""^\d{4}[/-]\d{1,2}[/-]\d{1,2}$""").matches(normalizedText)) continue

            val strippedDates = normalizedText
                .replace(Regex("""\b\d{4}[/-]\d{1,2}[/-]\d{1,2}\b"""), " ")
                .replace(Regex("""(?<=\d)[،,.]+"""), "")

            // صيغة (الكمية [وصف/وحدة] × السعر) مثلاً: 10 أكياس × 3500 أو 3 أكياس إسمنت × 5000
            val multRegex = Regex("""(\d+(?:\.\d+)?)\s*([\u0600-\u06FF]{2,18}(?:\s+[\u0600-\u06FF]{2,18}){0,3})?\s*[*×x]\s*(\d+(?:\.\d+)?)""")
            val multMatches = multRegex.findAll(strippedDates).toList()
            var remainingText = strippedDates
            for (multMatch in multMatches) {
                val qty = multMatch.groupValues[1].toDoubleOrNull()
                val middleDesc = multMatch.groupValues[2].trim()
                val price = multMatch.groupValues[3].toDoubleOrNull()
                if (qty != null && price != null) {
                    val outerLabel = if (multMatches.size == 1) {
                        strippedDates.removeRange(multMatch.range)
                            .replace(Regex("""[:=\-–—]+"""), " ").trim()
                    } else {
                        ""
                    }
                    val label = listOf(outerLabel, middleDesc)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                        .ifBlank { "بند محسوب" }
                    val qtyFmt = if (abs(qty - qty.roundToLong()) < 1e-9) qty.roundToLong().toString() else qty.toString()
                    val priceFmt = if (abs(price - price.roundToLong()) < 1e-9) price.roundToLong().toString() else price.toString()
                    items.add(
                        ExtractedNumericEntry(
                            label = label,
                            value = qty * price,
                            unitHint = (detectUnitHint(clause) + " ($qtyFmt × $priceFmt)").trim(),
                            rawContext = clause
                        )
                    )
                    remainingText = remainingText.replaceFirst(multMatch.value, " ")
                }
            }
            remainingText = remainingText.replace(Regex("""\s+"""), " ").trim()
            if (remainingText.isBlank()) continue

            val itemRegex = Regex("""([\u0600-\u06FFa-zA-Z]{2,24}(?:\s+[\u0600-\u06FFa-zA-Z]{1,16}){0,3})\s*[:=\-]?\s*(-?\d+(?:\.\d+)?)""")
            for (match in itemRegex.findAll(remainingText)) {
                val rawLbl = match.groupValues[1]
                val num = match.groupValues[2].toDoubleOrNull() ?: continue
                val lbl = cleanLabel(rawLbl)
                if (lbl.length >= 2 && num < 10_000_000_000.0) {
                    items.add(
                        ExtractedNumericEntry(
                            label = lbl,
                            value = num,
                            unitHint = detectUnitHint(clause),
                            rawContext = clause
                        )
                    )
                }
            }
        }
        return items
    }

    private fun cleanLabel(rawLabel: String): String = rawLabel
        .replace(Regex("""[:=\-–—]+"""), " ")
        .replace(Regex("""\b(ريال|دولار|يورو|كجم|كيلو|لتر|متر|كيس|صندوق|قطعة|ساعة|يوم|سعر|قيمة|مبلغ|تكلفة|بـ)\b"""), " ")
        .replace(Regex("""^(?:و|من|في|على|إلى)\s+"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun detectUnitHint(text: String): String {
        val norm = LocalGeminiEngine.normalizeArabic(text)
        return when {
            norm.contains("ريال سعودي") -> "ريال سعودي"
            norm.contains("ريال") -> "ريال"
            norm.contains("دولار") -> "دولار"
            norm.contains("لتر") -> "لتر"
            norm.contains("كجم") || norm.contains("كيلو") -> "كجم"
            norm.contains("طن") -> "طن"
            norm.contains("كيس") || norm.contains("اكياس") -> "كيس"
            norm.contains("ساعه") -> "ساعة"
            norm.contains("متر") -> "متر"
            norm.contains("لبنه") -> "لبنة"
            else -> ""
        }
    }

    private fun extractRisks(clauses: List<String>): List<String> {
        val riskMarkers = listOf(
            "نقص", "عجز", "عطل", "خراب", "توقف", "تاخير", "تلف", "خطر", "تسريب", "نافد",
            "انقطاع", "ضعف", "مشكله", "ازمه", "حرجه", "حرج", "شكوى", "فشل", "خساره"
        )
        return clauses.filter { c ->
            val n = LocalGeminiEngine.normalizeArabic(c)
            riskMarkers.any { n.contains(it) }
        }.distinct()
    }

    private fun buildRecommendations(
        category: String,
        decisionsCount: Int,
        tasksCount: Int,
        risksCount: Int,
        hasNumbers: Boolean
    ): List<String> {
        val recs = mutableListOf<String>()
        if (risksCount > 0) {
            recs.add("معالجة العوائق أو الأعطال المذكورة ($risksCount بند مرصود) أولاً وتحديد بديل تشغيلي فوري في الموقع.")
        }
        if (tasksCount > 0) {
            recs.add("توزيع التكليفات الـ $tasksCount على أعضاء الفريق عبر شبكة «سند» المحلية مع تثبيت مواعيد الإنجاز.")
        }
        if (hasNumbers) {
            recs.add("مراجعة المجاميع المستخرجة وتصديرها بصيغة Excel لحفظها في ملف العُهد أو الموازنة الميدانية.")
        }
        if (decisionsCount == 0 && tasksCount == 0) {
            recs.add("اعتماد النقاط الواردة كمحضر رسمي بصيغة Word أو PDF وتحديد المسؤول عن كل خطوة تالية.")
        }
        if (category.contains("ريفية") || category.contains("صيانة")) {
            recs.add("توثيق قراءة المعدات/الآبار وقطع الغيار المتبقية بعد انتهاء الجولة الميدانية.")
        }
        return recs.distinct()
    }

    private fun buildExecutiveSummary(
        category: String,
        clauses: List<String>,
        decisions: List<String>,
        tasks: List<ExtractedActionTask>,
        numericEntries: List<ExtractedNumericEntry>,
        totalNumeric: Double?,
        risks: List<String>
    ): String {
        val parts = mutableListOf<String>()
        parts.add("تم تحليل المعطيات تحت تصنيف «$category» (${clauses.size} بند رئيسي).")
        if (decisions.isNotEmpty() || tasks.isNotEmpty()) {
            parts.add("استُخلص ${decisions.size} قرار/اعتماد و${tasks.size} مهمة تنفيذية.")
        }
        if (totalNumeric != null && numericEntries.isNotEmpty()) {
            val rounded = if (abs(totalNumeric - totalNumeric.roundToLong()) < 1e-9) {
                totalNumeric.roundToLong().toString()
            } else {
                String.format(Locale.US, "%.2f", totalNumeric)
            }
            parts.add("رُصد ${numericEntries.size} بنداً كمياً/مالياً بإجمالي محسوب قدره $rounded.")
        }
        if (risks.isNotEmpty()) {
            parts.add("توجد ${risks.size} ملاحظات تحتاج تدخلاً أو متابعة عاجلة.")
        }
        return parts.joinToString(" ")
    }

    private fun String.hasAny(vararg keywords: String): Boolean =
        keywords.any { this.contains(LocalGeminiEngine.normalizeArabic(it)) }
}
