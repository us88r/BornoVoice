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
import java.util.concurrent.atomic.AtomicBoolean

data class FolderBackupResult(
    val success: Boolean,
    val message: String,
    val filePath: String? = null
)

/**
 * Dedicated local folder backup & auto-save manager for BornoVoice:
 * - Primary persistent storage (survives app uninstall): `/storage/emulated/0/BornoVoice/`
 *   - `Clipboard/clipboard.json`
 *   - `Suggestion/suggestion.json`
 *
 * Strict data-safety rules:
 * 1. Never writes empty JSON backups on app launch, reinstall, permission grant, or restore.
 * 2. Never lets an empty or smaller in-memory state overwrite a richer existing backup on disk.
 * 3. Always picks the valid candidate backup file with the most actual items/words (ignoring empty skeletons).
 * 4. Restore parses and validates JSON first before merging into memory and committing to SharedPreferences.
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

    private data class CandidateClipboard(
        val file: File,
        val data: ClipboardBackupData,
        val isPublic: Boolean,
        val byteSize: Long
    )

    private data class CandidateSuggestions(
        val file: File,
        val data: SuggestionsBackupData,
        val isPublic: Boolean,
        val byteSize: Long
    )

    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioLock = Any()
    private val isRestoring = AtomicBoolean(false)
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
        get() = File(resolveActiveBornoVoiceRoot(), CLIPBOARD_SUBDIR).apply {
            if (isUsingPublicStorage) runCatching { mkdirs() }
        }

    val suggestionDir: File
        get() = File(resolveActiveBornoVoiceRoot(), SUGGESTION_SUBDIR).apply {
            if (isUsingPublicStorage) runCatching { mkdirs() }
        }

    val clipboardFile: File
        get() = File(clipboardDir, CLIPBOARD_FILE_NAME)

    val suggestionFile: File
        get() = File(suggestionDir, SUGGESTION_FILE_NAME)

    private val publicClipboardFile: File
        get() = File(File(publicBornoVoiceRoot(), CLIPBOARD_SUBDIR), CLIPBOARD_FILE_NAME)

    private val publicSuggestionFile: File
        get() = File(File(publicBornoVoiceRoot(), SUGGESTION_SUBDIR), SUGGESTION_FILE_NAME)

    val clipboardFilePath: String
        get() = if (hasPublicStoragePermission()) publicClipboardFile.absolutePath else clipboardFile.absolutePath

    val suggestionFilePath: String
        get() = if (hasPublicStoragePermission()) publicSuggestionFile.absolutePath else suggestionFile.absolutePath

    private val _lastAutoSaveMs = MutableStateFlow<Long?>(null)
    val lastAutoSaveMs: StateFlow<Long?> = _lastAutoSaveMs.asStateFlow()

    init {
        if (hasPublicStoragePermission()) {
            runCatching {
                publicClipboardFile.parentFile?.mkdirs()
                publicSuggestionFile.parentFile?.mkdirs()
            }
        }
        bootstrapFromFoldersIfNeeded()
        startAutoSaveScheduler()
    }

    /**
     * Called when returning from System Settings (e.g. after granting MANAGE_EXTERNAL_STORAGE).
     * ALWAYS attempts to load existing non-empty backups from `/storage/emulated/0/BornoVoice/`
     * FIRST before attempting any guarded sync so existing files are never wiped after reinstall.
     */
    fun syncToPublicStorageIfReady() {
        ioScope.launch {
            if (!hasPublicStoragePermission()) return@launch
            runCatching {
                publicClipboardFile.parentFile?.mkdirs()
                publicSuggestionFile.parentFile?.mkdirs()
            }
            // Step 1: Read & merge any existing persistent backups first
            bootstrapFromFoldersSync()

            // Step 2: Only write if in-memory data is non-empty AND won't shrink any existing file
            saveAllSilently(allowShrink = false)
        }
    }

    private fun bootstrapFromFoldersIfNeeded() {
        ioScope.launch {
            bootstrapFromFoldersSync()
        }
    }

    private fun bootstrapFromFoldersSync() {
        if (!isRestoring.compareAndSet(false, true)) return
        try {
            synchronized(ioLock) {
                // Clipboard: load existing richer backup if memory is empty or smaller
                try {
                    val bestClip = findBestClipboardCandidate()
                    val currentClipCount = clipboardHistory.items.value.size
                    if (bestClip != null && bestClip.data.items.isNotEmpty() &&
                        (currentClipCount == 0 || bestClip.data.items.size > currentClipCount)
                    ) {
                        clipboardHistory.mergeAll(bestClip.data.items, syncDisk = true)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Clipboard bootstrap skipped: ${e.message}")
                }

                // Suggestions: load existing richer backup if memory is empty or smaller
                try {
                    val bestSug = findBestSuggestionsCandidate()
                    val currentWordCount = userDictionary.words.value.size
                    val currentDeletedCount = userDictionary.deletedWords.value.size
                    if (bestSug != null &&
                        (bestSug.data.words.isNotEmpty() || bestSug.data.deletedWords.isNotEmpty()) &&
                        (currentWordCount == 0 && currentDeletedCount == 0 ||
                            bestSug.data.words.size > currentWordCount)
                    ) {
                        userDictionary.mergeAll(
                            bestSug.data.words,
                            bestSug.data.deletedWords,
                            syncDisk = true
                        )
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Suggestion bootstrap skipped: ${e.message}")
                }
            }
        } finally {
            isRestoring.set(false)
        }
    }

    private fun clipboardCandidateFiles(): List<Pair<File, Boolean>> = listOf(
        File(File(publicBornoVoiceRoot(), CLIPBOARD_SUBDIR), CLIPBOARD_FILE_NAME) to true,
        File(File(publicBornoVoiceRoot(), CLIPBOARD_SUBDIR), LEGACY_CLIPBOARD_FILE_NAME) to true,
        File(File(appFallbackBornoVoiceRoot(), CLIPBOARD_SUBDIR), CLIPBOARD_FILE_NAME) to false,
        File(File(appFallbackBornoVoiceRoot(), CLIPBOARD_SUBDIR), LEGACY_CLIPBOARD_FILE_NAME) to false
    )

    private fun suggestionCandidateFiles(): List<Pair<File, Boolean>> = listOf(
        File(File(publicBornoVoiceRoot(), SUGGESTION_SUBDIR), SUGGESTION_FILE_NAME) to true,
        File(File(publicBornoVoiceRoot(), SUGGESTION_SUBDIR), LEGACY_SUGGESTION_FILE_NAME) to true,
        File(File(appFallbackBornoVoiceRoot(), SUGGESTION_SUBDIR), SUGGESTION_FILE_NAME) to false,
        File(File(appFallbackBornoVoiceRoot(), SUGGESTION_SUBDIR), LEGACY_SUGGESTION_FILE_NAME) to false
    )

    /**
     * Scans all candidate files and selects the valid parsed backup with the MOST actual items
     * (never stops at an empty 119B JSON skeleton when a richer backup exists).
     */
    private fun findBestClipboardCandidate(): CandidateClipboard? {
        val parsed = clipboardCandidateFiles().mapNotNull { (file, isPublic) ->
            parseClipboardCandidate(file, isPublic)
        }
        return parsed.maxWithOrNull(
            compareBy<CandidateClipboard> { it.data.items.size }
                .thenBy { it.byteSize }
                .thenBy { it.data.savedAtMs }
                .thenBy { if (it.isPublic) 1 else 0 }
        )
    }

    private fun findBestSuggestionsCandidate(): CandidateSuggestions? {
        val parsed = suggestionCandidateFiles().mapNotNull { (file, isPublic) ->
            parseSuggestionsCandidate(file, isPublic)
        }
        return parsed.maxWithOrNull(
            compareBy<CandidateSuggestions> { it.data.words.size }
                .thenBy { it.data.deletedWords.size }
                .thenBy { it.byteSize }
                .thenBy { it.data.savedAtMs }
                .thenBy { if (it.isPublic) 1 else 0 }
        )
    }

    private fun parseClipboardCandidate(file: File, isPublic: Boolean): CandidateClipboard? {
        return try {
            if (!file.exists() || !file.canRead()) return null
            val len = file.length()
            if (len <= 0L) return null
            val raw = file.readText(Charsets.UTF_8)
            val data = DataFolderBackupCodecs.decodeClipboard(raw)
            CandidateClipboard(file = file, data = data, isPublic = isPublic, byteSize = len)
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring unreadable clipboard backup ${file.absolutePath}: ${e.message}")
            null
        }
    }

    private fun parseSuggestionsCandidate(file: File, isPublic: Boolean): CandidateSuggestions? {
        return try {
            if (!file.exists() || !file.canRead()) return null
            val len = file.length()
            if (len <= 0L) return null
            val raw = file.readText(Charsets.UTF_8)
            val data = DataFolderBackupCodecs.decodeSuggestions(raw)
            CandidateSuggestions(file = file, data = data, isPublic = isPublic, byteSize = len)
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring unreadable suggestion backup ${file.absolutePath}: ${e.message}")
            null
        }
    }

    private fun existingClipboardCountOnDisk(): Int {
        val best = findBestClipboardCandidate()
        return best?.data?.items?.size ?: 0
    }

    private fun existingSuggestionWordCountOnDisk(): Int {
        val best = findBestSuggestionsCandidate()
        return best?.data?.words?.size ?: 0
    }

    /**
     * Runs an automatic guarded background save every 5 minutes.
     * Delays the full interval before its first run so fresh installs never race with restore.
     */
    private fun startAutoSaveScheduler() {
        autoSaveJob?.cancel()
        autoSaveJob = ioScope.launch {
            delay(AUTO_SAVE_INTERVAL_MS)
            while (isActive) {
                if (!isRestoring.get()) {
                    saveAllSilently(allowShrink = false)
                }
                delay(AUTO_SAVE_INTERVAL_MS)
            }
        }
    }

    fun triggerSuggestionSaveAsync(allowShrink: Boolean = false) {
        ioScope.launch {
            if (!isRestoring.get()) {
                writeSuggestionsJsonToDisk(allowShrink = allowShrink)
            }
        }
    }

    fun triggerClipboardSaveAsync(allowShrink: Boolean = false) {
        ioScope.launch {
            if (!isRestoring.get()) {
                writeClipboardJsonToDisk(allowShrink = allowShrink)
            }
        }
    }

    private fun saveAllSilently(allowShrink: Boolean = false) {
        val clipOk = writeClipboardJsonToDisk(allowShrink = allowShrink)
        val sugOk = writeSuggestionsJsonToDisk(allowShrink = allowShrink)
        if (clipOk || sugOk) {
            _lastAutoSaveMs.value = System.currentTimeMillis()
        }
    }

    private fun writeClipboardJsonToDisk(allowShrink: Boolean = false): Boolean {
        if (isRestoring.get()) return false
        return synchronized(ioLock) {
            try {
                val items = clipboardHistory.items.value
                val existingCount = existingClipboardCountOnDisk()
                if (!DataFolderBackupCodecs.shouldWriteBackup(
                        newItemCount = items.size,
                        existingItemCount = existingCount,
                        allowShrink = allowShrink,
                        allowCreateEmpty = false
                    )
                ) {
                    Log.i(
                        TAG,
                        "Skipped clipboard backup write (memory=${items.size}, disk=$existingCount, allowShrink=$allowShrink)"
                    )
                    return@synchronized false
                }

                val target = if (hasPublicStoragePermission()) publicClipboardFile else clipboardFile
                val now = System.currentTimeMillis()
                val payload = ClipboardBackupData(
                    version = 1,
                    savedAtMs = now,
                    items = items
                )
                val json = DataFolderBackupCodecs.encodeClipboard(payload)
                writeAtomic(target, json)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Failed saving clipboard JSON: ${e.message}")
                false
            }
        }
    }

    private fun writeSuggestionsJsonToDisk(allowShrink: Boolean = false): Boolean {
        if (isRestoring.get()) return false
        return synchronized(ioLock) {
            try {
                val words = userDictionary.words.value
                val deleted = userDictionary.deletedWords.value
                val existingWordCount = existingSuggestionWordCountOnDisk()
                if (!DataFolderBackupCodecs.shouldWriteBackup(
                        newItemCount = words.size,
                        existingItemCount = existingWordCount,
                        allowShrink = allowShrink,
                        allowCreateEmpty = false
                    )
                ) {
                    // Special case: allow saving only if there are deleted words and no richer disk file exists
                    val canSaveDeletedOnly = words.isEmpty() && deleted.isNotEmpty() && existingWordCount == 0
                    if (!canSaveDeletedOnly) {
                        Log.i(
                            TAG,
                            "Skipped suggestion backup write (memory=${words.size}, disk=$existingWordCount, allowShrink=$allowShrink)"
                        )
                        return@synchronized false
                    }
                }

                val target = if (hasPublicStoragePermission()) publicSuggestionFile else suggestionFile
                val now = System.currentTimeMillis()
                val payload = SuggestionsBackupData(
                    version = 1,
                    savedAtMs = now,
                    words = words,
                    deletedWords = deleted
                )
                val json = DataFolderBackupCodecs.encodeSuggestions(payload)
                writeAtomic(target, json)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Failed saving suggestions JSON: ${e.message}")
                false
            }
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
        if (items.isEmpty()) {
            val existingCount = synchronized(ioLock) { existingClipboardCountOnDisk() }
            val msg = if (existingCount > 0) {
                "Clipboard is currently empty. Tap Restore first so your existing backup ($existingCount clip(s)) is not overwritten."
            } else {
                "No clipboard items to back up yet."
            }
            return@withContext FolderBackupResult(
                success = false,
                message = msg,
                filePath = clipboardFilePath
            )
        }
        val pinnedCount = items.count { it.isPinned }
        if (writeClipboardJsonToDisk(allowShrink = true)) {
            _lastAutoSaveMs.value = System.currentTimeMillis()
            val folderNotice = if (isUsingPublicStorage) {
                publicClipboardFile.absolutePath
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
        isRestoring.set(true)
        try {
            val candidate = synchronized(ioLock) { findBestClipboardCandidate() }
            if (candidate == null) {
                return@withContext FolderBackupResult(
                    success = false,
                    message = "No valid backup found in BornoVoice/Clipboard/$CLIPBOARD_FILE_NAME.",
                    filePath = clipboardFilePath
                )
            }
            val items = candidate.data.items
            if (items.isEmpty()) {
                return@withContext FolderBackupResult(
                    success = false,
                    message = "Backup file (${candidate.file.name}) contains 0 clipboard items. Existing data was kept safe.",
                    filePath = candidate.file.absolutePath
                )
            }
            clipboardHistory.mergeAll(items, syncDisk = true)
            val totalNow = clipboardHistory.items.value.size
            val pinnedNow = clipboardHistory.items.value.count { it.isPinned }
            FolderBackupResult(
                success = true,
                message = "Restored ${items.size} clip(s) ($totalNow total, $pinnedNow pinned) from ${candidate.file.absolutePath}",
                filePath = candidate.file.absolutePath
            )
        } catch (e: Exception) {
            FolderBackupResult(
                success = false,
                message = "Clipboard restore failed: ${e.message ?: "Invalid JSON"}",
                filePath = clipboardFilePath
            )
        } finally {
            isRestoring.set(false)
        }
    }

    suspend fun restoreClipboardFromUri(uri: Uri): FolderBackupResult = withContext(Dispatchers.IO) {
        isRestoring.set(true)
        val decoded: ClipboardBackupData = try {
            val raw = appContext.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: return@withContext FolderBackupResult(
                    success = false,
                    message = "Unable to read selected clipboard JSON file."
                )
            val parsed = DataFolderBackupCodecs.decodeClipboard(raw)
            if (parsed.items.isEmpty()) {
                return@withContext FolderBackupResult(
                    success = false,
                    message = "Selected JSON file contains 0 clipboard items. Existing backup was not modified."
                )
            }
            clipboardHistory.mergeAll(parsed.items, syncDisk = true)
            parsed
        } catch (e: Exception) {
            return@withContext FolderBackupResult(
                success = false,
                message = "Clipboard import failed: ${e.message ?: "Invalid JSON"}"
            )
        } finally {
            isRestoring.set(false)
        }

        // Sync merged data to BornoVoice/Clipboard/ AFTER restore completes (never shrinks a richer file)
        val synced = writeClipboardJsonToDisk(allowShrink = false)
        val totalNow = clipboardHistory.items.value.size
        val pinnedNow = clipboardHistory.items.value.count { it.isPinned }
        val suffix = if (synced) {
            "and synced to $clipboardFilePath"
        } else {
            "($totalNow total in app)"
        }
        FolderBackupResult(
            success = true,
            message = "Imported ${decoded.items.size} clip(s) ($pinnedNow pinned) $suffix",
            filePath = clipboardFilePath
        )
    }

    // -------------------------------------------------------------------------
    // Manual Suggestions Save / Restore
    // -------------------------------------------------------------------------

    suspend fun saveSuggestionsNow(): FolderBackupResult = withContext(Dispatchers.IO) {
        val wordCount = userDictionary.words.value.size
        if (wordCount == 0) {
            val existingCount = synchronized(ioLock) { existingSuggestionWordCountOnDisk() }
            val msg = if (existingCount > 0) {
                "Dictionary is currently empty. Tap Restore first so your existing backup ($existingCount word(s)) is not overwritten."
            } else {
                "No learned words to back up yet."
            }
            return@withContext FolderBackupResult(
                success = false,
                message = msg,
                filePath = suggestionFilePath
            )
        }
        if (writeSuggestionsJsonToDisk(allowShrink = true)) {
            _lastAutoSaveMs.value = System.currentTimeMillis()
            val folderNotice = if (isUsingPublicStorage) {
                publicSuggestionFile.absolutePath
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
        isRestoring.set(true)
        try {
            val candidate = synchronized(ioLock) { findBestSuggestionsCandidate() }
            if (candidate == null) {
                return@withContext FolderBackupResult(
                    success = false,
                    message = "No valid backup found in BornoVoice/Suggestion/$SUGGESTION_FILE_NAME.",
                    filePath = suggestionFilePath
                )
            }
            val words = candidate.data.words
            val deleted = candidate.data.deletedWords
            if (words.isEmpty() && deleted.isEmpty()) {
                return@withContext FolderBackupResult(
                    success = false,
                    message = "Backup file (${candidate.file.name}) contains 0 learned words. Existing data was kept safe.",
                    filePath = candidate.file.absolutePath
                )
            }
            userDictionary.mergeAll(words, deleted, syncDisk = true)
            val totalNow = userDictionary.words.value.size
            FolderBackupResult(
                success = true,
                message = "Restored ${words.size} learned word(s) ($totalNow total) from ${candidate.file.absolutePath}",
                filePath = candidate.file.absolutePath
            )
        } catch (e: Exception) {
            FolderBackupResult(
                success = false,
                message = "Suggestions restore failed: ${e.message ?: "Invalid JSON"}",
                filePath = suggestionFilePath
            )
        } finally {
            isRestoring.set(false)
        }
    }

    suspend fun restoreSuggestionsFromUri(uri: Uri): FolderBackupResult = withContext(Dispatchers.IO) {
        isRestoring.set(true)
        val decoded: SuggestionsBackupData = try {
            val raw = appContext.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: return@withContext FolderBackupResult(
                    success = false,
                    message = "Unable to read selected suggestions JSON file."
                )
            val parsed = DataFolderBackupCodecs.decodeSuggestions(raw)
            if (parsed.words.isEmpty() && parsed.deletedWords.isEmpty()) {
                return@withContext FolderBackupResult(
                    success = false,
                    message = "Selected JSON file contains 0 learned words. Existing backup was not modified."
                )
            }
            userDictionary.mergeAll(parsed.words, parsed.deletedWords, syncDisk = true)
            parsed
        } catch (e: Exception) {
            return@withContext FolderBackupResult(
                success = false,
                message = "Suggestions import failed: ${e.message ?: "Invalid JSON"}"
            )
        } finally {
            isRestoring.set(false)
        }

        val synced = writeSuggestionsJsonToDisk(allowShrink = false)
        val totalNow = userDictionary.words.value.size
        val suffix = if (synced) {
            "and synced to $suggestionFilePath"
        } else {
            "($totalNow total in app)"
        }
        FolderBackupResult(
            success = true,
            message = "Imported ${decoded.words.size} learned word(s) $suffix",
            filePath = suggestionFilePath
        )
    }
}
