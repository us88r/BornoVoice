package com.offlinevoice.android.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.offlinevoice.core.ModelDirectoryInspector
import com.offlinevoice.core.ModelFileSlot
import com.offlinevoice.core.ModelFilesStatus
import com.offlinevoice.core.WhisperModelSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

data class ModelImportResult(
    val importedFiles: List<String>,
    val skippedFiles: List<String>,
    val status: ModelFilesStatus,
    val message: String
)

/**
 * Manages local Whisper ONNX model storage inside Android internal storage (`filesDir/models/`).
 * Supports copying bundled models from APK assets (`assets/models/`) or importing files/folders
 * from local device storage via Android Storage Access Framework (zero storage permissions needed).
 */
class ModelFileManager(private val context: Context) {

    val modelsDir: File
        get() = File(context.filesDir, WhisperModelSpec.MODEL_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    private val _status = MutableStateFlow(ModelDirectoryInspector.inspect(modelsDir))
    val status: StateFlow<ModelFilesStatus> = _status.asStateFlow()

    fun refreshStatus(): ModelFilesStatus {
        val current = ModelDirectoryInspector.inspect(modelsDir)
        _status.value = current
        return current
    }

    /**
     * Checks `assets/models/` (and root `assets/`) for bundled Whisper ONNX files and copies
     * them into `filesDir/models/`.
     */
    suspend fun copyModelsFromAssets(
        onProgress: (String) -> Unit = {}
    ): ModelImportResult = withContext(Dispatchers.IO) {
        val imported = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        val candidateFolders = listOf(WhisperModelSpec.MODEL_DIR_NAME, "")
        val assetManager = context.assets

        for (folder in candidateFolders) {
            val entries = try {
                assetManager.list(folder)?.toList().orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
            for (name in entries) {
                val slot = WhisperModelSpec.classifyFileName(name) ?: continue
                val assetPath = if (folder.isEmpty()) name else "$folder/$name"
                val destFile = File(modelsDir, slot.canonicalFileName)
                try {
                    onProgress("Copying ${slot.canonicalFileName} from assets…")
                    assetManager.open(assetPath).use { input ->
                        writeStreamAtomically(input, destFile)
                    }
                    imported += slot.canonicalFileName
                } catch (_: Exception) {
                    skipped += name
                }
            }
            if (imported.size >= ModelFileSlot.entries.size) break
        }

        val updated = refreshStatus()
        val message = when {
            imported.isNotEmpty() && updated.isReady ->
                "Copied ${imported.size} model files from assets. Offline Whisper is ready."
            imported.isNotEmpty() ->
                "Copied ${imported.joinToString(", ")}. Missing: ${updated.missingFileNames.joinToString(", ")}."
            else ->
                "No Whisper ONNX files found in APK assets/models/. Use Import Files or Import Folder below."
        }
        ModelImportResult(imported, skipped, updated, message)
    }

    /**
     * Imports user-selected model files via Storage Access Framework (`OpenMultipleDocuments`).
     */
    suspend fun importFromUris(
        uris: List<Uri>,
        onProgress: (String) -> Unit = {}
    ): ModelImportResult = withContext(Dispatchers.IO) {
        val imported = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        for (uri in uris) {
            val displayName = resolveDisplayName(uri)
            val slot = displayName?.let { WhisperModelSpec.classifyFileName(it) }
            if (slot == null) {
                skipped += (displayName ?: uri.lastPathSegment ?: "unknown")
                continue
            }
            val destFile = File(modelsDir, slot.canonicalFileName)
            try {
                onProgress("Importing ${slot.canonicalFileName}…")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    writeStreamAtomically(input, destFile)
                    imported += slot.canonicalFileName
                } ?: run {
                    skipped += displayName
                }
            } catch (_: Exception) {
                skipped += displayName
            }
        }

        val updated = refreshStatus()
        val message = buildImportMessage(imported, skipped, updated)
        ModelImportResult(imported, skipped, updated, message)
    }

    /**
     * Scans a user-selected directory via Storage Access Framework (`OpenDocumentTree`)
     * and imports matching Whisper ONNX encoder, decoder, and tokens files.
     */
    suspend fun importFromTreeUri(
        treeUri: Uri,
        onProgress: (String) -> Unit = {}
    ): ModelImportResult = withContext(Dispatchers.IO) {
        val imported = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        val tree = DocumentFile.fromTreeUri(context, treeUri)
        if (tree == null || !tree.isDirectory) {
            val current = refreshStatus()
            return@withContext ModelImportResult(
                importedFiles = emptyList(),
                skippedFiles = emptyList(),
                status = current,
                message = "Could not read selected folder."
            )
        }

        for (doc in tree.listFiles()) {
            if (!doc.isFile) continue
            val name = doc.name ?: continue
            val slot = WhisperModelSpec.classifyFileName(name) ?: continue
            val destFile = File(modelsDir, slot.canonicalFileName)
            try {
                onProgress("Copying ${slot.canonicalFileName}…")
                context.contentResolver.openInputStream(doc.uri)?.use { input ->
                    writeStreamAtomically(input, destFile)
                    imported += slot.canonicalFileName
                } ?: run {
                    skipped += name
                }
            } catch (_: Exception) {
                skipped += name
            }
        }

        val updated = refreshStatus()
        val message = buildImportMessage(imported, skipped, updated)
        ModelImportResult(imported, skipped, updated, message)
    }

    private fun buildImportMessage(
        imported: List<String>,
        skipped: List<String>,
        status: ModelFilesStatus
    ): String {
        return when {
            imported.isNotEmpty() && status.isReady ->
                "Imported ${imported.distinct().size} file(s). Offline Whisper ONNX is ready."
            imported.isNotEmpty() ->
                "Imported ${imported.distinct().joinToString(", ")}. Still missing: ${status.missingFileNames.joinToString(", ")}."
            skipped.isNotEmpty() ->
                "Selected files did not match Whisper filenames (small-encoder.int8.onnx, small-decoder.int8.onnx, small-tokens.txt)."
            else ->
                "No matching Whisper ONNX files found in selection."
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun writeStreamAtomically(input: InputStream, destination: File) {
        destination.parentFile?.mkdirs()
        val tempFile = File(destination.parentFile, "${destination.name}.tmp")
        try {
            tempFile.outputStream().buffered().use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
            if (destination.exists()) {
                destination.delete()
            }
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(destination, overwrite = true)
                tempFile.delete()
            }
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }
}
