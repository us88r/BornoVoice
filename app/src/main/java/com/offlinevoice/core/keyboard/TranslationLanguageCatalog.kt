package com.offlinevoice.core.keyboard

import com.offlinevoice.core.VoiceMode

enum class OutputScriptStyle(val id: String, val label: String) {
    NATIVE("NATIVE", "Native Script"),
    ROMANIZED("ROMANIZED", "Phonetic / English");

    companion object {
        fun fromId(raw: String?): OutputScriptStyle =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: NATIVE
    }
}

data class TranslationLangOption(
    val code: String,
    val displayName: String,
    val nativeName: String,
    val shortCode: String,
    val speechLocaleTag: String,
    val romanizedLabel: String,
    val nativeSample: String,
    val romanizedSample: String,
    val hasNonLatinScript: Boolean,
)

data class SpeechSourceConfig(
    val voiceMode: VoiceMode,
    val overrideLocaleTag: String?,
    val sourceOption: TranslationLangOption,
)

object TranslationLanguageCatalog {
    const val AUTO_CODE = "auto"

    val autoDetectOption = TranslationLangOption(
        code = AUTO_CODE,
        displayName = "Auto Detect",
        nativeName = "Same as spoken",
        shortCode = "AUTO",
        speechLocaleTag = "",
        romanizedLabel = "English Phonetic",
        nativeSample = "Original script",
        romanizedSample = "Romanized Latin",
        hasNonLatinScript = true,
    )

    val supportedLanguages: List<TranslationLangOption> = listOf(
        TranslationLangOption(
            code = "en",
            displayName = "English",
            nativeName = "English",
            shortCode = "EN",
            speechLocaleTag = "en-US",
            romanizedLabel = "Standard English",
            nativeSample = "Hello, how are you?",
            romanizedSample = "Hello, how are you?",
            hasNonLatinScript = false,
        ),
        TranslationLangOption(
            code = "bn",
            displayName = "Bengali",
            nativeName = "বাংলা",
            shortCode = "BN",
            speechLocaleTag = "bn-BD",
            romanizedLabel = "Banglish",
            nativeSample = "আমি ভালো আছি",
            romanizedSample = "ami bhalo achhi",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "hi",
            displayName = "Hindi",
            nativeName = "हिन्दी",
            shortCode = "HI",
            speechLocaleTag = "hi-IN",
            romanizedLabel = "Hinglish",
            nativeSample = "नमस्ते, आप कैसे हैं?",
            romanizedSample = "namaste, aap kaise hain?",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "ar",
            displayName = "Arabic",
            nativeName = "العربية",
            shortCode = "AR",
            speechLocaleTag = "ar-SA",
            romanizedLabel = "Arabizi",
            nativeSample = "مرحبا كيف حالك",
            romanizedSample = "marhaba kayfa halak",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "ur",
            displayName = "Urdu",
            nativeName = "اردو",
            shortCode = "UR",
            speechLocaleTag = "ur-PK",
            romanizedLabel = "Roman Urdu",
            nativeSample = "آپ کیسے ہیں",
            romanizedSample = "aap kaise hain",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "es",
            displayName = "Spanish",
            nativeName = "Español",
            shortCode = "ES",
            speechLocaleTag = "es-ES",
            romanizedLabel = "Plain Latin",
            nativeSample = "¿Cómo estás?",
            romanizedSample = "Como estas?",
            hasNonLatinScript = false,
        ),
        TranslationLangOption(
            code = "fr",
            displayName = "French",
            nativeName = "Français",
            shortCode = "FR",
            speechLocaleTag = "fr-FR",
            romanizedLabel = "Plain Latin",
            nativeSample = "Bonjour, ça va ?",
            romanizedSample = "Bonjour, ca va ?",
            hasNonLatinScript = false,
        ),
        TranslationLangOption(
            code = "de",
            displayName = "German",
            nativeName = "Deutsch",
            shortCode = "DE",
            speechLocaleTag = "de-DE",
            romanizedLabel = "Plain Latin",
            nativeSample = "Wie geht es dir?",
            romanizedSample = "Wie geht es dir?",
            hasNonLatinScript = false,
        ),
        TranslationLangOption(
            code = "ru",
            displayName = "Russian",
            nativeName = "Русский",
            shortCode = "RU",
            speechLocaleTag = "ru-RU",
            romanizedLabel = "Translit",
            nativeSample = "Привет, как дела?",
            romanizedSample = "Privet, kak dela?",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "ja",
            displayName = "Japanese",
            nativeName = "日本語",
            shortCode = "JA",
            speechLocaleTag = "ja-JP",
            romanizedLabel = "Romaji",
            nativeSample = "こんにちは",
            romanizedSample = "konnichiha",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "ko",
            displayName = "Korean",
            nativeName = "한국어",
            shortCode = "KO",
            speechLocaleTag = "ko-KR",
            romanizedLabel = "Romanized Korean",
            nativeSample = "안녕하세요",
            romanizedSample = "annyeonghaseyo",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "zh",
            displayName = "Chinese",
            nativeName = "中文",
            shortCode = "ZH",
            speechLocaleTag = "zh-CN",
            romanizedLabel = "Romanized",
            nativeSample = "你好",
            romanizedSample = "ni hao",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "ta",
            displayName = "Tamil",
            nativeName = "தமிழ்",
            shortCode = "TA",
            speechLocaleTag = "ta-IN",
            romanizedLabel = "Tanglish",
            nativeSample = "வணக்கம்",
            romanizedSample = "vanakkam",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "te",
            displayName = "Telugu",
            nativeName = "తెలుగు",
            shortCode = "TE",
            speechLocaleTag = "te-IN",
            romanizedLabel = "Tenglish",
            nativeSample = "నమస్కారం",
            romanizedSample = "namaskaram",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "mr",
            displayName = "Marathi",
            nativeName = "मराठी",
            shortCode = "MR",
            speechLocaleTag = "mr-IN",
            romanizedLabel = "Marathish",
            nativeSample = "नमस्कार",
            romanizedSample = "namaskar",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "gu",
            displayName = "Gujarati",
            nativeName = "ગુજરાતી",
            shortCode = "GU",
            speechLocaleTag = "gu-IN",
            romanizedLabel = "Gujlish",
            nativeSample = "નમસ્તે",
            romanizedSample = "namaste",
            hasNonLatinScript = true,
        ),
        TranslationLangOption(
            code = "pt",
            displayName = "Portuguese",
            nativeName = "Português",
            shortCode = "PT",
            speechLocaleTag = "pt-BR",
            romanizedLabel = "Plain Latin",
            nativeSample = "Olá, tudo bem?",
            romanizedSample = "Ola, tudo bem?",
            hasNonLatinScript = false,
        ),
        TranslationLangOption(
            code = "tr",
            displayName = "Turkish",
            nativeName = "Türkçe",
            shortCode = "TR",
            speechLocaleTag = "tr-TR",
            romanizedLabel = "Plain Latin",
            nativeSample = "Merhaba, nasılsın?",
            romanizedSample = "Merhaba, nasilsin?",
            hasNonLatinScript = false,
        ),
        TranslationLangOption(
            code = "it",
            displayName = "Italian",
            nativeName = "Italiano",
            shortCode = "IT",
            speechLocaleTag = "it-IT",
            romanizedLabel = "Plain Latin",
            nativeSample = "Ciao, come stai?",
            romanizedSample = "Ciao, come stai?",
            hasNonLatinScript = false,
        ),
        TranslationLangOption(
            code = "id",
            displayName = "Indonesian",
            nativeName = "Bahasa Indonesia",
            shortCode = "ID",
            speechLocaleTag = "id-ID",
            romanizedLabel = "Plain Latin",
            nativeSample = "Halo, apa kabar?",
            romanizedSample = "Halo, apa kabar?",
            hasNonLatinScript = false,
        ),
        TranslationLangOption(
            code = "vi",
            displayName = "Vietnamese",
            nativeName = "Tiếng Việt",
            shortCode = "VI",
            speechLocaleTag = "vi-VN",
            romanizedLabel = "Plain Latin",
            nativeSample = "Xin chào",
            romanizedSample = "Xin chao",
            hasNonLatinScript = false,
        ),
    )

    val voiceTargetOptions: List<TranslationLangOption> =
        listOf(autoDetectOption) + supportedLanguages

    val translateSourceOptions: List<TranslationLangOption> =
        listOf(autoDetectOption) + supportedLanguages

    val translateTargetOptions: List<TranslationLangOption> =
        supportedLanguages

    fun byCode(code: String?): TranslationLangOption {
        val normalized = normalizeCode(code)
        if (normalized == AUTO_CODE) return autoDetectOption
        return supportedLanguages.firstOrNull { it.code == normalized } ?: autoDetectOption
    }

    fun normalizeCode(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_').orEmpty()
        if (cleaned.isEmpty() || cleaned == AUTO_CODE || cleaned == "und") return AUTO_CODE
        return if (supportedLanguages.any { it.code == cleaned }) cleaned else cleaned
    }

    fun styleDisplayLabel(langCode: String, style: OutputScriptStyle): String {
        val lang = byCode(langCode)
        return when (style) {
            OutputScriptStyle.NATIVE -> if (lang.code == AUTO_CODE) "Native" else lang.nativeName
            OutputScriptStyle.ROMANIZED -> lang.romanizedLabel
        }
    }

    fun resolveSpeechSource(sourceCode: String?): SpeechSourceConfig {
        val opt = byCode(sourceCode)
        return when (opt.code) {
            AUTO_CODE -> SpeechSourceConfig(
                voiceMode = VoiceMode.AUTO_DETECT,
                overrideLocaleTag = null,
                sourceOption = opt,
            )
            "bn" -> SpeechSourceConfig(
                voiceMode = VoiceMode.BANGLA_TRANSCRIBE,
                overrideLocaleTag = opt.speechLocaleTag.ifBlank { "bn-BD" },
                sourceOption = opt,
            )
            "en" -> SpeechSourceConfig(
                voiceMode = VoiceMode.ENGLISH_TRANSLATE,
                overrideLocaleTag = opt.speechLocaleTag.ifBlank { "en-US" },
                sourceOption = opt,
            )
            else -> SpeechSourceConfig(
                voiceMode = VoiceMode.AUTO_DETECT,
                overrideLocaleTag = opt.speechLocaleTag.takeIf { it.isNotBlank() },
                sourceOption = opt,
            )
        }
    }
}
