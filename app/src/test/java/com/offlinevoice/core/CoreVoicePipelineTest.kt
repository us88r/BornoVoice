package com.offlinevoice.core

import com.offlinevoice.android.data.BornoVoiceDataBackupManager
import com.offlinevoice.core.keyboard.AddCustomWordResult
import com.offlinevoice.core.keyboard.BornoVoiceBackupPayload
import com.offlinevoice.core.keyboard.ClipboardBackupData
import com.offlinevoice.core.keyboard.ClipboardItem
import com.offlinevoice.core.keyboard.CustomWordPolicy
import com.offlinevoice.core.keyboard.DataFolderBackupCodecs
import com.offlinevoice.core.keyboard.EmojiCatalog
import com.offlinevoice.core.keyboard.EmojiSkinTone
import com.offlinevoice.core.keyboard.KeyAction
import com.offlinevoice.core.keyboard.KeyboardBackupCodec
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardLayer
import com.offlinevoice.core.keyboard.KeyboardLayoutProvider
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeyboardThemeCatalog
import com.offlinevoice.core.keyboard.KeypressSoundCatalog
import com.offlinevoice.core.keyboard.KeypressSoundCategory
import com.offlinevoice.core.keyboard.OneHandedMode
import com.offlinevoice.core.keyboard.OfflineTranslationGlossary
import com.offlinevoice.core.keyboard.OtpDetector
import com.offlinevoice.core.keyboard.OutputScriptStyle
import com.offlinevoice.core.keyboard.PhoneticEngine
import com.offlinevoice.core.keyboard.SmartBackspacePolicy
import com.offlinevoice.core.keyboard.SmartEnterAction
import com.offlinevoice.core.keyboard.SmartSuggestionReplacer
import com.offlinevoice.core.keyboard.SuggestionCaseMode
import com.offlinevoice.core.keyboard.SuggestionsBackupData
import com.offlinevoice.core.keyboard.TextPredictionEngine
import com.offlinevoice.core.keyboard.ThemeCategory
import com.offlinevoice.core.keyboard.TranslationLanguageCatalog
import com.offlinevoice.core.keyboard.TransliterationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreVoicePipelineTest {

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
            val expectedWithNumberRow = if (lang == KeyboardLanguageId.BN_PROBHAT) 7 else 5
            assertEquals("Unexpected row count with number row for $lang", expectedWithNumberRow, rows.size)
            val shiftedRows = KeyboardLayoutProvider.buildRows(lang, KeyboardLayer.SHIFT, showNumberRow = false)
            val expectedWithoutNumberRow = if (lang == KeyboardLanguageId.BN_PROBHAT) 6 else 4
            assertEquals("Unexpected row count without number row for $lang", expectedWithoutNumberRow, shiftedRows.size)
        }
    }

    @Test
    fun emojiCatalogSupportsSearchAndCurrencies() {
        assertTrue(EmojiCatalog.search("taka").any { it.glyph == "৳" })
        assertTrue(EmojiCatalog.search("bangladesh").any { it.glyph == "🇧🇩" })
        assertTrue(EmojiCatalog.search("kaomoji").isNotEmpty())
    }

    @Test
    fun textPredictionEngineSupportsEnglishAndBanglaPredictionsAndCorrections() {
        // English typo auto-correction
        val enCorrection = TextPredictionEngine.predict(
            currentWord = "becuase",
            previousWord = "",
            language = KeyboardLanguageId.EN_QWERTY
        )
        assertTrue(enCorrection.isNotEmpty())
        assertEquals("because", enCorrection.first().text)
        assertTrue(enCorrection.first().isAutoCorrection)

        // English next-word prediction
        val enNext = TextPredictionEngine.predict(
            currentWord = "",
            previousWord = "good",
            language = KeyboardLanguageId.EN_QWERTY
        )
        assertTrue(enNext.any { it.text == "morning" })

        // Bengali next-word prediction
        val bnNext = TextPredictionEngine.predict(
            currentWord = "",
            previousWord = "কেমন",
            language = KeyboardLanguageId.BN_PROBHAT
        )
        assertTrue(bnNext.any { it.text == "আছেন" })

        // Custom user dictionary ranks learned words first
        val customMatches = TextPredictionEngine.predict(
            currentWord = "borno",
            previousWord = "",
            language = KeyboardLanguageId.EN_QWERTY,
            customDictionary = mapOf("bornovoice" to 12)
        )
        assertEquals("bornovoice", customMatches.first().text)
    }

    @Test
    fun backupCodecRoundTripsSettingsDictionaryAndClipboardJson() {
        val original = BornoVoiceBackupPayload(
            version = 1,
            exportedAtMs = 1734100000000L,
            settings = KeyboardSettings(
                showNumberRow = true,
                showCommaKey = false,
                showPeriodKey = true,
                longPressForSymbols = true,
                showSuggestionStrip = false,
                keyboardHeightDp = 296,
                customRowHeightDp = 58,
                customWidthFraction = 0.82f,
                oneHandedMode = OneHandedMode.OFF,
                isFloatingMode = true,
                floatingWidthFraction = 0.82f,
                floatingOffsetXDp = -24,
                floatingBottomLiftDp = 72,
                activeLanguage = KeyboardLanguageId.BN_AVRO
            ),
            customDictionary = mapOf(
                "BornoVoice" to 9,
                "বাংলাদেশ" to 15
            ),
            clipboardHistory = listOf(
                ClipboardItem(id = "c1", text = "Hello \"Dhaka\"\nLine 2", timestampMs = 1000L, isPinned = true),
                ClipboardItem(id = "c2", text = "আমি ভালো আছি।", timestampMs = 900L, isPinned = false)
            ),
            recentEmojis = listOf("😊", "🇧🇩"),
            skinTone = EmojiSkinTone.MEDIUM
        )

        val json = KeyboardBackupCodec.encode(original)
        assertTrue(json.contains("\"keyboardHeightDp\": 296"))
        assertTrue(json.contains("\"keyboardWidthFraction\": 0.82"))
        val restored = KeyboardBackupCodec.decode(json)

        assertEquals(original.settings.showCommaKey, restored.settings.showCommaKey)
        assertEquals(original.settings.showSuggestionStrip, restored.settings.showSuggestionStrip)
        assertEquals(original.settings.keyboardHeightDp, restored.settings.keyboardHeightDp)
        assertEquals(original.settings.customRowHeightDp, restored.settings.customRowHeightDp)
        assertEquals(original.settings.keyboardWidthFraction, restored.settings.keyboardWidthFraction, 0.001f)
        assertEquals(original.settings.customWidthFraction, restored.settings.customWidthFraction, 0.001f)
        assertEquals(original.settings.isFloatingMode, restored.settings.isFloatingMode)
        assertEquals(original.settings.floatingOffsetXDp, restored.settings.floatingOffsetXDp)
        assertEquals(original.settings.floatingBottomLiftDp, restored.settings.floatingBottomLiftDp)
        assertTrue(restored.settings.hasCustomPlacement)
        assertTrue(restored.settings.hasCustomResizeOrMove)
        assertEquals(original.settings.activeLanguage, restored.settings.activeLanguage)
        assertEquals(original.customDictionary, restored.customDictionary)
        assertEquals(original.clipboardHistory, restored.clipboardHistory)
        assertEquals(original.recentEmojis, restored.recentEmojis)
        assertEquals(original.skinTone, restored.skinTone)
    }

    @Test
    fun defaultKeyboardSettingsMatchExactFreshInstallSpec() {
        val defaults = KeyboardSettings()
        assertTrue(defaults.showNumberRow)
        assertTrue(defaults.showCommaKey)
        assertTrue(defaults.showPeriodKey)
        assertTrue(defaults.longPressForSymbols)
        assertTrue(defaults.showSuggestionStrip)
        assertFalse(defaults.keypressSoundEnabled)
        assertEquals(0.5f, defaults.keypressSoundVolume, 0.0001f)
        assertTrue(defaults.hapticEnabled)
        assertEquals(0.6f, defaults.hapticIntensity, 0.0001f)
        assertTrue(defaults.keyPopupEnabled)
        assertFalse(defaults.allCapsLock)
        assertFalse(defaults.autoCapitalization)
        assertTrue(defaults.doubleSpacePeriod)
        assertEquals(280, defaults.longPressDelayMs)
        assertTrue(defaults.swipeDeleteEnabled)
        assertTrue(defaults.spacebarCursorControl)
        assertEquals("NORMAL", defaults.heightPreset.name)
        assertEquals(339, defaults.keyboardHeightDp)
        assertEquals(49, defaults.customRowHeightDp)
        assertEquals(1.0f, defaults.keyboardWidthFraction, 0.0001f)
        assertEquals(1.0f, defaults.customWidthFraction, 0.0001f)
        assertEquals(OneHandedMode.OFF, defaults.oneHandedMode)
        assertTrue(defaults.isFloatingMode)
        assertEquals(1.0f, defaults.floatingWidthFraction, 0.0001f)
        assertEquals(0, defaults.floatingOffsetXDp)
        assertEquals(31, defaults.floatingBottomLiftDp)
        assertEquals(
            listOf(
                KeyboardLanguageId.EN_QWERTY,
                KeyboardLanguageId.BN_PROBHAT,
                KeyboardLanguageId.BN_AVRO
            ),
            defaults.enabledLanguages
        )
        assertEquals(KeyboardLanguageId.EN_QWERTY, defaults.activeLanguage)
        assertEquals("solid_amoled_black", defaults.selectedThemeId)
        assertTrue(defaults.keyDesign.showKeyBorders)
        assertEquals("ROUNDED", defaults.keyDesign.cornerStyle.name)
        assertEquals(8.0f, defaults.keyDesign.cornerRadiusDp, 0.0001f)
        assertTrue(defaults.keyDesign.showKeyShadow)
        assertEquals(0.0f, defaults.keyDesign.backgroundBlurRadius, 0.0001f)
        assertEquals(0.45f, defaults.keyDesign.backgroundDimOpacity, 0.0001f)
        assertTrue(defaults.hasCustomPlacement)
        assertFalse(defaults.hasCustomResizeOrMove)
    }

    @Test
    fun clipboardFolderBackupCodecRoundTripsUnlimitedPinnedItems() {
        val pinnedItems = (1..75).map { idx ->
            ClipboardItem(
                id = "pin_$idx",
                text = "Pinned note #$idx — বাংলা \"quote\"\nline2",
                timestampMs = 1_734_100_000_000L + idx,
                isPinned = true
            )
        }
        val unpinnedItem = ClipboardItem(
            id = "recent_1",
            text = "Recent unpinned clip",
            timestampMs = 1_734_100_001_000L,
            isPinned = false
        )
        val original = ClipboardBackupData(
            version = 1,
            savedAtMs = 1_734_100_002_000L,
            items = pinnedItems + unpinnedItem
        )

        val json = DataFolderBackupCodecs.encodeClipboard(original)
        val restored = DataFolderBackupCodecs.decodeClipboard(json)

        assertEquals(76, restored.items.size)
        assertEquals(75, restored.items.count { it.isPinned })
        assertEquals(original.items, restored.items)
    }

    @Test
    fun suggestionsFolderBackupCodecAndBlockedWordsWorkTogether() {
        val original = SuggestionsBackupData(
            version = 1,
            savedAtMs = 1_734_100_003_000L,
            words = linkedMapOf(
                "BornoVoice" to 18,
                "বাংলাদেশ" to 25,
                "customphrase" to 4
            ),
            deletedWords = setOf("morning", "আছেন")
        )

        val json = DataFolderBackupCodecs.encodeSuggestions(original)
        val restored = DataFolderBackupCodecs.decodeSuggestions(json)

        assertEquals(original.words, restored.words)
        assertEquals(original.deletedWords, restored.deletedWords)

        // Deleted English next-word must not reappear in suggestions
        val enNext = TextPredictionEngine.predict(
            currentWord = "",
            previousWord = "good",
            language = KeyboardLanguageId.EN_QWERTY,
            customDictionary = restored.words,
            blockedWords = restored.deletedWords
        )
        assertFalse(enNext.any { it.text.equals("morning", ignoreCase = true) })

        // Deleted Bengali next-word must not reappear in suggestions
        val bnNext = TextPredictionEngine.predict(
            currentWord = "",
            previousWord = "কেমন",
            language = KeyboardLanguageId.BN_PROBHAT,
            customDictionary = restored.words,
            blockedWords = restored.deletedWords
        )
        assertFalse(bnNext.any { it.text == "আছেন" })
    }

    @Test
    fun universalPrefixTrieMatchesNumbersDatesSymbolsAndBengali() {
        val customDict = mapOf(
            "7712345678" to 6,
            "1998-05-14" to 4,
            "@gmail.com" to 8,
            "#urgent" to 5,
            "বাংলাদেশ" to 10
        )
        val savedClips = listOf("7799887766", "+8801712345678")

        // Typing "77" matches saved phone numbers from both dictionary and clipboard snippets
        val phoneMatches = TextPredictionEngine.predict(
            currentWord = "77",
            previousWord = "call",
            language = KeyboardLanguageId.EN_QWERTY,
            customDictionary = customDict,
            savedSnippets = savedClips
        )
        assertTrue(phoneMatches.any { it.text == "7712345678" })
        assertTrue(phoneMatches.any { it.text == "7799887766" })

        // Typing "1998" matches saved date of birth
        val dateMatches = TextPredictionEngine.predict(
            currentWord = "1998",
            previousWord = "",
            language = KeyboardLanguageId.EN_QWERTY,
            customDictionary = customDict
        )
        assertEquals("1998-05-14", dateMatches.first().text)

        // Typing "@" or "#" matches saved symbol tokens
        val emailMatches = TextPredictionEngine.predict(
            currentWord = "@g",
            previousWord = "",
            language = KeyboardLanguageId.EN_QWERTY,
            customDictionary = customDict
        )
        assertEquals("@gmail.com", emailMatches.first().text)

        val tagMatches = TextPredictionEngine.predict(
            currentWord = "#u",
            previousWord = "",
            language = KeyboardLanguageId.EN_QWERTY,
            customDictionary = customDict
        )
        assertEquals("#urgent", tagMatches.first().text)

        // Typing Bengali prefix matches Bengali dictionary & lexicon
        val bnMatches = TextPredictionEngine.predict(
            currentWord = "বাং",
            previousWord = "",
            language = KeyboardLanguageId.BN_PROBHAT,
            customDictionary = customDict
        )
        assertTrue(bnMatches.any { it.text == "বাংলাদেশ" })
    }

    @Test
    fun dynamicCaseMatchingTransformsSuggestionsToActiveKeyboardState() {
        val dict = mapOf("BornoVoice" to 12, "DHAKA" to 9, "7712345678" to 7, "বাংলাদেশ" to 15)

        val lower = TextPredictionEngine.predict(
            currentWord = "bo",
            previousWord = "",
            language = KeyboardLanguageId.EN_QWERTY,
            customDictionary = dict,
            caseMode = SuggestionCaseMode.LOWERCASE
        )
        assertEquals("bornovoice", lower.first().text)

        val title = TextPredictionEngine.predict(
            currentWord = "dh",
            previousWord = "",
            language = KeyboardLanguageId.EN_QWERTY,
            customDictionary = dict,
            caseMode = SuggestionCaseMode.TITLE_CASE
        )
        assertEquals("Dhaka", title.first().text)

        val allCaps = TextPredictionEngine.predict(
            currentWord = "bo",
            previousWord = "",
            language = KeyboardLanguageId.EN_QWERTY,
            customDictionary = dict,
            caseMode = SuggestionCaseMode.ALL_CAPS
        )
        assertEquals("BORNOVOICE", allCaps.first().text)

        // Numbers and Bengali remain intact across all case modes
        assertEquals("7712345678", TextPredictionEngine.applyDynamicCase("7712345678", SuggestionCaseMode.ALL_CAPS))
        assertEquals("বাংলাদেশ", TextPredictionEngine.applyDynamicCase("বাংলাদেশ", SuggestionCaseMode.TITLE_CASE))
    }

    @Test
    fun keypressSoundCatalogHas100DistinctSynthesizableStyles() {
        val styles = KeypressSoundCatalog.allStyles
        assertEquals(100, styles.size)
        assertEquals(100, styles.map { it.id }.distinct().size)
        assertEquals((1..100).toList(), styles.map { it.index })

        KeypressSoundCategory.entries.forEach { category ->
            assertEquals("Category $category should have 10 styles", 10, KeypressSoundCatalog.byCategory(category).size)
        }

        // Verify every single one of the 100 profiles synthesizes a valid, audible 44.1 kHz PCM & WAV file
        assertEquals(44100, KeypressSoundCatalog.SAMPLE_RATE_HZ)
        styles.forEach { profile ->
            val pcm = KeypressSoundCatalog.synthesizePcm16(profile)
            assertTrue("Short PCM for ${profile.id}", pcm.size >= 3300)
            assertTrue("Silent PCM for ${profile.id}", pcm.any { kotlin.math.abs(it.toInt()) > 10000 })
            val wav = KeypressSoundCatalog.encodeWavBytes(pcm)
            assertEquals('R'.code.toByte(), wav[0])
            assertEquals('I'.code.toByte(), wav[1])
            assertEquals('F'.code.toByte(), wav[2])
            assertEquals('F'.code.toByte(), wav[3])
            assertEquals('W'.code.toByte(), wav[8])
            assertEquals('A'.code.toByte(), wav[9])
            assertEquals('V'.code.toByte(), wav[10])
            assertEquals('E'.code.toByte(), wav[11])
            assertEquals(44 + pcm.size * 2, wav.size)
        }
    }

    @Test
    fun transliterationEngineConvertsNativeScriptsToPhoneticEnglish() {
        val banglish = TransliterationEngine.toPhoneticRomanized("আমি ভালো আছি।", "bn")
        assertTrue("Expected Banglish output, got: $banglish", banglish.contains("ami") && banglish.contains("bhalo"))

        val hinglish = TransliterationEngine.toPhoneticRomanized("नमस्ते भारत", "hi")
        assertTrue("Expected Hinglish output, got: $hinglish", hinglish.contains("namaste") && hinglish.contains("bharat"))

        val romaji = TransliterationEngine.toPhoneticRomanized("こんにちは", "ja")
        assertEquals("konnichiha", romaji)

        val russian = TransliterationEngine.toPhoneticRomanized("Привет", "ru")
        assertEquals("Privet", russian)

        val korean = TransliterationEngine.toPhoneticRomanized("안녕", "ko")
        assertEquals("annyeong", korean)

        val arabizi = TransliterationEngine.toPhoneticRomanized("مرحبا", "ar")
        assertTrue("Expected Arabizi Latin characters, got: $arabizi", arabizi.all { it.code < 128 })

        // Native style keeps original text intact
        assertEquals(
            "नमस्ते",
            TransliterationEngine.formatOutputForScript("नमस्ते", "hi", OutputScriptStyle.NATIVE)
        )
        assertEquals("bn", TransliterationEngine.detectScriptLanguageHint("আমি বাংলায় কথা বলি"))
        assertEquals("hi", TransliterationEngine.detectScriptLanguageHint("मैं हिंदी बोलता हूँ"))
    }

    @Test
    fun autoDetectPostProcessorAndLanguageCatalogBehaveConsistently() {
        assertEquals(
            "আমি বাড়ি যাচ্ছি।",
            TextPostProcessor.format("আমি বাড়ি যাচ্ছি", VoiceMode.AUTO_DETECT, autoPunctuation = true)
        )
        assertEquals(
            "How are you?",
            TextPostProcessor.format("how are you", VoiceMode.AUTO_DETECT, autoPunctuation = true)
        )
        assertEquals("auto", TranslationLanguageCatalog.voiceTargetOptions.first().code)
        assertTrue(TranslationLanguageCatalog.supportedLanguages.any { it.code == "bn" && it.romanizedLabel == "Banglish" })
        assertTrue(TranslationLanguageCatalog.supportedLanguages.any { it.code == "hi" && it.romanizedLabel == "Hinglish" })
        assertFalse(TranslationLanguageCatalog.translateTargetOptions.any { it.code == "auto" })
    }

    @Test
    fun otpDetectorClassifiesFieldsAndExtractsVerificationCodesAccurately() {
        // OTP field detection via autofillHints, hintText, and number-password inputType
        assertTrue(
            OtpDetector.isOtpField(
                inputType = OtpDetector.TYPE_CLASS_NUMBER,
                autofillHints = listOf("smsOTPCode")
            )
        )
        assertTrue(
            OtpDetector.isOtpField(
                inputType = OtpDetector.TYPE_CLASS_NUMBER or OtpDetector.TYPE_NUMBER_VARIATION_PASSWORD
            )
        )
        assertTrue(
            OtpDetector.isOtpField(
                inputType = OtpDetector.TYPE_CLASS_TEXT,
                hintText = "Enter 6-digit verification code"
            )
        )
        assertTrue(
            OtpDetector.isOtpField(
                inputType = OtpDetector.TYPE_CLASS_TEXT,
                labelText = "আপনার ওটিপি কোড দিন"
            )
        )
        assertFalse(
            OtpDetector.isOtpField(
                inputType = OtpDetector.TYPE_CLASS_TEXT,
                hintText = "Write a message"
            )
        )

        // Code extraction from real-world SMS & clipboard strings
        assertEquals("482916", OtpDetector.extractOtpCode("G-482916 is your Google verification code."))
        assertEquals(
            "739104",
            OtpDetector.extractOtpCode("Your OTP is 739104 valid for 5 mins. Helpline: 16247")
        )
        assertEquals(
            "558291",
            OtpDetector.extractOtpCode("আপনার ওটিপি কোড ৫৫৮২৯১। কারো সাথে শেয়ার করবেন না।")
        )
        assertEquals(
            "849201",
            OtpDetector.extractOtpCode("849201", requireContextKeyword = false)
        )
        assertEquals(
            "A7K9P2",
            OtpDetector.extractOtpCode("Your security code is A7K9P2 for login.")
        )
        // Rejects phone numbers and non-OTP currency/year strings
        assertNull(OtpDetector.extractOtpCode("Call me at +8801712345678 tomorrow"))
        assertNull(OtpDetector.extractOtpCode("Paid Rs. 1500 in 2025"))
    }

    @Test
    fun smartEnterActionResolvesDynamicImeActionsAndMultilineRules() {
        val go = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_GO,
            inputType = OtpDetector.TYPE_CLASS_TEXT
        )
        assertEquals(SmartEnterAction.GO, go.action)
        assertTrue(go.shouldSubmitAction)
        assertEquals(SmartEnterAction.IME_ACTION_GO, go.imeActionId)

        val search = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_SEARCH,
            inputType = OtpDetector.TYPE_CLASS_TEXT
        )
        assertEquals(SmartEnterAction.SEARCH, search.action)
        assertTrue(search.shouldSubmitAction)

        val send = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_SEND,
            inputType = OtpDetector.TYPE_CLASS_TEXT
        )
        assertEquals(SmartEnterAction.SEND, send.action)
        assertTrue(send.shouldSubmitAction)

        val next = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_NEXT,
            inputType = OtpDetector.TYPE_CLASS_TEXT
        )
        assertEquals(SmartEnterAction.NEXT, next.action)
        assertTrue(next.shouldSubmitAction)

        val done = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_DONE,
            inputType = OtpDetector.TYPE_CLASS_NUMBER
        )
        assertEquals(SmartEnterAction.DONE, done.action)
        assertTrue(done.shouldSubmitAction)

        // Multi-line fields and IME_FLAG_NO_ENTER_ACTION must insert a newline
        val multiLine = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_SEND,
            inputType = OtpDetector.TYPE_CLASS_TEXT or SmartEnterAction.TYPE_TEXT_FLAG_MULTI_LINE
        )
        assertEquals(SmartEnterAction.NEWLINE, multiLine.action)
        assertFalse(multiLine.shouldSubmitAction)

        val noEnterAction = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_DONE or SmartEnterAction.IME_FLAG_NO_ENTER_ACTION,
            inputType = OtpDetector.TYPE_CLASS_TEXT
        )
        assertEquals(SmartEnterAction.NEWLINE, noEnterAction.action)
        assertFalse(noEnterAction.shouldSubmitAction)
    }

    @Test
    fun numberPadLayoutAndAutomaticModeSwitchingWorkForAllFieldTypes() {
        val numberPadRows = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.BN_PROBHAT,
            layer = KeyboardLayer.NUMBER_PAD,
            showNumberRow = true
        )
        assertEquals(4, numberPadRows.size)
        val allLabels = numberPadRows.flatten().map { it.label }
        for (digit in listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9")) {
            assertTrue("Number Pad must contain $digit", allLabels.contains(digit))
        }
        assertTrue(allLabels.contains("⌫"))
        assertTrue(allLabels.contains("↵"))

        // Numeric, phone, number-password, datetime, and OTP/PIN/mobile fields trigger Number Pad
        assertTrue(OtpDetector.shouldUseNumberPad(OtpDetector.TYPE_CLASS_NUMBER))
        assertTrue(OtpDetector.shouldUseNumberPad(OtpDetector.TYPE_CLASS_PHONE))
        assertTrue(OtpDetector.shouldUseNumberPad(OtpDetector.TYPE_CLASS_NUMBER or OtpDetector.TYPE_NUMBER_VARIATION_PASSWORD))
        assertTrue(OtpDetector.shouldUseNumberPad(OtpDetector.TYPE_CLASS_DATETIME))
        assertTrue(
            OtpDetector.shouldUseNumberPad(
                inputType = OtpDetector.TYPE_CLASS_TEXT,
                autofillHints = listOf("oneTimeCode")
            )
        )
        assertTrue(
            OtpDetector.shouldUseNumberPad(
                inputType = OtpDetector.TYPE_CLASS_TEXT,
                hintText = "Enter Mobile Number"
            )
        )
        assertTrue(
            OtpDetector.shouldUseNumberPad(
                inputType = OtpDetector.TYPE_CLASS_TEXT,
                hintText = "Enter 6-digit OTP"
            )
        )

        // Normal text, text passwords, and multiline inputs switch back to Standard Text Mode
        assertFalse(OtpDetector.shouldUseNumberPad(OtpDetector.TYPE_CLASS_TEXT))
        assertFalse(
            OtpDetector.shouldUseNumberPad(
                inputType = OtpDetector.TYPE_CLASS_TEXT or OtpDetector.TYPE_TEXT_VARIATION_PASSWORD,
                hintText = "Password"
            )
        )
        assertFalse(
            OtpDetector.shouldUseNumberPad(
                inputType = OtpDetector.TYPE_CLASS_TEXT or OtpDetector.TYPE_TEXT_FLAG_MULTI_LINE,
                hintText = "Verification notes"
            )
        )
        assertFalse(
            OtpDetector.shouldUseNumberPad(
                inputType = OtpDetector.TYPE_CLASS_TEXT,
                hintText = "Search or type URL"
            )
        )
    }

    @Test
    fun multiBoxDigitExtractionAndBackupPathsSupportOtpAadhaarAndLocalStorage() {
        // Multi-box OTPs (4, 6, 8 digits), grouped Aadhaar (12 digits), and Indic numerals
        assertEquals("482916", OtpDetector.extractMultiBoxDigits("482916"))
        assertEquals("123456789012", OtpDetector.extractMultiBoxDigits("1234 5678 9012"))
        assertEquals("123456789012", OtpDetector.extractMultiBoxDigits("1234-5678-9012"))
        assertEquals("482916", OtpDetector.extractMultiBoxDigits("482 916"))
        assertEquals("558291", OtpDetector.extractMultiBoxDigits("৫৫৮২৯১"))
        assertEquals("482916", OtpDetector.extractMultiBoxDigits("G-482916"))
        assertEquals(
            "739104",
            OtpDetector.extractMultiBoxDigits(
                "Your OTP is 739104 valid for 5 mins",
                allowFullSentenceOtp = true
            )
        )
        assertNull(
            OtpDetector.extractMultiBoxDigits(
                "Your OTP is 739104 valid for 5 mins",
                allowFullSentenceOtp = false
            )
        )
        assertNull(
            OtpDetector.extractMultiBoxDigits(
                "2025-12-17",
                allowFullSentenceOtp = false
            )
        )
        assertEquals(
            "20251217",
            OtpDetector.extractMultiBoxDigits(
                "2025-12-17",
                allowFullSentenceOtp = true
            )
        )
        assertNull(OtpDetector.extractMultiBoxDigits("Hello world", allowFullSentenceOtp = true))

        // Verify /storage/emulated/0/BornoVoice JSON backup path structure and 5-minute interval
        assertEquals("BornoVoice", BornoVoiceDataBackupManager.ROOT_FOLDER_NAME)
        assertEquals("Clipboard", BornoVoiceDataBackupManager.CLIPBOARD_SUBDIR)
        assertEquals("Suggestion", BornoVoiceDataBackupManager.SUGGESTION_SUBDIR)
        assertEquals("clipboard.json", BornoVoiceDataBackupManager.CLIPBOARD_FILE_NAME)
        assertEquals("suggestion.json", BornoVoiceDataBackupManager.SUGGESTION_FILE_NAME)
        assertEquals(300_000L, BornoVoiceDataBackupManager.AUTO_SAVE_INTERVAL_MS)
    }

    @Test
    fun otpFieldsRejectNonOtpInputsAndNonOtpCodesAreIgnored() {
        // Captcha, Aadhaar, mobile, and postal fields must never be treated as OTP fields
        assertFalse(OtpDetector.isOtpField(OtpDetector.TYPE_CLASS_TEXT, hintText = "Enter captcha"))
        assertFalse(OtpDetector.isOtpField(OtpDetector.TYPE_CLASS_TEXT, hintText = "Enter security code"))
        assertFalse(OtpDetector.isOtpField(OtpDetector.TYPE_CLASS_NUMBER, hintText = "Aadhaar number"))
        assertFalse(OtpDetector.isOtpField(OtpDetector.TYPE_CLASS_NUMBER, hintText = "Mobile number"))
        assertFalse(OtpDetector.isOtpField(OtpDetector.TYPE_CLASS_NUMBER, hintText = "Postal code"))

        // Non-OTP contextual numbers must be ignored by extractOtpCode
        assertNull(OtpDetector.extractOtpCode("Your PIN code is 110001 for delivery."))
        assertNull(OtpDetector.extractOtpCode("Request failed with error code 404."))
        assertNull(OtpDetector.extractOtpCode("Branch IFSC code 500032 updated."))
        assertNull(OtpDetector.extractOtpCode("Captcha code is 847291."))
        assertNull(OtpDetector.extractOtpCode("Ref code 987654 confirmed."))
    }

    @Test
    fun smartEnterActionUsesRawEnterKeyForTermuxAndTerminalApps() {
        val termux = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_DONE,
            inputType = OtpDetector.TYPE_CLASS_TEXT,
            packageName = "com.termux"
        )
        assertFalse(termux.shouldSubmitAction)
        assertTrue(termux.preferRawEnterKey)

        val typeNull = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_UNSPECIFIED,
            inputType = SmartEnterAction.TYPE_NULL
        )
        assertFalse(typeNull.shouldSubmitAction)
        assertTrue(typeNull.preferRawEnterKey)

        val noneAction = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_NONE,
            inputType = OtpDetector.TYPE_CLASS_TEXT
        )
        assertFalse(noneAction.shouldSubmitAction)
        assertTrue(noneAction.preferRawEnterKey)

        val unspecified = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_UNSPECIFIED,
            inputType = OtpDetector.TYPE_CLASS_TEXT
        )
        assertFalse(unspecified.shouldSubmitAction)
        assertTrue(unspecified.preferRawEnterKey)

        val go = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_GO,
            inputType = OtpDetector.TYPE_CLASS_TEXT,
            packageName = "com.android.chrome"
        )
        assertTrue(go.shouldSubmitAction)
        assertFalse(go.preferRawEnterKey)

        val search = SmartEnterAction.resolve(
            imeOptions = SmartEnterAction.IME_ACTION_SEARCH,
            inputType = OtpDetector.TYPE_CLASS_TEXT,
            packageName = "com.android.chrome"
        )
        assertTrue(search.shouldSubmitAction)
        assertFalse(search.preferRawEnterKey)
    }

    @Test
    fun smartBackspacePolicyTargetsBrowsersOtpPasswordsAndNumbers() {
        // Chrome / WebView / web-flagged inputs always require raw KEYCODE_DEL
        assertTrue(
            SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
                inputType = SmartBackspacePolicy.TYPE_CLASS_TEXT,
                packageName = "com.android.chrome",
                isOtpField = false
            )
        )
        assertTrue(
            SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
                inputType = SmartBackspacePolicy.TYPE_CLASS_TEXT or SmartBackspacePolicy.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
                packageName = "com.example.hostapp",
                isOtpField = false
            )
        )
        assertTrue(
            SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
                inputType = SmartBackspacePolicy.TYPE_CLASS_TEXT or SmartBackspacePolicy.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                packageName = "com.sec.android.app.sbrowser",
                isOtpField = false
            )
        )

        // Password, number, phone, OTP, and terminal inputs always require raw KEYCODE_DEL
        assertTrue(
            SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
                inputType = SmartBackspacePolicy.TYPE_CLASS_TEXT or SmartBackspacePolicy.TYPE_TEXT_VARIATION_PASSWORD,
                packageName = "com.example.app",
                isOtpField = false
            )
        )
        assertTrue(
            SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
                inputType = SmartBackspacePolicy.TYPE_CLASS_NUMBER,
                packageName = "com.example.app",
                isOtpField = false
            )
        )
        assertTrue(
            SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
                inputType = SmartBackspacePolicy.TYPE_CLASS_PHONE,
                packageName = "com.example.app",
                isOtpField = false
            )
        )
        assertTrue(
            SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
                inputType = SmartBackspacePolicy.TYPE_CLASS_TEXT,
                packageName = "com.example.app",
                isOtpField = true
            )
        )
        assertTrue(
            SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
                inputType = SmartBackspacePolicy.TYPE_NULL,
                packageName = "com.termux",
                isOtpField = false
            )
        )

        // Normal native text field uses verified deleteSurroundingText + KEYCODE_DEL fallback
        assertFalse(
            SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
                inputType = SmartBackspacePolicy.TYPE_CLASS_TEXT,
                packageName = "com.whatsapp",
                isOtpField = false
            )
        )
    }

    @Test
    fun backupOverwriteGuardProtectsExistingJsonFromEmptyOrStaleWrites() {
        // Fresh install empty state must NEVER write empty skeleton or wipe existing backup
        assertFalse(DataFolderBackupCodecs.shouldWriteBackup(newItemCount = 0, existingItemCount = 0))
        assertFalse(DataFolderBackupCodecs.shouldWriteBackup(newItemCount = 0, existingItemCount = 42))
        assertFalse(
            DataFolderBackupCodecs.shouldWriteBackup(
                newItemCount = 0,
                existingItemCount = 42,
                allowShrink = true,
                allowCreateEmpty = true
            )
        )

        // Background auto-save / reinstall sync must NOT shrink a richer existing backup
        assertFalse(
            DataFolderBackupCodecs.shouldWriteBackup(
                newItemCount = 3,
                existingItemCount = 42,
                allowShrink = false
            )
        )

        // Adding new items or matching count is allowed
        assertTrue(DataFolderBackupCodecs.shouldWriteBackup(newItemCount = 42, existingItemCount = 42))
        assertTrue(DataFolderBackupCodecs.shouldWriteBackup(newItemCount = 45, existingItemCount = 42))

        // Explicit user save / delete (non-empty) is allowed to shrink
        assertTrue(
            DataFolderBackupCodecs.shouldWriteBackup(
                newItemCount = 41,
                existingItemCount = 42,
                allowShrink = true
            )
        )
    }

    @Test
    fun dataFolderCodecsStripUtf8BomAndRoundTripClipboardAndSuggestions() {
        val clipPayload = ClipboardBackupData(
            version = 1,
            savedAtMs = 1735000000000L,
            items = listOf(
                ClipboardItem(id = "p1", text = "Pinned বাংলা note", timestampMs = 100L, isPinned = true),
                ClipboardItem(id = "u1", text = "Recent item", timestampMs = 200L, isPinned = false)
            )
        )
        val bomClipJson = "\uFEFF" + DataFolderBackupCodecs.encodeClipboard(clipPayload)
        val decodedClips = DataFolderBackupCodecs.decodeClipboard(bomClipJson)
        assertEquals(2, decodedClips.items.size)
        assertEquals("Pinned বাংলা note", decodedClips.items.first().text)
        assertTrue(decodedClips.items.first().isPinned)

        val sugPayload = SuggestionsBackupData(
            version = 1,
            savedAtMs = 1735000000000L,
            words = mapOf("BornoVoice" to 12, "বাংলাদেশ" to 8),
            deletedWords = setOf("typo")
        )
        val bomSugJson = "\uFEFF" + DataFolderBackupCodecs.encodeSuggestions(sugPayload)
        val decodedSug = DataFolderBackupCodecs.decodeSuggestions(bomSugJson)
        assertEquals(2, decodedSug.words.size)
        assertEquals(12, decodedSug.words["BornoVoice"])
        assertEquals(setOf("typo"), decodedSug.deletedWords)
    }

    @Test
    fun customWordPolicyBlocksDuplicatesWithoutIncrementingTotalCount() {
        val existing = linkedMapOf(
            "BornoVoice" to 5,
            "Good morning" to 3,
            "বাংলাদেশ" to 8
        )

        // Case-insensitive exact duplicate blocked; total count remains 3
        val ciDup = CustomWordPolicy.evaluateAdd(existing, "bornovoice", caseSensitive = false)
        assertTrue(ciDup is AddCustomWordResult.Duplicate)
        assertEquals("BornoVoice", (ciDup as AddCustomWordResult.Duplicate).existingWord)
        assertEquals(5, ciDup.existingFrequency)
        assertEquals(3, ciDup.totalCount)

        // Punctuation & extra whitespace normalized before duplicate check
        val phraseDup = CustomWordPolicy.evaluateAdd(existing, "  \"good   morning!\" ", caseSensitive = false)
        assertTrue(phraseDup is AddCustomWordResult.Duplicate)
        assertEquals("Good morning", (phraseDup as AddCustomWordResult.Duplicate).existingWord)
        assertEquals(3, phraseDup.totalCount)

        // Unicode/Bengali duplicate blocked
        val bnDup = CustomWordPolicy.evaluateAdd(existing, "বাংলাদেশ।", caseSensitive = false)
        assertTrue(bnDup is AddCustomWordResult.Duplicate)
        assertEquals("বাংলাদেশ", (bnDup as AddCustomWordResult.Duplicate).existingWord)

        // Case-sensitive mode allows different casing, blocks exact match
        val csAllowed = CustomWordPolicy.evaluateAdd(existing, "bornovoice", caseSensitive = true)
        assertTrue(csAllowed is AddCustomWordResult.Added)
        assertEquals(4, (csAllowed as AddCustomWordResult.Added).totalCount)
        val csBlocked = CustomWordPolicy.evaluateAdd(existing, "BornoVoice", caseSensitive = true)
        assertTrue(csBlocked is AddCustomWordResult.Duplicate)

        // Brand-new custom phrase is allowed and increments total count to 4
        val added = CustomWordPolicy.evaluateAdd(existing, "Thank you", caseSensitive = false)
        assertTrue(added is AddCustomWordResult.Added)
        assertEquals("Thank you", (added as AddCustomWordResult.Added).word)
        assertEquals(4, added.totalCount)

        // Empty / oversized entries rejected
        assertTrue(CustomWordPolicy.evaluateAdd(existing, "   ") is AddCustomWordResult.Invalid)
        assertTrue(CustomWordPolicy.evaluateAdd(existing, "a".repeat(65)) is AddCustomWordResult.Invalid)

        // Deduplicate collapses existing case/whitespace duplicates and keeps highest frequency
        val deduped = CustomWordPolicy.deduplicate(
            mapOf("Hello" to 2, "hello" to 7, "Good  day" to 3, "good day" to 1)
        )
        assertEquals(2, deduped.size)
        assertEquals(7, deduped["Hello"])
        assertEquals(3, deduped["Good day"])
    }

    @Test
    fun gboardStyleBanglaLayoutAndDynamicMatraRowMatchSpec() {
        // Default state: 5 main rows + bottom action row (without number row)
        val defaultRows = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.BN_PROBHAT,
            layer = KeyboardLayer.NORMAL,
            showNumberRow = false
        )
        assertEquals(6, defaultRows.size)
        assertEquals(
            listOf("অ", "আ", "ই", "ঈ", "উ", "ঊ", "এ", "ঐ", "ও", "ঔ"),
            defaultRows[0].map { it.label }
        )
        assertEquals(
            listOf("ক", "খ", "গ", "ঘ", "ঙ", "চ", "ছ", "জ", "ঝ", "ঞ"),
            defaultRows[1].map { it.label }
        )
        assertEquals(
            listOf("ট", "ঠ", "ড", "ঢ", "ণ", "ত", "থ", "দ", "ধ", "ন"),
            defaultRows[2].map { it.label }
        )
        assertEquals(
            listOf("প", "ফ", "ব", "ভ", "ম", "য", "র", "ল", "শ", "ষ"),
            defaultRows[3].map { it.label }
        )
        assertEquals("ঋ", defaultRows[4][7].label)
        assertEquals("⌫", defaultRows[4][9].label)
        val diacriticAction = defaultRows[4][8].action as KeyAction.Text
        assertEquals("্", diacriticAction.output)
        assertTrue(diacriticAction.longPressOptions.containsAll(listOf("্", "ং", "ঃ", "ঁ", "্র", "্য")))

        // Bottom row: ?১২৩, comma/emoji, globe, বাংলা, dari, enter
        val bottomRow = defaultRows[5]
        assertEquals("?১২৩", bottomRow[0].label)
        assertTrue(bottomRow.any { it.label == "বাংলা" })
        assertTrue(bottomRow.any { it.label == "।" })

        // Dynamic matra state after tapping "ক"
        val matraRows = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.BN_PROBHAT,
            layer = KeyboardLayer.NORMAL,
            showNumberRow = false,
            activeBanglaConsonant = "ক"
        )
        assertEquals(
            listOf("ক", "কা", "কি", "কী", "কু", "কূ", "কে", "কৈ", "কো", "কৌ"),
            matraRows[0].map { it.label }
        )
        assertTrue(matraRows[0].all { it.action is KeyAction.BanglaMatra })
        assertEquals("কৃ", matraRows[4][7].label)
        assertEquals(KeyAction.BanglaMatra("ক", "ৃ"), matraRows[4][7].action)

        // Consonant helper accurately distinguishes consonants from vowels/modifiers
        assertTrue(KeyboardLayoutProvider.isBanglaConsonant("ক"))
        assertTrue(KeyboardLayoutProvider.isBanglaConsonant("ম"))
        assertTrue(KeyboardLayoutProvider.isBanglaConsonant("র"))
        assertTrue(KeyboardLayoutProvider.isBanglaConsonant("ড়"))
        assertFalse(KeyboardLayoutProvider.isBanglaConsonant("অ"))
        assertFalse(KeyboardLayoutProvider.isBanglaConsonant("্"))

        val maMatraRows = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.BN_PROBHAT,
            layer = KeyboardLayer.NORMAL,
            showNumberRow = false,
            activeBanglaConsonant = "ম"
        )
        assertEquals(
            listOf("ম", "মা", "মি", "মী", "মু", "মূ", "মে", "মৈ", "মো", "মৌ"),
            maMatraRows[0].map { it.label }
        )
        assertEquals("মৃ", maMatraRows[4][7].label)
        assertEquals(KeyAction.BanglaMatra("ম", "া"), maMatraRows[0][1].action)
    }

    @Test
    fun banglaPhoneticAndSuggestionsHandleNamesPlacesAndRawEnglishFirst() {
        assertEquals("আমি", PhoneticEngine.primaryConversion("Ami", KeyboardLanguageId.BN_AVRO))
        assertEquals("রফিকুল", PhoneticEngine.primaryConversion("rofikul", KeyboardLanguageId.BN_AVRO))
        assertEquals("গায়েন", PhoneticEngine.primaryConversion("gayen", KeyboardLanguageId.BN_AVRO))
        assertEquals("কোতুলপুর", PhoneticEngine.primaryConversion("kotulpur", KeyboardLanguageId.BN_AVRO))

        val preds = TextPredictionEngine.predict(
            currentWord = "Ami",
            previousWord = "",
            language = KeyboardLanguageId.BN_AVRO,
            maxResults = 16
        )
        assertTrue("Expected multiple Bangla phonetic suggestions", preds.size >= 2)
        assertEquals("Ami", preds[0].text)
        assertFalse(preds[0].isAutoCorrection)
        assertEquals("আমি", preds[1].text)
        assertTrue(preds[1].isAutoCorrection)
    }

    @Test
    fun translateVoiceSourceMappingAndPostProcessorRespectSourceLanguage() {
        val autoCfg = TranslationLanguageCatalog.resolveSpeechSource("auto")
        assertEquals(VoiceMode.AUTO_DETECT, autoCfg.voiceMode)
        assertNull(autoCfg.overrideLocaleTag)

        val bnCfg = TranslationLanguageCatalog.resolveSpeechSource("bn")
        assertEquals(VoiceMode.BANGLA_TRANSCRIBE, bnCfg.voiceMode)
        assertEquals("bn-BD", bnCfg.overrideLocaleTag)

        val enCfg = TranslationLanguageCatalog.resolveSpeechSource("en")
        assertEquals(VoiceMode.ENGLISH_TRANSLATE, enCfg.voiceMode)
        assertEquals("en-US", enCfg.overrideLocaleTag)

        val hiCfg = TranslationLanguageCatalog.resolveSpeechSource("hi")
        assertEquals(VoiceMode.AUTO_DETECT, hiCfg.voiceMode)
        assertEquals("hi-IN", hiCfg.overrideLocaleTag)

        val jaCfg = TranslationLanguageCatalog.resolveSpeechSource("ja")
        assertEquals(VoiceMode.AUTO_DETECT, jaCfg.voiceMode)
        assertEquals("ja-JP", jaCfg.overrideLocaleTag)

        // Non-English Latin languages keep native casing/particles without English "i" -> "I" override
        val italianFormatted = TextPostProcessor.format(
            rawText = "ciao i ragazzi sono qui",
            mode = VoiceMode.AUTO_DETECT,
            autoPunctuation = true,
            overrideLocaleTag = "it-IT"
        )
        assertEquals("ciao i ragazzi sono qui", italianFormatted)

        // Hindi override preserves clean Devanagari without forcing English period or Bangla dari
        val hindiFormatted = TextPostProcessor.format(
            rawText = "नमस्ते आप कैसे हैं",
            mode = VoiceMode.AUTO_DETECT,
            autoPunctuation = true,
            overrideLocaleTag = "hi-IN"
        )
        assertEquals("नमस्ते आप कैसे हैं", hindiFormatted)
    }

    @Test
    fun globeKeyRemovedAndSpacebarDisplaysActiveLanguageAcrossLayouts() {
        for (lang in KeyboardLanguageId.entries) {
            val rows = KeyboardLayoutProvider.buildRows(
                language = lang,
                layer = KeyboardLayer.NORMAL,
                showNumberRow = false
            )
            val bottomRow = rows.last()
            assertFalse(
                "Globe key should be removed for $lang",
                bottomRow.any { it.action is KeyAction.Globe || it.label == "🌐" }
            )
            val spaceKey = bottomRow.firstOrNull { it.action is KeyAction.Space }
            assertEquals("Spacebar should exist for $lang", true, spaceKey != null)
            assertTrue("Spacebar label should not be blank for $lang", spaceKey!!.label.isNotBlank())
        }
    }

    @Test
    fun shiftedUrduLayoutHasNoDuplicateTextKeys() {
        val shiftedRows = KeyboardLayoutProvider.buildRows(
            language = KeyboardLanguageId.URDU,
            layer = KeyboardLayer.SHIFT,
            showNumberRow = false
        )
        val letterLabels = shiftedRows.take(3).flatten()
            .filter { it.action is KeyAction.Text }
            .map { it.label }
        assertEquals(
            "Shifted Urdu letter rows should not have duplicate keys",
            letterLabels.size,
            letterLabels.distinct().size
        )
    }

    @Test
    fun phoneticMatraJoiningAndConjunctsWorkAcrossLanguages() {
        // Bangla Avro: ekti must join with i-kar as একটি, never এক্টি or একটই
        assertEquals("একটি", PhoneticEngine.primaryConversion("ekti", KeyboardLanguageId.BN_AVRO))
        assertEquals("একটি", PhoneticEngine.primaryConversion("Ekti", KeyboardLanguageId.BN_AVRO))
        assertEquals("একটা", PhoneticEngine.primaryConversion("ekta", KeyboardLanguageId.BN_AVRO))
        assertEquals("ডাক্তার", PhoneticEngine.primaryConversion("daktar", KeyboardLanguageId.BN_AVRO))
        // ya-phala & ba-phala & ng+vowel matra attachment
        assertEquals("ক্য", PhoneticEngine.transliterateBanglaAvro("ky"))
        assertEquals("ত্ব", PhoneticEngine.transliterateBanglaAvro("tw"))
        assertEquals("রাঙি", PhoneticEngine.transliterateBanglaAvro("rangi"))

        // Hindi Phonetic: leading cap, conjuncts, and dictionary
        assertEquals("नमस्ते", PhoneticEngine.primaryConversion("Namaste", KeyboardLanguageId.HI_PHONETIC))
        assertEquals("एक", PhoneticEngine.primaryConversion("ek", KeyboardLanguageId.HI_PHONETIC))
        assertEquals("प्रकाश", PhoneticEngine.primaryConversion("prakash", KeyboardLanguageId.HI_PHONETIC))
        assertEquals("क्या", PhoneticEngine.primaryConversion("kya", KeyboardLanguageId.HI_PHONETIC))
        assertEquals("कृष्ण", PhoneticEngine.primaryConversion("krishna", KeyboardLanguageId.HI_PHONETIC))
        assertEquals("प्रम", PhoneticEngine.transliterateHindi("pram"))

        // Japanese Romaji aliases
        assertEquals("し", PhoneticEngine.transliterateRomajiToHiragana("si"))
        assertEquals("ち", PhoneticEngine.transliterateRomajiToHiragana("ti"))
        assertEquals("じゃ", PhoneticEngine.transliterateRomajiToHiragana("ja"))
        assertEquals("こんにちは", PhoneticEngine.primaryConversion("konnichiwa", KeyboardLanguageId.JAPANESE))
    }

    @Test
    fun offlineTranslationGlossaryHandlesBanglaAndBanglishToHindiAndHinglish() {
        val (normText, normLang) = OfflineTranslationGlossary.normalizePhoneticSourceIfNeeded("ekti", "auto")
        assertEquals("একটি", normText)
        assertEquals("bn", normLang)

        assertEquals("एक", OfflineTranslationGlossary.lookup("একটি", "hi", OutputScriptStyle.NATIVE))
        assertEquals("ek", OfflineTranslationGlossary.lookup("একটি", "hi", OutputScriptStyle.ROMANIZED))
        assertEquals("एक", OfflineTranslationGlossary.lookup("ekti", "hi", OutputScriptStyle.NATIVE))
        assertEquals("ek", OfflineTranslationGlossary.lookup("ekti", "hi", OutputScriptStyle.ROMANIZED))
        assertEquals("one", OfflineTranslationGlossary.lookup("একটি", "en", OutputScriptStyle.NATIVE))
        assertEquals("अच्छा", OfflineTranslationGlossary.lookup("ভালো", "hi", OutputScriptStyle.NATIVE))
        assertEquals("accha", OfflineTranslationGlossary.lookup("bhalo", "hi", OutputScriptStyle.ROMANIZED))
        assertEquals("dhanyawad", OfflineTranslationGlossary.lookup("ধন্যবাদ", "hi", OutputScriptStyle.ROMANIZED))
    }

    @Test
    fun smartSuggestionReplacerPreventsAppendingAcrossAllAppsAndTermux() {
        // Standard editor: typing "e" and tapping "exit" deletes 1 char before committing "exit "
        val standard = SmartSuggestionReplacer.plan(
            word = "exit",
            hasComposing = false,
            composingText = "",
            extractedWord = "e",
            shadowWord = "e",
            textBeforePartial = "e",
            charBeforeEmpty = null,
            isTerminalOrNull = false,
        )
        assertFalse(standard.replaceViaComposing)
        assertEquals(1, standard.deleteLength)
        assertFalse(standard.useRawDeleteKeys)
        assertEquals("exit ", standard.commitText)

        // Case mismatch (auto-cap "E" vs tracked "e") still replaces instead of appending "Eexit"
        val caseMismatch = SmartSuggestionReplacer.plan(
            word = "Exit",
            hasComposing = false,
            composingText = "",
            extractedWord = "e",
            shadowWord = "e",
            textBeforePartial = "E",
            charBeforeEmpty = null,
            isTerminalOrNull = false,
        )
        assertEquals(1, caseMismatch.deleteLength)
        assertEquals("Exit ", caseMismatch.commitText)

        // Termux / TYPE_NULL: getTextBeforeCursor returns empty, shadow word is "e" -> raw KEYCODE_DEL(1)
        val termux = SmartSuggestionReplacer.plan(
            word = "exit",
            hasComposing = false,
            composingText = "",
            extractedWord = "e",
            shadowWord = "e",
            textBeforePartial = "",
            charBeforeEmpty = null,
            isTerminalOrNull = true,
        )
        assertFalse(termux.replaceViaComposing)
        assertEquals(1, termux.deleteLength)
        assertTrue(termux.useRawDeleteKeys)
        assertEquals("exit ", termux.commitText)

        // Termux with phonetic composing buffer bypasses unreliable composing span with raw deletes
        val termuxComposing = SmartSuggestionReplacer.plan(
            word = "এক",
            hasComposing = true,
            composingText = "ek",
            extractedWord = "ek",
            shadowWord = "",
            textBeforePartial = null,
            charBeforeEmpty = null,
            isTerminalOrNull = true,
        )
        assertFalse(termuxComposing.replaceViaComposing)
        assertEquals(2, termuxComposing.deleteLength)
        assertTrue(termuxComposing.useRawDeleteKeys)
        assertEquals("এক ", termuxComposing.commitText)

        // Standard app composing buffer replaces cleanly via commitText without manual delete
        val normalComposing = SmartSuggestionReplacer.plan(
            word = "একটি",
            hasComposing = true,
            composingText = "ekti",
            extractedWord = "ekti",
            shadowWord = "",
            textBeforePartial = null,
            charBeforeEmpty = null,
            isTerminalOrNull = false,
        )
        assertTrue(normalComposing.replaceViaComposing)
        assertEquals(0, normalComposing.deleteLength)
        assertEquals("একটি ", normalComposing.commitText)

        // Empty box: zero deletion
        val emptyBox = SmartSuggestionReplacer.plan(
            word = "Hi",
            hasComposing = false,
            composingText = "",
            extractedWord = "",
            shadowWord = "",
            textBeforePartial = null,
            charBeforeEmpty = "",
            isTerminalOrNull = false,
        )
        assertEquals(0, emptyBox.deleteLength)
        assertEquals("Hi ", emptyBox.commitText)
    }

    @Test
    fun bengaliToHindiAndHinglishTranslationAccuracyDistinguishesWorkFromJob() {
        assertEquals(
            "मैं एक काम करना चाहता हूँ",
            OfflineTranslationGlossary.lookup("আমি একটি কাজ করতে চাই", "hi", OutputScriptStyle.NATIVE)
        )
        assertEquals(
            "main ek kaam karna chahta hoon",
            OfflineTranslationGlossary.lookup("আমি একটি কাজ করতে চাই", "hi", OutputScriptStyle.ROMANIZED)
        )
        assertEquals(
            "I want to do a task",
            OfflineTranslationGlossary.lookup("আমি একটি কাজ করতে চাই", "en", OutputScriptStyle.NATIVE)
        )

        // চাকরি stays नौकरी / naukri (job), distinct from কাজ -> काम / kaam (work)
        assertEquals(
            "मैं नौकरी करना चाहता हूँ",
            OfflineTranslationGlossary.lookup("আমি চাকরি করতে চাই", "hi", OutputScriptStyle.NATIVE)
        )
        assertEquals(
            "main naukri karna chahta hoon",
            OfflineTranslationGlossary.lookup("আমি চাকরি করতে চাই", "hi", OutputScriptStyle.ROMANIZED)
        )

        // Contextual ML Kit refinement fixes কাজ mistranslated as नौकरी and present চাই shifted to चाहूँगा
        val refinedNative = OfflineTranslationGlossary.refineTranslation(
            sourceText = "আমি আজ একটি নতুন কাজ করতে চাই",
            rawTranslated = "मैं आज नौकरी करना चाहूँगा",
            sourceCode = "bn",
            targetCode = "hi",
            scriptStyle = OutputScriptStyle.NATIVE,
        )
        assertEquals("मैं आज एक काम करना चाहता हूँ", refinedNative)

        val refinedHinglish = OfflineTranslationGlossary.refineTranslation(
            sourceText = "আমি আজ একটি নতুন কাজ করতে চাই",
            rawTranslated = "मैं आज नौकरी करना चाहूँगा",
            sourceCode = "bn",
            targetCode = "hi",
            scriptStyle = OutputScriptStyle.ROMANIZED,
        )
        assertEquals("main aaj ek kaam karna chahta hoon", refinedHinglish)

        // Natural Hinglish romanization avoids awkward medial schwa ("karana")
        assertEquals(
            "main ek kaam karna chahta hoon",
            TransliterationEngine.toPhoneticRomanized("मैं एक काम करना चाहता हूँ", "hi")
        )
    }
}
