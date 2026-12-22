package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import eu.kanade.translation.model.Area
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A YOLO model that outlines the speech bubbles of a page, downloaded from [url]. */
enum class SegmentationModel(
    internal val fileName: String,
    internal val url: String,
    internal val size: Long,
    /** Whether it takes only [PAGE_SIZE] squares, rather than images of any size. */
    internal val isFixedSize: Boolean,
) {
    /**
     * MangaLens by huyvux3005, taught on Japanese manga, as exported by mednasserallah. Its page gives both
     * CC BY-NC 4.0 and Apache License 2.0 as its licence.
     */
    MANGALENS(
        fileName = "mangalens-6839b4ea.onnx",
        url = "https://huggingface.co/mednasserallah/manga109-segmentation-bubble-onnx/resolve/" +
            "6839b4ea9d95be14f5bbd21ac675d92a7da95ed0/manga109_segmentation_bubble_1024.onnx",
        size = 11_845_329L,
        isFixedSize = true,
    ),

    /** kitsumed's speech bubble model, under the GNU General Public License 3.0. */
    KITSUMED(
        fileName = "kitsumed-72da6988.onnx",
        url = "https://huggingface.co/kitsumed/yolov8m_seg-speech-bubble/resolve/" +
            "72da69887f170d64734b14f3f0fc9e41762d01e0/model_dynamic.onnx",
        size = 108_982_949L,
        isFixedSize = false,
    ),
}

/** Finds the bubbles of a whole page at once with [model]. */
class BubbleSegmenter private constructor(
    private val model: SegmentationModel,
    private val session: OrtSession,
) : BubbleShaper {

    override fun shapes(page: Bitmap, texts: List<ShapelessText>): List<BubbleShape?> {
        if (texts.isEmpty()) return emptyList()
        val inset = shapeInset(page.width, page.height)
        val onPage = segment(page, PAGE_SIZE, MIN_PAGE_SCORE, inset)
        return texts.map { text ->
            onPage.around(text.text)
                // Seen up close, it finds bubbles it missed on the page, as see-through ones, though so unsurely that it
                // would also find some around text over art
                ?: text.bubble.takeUnless { model.isFixedSize }?.let { shapeUpClose(page, text.text, it, inset) }
        }
    }

    private fun shapeUpClose(page: Bitmap, text: Area, bubble: Area, inset: Float): BubbleShape? {
        val margin = max(bubble.width, bubble.height) * CLOSE_UP_MARGIN
        val left = (bubble.x - margin).toInt().coerceIn(0, page.width - 1)
        val top = (bubble.y - margin).toInt().coerceIn(0, page.height - 1)
        val right = ceil(bubble.x + bubble.width + margin).toInt().coerceIn(left + 1, page.width)
        val bottom = ceil(bubble.y + bubble.height + margin).toInt().coerceIn(top + 1, page.height)
        val closeUp = Bitmap.createBitmap(page, left, top, right - left, bottom - top)
        val textOnCloseUp = text.copy(x = text.x - left, y = text.y - top)
        return try {
            segment(closeUp, CLOSE_UP_SIZE, MIN_CLOSE_UP_SCORE, inset)
                .around(textOnCloseUp)
                ?.movedBy(left.toFloat(), top.toFloat())
        } finally {
            if (closeUp !== page) closeUp.recycle()
        }
    }

    /** Returns the bubbles on [image], which the model takes with its longer side [size] long. */
    private fun segment(image: Bitmap, size: Int, minScore: Float, inset: Float): List<BubbleShape> {
        val scale = size.toFloat() / max(image.width, image.height)
        val width = (image.width * scale).roundToInt().coerceIn(1, size)
        val height = (image.height * scale).roundToInt().coerceIn(1, size)
        val inputWidth = if (model.isFixedSize) size else width.roundedUpToStride()
        val inputHeight = if (model.isFixedSize) size else height.roundedUpToStride()
        val scaled = image.shrunkTo(width, height)
        val colors = IntArray(width * height)
        scaled.getPixels(colors, 0, width, 0, 0, width, height)
        if (scaled !== image) scaled.recycle()
        val plane = inputWidth * inputHeight
        val input = FloatArray(3 * plane) { PADDING }
        for (y in 0..<height) {
            for (x in 0..<width) {
                val color = colors[y * width + x]
                val i = y * inputWidth + x
                input[i] = (color shr 16 and 0xFF) * BYTE_TO_UNIT
                input[plane + i] = (color shr 8 and 0xFF) * BYTE_TO_UNIT
                input[2 * plane + i] = (color and 0xFF) * BYTE_TO_UNIT
            }
        }
        val shape = longArrayOf(1, 3, inputHeight.toLong(), inputWidth.toLong())
        return OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(input), shape).use { tensor ->
            session.run(mapOf(IMAGES_INPUT to tensor)).use { result ->
                val found = (result.get(FOUND_OUTPUT).get() as OnnxTensor).floatBuffer.toArray()
                val masks = (result.get(MASKS_OUTPUT).get() as OnnxTensor).floatBuffer.toArray()
                segmentedShapes(found, masks, inputWidth, inputHeight, scale, minScore, inset)
            }
        }
    }

    override fun close() = session.close()

    companion object {
        private const val PAGE_SIZE = 1024
        private const val CLOSE_UP_SIZE = 640
        private const val STRIDE = 32
        private const val BYTE_TO_UNIT = 1 / 255f
        private const val PADDING = 114 * BYTE_TO_UNIT
        private const val IMAGES_INPUT = "images"
        private const val FOUND_OUTPUT = "output0"
        private const val MASKS_OUTPUT = "output1"
        private const val MIN_PAGE_SCORE = 0.25f

        // Of a see-through bubble's text up close it is seldom surer than this
        private const val MIN_CLOSE_UP_SCORE = 0.1f
        private const val CLOSE_UP_MARGIN = 0.8f

        private fun Int.roundedUpToStride() = (this + STRIDE - 1) / STRIDE * STRIDE

        /** Whether [model] is on the device, so loading it won't download it. */
        fun isDownloaded(context: Context, model: SegmentationModel) = file(context, model).length() == model.size

        fun downloadedBytes(context: Context, model: SegmentationModel) = file(context, model).length()

        /** Deletes [model], so the next chapter translated with it downloads it again. */
        fun delete(context: Context, model: SegmentationModel) {
            file(context, model).delete()
        }

        /** Loads [model], first downloading it if it isn't on the device yet, as [listener] hears. */
        suspend fun load(
            context: Context,
            model: SegmentationModel,
            listener: DownloadListener,
        ): BubbleSegmenter = withContext(Dispatchers.IO) {
            val file = file(context, model)
            downloadModelFiles(mapOf(file to ModelFile(model.url, model.size)), listener)
            val environment = OrtEnvironment.getEnvironment()
            // Images of changing size crashed XNNPACK with PP-OCRv6
            val withoutXnnpack = ortSessionOptions(xnnpack = false).apply { setIntraOpNumThreads(fastThreads()) }
            val session = if (model.isFixedSize) {
                try {
                    environment.createSession(file.path, ortSessionOptions(xnnpack = true))
                } catch (e: OrtException) {
                    logcat(LogPriority.WARN, e)
                    environment.createSession(file.path, withoutXnnpack)
                }
            } else {
                environment.createSession(file.path, withoutXnnpack)
            }
            BubbleSegmenter(model, session)
        }

        private fun file(context: Context, model: SegmentationModel) =
            File(context.noBackupFilesDir, "bubble-shapes/${model.fileName}")
    }
}

internal fun FloatBuffer.toArray() = FloatArray(remaining()).also(::get)

/**
 * Returns the bubbles in a YOLO segmentation model's output for an input of [inputWidth] by [inputHeight], [scale]
 * times the size of its image. [found] holds, one row for each value, every candidate's centre x, centre y, width,
 * height, score and the weight of each of [MASKS] masks. [masks] are those masks, a quarter of the input's size, whose
 * weighted sum is above 0 inside the candidate's bubble. Of candidates for the same bubble only the surest is kept.
 */
internal fun segmentedShapes(
    found: FloatArray,
    masks: FloatArray,
    inputWidth: Int,
    inputHeight: Int,
    scale: Float,
    minScore: Float,
    inset: Float,
): List<BubbleShape> {
    val candidates = found.size / (FIRST_WEIGHT + MASKS)
    fun value(row: Int, candidate: Int) = found[row * candidates + candidate]
    val kept = mutableListOf<Pair<Int, TextBox>>()
    (0..<candidates)
        .filter { value(SCORE, it) >= minScore }
        .sortedByDescending { value(SCORE, it) }
        .forEach { candidate ->
            val (centerX, centerY, width, height) = List(SCORE) { value(it, candidate) }
            val box = TextBox(
                left = centerX - width / 2,
                top = centerY - height / 2,
                right = centerX + width / 2,
                bottom = centerY + height / 2,
            )
            if (kept.none { (_, other) -> other.overlapShare(box) >= MAX_SAME_BUBBLE_OVERLAP }) kept += candidate to box
        }
    val maskWidth = inputWidth / MASK_STRIDE
    val maskHeight = inputHeight / MASK_STRIDE
    val plane = maskWidth * maskHeight
    return kept.map { (candidate, box) ->
        val sums = FloatArray(plane)
        for (mask in 0..<MASKS) {
            val weight = value(FIRST_WEIGHT + mask, candidate)
            for (i in 0..<plane) sums[i] += weight * masks[mask * plane + i]
        }
        val scores = MaskScores(sums, maskWidth, maskHeight)
        val maskScale = scale / MASK_STRIDE
        BubbleShape(
            left = max(box.left, 0f) / scale,
            top = max(box.top, 0f) / scale,
            right = min(box.right, inputWidth.toFloat()) / scale,
            bottom = min(box.bottom, inputHeight.toFloat()) / scale,
            inset = inset,
        ) { x, y -> scores.at(x * maskScale, y * maskScale) > 0 }
    }
}

private const val SCORE = 4
private const val FIRST_WEIGHT = 5
private const val MASKS = 32
private const val MASK_STRIDE = 4
private const val MAX_SAME_BUBBLE_OVERLAP = 0.6f
