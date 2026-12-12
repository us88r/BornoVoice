package com.offlinevoice.core

import java.io.File

/**
 * Pure-JVM directory inspector for quantized Whisper ONNX model files.
 * Works identically on Android internal storage (filesDir/models) and desktop filesystems.
 */
object ModelDirectoryInspector {

    fun inspect(modelsDir: File): ModelFilesStatus {
        val existingFiles = if (modelsDir.exists() && modelsDir.isDirectory) {
            modelsDir.listFiles()?.filter { it.isFile && it.length() > 0L }.orEmpty()
        } else {
            emptyList()
        }

        val encoderFile = findMatchingFile(existingFiles, WhisperModelSpec.ENCODER_ALIASES, ModelFileSlot.ENCODER)
        val decoderFile = findMatchingFile(existingFiles, WhisperModelSpec.DECODER_ALIASES, ModelFileSlot.DECODER)
        val tokensFile = findMatchingFile(existingFiles, WhisperModelSpec.TOKENS_ALIASES, ModelFileSlot.TOKENS)

        val entries = listOf(
            buildEntry(ModelFileSlot.ENCODER, encoderFile),
            buildEntry(ModelFileSlot.DECODER, decoderFile),
            buildEntry(ModelFileSlot.TOKENS, tokensFile)
        )

        return ModelFilesStatus(
            directoryPath = modelsDir.absolutePath,
            encoderPath = encoderFile?.absolutePath,
            decoderPath = decoderFile?.absolutePath,
            tokensPath = tokensFile?.absolutePath,
            files = entries
        )
    }

    private fun findMatchingFile(
        files: List<File>,
        preferredNames: List<String>,
        slot: ModelFileSlot
    ): File? {
        for (preferred in preferredNames) {
            val exact = files.firstOrNull { it.name.equals(preferred, ignoreCase = true) }
            if (exact != null) return exact
        }
        return files.firstOrNull { WhisperModelSpec.classifyFileName(it.name) == slot }
    }

    private fun buildEntry(slot: ModelFileSlot, file: File?): ModelFileEntry {
        return ModelFileEntry(
            slot = slot,
            expectedFileName = slot.canonicalFileName,
            resolvedFileName = file?.name,
            exists = file != null && file.exists() && file.length() > 0L,
            sizeBytes = file?.length() ?: 0L
        )
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format("%.1f MB", mb)
            kb >= 1.0 -> String.format("%.1f KB", kb)
            else -> "$bytes B"
        }
    }
}
