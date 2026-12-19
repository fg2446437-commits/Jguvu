package com.example

import com.example.data.ai.DocumentExportFormat
import com.example.data.ai.DocumentPlanBuilder
import com.example.data.ai.OoxmlSpreadsheetWriter
import com.example.data.ai.OoxmlWordWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class OfflineDocumentGeneratorTest {

    @Test
    fun detectsRequestedExportFormatsFromNaturalArabicAndEnglishPrompts() {
        assertEquals(
            DocumentExportFormat.PDF,
            DocumentPlanBuilder.detectRequestedFormat("أنشئ ملف PDF لعقد عمل واضح")
        )
        assertEquals(
            DocumentExportFormat.PDF,
            DocumentPlanBuilder.detectRequestedFormat("حول التقرير إلى بي دي اف")
        )
        assertEquals(
            DocumentExportFormat.XLSX,
            DocumentPlanBuilder.detectRequestedFormat("اعمل جدول إكسل مصاريف شهرية")
        )
        assertEquals(
            DocumentExportFormat.XLSX,
            DocumentPlanBuilder.detectRequestedFormat("تصدير xlsx")
        )
        assertEquals(
            DocumentExportFormat.DOCX,
            DocumentPlanBuilder.detectRequestedFormat("اكتب ملف وورد عرض سعر رسمي")
        )
        assertEquals(
            DocumentExportFormat.DOCX,
            DocumentPlanBuilder.detectRequestedFormat("حفظ كـ docx")
        )
        assertNull(
            DocumentPlanBuilder.detectRequestedFormat("نظم لي خطة عمل من ثلاث خطوات")
        )
    }

    @Test
    fun buildsValidRtlXlsxSpreadsheetArchiveWithFormulasAndXmlEscaping() {
        val prompt = "أنشئ ملف إكسل ميزانية: إيجار & مكتب 50000، رواتب فريق 120000، تسويق <مباشر> 30000"
        val plan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = prompt,
            format = DocumentExportFormat.XLSX
        )

        assertTrue(plan.tableRows.size >= 3)
        assertNotNull(plan.numericColumnIndex)

        val bytes = OoxmlSpreadsheetWriter.writeXlsxToBytes(plan)
        assertTrue(bytes.size > 500)

        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(entries.containsKey("xl/styles.xml"))
        assertTrue(entries.containsKey("xl/sharedStrings.xml"))

        val sheetXml = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheetXml.contains("rightToLeft=\"1\""))
        assertTrue(sheetXml.contains("<f>SUM("))

        val sharedStringsXml = entries.getValue("xl/sharedStrings.xml")
        assertTrue(sharedStringsXml.contains("&amp;"))
        assertTrue(sharedStringsXml.contains("&lt;مباشر&gt;"))
    }

    @Test
    fun buildsValidRtlDocxWordArchiveWithArabicContentAndTables() {
        val prompt = "أنشئ ملف Word خطة افتتاح متجر: تجهيز المحل 20000، بضاعة أولية 65000، دعاية 8000"
        val plan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = prompt,
            format = DocumentExportFormat.DOCX
        )

        val bytes = OoxmlWordWriter.writeDocxToBytes(plan)
        assertTrue(bytes.size > 500)

        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("word/document.xml"))
        assertTrue(entries.containsKey("word/styles.xml"))
        assertTrue(entries.containsKey("word/_rels/document.xml.rels"))

        val docXml = entries.getValue("word/document.xml")
        assertTrue(docXml.contains("<w:bidi/>"))
        assertTrue(docXml.contains("تجهيز المحل"))
        assertTrue(docXml.contains("الإجمالي"))
    }

    @Test
    fun respectsExactUserBoxesAndCustomColumnsWithoutFabricatedExtras() {
        val boxedPrompt = "صمم ملف PDF:\nالمربع النصي الأول: بيانات المرسل والمستلم\nالمربع النصي الثاني: تفاصيل الشحنة والمحتوى\nالمربع النصي الثالث: توقيع الاستلام والتاريخ"
        val boxedPlan = DocumentPlanBuilder.buildDocumentPlan(boxedPrompt, DocumentExportFormat.PDF)

        assertEquals(3, boxedPlan.sections.size)
        assertTrue(boxedPlan.sections.all { it.isBoxedCard })
        assertTrue(boxedPlan.sections[0].paragraphs.first().contains("بيانات المرسل والمستلم"))
        assertTrue(boxedPlan.sections[1].paragraphs.first().contains("تفاصيل الشحنة والمحتوى"))
        assertTrue(boxedPlan.sections[2].paragraphs.first().contains("توقيع الاستلام والتاريخ"))
        assertTrue(boxedPlan.tableRows.isEmpty())

        val tablePrompt = "أنشئ جدول Excel\nالأعمدة: الاسم | المبلغ | الحالة\nالصفوف:\nأحمد | 500 | مسدد\nسالم | 300 | متبقي"
        val tablePlan = DocumentPlanBuilder.buildDocumentPlan(tablePrompt, DocumentExportFormat.XLSX)
        assertEquals(listOf("الاسم", "المبلغ", "الحالة"), tablePlan.tableHeaders)
        assertEquals(2, tablePlan.tableRows.size)
        assertEquals("أحمد", tablePlan.tableRows[0][0])
        assertEquals("500", tablePlan.tableRows[0][1])
        assertEquals("مسدد", tablePlan.tableRows[0][2])
    }

    @Test
    fun attachedDocumentEditorPatchesDocxSplitRunsAndXlsxCellsWhilePreservingArchive() {
        // 1. Patch DOCX preserving styles.xml and custom paragraphs
        val baseDocPlan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = "أنشئ ملف Word:\nالمربع النصي الأول: العميل القديم\nالمربع النصي الثاني: ملاحظة ثابتة",
            format = DocumentExportFormat.DOCX
        )
        val docxBytes = OoxmlWordWriter.writeDocxToBytes(baseDocPlan)
        val editDocxPlan = com.example.data.ai.AttachedDocumentEditor.parseEditInstructions("استبدل العميل القديم بـ شركة النور")
        val patchedDocx = com.example.data.ai.AttachedDocumentEditor.editDocxBytes(docxBytes, editDocxPlan)
        assertNotNull(patchedDocx)

        val extractedDocx = com.example.data.ai.AttachedDocumentEditor.extractPlanFromDocxBytes(patchedDocx!!, "sample.docx")
        val allDocxText = extractedDocx.sections.joinToString("\n") { it.heading + " " + it.paragraphs.joinToString(" ") }
        assertTrue(allDocxText.contains("شركة النور"))
        assertTrue(allDocxText.contains("ملاحظة ثابتة"))

        // 2. Patch XLSX cell B4 (first data row below title/subtitle/headers) and preserve original columns
        val baseXlsxPlan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = "الأعمدة: البند | التكلفة\nالصفوف:\nكهرباء | 200\nماء | 100",
            format = DocumentExportFormat.XLSX
        )
        val xlsxBytes = OoxmlSpreadsheetWriter.writeXlsxToBytes(baseXlsxPlan)
        val editXlsxPlan = com.example.data.ai.AttachedDocumentEditor.parseEditInstructions("عدل الخلية B4 إلى 950")
        val patchedXlsx = com.example.data.ai.AttachedDocumentEditor.editXlsxBytes(xlsxBytes, editXlsxPlan)
        assertNotNull(patchedXlsx)

        val extractedXlsx = com.example.data.ai.AttachedDocumentEditor.extractPlanFromXlsxBytes(patchedXlsx!!, "sheet.xlsx")
        assertEquals(listOf("البند", "التكلفة"), extractedXlsx.tableHeaders)
        assertTrue(extractedXlsx.tableRows.any { it.contains("950") })
    }

    @Test
    fun generatesDistinctDesignStylesForDocxAndXlsxWithMatchingColorPalettes() {
        val testPrompt = "تقرير أداء مشاريع: مشروع سند 85000، مشروع رفيق 42000، مشروع مجد 63000"

        // 1. FORMAL_REPORT
        val formalPlan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = testPrompt,
            format = DocumentExportFormat.DOCX,
            explicitStyle = com.example.data.ai.DocumentDesignStyle.FORMAL_REPORT
        )
        assertEquals(com.example.data.ai.DocumentDesignStyle.FORMAL_REPORT, formalPlan.designStyle)
        val formalDocxBytes = OoxmlWordWriter.writeDocxToBytes(formalPlan)
        val formalXlsxBytes = OoxmlSpreadsheetWriter.writeXlsxToBytes(formalPlan)
        assertTrue(formalDocxBytes.isNotEmpty())
        assertTrue(formalXlsxBytes.isNotEmpty())

        // 2. TABULAR_STRUCTURED
        val tablePlan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = testPrompt,
            format = DocumentExportFormat.XLSX,
            explicitStyle = com.example.data.ai.DocumentDesignStyle.TABULAR_STRUCTURED
        )
        assertEquals(com.example.data.ai.DocumentDesignStyle.TABULAR_STRUCTURED, tablePlan.designStyle)
        val tableXlsxBytes = OoxmlSpreadsheetWriter.writeXlsxToBytes(tablePlan)
        val tableDocxBytes = OoxmlWordWriter.writeDocxToBytes(tablePlan)

        // Check XLSX styles contain Navy palette for TABULAR_STRUCTURED
        ZipInputStream(ByteArrayInputStream(tableXlsxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "xl/styles.xml") {
                    val xml = zis.readBytes().toString(Charsets.UTF_8)
                    assertTrue("Expected Navy header fill in TABULAR_STRUCTURED", xml.contains("1D4ED8"))
                }
                entry = zis.nextEntry
            }
        }

        // Check DOCX document.xml contains Navy colors
        ZipInputStream(ByteArrayInputStream(tableDocxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val xml = zis.readBytes().toString(Charsets.UTF_8)
                    assertTrue("Expected Navy table border in TABULAR_STRUCTURED", xml.contains("93C5FD"))
                }
                entry = zis.nextEntry
            }
        }

        // 3. MINIMAL_CARD_LIST
        val minimalPlan = DocumentPlanBuilder.buildDocumentPlan(
            prompt = "صمم بطاقات مبسطة: عنصر أول، عنصر ثاني",
            format = DocumentExportFormat.DOCX,
            explicitStyle = com.example.data.ai.DocumentDesignStyle.MINIMAL_CARD_LIST
        )
        assertEquals(com.example.data.ai.DocumentDesignStyle.MINIMAL_CARD_LIST, minimalPlan.designStyle)
        val minimalDocxBytes = OoxmlWordWriter.writeDocxToBytes(minimalPlan)
        assertTrue(minimalDocxBytes.size > 500)
    }
}

