package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.io.StringWriter
import java.util.Locale
import java.util.zip.InflaterInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

data class AttachedDocumentSummary(
    val displayName: String,
    val detectedFormat: DocumentExportFormat?,
    val formatLabel: String,
    val previewText: String,
    val itemCount: Int,
    val isSanadQuoted: Boolean = false
)

internal data class TextReplacementRule(
    val findText: String,
    val replaceText: String
)

internal data class CellEditRule(
    val cellRef: String,
    val newValue: String
)

internal data class BoxEditRule(
    val boxIndexZeroBased: Int?, // null => title or general
    val targetTitle: Boolean,
    val newHeading: String?,
    val newContent: String
)

internal data class ParsedEditPlan(
    val replacements: List<TextReplacementRule>,
    val cellEdits: List<CellEditRule>,
    val boxEdits: List<BoxEditRule>,
    val addedRows: List<List<String>>,
    val addedParagraphs: List<String>,
    val rawInstructions: String
)

object AttachedDocumentEditor {

    private const val MAX_PREVIEW_LINES = 6

    fun inspectDocument(
        context: Context,
        uri: Uri,
        displayName: String
    ): AttachedDocumentSummary {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return AttachedDocumentSummary(
            displayName = displayName,
            detectedFormat = inferFormatFromName(displayName),
            formatLabel = "ملف مرفق",
            previewText = "تعذر قراءة محتوى الملف — تأكد من صلاحية الوصول للملف.",
            itemCount = 0
        )

        return inspectBytes(context = context, bytes = bytes, displayName = displayName)
    }

    internal fun inspectBytes(
        context: Context?,
        bytes: ByteArray,
        displayName: String
    ): AttachedDocumentSummary {
        val detected = detectBytesFormat(bytes, displayName)
        return when (detected) {
            DocumentExportFormat.DOCX -> {
                val plan = runCatching { extractPlanFromDocxBytes(bytes, displayName) }.getOrNull()
                val preview = buildPreviewFromPlan(plan, fallback = "مستند Word منسّق جاهز للتعديل مع الحفاظ على التنسيق.")
                val count = (plan?.sections?.size ?: 0) + (plan?.tableRows?.size ?: 0)
                AttachedDocumentSummary(
                    displayName = displayName,
                    detectedFormat = DocumentExportFormat.DOCX,
                    formatLabel = "Word (DOCX)",
                    previewText = preview,
                    itemCount = count
                )
            }
            DocumentExportFormat.XLSX -> {
                val plan = runCatching { extractPlanFromXlsxBytes(bytes, displayName) }.getOrNull()
                val cols = plan?.tableHeaders?.takeIf { it.isNotEmpty() }?.joinToString(" | ").orEmpty()
                val rows = plan?.tableRows?.size ?: 0
                val preview = buildString {
                    append("جدول Excel ($rows صف)")
                    if (cols.isNotBlank()) append(" • الأعمدة: $cols")
                }
                AttachedDocumentSummary(
                    displayName = displayName,
                    detectedFormat = DocumentExportFormat.XLSX,
                    formatLabel = "Excel (XLSX)",
                    previewText = preview,
                    itemCount = rows
                )
            }
            DocumentExportFormat.PDF -> {
                val sidecar = if (context != null) OfflineDocumentGenerator.loadPdfSidecarPlan(context, bytes) else null
                if (sidecar != null) {
                    val preview = buildPreviewFromPlan(sidecar, fallback = "مستند PDF جاهز للاقتباس والتعديل.")
                    AttachedDocumentSummary(
                        displayName = displayName,
                        detectedFormat = DocumentExportFormat.PDF,
                        formatLabel = "PDF",
                        previewText = preview,
                        itemCount = sidecar.sections.size + sidecar.tableRows.size,
                        isSanadQuoted = true
                    )
                } else {
                    val lines = extractTextLinesFromPdfBytes(bytes)
                    val pages = countPdfPagesHeuristic(bytes)
                    val preview = if (lines.isNotEmpty()) {
                        lines.take(MAX_PREVIEW_LINES).joinToString(" • ").take(220)
                    } else {
                        "ملف PDF ($pages صفحة) — سيتم اقتباس صفحاته وتنسيقه مع تطبيق تعديلاتك."
                    }
                    AttachedDocumentSummary(
                        displayName = displayName,
                        detectedFormat = DocumentExportFormat.PDF,
                        formatLabel = "PDF",
                        previewText = preview,
                        itemCount = lines.size.coerceAtLeast(pages)
                    )
                }
            }
            null -> {
                val text = decodeUtf8Safely(bytes)
                val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                AttachedDocumentSummary(
                    displayName = displayName,
                    detectedFormat = null,
                    formatLabel = "ملف نصي",
                    previewText = lines.take(4).joinToString(" • ").ifBlank { "ملف نصي جاهز للتعديل والتحويل." },
                    itemCount = lines.size
                )
            }
        }
    }

    fun editAttachedDocument(
        context: Context,
        uri: Uri,
        displayName: String,
        instructions: String,
        targetFormatOverride: DocumentExportFormat? = null
    ): GeneratedDocumentResult? {
        val origBytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return null

        return editAttachedDocumentBytes(
            context = context,
            origBytes = origBytes,
            displayName = displayName,
            instructions = instructions,
            targetFormatOverride = targetFormatOverride
        )
    }

    internal fun editAttachedDocumentBytes(
        context: Context,
        origBytes: ByteArray,
        displayName: String,
        instructions: String,
        targetFormatOverride: DocumentExportFormat? = null
    ): GeneratedDocumentResult? {
        val sourceFormat = detectBytesFormat(origBytes, displayName)
        val outputFormat = targetFormatOverride ?: sourceFormat ?: DocumentExportFormat.PDF
        val baseName = buildEditedFileBaseName(displayName)
        val editPlan = parseEditInstructions(instructions)

        return when (sourceFormat) {
            DocumentExportFormat.DOCX -> {
                if (outputFormat == DocumentExportFormat.DOCX) {
                    val patchedBytes = editDocxBytes(origBytes, editPlan)
                    if (patchedBytes != null) {
                        writeRawDocumentFile(
                            context = context,
                            bytes = patchedBytes,
                            fileBaseName = baseName,
                            format = DocumentExportFormat.DOCX,
                            summaryText = "تم اقتباس تنسيق Word الأصلي ($displayName) وتطبيق تعديلاتك بدقة مع الحفاظ الكامل على الأنماط والجداول."
                        )
                    } else {
                        val extracted = extractPlanFromDocxBytes(origBytes, displayName)
                        val updated = applyEditsToStructuredPlan(extracted, editPlan, baseName)
                        OfflineDocumentGenerator.writeStructuredDocument(
                            context = context,
                            data = updated,
                            format = DocumentExportFormat.DOCX,
                            summaryOverride = "تم اقتباس محتوى ($displayName) وتطبيق تعديلاتك في ملف Word جديد."
                        )
                    }
                } else {
                    val extracted = extractPlanFromDocxBytes(origBytes, displayName)
                    val updated = applyEditsToStructuredPlan(extracted, editPlan, baseName)
                    OfflineDocumentGenerator.writeStructuredDocument(
                        context = context,
                        data = updated,
                        format = outputFormat,
                        summaryOverride = "تم اقتباس محتوى ($displayName) وتحويله مع تعديلاتك إلى ${outputFormat.displayAr}."
                    )
                }
            }

            DocumentExportFormat.XLSX -> {
                if (outputFormat == DocumentExportFormat.XLSX) {
                    val patchedBytes = editXlsxBytes(origBytes, editPlan)
                    if (patchedBytes != null) {
                        writeRawDocumentFile(
                            context = context,
                            bytes = patchedBytes,
                            fileBaseName = baseName,
                            format = DocumentExportFormat.XLSX,
                            summaryText = "تم اقتباس جدول Excel الأصلي ($displayName) وتعديل الخلايا والبيانات المطلوبة مع الحفاظ على التنسيق والأعمدة."
                        )
                    } else {
                        val extracted = extractPlanFromXlsxBytes(origBytes, displayName)
                        val updated = applyEditsToStructuredPlan(extracted, editPlan, baseName)
                        OfflineDocumentGenerator.writeStructuredDocument(
                            context = context,
                            data = updated,
                            format = DocumentExportFormat.XLSX
                        )
                    }
                } else {
                    val extracted = extractPlanFromXlsxBytes(origBytes, displayName)
                    val updated = applyEditsToStructuredPlan(extracted, editPlan, baseName)
                    OfflineDocumentGenerator.writeStructuredDocument(
                        context = context,
                        data = updated,
                        format = outputFormat,
                        summaryOverride = "تم اقتباس بيانات ($displayName) وتحويلها مع تعديلاتك إلى ${outputFormat.displayAr}."
                    )
                }
            }

            DocumentExportFormat.PDF -> {
                editPdfDocumentBytes(
                    context = context,
                    origBytes = origBytes,
                    displayName = displayName,
                    baseName = baseName,
                    editPlan = editPlan,
                    outputFormat = outputFormat
                )
            }

            null -> {
                val rawText = decodeUtf8Safely(origBytes)
                val basePlan = buildPlanFromPlainText(rawText, displayName, outputFormat)
                val updated = applyEditsToStructuredPlan(basePlan, editPlan, baseName)
                OfflineDocumentGenerator.writeStructuredDocument(
                    context = context,
                    data = updated,
                    format = outputFormat,
                    summaryOverride = "تم اقتباس محتوى ($displayName) وتطبيق تعديلاتك إلى ${outputFormat.displayAr}."
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // DOCX In-Place Archive Patching + Structural Extraction
    // -------------------------------------------------------------------------

    internal fun editDocxBytes(origBytes: ByteArray, editPlan: ParsedEditPlan): ByteArray? {
        return runCatching {
            val entries = readZipEntries(origBytes)
            val docBytes = entries["word/document.xml"] ?: return null
            val xmlDoc = parseXmlDocument(docBytes) ?: return null

            var modifiedAny = false
            val bodyNode = xmlDoc.getElementsByTagNameNS("*", "body").item(0)
                ?: xmlDoc.getElementsByTagName("w:body").item(0)
                ?: return null

            // Apply paragraph-level replacements and box edits across the document
            val allParagraphs = getElementsByLocalName(xmlDoc.documentElement, "p")
            val topLevelTables = getDirectChildElementsByLocalName(bodyNode, "tbl")

            // 1. Box edits (boxed sections inside word/document.xml)
            if (editPlan.boxEdits.isNotEmpty()) {
                for (boxEdit in editPlan.boxEdits) {
                    if (boxEdit.targetTitle) {
                        val firstPara = allParagraphs.firstOrNull { readParagraphText(it).isNotBlank() }
                        if (firstPara != null) {
                            replaceParagraphTextPreservingFormat(firstPara, boxEdit.newContent)
                            modifiedAny = true
                        }
                    } else if (boxEdit.boxIndexZeroBased != null) {
                        val targetBoxIdx = boxEdit.boxIndexZeroBased
                        if (targetBoxIdx in topLevelTables.indices) {
                            val tbl = topLevelTables[targetBoxIdx]
                            val rows = getDirectChildElementsByLocalName(tbl, "tr")
                            // Usually row 0 = header (optional), row 1 = body; if single row, row 0 = body
                            val bodyRow = rows.lastOrNull()
                            val firstCell = bodyRow?.let { getDirectChildElementsByLocalName(it, "tc").firstOrNull() }
                            val cellPara = firstCell?.let { getDirectChildElementsByLocalName(it, "p").firstOrNull() }
                            if (cellPara != null) {
                                replaceParagraphTextPreservingFormat(cellPara, boxEdit.newContent)
                                modifiedAny = true
                            }
                            if (!boxEdit.newHeading.isNullOrBlank() && rows.size >= 2) {
                                val headerCell = getDirectChildElementsByLocalName(rows.first(), "tc").firstOrNull()
                                val headerPara = headerCell?.let { getDirectChildElementsByLocalName(it, "p").firstOrNull() }
                                if (headerPara != null) {
                                    replaceParagraphTextPreservingFormat(headerPara, boxEdit.newHeading)
                                }
                            }
                        } else {
                            // Fallback: count non-empty section paragraphs after banner/title
                            val nonEmptyParas = allParagraphs.filter { readParagraphText(it).isNotBlank() }
                            val targetPara = nonEmptyParas.getOrNull(targetBoxIdx + 2) ?: nonEmptyParas.getOrNull(targetBoxIdx)
                            if (targetPara != null) {
                                replaceParagraphTextPreservingFormat(targetPara, boxEdit.newContent)
                                modifiedAny = true
                            }
                        }
                    }
                }
            }

            // 2. Substring replacements across every <w:p> (handles split <w:r><w:t> runs cleanly)
            if (editPlan.replacements.isNotEmpty()) {
                for (p in allParagraphs) {
                    val originalText = readParagraphText(p)
                    if (originalText.isEmpty()) continue
                    var updatedText = originalText
                    for (rep in editPlan.replacements) {
                        if (rep.findText.isNotEmpty() && updatedText.contains(rep.findText)) {
                            updatedText = updatedText.replace(rep.findText, rep.replaceText)
                        }
                    }
                    if (updatedText != originalText) {
                        replaceParagraphTextPreservingFormat(p, updatedText)
                        modifiedAny = true
                    }
                }
            }

            // 3. Added table rows (if table exists in DOCX)
            if (editPlan.addedRows.isNotEmpty()) {
                val dataTable = topLevelTables.lastOrNull()
                if (dataTable != null) {
                    val rows = getDirectChildElementsByLocalName(dataTable, "tr")
                    val templateRow = rows.lastOrNull()
                    if (templateRow != null) {
                        for (newRowCells in editPlan.addedRows) {
                            val clonedRow = templateRow.cloneNode(true) as Element
                            val cellNodes = getDirectChildElementsByLocalName(clonedRow, "tc")
                            for (cIdx in cellNodes.indices) {
                                val valText = newRowCells.getOrElse(cIdx) { "" }
                                val cellParas = getDirectChildElementsByLocalName(cellNodes[cIdx], "p")
                                val p = cellParas.firstOrNull()
                                if (p != null) {
                                    replaceParagraphTextPreservingFormat(p, valText)
                                }
                            }
                            dataTable.appendChild(clonedRow)
                            modifiedAny = true
                        }
                    }
                }
            }

            // 4. Added paragraphs (or fallback instruction note if no rule matched directly)
            val paragraphsToAppend = if (editPlan.addedParagraphs.isNotEmpty()) {
                editPlan.addedParagraphs
            } else if (!modifiedAny && editPlan.rawInstructions.isNotBlank()) {
                listOf(editPlan.rawInstructions.trim())
            } else {
                emptyList()
            }

            if (paragraphsToAppend.isNotEmpty()) {
                val sectPr = getDirectChildElementsByLocalName(bodyNode, "sectPr").firstOrNull()
                val templateP = allParagraphs.lastOrNull { readParagraphText(it).isNotBlank() }
                for (textLine in paragraphsToAppend) {
                    val newP = if (templateP != null) {
                        val clone = templateP.cloneNode(true) as Element
                        replaceParagraphTextPreservingFormat(clone, textLine)
                        clone
                    } else {
                        createBasicWordParagraph(xmlDoc, textLine)
                    }
                    if (sectPr != null) {
                        bodyNode.insertBefore(newP, sectPr)
                    } else {
                        bodyNode.appendChild(newP)
                    }
                    modifiedAny = true
                }
            }

            // Also patch headers/footers if any text replacement matches them
            val patchedEntries = LinkedHashMap<String, ByteArray>(entries.size)
            for ((name, data) in entries) {
                if (name == "word/document.xml") {
                    patchedEntries[name] = serializeXmlDocument(xmlDoc)
                } else if (editPlan.replacements.isNotEmpty() &&
                    (name.startsWith("word/header") || name.startsWith("word/footer")) &&
                    name.endsWith(".xml")
                ) {
                    val hfDoc = parseXmlDocument(data)
                    if (hfDoc != null) {
                        var hfChanged = false
                        for (p in getElementsByLocalName(hfDoc.documentElement, "p")) {
                            val orig = readParagraphText(p)
                            var upd = orig
                            for (rep in editPlan.replacements) {
                                if (rep.findText.isNotEmpty() && upd.contains(rep.findText)) {
                                    upd = upd.replace(rep.findText, rep.replaceText)
                                }
                            }
                            if (upd != orig) {
                                replaceParagraphTextPreservingFormat(p, upd)
                                hfChanged = true
                            }
                        }
                        patchedEntries[name] = if (hfChanged) serializeXmlDocument(hfDoc) else data
                    } else {
                        patchedEntries[name] = data
                    }
                } else {
                    patchedEntries[name] = data
                }
            }

            writeZipEntries(patchedEntries)
        }.getOrNull()
    }

    internal fun extractPlanFromDocxBytes(bytes: ByteArray, displayName: String): StructuredDocumentData {
        val entries = readZipEntries(bytes)
        val docBytes = entries["word/document.xml"]
        val baseName = buildEditedFileBaseName(displayName)
        if (docBytes == null) {
            return StructuredDocumentData(
                title = displayName.substringBeforeLast('.'),
                subtitle = "مستند مقتبس من Word",
                fileBaseName = baseName,
                sections = emptyList(),
                isQuotedEditedDoc = true
            )
        }
        val xmlDoc = parseXmlDocument(docBytes)
            ?: return StructuredDocumentData(
                title = displayName.substringBeforeLast('.'),
                subtitle = "مستند مقتبس من Word",
                fileBaseName = baseName,
                sections = emptyList(),
                isQuotedEditedDoc = true
            )

        val bodyNode = getElementsByLocalName(xmlDoc.documentElement, "body").firstOrNull()
            ?: xmlDoc.documentElement

        var title = displayName.substringBeforeLast('.')
        var subtitle = "مستند مقتبس ومحدّث"
        var capturedTitle = false
        var capturedSubtitle = false
        val sections = mutableListOf<DocumentSection>()
        val looseParas = mutableListOf<String>()
        var tableHeaders: List<String> = emptyList()
        val tableRows = mutableListOf<List<String>>()

        val childNodes = bodyNode.childNodes
        for (i in 0 until childNodes.length) {
            val node = childNodes.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            val local = el.localName ?: el.tagName.substringAfter(':')
            when (local) {
                "p" -> {
                    val txt = readParagraphText(el).trim()
                    if (txt.isBlank() || txt == "الجدول المنظم") continue
                    if (!capturedTitle) {
                        title = txt
                        capturedTitle = true
                    } else if (!capturedSubtitle && txt.length <= 90 && sections.isEmpty()) {
                        subtitle = txt
                        capturedSubtitle = true
                    } else {
                        looseParas.add(txt)
                    }
                }
                "tbl" -> {
                    val trList = getDirectChildElementsByLocalName(el, "tr")
                    val matrix = trList.map { tr ->
                        getDirectChildElementsByLocalName(tr, "tc").map { tc ->
                            getDirectChildElementsByLocalName(tc, "p")
                                .joinToString("\n") { readParagraphText(it).trim() }
                                .trim()
                        }
                    }.filter { row -> row.any { it.isNotBlank() } }

                    if (matrix.isEmpty()) continue
                    val isSingleColBox = matrix.all { it.size == 1 }
                    if (isSingleColBox && matrix.size <= 3) {
                        val heading = if (matrix.size >= 2) matrix.first().first() else "صندوق نصي ${sections.size + 1}"
                        val bodyLines = matrix.drop(if (matrix.size >= 2) 1 else 0)
                            .flatMap { it.first().lines() }
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                        sections.add(
                            DocumentSection(
                                heading = heading,
                                paragraphs = bodyLines,
                                isBoxedCard = true
                            )
                        )
                    } else {
                        tableHeaders = matrix.first()
                        if (matrix.size > 1) {
                            tableRows.addAll(matrix.drop(1))
                        }
                    }
                }
            }
        }

        if (looseParas.isNotEmpty()) {
            sections.add(
                DocumentSection(
                    heading = if (sections.isEmpty()) "المحتوى" else "تفاصيل إضافية",
                    paragraphs = looseParas,
                    isBoxedCard = false
                )
            )
        }

        val numCol = inferNumericCol(tableHeaders, tableRows)
        return StructuredDocumentData(
            title = title,
            subtitle = subtitle,
            fileBaseName = baseName,
            sections = sections,
            tableHeaders = tableHeaders,
            tableRows = tableRows,
            numericColumnIndex = numCol,
            isQuotedEditedDoc = true
        )
    }

    private fun readParagraphText(paragraph: Element): String {
        val tNodes = getElementsByLocalName(paragraph, "t")
        if (tNodes.isEmpty()) return ""
        return buildString {
            for (t in tNodes) {
                append(t.textContent ?: "")
            }
        }
    }

    private fun replaceParagraphTextPreservingFormat(paragraph: Element, newText: String) {
        val tNodes = getElementsByLocalName(paragraph, "t")
        if (tNodes.isNotEmpty()) {
            val firstT = tNodes.first()
            firstT.setAttribute("xml:space", "preserve")
            firstT.textContent = newText
            for (i in 1 until tNodes.size) {
                tNodes[i].textContent = ""
            }
        } else {
            val doc = paragraph.ownerDocument ?: return
            val ns = paragraph.namespaceURI ?: "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
            val rEl = doc.createElementNS(ns, "w:r")
            val tEl = doc.createElementNS(ns, "w:t")
            tEl.setAttribute("xml:space", "preserve")
            tEl.textContent = newText
            rEl.appendChild(tEl)
            paragraph.appendChild(rEl)
        }
    }

    private fun createBasicWordParagraph(doc: Document, text: String): Element {
        val ns = doc.documentElement.namespaceURI ?: "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        val p = doc.createElementNS(ns, "w:p")
        val pPr = doc.createElementNS(ns, "w:pPr")
        pPr.appendChild(doc.createElementNS(ns, "w:bidi"))
        val jc = doc.createElementNS(ns, "w:jc")
        jc.setAttribute("w:val", "right")
        pPr.appendChild(jc)
        p.appendChild(pPr)

        val r = doc.createElementNS(ns, "w:r")
        val rPr = doc.createElementNS(ns, "w:rPr")
        rPr.appendChild(doc.createElementNS(ns, "w:rtl"))
        r.appendChild(rPr)
        val t = doc.createElementNS(ns, "w:t")
        t.setAttribute("xml:space", "preserve")
        t.textContent = text
        r.appendChild(t)
        p.appendChild(r)
        return p
    }

    // -------------------------------------------------------------------------
    // XLSX In-Place Archive Patching + Structural Extraction
    // -------------------------------------------------------------------------

    internal fun editXlsxBytes(origBytes: ByteArray, editPlan: ParsedEditPlan): ByteArray? {
        return runCatching {
            val entries = readZipEntries(origBytes)
            val sheetPath = resolveFirstWorksheetPath(entries) ?: return null
            val sheetBytes = entries[sheetPath] ?: return null
            val sheetDoc = parseXmlDocument(sheetBytes) ?: return null

            val sharedStrings = readSharedStrings(entries["xl/sharedStrings.xml"]).toMutableList()
            val sheetData = getElementsByLocalName(sheetDoc.documentElement, "sheetData").firstOrNull()
                ?: return null
            val ns = sheetDoc.documentElement.namespaceURI ?: "http://schemas.openxmlformats.org/spreadsheetml/2006/main"

            var changed = false

            // 1. Direct cell coordinate updates (e.g. "B3" -> "5000")
            for (cellEdit in editPlan.cellEdits) {
                setWorksheetCellValue(
                    sheetDoc = sheetDoc,
                    sheetData = sheetData,
                    ns = ns,
                    cellRef = cellEdit.cellRef.uppercase(Locale.US),
                    newValue = cellEdit.newValue,
                    sharedStrings = sharedStrings
                )
                changed = true
            }

            // 2. Text replacements & contextual row edits across cells
            if (editPlan.replacements.isNotEmpty()) {
                val rows = getDirectChildElementsByLocalName(sheetData, "row")
                for (row in rows) {
                    val cells = getDirectChildElementsByLocalName(row, "c")
                    for (c in cells) {
                        val currentVal = readCellDisplayValue(c, sharedStrings)
                        if (currentVal.isEmpty()) continue
                        var updatedVal = currentVal
                        for (rep in editPlan.replacements) {
                            if (rep.findText.isNotEmpty() && updatedVal.contains(rep.findText)) {
                                updatedVal = updatedVal.replace(rep.findText, rep.replaceText)
                            }
                        }
                        if (updatedVal != currentVal) {
                            writeCellValue(sheetDoc, c, ns, updatedVal, sharedStrings)
                            changed = true
                        }
                    }
                }
            }

            // 3. Add new rows at the bottom of sheetData preserving template row cell styles
            if (editPlan.addedRows.isNotEmpty()) {
                val rows = getDirectChildElementsByLocalName(sheetData, "row")
                val lastRowEl = rows.lastOrNull()
                var nextRowNum = rows.maxOfOrNull { it.getAttribute("r").toIntOrNull() ?: 0 }?.plus(1) ?: 1
                val templateCells = lastRowEl?.let { getDirectChildElementsByLocalName(it, "c") }.orEmpty()

                for (newRowVals in editPlan.addedRows) {
                    val newRowEl = sheetDoc.createElementNS(ns, "row")
                    newRowEl.setAttribute("r", nextRowNum.toString())
                    val colCount = maxOf(newRowVals.size, templateCells.size)
                    for (cIdx in 0 until colCount) {
                        val colLetter = templateCells.getOrNull(cIdx)?.getAttribute("r")
                            ?.takeWhile { it.isLetter() }
                            ?.ifBlank { indexToExcelCol(cIdx) }
                            ?: indexToExcelCol(cIdx)
                        val cEl = sheetDoc.createElementNS(ns, "c")
                        cEl.setAttribute("r", "$colLetter$nextRowNum")
                        templateCells.getOrNull(cIdx)?.getAttribute("s")?.takeIf { it.isNotBlank() }?.let { styleIdx ->
                            cEl.setAttribute("s", styleIdx)
                        }
                        val valueText = newRowVals.getOrElse(cIdx) { "" }
                        writeCellValue(sheetDoc, cEl, ns, valueText, sharedStrings)
                        newRowEl.appendChild(cEl)
                    }
                    sheetData.appendChild(newRowEl)
                    nextRowNum++
                    changed = true
                }
            }

            // Fallback: if user provided freeform instructions not matched above, add a note row
            if (!changed && editPlan.rawInstructions.isNotBlank()) {
                val rows = getDirectChildElementsByLocalName(sheetData, "row")
                val nextRowNum = rows.maxOfOrNull { it.getAttribute("r").toIntOrNull() ?: 0 }?.plus(1) ?: 1
                val newRowEl = sheetDoc.createElementNS(ns, "row")
                newRowEl.setAttribute("r", nextRowNum.toString())
                val cEl = sheetDoc.createElementNS(ns, "c")
                cEl.setAttribute("r", "A$nextRowNum")
                writeCellValue(sheetDoc, cEl, ns, editPlan.rawInstructions.trim(), sharedStrings)
                newRowEl.appendChild(cEl)
                sheetData.appendChild(newRowEl)
            }

            val updatedSheetBytes = serializeXmlDocument(sheetDoc)
            val updatedSharedStringsBytes = buildSharedStringsXml(sharedStrings).toByteArray(Charsets.UTF_8)

            val patchedEntries = LinkedHashMap<String, ByteArray>(entries.size + 1)
            var wroteSharedStrings = false
            for ((name, data) in entries) {
                when (name) {
                    sheetPath -> patchedEntries[name] = updatedSheetBytes
                    "xl/sharedStrings.xml" -> {
                        patchedEntries[name] = updatedSharedStringsBytes
                        wroteSharedStrings = true
                    }
                    else -> patchedEntries[name] = data
                }
            }
            if (!wroteSharedStrings && sharedStrings.isNotEmpty()) {
                patchedEntries["xl/sharedStrings.xml"] = updatedSharedStringsBytes
            }
            writeZipEntries(patchedEntries)
        }.getOrNull()
    }

    internal fun extractPlanFromXlsxBytes(bytes: ByteArray, displayName: String): StructuredDocumentData {
        val entries = readZipEntries(bytes)
        val baseName = buildEditedFileBaseName(displayName)
        val sheetPath = resolveFirstWorksheetPath(entries)
        val sheetBytes = sheetPath?.let { entries[it] }
            ?: return StructuredDocumentData(
                title = displayName.substringBeforeLast('.'),
                subtitle = "جدول مقتبس من Excel",
                fileBaseName = baseName,
                sections = emptyList(),
                isQuotedEditedDoc = true
            )
        val sheetDoc = parseXmlDocument(sheetBytes)
            ?: return StructuredDocumentData(
                title = displayName.substringBeforeLast('.'),
                subtitle = "جدول مقتبس من Excel",
                fileBaseName = baseName,
                sections = emptyList(),
                isQuotedEditedDoc = true
            )

        val sharedStrings = readSharedStrings(entries["xl/sharedStrings.xml"])
        val rowsEls = getElementsByLocalName(sheetDoc.documentElement, "row")
        val rowGrid = mutableListOf<List<String>>()
        var maxCols = 0

        for (rEl in rowsEls) {
            val cellMap = LinkedHashMap<Int, String>()
            for (cEl in getDirectChildElementsByLocalName(rEl, "c")) {
                val ref = cEl.getAttribute("r")
                val colIdx = excelColToIndex(ref.takeWhile { it.isLetter() })
                val valStr = readCellDisplayValue(cEl, sharedStrings)
                cellMap[colIdx] = valStr
                if (colIdx + 1 > maxCols) maxCols = colIdx + 1
            }
            val rowList = (0 until maxCols).map { cellMap[it].orEmpty() }
            if (rowList.any { it.isNotBlank() }) {
                rowGrid.add(rowList)
            }
        }

        if (rowGrid.isEmpty()) {
            return StructuredDocumentData(
                title = displayName.substringBeforeLast('.'),
                subtitle = "جدول مقتبس من Excel",
                fileBaseName = baseName,
                sections = emptyList(),
                isQuotedEditedDoc = true
            )
        }

        // Detect the main multi-column table header row (prefer consecutive multi-cell rows)
        val firstMultiIdx = (0 until rowGrid.size).firstOrNull { idx ->
            val currCount = rowGrid[idx].count { it.isNotBlank() }
            val nextCount = rowGrid.getOrNull(idx + 1)?.count { it.isNotBlank() } ?: 0
            currCount >= 2 && (nextCount >= 2 || rowGrid.size - idx <= 2)
        } ?: rowGrid.indexOfFirst { r -> r.count { it.isNotBlank() } >= 2 }
        val titleRow = if (firstMultiIdx > 0) rowGrid.first().firstOrNull { it.isNotBlank() } else null
        val tableRowsAll = if (firstMultiIdx > 0) rowGrid.drop(firstMultiIdx) else rowGrid
        val headers = tableRowsAll.firstOrNull().orEmpty()
        val dataRows = tableRowsAll.drop(1).filter { r ->
            val firstCell = r.firstOrNull()?.trim().orEmpty()
            firstCell != "الإجمالي" && r.any { it.isNotBlank() }
        }
        val numCol = inferNumericCol(headers, dataRows)
        return StructuredDocumentData(
            title = titleRow ?: displayName.substringBeforeLast('.'),
            subtitle = "بيانات مقتبسة من ${displayName}",
            fileBaseName = baseName,
            sections = emptyList(),
            tableHeaders = headers,
            tableRows = dataRows,
            numericColumnIndex = numCol,
            isQuotedEditedDoc = true
        )
    }

    private fun resolveFirstWorksheetPath(entries: Map<String, ByteArray>): String? {
        if (entries.containsKey("xl/worksheets/sheet1.xml")) return "xl/worksheets/sheet1.xml"
        val wbBytes = entries["xl/workbook.xml"]
        val relsBytes = entries["xl/_rels/workbook.xml.rels"]
        if (wbBytes != null && relsBytes != null) {
            val wbDoc = parseXmlDocument(wbBytes)
            val relsDoc = parseXmlDocument(relsBytes)
            val firstSheetRid = wbDoc?.let { getElementsByLocalName(it.documentElement, "sheet").firstOrNull() }
                ?.getAttribute("r:id")
            if (!firstSheetRid.isNullOrBlank() && relsDoc != null) {
                val target = getElementsByLocalName(relsDoc.documentElement, "Relationship")
                    .firstOrNull { it.getAttribute("Id") == firstSheetRid }
                    ?.getAttribute("Target")
                if (!target.isNullOrBlank()) {
                    val normalized = if (target.startsWith("/")) target.drop(1) else "xl/$target"
                    if (entries.containsKey(normalized)) return normalized
                }
            }
        }
        return entries.keys.firstOrNull { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
    }

    private fun readSharedStrings(bytes: ByteArray?): List<String> {
        if (bytes == null) return emptyList()
        val doc = parseXmlDocument(bytes) ?: return emptyList()
        return getElementsByLocalName(doc.documentElement, "si").map { si ->
            getElementsByLocalName(si, "t").joinToString("") { it.textContent ?: "" }
        }
    }

    private fun buildSharedStringsXml(strings: List<String>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${strings.size}" uniqueCount="${strings.size}">""")
        for (s in strings) {
            append("""<si><t xml:space="preserve">${xmlEscapeLocal(s)}</t></si>""")
        }
        append("</sst>")
    }

    private fun readCellDisplayValue(cell: Element, sharedStrings: List<String>): String {
        val t = cell.getAttribute("t")
        val vEl = getDirectChildElementsByLocalName(cell, "v").firstOrNull()
        val isEl = getDirectChildElementsByLocalName(cell, "is").firstOrNull()
        return when (t) {
            "s" -> {
                val idx = vEl?.textContent?.trim()?.toIntOrNull()
                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
            }
            "inlineStr" -> {
                isEl?.let { getElementsByLocalName(it, "t").joinToString("") { n -> n.textContent ?: "" } }.orEmpty()
            }
            "str" -> vEl?.textContent ?: ""
            "b" -> if (vEl?.textContent?.trim() == "1") "نعم" else "لا"
            else -> vEl?.textContent ?: ""
        }
    }

    private fun writeCellValue(
        sheetDoc: Document,
        cell: Element,
        ns: String,
        newValue: String,
        sharedStrings: MutableList<String>
    ) {
        // Clear old <v>, <is>, <f> value nodes (keep style `s` attribute intact)
        val children = mutableListOf<Node>()
        for (i in 0 until cell.childNodes.length) {
            children.add(cell.childNodes.item(i))
        }
        for (ch in children) {
            if (ch is Element && (ch.localName == "v" || ch.localName == "is" || ch.tagName == "v" || ch.tagName == "is")) {
                cell.removeChild(ch)
            }
        }
        val numClean = newValue.trim().replace("٫", ".").replace(",", "")
        val asNumber = numClean.toDoubleOrNull()
        val isLeadingZeroDecimal = numClean == "0" || numClean.startsWith("0.") || numClean.startsWith("-0.")
        if (asNumber != null && numClean.isNotEmpty() && (!numClean.startsWith("0") || isLeadingZeroDecimal)) {
            cell.setAttribute("t", "n")
            val vEl = sheetDoc.createElementNS(ns, "v")
            vEl.textContent = numClean
            cell.appendChild(vEl)
        } else {
            val existingIdx = sharedStrings.indexOf(newValue)
            val ssIdx = if (existingIdx >= 0) existingIdx else {
                sharedStrings.add(newValue)
                sharedStrings.lastIndex
            }
            cell.setAttribute("t", "s")
            val vEl = sheetDoc.createElementNS(ns, "v")
            vEl.textContent = ssIdx.toString()
            cell.appendChild(vEl)
        }
    }

    private fun setWorksheetCellValue(
        sheetDoc: Document,
        sheetData: Element,
        ns: String,
        cellRef: String,
        newValue: String,
        sharedStrings: MutableList<String>
    ) {
        val colPart = cellRef.takeWhile { it.isLetter() }.uppercase(Locale.US)
        val rowNum = cellRef.dropWhile { it.isLetter() }.toIntOrNull() ?: return
        val targetColIdx = excelColToIndex(colPart)

        val rows = getDirectChildElementsByLocalName(sheetData, "row")
        var targetRow = rows.firstOrNull { it.getAttribute("r").toIntOrNull() == rowNum }
        if (targetRow == null) {
            targetRow = sheetDoc.createElementNS(ns, "row")
            targetRow.setAttribute("r", rowNum.toString())
            val insertBefore = rows.firstOrNull { (it.getAttribute("r").toIntOrNull() ?: Int.MAX_VALUE) > rowNum }
            if (insertBefore != null) sheetData.insertBefore(targetRow, insertBefore) else sheetData.appendChild(targetRow)
        }

        val cells = getDirectChildElementsByLocalName(targetRow, "c")
        val existingCell = cells.firstOrNull { it.getAttribute("r").equals(cellRef, ignoreCase = true) }
        val targetCell = if (existingCell != null) {
            existingCell
        } else {
            val created = sheetDoc.createElementNS(ns, "c")
            created.setAttribute("r", cellRef)
            val beforeCell = cells.firstOrNull {
                excelColToIndex(it.getAttribute("r").takeWhile { ch -> ch.isLetter() }) > targetColIdx
            }
            if (beforeCell != null) targetRow.insertBefore(created, beforeCell) else targetRow.appendChild(created)
            created
        }
        writeCellValue(sheetDoc, targetCell, ns, newValue, sharedStrings)
    }

    private fun excelColToIndex(col: String): Int {
        var acc = 0
        for (ch in col.uppercase(Locale.US)) {
            if (ch in 'A'..'Z') {
                acc = acc * 26 + (ch.code - 'A'.code + 1)
            }
        }
        return (acc - 1).coerceAtLeast(0)
    }

    private fun indexToExcelCol(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.reverse().toString()
    }

    // -------------------------------------------------------------------------
    // PDF Quoting, Stream Text Extraction & Visual Page Preservation
    // -------------------------------------------------------------------------

    private fun editPdfDocumentBytes(
        context: Context,
        origBytes: ByteArray,
        displayName: String,
        baseName: String,
        editPlan: ParsedEditPlan,
        outputFormat: DocumentExportFormat
    ): GeneratedDocumentResult? {
        // Priority 1: Exact structural sidecar saved when Sanad originally authored the PDF
        val sidecar = OfflineDocumentGenerator.loadPdfSidecarPlan(context, origBytes)
        if (sidecar != null) {
            val updated = applyEditsToStructuredPlan(sidecar, editPlan, baseName)
            return OfflineDocumentGenerator.writeStructuredDocument(
                context = context,
                data = updated,
                format = outputFormat,
                summaryOverride = "تم اقتباس البنية الأصلية لملف PDF ($displayName) وتعديل الخانات المطلوبة بدقة."
            )
        }

        // Priority 2: Extract text lines from PDF content streams (FlateDecode + ToUnicode CMap)
        val extractedLines = extractTextLinesFromPdfBytes(origBytes)
        if (outputFormat != DocumentExportFormat.PDF || extractedLines.size >= 2) {
            val parsedPlan = if (extractedLines.isNotEmpty()) {
                buildPlanFromPlainText(extractedLines.joinToString("\n"), displayName, outputFormat)
            } else {
                StructuredDocumentData(
                    title = displayName.substringBeforeLast('.'),
                    subtitle = "مستند مقتبس ومعدّل",
                    fileBaseName = baseName,
                    sections = emptyList(),
                    isQuotedEditedDoc = true
                )
            }
            val updated = applyEditsToStructuredPlan(parsedPlan, editPlan, baseName)
            // If visual PDF output and extracted text was empty, preserve visual pages via PdfRenderer
            if (outputFormat == DocumentExportFormat.PDF && extractedLines.isEmpty()) {
                return renderPdfWithVisualQuotedPages(context, origBytes, displayName, baseName, updated)
            }
            return OfflineDocumentGenerator.writeStructuredDocument(
                context = context,
                data = updated,
                format = outputFormat,
                summaryOverride = "تم اقتباس محتوى ($displayName) وتطبيق تعديلاتك إلى ${outputFormat.displayAr}."
            )
        }

        // Priority 3: Visual PDF Quote via Android PdfRenderer (for scanned or outline-glyph PDFs)
        val fallbackUpdated = applyEditsToStructuredPlan(
            StructuredDocumentData(
                title = displayName.substringBeforeLast('.'),
                subtitle = "نسخة محدّثة مقتبسة من $displayName",
                fileBaseName = baseName,
                sections = emptyList(),
                isQuotedEditedDoc = true
            ),
            editPlan,
            baseName
        )
        return renderPdfWithVisualQuotedPages(context, origBytes, displayName, baseName, fallbackUpdated)
    }

    private fun renderPdfWithVisualQuotedPages(
        context: Context,
        origBytes: ByteArray,
        displayName: String,
        baseName: String,
        overlayPlan: StructuredDocumentData
    ): GeneratedDocumentResult? {
        return runCatching {
            val tempFile = File.createTempFile("sanad_quote_src_", ".pdf", context.cacheDir)
            tempFile.writeBytes(origBytes)
            val docsDir = File(context.filesDir, "generated_docs").apply { mkdirs() }
            val fileName = "$baseName.pdf"
            val outFile = File(docsDir, fileName)

            val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            val outPdf = PdfDocument()
            val pageW = 595
            val pageH = 842

            try {
                for (pageIdx in 0 until renderer.pageCount.coerceAtMost(20)) {
                    val page = renderer.openPage(pageIdx)
                    val renderW = (page.width.coerceAtLeast(1) * 2).coerceAtMost(1400)
                    val renderH = (page.height.coerceAtLeast(1) * 2).coerceAtMost(2000)
                    val bmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()

                    val outPage = outPdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageIdx + 1).create())
                    val dest = RectF(0f, 0f, pageW.toFloat(), pageH.toFloat())
                    outPage.canvas.drawBitmap(bmp, null, dest, Paint(Paint.FILTER_BITMAP_FLAG))
                    outPdf.finishPage(outPage)
                    bmp.recycle()
                }

                // Add a styled RTL updates/cards page if there are sections or table rows
                if (overlayPlan.sections.isNotEmpty() || overlayPlan.tableRows.isNotEmpty()) {
                    val updatePageNum = outPdf.pages.size + 1
                    val outPage = outPdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, updatePageNum).create())
                    drawSummaryCardsOnCanvas(outPage.canvas, pageW, overlayPlan)
                    outPdf.finishPage(outPage)
                }

                FileOutputStream(outFile).use { fos -> outPdf.writeTo(fos) }
            } finally {
                outPdf.close()
                renderer.close()
                pfd.close()
                tempFile.delete()
            }

            if (!outFile.exists() || outFile.length() == 0L) return null
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            GeneratedDocumentResult(
                localFile = outFile,
                contentUri = contentUri,
                fileName = fileName,
                fileSizeBytes = outFile.length(),
                format = DocumentExportFormat.PDF,
                mimeType = DocumentExportFormat.PDF.mimeType,
                summaryText = "تم اقتباس صفحات ملف PDF الأصلي ($displayName) وإرفاق تعديلاتك المطلوبة بدقة ($fileName)."
            )
        }.getOrNull()
    }

    private fun drawSummaryCardsOnCanvas(canvas: Canvas, pageW: Int, data: StructuredDocumentData) {
        val margin = 42f
        val contentW = (pageW - margin * 2).toInt()
        var y = 44f
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
            color = Color.rgb(0, 145, 114)
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 109, 86)
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 11.5f
        }

        val bannerTitle = staticRtlLayout("التعديلات والخانات المضافة — ${data.title}", titlePaint, contentW - 24)
        val bannerH = bannerTitle.height + 24f
        fillPaint.color = Color.rgb(0, 145, 114)
        canvas.drawRoundRect(RectF(margin, y, pageW - margin, y + bannerH), 8f, 8f, fillPaint)
        canvas.save()
        canvas.translate(margin + 12f, y + 12f)
        bannerTitle.draw(canvas)
        canvas.restore()
        y += bannerH + 18f

        for (sec in data.sections) {
            val hLayout = staticRtlLayout(sec.heading, headingPaint, contentW - 24)
            val bodyLayouts = sec.paragraphs.map { staticRtlLayout(it, bodyPaint, contentW - 24) }
            val boxH = (hLayout.height + 16f) + bodyLayouts.sumOf { it.height + 8 }.toFloat().coerceAtLeast(22f) + 14f
            if (y + boxH > 800f) break
            fillPaint.color = Color.rgb(248, 250, 252)
            canvas.drawRoundRect(RectF(margin, y, pageW - margin, y + boxH), 8f, 8f, fillPaint)
            canvas.drawRoundRect(RectF(margin, y, pageW - margin, y + boxH), 8f, 8f, borderPaint)
            canvas.save()
            canvas.translate(margin + 12f, y + 10f)
            hLayout.draw(canvas)
            var innerY = hLayout.height + 10f
            for (b in bodyLayouts) {
                canvas.save()
                canvas.translate(0f, innerY)
                b.draw(canvas)
                canvas.restore()
                innerY += b.height + 8f
            }
            canvas.restore()
            y += boxH + 12f
        }
    }

    private fun staticRtlLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
        val safeW = width.coerceAtLeast(24)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            StaticLayout.Builder.obtain(text, 0, text.length, paint, safeW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setIncludePad(false)
                .build()
        } else {
            @Suppress("DEPRECATION")
            StaticLayout(text, paint, safeW, Layout.Alignment.ALIGN_NORMAL, 1.1f, 0f, false)
        }
    }

    internal fun extractTextLinesFromPdfBytes(pdfBytes: ByteArray): List<String> {
        val latin = String(pdfBytes, Charsets.ISO_8859_1)
        val streams = mutableListOf<String>()
        val streamRegex = Regex("""stream\r?\n(.*?)\r?\nendstream""", setOf(RegexOption.DOT_MATCHES_ALL))
        for (match in streamRegex.findAll(latin)) {
            val rawStream = match.groupValues[1].toByteArray(Charsets.ISO_8859_1)
            val decompressed = runCatching {
                InflaterInputStream(ByteArrayInputStream(rawStream)).use { it.readBytes() }
            }.getOrNull()
            val text = if (decompressed != null) {
                String(decompressed, Charsets.ISO_8859_1)
            } else {
                String(rawStream, Charsets.ISO_8859_1)
            }
            streams.add(text)
        }

        // Collect ToUnicode CMap mappings if present
        val cmap = LinkedHashMap<String, String>()
        for (s in streams) {
            if (s.contains("beginbfchar") || s.contains("beginbfrange")) {
                parseToUnicodeCMap(s, cmap)
            }
        }

        val lines = mutableListOf<String>()
        val literalRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*Tj""")
        val hexRegex = Regex("""<([0-9A-Fa-f]+)>\s*Tj""")
        val tjArrayRegex = Regex("""\[(.*?)\]\s*TJ""", setOf(RegexOption.DOT_MATCHES_ALL))

        for (s in streams) {
            if (!s.contains("Tj") && !s.contains("TJ")) continue
            val chunkBuilder = StringBuilder()
            for (line in s.lines()) {
                var matched = false
                for (m in literalRegex.findAll(line)) {
                    chunkBuilder.append(unescapePdfLiteral(m.groupValues[1])).append(' ')
                    matched = true
                }
                for (m in hexRegex.findAll(line)) {
                    val decoded = decodePdfHex(m.groupValues[1], cmap)
                    if (decoded.isNotBlank()) chunkBuilder.append(decoded)
                    matched = true
                }
                for (arrM in tjArrayRegex.findAll(line)) {
                    val inside = arrM.groupValues[1]
                    val itemRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)|<([0-9A-Fa-f]+)>""")
                    for (im in itemRegex.findAll(inside)) {
                        val lit = im.groupValues[1]
                        val hex = im.groupValues[2]
                        if (lit.isNotEmpty()) {
                            chunkBuilder.append(unescapePdfLiteral(lit))
                        } else if (hex.isNotEmpty()) {
                            chunkBuilder.append(decodePdfHex(hex, cmap))
                        }
                    }
                    chunkBuilder.append(' ')
                    matched = true
                }
                if (matched && (line.contains("T*") || line.contains("Td") || line.contains("Tm"))) {
                    val flushed = chunkBuilder.toString().trim()
                    if (flushed.isNotEmpty()) lines.add(flushed)
                    chunkBuilder.clear()
                }
            }
            val remaining = chunkBuilder.toString().trim()
            if (remaining.isNotEmpty()) {
                lines.addAll(remaining.lines().map { it.trim() }.filter { it.isNotEmpty() })
            }
        }
        return lines.distinct()
    }

    private fun parseToUnicodeCMap(cmapText: String, outMap: MutableMap<String, String>) {
        val bfCharRegex = Regex("""<([0-9A-Fa-f]+)>\s+<([0-9A-Fa-f]+)>""")
        for (m in bfCharRegex.findAll(cmapText)) {
            val src = m.groupValues[1].uppercase(Locale.US)
            val dstHex = m.groupValues[2]
            outMap[src] = hexUtf16ToString(dstHex)
        }
    }

    private fun decodePdfHex(hex: String, cmap: Map<String, String>): String {
        val clean = hex.uppercase(Locale.US)
        cmap[clean]?.let { return it }
        if (clean.length % 4 == 0 && clean.length >= 4) {
            val sb = StringBuilder()
            var i = 0
            while (i + 4 <= clean.length) {
                val unit = clean.substring(i, i + 4)
                val mapped = cmap[unit]
                if (mapped != null) {
                    sb.append(mapped)
                } else {
                    val code = unit.toIntOrNull(16)
                    if (code != null && code in 32..0xFFFF) sb.append(code.toChar())
                }
                i += 4
            }
            return sb.toString()
        }
        return ""
    }

    private fun hexUtf16ToString(hex: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i + 4 <= hex.length) {
            val code = hex.substring(i, i + 4).toIntOrNull(16) ?: 0
            if (code > 0) sb.append(code.toChar())
            i += 4
        }
        return sb.toString()
    }

    private fun unescapePdfLiteral(text: String): String {
        return text
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")
            .replace("\\n", " ")
            .replace("\\r", " ")
            .replace("\\t", " ")
    }

    private fun countPdfPagesHeuristic(pdfBytes: ByteArray): Int {
        val latin = String(pdfBytes, Charsets.ISO_8859_1)
        val count = Regex("""/Type\s*/Page\b(?!s)""").findAll(latin).count()
        return count.coerceAtLeast(1)
    }

    // -------------------------------------------------------------------------
    // Instruction Parser & Generic Plan Editor
    // -------------------------------------------------------------------------

    internal fun parseEditInstructions(instructions: String): ParsedEditPlan {
        val replacements = mutableListOf<TextReplacementRule>()
        val cellEdits = mutableListOf<CellEditRule>()
        val boxEdits = mutableListOf<BoxEditRule>()
        val addedRows = mutableListOf<List<String>>()
        val addedParagraphs = mutableListOf<String>()

        val clauses = instructions
            .split(Regex("""[\n؛;]+"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        for (clause in clauses) {
            // 1. Direct cell edit: "عدل الخلية B3 إلى 5000" or "B3 = 5000" or "غير B3 الى محمد"
            val cellMatch = Regex(
                """^(?:عدل|عدّل|غير|غيّر|بدل|ضع|اكتب)?\s*(?:في\s+)?(?:الخلية|خلية|خانة)?\s*([A-Za-z]{1,2}\d{1,4})\s*(?:=|بـ|ب|إلى|الى|:)\s*(.+)$"""
            ).find(clause)
            if (cellMatch != null) {
                val cellRef = cellMatch.groupValues[1].uppercase(Locale.US)
                val newVal = stripOuterQuotes(cellMatch.groupValues[2].trim())
                cellEdits.add(CellEditRule(cellRef = cellRef, newValue = newVal))
                continue
            }

            // 2. Box / Section edit: "عدل المربع الأول إلى ..." or "غير الخانة الثانية إلى ..." or "عدل العنوان إلى ..."
            val titleMatch = Regex(
                """^(?:عدل|عدّل|غير|غيّر|بدل)\s+(?:العنوان|عنوان المستند|اسم الملف)\s*(?:بـ|ب|إلى|الى|:)\s*(.+)$"""
            ).find(clause)
            if (titleMatch != null) {
                boxEdits.add(
                    BoxEditRule(
                        boxIndexZeroBased = null,
                        targetTitle = true,
                        newHeading = null,
                        newContent = stripOuterQuotes(titleMatch.groupValues[1].trim())
                    )
                )
                continue
            }

            val boxOrdMatch = Regex(
                """^(?:عدل|عدّل|غير|غيّر|بدل|اجعل)\s+(?:المربع\s+النصي|المربع|الخانة|الحقل|الصندوق|القسم|الفقرة|البطاقة)\s+(?:رقم\s*)?(الأول|الاول|الثاني|الثالث|الرابع|الخامس|السادس|السابع|الثامن|الأولى|الاولى|الثانية|الثالثة|الرابعة|الخامسة|\d+)\s*(?:بـ|ب|إلى|الى|:)\s*(.+)$"""
            ).find(clause)
            if (boxOrdMatch != null) {
                val idx = parseOrdinalOneBased(boxOrdMatch.groupValues[1]) - 1
                val valStr = stripOuterQuotes(boxOrdMatch.groupValues[2].trim())
                if (idx >= 0) {
                    boxEdits.add(
                        BoxEditRule(
                            boxIndexZeroBased = idx,
                            targetTitle = false,
                            newHeading = null,
                            newContent = valStr
                        )
                    )
                    continue
                }
            }

            // 3. Add row: "أضف صف: أحمد | 5000 | مسدد"
            val addRowMatch = Regex(
                """^(?:أضف|اضف|إضافة|اضافة)\s+(?:صفاً?|صف|سطراً?|سطر|بنداً?|بند)\s*(?:جديدا?ً?)?\s*(?::|هو|باسم|ـ)?\s*(.+)$"""
            ).find(clause)
            if (addRowMatch != null) {
                val payload = addRowMatch.groupValues[1].trim()
                val cells = when {
                    payload.contains("|") -> payload.split("|").map { it.trim() }
                    payload.contains("،") -> payload.split("،").map { it.trim() }
                    payload.contains(",") -> payload.split(",").map { it.trim() }
                    else -> listOf(payload)
                }
                if (cells.size > 1 || payload.contains("|")) {
                    addedRows.add(cells)
                } else {
                    addedParagraphs.add(payload)
                }
                continue
            }

            // 4. Add paragraph / note: "أضف فقرة: ..." or "أضف ملاحظة: ..."
            val addParaMatch = Regex(
                """^(?:أضف|اضف|إضافة|اضافة|اكتب)\s+(?:فقرة|ملاحظة|مربعاً?|خانة|نصاً?)\s*(?::|تقول|هي)?\s*(.+)$"""
            ).find(clause)
            if (addParaMatch != null) {
                val content = stripOuterQuotes(addParaMatch.groupValues[1].trim())
                if (content.isNotBlank()) addedParagraphs.add(content)
                continue
            }

            // 5. Replacement rules: "استبدل X بـ Y" / "غيّر X إلى Y" / "عدل X من A إلى B"
            val repVerbRegex = Regex(
                """^(?:استبدل|بدل|بدّل|غير|غيّر|عدل|عدّل|حول|حوّل|استبدال|تبديل|تعديل|تغيير)\s+(.+?)\s+(?:إلى|الى|بـ|ب\s+)\s*(.+)$"""
            )
            val repVerbMatch = repVerbRegex.find(clause)
            if (repVerbMatch != null) {
                val rawTarget = repVerbMatch.groupValues[1].trim()
                val rawReplacement = stripOuterQuotes(repVerbMatch.groupValues[2].trim())
                // Handle "عدل الاسم من أحمد إلى محمد" -> find "أحمد", replace "محمد"
                val fromSplit = Regex("""^.+?\s+من\s+(.+)$""").find(rawTarget)
                val findStr = stripOuterQuotes((fromSplit?.groupValues?.get(1) ?: rawTarget).trim())
                if (findStr.isNotBlank()) {
                    replacements.add(TextReplacementRule(findText = findStr, replaceText = rawReplacement))
                    continue
                }
            }

            val arrowMatch = Regex("""^(.+?)\s*(?:->|=>)\s*(.+)$""").find(clause)
            if (arrowMatch != null) {
                val findStr = stripOuterQuotes(arrowMatch.groupValues[1].trim())
                val replaceStr = stripOuterQuotes(arrowMatch.groupValues[2].trim())
                if (findStr.isNotBlank()) {
                    replacements.add(TextReplacementRule(findText = findStr, replaceText = replaceStr))
                    continue
                }
            }
        }

        return ParsedEditPlan(
            replacements = replacements,
            cellEdits = cellEdits,
            boxEdits = boxEdits,
            addedRows = addedRows,
            addedParagraphs = addedParagraphs,
            rawInstructions = instructions
        )
    }

    internal fun applyEditsToStructuredPlan(
        source: StructuredDocumentData,
        editPlan: ParsedEditPlan,
        fileBaseName: String
    ): StructuredDocumentData {
        var title = source.title
        var subtitle = source.subtitle
        val sections = source.sections.map {
            it.copy(
                paragraphs = it.paragraphs.toMutableList(),
                bullets = it.bullets.toMutableList()
            )
        }.toMutableList()
        var headers = source.tableHeaders.toMutableList()
        val rows = source.tableRows.map { it.toMutableList() }.toMutableList()

        // 1. Box edits & Title edits
        for (b in editPlan.boxEdits) {
            if (b.targetTitle) {
                title = b.newContent
            } else if (b.boxIndexZeroBased != null) {
                val idx = b.boxIndexZeroBased
                if (idx in sections.indices) {
                    val existing = sections[idx]
                    sections[idx] = existing.copy(
                        heading = b.newHeading ?: existing.heading,
                        paragraphs = listOf(b.newContent),
                        bullets = emptyList()
                    )
                } else {
                    sections.add(
                        DocumentSection(
                            heading = b.newHeading ?: "المربع النصي ${idx + 1}",
                            paragraphs = listOf(b.newContent),
                            isBoxedCard = true
                        )
                    )
                }
            }
        }

        // 2. Direct cell coordinate updates (A1 style -> 1-based row including header row at row 1)
        for (ce in editPlan.cellEdits) {
            val colIdx = excelColToIndex(ce.cellRef.takeWhile { it.isLetter() })
            val rowNum1Based = ce.cellRef.dropWhile { it.isLetter() }.toIntOrNull() ?: continue
            if (rowNum1Based == 1 && headers.isNotEmpty()) {
                while (headers.size <= colIdx) headers.add("")
                headers[colIdx] = ce.newValue
            } else {
                val dataRowIdx = (rowNum1Based - if (headers.isNotEmpty()) 2 else 1).coerceAtLeast(0)
                while (rows.size <= dataRowIdx) {
                    rows.add(MutableList(maxOf(headers.size, colIdx + 1)) { "" })
                }
                while (rows[dataRowIdx].size <= colIdx) rows[dataRowIdx].add("")
                rows[dataRowIdx][colIdx] = ce.newValue
            }
        }

        // 3. Text replacements across title, subtitle, sections, headers, rows
        if (editPlan.replacements.isNotEmpty()) {
            fun applyAllReps(text: String): String {
                var res = text
                for (r in editPlan.replacements) {
                    if (r.findText.isNotEmpty() && res.contains(r.findText)) {
                        res = res.replace(r.findText, r.replaceText)
                    }
                }
                return res
            }
            title = applyAllReps(title)
            subtitle = applyAllReps(subtitle)
            for (i in sections.indices) {
                val s = sections[i]
                sections[i] = s.copy(
                    heading = applyAllReps(s.heading),
                    paragraphs = s.paragraphs.map(::applyAllReps),
                    bullets = s.bullets.map(::applyAllReps)
                )
            }
            headers = headers.map(::applyAllReps).toMutableList()
            for (r in rows) {
                for (c in r.indices) {
                    r[c] = applyAllReps(r[c])
                }
            }
        }

        // 4. Added table rows
        for (addedRow in editPlan.addedRows) {
            if (headers.isEmpty()) {
                headers = addedRow.indices.map { "العمود ${it + 1}" }.toMutableList()
            }
            rows.add(addedRow.toMutableList())
        }

        // 5. Added paragraphs
        if (editPlan.addedParagraphs.isNotEmpty()) {
            sections.add(
                DocumentSection(
                    heading = "إضافات وتحديثات",
                    paragraphs = editPlan.addedParagraphs,
                    isBoxedCard = true
                )
            )
        } else if (editPlan.replacements.isEmpty() && editPlan.cellEdits.isEmpty() &&
            editPlan.boxEdits.isEmpty() && editPlan.addedRows.isEmpty() &&
            editPlan.rawInstructions.isNotBlank() &&
            !editPlan.rawInstructions.trim().equals("تحديث المستند المرفق")
        ) {
            sections.add(
                DocumentSection(
                    heading = "التعديل المطلوب",
                    paragraphs = listOf(editPlan.rawInstructions.trim()),
                    isBoxedCard = true
                )
            )
        }

        val numCol = inferNumericCol(headers, rows)
        return StructuredDocumentData(
            title = title,
            subtitle = subtitle,
            fileBaseName = fileBaseName,
            sections = sections,
            tableHeaders = headers,
            tableRows = rows,
            numericColumnIndex = numCol,
            isQuotedEditedDoc = true
        )
    }

    private fun buildPlanFromPlainText(
        rawText: String,
        displayName: String,
        outputFormat: DocumentExportFormat
    ): StructuredDocumentData {
        val basePlan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = rawText,
            format = outputFormat,
            contextReply = null
        )
        return basePlan.copy(
            title = displayName.substringBeforeLast('.').ifBlank { basePlan.title },
            subtitle = "مقتبس ومحدّث من $displayName",
            fileBaseName = buildEditedFileBaseName(displayName),
            isQuotedEditedDoc = true
        )
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun writeRawDocumentFile(
        context: Context,
        bytes: ByteArray,
        fileBaseName: String,
        format: DocumentExportFormat,
        summaryText: String
    ): GeneratedDocumentResult? {
        return runCatching {
            val docsDir = File(context.filesDir, "generated_docs").apply { mkdirs() }
            val fileName = "$fileBaseName.${format.extension}"
            val outFile = File(docsDir, fileName)
            FileOutputStream(outFile).use { it.write(bytes) }
            if (!outFile.exists() || outFile.length() == 0L) return null
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            GeneratedDocumentResult(
                localFile = outFile,
                contentUri = contentUri,
                fileName = fileName,
                fileSizeBytes = outFile.length(),
                format = format,
                mimeType = format.mimeType,
                summaryText = summaryText
            )
        }.getOrNull()
    }

    private fun detectBytesFormat(bytes: ByteArray, displayName: String): DocumentExportFormat? {
        if (bytes.size >= 4 &&
            bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            return DocumentExportFormat.PDF
        }
        // PK ZIP signature -> inspect internal entries to distinguish DOCX vs XLSX reliably
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            val entryNames = runCatching {
                val names = HashSet<String>()
                ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        names.add(entry.name)
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                names
            }.getOrNull().orEmpty()
            if (entryNames.any { it.startsWith("word/") }) return DocumentExportFormat.DOCX
            if (entryNames.any { it.startsWith("xl/") }) return DocumentExportFormat.XLSX
        }
        return inferFormatFromName(displayName)
    }

    private fun inferFormatFromName(displayName: String): DocumentExportFormat? {
        return when (displayName.substringAfterLast('.', "").lowercase(Locale.US)) {
            "pdf" -> DocumentExportFormat.PDF
            "xlsx", "xlsm" -> DocumentExportFormat.XLSX
            "docx" -> DocumentExportFormat.DOCX
            else -> null
        }
    }

    private fun buildEditedFileBaseName(displayName: String): String {
        val clean = displayName.substringBeforeLast('.')
            .replace(Regex("""[^\p{L}\p{N}_-]+"""), "_")
            .trim('_')
            .take(28)
            .ifBlank { "sanad_edited" }
        return "${clean}_edited_${System.currentTimeMillis() % 10000}"
    }

    private fun buildPreviewFromPlan(plan: StructuredDocumentData?, fallback: String): String {
        if (plan == null) return fallback
        val parts = mutableListOf<String>()
        if (plan.title.isNotBlank()) parts.add(plan.title)
        if (plan.sections.isNotEmpty()) parts.add("${plan.sections.size} خانة/قسم")
        if (plan.tableRows.isNotEmpty()) parts.add("جدول ${plan.tableRows.size} صف")
        val firstSnippet = plan.sections.firstOrNull()?.paragraphs?.firstOrNull()
        if (!firstSnippet.isNullOrBlank()) parts.add(firstSnippet.take(70))
        return parts.joinToString(" • ").ifBlank { fallback }
    }

    private fun inferNumericCol(headers: List<String>, rows: List<List<String>>): Int? {
        if (rows.isEmpty() || headers.isEmpty()) return null
        for (cIdx in headers.indices) {
            val h = headers[cIdx]
            if (h.trim() == "م" || h.trim() == "#") continue
            val values = rows.mapNotNull { it.getOrNull(cIdx)?.trim()?.takeIf { s -> s.isNotEmpty() } }
            if (values.isNotEmpty() && values.all {
                    it.replace(",", "").replace("٫", ".").toDoubleOrNull() != null
                }
            ) {
                return cIdx
            }
        }
        return null
    }

    private fun readZipEntries(bytes: ByteArray): LinkedHashMap<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    map[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun writeZipEntries(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun parseXmlDocument(bytes: ByteArray): Document? {
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val builder = factory.newDocumentBuilder()
            val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            builder.parse(InputSource(StringReader(text)))
        }.getOrNull()
    }

    private fun serializeXmlDocument(doc: Document): ByteArray {
        val tf = TransformerFactory.newInstance()
        val transformer = tf.newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
        }
        val writer = StringWriter()
        transformer.transform(DOMSource(doc), StreamResult(writer))
        return writer.toString().toByteArray(Charsets.UTF_8)
    }

    private fun getElementsByLocalName(root: Element, localName: String): List<Element> {
        val result = mutableListOf<Element>()
        fun walk(node: Node) {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val ch = children.item(i)
                if (ch.nodeType == Node.ELEMENT_NODE) {
                    val el = ch as Element
                    val name = el.localName ?: el.tagName.substringAfter(':')
                    if (name == localName) result.add(el)
                    walk(el)
                }
            }
        }
        walk(root)
        return result
    }

    private fun getDirectChildElementsByLocalName(parent: Node, localName: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val ch = children.item(i)
            if (ch.nodeType == Node.ELEMENT_NODE) {
                val el = ch as Element
                val name = el.localName ?: el.tagName.substringAfter(':')
                if (name == localName) result.add(el)
            }
        }
        return result
    }

    private fun parseOrdinalOneBased(token: String): Int {
        token.toIntOrNull()?.let { return it }
        return when (token.trim()) {
            "الأول", "الاول", "الأولى", "الاولى" -> 1
            "الثاني", "الثانية" -> 2
            "الثالث", "الثالثة" -> 3
            "الرابع", "الرابعة" -> 4
            "الخامس", "الخامسة" -> 5
            "السادس", "السادسة" -> 6
            "السابع", "السابعة" -> 7
            "الثامن", "الثامنة" -> 8
            else -> 1
        }
    }

    private fun stripOuterQuotes(s: String): String {
        val trimmed = s.trim()
        if (trimmed.length >= 2) {
            val first = trimmed.first()
            val last = trimmed.last()
            if ((first == '"' && last == '"') ||
                (first == '\'' && last == '\'') ||
                (first == '«' && last == '»')
            ) {
                return trimmed.substring(1, trimmed.length - 1).trim()
            }
        }
        return trimmed
    }

    private fun decodeUtf8Safely(bytes: ByteArray): String {
        return bytes.toString(Charsets.UTF_8).replace("\uFFFD", "")
    }

    private fun xmlEscapeLocal(text: String): String {
        val sb = StringBuilder(text.length + 12)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) sb.append(ch)
                }
            }
        }
        return sb.toString()
    }
}
