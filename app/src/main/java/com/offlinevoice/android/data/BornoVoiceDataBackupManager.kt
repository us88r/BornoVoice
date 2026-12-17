package com.offlinevoice.android.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.content.ContextCompat
import com.offlinevoice.core.keyboard.ClipboardBackupData
import com.offlinevoice.core.keyboard.DataFolderBackupCodecs
import com.offlinevoice.core.keyboard.SuggestionsBackupData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class FolderBackupResult(
    val success: Boolean,
    val message: String,
    val filePath: String? = null
)

/**
 * Dedicated local folder backup & auto-save manager for BornoVoice:
 * - Primary user-visible storage: `/storage/emulated/0/BornoVoice/`
 *   - `Clipboard/clipboard.json`
 *   - `Suggestion/suggestion.json`
 *
 * Uses `MANAGE_EXTERNAL_STORAGE` (Android 11+) or legacy `WRITE_EXTERNAL_STORAGE` (Android <= 10)
 * when granted, with automatic safe fallback to app-specific storage if storage permission is pending.
 * Automatically saves both JSON files in the background every 5 minutes.
 */
class BornoVoiceDataBackupManager(
    context: Context,
    private val clipboardHistory: ClipboardHistoryStore,
    private val userDictionary: UserDictionaryStore
) {
    companion object {
        private const val TAG = "BornoVoiceDataBackup"
        const val AUTO_SAVE_INTERVAL_MS = 5 * 60 * 1000L // 5 minutes
        const val ROOT_FOLDER_NAME = "BornoVoice"
        const val CLIPBOARD_SUBDIR = "Clipboard"
        const val SUGGESTION_SUBDIR = "Suggestion"
        const val CLIPBOARD_FILE_NAME = "clipboard.json"
        const val SUGGESTION_FILE_NAME = "suggestion.json"
        private const val LEGACY_CLIPBOARD_FILE_NAME = "clipboard_data.json"
        private const val LEGACY_SUGGESTION_FILE_NAME = "suggestions_data.json"
    }

    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autoSaveJob: Job? = null

    private fun publicBornoVoiceRoot(): File {
        val ext = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val base = if (ext != null && ext.path.isNotBlank()) ext else File("/storage/emulated/0")
        return File(base, ROOT_FOLDER_NAME)
    }

    private fun appFallbackBornoVoiceRoot(): File {
        val base = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        return File(base, ROOT_FOLDER_NAME)
    }

    fun hasPublicStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    private fun resolveActiveBornoVoiceRoot(): File {
        if (hasPublicStoragePermission()) {
            val publicRoot = publicBornoVoiceRoot()
            val canPrepare = runCatching {
                val clipDir = File(publicRoot, CLIPBOARD_SUBDIR)
                val sugDir = File(publicRoot, SUGGESTION_SUBDIR)
                (clipDir.exists() || clipDir.mkdirs()) &&
                    (sugDir.exists() || sugDir.mkdirs()) &&
                    publicRoot.canWrite()
            }.getOrDefault(false)
            if (canPrepare) {
                return publicRoot
            }
        }
        return appFallbackBornoVoiceRoot()
    }

    val isUsingPublicStorage: Boolean
        get() = resolveActiveBornoVoiceRoot().absolutePath == publicBornoVoiceRoot().absolutePath

    val clipboardDir: File
        get() = File(resolveActiveBornoVoiceRoot(), CLIPBOARD_SUBDIR).apply { runCatching { mkdirs() } }

    val suggestionDir: File
        get() = File(resolveActiveBornoVoiceRoot(), SUGGESTION_SUBDIR).apply { runCatching { mkdirs() } }

    val clipboardFile: File
        get() = File(clipboardDir, CLIPBOARD_FILE_NAME)

    val suggestionFile: File
        get() = File(suggestionDir, SUGGESTION_FILE_NAME)

    val clipboardFilePath: String
        get() = clipboardFile.absolutePath

    val suggestionFilePath: String
        get() = suggestionFile.absolutePath

    private val _lastAutoSaveMs = MutableStateFlow<Long?>(null)
    val lastAutoSaveMs: StateFlow<Long?> = _lastAutoSaveMs.asStateFlow()

    init {
        runCatching {
            clipboardDir.mkdirs()
            suggestionDir.mkdirs()
        }
        bootstrapFromFoldersIfEmpty()
        startAutoSaveScheduler()
    }

    /**
     * Called when returning from System Settings (e.g. after granting MANAGE_EXTERNAL_STORAGE)
     * to immediately create `/storage/emulated/0/BornoVoice/{Clipboard,Suggestion}` and sync JSONs.
     */
    fun syncToPublicStorageIfReady() {
        ioScope.launch {
            runCatching {
                clipboardDir.mkdirs()
                suggestionDir.mkdirs()
            }
            saveAllSilently()
        }
    }

    private fun bootstrapFromFoldersIfEmpty() {
        ioScope.launch {
            try {
                if (clipboardHistory.items.value.isEmpty()) {
                    val candidate = findExistingClipboardFile()
                    if (candidate != null && candidate.exists() && candidate.length() > 0L) {
                        val decoded = DataFolderBackupCodecs.decodeClipboard(candidate.readText(Charsets.UTF_8))
                        if (decoded.items.isNotEmpty()) {
                            clipboardHistory.replaceAll(decoded.items)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Clipboard bootstrap skipped: ${e.message}")
            }

            try {
                if (userDictionary.words.value.isEmpty() && userDictionary.deletedWords.value.isEmpty()) {
                    val candidate = findExistingSuggestionFile()
                    if (candidate != null && candidate.exists() && candidate.length() > 0L) {
                        val decoded = DataFolderBackupCodecs.decodeSuggestions(candidate.readText(Charsets.UTF_8))
                        if (decoded.words.isNotEmpty() || decoded.deletedWords.isNotEmpty()) {
                            userDictionary.replaceAll(decoded.words, decoded.deletedWords)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Suggestion bootstrap skipped: ${e.message}")
            }
        }
    }

    private fun findExistingClipboardFile(): File? {
        val candidates = listOf(
            File(File(publicBornoVoiceRoot(), CLIPBOARD_SUBDIR), CLIPBOARD_FILE_NAME),
            File(File(publicBornoVoiceRoot(), CLIPBOARD_SUBDIR), LEGACY_CLIPBOARD_FILE_NAME),
            File(File(appFallbackBornoVoiceRoot(), CLIPBOARD_SUBDIR), CLIPBOARD_FILE_NAME),
            File(File(appFallbackBornoVoiceRoot(), CLIPBOARD_SUBDIR), LEGACY_CLIPBOARD_FILE_NAME)
        )
        return candidates.firstOrNull { it.exists() && it.length() > 0L }
    }

    private fun findExistingSuggestionFile(): File? {
        val candidates = listOf(
            File(File(publicBornoVoiceRoot(), SUGGESTION_SUBDIR), SUGGESTION_FILE_NAME),
            File(File(publicBornoVoiceRoot(), SUGGESTION_SUBDIR), LEGACY_SUGGESTION_FILE_NAME),
            File(File(appFallbackBornoVoiceRoot(), SUGGESTION_SUBDIR), SUGGESTION_FILE_NAME),
            File(File(appFallbackBornoVoiceRoot(), SUGGESTION_SUBDIR), LEGACY_SUGGESTION_FILE_NAME)
        )
        return candidates.firstOrNull { it.exists() && it.length() > 0L }
    }

    /**
     * Runs an automatic background save of both Clipboard and Suggestion JSON files every 5 minutes.
     */
    private fun startAutoSaveScheduler() {
        autoSaveJob?.cancel()
        autoSaveJob = ioScope.launch {
            delay(5_000L)
            while (isActive) {
                saveAllSilently()
                delay(AUTO_SAVE_INTERVAL_MS)
            }
        }
    }

    fun triggerSuggestionSaveAsync() {
        ioScope.launch {
            writeSuggestionsJsonToDisk()
        }
    }

    fun triggerClipboardSaveAsync() {
        ioScope.launch {
            writeClipboardJsonToDisk()
        }
    }

    private fun saveAllSilently() {
        val clipOk = writeClipboardJsonToDisk()
        val sugOk = writeSuggestionsJsonToDisk()
        if (clipOk || sugOk) {
            _lastAutoSaveMs.value = System.currentTimeMillis()
        }
    }

    private fun writeClipboardJsonToDisk(): Boolean {
        return try {
            val now = System.currentTimeMillis()
            val payload = ClipboardBackupData(
                version = 1,
                savedAtMs = now,
                items = clipboardHistory.items.value
            )
            val json = DataFolderBackupCodecs.encodeClipboard(payload)
            writeAtomic(clipboardFile, json)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving clipboard JSON: ${e.message}")
            false
        }
    }

    private fun writeSuggestionsJsonToDisk(): Boolean {
        return try {
            val now = System.currentTimeMillis()
            val payload = SuggestionsBackupData(
                version = 1,
                savedAtMs = now,
                words = userDictionary.words.value,
                deletedWords = userDictionary.deletedWords.value
            )
            val json = DataFolderBackupCodecs.encodeSuggestions(payload)
            writeAtomic(suggestionFile, json)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving suggestions JSON: ${e.message}")
            false
        }
    }

    private fun writeAtomic(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    // -------------------------------------------------------------------------
    // Manual Clipboard Save / Restore
    // -------------------------------------------------------------------------

    suspend fun saveClipboardNow(): FolderBackupResult = withContext(Dispatchers.IO) {
        val items = clipboardHistory.items.value
        val pinnedCount = items.count { it.isPinned }
        if (writeClipboardJsonToDisk()) {
            _lastAutoSaveMs.value = System.currentTimeMillis()
            val folderNotice = if (isUsingPublicStorage) {
                "/storage/emulated/0/BornoVoice/Clipboard/clipboard.json"
            } else {
                "app backup folder (grant Storage Access in Permissions for /storage/emulated/0/BornoVoice)"
            }
            FolderBackupResult(
                success = true,
                message = "Saved ${items.size} clip(s) ($pinnedCount pinned) to $folderNotice",
                filePath = clipboardFilePath
            )
        } else {
            FolderBackupResult(
                success = false,
                message = "Failed to save clipboard JSON backup.",
                filePath = clipboardFilePath
            )
        }
    }

    suspend fun restoreClipboardFromFolder(): FolderBackupResult = withContext(Dispatchers.IO) {
        try {
            val file = findExistingClipboardFile()
            if (file == null || !file.exists() || file.length() == 0L) {
                return@withContext FolderBackupResult(
                    success = false,
                    message = "No backup found yet in BornoVoice/Clipboard/$CLIPBOARD_FILE_NAME.",
                    filePath = clipboardFilePath
                )
            }
            val raw = file.readText(Charsets.UTF_8)
            val decoded = DataFolderBackupCodecs.decodeClipboard(raw)
            clipboardHistory.replaceAll(decoded.items)
            val pinnedCount = decoded.items.count { it.isPinned }
            FolderBackupResult(
                success = true,
                message = "Restored ${decoded.items.size} clip(s) ($pinnedCount pinned) from ${file.absolutePath}",
                filePath = clipboardFilePath
            )
        } catch (e: Exception) {
            FolderBackupResult(
                success = false,
                message = "Clipboard restore failed: ${e.message ?: "Invalid JSON"}",
                filePath = clipboardFilePath
            )
        }
    }

    suspend fun restoreClipboardFromUri(uri: Uri): FolderBackupResult = withContext(Dispatchers.IO) {
        try {
            val raw = appContext.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: return@withContext FolderBackupResult(
                    success = false,
                    message = "Unable to read selected clipboard JSON file."
                )
            val decoded = DataFolderBackupCodecs.decodeClipboard(raw)
            clipboardHistory.replaceAll(decoded.items)
            writeClipboardJsonToDisk()
            val pinnedCount = decoded.items.count { it.isPinned }
            FolderBackupResult(
                success = true,
                message = "Imported ${decoded.items.size} clip(s) ($pinnedCount pinned) and synced to BornoVoice/Clipboard/$CLIPBOARD_FILE_NAME",
                filePath = clipboardFilePath
            )
        } catch (e: Exception) {
            FolderBackupResult(
                success = false,
                message = "Clipboard import failed: ${e.message ?: "Invalid JSON"}"
            )
        }
    }

    // -------------------------------------------------------------------------
    // Manual Suggestions Save / Restore
    // -------------------------------------------------------------------------

    suspend fun saveSuggestionsNow(): FolderBackupResult = withContext(Dispatchers.IO) {
        val wordCount = userDictionary.words.value.size
        if (writeSuggestionsJsonToDisk()) {
            _lastAutoSaveMs.value = System.currentTimeMillis()
            val folderNotice = if (isUsingPublicStorage) {
                "/storage/emulated/0/BornoVoice/Suggestion/suggestion.json"
            } else {
                "app backup folder (grant Storage Access in Permissions for /storage/emulated/0/BornoVoice)"
            }
            FolderBackupResult(
                success = true,
                message = "Saved $wordCount learned word(s) to $folderNotice",
                filePath = suggestionFilePath
            )
        } else {
            FolderBackupResult(
                success = false,
                message = "Failed to save suggestions JSON backup.",
                filePath = suggestionFilePath
            )
        }
    }

    suspend fun restoreSuggestionsFromFolder(): FolderBackupResult = withContext(Dispatchers.IO) {
        try {
            val file = findExistingSuggestionFile()
            if (file == null || !file.exists() || file.length() == 0L) {
                return@withContext FolderBackupResult(
                    success = false,
                    message = "No backup found yet in BornoVoice/Suggestion/$SUGGESTION_FILE_NAME.",
                    filePath = suggestionFilePath
                )
            }
            val raw = file.readText(Charsets.UTF_8)
            val decoded = DataFolderBackupCodecs.decodeSuggestions(raw)
            userDictionary.replaceAll(decoded.words, decoded.deletedWords)
            FolderBackupResult(
                success = true,
                message = "Restored ${decoded.words.size} learned word(s) from ${file.absolutePath}",
                filePath = suggestionFilePath
            )
        } catch (e: Exception) {
            FolderBackupResult(
                success = false,
                message = "Suggestions restore failed: ${e.message ?: "Invalid JSON"}",
                filePath = suggestionFilePath
            )
        }
    }

    suspend fun restoreSuggestionsFromUri(uri: Uri): FolderBackupResult = withContext(Dispatchers.IO) {
        try {
            val raw = appContext.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: return@withContext FolderBackupResult(
                    success = false,
                    message = "Unable to read selected suggestions JSON file."
                )
            val decoded = DataFolderBackupCodecs.decodeSuggestions(raw)
            userDictionary.replaceAll(decoded.words, decoded.deletedWords)
            writeSuggestionsJsonToDisk()
            FolderBackupResult(
                success = true,
                message = "Imported ${decoded.words.size} learned word(s) and synced to BornoVoice/Suggestion/$SUGGESTION_FILE_NAME",
                filePath = suggestionFilePath
            )
        } catch (e: Exception) {
            FolderBackupResult(
                success = false,
                message = "Suggestions import failed: ${e.message ?: "Invalid JSON"}"
            )
        }
    }
}
