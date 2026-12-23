package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * deepghs's AnimeText detector, a YOLO12n model under the GPL 3.0. Unlike the bubble detectors, it finds any lettering,
 * as shouts and captions drawn straight over the art, but also sound effects, which it can't tell apart. Its 11 MB
 * model is downloaded the first time from Llyriadihl/AnimeText-yolo12n-onnx, a copy of deepghs/AnimeText_yolo that
 * needs no account, at revision [REVISION].
 */
class AnimeTextDetector private constructor(private val session: OrtSession) : TextFinder, Closeable {

    override fun detect(page: Bitmap): List<TextBox> {
        // The model takes the page fitted into a square, padded with grey at the right and bottom
        val pageScale = max(page.width, page.height).toFloat() / INPUT_SIZE
        val width = (page.width / pageScale).roundToInt().coerceIn(1, INPUT_SIZE)
        val height = (page.height / pageScale).roundToInt().coerceIn(1, INPUT_SIZE)
        val input = page.shrunkTo(width, height)
        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)
        if (input !== page) input.recycle()
        val plane = INPUT_SIZE * INPUT_SIZE
        val image = FloatArray(3 * plane) { PADDING }
        for (y in 0..<height) {
            for (x in 0..<width) {
                val color = pixels[y * width + x]
                val i = y * INPUT_SIZE + x
                image[i] = (color shr 16 and 0xFF) * BYTE_TO_UNIT
                image[plane + i] = (color shr 8 and 0xFF) * BYTE_TO_UNIT
                image[2 * plane + i] = (color and 0xFF) * BYTE_TO_UNIT
            }
        }

        val shape = longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
        return OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(image), shape).use { tensor ->
            session.run(mapOf(IMAGES_INPUT to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val found = (result.get(0).value as Array<Array<FloatArray>>).first()
                animeTextBoxes(found, pageScale)
            }
        }
    }

    override fun close() = session.close()

    companion object {
        const val REVISION = "0415be25ac3601a456c09bc5889d34c3b8d100d0"

        private const val INPUT_SIZE = 640
        private const val BYTE_TO_UNIT = 1 / 255f
        private const val PADDING = 114 * BYTE_TO_UNIT
        private const val IMAGES_INPUT = "images"

        private const val DIR_PREFIX = "anime-text-"
        private const val MODEL = "model.onnx"
        private const val MODEL_SIZE = 10_502_045L

        /** Whether its model is on the device, so loading it won't download it. */
        fun isDownloaded(context: Context) = file(context).length() == MODEL_SIZE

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

        /** Loads the model, first downloading it if it isn't on the device yet, as [listener] hears. */
        suspend fun load(context: Context, listener: DownloadListener): AnimeTextDetector =
            withContext(Dispatchers.IO) {
                val file = file(context)
                val model = ModelFile(
                    "https://huggingface.co/Llyriadihl/AnimeText-yolo12n-onnx/resolve/$REVISION/$MODEL",
                    MODEL_SIZE,
                )
                downloadModelFiles(mapOf(file to model), listener)
                val environment = OrtEnvironment.getEnvironment()
                // The default CPU provider takes over when XNNPACK can't load
                val session = try {
                    environment.createSession(file.path, ortSessionOptions(xnnpack = true))
                } catch (e: OrtException) {
                    logcat(LogPriority.WARN, e)
                    environment.createSession(file.path, ortSessionOptions(xnnpack = false))
                }
                AnimeTextDetector(session)
            }

        private fun file(context: Context) = File(context.noBackupFilesDir, "$DIR_PREFIX${REVISION.take(8)}/$MODEL")
    }
}

/**
 * Returns the text boxes of the detector's output, scaled by [pageScale] to the page. [found] holds a row each for the
 * boxes' center x, center y, width, height and score, and gives the same text in several boxes.
 */
internal fun animeTextBoxes(found: Array<FloatArray>, pageScale: Float): List<TextBox> {
    val (centersX, centersY, widths, heights) = found
    val scores = found[4]
    val kept = mutableListOf<TextBox>()
    scores.indices
        .filter { scores[it] >= MIN_SCORE }
        .sortedByDescending { scores[it] }
        .forEach { i ->
            val box = TextBox(
                left = (centersX[i] - widths[i] / 2) * pageScale,
                top = (centersY[i] - heights[i] / 2) * pageScale,
                right = (centersX[i] + widths[i] / 2) * pageScale,
                bottom = (centersY[i] + heights[i] / 2) * pageScale,
                isOverArt = true,
                mayBeSoundEffect = true,
            )
            if (kept.none { it.overlapShare(box) >= MAX_SAME_TEXT_OVERLAP }) kept += box
        }
    return kept
}

/** Finds text with [main], then adds the lettering [extra] finds away from all of it. */
class LooseTextFinder(private val main: TextFinder, private val extra: TextFinder) : TextFinder {
    override fun detect(page: Bitmap): List<TextBox> {
        val mainBoxes = main.detect(page)
        val looseBoxes = extra.detect(page).filter { box ->
            mainBoxes.none { box.shareInside(it) > MAX_SHARE_TOUCHED || it.shareInside(box) > MAX_SHARE_TOUCHED }
        }
        return mainBoxes + looseBoxes
    }
}

/**
 * Whether [text], read from lettering over the art, says something. Sound effects are lettered in katakana, with at
 * most a stray hiragana that the reader took a stroke for, while speech has kanji or more hiragana.
 */
internal fun isSpeechOverArt(text: String): Boolean {
    val hiragana = text.count { Character.UnicodeBlock.of(it) == Character.UnicodeBlock.HIRAGANA }
    return hiragana >= MIN_SPEECH_HIRAGANA || text.any { Character.isIdeographic(it.code) }
}

private const val MIN_SCORE = 0.25f
private const val MAX_SHARE_TOUCHED = 0.3f
private const val MIN_SPEECH_HIRAGANA = 2
