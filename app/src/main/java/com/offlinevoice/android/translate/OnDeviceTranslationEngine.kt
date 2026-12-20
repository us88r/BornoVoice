package com.offlinevoice.android.translate

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.offlinevoice.core.keyboard.OfflineTranslationGlossary
import com.offlinevoice.core.keyboard.OutputScriptStyle
import com.offlinevoice.core.keyboard.TranslationLanguageCatalog
import com.offlinevoice.core.keyboard.TransliterationEngine
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

data class TranslationOutcome(
    val translatedText: String,
    val detectedSourceCode: String,
    val targetCode: String,
    val appliedStyle: OutputScriptStyle,
    val downloadedModel: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * 100% free, on-device, offline translation + language detection engine powered by Google ML Kit.
 * Downloads compact language packs once to local storage and performs all translations locally.
 */
class OnDeviceTranslationEngine {

    private val languageIdentifier = LanguageIdentification.getClient(
        LanguageIdentificationOptions.Builder()
            .setConfidenceThreshold(0.25f)
            .build(),
    )

    private val modelManager = RemoteModelManager.getInstance()
    private val translators = ConcurrentHashMap<String, Translator>()

    suspend fun identifyLanguage(text: String): String = withContext(Dispatchers.Default) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return@withContext "en"

        // Fast Unicode script check first for unmistakable non-Latin scripts (except Arabic/Urdu where ML Kit disambiguates)
        val scriptHint = TransliterationEngine.detectScriptLanguageHint(trimmed)
        if (scriptHint != null && scriptHint != "ar") {
            return@withContext scriptHint
        }

        val identified = runCatching {
            languageIdentifier.identifyLanguage(trimmed).awaitTask()
        }.getOrNull()

        val normalized = TranslationLanguageCatalog.normalizeCode(identified)
        when {
            normalized != TranslationLanguageCatalog.AUTO_CODE &&
                TranslateLanguage.fromLanguageTag(normalized) != null -> normalized
            scriptHint != null -> scriptHint
            else -> "en"
        }
    }

    suspend fun translate(
        text: String,
        sourceCode: String,
        targetCode: String,
        scriptStyle: OutputScriptStyle = OutputScriptStyle.NATIVE,
        onStatus: (String) -> Unit = {},
    ): TranslationOutcome = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return@withContext TranslationOutcome(
                translatedText = "",
                detectedSourceCode = TranslationLanguageCatalog.normalizeCode(sourceCode),
                targetCode = TranslationLanguageCatalog.normalizeCode(targetCode),
                appliedStyle = scriptStyle,
            )
        }

        val (normalizedInput, phoneticLangHint) = OfflineTranslationGlossary.normalizePhoneticSourceIfNeeded(
            text = trimmed,
            sourceCode = sourceCode,
        )

        val normalizedSource = TranslationLanguageCatalog.normalizeCode(sourceCode)
        val resolvedSource = when {
            phoneticLangHint != null && normalizedSource == TranslationLanguageCatalog.AUTO_CODE -> phoneticLangHint
            normalizedSource == TranslationLanguageCatalog.AUTO_CODE -> identifyLanguage(normalizedInput)
            else -> normalizedSource
        }

        val normalizedTarget = TranslationLanguageCatalog.normalizeCode(targetCode)
        val resolvedTarget = if (normalizedTarget == TranslationLanguageCatalog.AUTO_CODE) {
            resolvedSource
        } else {
            normalizedTarget
        }

        if (resolvedSource == resolvedTarget) {
            val formatted = TransliterationEngine.formatOutputForScript(
                text = normalizedInput,
                languageCode = resolvedTarget,
                style = scriptStyle,
            )
            return@withContext TranslationOutcome(
                translatedText = formatted,
                detectedSourceCode = resolvedSource,
                targetCode = resolvedTarget,
                appliedStyle = scriptStyle,
            )
        }

        val glossaryHit = OfflineTranslationGlossary.lookup(
            text = normalizedInput,
            targetCode = resolvedTarget,
            scriptStyle = scriptStyle,
        ) ?: OfflineTranslationGlossary.lookup(
            text = trimmed,
            targetCode = resolvedTarget,
            scriptStyle = scriptStyle,
        )

        val mlSource = TranslateLanguage.fromLanguageTag(resolvedSource)
        val mlTarget = TranslateLanguage.fromLanguageTag(resolvedTarget)
        if (mlSource == null || mlTarget == null) {
            val fallback = TransliterationEngine.formatOutputForScript(text, resolvedTarget, scriptStyle)
            return@withContext TranslationOutcome(
                translatedText = fallback,
                detectedSourceCode = resolvedSource,
                targetCode = resolvedTarget,
                appliedStyle = scriptStyle,
                errorMessage = "Unsupported offline language pair ($resolvedSource → $resolvedTarget)",
            )
        }

        val key = "$mlSource->$mlTarget"
        val translator = translators.getOrPut(key) {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(mlSource)
                .setTargetLanguage(mlTarget)
                .build()
            Translation.getClient(options)
        }

        var downloadedAny = false
        val srcReady = isModelDownloaded(mlSource)
        val tgtReady = isModelDownloaded(mlTarget)
        if (!srcReady || !tgtReady) {
            downloadedAny = true
            val missingName = if (!tgtReady) {
                TranslationLanguageCatalog.byCode(resolvedTarget).displayName
            } else {
                TranslationLanguageCatalog.byCode(resolvedSource).displayName
            }
            onStatus("Downloading offline $missingName pack…")
        }

        return@withContext runCatching {
            val conditions = DownloadConditions.Builder().build()
            translator.downloadModelIfNeeded(conditions).awaitTask()
            val rawTranslated = translator.translate(normalizedInput).awaitTask()
            val looksUntranslated = rawTranslated.trim().equals(normalizedInput.trim(), ignoreCase = true) ||
                rawTranslated.trim().equals(trimmed, ignoreCase = true)
            if (looksUntranslated && glossaryHit != null) {
                return@runCatching TranslationOutcome(
                    translatedText = glossaryHit,
                    detectedSourceCode = resolvedSource,
                    targetCode = resolvedTarget,
                    appliedStyle = scriptStyle,
                    downloadedModel = downloadedAny,
                )
            }
            val formatted = TransliterationEngine.formatOutputForScript(
                text = rawTranslated,
                languageCode = resolvedTarget,
                style = scriptStyle,
            )
            TranslationOutcome(
                translatedText = formatted,
                detectedSourceCode = resolvedSource,
                targetCode = resolvedTarget,
                appliedStyle = scriptStyle,
                downloadedModel = downloadedAny,
            )
        }.getOrElse { err ->
            val fallback = glossaryHit ?: TransliterationEngine.formatOutputForScript(
                text = normalizedInput,
                languageCode = resolvedTarget,
                style = scriptStyle,
            )
            TranslationOutcome(
                translatedText = fallback,
                detectedSourceCode = resolvedSource,
                targetCode = resolvedTarget,
                appliedStyle = scriptStyle,
                downloadedModel = downloadedAny,
                errorMessage = if (glossaryHit != null) null else (err.message ?: "Offline translation failed. Connect once to download language pack."),
            )
        }
    }

    suspend fun isModelDownloaded(languageCode: String): Boolean {
        val mlTag = TranslateLanguage.fromLanguageTag(
            TranslationLanguageCatalog.normalizeCode(languageCode),
        ) ?: return false
        val model = TranslateRemoteModel.Builder(mlTag).build()
        return runCatching { modelManager.isModelDownloaded(model).awaitTask() }.getOrDefault(false)
    }

    fun close() {
        translators.values.forEach { runCatching { it.close() } }
        translators.clear()
        runCatching { languageIdentifier.close() }
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exception ->
            if (cont.isActive) cont.resumeWithException(exception)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }
}
