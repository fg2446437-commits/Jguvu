package com.example

import com.example.data.audio.OfflineSpeechState
import com.example.data.audio.VoskJsonParser
import com.example.data.audio.VoskModelManager
import com.example.data.audio.VoskModelSetupState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OfflineSpeechRecognizerEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testVoskJsonParserArabicAndEscapes() {
        assertEquals("السلام عليكم", VoskJsonParser.parsePartial("""{"partial" : "السلام عليكم"}"""))
        assertEquals("", VoskJsonParser.parsePartial("""{"partial": ""}"""))
        assertEquals("كم 15% من 480", VoskJsonParser.parseText("""{ "text" : "كم 15% من 480" }"""))
        assertEquals("قال \"نعم\"", VoskJsonParser.parseText("""{"text": "قال \"نعم\""}"""))
        assertEquals("أهلاً بك يا صاحبي", VoskJsonParser.combineTranscript("أهلاً بك", "يا صاحبي"))
        assertEquals("يا صاحبي", VoskJsonParser.combineTranscript("", "يا صاحبي"))
    }

    @Test
    fun testVoskModelDirectoryValidationAndNestedResolution() {
        val root = tempFolder.newFolder("vosk_test")
        assertFalse(VoskModelManager.isValidModelDirectory(root))
        assertNull(VoskModelManager.resolveActualModelRoot(root))

        val nested = File(root, "vosk-model-small-ar-0.4").apply { mkdirs() }
        File(nested, "am").mkdirs()
        File(nested, "am/final.mdl").writeText("mdl")
        File(nested, "conf").mkdirs()
        File(nested, "conf/mfcc.conf").writeText("conf")
        File(nested, "graph").mkdirs()

        assertTrue(VoskModelManager.isValidModelDirectory(nested))
        val resolved = VoskModelManager.resolveActualModelRoot(root)
        assertNotNull(resolved)
        assertEquals(nested.canonicalPath, resolved?.canonicalPath)
    }

    @Test
    fun testSafeZipExtractionFlattensValidModelAndRejectsZipSlip() {
        val validBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                listOf(
                    "vosk-model-small-ar/am/final.mdl",
                    "vosk-model-small-ar/conf/model.conf",
                    "vosk-model-small-ar/graph/Gr.fst"
                ).forEach { entry ->
                    zos.putNextEntry(ZipEntry(entry))
                    zos.write("data".toByteArray())
                    zos.closeEntry()
                }
            }
        }.toByteArray()

        val targetDir = tempFolder.newFolder("extracted")
        VoskModelManager.extractZipSafely(ByteArrayInputStream(validBytes), targetDir)
        val resolved = VoskModelManager.resolveActualModelRoot(targetDir)
        assertNotNull(resolved)

        val evilBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("../../outside_escape.txt"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()

        var threwSecurity = false
        try {
            VoskModelManager.extractZipSafely(ByteArrayInputStream(evilBytes), tempFolder.newFolder("evil_target"))
        } catch (_: SecurityException) {
            threwSecurity = true
        }
        assertTrue(threwSecurity)
    }

    @Test
    fun testSpeechAndModelStateHierarchies() {
        val missing: OfflineSpeechState = OfflineSpeechState.ModelMissing
        val loading: OfflineSpeechState = OfflineSpeechState.LoadingModel
        val listening: OfflineSpeechState = OfflineSpeechState.Listening(3.2f)
        val success: OfflineSpeechState = OfflineSpeechState.Success("احسب 20% من 5000")
        val error: OfflineSpeechState = OfflineSpeechState.Error("تعذر التشغيل", needsModelSetup = true)

        assertTrue(missing is OfflineSpeechState.ModelMissing)
        assertTrue(loading is OfflineSpeechState.LoadingModel)
        assertEquals(3.2f, (listening as OfflineSpeechState.Listening).soundLevelRms)
        assertEquals("احسب 20% من 5000", (success as OfflineSpeechState.Success).recognizedText)
        assertTrue((error as OfflineSpeechState.Error).needsModelSetup)

        val dl: VoskModelSetupState = VoskModelSetupState.Downloading(45, 140.0f, 318.0f)
        assertEquals(45, (dl as VoskModelSetupState.Downloading).progressPct)
    }
}
