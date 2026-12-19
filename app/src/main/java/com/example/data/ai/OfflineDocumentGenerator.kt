package com.example.data.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

enum class DocumentExportFormat(
    val extension: String,
    val mimeType: String,
    val badgeLabel: String,
    val displayAr: String
) {
    PDF(
        extension = "pdf",
        mimeType = "application/pdf",
        badgeLabel = "PDF",
        displayAr = "مستند PDF"
    ),
    XLSX(
        extension = "xlsx",
        mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        badgeLabel = "XLSX",
        displayAr = "جدول Excel"
    ),
    DOCX(
        extension = "docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        badgeLabel = "DOCX",
        displayAr = "مستند Word"
    )
}

enum class DocumentDesignStyle(
    val key: String,
    val titleAr: String,
    val descriptionAr: String,
    val primaryColorHex: String,
    val accentColorHex: String,
    val headerBgColorHex: String,
    val totalBgColorHex: String,
    val altRowBgColorHex: String,
    val borderHex: String
) {
    FORMAL_REPORT(
        key = "FORMAL_REPORT",
        titleAr = "تقرير رسمي معتمد",
        descriptionAr = "ترويسة زمردية ملكية مع فواصل مهنية وجداول محكمة",
        primaryColorHex = "006D56",
        accentColorHex = "00A884",
        headerBgColorHex = "007A60",
        totalBgColorHex = "D1FAE5",
        altRowBgColorHex = "F1F5F9",
        borderHex = "CBD5E1"
    ),
    TABULAR_STRUCTURED(
        key = "TABULAR_STRUCTURED",
        titleAr = "جدولي منظم ومالي",
        descriptionAr = "خطوط كحلية داكنة وجداول مخططة بارزة وإجمالي حسابي مميز",
        primaryColorHex = "1E3A8A",
        accentColorHex = "2563EB",
        headerBgColorHex = "1D4ED8",
        totalBgColorHex = "DBEAFE",
        altRowBgColorHex = "EFF6FF",
        borderHex = "93C5FD"
    ),
    MINIMAL_CARD_LIST(
        key = "MINIMAL_CARD_LIST",
        titleAr = "مبسط / بطاقات وعناصر",
        descriptionAr = "بطاقات ناعمة بإطارات أنيقة، فواصل خفيفة وقوائم عصرية رحبة",
        primaryColorHex = "0F766E",
        accentColorHex = "0D9488",
        headerBgColorHex = "115E59",
        totalBgColorHex = "CCFBF1",
        altRowBgColorHex = "F0FDFA",
        borderHex = "99F6E4"
    );

    companion object {
        fun detectFromPrompt(prompt: String): DocumentDesignStyle {
            val norm = LocalGeminiEngine.normalizeArabic(prompt)
            return when {
                norm.contains("مبسط") || norm.contains("بطاق") || norm.contains("قائم") ||
                    norm.contains("عناصر") || norm.contains("كروت") || norm.contains("خفيف") ||
                    norm.contains("حديث") || norm.contains("مينيمال") -> MINIMAL_CARD_LIST
                norm.contains("جدول") || norm.contains("مالي") || norm.contains("حساب") ||
                    norm.contains("ميزاني") || norm.contains("ارقام") || norm.contains("مبيعات") ||
                    norm.contains("جرد") || norm.contains("كشف") -> TABULAR_STRUCTURED
                else -> FORMAL_REPORT
            }
        }
    }
}

data class DocumentSection(
    val heading: String,
    val paragraphs: List<String> = emptyList(),
    val bullets: List<String> = emptyList(),
    val isBoxedCard: Boolean = false
)

data class StructuredDocumentData(
    val title: String,
    val subtitle: String,
    val fileBaseName: String,
    val sections: List<DocumentSection>,
    val tableHeaders: List<String> = emptyList(),
    val tableRows: List<List<String>> = emptyList(),
    val numericColumnIndex: Int? = null,
    val isQuotedEditedDoc: Boolean = false,
    val designStyle: DocumentDesignStyle = DocumentDesignStyle.FORMAL_REPORT
)

data class GeneratedDocumentResult(
    val localFile: File,
    val contentUri: Uri,
    val fileName: String,
    val fileSizeBytes: Long,
    val format: DocumentExportFormat,
    val mimeType: String,
    val summaryText: String
)

object DocumentPlanBuilder {

    private val NUMBER_PATTERN = Regex("""-?\d+(?:[.,٫]\d+)?""")

    fun detectRequestedFormat(prompt: String): DocumentExportFormat? {
        val norm = LocalGeminiEngine.normalizeArabic(prompt)
        val wantsDocWord = norm.contains("ملف") || norm.contains("مستند") || norm.contains("تقرير") ||
            norm.contains("جدول") || norm.contains("انشئ") || norm.contains("اصنع") ||
            norm.contains("صدر") || norm.contains("تصدير") || norm.contains("حفظ") ||
            norm.contains("حول") || norm.contains("سوي") || norm.contains("اعمل") ||
            norm.contains("اكتب") || norm.contains("صمم") || norm.contains("جهز")

        return when {
            norm.contains("pdf") || norm.contains("بي دي اف") || norm.contains("بدف") -> DocumentExportFormat.PDF
            norm.contains("excel") || norm.contains("xlsx") || norm.contains("xls") ||
                norm.contains("اكسل") || norm.contains("إكسل") || norm.contains("جدول بيانات") ||
                norm.contains("شيت") -> DocumentExportFormat.XLSX
            norm.contains("word") || norm.contains("docx") || norm.contains("doc") ||
                norm.contains("وورد") || norm.contains("ورد") -> DocumentExportFormat.DOCX
            wantsDocWord && (norm.contains("تصدير") || norm.contains("انشئ ملف") ||
                norm.contains("اصنع ملف") || norm.contains("حفظ كملف") || norm.contains("حوله ملف")) -> {
                when {
                    norm.contains("جدول") || norm.contains("ميزانيه") || norm.contains("مصاريف") ||
                        norm.contains("مبيعات") || norm.contains("جرد") || norm.contains("رواتب") -> DocumentExportFormat.XLSX
                    norm.contains("عقد") || norm.contains("رساله") || norm.contains("خطاب") ||
                        norm.contains("اتفاق") -> DocumentExportFormat.DOCX
                    else -> DocumentExportFormat.PDF
                }
            }
            else -> null
        }
    }

    fun buildDocumentPlan(
        prompt: String,
        format: DocumentExportFormat,
        contextReply: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        explicitStyle: DocumentDesignStyle? = null
    ): StructuredDocumentData {
        val raw = prompt.trim()
        val cleanedTopic = stripCommandPrefixes(raw)
        val sourceText = if (isShortExportFollowUp(cleanedTopic) && !contextReply.isNullOrBlank()) {
            contextReply.trim()
        } else {
            cleanedTopic.ifBlank { contextReply?.trim().orEmpty().ifBlank { raw } }
        }

        val designStyle = explicitStyle ?: DocumentDesignStyle.detectFromPrompt(raw)
        val dateLabel = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
        val title = deriveDocumentTitle(cleanedTopic, sourceText, format)
        val fileBaseName = sanitizeFileBaseName(title)
        val subtitle = "وثيقة منشأة محلياً بدون إنترنت • التاريخ: $dateLabel"

        val explicitBoxes = detectExplicitBoxes(sourceText)
        val explicitCustomTable = detectExplicitCustomTable(sourceText)
        if (explicitCustomTable != null) {
            return StructuredDocumentData(
                title = title,
                subtitle = subtitle,
                fileBaseName = fileBaseName,
                sections = explicitBoxes,
                tableHeaders = explicitCustomTable.first,
                tableRows = explicitCustomTable.second,
                numericColumnIndex = null,
                designStyle = designStyle
            )
        }
        if (explicitBoxes.isNotEmpty()) {
            return StructuredDocumentData(
                title = title,
                subtitle = subtitle,
                fileBaseName = fileBaseName,
                sections = explicitBoxes,
                tableHeaders = emptyList(),
                tableRows = emptyList(),
                numericColumnIndex = null,
                designStyle = designStyle
            )
        }

        val sourceNorm = LocalGeminiEngine.normalizeArabic(sourceText)
        val sourceDialect = YemeniDialectNormalizer.cleanAndNormalize(sourceText)
        val isContractOrLetterDoc = sourceNorm.contains("عقد") || sourceNorm.contains("اتفاق") ||
            sourceNorm.contains("رساله") || sourceNorm.contains("خطاب") || sourceNorm.contains("اعتذار") ||
            sourceNorm.contains("دعوه") || sourceNorm.contains("عرض سعر")
        val isFollowUpFromDeepReply = sourceText.contains("التحليل المؤسسي والميداني العميق") ||
            sourceText.contains("تحليل وتلخيص محادثة")
        if (!isContractOrLetterDoc && (isFollowUpFromDeepReply ||
                (sourceText.length >= 120 && FieldAndEnterpriseAnalyzer.shouldRunDeepAnalysis(sourceText, sourceNorm, sourceDialect)))
        ) {
            val deepPlan = FieldAndEnterpriseAnalyzer.analyze(sourceText).toStructuredDocumentData(format, nowMillis)
            if (deepPlan.sections.isNotEmpty() || deepPlan.tableRows.isNotEmpty()) {
                return deepPlan.copy(designStyle = designStyle)
            }
        }

        val lines = sourceText
            .replace("؛", "\n")
            .split('\n')
            .map { it.trim().trimStart('-', '•', '*', '1', '2', '3', '4', '5', '6', '7', '8', '9', '0', '.', ')', ' ') }
            .filter { it.isNotBlank() }

        val expandedClauses = if (lines.size <= 1) {
            sourceText
                .split(Regex("""\s*[،,؛\n]\s*|\s+(?:ثم|وكذلك|وأيضاً|وايضا|وبعدين)\s+"""))
                .map { it.trim() }
                .filter { it.length >= 2 }
        } else {
            lines
        }

        // Try extracting structured numeric / key-value table items
        val extractedPairs = extractKeyValueOrNumericItems(expandedClauses)
        val sections = mutableListOf<DocumentSection>()
        val tableHeaders: List<String>
        val tableRows: List<List<String>>
        val numericColIndex: Int?

        if (extractedPairs.isNotEmpty() && (format == DocumentExportFormat.XLSX || extractedPairs.size >= 2)) {
            val hasNumbers = extractedPairs.any { it.numericValue != null }
            if (hasNumbers) {
                tableHeaders = listOf("م", "البند / البيان", "القيمة / المبلغ", "ملاحظات")
                tableRows = extractedPairs.mapIndexed { idx, item ->
                    val valCell = item.numericValue?.let { formatNumberClean(it) } ?: item.detailText.ifBlank { "—" }
                    val noteCell = if (item.numericValue != null) item.detailText.ifBlank { "مدرج" } else "بند نصي"
                    listOf((idx + 1).toString(), item.label, valCell, noteCell)
                }
                numericColIndex = 2
            } else {
                tableHeaders = listOf("م", "البند", "التفاصيل")
                tableRows = extractedPairs.mapIndexed { idx, item ->
                    listOf((idx + 1).toString(), item.label, item.detailText.ifBlank { "—" })
                }
                numericColIndex = null
            }

            val totalVal = extractedPairs.mapNotNull { it.numericValue }.takeIf { it.isNotEmpty() }?.sum()
            val summaryLines = mutableListOf("عدد البنود المستخلصة: ${tableRows.size}")
            if (totalVal != null) {
                summaryLines.add("الإجمالي المحسوب تلقائياً: ${formatNumberClean(totalVal)}")
            }
            sections.add(
                DocumentSection(
                    heading = "ملخص البيانات",
                    paragraphs = summaryLines
                )
            )
            if (lines.size > extractedPairs.size) {
                val extraNotes = lines.filter { line ->
                    extractedPairs.none { p -> line.contains(p.label, ignoreCase = true) }
                }
                if (extraNotes.isNotEmpty()) {
                    sections.add(
                        DocumentSection(
                            heading = "تفاصيل وملاحظات إضافية",
                            bullets = extraNotes
                        )
                    )
                }
            }
        } else {
            // Narrative, letter, contract, report, or action plan
            val norm = LocalGeminiEngine.normalizeArabic(sourceText)
            val isContractOrLetter = norm.contains("عقد") || norm.contains("اتفاق") ||
                norm.contains("رساله") || norm.contains("خطاب") || norm.contains("اعتذار") ||
                norm.contains("دعوه") || norm.contains("عرض سعر")

            if (isContractOrLetter) {
                val drafted = LocalGeminiEngine.draftContextualLetterOrContract(sourceText)
                val draftParagraphs = drafted.split('\n').map { it.trim() }.filter { it.isNotBlank() }
                sections.add(
                    DocumentSection(
                        heading = "النص الرسمي المعتمد",
                        paragraphs = draftParagraphs
                    )
                )
                if (expandedClauses.size >= 2) {
                    sections.add(
                        DocumentSection(
                            heading = "البنود والمعطيات الأساسية",
                            bullets = expandedClauses.take(12)
                        )
                    )
                }
                tableHeaders = if (format == DocumentExportFormat.XLSX) {
                    listOf("م", "البند", "الحالة")
                } else {
                    emptyList()
                }
                tableRows = if (format == DocumentExportFormat.XLSX) {
                    expandedClauses.mapIndexed { i, c -> listOf((i + 1).toString(), c, "معتمد") }
                } else {
                    emptyList()
                }
                numericColIndex = null
            } else {
                val cleanBullets = expandedClauses.ifEmpty { listOf(sourceText) }
                val userExplicitlyAskedTable = norm.contains("جدول") || format == DocumentExportFormat.XLSX
                sections.add(
                    DocumentSection(
                        heading = if (cleanBullets.size == 1) "النص المطلوب" else "العناصر المحددة",
                        paragraphs = if (cleanBullets.size == 1) listOf(cleanBullets.first()) else emptyList(),
                        bullets = if (cleanBullets.size > 1) cleanBullets else emptyList()
                    )
                )
                if (userExplicitlyAskedTable) {
                    tableHeaders = listOf("م", "البند")
                    tableRows = cleanBullets.mapIndexed { idx, clause ->
                        listOf((idx + 1).toString(), clause)
                    }
                } else {
                    tableHeaders = emptyList()
                    tableRows = emptyList()
                }
                numericColIndex = null
            }
        }

        return StructuredDocumentData(
            title = title,
            subtitle = subtitle,
            fileBaseName = fileBaseName,
            sections = sections,
            tableHeaders = tableHeaders,
            tableRows = tableRows,
            numericColumnIndex = numericColIndex,
            designStyle = designStyle
        )
    }

    private data class ExtractedItem(
        val label: String,
        val numericValue: Double?,
        val detailText: String
    )

    private fun extractKeyValueOrNumericItems(clauses: List<String>): List<ExtractedItem> {
        val result = mutableListOf<ExtractedItem>()
        for (rawClause in clauses) {
            val clause = rawClause.trim()
            if (clause.isBlank()) continue

            // Pattern 1: "key : value" or "key - value" or "key = value"
            val kvMatch = Regex("""^(.+?)\s*[:=\-–—]\s*(.+)$""").find(clause)
            if (kvMatch != null) {
                val label = kvMatch.groupValues[1].trim()
                val rhs = kvMatch.groupValues[2].trim()
                val num = extractSingleNumber(rhs)
                if (label.isNotBlank() && rhs.isNotBlank()) {
                    result.add(ExtractedItem(label = label, numericValue = num, detailText = rhs))
                    continue
                }
            }

            // Pattern 2: "label 1500 ..." or "1500 label"
            val numMatches = NUMBER_PATTERN.findAll(
                LocalGeminiEngine.normalizeArabic(clause)
            ).toList()
            if (numMatches.size == 1) {
                val match = numMatches.first()
                val num = match.value.replace(',', '.').replace('٫', '.').toDoubleOrNull()
                val labelPart = (clause.substring(0, match.range.first) + " " +
                    clause.substring((match.range.last + 1).coerceAtMost(clause.length)))
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (num != null && labelPart.length >= 2) {
                    result.add(ExtractedItem(label = labelPart, numericValue = num, detailText = clause))
                    continue
                }
            }

            // Pattern 3: Multiple items with inline numbers inside one line e.g. "رواتب 2000 وايجار 500"
            val inlinePairs = Regex("""([\u0600-\u06FFa-zA-Z][\u0600-\u06FFa-zA-Z\s]{1,30}?)\s+(-?\d+(?:[.,]\d+)?)""")
                .findAll(LocalGeminiEngine.normalizeArabic(clause))
                .toList()
            if (inlinePairs.size >= 2) {
                for (pair in inlinePairs) {
                    val lbl = pair.groupValues[1].trim()
                        .removePrefix("و").trim()
                    val num = pair.groupValues[2].replace(',', '.').toDoubleOrNull()
                    if (lbl.isNotBlank() && num != null) {
                        result.add(ExtractedItem(label = lbl, numericValue = num, detailText = "مستخلص تلقائياً"))
                    }
                }
            }
        }
        return result
    }

    private fun extractSingleNumber(text: String): Double? {
        val norm = YemeniDialectNormalizer.normalizeDigitsAndPunctuation(text)
        val matches = NUMBER_PATTERN.findAll(norm).toList()
        if (matches.size != 1) return null
        return matches.first().value.replace(',', '.').toDoubleOrNull()
    }

    private fun stripCommandPrefixes(raw: String): String {
        var s = raw.trim()
        val prefixes = listOf(
            "من فضلك", "لو سمحت", "يا خبير", "أريد", "اريد", "اشتي", "ابغى", "ابي",
            "سوي لي", "سو لي", "اعمل لي", "انشئ لي", "أنشئ لي", "جهز لي", "اكتب لي",
            "صمم لي", "صدّره", "صدره", "صدّر", "صدر", "حوّل", "حول", "حوله", "احفظ", "احفظه",
            "ملف", "مستند", "جدول", "تقرير", "شيت", "pdf", "xlsx", "docx", "excel", "word",
            "بي دي اف", "اكسل", "إكسل", "وورد"
        )
        var changed = true
        while (changed) {
            changed = false
            for (p in prefixes) {
                if (s.startsWith(p, ignoreCase = true)) {
                    s = s.substring(p.length).trim()
                    changed = true
                }
            }
        }
        return s.trim()
    }

    private fun isShortExportFollowUp(cleaned: String): Boolean {
        val norm = LocalGeminiEngine.normalizeArabic(cleaned)
        val keywords = listOf(
            "هذا", "هدا", "الكلام", "الرد", "النص", "الجدول", "التقرير",
            "السابق", "ملف", "تصدير", "حفظ", "له", "لها", "الي", "الى",
            "excel", "xlsx", "docx", "pdf", "word", "اكسل", "إكسل", "وورد", "بي دي اف", "صدر", "صدّره", "حول", "حوله"
        )
        return norm.isBlank() || keywords.any { norm.contains(it) } || norm.length <= 16
    }

    private fun deriveDocumentTitle(cleanedTopic: String, sourceText: String, format: DocumentExportFormat): String {
        val candidate = sourceText.lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.take(58)
            .orEmpty()
        return when {
            cleanedTopic.length in 3..58 && !isShortExportFollowUp(cleanedTopic) -> cleanedTopic
            candidate.length >= 3 -> candidate
            else -> "${format.displayAr} — سند"
        }
    }

    fun detectExplicitBoxes(text: String): List<DocumentSection> {
        val ordinalOrNum = """(?:الأول|الأولى|الاول|الاولى|الثاني|الثانية|الثالث|الثالثة|الرابع|الرابعة|الخامس|الخامسة|السادس|السادسة|السابع|السابعة|الثامن|الثامنة|التاسع|التاسعة|العاشر|العاشرة|رقم\s*\d+|\d+)"""
        val boxNoun = """(?:المربع\s+النصي|مربع\s+نصي|المربع|مربع|الخانة|خانة|الحقل|حقل|الصندوق|صندوق|الفقرة|فقرة|القسم|قسم|الطرف|البطاقة)"""
        val boundary = """(?:^|\n|(?:[،,;.]\s*(?:و\s+)?)|(?:\s+ثم\s+)|(?:\s+و\s+(?=في\s+$boxNoun|$boxNoun)))"""
        val pattern = Regex(
            """$boundary(?:في\s+)?($boxNoun\s+$ordinalOrNum(?:\s*\([^)]+\))?)\s*(?:[:=–—\-]|هو|هي|يكون|تكون|يحتوي\s+على|تحتوي\s+على)?\s*""",
            RegexOption.IGNORE_CASE
        )
        val matches = pattern.findAll(text).toList()
        if (matches.isEmpty()) return emptyList()

        val sections = mutableListOf<DocumentSection>()
        for (i in matches.indices) {
            val match = matches[i]
            val heading = match.groupValues[1].trim()
            val startContent = match.range.last + 1
            val endContent = if (i + 1 < matches.size) matches[i + 1].range.first else text.length
            val rawChunk = text.substring(startContent, endContent)
                .trim()
                .trimEnd('،', ',', '؛', ';')
                .trim()
            val lines = rawChunk.split('\n')
                .map { it.trim().trimStart('-', '•', '*', ' ') }
                .filter { it.isNotBlank() }
            if (lines.isNotEmpty() || matches.size >= 1) {
                sections.add(
                    DocumentSection(
                        heading = heading,
                        paragraphs = if (lines.isNotEmpty()) lines else listOf("—"),
                        isBoxedCard = true
                    )
                )
            }
        }
        return sections
    }

    fun detectExplicitCustomTable(text: String): Pair<List<String>, List<List<String>>>? {
        val headerMatch = Regex(
            """(?:^|\n|[،,;.]\s*)(?:الأعمدة|الاعمدة|عناوين\s+الأعمدة|العناوين|الهيدر|أعمدة\s+الجدول|اعمدة\s+الجدول)\s*(?:هي|تكون|[:=])?\s*([^\n]+)"""
        ).find(text)
        if (headerMatch != null) {
            var headersLine = headerMatch.groupValues[1].trim()
            var inlineRowsRemainder = ""
            val inlineRowSplit = Regex("""\s*(?:[،,;.]\s*)?(?:الصفوف|الصف\s+(?:الأول|الاول|1)|السطر\s+(?:الأول|الاول|1))\s*(?:هي|[:=]|$)\s*""")
                .find(headersLine)
            if (inlineRowSplit != null) {
                inlineRowsRemainder = headersLine.substring(inlineRowSplit.range.last + 1).trim()
                headersLine = headersLine.substring(0, inlineRowSplit.range.first).trim()
            }

            val headers = headersLine.split(Regex("""[,،|؛\t]+|\s+و\s+"""))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            if (headers.size >= 2) {
                val afterHeader = (inlineRowsRemainder + "\n" + text.substring(headerMatch.range.last + 1)).trim()
                val rows = mutableListOf<List<String>>()

                val spokenRowMatches = Regex(
                    """(?:^|\n|[،,;]\s*)(?:الصف|السطر)\s*(?:الأول|الاول|الثاني|الثالث|الرابع|الخامس|السادس|السابع|الثامن|التاسع|العاشر|\d+)\s*[:=–—\-]?\s*"""
                ).findAll(afterHeader).toList()

                if (spokenRowMatches.isNotEmpty()) {
                    for (i in spokenRowMatches.indices) {
                        val m = spokenRowMatches[i]
                        val start = m.range.last + 1
                        val end = if (i + 1 < spokenRowMatches.size) spokenRowMatches[i + 1].range.first else afterHeader.length
                        val rowText = afterHeader.substring(start, end).trim().trimEnd('،', ',', '؛', ';')
                        val cells = rowText.split(Regex("""[,،|؛\t]+""")).map { it.trim() }.filter { it.isNotBlank() }
                        if (cells.isNotEmpty()) {
                            rows.add(normalizeRowLength(cells, headers.size))
                        }
                    }
                } else {
                    val lines = afterHeader.split('\n').map { it.trim() }.filter { it.isNotBlank() }
                    for (l in lines) {
                        if (Regex("""^(?:الصفوف|البيانات)\s*[:=]?$""").matches(l)) continue
                        val cleanLine = l.replace(Regex("""^(?:الصف\s+\d+|السطر\s+\d+|\d+\s*[.):\-])\s*[:=–—\-]?\s*"""), "").trim()
                        val cells = cleanLine.split(Regex("""[,،|؛\t]+""")).map { it.trim() }.filter { it.isNotBlank() }
                        if (cells.isNotEmpty()) {
                            rows.add(normalizeRowLength(cells, headers.size))
                        }
                    }
                }
                if (rows.isNotEmpty()) {
                    return Pair(headers, rows)
                }
            }
        }

        val pipeLines = text.split('\n').map { it.trim() }.filter { it.contains('|') && it.length >= 3 }
        if (pipeLines.size >= 2) {
            val nonSepLines = pipeLines.filterNot { line ->
                line.replace("|", "").replace("-", "").replace(":", "").isBlank()
            }
            if (nonSepLines.size >= 2) {
                val headers = nonSepLines.first().split('|').map { it.trim() }.filter { it.isNotBlank() }
                if (headers.size >= 2) {
                    val rows = nonSepLines.drop(1).map { line ->
                        normalizeRowLength(
                            line.split('|').map { it.trim() }.filterIndexed { idx, s ->
                                !(idx == 0 && s.isBlank()) && !(idx == line.split('|').lastIndex && s.isBlank())
                            },
                            headers.size
                        )
                    }.filter { row -> row.any { it.isNotBlank() } }
                    if (rows.isNotEmpty()) {
                        return Pair(headers, rows)
                    }
                }
            }
        }
        return null
    }

    private fun normalizeRowLength(cells: List<String>, targetSize: Int): List<String> {
        return List(targetSize) { idx -> cells.getOrElse(idx) { "" } }
    }

    fun sanitizeFileBaseName(title: String): String {
        val safe = title
            .replace(Regex("""[^\u0600-\u06FFa-zA-Z0-9_\- ]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .take(36)
            .trim('_')
        val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
        return if (safe.length >= 2) "${safe}_$stamp" else "Sanad_Doc_$stamp"
    }

    fun formatNumberClean(value: Double): String {
        val roundedInt = value.roundToLong()
        if (abs(value - roundedInt) < 1e-9 && abs(value) < 1e14) {
            return roundedInt.toString()
        }
        return String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }
}

object OoxmlSpreadsheetWriter {

    fun writeXlsxToBytes(data: StructuredDocumentData): ByteArray {
        val baos = ByteArrayOutputStream()
        writeXlsxToStream(data, baos)
        return baos.toByteArray()
    }

    fun writeXlsxToStream(data: StructuredDocumentData, outputStream: OutputStream) {
        val sharedStrings = LinkedHashMap<String, Int>()
        fun intern(text: String): Int = sharedStrings.getOrPut(text) { sharedStrings.size }

        // Build rows model: (rowIndex 1-based, cells)
        data class CellSpec(val colIdx: Int, val styleIdx: Int, val stringIdx: Int? = null, val numValue: Double? = null, val formula: String? = null)
        val sheetRows = mutableListOf<List<CellSpec>>()
        var nextRow = 1

        // Title row (style 1)
        sheetRows.add(listOf(CellSpec(colIdx = 0, styleIdx = 1, stringIdx = intern(data.title))))
        nextRow++

        // Subtitle row (style 2)
        sheetRows.add(listOf(CellSpec(colIdx = 0, styleIdx = 2, stringIdx = intern(data.subtitle))))
        nextRow++
        nextRow++ // Blank spacer row

        val headers = data.tableHeaders.ifEmpty { listOf("م", "البند / البيان") }
        val rows = data.tableRows.ifEmpty {
            data.sections.flatMap { sec ->
                val list = mutableListOf<String>()
                list.add(sec.heading)
                list.addAll(sec.paragraphs)
                list.addAll(sec.bullets)
                list
            }.mapIndexed { i, text -> listOf((i + 1).toString(), text) }
        }

        val colWidths = IntArray(max(headers.size, 2)) { 18 }
        colWidths[0] = max(10, (headers.getOrNull(0)?.length ?: 4) + 6)

        // Header row (style 3)
        val headerRowNum = nextRow
        sheetRows.add(
            headers.mapIndexed { c, h ->
                colWidths[c] = max(colWidths[c], (h.length + 6).coerceAtMost(48))
                CellSpec(colIdx = c, styleIdx = 3, stringIdx = intern(h))
            }
        )
        nextRow++

        val dataStartRow = nextRow
        for ((rowIdx, rowVals) in rows.withIndex()) {
            val rowCells = mutableListOf<CellSpec>()
            val rowStyle = if (rowIdx % 2 == 1) 6 else 4
            for (c in headers.indices) {
                val rawCell = rowVals.getOrElse(c) { "" }
                colWidths[c] = max(colWidths[c], (rawCell.length + 6).coerceAtMost(54))
                val parsedNum = rawCell.replace(",", "").toDoubleOrNull()
                val shouldBeNumeric = parsedNum != null && (c == 0 || c == data.numericColumnIndex)
                if (shouldBeNumeric) {
                    rowCells.add(CellSpec(colIdx = c, styleIdx = rowStyle, numValue = parsedNum))
                } else {
                    rowCells.add(CellSpec(colIdx = c, styleIdx = rowStyle, stringIdx = intern(rawCell)))
                }
            }
            sheetRows.add(rowCells)
            nextRow++
        }
        val dataEndRow = nextRow - 1

        // Total formula row if numeric column exists and >= 2 data rows
        val numCol = data.numericColumnIndex
        if (numCol != null && dataEndRow >= dataStartRow && numCol in headers.indices) {
            val colLetter = columnLetter(numCol)
            val totalCells = mutableListOf<CellSpec>()
            for (c in headers.indices) {
                when (c) {
                    0 -> totalCells.add(CellSpec(colIdx = c, styleIdx = 5, stringIdx = intern("الإجمالي")))
                    numCol -> totalCells.add(
                        CellSpec(
                            colIdx = c,
                            styleIdx = 5,
                            formula = "SUM($colLetter$dataStartRow:$colLetter$dataEndRow)"
                        )
                    )
                    else -> totalCells.add(CellSpec(colIdx = c, styleIdx = 5, stringIdx = intern("")))
                }
            }
            sheetRows.add(totalCells)
            nextRow += 2
        } else {
            nextRow++
        }

        // Additional sections summary rows below table
        if (data.sections.isNotEmpty()) {
            sheetRows.add(listOf(CellSpec(colIdx = 0, styleIdx = 3, stringIdx = intern("الملخص والتفاصيل"))))
            nextRow++
            for (sec in data.sections) {
                sheetRows.add(listOf(CellSpec(colIdx = 0, styleIdx = 5, stringIdx = intern(sec.heading))))
                nextRow++
                for (p in sec.paragraphs) {
                    sheetRows.add(listOf(CellSpec(colIdx = 0, styleIdx = 4, stringIdx = intern(p))))
                    nextRow++
                }
                for (b in sec.bullets) {
                    sheetRows.add(listOf(CellSpec(colIdx = 0, styleIdx = 4, stringIdx = intern("• $b"))))
                    nextRow++
                }
            }
        }

        val worksheetXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
            append("""<sheetViews><sheetView workbookViewId="0" showGridLines="1" rightToLeft="1"/></sheetViews>""")
            append("""<sheetFormatPr defaultRowHeight="24"/>""")
            append("""<cols>""")
            colWidths.forEachIndexed { idx, w ->
                val cNum = idx + 1
                append("""<col min="$cNum" max="$cNum" width="${w.coerceIn(10, 56)}" customWidth="1"/>""")
            }
            append("""</cols>""")
            append("""<sheetData>""")
            // Map rows in order using sequential numbers (Row 4 preserved for table header)
            var cursorRow = 1
            for (row in sheetRows) {
                if (row.isEmpty()) continue
                val targetRowNum = when {
                    row.first().styleIdx == 3 && cursorRow == headerRowNum -> headerRowNum
                    else -> cursorRow
                }
                val heightAttr = if (row.first().styleIdx in listOf(3, 5)) """ ht="26" customHeight="1"""" else """ ht="22" customHeight="1""""
                append("""<row r="$targetRowNum"$heightAttr>""")
                for (cell in row) {
                    val ref = "${columnLetter(cell.colIdx)}$targetRowNum"
                    when {
                        cell.formula != null -> {
                            append("""<c r="$ref" s="${cell.styleIdx}"><f>${xmlEscape(cell.formula)}</f></c>""")
                        }
                        cell.numValue != null -> {
                            append("""<c r="$ref" s="${cell.styleIdx}" t="n"><v>${DocumentPlanBuilder.formatNumberClean(cell.numValue)}</v></c>""")
                        }
                        else -> {
                            append("""<c r="$ref" s="${cell.styleIdx}" t="s"><v>${cell.stringIdx ?: 0}</v></c>""")
                        }
                    }
                }
                append("""</row>""")
                cursorRow++
            }
            append("""</sheetData>""")
            append("""</worksheet>""")
        }

        val sharedStringsXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${sharedStrings.size}" uniqueCount="${sharedStrings.size}">""")
            for (s in sharedStrings.keys) {
                append("""<si><t xml:space="preserve">${xmlEscape(s)}</t></si>""")
            }
            append("""</sst>""")
        }

        val style = data.designStyle
        val primaryHex = style.primaryColorHex
        val headerBgHex = style.headerBgColorHex
        val totalBgHex = style.totalBgColorHex
        val altRowBgHex = style.altRowBgColorHex
        val borderHex = style.borderHex

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="4">
    <font><sz val="11"/><name val="Arial"/><color rgb="FF0F172A"/></font>
    <font><b/><sz val="15"/><name val="Arial"/><color rgb="FF$primaryHex"/></font>
    <font><b/><sz val="11"/><name val="Arial"/><color rgb="FFFFFFFF"/></font>
    <font><b/><sz val="11"/><name val="Arial"/><color rgb="FF$primaryHex"/></font>
  </fonts>
  <fills count="5">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF$headerBgHex"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF$totalBgHex"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF$altRowBgHex"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FF$borderHex"/></left>
      <right style="thin"><color rgb="FF$borderHex"/></right>
      <top style="thin"><color rgb="FF$borderHex"/></top>
      <bottom style="thin"><color rgb="FF$borderHex"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="7">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="right" vertical="center" readingOrder="2"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment horizontal="right" vertical="center" readingOrder="2"/></xf>
    <xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1" readingOrder="2"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center" wrapText="1" readingOrder="2"/></xf>
    <xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center" wrapText="1" readingOrder="2"/></xf>
    <xf numFmtId="0" fontId="0" fillId="4" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center" wrapText="1" readingOrder="2"/></xf>
  </cellXfs>
</styleSheet>"""

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
</Types>"""

        val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val workbookRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>
</Relationships>"""

        val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="البيانات" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

        ZipOutputStream(outputStream).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", contentTypesXml)
            writeZipEntry(zip, "_rels/.rels", rootRelsXml)
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml)
            writeZipEntry(zip, "xl/workbook.xml", workbookXml)
            writeZipEntry(zip, "xl/styles.xml", stylesXml)
            writeZipEntry(zip, "xl/sharedStrings.xml", sharedStringsXml)
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", worksheetXml)
        }
    }

    private fun columnLetter(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.reverse().toString()
    }
}

object OoxmlWordWriter {

    fun writeDocxToBytes(data: StructuredDocumentData): ByteArray {
        val baos = ByteArrayOutputStream()
        writeDocxToStream(data, baos)
        return baos.toByteArray()
    }

    fun writeDocxToStream(data: StructuredDocumentData, outputStream: OutputStream) {
        val style = data.designStyle
        val bodyXml = buildString {
            // Document Title
            append(buildRtlParagraph(data.title, fontSizeHalfPt = 36, bold = true, colorHex = style.primaryColorHex, spaceAfter = 120))
            // Subtitle
            append(buildRtlParagraph(data.subtitle, fontSizeHalfPt = 20, bold = false, colorHex = "64748B", spaceAfter = 240))

            for (section in data.sections) {
                if (section.isBoxedCard) {
                    append(buildBoxedSectionTable(section, style))
                } else {
                    append(buildRtlParagraph(section.heading, fontSizeHalfPt = 28, bold = true, colorHex = style.accentColorHex, spaceAfter = 100))
                    for (p in section.paragraphs) {
                        append(buildRtlParagraph(p, fontSizeHalfPt = 24, bold = false, colorHex = "1E293B", spaceAfter = 120))
                    }
                    for (b in section.bullets) {
                        append(buildRtlParagraph("• $b", fontSizeHalfPt = 23, bold = false, colorHex = "1E293B", spaceAfter = 80))
                    }
                }
            }

            if (data.tableHeaders.isNotEmpty() && data.tableRows.isNotEmpty()) {
                if (data.sections.isNotEmpty() && !data.isQuotedEditedDoc) {
                    append(buildRtlParagraph("الجدول المنظم", fontSizeHalfPt = 26, bold = true, colorHex = style.primaryColorHex, spaceAfter = 120))
                }
                append("""<w:tbl>""")
                append("""<w:tblPr>""")
                append("""<w:bidiVisual/>""")
                append("""<w:tblW w:w="9000" w:type="dxa"/>""")
                append("""<w:tblBorders>""")
                append("""<w:top w:val="single" w:sz="6" w:space="0" w:color="${style.borderHex}"/>""")
                append("""<w:left w:val="single" w:sz="6" w:space="0" w:color="${style.borderHex}"/>""")
                append("""<w:bottom w:val="single" w:sz="6" w:space="0" w:color="${style.borderHex}"/>""")
                append("""<w:right w:val="single" w:sz="6" w:space="0" w:color="${style.borderHex}"/>""")
                append("""<w:insideH w:val="single" w:sz="4" w:space="0" w:color="E2E8F0"/>""")
                append("""<w:insideV w:val="single" w:sz="4" w:space="0" w:color="E2E8F0"/>""")
                append("""</w:tblBorders>""")
                append("""</w:tblPr>""")

                // Header row
                append("""<w:tr>""")
                for (h in data.tableHeaders) {
                    append(buildTableCell(h, isHeader = true, style = style))
                }
                append("""</w:tr>""")

                // Data rows
                for ((rowIdx, row) in data.tableRows.withIndex()) {
                    append("""<w:tr>""")
                    for (c in data.tableHeaders.indices) {
                        append(buildTableCell(row.getOrElse(c) { "" }, isHeader = false, isAlternate = rowIdx % 2 == 1, style = style))
                    }
                    append("""</w:tr>""")
                }

                // Total row if numeric
                val numCol = data.numericColumnIndex
                if (numCol != null && numCol in data.tableHeaders.indices) {
                    val sum = data.tableRows.sumOf {
                        it.getOrNull(numCol)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
                    }
                    append("""<w:tr>""")
                    for (c in data.tableHeaders.indices) {
                        val txt = when (c) {
                            0 -> "الإجمالي"
                            numCol -> DocumentPlanBuilder.formatNumberClean(sum)
                            else -> ""
                        }
                        append(buildTableCell(txt, isHeader = false, isTotal = true, style = style))
                    }
                    append("""</w:tr>""")
                }

                append("""</w:tbl>""")
            }
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $bodyXml
    <w:sectPr>
      <w:pgSz w:w="11906" w:h="16838"/>
      <w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/>
      <w:bidi/>
    </w:sectPr>
  </w:body>
</w:document>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault>
      <w:rPr>
        <w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:cs="Arial"/>
        <w:rtl/>
        <w:sz w:val="24"/>
        <w:szCs w:val="24"/>
      </w:rPr>
    </w:rPrDefault>
    <w:pPrDefault>
      <w:pPr><w:bidi/></w:pPr>
    </w:pPrDefault>
  </w:docDefaults>
</w:styles>"""

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

        val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val docRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

        ZipOutputStream(outputStream).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", contentTypesXml)
            writeZipEntry(zip, "_rels/.rels", rootRelsXml)
            writeZipEntry(zip, "word/_rels/document.xml.rels", docRelsXml)
            writeZipEntry(zip, "word/styles.xml", stylesXml)
            writeZipEntry(zip, "word/document.xml", documentXml)
        }
    }

    private fun buildRtlParagraph(
        text: String,
        fontSizeHalfPt: Int,
        bold: Boolean,
        colorHex: String,
        spaceAfter: Int
    ): String {
        val bTag = if (bold) "<w:b/><w:bCs/>" else ""
        return """<w:p><w:pPr><w:bidi/><w:jc w:val="right"/><w:spacing w:after="$spaceAfter"/></w:pPr><w:r><w:rPr><w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:cs="Arial"/><w:rtl/>$bTag<w:color w:val="$colorHex"/><w:sz w:val="$fontSizeHalfPt"/><w:szCs w:val="$fontSizeHalfPt"/></w:rPr><w:t xml:space="preserve">${xmlEscape(text)}</w:t></w:r></w:p>"""
    }

    private fun buildTableCell(
        text: String,
        isHeader: Boolean,
        isTotal: Boolean = false,
        isAlternate: Boolean = false,
        style: DocumentDesignStyle = DocumentDesignStyle.FORMAL_REPORT
    ): String {
        val fill = when {
            isHeader -> style.headerBgColorHex
            isTotal -> style.totalBgColorHex
            isAlternate -> style.altRowBgColorHex
            else -> "FFFFFF"
        }
        val textColor = if (isHeader) "FFFFFF" else "0F172A"
        val bTag = if (isHeader || isTotal) "<w:b/><w:bCs/>" else ""
        val align = if (isHeader) "center" else "right"
        return """<w:tc><w:tcPr><w:shd w:val="clear" w:color="auto" w:fill="$fill"/><w:tcMar><w:top w:w="100" w:type="dxa"/><w:bottom w:w="100" w:type="dxa"/><w:left w:w="120" w:type="dxa"/><w:right w:w="120" w:type="dxa"/></w:tcMar></w:tcPr><w:p><w:pPr><w:bidi/><w:jc w:val="$align"/></w:pPr><w:r><w:rPr><w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:cs="Arial"/><w:rtl/>$bTag<w:color w:val="$textColor"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr><w:t xml:space="preserve">${xmlEscape(text)}</w:t></w:r></w:p></w:tc>"""
    }

    private fun buildBoxedSectionTable(
        section: DocumentSection,
        style: DocumentDesignStyle = DocumentDesignStyle.FORMAL_REPORT
    ): String = buildString {
        append("""<w:tbl>""")
        append("""<w:tblPr>""")
        append("""<w:bidiVisual/>""")
        append("""<w:tblW w:w="9000" w:type="dxa"/>""")
        append("""<w:tblBorders>""")
        append("""<w:top w:val="single" w:sz="12" w:space="0" w:color="${style.accentColorHex}"/>""")
        append("""<w:left w:val="single" w:sz="12" w:space="0" w:color="${style.accentColorHex}"/>""")
        append("""<w:bottom w:val="single" w:sz="12" w:space="0" w:color="${style.accentColorHex}"/>""")
        append("""<w:right w:val="single" w:sz="12" w:space="0" w:color="${style.accentColorHex}"/>""")
        append("""<w:insideH w:val="single" w:sz="6" w:space="0" w:color="${style.borderHex}"/>""")
        append("""</w:tblBorders>""")
        append("""</w:tblPr>""")
        if (section.heading.isNotBlank()) {
            append("""<w:tr><w:tc><w:tcPr><w:shd w:val="clear" w:color="auto" w:fill="${style.totalBgColorHex}"/><w:tcMar><w:top w:w="110" w:type="dxa"/><w:bottom w:w="110" w:type="dxa"/><w:left w:w="160" w:type="dxa"/><w:right w:w="160" w:type="dxa"/></w:tcMar></w:tcPr>""")
            append(buildRtlParagraph(section.heading, fontSizeHalfPt = 26, bold = true, colorHex = style.primaryColorHex, spaceAfter = 0))
            append("""</w:tc></w:tr>""")
        }
        append("""<w:tr><w:tc><w:tcPr><w:shd w:val="clear" w:color="auto" w:fill="FFFFFF"/><w:tcMar><w:top w:w="140" w:type="dxa"/><w:bottom w:w="140" w:type="dxa"/><w:left w:w="160" w:type="dxa"/><w:right w:w="160" w:type="dxa"/></w:tcMar></w:tcPr>""")
        val hasContent = section.paragraphs.isNotEmpty() || section.bullets.isNotEmpty()
        for (p in section.paragraphs) {
            append(buildRtlParagraph(p, fontSizeHalfPt = 24, bold = false, colorHex = "1E293B", spaceAfter = 100))
        }
        for (b in section.bullets) {
            append(buildRtlParagraph("• $b", fontSizeHalfPt = 23, bold = false, colorHex = "1E293B", spaceAfter = 80))
        }
        if (!hasContent) {
            append(buildRtlParagraph(" ", fontSizeHalfPt = 24, bold = false, colorHex = "1E293B", spaceAfter = 60))
        }
        append("""</w:tc></w:tr>""")
        append("""</w:tbl>""")
        append(buildRtlParagraph("", fontSizeHalfPt = 12, bold = false, colorHex = "1E293B", spaceAfter = 140))
    }
}

object OfflineDocumentGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 42f
    private const val MARGIN_TOP = 44f
    private const val MARGIN_BOTTOM = 48f

    fun generateDocument(
        context: Context,
        prompt: String,
        format: DocumentExportFormat,
        contextReply: String? = null
    ): GeneratedDocumentResult? {
        val plan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = prompt,
            format = format,
            contextReply = contextReply
        )
        return writeStructuredDocument(context = context, data = plan, format = format)
    }

    fun writeStructuredDocument(
        context: Context,
        data: StructuredDocumentData,
        format: DocumentExportFormat,
        summaryOverride: String? = null
    ): GeneratedDocumentResult? {
        return runCatching {
            val docsDir = File(context.filesDir, "generated_docs").apply { mkdirs() }
            val safeBase = data.fileBaseName.ifBlank { "sanad_doc_${System.currentTimeMillis()}" }
            val fileName = "$safeBase.${format.extension}"
            val outFile = File(docsDir, fileName)

            when (format) {
                DocumentExportFormat.PDF -> {
                    FileOutputStream(outFile).use { fos ->
                        writeRtlPdfToStream(data, fos)
                    }
                    runCatching {
                        if (outFile.exists()) {
                            savePdfSidecarPlan(context, outFile.readBytes(), data)
                        }
                    }
                }
                DocumentExportFormat.XLSX -> {
                    FileOutputStream(outFile).use { fos ->
                        OoxmlSpreadsheetWriter.writeXlsxToStream(data, fos)
                    }
                }
                DocumentExportFormat.DOCX -> {
                    FileOutputStream(outFile).use { fos ->
                        OoxmlWordWriter.writeDocxToStream(data, fos)
                    }
                }
            }

            if (!outFile.exists() || outFile.length() == 0L) {
                return null
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val rowNote = if (data.tableRows.isNotEmpty()) " • ${data.tableRows.size} صفوف منظمة" else ""
            GeneratedDocumentResult(
                localFile = outFile,
                contentUri = contentUri,
                fileName = fileName,
                fileSizeBytes = outFile.length(),
                format = format,
                mimeType = format.mimeType,
                summaryText = summaryOverride
                    ?: "تم إنشاء ${format.displayAr} محلياً بالكامل ($fileName$rowNote) — يمكنك فتحه أو حفظه ومشاركته فوراً."
            )
        }.getOrNull()
    }

    fun savePdfSidecarPlan(context: Context, pdfBytes: ByteArray, data: StructuredDocumentData) {
        val hash = sha256Hex(pdfBytes)
        val metaDir = File(context.filesDir, "docs_meta").apply { mkdirs() }
        val json = JSONObject().apply {
            put("title", data.title)
            put("subtitle", data.subtitle)
            put("fileBaseName", data.fileBaseName)
            data.numericColumnIndex?.let { put("numericColumnIndex", it) }
            put("isQuotedEditedDoc", data.isQuotedEditedDoc)
            put("designStyle", data.designStyle.name)
            put("sections", JSONArray().apply {
                for (s in data.sections) {
                    put(JSONObject().apply {
                        put("heading", s.heading)
                        put("isBoxedCard", s.isBoxedCard)
                        put("paragraphs", JSONArray(s.paragraphs))
                        put("bullets", JSONArray(s.bullets))
                    })
                }
            })
            put("tableHeaders", JSONArray(data.tableHeaders))
            put("tableRows", JSONArray().apply {
                for (r in data.tableRows) put(JSONArray(r))
            })
        }
        File(metaDir, "$hash.json").writeText(json.toString(), Charsets.UTF_8)
    }

    fun loadPdfSidecarPlan(context: Context, pdfBytes: ByteArray): StructuredDocumentData? {
        return runCatching {
            val hash = sha256Hex(pdfBytes)
            val file = File(File(context.filesDir, "docs_meta"), "$hash.json")
            if (!file.exists()) return null
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val styleName = json.optString("designStyle", DocumentDesignStyle.FORMAL_REPORT.name)
            val designStyle = runCatching { DocumentDesignStyle.valueOf(styleName) }.getOrDefault(DocumentDesignStyle.FORMAL_REPORT)
            val secArr = json.optJSONArray("sections") ?: JSONArray()
            val sections = (0 until secArr.length()).map { i ->
                val obj = secArr.getJSONObject(i)
                val pArr = obj.optJSONArray("paragraphs") ?: JSONArray()
                val bArr = obj.optJSONArray("bullets") ?: JSONArray()
                DocumentSection(
                    heading = obj.optString("heading"),
                    paragraphs = (0 until pArr.length()).map { pArr.getString(it) },
                    bullets = (0 until bArr.length()).map { bArr.getString(it) },
                    isBoxedCard = obj.optBoolean("isBoxedCard", false)
                )
            }
            val hdrArr = json.optJSONArray("tableHeaders") ?: JSONArray()
            val headers = (0 until hdrArr.length()).map { hdrArr.getString(it) }
            val rowsArr = json.optJSONArray("tableRows") ?: JSONArray()
            val rows = (0 until rowsArr.length()).map { r ->
                val rowArr = rowsArr.getJSONArray(r)
                (0 until rowArr.length()).map { rowArr.getString(it) }
            }
            val numCol = if (json.has("numericColumnIndex") && !json.isNull("numericColumnIndex")) {
                json.getInt("numericColumnIndex")
            } else {
                null
            }
            StructuredDocumentData(
                title = json.optString("title", "مستند"),
                subtitle = json.optString("subtitle", ""),
                fileBaseName = json.optString("fileBaseName", "sanad_doc"),
                sections = sections,
                tableHeaders = headers,
                tableRows = rows,
                numericColumnIndex = numCol,
                isQuotedEditedDoc = json.optBoolean("isQuotedEditedDoc", false),
                designStyle = designStyle
            )
        }.getOrNull()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun saveToDeviceDownloads(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String
    ): Uri? {
        if (!sourceFile.exists() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Sanad")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            }
            val done = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            uri
        }.getOrNull()
    }

    private fun writeRtlPdfToStream(data: StructuredDocumentData, outputStream: OutputStream) {
        val pdf = PdfDocument()
        val contentWidth = (PAGE_WIDTH - MARGIN_X * 2).toInt()
        val maxBottomY = PAGE_HEIGHT - MARGIN_BOTTOM

        val style = data.designStyle
        fun parseHexColor(hex: String, defaultColor: Int): Int = runCatching {
            Color.parseColor("#$hex")
        }.getOrDefault(defaultColor)

        val primaryPdfColor = parseHexColor(style.primaryColorHex, Color.rgb(0, 109, 86))
        val accentPdfColor = parseHexColor(style.accentColorHex, Color.rgb(0, 168, 132))
        val headerBgPdfColor = parseHexColor(style.headerBgColorHex, Color.rgb(0, 122, 96))
        val totalBgPdfColor = parseHexColor(style.totalBgColorHex, Color.rgb(209, 250, 229))
        val altRowBgPdfColor = parseHexColor(style.altRowBgColorHex, Color.rgb(241, 245, 249))
        val borderPdfColor = parseHexColor(style.borderHex, Color.rgb(203, 213, 225))

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 240, 253, 250)
            textSize = 10.5f
        }
        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryPdfColor
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 11.5f
        }
        val headerCellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 10.5f
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 9.5f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 0.8f
            color = borderPdfColor
        }

        var pageNumber = 1
        var currentPage = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = currentPage.canvas
        var y = MARGIN_TOP

        fun drawFooter(c: Canvas, pageNum: Int) {
            val footerLayout = buildRtlLayout("سند — وثيقة محلية • صفحة $pageNum", footerPaint, contentWidth)
            c.save()
            c.translate(MARGIN_X, PAGE_HEIGHT - 28f)
            footerLayout.draw(c)
            c.restore()
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > maxBottomY) {
                drawFooter(canvas, pageNumber)
                pdf.finishPage(currentPage)
                pageNumber++
                currentPage = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
                canvas = currentPage.canvas
                y = MARGIN_TOP
            }
        }

        // Draw RTL banner header on Page 1
        val titleLayout = buildRtlLayout(data.title, titlePaint, contentWidth - 28)
        val subLayout = buildRtlLayout(data.subtitle, subtitlePaint, contentWidth - 28)
        val bannerHeight = titleLayout.height + subLayout.height + 28f
        fillPaint.color = headerBgPdfColor
        canvas.drawRoundRect(
            RectF(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + bannerHeight),
            10f,
            10f,
            fillPaint
        )
        canvas.save()
        canvas.translate(MARGIN_X + 14f, y + 12f)
        titleLayout.draw(canvas)
        canvas.translate(0f, titleLayout.height + 6f)
        subLayout.draw(canvas)
        canvas.restore()
        y += bannerHeight + 18f

        // Render Sections (supports framed bordered cards when isBoxedCard == true)
        val boxBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 1.4f
            color = accentPdfColor
        }
        for (section in data.sections) {
            if (section.isBoxedCard) {
                val innerWidth = contentWidth - 28
                val hLayout = if (section.heading.isNotBlank()) {
                    buildRtlLayout(section.heading, headingPaint, innerWidth)
                } else {
                    null
                }
                val bodyLayouts = buildList {
                    for (para in section.paragraphs) {
                        add(buildRtlLayout(para, bodyPaint, innerWidth))
                    }
                    for (bullet in section.bullets) {
                        add(buildRtlLayout("• $bullet", bodyPaint, innerWidth - 6))
                    }
                }
                val headerStripH = if (hLayout != null) hLayout.height + 16f else 0f
                val bodyContentH = bodyLayouts.sumOf { it.height + 8 }.toFloat().coerceAtLeast(22f)
                val totalCardH = headerStripH + bodyContentH + 18f

                if (totalCardH < maxBottomY - MARGIN_TOP) {
                    ensureSpace(totalCardH + 10f)
                } else {
                    ensureSpace(headerStripH + 40f)
                }

                val cardStartY = y
                // Draw whole card background/border when fits on current page
                val fitsWholeCard = y + totalCardH <= maxBottomY
                if (fitsWholeCard) {
                    fillPaint.color = Color.WHITE
                    canvas.drawRoundRect(
                        RectF(MARGIN_X, cardStartY, PAGE_WIDTH - MARGIN_X, cardStartY + totalCardH),
                        8f,
                        8f,
                        fillPaint
                    )
                    if (hLayout != null) {
                        fillPaint.color = totalBgPdfColor
                        canvas.drawRoundRect(
                            RectF(MARGIN_X, cardStartY, PAGE_WIDTH - MARGIN_X, cardStartY + headerStripH),
                            8f,
                            8f,
                            fillPaint
                        )
                        canvas.drawRect(
                            MARGIN_X,
                            cardStartY + headerStripH - 6f,
                            PAGE_WIDTH - MARGIN_X,
                            cardStartY + headerStripH,
                            fillPaint
                        )
                    }
                    canvas.drawRoundRect(
                        RectF(MARGIN_X, cardStartY, PAGE_WIDTH - MARGIN_X, cardStartY + totalCardH),
                        8f,
                        8f,
                        boxBorderPaint
                    )
                    if (hLayout != null) {
                        canvas.save()
                        canvas.translate(MARGIN_X + 14f, cardStartY + 8f)
                        hLayout.draw(canvas)
                        canvas.restore()
                        y += headerStripH + 10f
                    } else {
                        y += 12f
                    }
                    for (layout in bodyLayouts) {
                        canvas.save()
                        canvas.translate(MARGIN_X + 14f, y)
                        layout.draw(canvas)
                        canvas.restore()
                        y += layout.height + 8f
                    }
                    y = cardStartY + totalCardH + 12f
                } else {
                    // Fallback multi-page rendering for oversized boxes
                    if (hLayout != null) {
                        fillPaint.color = totalBgPdfColor
                        canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + headerStripH, fillPaint)
                        canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + headerStripH, boxBorderPaint)
                        canvas.save()
                        canvas.translate(MARGIN_X + 14f, y + 8f)
                        hLayout.draw(canvas)
                        canvas.restore()
                        y += headerStripH + 10f
                    }
                    for (layout in bodyLayouts) {
                        ensureSpace(layout.height + 10f)
                        canvas.save()
                        canvas.translate(MARGIN_X + 14f, y)
                        layout.draw(canvas)
                        canvas.restore()
                        y += layout.height + 8f
                    }
                    y += 10f
                }
            } else {
                val hLayout = buildRtlLayout(section.heading, headingPaint, contentWidth)
                ensureSpace(hLayout.height + 16f)
                canvas.save()
                canvas.translate(MARGIN_X, y)
                hLayout.draw(canvas)
                canvas.restore()
                y += hLayout.height + 4f

                fillPaint.color = accentPdfColor
                canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 1.5f, fillPaint)
                y += 10f

                for (para in section.paragraphs) {
                    val pLayout = buildRtlLayout(para, bodyPaint, contentWidth)
                    ensureSpace(pLayout.height + 8f)
                    canvas.save()
                    canvas.translate(MARGIN_X, y)
                    pLayout.draw(canvas)
                    canvas.restore()
                    y += pLayout.height + 8f
                }

                for (bullet in section.bullets) {
                    val bLayout = buildRtlLayout("• $bullet", bodyPaint, contentWidth - 10)
                    ensureSpace(bLayout.height + 6f)
                    canvas.save()
                    canvas.translate(MARGIN_X, y)
                    bLayout.draw(canvas)
                    canvas.restore()
                    y += bLayout.height + 6f
                }
                y += 8f
            }
        }

        // Render RTL Bordered Table
        if (data.tableHeaders.isNotEmpty() && data.tableRows.isNotEmpty()) {
            val colCount = data.tableHeaders.size
            // Build columns right-to-left visually for Arabic tables
            val colWidths = FloatArray(colCount) { idx ->
                when {
                    colCount == 4 && idx == 0 -> 36f
                    colCount == 4 && idx == 1 -> contentWidth * 0.42f
                    colCount == 4 && idx == 2 -> contentWidth * 0.24f
                    colCount == 4 && idx == 3 -> contentWidth - 36f - contentWidth * 0.66f
                    colCount == 3 && idx == 0 -> 38f
                    colCount == 3 && idx == 1 -> contentWidth * 0.56f
                    colCount == 3 && idx == 2 -> contentWidth - 38f - contentWidth * 0.56f
                    else -> contentWidth.toFloat() / colCount
                }
            }

            fun drawTableRow(cells: List<String>, isHeader: Boolean, isTotal: Boolean = false, rowIdx: Int = 0) {
                val cellLayouts = (0 until colCount).map { cIdx ->
                    val text = cells.getOrElse(cIdx) { "" }
                    val w = (colWidths[cIdx] - 12f).toInt().coerceAtLeast(24)
                    val paint = if (isHeader) headerCellPaint else cellPaint
                    buildRtlLayout(text, paint, w)
                }
                val rowHeight = (cellLayouts.maxOfOrNull { it.height } ?: 16) + 14f
                ensureSpace(rowHeight + 2f)

                // Draw cells RTL: index 0 on the far right with crisp cell borders
                var rightEdge = PAGE_WIDTH - MARGIN_X
                for (cIdx in 0 until colCount) {
                    val w = colWidths[cIdx]
                    val leftEdge = rightEdge - w
                    fillPaint.color = when {
                        isHeader -> headerBgPdfColor
                        isTotal -> totalBgPdfColor
                        rowIdx % 2 == 1 -> altRowBgPdfColor
                        else -> Color.WHITE
                    }
                    canvas.drawRect(leftEdge, y, rightEdge, y + rowHeight, fillPaint)
                    canvas.drawRect(leftEdge, y, rightEdge, y + rowHeight, borderPaint)

                    canvas.save()
                    canvas.translate(leftEdge + 6f, y + 7f)
                    cellLayouts[cIdx].draw(canvas)
                    canvas.restore()

                    rightEdge = leftEdge
                }
                y += rowHeight
            }

            drawTableRow(data.tableHeaders, isHeader = true)
            data.tableRows.forEachIndexed { idx, row ->
                drawTableRow(row, isHeader = false, rowIdx = idx)
            }
            val numCol = data.numericColumnIndex
            if (numCol != null && numCol in data.tableHeaders.indices) {
                val sum = data.tableRows.sumOf {
                    it.getOrNull(numCol)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
                }
                val totalCells = data.tableHeaders.indices.map { c ->
                    when (c) {
                        0 -> "الإجمالي"
                        numCol -> DocumentPlanBuilder.formatNumberClean(sum)
                        else -> "—"
                    }
                }
                drawTableRow(totalCells, isHeader = false, isTotal = true)
            }
        }

        drawFooter(canvas, pageNumber)
        pdf.finishPage(currentPage)
        pdf.writeTo(outputStream)
        pdf.close()
    }

    private fun buildRtlLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
        val safeWidth = width.coerceAtLeast(24)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            StaticLayout.Builder.obtain(text, 0, text.length, paint, safeWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setLineSpacing(2f, 1.1f)
                .setIncludePad(false)
                .build()
        } else {
            @Suppress("DEPRECATION")
            StaticLayout(text, paint, safeWidth, Layout.Alignment.ALIGN_NORMAL, 1.1f, 2f, false)
        }
    }
}

private fun writeZipEntry(zip: ZipOutputStream, entryName: String, content: String) {
    val entry = ZipEntry(entryName)
    zip.putNextEntry(entry)
    zip.write(content.toByteArray(Charsets.UTF_8))
    zip.closeEntry()
}

private fun xmlEscape(text: String): String {
    val sb = StringBuilder(text.length + 16)
    for (ch in text) {
        when (ch) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            '"' -> sb.append("&quot;")
            '\'' -> sb.append("&apos;")
            else -> {
                val code = ch.code
                if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                    sb.append(ch)
                }
            }
        }
    }
    return sb.toString()
}
