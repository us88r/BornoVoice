package com.offlinevoice.core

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
    fun audioBufferProcessorNormalizesPcm16AndTrimsSilence() {
        val pcm = shortArrayOf(0, 16384, -16384, 32767)
        val floats = AudioBufferProcessor.pcm16ToFloat32(pcm)
        assertEquals(0f, floats[0], 0.001f)
        assertEquals(0.5f, floats[1], 0.001f)
        assertEquals(-0.5f, floats[2], 0.001f)

        val padded = FloatArray(16000) { idx ->
            if (idx in 6000..9000) 0.25f else 0f
        }
        val trimmed = AudioBufferProcessor.prepareForWhisper(padded)
        assertTrue(trimmed.size < padded.size)
        assertTrue(trimmed.isNotEmpty())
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
}
