package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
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
 * Finds the text of speech bubbles and captions on a page with drmzero's Ascon bubble detector, a YOLOX-tiny model
 * taught from ogkalu's comic text and bubble detector on manga, webtoons and comics, under the Apache License 2.0.
 * The app carries its ascon-bubble-tiny-int8.onnx at revision 9a9c036fa366de697566392019ac4ec62003ab03; it found as
 * much text as ogkalu's on saved chapters, several times faster.
 */
class BubbleDetector private constructor(private val session: OrtSession) : TextFinder, Closeable {

    override fun detect(page: Bitmap): List<TextBox> {
        // The model takes the page fitted into a square, padded with black at the right and bottom
        val pageScale = max(page.width, page.height).toFloat() / INPUT_SIZE
        val width = (page.width / pageScale).roundToInt().coerceIn(1, INPUT_SIZE)
        val height = (page.height / pageScale).roundToInt().coerceIn(1, INPUT_SIZE)
        val input = page.shrunkTo(width, height)
        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)
        if (input !== page) input.recycle()
        val plane = INPUT_SIZE * INPUT_SIZE
        val image = FloatArray(3 * plane)
        for (y in 0..<height) {
            for (x in 0..<width) {
                val color = pixels[y * width + x]
                val i = y * INPUT_SIZE + x
                // Blue, green, red, from 0 to 255
                image[i] = (color and 0xFF).toFloat()
                image[plane + i] = (color shr 8 and 0xFF).toFloat()
                image[2 * plane + i] = (color shr 16 and 0xFF).toFloat()
            }
        }

        val env = OrtEnvironment.getEnvironment()
        return OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(image),
            longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()),
        ).use {
            session.run(mapOf(IMAGES_INPUT to it)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val rows = (result.get(0).value as Array<Array<FloatArray>>).first()
                textBoxes(rows, pageScale)
            }
        }
    }

    override fun close() = session.close()

    /**
     * Returns this page scaled down to [width] by [height] in halves first, as scaling straight down samples only a
     * few of its pixels: thin lettering, as in dense Japanese columns, then fades and its text scores too low.
     */
    private fun Bitmap.shrunkTo(width: Int, height: Int): Bitmap {
        var shrunk = this
        while (shrunk.width / 2 >= width && shrunk.height / 2 >= height) {
            val half = shrunk.scale(shrunk.width / 2, shrunk.height / 2)
            if (shrunk !== this) shrunk.recycle()
            shrunk = half
        }
        val scaled = shrunk.scale(width, height)
        if (shrunk !== this && shrunk !== scaled) shrunk.recycle()
        return scaled
    }

    companion object {
        private const val INPUT_SIZE = 448
        private const val IMAGES_INPUT = "images"

        private const val MODEL_ASSET = "ascon-bubble-tiny-int8.onnx"

        // Downloaded by versions before the model came with the app
        private const val OLD_MODEL_FILE = "bubble_detector_v4_s_int8.onnx"

        /** Loads the detector from the model that comes with the app. */
        suspend fun load(context: Context): BubbleDetector = withContext(Dispatchers.IO) {
            File(context.noBackupFilesDir, OLD_MODEL_FILE).delete()
            val model = context.assets.open(MODEL_ASSET).use { it.readBytes() }
            val environment = OrtEnvironment.getEnvironment()
            // XNNPACK runs the model's convolutions with ARM's vector instructions; the rest stays on the default CPU
            // provider, which also takes over when XNNPACK can't load
            val session = try {
                environment.createSession(model, ortSessionOptions(xnnpack = true))
            } catch (e: OrtException) {
                logcat(LogPriority.WARN, e)
                environment.createSession(model, ortSessionOptions(xnnpack = false))
            }
            BubbleDetector(session)
        }
    }
}

/** Finds the text of speech bubbles and captions on a page. */
interface TextFinder {
    /** Returns the boxes around the text of bubbles and captions on [page], at its own coordinates. */
    fun detect(page: Bitmap): List<TextBox>
}

/** Options for an ONNX Runtime session of a model run on the CPU, with [xnnpack] or without it. */
internal fun ortSessionOptions(xnnpack: Boolean) = OrtSession.SessionOptions().apply {
    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    // Idle threads would otherwise spin waiting for work, taking the cores OCR reads on at the same time
    addConfigEntry("session.intra_op.allow_spinning", "0")
    if (xnnpack) addXnnpack(mapOf("intra_op_num_threads" to fastThreads().toString()))
}

/** How many threads to run a model on: phones pair a few fast cores with slower ones, which would hold them back. */
internal fun fastThreads() = Runtime.getRuntime().availableProcessors().coerceAtMost(MAX_FAST_THREADS)

private const val MAX_FAST_THREADS = 4
