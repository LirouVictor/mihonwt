package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer

/**
 * ogkalu's comic text and bubble detector, an RT-DETR-v2 model under the Apache License 2.0, which the app's own
 * detector was taught from. It is larger and slower, but finds Japanese captions drawn over the art that the other
 * misses, so it searches raw Japanese pages too. Its 11 MB model is downloaded the first time from
 * ogkalu/comic-text-and-bubble-detector at revision [REVISION].
 */
class OgkaluDetector private constructor(private val session: OrtSession) : TextFinder, Closeable {

    override fun detect(page: Bitmap): List<TextBox> {
        val env = OrtEnvironment.getEnvironment()
        // The model takes the page stretched to a square and gives boxes back at the size it is told
        val input = page.scale(INPUT_SIZE, INPUT_SIZE)
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        input.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        if (input !== page) input.recycle()
        val plane = INPUT_SIZE * INPUT_SIZE
        val image = FloatArray(3 * plane)
        for (i in 0..<plane) {
            val color = pixels[i]
            image[i] = (color shr 16 and 0xFF) * BYTE_TO_UNIT
            image[plane + i] = (color shr 8 and 0xFF) * BYTE_TO_UNIT
            image[2 * plane + i] = (color and 0xFF) * BYTE_TO_UNIT
        }

        val sizeShape = longArrayOf(1, 2)
        val sizeType = (session.inputInfo.getValue(SIZES_INPUT).info as TensorInfo).type
        val sizes = if (sizeType == OnnxJavaType.INT64) {
            OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(longArrayOf(page.width.toLong(), page.height.toLong())),
                sizeShape,
            )
        } else {
            OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(page.width, page.height)), sizeShape)
        }
        return OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(image),
            longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()),
        ).use {
            sizes.use { _ ->
                session.run(mapOf(IMAGES_INPUT to it, SIZES_INPUT to sizes)).use { result ->
                    val labels = when (val value = result.get("labels").get().value) {
                        is Array<*> -> when (val first = value.first()) {
                            is LongArray -> first
                            is IntArray -> LongArray(first.size) { i -> first[i].toLong() }
                            else -> throw IOException("Unexpected detector labels")
                        }
                        else -> throw IOException("Unexpected detector labels")
                    }

                    @Suppress("UNCHECKED_CAST")
                    val boxes = (result.get("boxes").get().value as Array<Array<FloatArray>>).first()
                    val scores = (result.get("scores").get().value as Array<FloatArray>).first()
                    ogkaluTextBoxes(labels, boxes, scores)
                }
            }
        }
    }

    override fun close() = session.close()

    companion object {
        const val REVISION = "16e8a622f91fabc6b5b65c96d32d1183f8843546"

        private const val INPUT_SIZE = 640
        private const val BYTE_TO_UNIT = 1 / 255f
        private const val IMAGES_INPUT = "images"
        private const val SIZES_INPUT = "orig_target_sizes"

        private const val DIR_PREFIX = "ogkalu-"
        private const val MODEL = "detector-v4-s_int8.onnx"
        private const val MODEL_SIZE = 11_120_765L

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
        suspend fun load(context: Context, listener: DownloadListener): OgkaluDetector = withContext(Dispatchers.IO) {
            val file = file(context)
            val model = ModelFile(
                "https://huggingface.co/ogkalu/comic-text-and-bubble-detector/resolve/$REVISION/$MODEL",
                MODEL_SIZE,
            )
            downloadModelFiles(mapOf(file to model), listener)
            val environment = OrtEnvironment.getEnvironment()
            // XNNPACK runs the model's convolutions with ARM's vector instructions; the rest stays on the default CPU
            // provider, which also takes over when XNNPACK can't load
            val session = try {
                environment.createSession(file.path, ortSessionOptions(xnnpack = true))
            } catch (e: OrtException) {
                logcat(LogPriority.WARN, e)
                environment.createSession(file.path, ortSessionOptions(xnnpack = false))
            }
            OgkaluDetector(session)
        }

        private fun file(context: Context) = File(context.noBackupFilesDir, "$DIR_PREFIX${REVISION.take(8)}/$MODEL")
    }
}

/**
 * Returns the text boxes of the detector's output, without those it found twice, once with each label, each with the
 * box it found around its bubble as its [TextBox.outline].
 */
internal fun ogkaluTextBoxes(labels: LongArray, boxes: Array<FloatArray>, scores: FloatArray): List<TextBox> {
    fun found(label: Long, minScore: Float) = labels.indices
        .filter { i ->
            val (left, top, right, bottom) = boxes[i].toList()
            labels[i] == label && scores[i] >= minScore && right > left && bottom > top
        }
        .map { i ->
            val (left, top, right, bottom) = boxes[i].toList()
            Pair(scores[i], TextBox(left, top, right, bottom, isOverArt = label == OGKALU_TEXT_OUTSIDE_BUBBLE))
        }
    val texts = found(OGKALU_TEXT_IN_BUBBLE, MIN_TEXT_IN_BUBBLE_SCORE) +
        found(OGKALU_TEXT_OUTSIDE_BUBBLE, MIN_TEXT_OUTSIDE_BUBBLE_SCORE)
    val kept = mutableListOf<TextBox>()
    texts.sortedByDescending { it.first }.forEach { (_, box) ->
        if (kept.none { it.overlapShare(box) >= MAX_SAME_TEXT_OVERLAP }) kept += box
    }
    return withOutlines(kept, found(OGKALU_BUBBLE, MIN_OUTLINE_SCORE).map { it.second })
}

/**
 * Finds text with [main], then adds what [extra] finds that isn't mostly inside one of its boxes. A box of [extra]
 * around more of a bubble than [main]'s is added too, and [outermostBoxes] then keeps it whole. Boxes of [main] take
 * the outlines of bubbles that either found.
 */
class JoinedTextFinder(private val main: TextFinder, private val extra: TextFinder) : TextFinder {
    override fun detect(page: Bitmap): List<TextBox> {
        val mainBoxes = main.detect(page)
        val extraFound = extra.detect(page)
        val extraBoxes = extraFound.filter { box ->
            mainBoxes.none { box.shareInside(it) >= MIN_SHARE_INSIDE_MAIN }
        }
        val outlines = (mainBoxes + extraFound).mapNotNull { it.outline }
        return withOutlines(mainBoxes, outlines) + extraBoxes
    }
}

private const val OGKALU_BUBBLE = 0L
private const val OGKALU_TEXT_IN_BUBBLE = 1L
private const val OGKALU_TEXT_OUTSIDE_BUBBLE = 2L
private const val MIN_TEXT_IN_BUBBLE_SCORE = 0.3f
private const val MIN_TEXT_OUTSIDE_BUBBLE_SCORE = 0.5f
private const val MIN_SHARE_INSIDE_MAIN = 0.6f
