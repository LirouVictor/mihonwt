// Adapted from https://huggingface.co/muscgab/manga-ocr-charspot-small (manga_ocr_charspot_small/core.py, its
// preprocessing and vocabulary)
// Copyright muscgab, Apache License 2.0

package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * manga-ocr-charspot-small, a model that reads the whole Japanese text of one bubble from its image, columns, furigana
 * and all, and gives it in reading order without the furigana. It reads the bubbles the detector found. Its code is under the Apache License 2.0 but its weights under CC BY-NC-SA 4.0, which
 * forbids selling them. They take about 44 MB, downloaded the first time from muscgab/manga-ocr-charspot-small at
 * revision [REVISION].
 */
class CharspotOcr private constructor(
    private val session: OrtSession,
    private val characters: List<String>,
) : Closeable {

    /** Returns the text in [image], a crop of one bubble's lettering, with how large its letters are. */
    fun read(image: Bitmap): Reading {
        val input = Input.of(image)
        val env = OrtEnvironment.getEnvironment()
        val shape = longArrayOf(1, 3, input.height.toLong(), input.width.toLong())
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(input.pixels), shape).use { tensor ->
            session.run(mapOf(IMAGE_INPUT to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val boxes = result.get(BOXES_OUTPUT).get().value as Array<FloatArray>
                val ids = result.get(IDS_OUTPUT).get().value as LongArray
                val order = result.get(ORDER_OUTPUT).get().value as LongArray
                val text = order.joinToString("") { characters.getOrElse(ids[it.toInt()].toInt()) { "" } }
                val sizes = boxes.map { (left, top, right, bottom) -> max(right - left, bottom - top) }
                Reading(text, (sizes.median() ?: 0f) / input.scale)
            }
        }
    }

    /** The [text] read in a bubble, in reading order, with its letters about [letterSize] pixels of the crop. */
    class Reading(val text: String, val letterSize: Float)

    override fun close() = session.close()

    /**
     * An image of [width] by [height] in red, green, blue planes from 0 to 255, as the model takes it, [scale] times
     * the size of the crop it was made from.
     */
    private class Input(val pixels: FloatArray, val width: Int, val height: Int, val scale: Float) {
        companion object {
            /**
             * Returns [image] scaled as large as fits a grid of at most [MAX_CELLS] cells of [CELL] pixels, padded to
             * whole cells with the median colour of its edges.
             */
            fun of(image: Bitmap): Input {
                val (fit, rows, columns) = gridScale(image.width, image.height)
                val width = columns * CELL
                val height = rows * CELL
                val scaledWidth = (image.width * fit).roundToInt().coerceIn(1, width)
                val scaledHeight = (image.height * fit).roundToInt().coerceIn(1, height)
                val scaled = image.scale(scaledWidth, scaledHeight)
                val colors = IntArray(scaledWidth * scaledHeight)
                scaled.getPixels(colors, 0, scaledWidth, 0, 0, scaledWidth, scaledHeight)
                if (scaled !== image) scaled.recycle()

                val edge = (0..<scaledWidth).flatMap { listOf(it, (scaledHeight - 1) * scaledWidth + it) } +
                    (0..<scaledHeight).flatMap { listOf(it * scaledWidth, it * scaledWidth + scaledWidth - 1) }
                val plane = width * height
                val pixels = FloatArray(3 * plane)
                for (channel in 0..2) {
                    val shift = 16 - 8 * channel
                    val values = edge.map { colors[it] shr shift and 0xFF }.sorted()
                    pixels.fill(values[values.size / 2].toFloat(), channel * plane, (channel + 1) * plane)
                    for (y in 0..<scaledHeight) {
                        for (x in 0..<scaledWidth) {
                            pixels[channel * plane + y * width + x] =
                                (colors[y * scaledWidth + x] shr shift and 0xFF).toFloat()
                        }
                    }
                }
                return Input(pixels, width, height, scaledWidth.toFloat() / image.width)
            }
        }
    }

    @Serializable
    private class Vocabulary(val characters: List<String>)

    companion object {
        const val REVISION = "72ca29202673880ca9c67b1c02c107535be4472b"

        private const val IMAGE_INPUT = "img"
        private const val BOXES_OUTPUT = "boxes"
        private const val IDS_OUTPUT = "ids"
        private const val ORDER_OUTPUT = "order"

        // Classes past the vocabulary are left unused, then come the "!?" combinations set in one column's width
        private const val CLASSES = 6818
        private val COMBINATIONS = "!?".flatMap { a -> "!?".map { b -> "$a$b" } } +
            "!?".flatMap { a -> "!?".flatMap { b -> "!?".map { c -> "$a$b$c" } } }

        private const val DIR_PREFIX = "charspot-"
        private const val MODEL = "model.onnx"
        private const val VOCABULARY = "vocab.json"

        private val FILES = mapOf(
            MODEL to 43_992_111L,
            VOCABULARY to 62_244L,
        )

        private val json = Json { ignoreUnknownKeys = true }

        /** Whether its model is on the device, so loading it won't download it. */
        fun isDownloaded(context: Context) = FILES.all { (path, size) -> file(context, path).length() == size }

        /** How many bytes its downloaded model takes, those of earlier revisions included. */
        fun downloadedBytes(context: Context) = downloadDirs(context).sumOf { dir ->
            dir.walk().filter { it.isFile }.sumOf { it.length() }
        }

        /** Deletes its downloaded model, so the next chapter read with it downloads it again. */
        fun delete(context: Context) = downloadDirs(context).forEach { it.deleteRecursively() }

        private fun downloadDirs(context: Context) =
            context.noBackupFilesDir.listFiles { file -> file.isDirectory && file.name.startsWith(DIR_PREFIX) }
                .orEmpty()
                .toList()

        /** Loads the model, first downloading its files if they aren't on the device yet. */
        suspend fun load(context: Context): CharspotOcr = withContext(Dispatchers.IO) {
            FILES.forEach { (path, size) ->
                val file = file(context, path)
                if (file.length() != size) {
                    downloadModelFile(
                        "https://huggingface.co/muscgab/manga-ocr-charspot-small/resolve/$REVISION/$path",
                        size,
                        file,
                    )
                }
            }
            // Without XNNPACK, as each bubble's crop is a different size, like the PP-OCRv6 lines that crashed it
            val session = OrtEnvironment.getEnvironment().createSession(
                file(context, MODEL).path,
                ortSessionOptions(xnnpack = false).apply { setIntraOpNumThreads(fastThreads()) },
            )
            val vocabulary = json.decodeFromString<Vocabulary>(file(context, VOCABULARY).readText()).characters
            val characters = vocabulary + List(CLASSES - vocabulary.size) { "" } + COMBINATIONS
            CharspotOcr(session, characters)
        }

        private fun file(context: Context, path: String) =
            File(context.noBackupFilesDir, "$DIR_PREFIX${REVISION.take(8)}/$path")
    }
}

/**
 * Returns [boxes] without those mostly inside a larger one: the detector can find a bubble's text both whole and in
 * part, and reading both would give part of it twice.
 */
internal fun outermostBoxes(boxes: List<TextBox>): List<TextBox> {
    fun TextBox.area() = (right - left) * (bottom - top)
    fun TextBox.shareInside(other: TextBox): Float {
        val width = min(right, other.right) - max(left, other.left)
        val height = min(bottom, other.bottom) - max(top, other.top)
        return max(width, 0f) * max(height, 0f) / area()
    }
    return boxes.filterNot { box ->
        boxes.any { other -> other.area() > box.area() && box.shareInside(other) >= MIN_SHARE_INSIDE }
    }
}

/**
 * Returns the scale at which an image of [width] by [height] fills the most cells of a grid of at most [MAX_CELLS],
 * with the grid's rows and columns. The model was trained on 14-pixel cells shown at [CELL] pixels.
 */
internal fun gridScale(width: Int, height: Int): Triple<Float, Int, Int> {
    fun cells(scale: Double) = ceil(height * scale / TRAINED_CELL).toInt() * ceil(width * scale / TRAINED_CELL).toInt()
    var low = 1e-4
    var high = 1000.0
    repeat(GRID_SEARCH_STEPS) {
        val middle = (low + high) / 2
        if (cells(middle) <= MAX_CELLS) low = middle else high = middle
    }
    val rows = ceil(height * low / TRAINED_CELL).toInt()
    val columns = ceil(width * low / TRAINED_CELL).toInt()
    return Triple((low * CELL / TRAINED_CELL).toFloat(), rows, columns)
}

private const val CELL = 16
private const val TRAINED_CELL = 14
private const val MAX_CELLS = 256
private const val GRID_SEARCH_STEPS = 60

// Chosen on test pages, where parts of a bubble found again on their own lay mostly inside its whole box
private const val MIN_SHARE_INSIDE = 0.6f
