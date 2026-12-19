package com.example

import com.example.data.audio.CustomToneConfig
import com.example.data.audio.SanadToneSynthesizer
import com.example.data.audio.ToneSourceMode
import com.example.data.network.LanProtocol
import com.example.data.security.Base64Codec
import com.example.data.security.OversightAuthResult
import com.example.data.security.OversightLockManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64

private object RingtoneTestBase64 : Base64Codec {
    override fun encodeNoWrap(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    override fun decodeNoWrap(encoded: String): ByteArray =
        Base64.getDecoder().decode(encoded)
}

class RingtoneAndAcceleratorTest {

    @Test
    fun allCallAndMessagePresetsSynthesizeValidWavAudioOffline() {
        val allConfigs = SanadToneSynthesizer.CALL_PRESETS.map { preset ->
            CustomToneConfig(
                isCallTone = true,
                enabled = true,
                presetKey = preset.key,
                pitchHz = preset.defaultPitchHz,
                tempoBpm = preset.defaultTempoBpm,
                repeatCount = 2,
                customName = preset.labelAr
            )
        } + SanadToneSynthesizer.MESSAGE_PRESETS.map { preset ->
            CustomToneConfig(
                isCallTone = false,
                enabled = true,
                presetKey = preset.key,
                pitchHz = preset.defaultPitchHz,
                tempoBpm = preset.defaultTempoBpm,
                repeatCount = 1,
                customName = preset.labelAr
            )
        }

        allConfigs.forEach { cfg ->
            val wav = SanadToneSynthesizer.synthesizeWavBytes(cfg)
            assertTrue("WAV too small for ${cfg.presetKey}", wav.size > 4000)
            assertEquals('R'.code.toByte(), wav[0])
            assertEquals('I'.code.toByte(), wav[1])
            assertEquals('F'.code.toByte(), wav[2])
            assertEquals('F'.code.toByte(), wav[3])
            assertEquals('W'.code.toByte(), wav[8])
            assertEquals('A'.code.toByte(), wav[9])
            assertEquals('V'.code.toByte(), wav[10])
            assertEquals('E'.code.toByte(), wav[11])

            val pcm = SanadToneSynthesizer.synthesizePcmSamples(cfg)
            assertTrue("PCM samples empty for ${cfg.presetKey}", pcm.any { it.toInt() != 0 })
        }
    }

    @Test
    fun pitchTempoAndRepeatParametersProduceDistinctTonesAndWriteWavFile() {
        val baseMsg = SanadToneSynthesizer.defaultConfig(isCallTone = false).copy(
            enabled = true,
            pitchHz = 600,
            tempoBpm = 140,
            repeatCount = 1
        )
        val repeatedMsg = baseMsg.copy(repeatCount = 3)
        val higherPitchMsg = baseMsg.copy(pitchHz = 960)

        val baseSamples = SanadToneSynthesizer.synthesizePcmSamples(baseMsg)
        val repeatedSamples = SanadToneSynthesizer.synthesizePcmSamples(repeatedMsg)
        val highSamples = SanadToneSynthesizer.synthesizePcmSamples(higherPitchMsg)

        assertTrue(repeatedSamples.size > baseSamples.size * 2)
        assertFalse(baseSamples.contentEquals(highSamples))

        val callDefault = SanadToneSynthesizer.defaultConfig(isCallTone = true)
        val msgDefault = SanadToneSynthesizer.defaultConfig(isCallTone = false)
        assertTrue(callDefault.isCallTone)
        assertFalse(msgDefault.isCallTone)
        assertNotEquals(callDefault.presetKey, msgDefault.presetKey)

        val tempDir = java.nio.file.Files.createTempDirectory("sanad_ringtone_test").toFile()
        try {
            val outFile = File(tempDir, "custom_call.wav")
            SanadToneSynthesizer.writeToneWavFile(outFile, callDefault.copy(enabled = true))
            assertTrue(outFile.exists())
            assertTrue(outFile.length() > 44L)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun importedRingtoneModeRetainsGeneratedPresetMetadataSeparately() {
        val generatedCall = SanadToneSynthesizer.defaultConfig(isCallTone = true).copy(
            enabled = true,
            sourceMode = ToneSourceMode.GENERATED,
            wavPath = "/data/user/0/app/files/custom_ringtones/custom_call_ringtone.wav"
        )
        val importedCall = generatedCall.copy(
            sourceMode = ToneSourceMode.IMPORTED,
            importedPath = "/data/user/0/app/files/custom_ringtones/imported_call_123.mp3",
            importedName = "نغمة_رنين.mp3"
        )

        assertEquals(ToneSourceMode.IMPORTED, importedCall.sourceMode)
        assertEquals("نغمة_رنين.mp3", importedCall.importedName)
        assertEquals(generatedCall.wavPath, importedCall.wavPath)
        assertEquals(ToneSourceMode.DEFAULT, "default")
        assertEquals(ToneSourceMode.GENERATED, "generated")
        assertEquals(ToneSourceMode.IMPORTED, "imported")
    }

    @Test
    fun acceleratorBuffersAndOversightPasswordArePreserved() {
        assertTrue(LanProtocol.BUFFER_SIZE >= 65536)

        val manager = OversightLockManager(RingtoneTestBase64)
        assertTrue(manager.verifyAndUnlock("سيف الله المسلول") is OversightAuthResult.Unlocked)
        assertTrue(manager.isUnlocked())
    }

    @Test
    fun publicStringsResourceHidesEncryptionAndProtectionMethods() {
        val stringsFile = listOf(
            File("app/src/main/res/values/strings.xml"),
            File("src/main/res/values/strings.xml")
        ).firstOrNull { it.exists() } ?: return

        val xml = stringsFile.readText(Charsets.UTF_8)
        assertFalse(xml.contains("مشفر"))
        assertFalse(xml.contains("تشفير"))
        assertFalse(xml.contains("E2EE"))
        assertFalse(xml.contains("AES-256"))
        assertFalse(xml.contains("ECDH"))
        assertFalse(xml.contains("بصمة الأمان"))
    }
}
