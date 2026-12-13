package com.offlinevoice.android.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.offlinevoice.core.keyboard.BornoVoiceBackupPayload
import com.offlinevoice.core.keyboard.KeyboardBackupCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BackupOperationResult(
    val success: Boolean,
    val message: String,
    val filePathDisplay: String? = null
)

/**
 * Zero-permission Storage Access Framework (SAF) Backup & Restore manager for BornoVoice.
 * Exports and imports `.json` backups containing keyboard preferences, custom dictionary words,
 * recent emojis, skin tone, and clipboard history.
 */
class KeyboardBackupManager(
    context: Context,
    private val keyboardPreferences: KeyboardPreferencesRepository,
    private val userDictionary: UserDictionaryStore,
    private val clipboardHistory: ClipboardHistoryStore
) {
    companion object {
        const val DEFAULT_BACKUP_FILENAME = "BornoVoice_Backup.json"
    }

    private val appContext = context.applicationContext

    suspend fun exportToUri(uri: Uri): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            val payload = BornoVoiceBackupPayload(
                version = 1,
                exportedAtMs = System.currentTimeMillis(),
                settings = keyboardPreferences.settings.value,
                customDictionary = userDictionary.words.value,
                clipboardHistory = clipboardHistory.items.value,
                recentEmojis = keyboardPreferences.recentEmojis.value,
                skinTone = keyboardPreferences.skinTone.value
            )
            val json = KeyboardBackupCodec.encode(payload)
            val out = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: return@withContext BackupOperationResult(
                    success = false,
                    message = "Unable to open destination file for writing."
                )
            out.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(json)
                writer.flush()
            }
            val displayPath = resolveHumanReadablePath(uri)
            BackupOperationResult(
                success = true,
                message = "Backup exported (${payload.customDictionary.size} custom words, ${payload.clipboardHistory.size} clips).",
                filePathDisplay = displayPath
            )
        } catch (e: Exception) {
            BackupOperationResult(
                success = false,
                message = "Export failed: ${e.message ?: "Unknown error"}"
            )
        }
    }

    suspend fun importFromUri(uri: Uri): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: return@withContext BackupOperationResult(
                    success = false,
                    message = "Unable to open selected backup file."
                )
            val rawJson = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (rawJson.isBlank()) {
                return@withContext BackupOperationResult(
                    success = false,
                    message = "Selected backup file is empty."
                )
            }
            val payload = KeyboardBackupCodec.decode(rawJson)
            keyboardPreferences.replaceAllFromBackup(
                restoredSettings = payload.settings,
                restoredRecentEmojis = payload.recentEmojis,
                restoredSkinTone = payload.skinTone
            )
            userDictionary.replaceAll(payload.customDictionary)
            clipboardHistory.replaceAll(payload.clipboardHistory)

            val displayPath = resolveHumanReadablePath(uri)
            BackupOperationResult(
                success = true,
                message = "Backup restored (${payload.customDictionary.size} custom words, ${payload.clipboardHistory.size} clips).",
                filePathDisplay = displayPath
            )
        } catch (e: Exception) {
            BackupOperationResult(
                success = false,
                message = "Import failed: ${e.message ?: "Invalid BornoVoice JSON backup."}"
            )
        }
    }

    private fun resolveHumanReadablePath(uri: Uri): String {
        // 1. Try DocumentId extraction for ExternalStorageProvider (e.g. primary:Download/BornoVoice_Backup.json)
        try {
            if (DocumentsContract.isDocumentUri(appContext, uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                if (docId.startsWith("primary:", ignoreCase = true)) {
                    val relPath = docId.substringAfter(":")
                    return "/storage/emulated/0/$relPath"
                }
                if (docId.startsWith("raw:", ignoreCase = true)) {
                    return docId.substringAfter(":")
                }
                if (uri.authority == "com.android.providers.downloads.documents") {
                    val fileName = queryDisplayName(uri) ?: DEFAULT_BACKUP_FILENAME
                    return "/storage/emulated/0/Download/$fileName"
                }
            }
        } catch (_: Exception) {
        }

        // 2. Fallback to display name or decoded URI path
        val displayName = queryDisplayName(uri)
        val decodedPath = uri.path?.takeIf { it.isNotBlank() }
        return when {
            decodedPath != null && displayName != null && !decodedPath.endsWith(displayName) ->
                "$decodedPath/$displayName"
            displayName != null -> displayName
            else -> uri.toString()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                val colIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (colIdx >= 0 && c.moveToFirst()) c.getString(colIdx) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
