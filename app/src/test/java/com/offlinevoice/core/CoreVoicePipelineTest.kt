package com.offlinevoice.core

import com.offlinevoice.android.data.BornoVoiceDataBackupManager
import com.offlinevoice.core.keyboard.BornoVoiceBackupPayload
import com.offlinevoice.core.keyboard.CaptchaKind
import com.offlinevoice.core.keyboard.CaptchaSolver
import com.offlinevoice.core.keyboard.ClipboardBackupData
import com.offlinevoice.core.keyboard.ClipboardItem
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
import com.offlinevoice.core.keyboard.OtpDetector
import com.offlinevoice.core.keyboard.OutputScriptStyle
import com.offlinevoice.core.keyboard.PhoneticEngine
import com.offlinevoice.core.keyboard.SmartBackspacePolicy
import com.offlinevoice.core.keyboard.SmartEnterAction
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
        assertTrue(defaults.autoCapitalization)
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
                KeyboardLanguageId.BN_AVRO,
                KeyboardLanguageId.BN_PROBHAT,
                KeyboardLanguageId.HI_PHONETIC,
                KeyboardLanguageId.ARABIC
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
    fun captchaSolverHandlesMathAndCaseSensitiveTextCaptchas() {
        // Captcha field detection
        assertTrue(CaptchaSolver.isCaptchaField(hintText = "Enter captcha code"))
        assertTrue(CaptchaSolver.isCaptchaField(viewIdResourceName = "com.app:id/txt_captcha_input"))
        assertTrue(CaptchaSolver.isCaptchaField(labelText = "ক্যাপচা লিখুন"))
        assertFalse(CaptchaSolver.isCaptchaField(hintText = "Full name"))

        // Math captcha calculation across +, -, ×, ÷, word operators, and Indic numerals
        val add = CaptchaSolver.solveMathCaptcha("13 + 19 = ?")
        assertEquals(CaptchaKind.MATH, add?.kind)
        assertEquals("32", add?.answer)

        val addPlain = CaptchaSolver.solveMathCaptcha("13 + 19", requireQuestionOrEquals = false)
        assertEquals("32", addPlain?.answer)

        val sub = CaptchaSolver.solveMathCaptcha("45 - 17 =")
        assertEquals("28", sub?.answer)

        val mul = CaptchaSolver.solveMathCaptcha("8 × 7 = ?")
        assertEquals("56", mul?.answer)

        val mulX = CaptchaSolver.solveMathCaptcha("6 x 9")
        assertEquals("54", mulX?.answer)

        val div = CaptchaSolver.solveMathCaptcha("36 ÷ 4 = ?")
        assertEquals("9", div?.answer)

        val wordMath = CaptchaSolver.solveMathCaptcha("What is 14 plus 28?")
        assertEquals("42", wordMath?.answer)

        val bengaliMath = CaptchaSolver.solveMathCaptcha("১৩ + ১৯ = ?")
        assertEquals("32", bengaliMath?.answer)

        // Reject dates and division by zero
        assertNull(CaptchaSolver.solveMathCaptcha("2026-12-18"))
        assertNull(CaptchaSolver.solveMathCaptcha("10 / 0 = ?"))

        // Case-sensitive alphanumeric captcha must preserve exact original case
        val textCaptcha = CaptchaSolver.findBestCaptchaInScreenText(
            screenTexts = listOf("Enter the captcha below", "Refresh", "fEkP52", "Submit")
        )
        assertEquals(CaptchaKind.TEXT, textCaptcha?.kind)
        assertEquals("fEkP52", textCaptcha?.answer)

        // Spaced OCR output collapses cleanly while preserving exact case
        val spacedCaptcha = CaptchaSolver.extractTextCaptcha(
            lines = listOf("Security Code", "a B 9 k Q 4"),
            hasCaptchaContext = true
        )
        assertEquals("aB9kQ4", spacedCaptcha?.answer)

        // Math captcha wins over surrounding UI text
        val mathFromScreen = CaptchaSolver.findBestCaptchaInScreenText(
            screenTexts = listOf("Human Verification", "13", "+", "19", "Submit")
        )
        assertEquals(CaptchaKind.MATH, mathFromScreen?.kind)
        assertEquals("32", mathFromScreen?.answer)
    }

    @Test
    fun captchaAndOtpFieldsAreStrictlySeparatedAndNonOtpCodesIgnored() {
        // OTP / 2FA fields must never be treated as captcha fields
        assertFalse(CaptchaSolver.isCaptchaField(hintText = "Enter OTP"))
        assertFalse(CaptchaSolver.isCaptchaField(hintText = "Verification code"))
        assertFalse(CaptchaSolver.isCaptchaField(hintText = "Enter the code"))
        assertFalse(CaptchaSolver.isCaptchaField(labelText = "2FA code"))
        assertFalse(CaptchaSolver.isCaptchaField(viewIdResourceName = "com.bank:id/otp_input"))

        // Portal captcha fields must still be detected cleanly
        assertTrue(CaptchaSolver.isCaptchaField(hintText = "Enter security code"))
        assertTrue(CaptchaSolver.isCaptchaField(labelText = "Type the characters shown in image"))
        assertTrue(CaptchaSolver.isCaptchaField(labelText = "Captcha"))
        assertTrue(CaptchaSolver.isLikelyCaptchaImageHint(contentDescription = "captcha image"))
        assertTrue(CaptchaSolver.isLikelyCaptchaImageHint(contentDescription = "Refresh security code"))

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
}


