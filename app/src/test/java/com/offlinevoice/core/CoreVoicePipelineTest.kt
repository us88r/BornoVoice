package com.offlinevoice.core

import com.offlinevoice.core.keyboard.EmojiCatalog
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardLayer
import com.offlinevoice.core.keyboard.KeyboardLayoutProvider
import com.offlinevoice.core.keyboard.KeyboardThemeCatalog
import com.offlinevoice.core.keyboard.PhoneticEngine
import com.offlinevoice.core.keyboard.ThemeCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CoreVoicePipelineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun banglaPostProcessorAddsDariAndCleansSpecialTokens() {
        val raw = "<|startoftranscript|><|bn|> আমি আজকে meeting এ যাব . "
        val formatted = TextPostProcessor.format(
            rawText = raw,
            mode = VoiceMode.BANGLA_TRANSCRIBE,
            autoPunctuation = true
        )
        assertEquals("আমি আজকে meeting এ যাব।", formatted)
    }

    @Test
    fun banglaQuestionGetsQuestionMark() {
        val formatted = TextPostProcessor.format(
            rawText = "তুমি এখন কোথায় আছ",
            mode = VoiceMode.BANGLA_TRANSCRIBE,
            autoPunctuation = true
        )
        assertEquals("তুমি এখন কোথায় আছ?", formatted)
    }

    @Test
    fun englishTranslationCapitalizesAndTerminates() {
        val formatted = TextPostProcessor.format(
            rawText = "i will join the meeting at five",
            mode = VoiceMode.ENGLISH_TRANSLATE,
            autoPunctuation = true
        )
        assertEquals("I will join the meeting at five.", formatted)
    }

    @Test
    fun audioBufferProcessorNormalizesPcm16AndPreservesSoftManualSpeech() {
        val pcm = shortArrayOf(0, 16384, -16384, 32767)
        val floats = AudioBufferProcessor.pcm16ToFloat32(pcm)
        assertEquals(0f, floats[0], 0.001f)
        assertEquals(0.5f, floats[1], 0.001f)
        assertEquals(-0.5f, floats[2], 0.001f)

        // Verify little-endian byte pair (0x00, 0x40) -> +16384 -> +0.5f
        val leBytes = byteArrayOf(0x00, 0x40, 0x00, 0xC0.toByte())
        val leFloats = AudioBufferProcessor.pcm16LittleEndianBytesToFloat32(leBytes)
        assertEquals(0.5f, leFloats[0], 0.001f)
        assertEquals(-0.5f, leFloats[1], 0.001f)

        // Quiet speech (> 0.005f) must never be discarded and should normalize cleanly to ~0.8f peak
        val quietSpeech = FloatArray(8000) { idx ->
            if (idx % 2 == 0) 0.04f else -0.04f
        }
        val rawDiag = AudioBufferProcessor.computeDiagnostics(quietSpeech)
        assertEquals(0.5f, rawDiag.durationSec, 0.001f)
        assertEquals(0.04f, rawDiag.peak, 0.001f)

        val prepared = AudioBufferProcessor.prepareForWhisper(
            samples = quietSpeech,
            bypassStrictSilenceTrim = true
        )
        assertEquals(quietSpeech.size, prepared.size)
        val normDiag = AudioBufferProcessor.computeDiagnostics(prepared)
        assertEquals(0.8f, normDiag.peak, 0.01f)
    }

    @Test
    fun capsLockLayerOutputsUppercaseLetters() {
        val capsRows = KeyboardLayoutProvider.buildRows(
            KeyboardLanguageId.EN_QWERTY,
            KeyboardLayer.CAPS_LOCK,
            showNumberRow = false
        )
        val firstRowLabels = capsRows.first().map { it.label }
        assertEquals(listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"), firstRowLabels)
        // Verify clean letter keys (no secondary corner shortcut hints)
        val allLetterKeys = capsRows.take(3).flatten().filter { !it.isFunctional }
        assertTrue(allLetterKeys.all { it.subLabel == null })
    }

    @Test
    fun modelDirectoryInspectorDetectsWhisperSmallInt8Files() {
        val dir = tempFolder.newFolder("models")
        val initial = ModelDirectoryInspector.inspect(dir)
        assertFalse(initial.isReady)
        assertEquals(3, initial.missingFileNames.size)

        File(dir, WhisperModelSpec.ENCODER_FILE).writeBytes(ByteArray(32) { 1 })
        File(dir, WhisperModelSpec.DECODER_FILE).writeBytes(ByteArray(32) { 2 })
        File(dir, WhisperModelSpec.TOKENS_FILE).writeText("0 <unk>\n")

        val ready = ModelDirectoryInspector.inspect(dir)
        assertTrue(ready.isReady)
        assertEquals(3, ready.presentCount)
        assertTrue(ready.missingFileNames.isEmpty())
    }

    @Test
    fun phoneticEnginesConvertBanglaHindiAndJapanese() {
        assertEquals("আমি", PhoneticEngine.primaryConversion("ami", KeyboardLanguageId.BN_AVRO))
        assertEquals("ভালো", PhoneticEngine.primaryConversion("bhalo", KeyboardLanguageId.BN_AVRO))
        assertEquals("আছি", PhoneticEngine.primaryConversion("achi", KeyboardLanguageId.BN_AVRO))
        assertEquals("नमस्ते", PhoneticEngine.primaryConversion("namaste", KeyboardLanguageId.HI_PHONETIC))
        assertEquals("こんにちは", PhoneticEngine.primaryConversion("konnichiwa", KeyboardLanguageId.JAPANESE))
    }

    @Test
    fun themeCatalogContainsOver100ThemesAcrossAllCategories() {
        assertTrue(KeyboardThemeCatalog.allThemes.size >= 100)
        assertEquals(
            KeyboardThemeCatalog.allThemes.size,
            KeyboardThemeCatalog.allThemes.map { it.id }.distinct().size
        )
        ThemeCategory.entries.forEach { cat ->
            assertTrue(KeyboardThemeCatalog.byCategory(cat).size >= 15)
        }
    }

    @Test
    fun allTwelveLanguagesBuildValidKeyRows() {
        KeyboardLanguageId.entries.forEach { lang ->
            val rows = KeyboardLayoutProvider.buildRows(lang, KeyboardLayer.NORMAL, showNumberRow = true)
            assertEquals(5, rows.size)
            val shiftedRows = KeyboardLayoutProvider.buildRows(lang, KeyboardLayer.SHIFT, showNumberRow = false)
            assertEquals(4, shiftedRows.size)
        }
    }

    @Test
    fun emojiCatalogSupportsSearchAndCurrencies() {
        assertTrue(EmojiCatalog.search("taka").any { it.glyph == "৳" })
        assertTrue(EmojiCatalog.search("bangladesh").any { it.glyph == "🇧🇩" })
        assertTrue(EmojiCatalog.search("kaomoji").isNotEmpty())
    }
}
