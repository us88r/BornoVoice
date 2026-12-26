package com.offlinevoice.android.suggestion

import android.content.res.AssetManager
import android.util.Log
import org.json.JSONObject
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.TensorBuffer
import com.google.ai.edge.litert.TensorType

private const val TAG = "LiteRTSuggestionEngine"

/** A single ranked next-word candidate returned by [LiteRTSuggestionEngine.predict]. */
data class NextWordSuggestion(
    val word: String,
    val score: Float,
    val tokenId: Int,
)

/** Location of the `.tflite` next-word prediction model. */
sealed interface LiteRTModelSource {
    data class FromAsset(val assetManager: AssetManager, val assetPath: String) : LiteRTModelSource
    data class FromFile(val filePath: String) : LiteRTModelSource
}

/**
 * Offline next-word suggestion helper backed by Google AI Edge LiteRT's `CompiledModel` API.
 *
 * The model is expected to consume token IDs (INT32 by default, also supports INT64 / FLOAT / INT8)
 * and produce per-vocabulary scores (FLOAT by default). Supply the matching vocabulary so text can
 * be encoded into token IDs and output scores decoded back into words.
 *
 * Buffers are created once via [CompiledModel.createInputBuffers] /
 * [CompiledModel.createOutputBuffers] and reused on every [run] call. Inference is synchronized
 * because those buffers are shared across calls.
 */
class LiteRTSuggestionEngine(
    modelSource: LiteRTModelSource,
    accelerator: Accelerator = Accelerator.CPU,
    private val vocabulary: List<String> = emptyList(),
    private val maxSequenceLength: Int = BUNDLED_SEQUENCE_LENGTH,
    private val padTokenId: Int = BUNDLED_PAD_TOKEN_ID,
    private val fallbackToCpu: Boolean = true,
) : AutoCloseable {

    private val tokenToId: Map<String, Int> = vocabulary
        .mapIndexed { index, token -> token.trim().lowercase() to index }
        .toMap()

    private val compileModel: CompiledModel = compile(modelSource, accelerator, fallbackToCpu)

    private val inputBuffers: List<TensorBuffer>
    private val outputBuffers: List<TensorBuffer>

    @Volatile
    private var closed: Boolean = false

    init {
        try {
            inputBuffers = compileModel.createInputBuffers()
            outputBuffers = compileModel.createOutputBuffers()
        } catch (error: Exception) {
            compileModel.close()
            throw error
        }
    }

    private val inputElementType: TensorType.ElementType by lazy {
        runCatching { compileModel.getInputTensorType("").elementType }
            .getOrDefault(TensorType.ElementType.INT)
    }

    private val outputElementType: TensorType.ElementType by lazy {
        runCatching { compileModel.getOutputTensorType("").elementType }
            .getOrDefault(TensorType.ElementType.FLOAT)
    }

    /** Number of elements expected by the first input tensor (product of its dimensions). */
    private val inputElementCount: Int by lazy {
        val dimensions = runCatching { compileModel.getInputTensorType("").layout?.dimensions }.getOrNull()
        val elementCount = dimensions?.fold(1) { acc, dim -> acc * dim } ?: -1
        if (dimensions != null && dimensions.isNotEmpty() && dimensions.all { it > 0 } && elementCount > 0) {
            elementCount
        } else {
            maxSequenceLength.coerceAtLeast(1)
        }
    }

    /**
     * Encodes [text] into token IDs, runs the compiled model and returns ranked next-word candidates.
     */
    fun predict(text: String, topK: Int = 5): List<NextWordSuggestion> {
        val scores = predictScores(text)
        return rankScores(scores, topK)
    }

    /** Encodes [text] and returns the raw output scores without vocabulary decoding. */
    fun predictScores(text: String): FloatArray = run(encodeText(text))

    /**
     * Writes [inputTokenIds] into the prepared input buffers, invokes
     * `compileModel.run(inputBuffers, outputBuffers)` and returns the decoded output scores.
     */
    @Synchronized
    fun run(inputTokenIds: IntArray): FloatArray {
        check(!closed) { "LiteRTSuggestionEngine has already been closed" }
        val exactIds = fitToInputShape(inputTokenIds)
        val inputBuffer = inputBuffers.firstOrNull()
            ?: throw IllegalStateException("LiteRT model has no input tensors")
        writeInput(inputBuffer, exactIds)

        compileModel.run(inputBuffers, outputBuffers)

        return readOutput()
    }

    /** Number of input tensors created for the loaded model. */
    fun inputBufferCount(): Int = inputBuffers.size

    /** Number of output tensors created for the loaded model. */
    fun outputBufferCount(): Int = outputBuffers.size

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        inputBuffers.forEach { runCatching { it.close() } }
        outputBuffers.forEach { runCatching { it.close() } }
        runCatching { compileModel.close() }
    }

    private fun writeInput(buffer: TensorBuffer, tokens: IntArray) {
        when (inputElementType) {
            TensorType.ElementType.INT -> buffer.writeInt(tokens)
            TensorType.ElementType.INT64 -> buffer.writeLong(LongArray(tokens.size) { tokens[it].toLong() })
            TensorType.ElementType.FLOAT -> buffer.writeFloat(FloatArray(tokens.size) { tokens[it].toFloat() })
            TensorType.ElementType.INT8 -> buffer.writeInt8(ByteArray(tokens.size) { tokens[it].toByte() })
            TensorType.ElementType.BOOLEAN -> error("LiteRT next-word model cannot use BOOLEAN input tensors")
        }
    }

    private fun readOutput(): FloatArray {
        val outputBuffer = outputBuffers.firstOrNull()
            ?: throw IllegalStateException("LiteRT model has no output tensors")
        return when (outputElementType) {
            TensorType.ElementType.FLOAT -> outputBuffer.readFloat()
            TensorType.ElementType.INT -> outputBuffer.readInt().map { it.toFloat() }.toFloatArray()
            TensorType.ElementType.INT64 -> outputBuffer.readLong().map { it.toFloat() }.toFloatArray()
            TensorType.ElementType.INT8 -> outputBuffer.readInt8().map { it.toFloat() }.toFloatArray()
            TensorType.ElementType.BOOLEAN -> outputBuffer.readBoolean().map { if (it) 1f else 0f }.toFloatArray()
        }
    }

    private fun encodeText(text: String): IntArray {
        require(vocabulary.isNotEmpty()) {
            "A vocabulary list is required to encode text into LiteRT token IDs."
        }
        // Split on whitespace so tokens that carry trailing punctuation (e.g. "না।") match
        // the word-level vocabulary. Unknown words map to the model's <oov> / pad token ID.
        val tokenIds = text.trim()
            .split(whitespacePattern)
            .filter { it.isNotEmpty() }
            .map { tokenToId[it.lowercase()] ?: padTokenId }
            .toList()
        return fitToInputShape(tokenIds.toIntArray())
    }

    private fun fitToInputShape(tokens: IntArray): IntArray {
        val size = inputElementCount
        val exact = IntArray(size) { padTokenId }
        tokens.takeLast(size).toIntArray().copyInto(exact)
        return exact
    }

    private fun rankScores(scores: FloatArray, topK: Int): List<NextWordSuggestion> {
        if (topK <= 0 || scores.isEmpty()) return emptyList()
        return scores.indices
            .sortedByDescending { scores[it] }
            .take(topK)
            .mapNotNull { tokenId ->
                val word = vocabulary.getOrNull(tokenId)?.takeIf { isValidSuggestion(it) }
                    ?: return@mapNotNull null
                NextWordSuggestion(word = word, score = scores[tokenId], tokenId = tokenId)
            }
    }

    private fun isValidSuggestion(token: String): Boolean =
        token.isNotBlank() && !(token.startsWith("<") && token.endsWith(">"))

    companion object {
        /** Asset name of the bundled Bengali next-word prediction LiteRT model. */
        const val BUNDLED_MODEL_ASSET = "next_word.tflite"

        /** Asset name of the word-to-ID vocabulary matching [BUNDLED_MODEL_ASSET]. */
        const val BUNDLED_VOCABULARY_ASSET = "word_index.json"

        /** Input sequence length expected by the bundled model (INT32 [1, 199]). */
        const val BUNDLED_SEQUENCE_LENGTH = 199

        /** Padding / unknown token ID used by the bundled model's vocabulary. */
        const val BUNDLED_PAD_TOKEN_ID = 1

        private val whitespacePattern = Regex("""\s+""")

        /**
         * Loads the bundled Bengali next-word prediction model (`next_word.tflite`) together with
         * its matching `word_index.json` vocabulary from [assetManager]. Uses GPU when available
         * and falls back to CPU automatically.
         */
        fun createBundled(
            assetManager: AssetManager,
            accelerator: Accelerator = Accelerator.GPU,
        ): LiteRTSuggestionEngine = LiteRTSuggestionEngine(
            modelSource = LiteRTModelSource.FromAsset(assetManager, BUNDLED_MODEL_ASSET),
            accelerator = accelerator,
            vocabulary = loadVocabularyFromJson(assetManager, BUNDLED_VOCABULARY_ASSET),
            maxSequenceLength = BUNDLED_SEQUENCE_LENGTH,
            padTokenId = BUNDLED_PAD_TOKEN_ID,
        )

        /** Loads a vocabulary file with one token per line; line number is the token ID. */
        fun loadVocabulary(assetManager: AssetManager, assetPath: String): List<String> =
            assetManager.open(assetPath).bufferedReader().useLines { lines ->
                lines.map { it.trim() }.filter { it.isNotEmpty() }.toList()
            }

        /**
         * Loads a JSON word-to-ID vocabulary (such as the bundled `word_index.json`) into a
         * list indexed by token ID, so index N is the word with ID N.
         */
        fun loadVocabularyFromJson(assetManager: AssetManager, assetPath: String): List<String> {
            val json = assetManager.open(assetPath).bufferedReader().use { it.readText() }
            val entries = JSONObject(json)
            var maxId = -1
            val pairs = ArrayList<Pair<Int, String>>(entries.length())
            for (word in entries.keys()) {
                val id = entries.getInt(word)
                pairs.add(id to word)
                if (id > maxId) maxId = id
            }
            require(maxId >= 0) { "Vocabulary $assetPath contains no token IDs" }
            val ordered = MutableList(maxId + 1) { "<pad>" }
            pairs.forEach { (id, word) -> ordered[id] = word }
            return ordered
        }

        private fun compile(
            source: LiteRTModelSource,
            accelerator: Accelerator,
            fallbackToCpu: Boolean,
        ): CompiledModel {
            fun build(acc: Accelerator): CompiledModel {
                val options = CompiledModel.Options(acc)
                return when (source) {
                    is LiteRTModelSource.FromAsset ->
                        CompiledModel.create(source.assetManager, source.assetPath, options)
                    is LiteRTModelSource.FromFile ->
                        CompiledModel.create(source.filePath, options)
                }
            }

            return if (accelerator == Accelerator.GPU && fallbackToCpu) {
                runCatching { build(Accelerator.GPU) }.getOrElse { gpuError ->
                    Log.w(TAG, "LiteRT GPU compilation failed; falling back to CPU", gpuError)
                    build(Accelerator.CPU)
                }
            } else {
                build(accelerator)
            }
        }
    }
}
