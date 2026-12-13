package com.offlinevoice.core

import com.offlinevoice.core.keyboard.EmojiCatalog
import com.offlinevoice.core.keyboard.KeyAction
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
    fun qwertySymbolHintsAndCapsLockWorkWithToggle() {
        val hintedRows = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.EN_QWERTY,
            layer = KeyboardLayer.CAPS_LOCK,
            showNumberRow = false,
            showSymbolHints = true
        )
        val firstRowLabels = hintedRows.first().map { it.label }
        assertEquals(listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"), firstRowLabels)

        val expectedHints = mapOf(
            "Q" to "%", "W" to "\\", "E" to "|", "R" to "=", "T" to "[",
            "Y" to "]", "U" to "<", "I" to ">", "O" to "{", "P" to "}",
            "A" to "@", "S" to "#", "D" to "$", "F" to "_", "G" to "&",
            "H" to "-", "J" to "+", "K" to "(", "L" to ")",
            "Z" to "*", "X" to "\"", "C" to "'", "V" to ":", "B" to ";",
            "N" to "!", "M" to "?"
        )
        val allHintedLetters = hintedRows.take(3).flatten().filter { !it.isFunctional }
        assertEquals(26, allHintedLetters.size)
        for (key in allHintedLetters) {
            val expected = expectedHints[key.label]
            assertEquals("Hint mismatch for ${key.label}", expected, key.subLabel)
            val textAction = key.action as KeyAction.Text
            assertEquals("First long-press option should match hint for ${key.label}", expected, textAction.longPressOptions.first())
        }

        // When showSymbolHints is disabled, letter keys hide top-right corner hints
        val cleanRows = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.EN_QWERTY,
            layer = KeyboardLayer.NORMAL,
            showNumberRow = false,
            showSymbolHints = false
        )
        val allCleanLetters = cleanRows.take(3).flatten().filter { !it.isFunctional }
        assertTrue(allCleanLetters.all { it.subLabel == null })
    }

    @Test
    fun symbolsLayerRendersCalculatorNumpadAndBottomRowRespectsCommaPeriodToggles() {
        val calcRows = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.EN_QWERTY,
            layer = KeyboardLayer.SYMBOLS_1,
            showNumberRow = true
        )
        assertEquals(4, calcRows.size)
        assertEquals(listOf("+", "1", "2", "3", "%"), calcRows[0].map { it.label })
        assertEquals(listOf("-", "4", "5", "6", "/"), calcRows[1].map { it.label })
        assertEquals(listOf("*", "7", "8", "9", "⌫"), calcRows[2].map { it.label })
        assertEquals(listOf("ABC", "!?#", "0", "=", "↵"), calcRows[3].map { it.label })

        val bottomDefault = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.EN_QWERTY,
            layer = KeyboardLayer.NORMAL,
            showNumberRow = false,
            showCommaKey = true,
            showPeriodKey = true
        ).last().map { it.label }
        assertTrue(bottomDefault.contains(","))
        assertTrue(bottomDefault.contains("."))

        val bottomHidden = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.EN_QWERTY,
            layer = KeyboardLayer.NORMAL,
            showNumberRow = false,
            showCommaKey = false,
            showPeriodKey = false
        ).last().map { it.label }
        assertFalse(bottomHidden.contains(","))
        assertFalse(bottomHidden.contains("."))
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
