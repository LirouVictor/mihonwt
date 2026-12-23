// Adapted from https://github.com/RapidAI/RapidOCR (its PaddleOCR pre- and post-processing)
// Copyright PaddlePaddle Authors and RapidAI, Apache License 2.0

package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * On-device OCR with PaddleOCR's PP-OCRv6 models, under the Apache License 2.0: a detector finds each line of text on
 * the page and a recognizer reads it. The [PaddleModels] it reads with are downloaded the first time.
 */
class PaddleOcr private constructor(
    private val detector: OrtSession,
    private val recognizer: OrtSession,
    private val characters: List<String>,
    private val models: PaddleModels,
) : Closeable {

    /**
     * Returns the words on [page], at its coordinates, with lines numbered from [firstLine]. Its lines are looked for on
     * the page enlarged [scale] times, which a crop of a page is given as [detectorScale] gives it for the whole page:
     * enlarged as if it were a page itself, every bubble would take as long as one.
     */
    fun read(page: Bitmap, firstLine: Int = 0, scale: Float = detectorScale(page.width, page.height)): List<Word> {
        val lines = findLines(page, scale)
        var number = firstLine
        return lines.flatMap { line -> readLine(page, line)?.let { lineWords(it, line, number++) }.orEmpty() }
    }

    private fun findLines(page: Bitmap, scale: Float): List<TextLine> {
        val (width, height) = detectorInputSize(page.width, page.height, scale)
        val input = page.scale(width, height)
        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)
        if (input !== page) input.recycle()
        val normalizedPixels = if (models.imageNetDetector) {
            imageNetNormalized(pixels, width, height)
        } else {
            normalized(pixels, width, height, width)
        }
        val probabilities = run(detector, normalizedPixels, height, width)
        return textLines(probabilities, width, height, page.width, page.height)
    }

    private fun readLine(page: Bitmap, line: TextLine): ReadLine? {
        val crop = line.crop
        val left = crop.left.roundToInt().coerceIn(0, page.width - 1)
        val top = crop.top.roundToInt().coerceIn(0, page.height - 1)
        val right = crop.right.roundToInt().coerceIn(left + 1, page.width)
        val bottom = crop.bottom.roundToInt().coerceIn(top + 1, page.height)
        val vertical = bottom - top >= (right - left) * VERTICAL_RATIO
        // A column of text is read turned to lie flat, its top on the left
        val matrix = if (vertical) Matrix().apply { postRotate(-90f) } else null
        val image = Bitmap.createBitmap(page, left, top, right - left, bottom - top, matrix, false)
        val width = min(ceil(REC_HEIGHT.toFloat() * image.width / image.height).toInt(), MAX_REC_WIDTH)
        val paddedWidth = max(width, MIN_REC_WIDTH)
        val scaled = image.scale(width, REC_HEIGHT)
        if (image !== page && image !== scaled) image.recycle()
        val pixels = IntArray(width * REC_HEIGHT)
        scaled.getPixels(pixels, 0, width, 0, 0, width, REC_HEIGHT)
        if (scaled !== page) scaled.recycle()
        val probabilities =
            run(recognizer, normalized(pixels, width, REC_HEIGHT, paddedWidth), REC_HEIGHT, paddedWidth)
        val steps = probabilities.size / characters.size
        val decoded = decodeCtc(probabilities, steps, characters.size) ?: return null
        if (decoded.indices.all { characters[it].isBlank() }) return null
        // Each step of the recognizer covers the same width of the padded image
        val stepLength = paddedWidth.toFloat() / steps * (if (vertical) bottom - top else right - left) / width
        return ReadLine(decoded, left.toFloat(), top.toFloat(), stepLength, vertical)
    }

    private fun run(session: OrtSession, input: FloatArray, height: Int, width: Int): FloatArray {
        val env = OrtEnvironment.getEnvironment()
        return OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(input),
            longArrayOf(1, 3, height.toLong(), width.toLong()),
        ).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                val output = result.get(0) as OnnxTensor
                val buffer = output.floatBuffer
                FloatArray(buffer.remaining()).also { buffer.get(it) }
            }
        }
    }

    private fun lineWords(read: ReadLine, line: TextLine, number: Int): List<Word> {
        val bounds = line.bounds
        val letters = mutableListOf<MutableList<Letter>>(mutableListOf())
        read.decoded.indices.forEachIndexed { i, index ->
            val character = characters[index]
            if (character.isBlank()) {
                if (letters.last().isNotEmpty()) letters.add(mutableListOf())
                return@forEachIndexed
            }
            val start = read.decoded.starts[i] * read.stepLength
            val end = read.decoded.ends[i] * read.stepLength
            letters.last() += if (read.vertical) {
                Letter(character, bounds.left, read.top + start, bounds.width, end - start)
            } else {
                // Steps fall on the letters, and the line's bounds give how tall they are
                Letter(character, read.left + start, bounds.top, end - start, bounds.height)
            }
        }
        return letters.filter { it.isNotEmpty() }.mapNotNull { wordOf(it, number, 0f) }
    }

    override fun close() {
        detector.close()
        recognizer.close()
    }

    /** What was read on a line cropped at [left], [top], with each step of [decoded] [stepLength] long on the page. */
    private class ReadLine(
        val decoded: Decoded,
        val left: Float,
        val top: Float,
        val stepLength: Float,
        val vertical: Boolean,
    )

    companion object {
        private const val REC_HEIGHT = 48

        // PaddleOCR pads lines to 320, but short ones read as well and much faster padded less on comic pages
        private const val MIN_REC_WIDTH = 200

        // Wider lines are squeezed, as a run of thousands of pixels is no line of a bubble
        private const val MAX_REC_WIDTH = 3200
        private const val VERTICAL_RATIO = 1.5f

        /** Whether the [models] are on the device, so loading them won't download them. */
        fun isDownloaded(context: Context, models: PaddleModels = PaddleModels.SMALL) =
            models.files.all { (name, model) -> file(context, models, name).length() == model.size }

        /** How many bytes the downloaded [models] take. */
        fun downloadedBytes(context: Context, models: PaddleModels = PaddleModels.SMALL) =
            File(context.noBackupFilesDir, models.dir).walk().filter { it.isFile }.sumOf { it.length() }

        /** Deletes the downloaded [models], so the next chapter read with them downloads them again. */
        fun delete(context: Context, models: PaddleModels = PaddleModels.SMALL) =
            File(context.noBackupFilesDir, models.dir).deleteRecursively()

        /** Loads the [models], first downloading those that aren't on the device yet, as [listener] hears. */
        suspend fun load(context: Context, models: PaddleModels, listener: DownloadListener): PaddleOcr =
            withContext(Dispatchers.IO) {
                downloadModelFiles(
                    models.files.entries.associate { (name, model) -> file(context, models, name) to model },
                    listener,
                )
                val environment = OrtEnvironment.getEnvironment()

                // Without XNNPACK, which crashed the app on a phone in the middle of reading a page's lines, whose
                // sizes change on every run unlike the bubble detector's
                fun session(name: String): OrtSession = environment.createSession(
                    file(context, models, name).path,
                    ortSessionOptions(xnnpack = false),
                )
                val characterLines = if (models.files.containsKey(CHARACTERS_FILE)) {
                    file(context, models, CHARACTERS_FILE).readLines()
                } else {
                    context.assets.open(CHARACTERS_ASSET).bufferedReader().readLines()
                }
                // The recognizer's classes are a blank, the characters of the file and a space
                val characters = listOf("") + characterLines.filter { it.isNotEmpty() } + listOf(" ")
                PaddleOcr(session(DETECTOR_FILE), session(RECOGNIZER_FILE), characters, models)
            }

        private fun file(context: Context, models: PaddleModels, name: String) =
            File(context.noBackupFilesDir, "${models.dir}/$name")
    }
}

/**
 * The PP-OCRv6 models [PaddleOcr] can read with, kept in [dir]. A detector that [imageNetDetector] takes the page
 * normalized as in ImageNet, like PaddleOCR's own pipeline, rather than from -1 to 1.
 */
enum class PaddleModels(
    internal val dir: String,
    internal val files: Map<String, ModelFile>,
    internal val imageNetDetector: Boolean,
) {
    /**
     * PaddlePaddle's small models, about 31 MB, from PaddlePaddle/PP-OCRv6_small_det_onnx at revision
     * [SMALL_DETECTOR_REVISION] and PaddlePaddle/PP-OCRv6_small_rec_onnx at revision [SMALL_RECOGNIZER_REVISION],
     * whose characters, from its inference.yml, come with the app. They read comic lettering far better than ML Kit,
     * which was made for photos and documents.
     */
    SMALL(
        "ppocrv6-small",
        mapOf(
            DETECTOR_FILE to ModelFile(
                "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_det_onnx/resolve/$SMALL_DETECTOR_REVISION/" +
                    "inference.onnx",
                9_880_512L,
            ),
            RECOGNIZER_FILE to ModelFile(
                "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/$SMALL_RECOGNIZER_REVISION/" +
                    "inference.onnx",
                21_159_378L,
            ),
        ),
        imageNetDetector = false,
    ),

    /**
     * Kellenok's PP-OCRv6_manga, trained on Japanese manga, about 23 MB with its characters, from
     * Kellenok/PP-OCRv6_manga at revision [MANGA_REVISION]. It reads the numbers set sideways in vertical text that
     * charspot loses digits of.
     */
    MANGA(
        "ppocrv6-manga-${MANGA_REVISION.take(8)}",
        mapOf(
            DETECTOR_FILE to ModelFile(
                "https://huggingface.co/Kellenok/PP-OCRv6_manga/resolve/$MANGA_REVISION/det/manga_det.onnx",
                1_816_958L,
            ),
            RECOGNIZER_FILE to ModelFile(
                "https://huggingface.co/Kellenok/PP-OCRv6_manga/resolve/$MANGA_REVISION/rec/manga_rec.onnx",
                21_334_702L,
            ),
            CHARACTERS_FILE to ModelFile(
                "https://huggingface.co/Kellenok/PP-OCRv6_manga/resolve/$MANGA_REVISION/ppocrv6_dict.txt",
                76_327L,
            ),
        ),
        imageNetDetector = true,
    ),
}

private const val SMALL_DETECTOR_REVISION = "28fe5895c24fd108c19eb3e8479f4ab385fbfc62"
private const val SMALL_RECOGNIZER_REVISION = "b8f84f0b80c529de40b4fbb3544b84fa7233a513"
private const val MANGA_REVISION = "d65838996a00ef6b1c73ca3a700d7a8c5fbbef8a"

private const val DETECTOR_FILE = "det.onnx"
private const val RECOGNIZER_FILE = "rec.onnx"
private const val CHARACTERS_FILE = "characters.txt"
private const val CHARACTERS_ASSET = "ppocrv6_keys.txt"

/** A box at page coordinates. */
internal data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

/** A line of text: the [crop] the recognizer reads, with room around it, and the [bounds] of its letters. */
internal class TextLine(val crop: Box, val bounds: Box)

/** What the recognizer read on a line: classes by [indices], each from step [starts] to [ends]. */
internal class Decoded(val indices: IntArray, val starts: IntArray, val ends: IntArray)

/** Returns how much a page of [width] by [height] is enlarged for its shorter side to be at least [DET_MIN_SIDE]. */
internal fun detectorScale(width: Int, height: Int): Float = max(1f, DET_MIN_SIDE.toFloat() / min(width, height))

/**
 * Returns the size the detector reads a page of [width] by [height] at: enlarged [scale] times where the longer side can
 * stay at most [DET_MAX_SIDE], with sides a multiple of 32, as PaddleOCR reads pages. Its own limit of 2000 read large
 * comic pages no better and much slower.
 */
internal fun detectorInputSize(
    width: Int,
    height: Int,
    scale: Float = detectorScale(width, height),
): Pair<Int, Int> {
    // Unlike PaddleOCR, a long thin crop isn't enlarged past the longest side, which took gigabytes for a caption
    val cappedScale = min(DET_MAX_SIDE.toFloat() / max(width, height), scale)

    // Halves round to even, as in PaddleOCR's Python
    fun side(length: Int) = max(32, round(length * cappedScale / 32.0).toInt() * 32)
    return side(width) to side(height)
}

/** Returns the [pixels] of an image of [width] by [height] in blue, green, red planes from -1 to 1, [planeWidth] wide. */
internal fun normalized(pixels: IntArray, width: Int, height: Int, planeWidth: Int): FloatArray {
    val plane = planeWidth * height
    val input = FloatArray(3 * plane)
    for (y in 0..<height) {
        for (x in 0..<width) {
            val color = pixels[y * width + x]
            val i = y * planeWidth + x
            input[i] = (color and 0xFF) / 127.5f - 1f
            input[plane + i] = (color shr 8 and 0xFF) / 127.5f - 1f
            input[2 * plane + i] = (color shr 16 and 0xFF) / 127.5f - 1f
        }
    }
    return input
}

/**
 * Returns the [pixels] of an image of [width] by [height] in blue, green, red planes normalized with ImageNet's means
 * and deviations, taken in that order as PaddleOCR does with the images OpenCV gives it.
 */
internal fun imageNetNormalized(pixels: IntArray, width: Int, height: Int): FloatArray {
    val plane = width * height
    val input = FloatArray(3 * plane)
    for (i in 0..<plane) {
        val color = pixels[i]
        input[i] = ((color and 0xFF) / 255f - IMAGENET_MEAN[0]) / IMAGENET_DEVIATION[0]
        input[plane + i] = ((color shr 8 and 0xFF) / 255f - IMAGENET_MEAN[1]) / IMAGENET_DEVIATION[1]
        input[2 * plane + i] = ((color shr 16 and 0xFF) / 255f - IMAGENET_MEAN[2]) / IMAGENET_DEVIATION[2]
    }
    return input
}

private val IMAGENET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
private val IMAGENET_DEVIATION = floatArrayOf(0.229f, 0.224f, 0.225f)

/**
 * Returns the lines of text in the detector's [probabilities] of text, a map of [width] by [height], at the
 * coordinates of a page of [pageWidth] by [pageHeight]. As in PaddleOCR, each patch of likely text is a line, grown
 * back by as much as the model was trained to shrink it, though here boxes stay upright.
 */
internal fun textLines(
    probabilities: FloatArray,
    width: Int,
    height: Int,
    pageWidth: Int,
    pageHeight: Int,
): List<TextLine> {
    val text = BooleanArray(width * height) { probabilities[it] > TEXT_THRESHOLD }
    // Grown by a pixel up and left, as PaddleOCR dilates the map with a 2 by 2 kernel
    val mask = BooleanArray(width * height) { i ->
        val x = i % width
        val y = i / width
        text[i] || (x > 0 && text[i - 1]) || (y > 0 && text[i - width]) || (x > 0 && y > 0 && text[i - width - 1])
    }
    val scaleX = pageWidth.toFloat() / width
    val scaleY = pageHeight.toFloat() / height
    return patches(mask, width, height).mapNotNull { patch ->
        val patchWidth = patch.right - patch.left + 1
        val patchHeight = patch.bottom - patch.top + 1
        if (min(patchWidth, patchHeight) < MIN_PATCH_SIDE) return@mapNotNull null
        var sum = 0.0
        for (y in patch.top..patch.bottom) for (x in patch.left..patch.right) sum += probabilities[y * width + x]
        if (sum / (patchWidth * patchHeight) < MIN_LINE_SCORE) return@mapNotNull null
        fun distance(ratio: Float) = patchWidth * patchHeight * ratio / (2 * (patchWidth + patchHeight))
        if (min(patchWidth, patchHeight) + 2 * distance(CROP_UNCLIP_RATIO) < MIN_GROWN_SIDE) return@mapNotNull null
        fun grown(ratio: Float): Box {
            val distance = distance(ratio)
            return Box(
                ((patch.left - distance) * scaleX).coerceAtLeast(0f),
                ((patch.top - distance) * scaleY).coerceAtLeast(0f),
                ((patch.right + 1 + distance) * scaleX).coerceAtMost(pageWidth.toFloat()),
                ((patch.bottom + 1 + distance) * scaleY).coerceAtMost(pageHeight.toFloat()),
            )
        }
        val crop = grown(CROP_UNCLIP_RATIO)
        if (crop.width <= MIN_LINE_SIDE || crop.height <= MIN_LINE_SIDE) return@mapNotNull null
        TextLine(crop, grown(LETTERS_UNCLIP_RATIO))
    }
}

private class Patch(var left: Int, var top: Int, var right: Int, var bottom: Int)

/** Returns the bounds of each group of touching pixels of [mask], counting diagonal neighbors. */
private fun patches(mask: BooleanArray, width: Int, height: Int): List<Patch> {
    val seen = BooleanArray(mask.size)
    val stack = IntArray(mask.size)
    val patches = mutableListOf<Patch>()
    for (start in mask.indices) {
        if (!mask[start] || seen[start]) continue
        val patch = Patch(start % width, start / width, start % width, start / width)
        var size = 0
        stack[size++] = start
        seen[start] = true
        while (size > 0) {
            val i = stack[--size]
            val x = i % width
            val y = i / width
            patch.left = min(patch.left, x)
            patch.right = max(patch.right, x)
            patch.top = min(patch.top, y)
            patch.bottom = max(patch.bottom, y)
            for (dy in -1..1) {
                val ny = y + dy
                if (ny !in 0..<height) continue
                for (dx in -1..1) {
                    val nx = x + dx
                    if (nx !in 0..<width) continue
                    val n = ny * width + nx
                    if (mask[n] && !seen[n]) {
                        seen[n] = true
                        stack[size++] = n
                    }
                }
            }
        }
        patches += patch
    }
    return patches
}

/**
 * Returns the classes the recognizer read in its [probabilities] of [steps] by [classes], merging repeats and dropping blanks
 * (class 0), or null when it is unsure of them on average.
 */
internal fun decodeCtc(probabilities: FloatArray, steps: Int, classes: Int): Decoded? {
    val indices = mutableListOf<Int>()
    val starts = mutableListOf<Int>()
    val ends = mutableListOf<Int>()
    var probabilitySum = 0f
    var previous = -1
    for (step in 0..<steps) {
        var best = 0
        for (c in 1..<classes) if (probabilities[step * classes + c] > probabilities[step * classes + best]) best = c
        if (best != 0 && best != previous) {
            indices += best
            starts += step
            ends += step + 1
            probabilitySum += probabilities[step * classes + best]
        } else if (best != 0) {
            ends[ends.lastIndex] = step + 1
        }
        previous = best
    }
    if (indices.isEmpty() || probabilitySum / indices.size < MIN_TEXT_SCORE) return null
    // A letter runs on until the next one, or the space after a word, starts
    for (i in 0..<starts.lastIndex) ends[i] = starts[i + 1]
    return Decoded(indices.toIntArray(), starts.toIntArray(), ends.toIntArray())
}

private const val DET_MIN_SIDE = 736
private const val DET_MAX_SIDE = 1280
private const val TEXT_THRESHOLD = 0.3f
private const val MIN_LINE_SCORE = 0.5f
private const val MIN_TEXT_SCORE = 0.5f
private const val MIN_PATCH_SIDE = 3
private const val MIN_GROWN_SIDE = 5f
private const val MIN_LINE_SIDE = 3f

// PaddleOCR's own ratio, which gives the recognizer some room around the letters
private const val CROP_UNCLIP_RATIO = 1.6f

// Measured against the letters ML Kit found on the same lines
private const val LETTERS_UNCLIP_RATIO = 0.5f
