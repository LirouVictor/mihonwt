package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import eu.kanade.translation.model.Area
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * MobileSAM, a model that outlines whatever fills a box it is given, here each bubble's likely box. Its code and
 * weights are under the Apache License 2.0, and its export, by Acly, under the MIT License. Its 45 MB are downloaded
 * the first time from Acly/MobileSAM at revision [REVISION].
 */
class MobileSam private constructor(
    private val encoder: OrtSession,
    private val decoder: OrtSession,
) : BubbleShaper {

    override fun shapes(page: Bitmap, texts: List<ShapelessText>): List<BubbleShape?> {
        // It outlines something in any box, so it is asked only about bubbles
        if (texts.all { it.bubble == null }) return texts.map { null }
        val scale = INPUT_SIZE.toFloat() / max(page.width, page.height)
        val inset = shapeInset(page.width, page.height)
        return encode(page, scale).use { encoded ->
            val embeddings = encoded.get(0) as OnnxTensor
            texts.map { text ->
                text.bubble
                    ?.let { listOf(shapeIn(it, embeddings, scale, inset)) }
                    ?.around(text.text)
            }
        }
    }

    /** Runs the encoder, once for all the bubbles of [page]. */
    private fun encode(page: Bitmap, scale: Float): OrtSession.Result {
        val width = (page.width * scale).roundToInt().coerceIn(1, INPUT_SIZE)
        val height = (page.height * scale).roundToInt().coerceIn(1, INPUT_SIZE)
        val scaled = page.shrunkTo(width, height)
        val colors = IntArray(width * height)
        scaled.getPixels(colors, 0, width, 0, 0, width, height)
        if (scaled !== page) scaled.recycle()
        val input = FloatArray(3 * colors.size)
        colors.forEachIndexed { i, color ->
            input[3 * i] = (color shr 16 and 0xFF).toFloat()
            input[3 * i + 1] = (color shr 8 and 0xFF).toFloat()
            input[3 * i + 2] = (color and 0xFF).toFloat()
        }
        return tensor(input, height.toLong(), width.toLong(), 3).use { encoder.run(mapOf("input_image" to it)) }
    }

    private fun shapeIn(box: Area, embeddings: OnnxTensor, scale: Float, inset: Float): BubbleShape {
        val right = box.x + box.width
        val bottom = box.y + box.height
        val corners = floatArrayOf(box.x * scale, box.y * scale, right * scale, bottom * scale)
        val inputs = mapOf(
            "point_coords" to tensor(corners, 1, 2, 2),
            "point_labels" to tensor(floatArrayOf(BOX_TOP_LEFT, BOX_BOTTOM_RIGHT), 1, 2),
            "mask_input" to tensor(FloatArray(MASK_SIZE * MASK_SIZE), 1, 1, MASK_SIZE.toLong(), MASK_SIZE.toLong()),
            "has_mask_input" to tensor(floatArrayOf(0f), 1),
            // Only sizes the full mask, which goes unused, so it is kept small
            "orig_im_size" to tensor(floatArrayOf(MASK_SIZE.toFloat(), MASK_SIZE.toFloat()), 2),
        )
        val scores = try {
            decoder.run(inputs + ("image_embeddings" to embeddings)).use { result ->
                (result.get("low_res_masks").get() as OnnxTensor).floatBuffer.toArray()
            }
        } finally {
            inputs.values.forEach { it.close() }
        }
        val mask = MaskScores(scores, MASK_SIZE, MASK_SIZE)
        val maskScale = scale * MASK_SIZE / INPUT_SIZE
        val margin = min(box.width, box.height) * BOX_MARGIN
        return BubbleShape(box.x - margin, box.y - margin, right + margin, bottom + margin, inset) { x, y ->
            mask.at(x * maskScale, y * maskScale) > 0
        }
    }

    private fun tensor(values: FloatArray, vararg shape: Long) =
        OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(values), shape)

    override fun close() {
        encoder.close()
        decoder.close()
    }

    companion object {
        const val REVISION = "0d3b403339b4674a82493d5e97964dd78089ddc8"

        private const val INPUT_SIZE = 1024
        private const val MASK_SIZE = 256
        private const val BOX_TOP_LEFT = 2f
        private const val BOX_BOTTOM_RIGHT = 3f
        private const val BOX_MARGIN = 0.05f

        private const val ENCODER = "mobile_sam_image_encoder.onnx"
        private const val DECODER = "sam_mask_decoder_single.onnx"
        private val FILES = mapOf(
            ENCODER to 28_157_093L,
            DECODER to 16_501_323L,
        )

        /** Whether its models are on the device, so loading it won't download them. */
        fun isDownloaded(context: Context) = FILES.all { (name, size) -> file(context, name).length() == size }

        fun downloadedBytes(context: Context) = FILES.keys.sumOf { file(context, it).length() }

        /** Deletes its downloaded models, so the next chapter translated with it downloads them again. */
        fun delete(context: Context) {
            directory(context).deleteRecursively()
        }

        /** Loads the models, first downloading them if they aren't on the device yet, as [listener] hears. */
        suspend fun load(context: Context, listener: DownloadListener): MobileSam = withContext(Dispatchers.IO) {
            val files = FILES.entries.associate { (name, size) ->
                file(context, name) to
                    ModelFile("https://huggingface.co/Acly/MobileSAM/resolve/$REVISION/$name", size)
            }
            downloadModelFiles(files, listener)
            // Without XNNPACK, as pages differ in size, and images of changing size crashed it with PP-OCRv6
            fun session(name: String) = OrtEnvironment.getEnvironment().createSession(
                file(context, name).path,
                ortSessionOptions(xnnpack = false).apply { setIntraOpNumThreads(fastThreads()) },
            )
            MobileSam(session(ENCODER), session(DECODER))
        }

        private fun directory(context: Context) = File(context.noBackupFilesDir, "mobile-sam-${REVISION.take(8)}")

        private fun file(context: Context, name: String) = File(directory(context), name)
    }
}
