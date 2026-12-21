// Adapted from https://huggingface.co/JustANormalTinkerer/Hayai-OCR-v2.7-Supernova-onnx (inference_onnx.py, its
// patching, position embeddings and decoding loop)
// Copyright JustANormalTinkerer, Apache License 2.0

package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Hayai OCR v2.7 Supernova, a model that reads the whole text of one bubble from its image, for Japanese manga. On
 * test chapters it misread half as many letters as manga-ocr-charspot and kept far more numbers whole, but runs
 * about eight times slower. Its weights are under the Apache License 2.0; their int4 version, about 174 MB, is
 * downloaded the first time from JustANormalTinkerer/Hayai-OCR-v2.7-Supernova-onnx at revision [REVISION].
 */
class HayaiOcr private constructor(
    private val prefill: OrtSession,
    private val decode: OrtSession,
    private val positions: FloatArray,
    private val tokens: Array<ByteArray>,
) : BubbleReader {

    override fun read(image: Bitmap): Reading {
        val grid = hayaiGrid(image.width, image.height)
        val scaled = image.scale(grid.columns * PATCH, grid.rows * PATCH)
        val colors = IntArray(scaled.width * scaled.height)
        scaled.getPixels(colors, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        if (scaled !== image) scaled.recycle()

        val text = decodeTokens(readTokens(grid, colors), tokens).trim()
        val letters = text.count { !it.isWhitespace() }
        // It gives no letter positions, so their size comes from how many fill the crop, as charspot's did on test
        // chapters
        val letterSize = if (letters == 0) 0f else LETTER_SHARE * sqrt(image.width * image.height / letters.toFloat())
        return Reading(text, letterSize)
    }

    private fun readTokens(grid: HayaiGrid, colors: IntArray): List<Int> {
        val env = OrtEnvironment.getEnvironment()
        val patches = grid.rows * grid.columns
        val kept = keptPatches(patches)
        val visionTokens = ((grid.rows + 1) / 2) * ((grid.columns + 1) / 2)
        val read = mutableListOf<Int>()
        val inputs = listOf(
            floatTensor(env, patchValues(colors, grid), longArrayOf(1, kept.toLong(), PATCH_VALUES.toLong())),
            floatTensor(
                env,
                positionEmbeddings(positions, grid, kept),
                longArrayOf(1, kept.toLong(), EMBEDDING.toLong()),
            ),
            longTensor(env, longArrayOf(grid.rows.toLong(), grid.columns.toLong()), longArrayOf(1, 2)),
            longTensor(env, longArrayOf(BOS.toLong()), longArrayOf(1, 1)),
            longTensor(env, LongArray(visionTokens) { it.toLong() }, longArrayOf(visionTokens.toLong())),
        )
        try {
            val names = listOf(PIXEL_VALUES, POS_EMBEDS, SPATIAL_SHAPES, BOS_IDS, VISION_POSITIONS)
            var result = prefill.run(names.zip(inputs).toMap())
            try {
                @Suppress("UNCHECKED_CAST")
                val valid = (result.get(VISION_VALID).get().value as Array<LongArray>)[0]
                var mask = valid.toList() + 1L
                var keys = result.get(K_CACHE).get() as OnnxTensor
                var values = result.get(V_CACHE).get() as OnnxTensor
                var next = argmax(result.get(LOGITS).get() as OnnxTensor)
                for (step in 1..MAX_TOKENS) {
                    if (next == EOS || next == PAD) break
                    read += next
                    if (step == MAX_TOKENS) break
                    val stepInputs = listOf(
                        longTensor(env, longArrayOf(next.toLong()), longArrayOf(1, 1)),
                        longTensor(env, mask.toLongArray(), longArrayOf(1, mask.size.toLong())),
                        longTensor(env, longArrayOf(step.toLong()), longArrayOf(1)),
                    )
                    val stepResult = try {
                        decode.run(
                            mapOf(
                                INPUT_IDS to stepInputs[0],
                                PAST_MASK to stepInputs[1],
                                POSITION_ID to stepInputs[2],
                                K_CACHE_IN to keys,
                                V_CACHE_IN to values,
                            ),
                        )
                    } finally {
                        stepInputs.forEach { it.close() }
                    }
                    result.close()
                    result = stepResult
                    keys = result.get(K_CACHE_OUT).get() as OnnxTensor
                    values = result.get(V_CACHE_OUT).get() as OnnxTensor
                    next = argmax(result.get(LOGITS).get() as OnnxTensor)
                    mask = mask + 1L
                }
            } finally {
                result.close()
            }
        } finally {
            inputs.forEach { it.close() }
        }
        return read
    }

    override fun close() {
        prefill.close()
        decode.close()
    }

    companion object {
        const val REVISION = "22f62c732573c18a5d8cc4c19fd6caab8e93178b"

        private const val PIXEL_VALUES = "pixel_values"
        private const val POS_EMBEDS = "pos_embeds"
        private const val SPATIAL_SHAPES = "spatial_shapes"
        private const val BOS_IDS = "bos_ids"
        private const val VISION_POSITIONS = "l_vis_arange"
        private const val LOGITS = "logits"
        private const val K_CACHE = "k_cache"
        private const val V_CACHE = "v_cache"
        private const val VISION_VALID = "vis_valid"
        private const val INPUT_IDS = "input_ids"
        private const val PAST_MASK = "past_attention_mask"
        private const val POSITION_ID = "position_id"
        private const val K_CACHE_IN = "k_cache_in"
        private const val V_CACHE_IN = "v_cache_in"
        private const val K_CACHE_OUT = "k_cache_out"
        private const val V_CACHE_OUT = "v_cache_out"

        private const val PAD = 16000
        private const val BOS = 16001
        private const val EOS = 16002
        private const val MAX_TOKENS = 128

        // Median ratio of charspot's letter size to the side of a crop's square share per letter, on test chapters
        private const val LETTER_SHARE = 0.63f

        private const val DIR_PREFIX = "hayai-"
        private const val PREFILL = "hayai_prefill_int4.onnx"
        private const val DECODE = "hayai_decode_int4.onnx"
        private const val POSITIONS = "pos_embedding.npy"
        private const val TOKENIZER = "tokenizer.json"

        private val FILES = mapOf(
            PREFILL to 112_231_104L,
            DECODE to 62_101_526L,
            POSITIONS to 786_560L,
            TOKENIZER to 1_247_253L,
        )

        private val json = Json { ignoreUnknownKeys = true }

        /** Whether its models are on the device, so loading it won't download them. */
        fun isDownloaded(context: Context) = FILES.all { (path, size) -> file(context, path).length() == size }

        /** How many bytes its downloaded models take, those of earlier revisions included. */
        fun downloadedBytes(context: Context) = downloadDirs(context).sumOf { dir ->
            dir.walk().filter { it.isFile }.sumOf { it.length() }
        }

        /** Deletes its downloaded models, so the next chapter read with it downloads them again. */
        fun delete(context: Context) = downloadDirs(context).forEach { it.deleteRecursively() }

        private fun downloadDirs(context: Context) =
            context.noBackupFilesDir.listFiles { file -> file.isDirectory && file.name.startsWith(DIR_PREFIX) }
                .orEmpty()
                .toList()

        /** Loads the model, first downloading its files if they aren't on the device yet. */
        suspend fun load(context: Context): HayaiOcr = withContext(Dispatchers.IO) {
            FILES.forEach { (path, size) ->
                val file = file(context, path)
                if (file.length() != size) {
                    downloadModelFile(
                        "https://huggingface.co/JustANormalTinkerer/Hayai-OCR-v2.7-Supernova-onnx/resolve/$REVISION/$path",
                        size,
                        file,
                    )
                }
            }
            val environment = OrtEnvironment.getEnvironment()

            // Without XNNPACK, as each crop and each decoded letter changes its inputs' sizes, like the PP-OCRv6 lines
            // that crashed it
            fun session(path: String) = environment.createSession(
                file(context, path).path,
                ortSessionOptions(xnnpack = false).apply { setIntraOpNumThreads(fastThreads()) },
            )
            HayaiOcr(
                session(PREFILL),
                session(DECODE),
                readNpyFloats(file(context, POSITIONS).readBytes()),
                tokenBytes(file(context, TOKENIZER).readText()),
            )
        }

        private fun file(context: Context, path: String) =
            File(context.noBackupFilesDir, "$DIR_PREFIX${REVISION.take(8)}/$path")

        /** Returns the bytes each token of the tokenizer's vocabulary, in [tokenizerJson], stands for, by id. */
        private fun tokenBytes(tokenizerJson: String): Array<ByteArray> {
            val vocabulary = json.parseToJsonElement(tokenizerJson).jsonObject
                .getValue("model").jsonObject
                .getValue("vocab").jsonObject
            val byId = arrayOfNulls<ByteArray>(PAD)
            vocabulary.forEach { (token, id) -> byId[id.jsonPrimitive.int] = byteLevelBytes(token) }
            return Array(PAD) { byId[it] ?: ByteArray(0) }
        }

        private fun floatTensor(env: OrtEnvironment, values: FloatArray, shape: LongArray) =
            OnnxTensor.createTensor(env, FloatBuffer.wrap(values), shape)

        private fun longTensor(env: OrtEnvironment, values: LongArray, shape: LongArray) =
            OnnxTensor.createTensor(env, LongBuffer.wrap(values), shape)

        private fun argmax(logits: OnnxTensor): Int {
            val buffer = logits.floatBuffer
            var best = 0
            for (i in 1..<buffer.capacity()) if (buffer[i] > buffer[best]) best = i
            return best
        }
    }
}

/** The size a crop is scaled to: [rows] by [columns] patches of [PATCH] pixels. */
internal data class HayaiGrid(val rows: Int, val columns: Int)

/**
 * Returns the grid of patches an image of [width] by [height] is read on: the model picks among grids of at most
 * 128 to 384 patches by the crop's shape and how much each would enlarge it.
 */
internal fun hayaiGrid(width: Int, height: Int): HayaiGrid {
    val grids = PATCH_BUDGETS.associateWith { naflexGrid(width, height, it) }
    fun patches(budget: Int) = grids.getValue(budget).let { it.rows * it.columns }
    fun enlargement(budget: Int) = grids.getValue(budget).let {
        min(it.rows * PATCH / max(1, height).toDouble(), it.columns * PATCH / max(1, width).toDouble())
    }

    val budget = run {
        if (patches(128) == patches(384)) return@run 128
        val safeHeight = max(1, height).toDouble()
        val safeWidth = max(1, width).toDouble()
        val aspect = max(safeHeight, safeWidth) / min(safeHeight, safeWidth)
        val widthOverHeight = safeWidth / safeHeight
        val isSquare = widthOverHeight in 0.77..1.30
        val isHorizontal = widthOverHeight > 1.30
        val s128 = enlargement(128)
        val s192 = enlargement(192)
        val s256 = enlargement(256)
        if (!isSquare) {
            if (!isHorizontal && s128 >= 1.65 && aspect < 3.8) return@run 128
            if (isHorizontal && s128 >= 2.35 && aspect < 3.2) return@run 128
        }
        if (patches(384) > patches(256)) {
            val enlargesLittle = s256 < 1.28 ||
                (isSquare && s256 < 2.20) ||
                (isHorizontal && s256 < 1.45) ||
                (aspect >= 3.8 && s256 < 1.75) ||
                (aspect >= 5.0 && s256 < 2.20)
            if (enlargesLittle) return@run 384
        }
        if (patches(192) == patches(128)) return@run 128
        if (patches(256) == patches(192)) return@run 192
        if (!isSquare) {
            if (!isHorizontal && s192 >= 1.55 && aspect < 3.6) return@run 192
            if (isHorizontal && s192 >= 1.85 && aspect < 3.0) return@run 192
        }
        256
    }
    return grids.getValue(budget)
}

/** Returns the grid of at most [budget] patches that scales an image of [width] by [height] the most. */
private fun naflexGrid(width: Int, height: Int, budget: Int): HayaiGrid {
    fun grid(scale: Double) = HayaiGrid(
        rows = max(1, ceil(height * scale / PATCH).toInt()),
        columns = max(1, ceil(width * scale / PATCH).toInt()),
    )
    fun largestScale(low: Double, high: Double, limit: Int): Double {
        var fits = low
        var over = high
        while (over - fits >= SCALE_PRECISION) {
            val middle = (fits + over) / 2
            if (grid(middle).let { it.rows * it.columns } <= limit) fits = middle else over = middle
        }
        return fits
    }

    val scale = largestScale(SCALE_PRECISION, MAX_SCALE, budget)
    val fitted = grid(scale)
    if (fitted.rows * fitted.columns >= MIN_PATCHES) return fitted
    // Too small a crop is enlarged past the largest scale to reach the fewest patches the model was trained on
    return grid(largestScale(scale, MAX_SMALL_SCALE, min(MIN_PATCHES, budget)))
}

/** How many patches the model gets for [patches]: rounded up to a multiple of eight, the rest left empty. */
internal fun keptPatches(patches: Int) = max(PAD_MULTIPLE, (patches + PAD_MULTIPLE - 1) / PAD_MULTIPLE * PAD_MULTIPLE)

/**
 * Returns [colors], an image laid on [grid], as its patches row by row, each its pixels row by row in red, green, blue
 * from -1 to 1, followed by empty patches up to [keptPatches].
 */
internal fun patchValues(colors: IntArray, grid: HayaiGrid): FloatArray {
    val width = grid.columns * PATCH
    val values = FloatArray(keptPatches(grid.rows * grid.columns) * PATCH_VALUES)
    var i = 0
    for (row in 0..<grid.rows) {
        for (column in 0..<grid.columns) {
            for (y in 0..<PATCH) {
                for (x in 0..<PATCH) {
                    val color = colors[(row * PATCH + y) * width + column * PATCH + x]
                    values[i++] = (color shr 16 and 0xFF).toSignedUnit()
                    values[i++] = (color shr 8 and 0xFF).toSignedUnit()
                    values[i++] = (color and 0xFF).toSignedUnit()
                }
            }
        }
    }
    return values
}

private fun Int.toSignedUnit() = this * (2f / 255f) - 1f

/**
 * Returns the position embeddings of [grid]'s patches, [positions]' square of trained ones resized to it with a
 * triangle filter, followed by zeros up to [kept] patches.
 */
internal fun positionEmbeddings(positions: FloatArray, grid: HayaiGrid, kept: Int): FloatArray {
    val side = sqrt((positions.size / EMBEDDING).toFloat()).toInt()
    val rowWeights = resizeWeights(grid.rows, side)
    val columnWeights = resizeWeights(grid.columns, side)
    // Rows first: each output row mixes the trained rows, then each output patch mixes that row's trained columns
    val rows = FloatArray(grid.rows * side * EMBEDDING)
    for (row in 0..<grid.rows) {
        for (trainedRow in 0..<side) {
            val weight = rowWeights[row][trainedRow]
            if (weight == 0f) continue
            for (trainedColumn in 0..<side) {
                val from = (trainedRow * side + trainedColumn) * EMBEDDING
                val to = (row * side + trainedColumn) * EMBEDDING
                for (d in 0..<EMBEDDING) rows[to + d] += weight * positions[from + d]
            }
        }
    }
    val embeddings = FloatArray(kept * EMBEDDING)
    for (row in 0..<grid.rows) {
        for (column in 0..<grid.columns) {
            val to = (row * grid.columns + column) * EMBEDDING
            for (trainedColumn in 0..<side) {
                val weight = columnWeights[column][trainedColumn]
                if (weight == 0f) continue
                val from = (row * side + trainedColumn) * EMBEDDING
                for (d in 0..<EMBEDDING) embeddings[to + d] += weight * rows[from + d]
            }
        }
    }
    return embeddings
}

/** Returns, for each of [size] outputs, the weights of [trained] inputs a triangle filter resizes them with. */
private fun resizeWeights(size: Int, trained: Int): Array<FloatArray> {
    val scale = trained.toFloat() / size
    val reach = if (scale > 1f) 1f / scale else 1f
    return Array(size) { output ->
        val center = scale * (output + 0.5f)
        val weights = FloatArray(trained) { input -> max(0f, 1f - abs(input + 0.5f - center) * reach) }
        val sum = max(weights.sum(), 1e-12f)
        FloatArray(trained) { weights[it] / sum }
    }
}

/** Returns the text [ids] stand for, each the bytes of [tokens] at its id; special ids stand for nothing. */
internal fun decodeTokens(ids: List<Int>, tokens: Array<ByteArray>): String {
    val bytes = ids.filter { it >= FIRST_TEXT_TOKEN && it < tokens.size }.flatMap { tokens[it].asIterable() }
    return bytes.toByteArray().toString(Charsets.UTF_8)
}

/**
 * Returns the bytes a byte-level token stands for: the tokenizer spells each byte as one printable character, those
 * printable themselves as they are and the rest shifted past 255.
 */
internal fun byteLevelBytes(token: String): ByteArray = token.map { BYTE_OF_CHARACTER[it] ?: 0 }.toByteArray()

private val BYTE_OF_CHARACTER: Map<Char, Byte> = run {
    val printable = ('!'.code..'~'.code) + ('¡'.code..'¬'.code) + ('®'.code..'ÿ'.code)
    var shifted = 0
    (0..255).associate { byte ->
        val character = if (byte in printable) byte else 256 + shifted++
        character.toChar() to byte.toByte()
    }
}

/** Reads the float32 array of a NumPy .npy file's [bytes], whatever its shape. */
internal fun readNpyFloats(bytes: ByteArray): FloatArray {
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val major = bytes[NPY_VERSION_AT].toInt()
    val headerLength = if (major == 1) {
        buffer.getShort(NPY_HEADER_LENGTH_AT).toInt() and 0xFFFF
    } else {
        buffer.getInt(NPY_HEADER_LENGTH_AT)
    }
    val dataStart = NPY_HEADER_LENGTH_AT + (if (major == 1) 2 else 4) + headerLength
    buffer.position(dataStart)
    return FloatArray((bytes.size - dataStart) / Float.SIZE_BYTES).also { buffer.asFloatBuffer().get(it) }
}

private const val PATCH = 16
private const val PATCH_VALUES = PATCH * PATCH * 3
private const val EMBEDDING = 768
private const val PAD_MULTIPLE = 8
private const val MIN_PATCHES = 64
private const val MAX_SCALE = 4.0
private const val MAX_SMALL_SCALE = 100.0
private const val SCALE_PRECISION = 1e-5
private val PATCH_BUDGETS = listOf(128, 192, 256, 384)

// Ids below are padding, unknown, start and end of the tokenizer itself
private const val FIRST_TEXT_TOKEN = 4

private const val NPY_VERSION_AT = 6
private const val NPY_HEADER_LENGTH_AT = 8
