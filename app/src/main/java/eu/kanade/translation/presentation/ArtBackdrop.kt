package eu.kanade.translation.presentation

import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import ca.mpreg.imagedecoder.ImageDecoder
import okio.BufferedSource
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A page's [image], as the reader shows it once cropped to [crop], to blur the art behind text outside bubbles. */
class PageArt(val image: BufferedSource, val crop: Rect?)

/**
 * The art under translated text outside a bubble, blurred until its letters are gone, lightened or darkened so the
 * text stands out, and faded at its edges into the page, to draw over [bounds] of the image. Text on it is lettered
 * white when it was darkened.
 */
class ArtBackdrop(val bitmap: Bitmap, val bounds: RectF, val isDark: Boolean)

/**
 * Returns the blurred backdrop of each of [areas], by index, in the coordinates of a translation [imageWidth] wide,
 * each blurred about as much as the size of its letters, from [letterSizes].
 */
internal fun artBackdrops(
    art: PageArt,
    imageWidth: Float,
    areas: List<RectF>,
    letterSizes: List<Float>,
): Map<Int, ArtBackdrop> {
    if (areas.isEmpty()) return emptyMap()
    return ImageDecoder.open(art.image.peek().inputStream()).use { decoder ->
        // The translation was made on the whole page; a cropped page's blocks were moved by the crop
        val scale = if (art.crop == null) decoder.width / imageWidth else 1f
        val offsetX = art.crop?.left ?: 0
        val offsetY = art.crop?.top ?: 0
        areas.indices.mapNotNull { i ->
            val area = areas[i]
            val region = Rect(
                ((area.left * scale).toInt() + offsetX).coerceIn(0, decoder.width),
                ((area.top * scale).toInt() + offsetY).coerceIn(0, decoder.height),
                ((area.right * scale).roundToInt() + offsetX).coerceIn(0, decoder.width),
                ((area.bottom * scale).roundToInt() + offsetY).coerceIn(0, decoder.height),
            )
            if (region.isEmpty) return@mapNotNull null
            // Letters about LETTER_PIXELS across once shrunk, so the same small blur wipes out any size of lettering
            val sample = max(1, (letterSizes[i] * scale / LETTER_PIXELS).toInt())
            val decoded = decoder.decodeToBitmap(region, sample)
            val readable = if (decoded.config == Bitmap.Config.ARGB_8888) {
                decoded
            } else {
                decoded.copy(Bitmap.Config.ARGB_8888, false).also { decoded.recycle() }
            }
            val width = readable.width
            val height = readable.height
            val pixels = IntArray(width * height)
            readable.getPixels(pixels, 0, width, 0, 0, width, height)
            readable.recycle()
            val isDark = blurBackdrop(pixels, width, height)
            val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
            val bounds = RectF(
                (region.left - offsetX) / scale,
                (region.top - offsetY) / scale,
                (region.right - offsetX) / scale,
                (region.bottom - offsetY) / scale,
            )
            i to ArtBackdrop(bitmap, bounds, isDark)
        }.toMap()
    }
}

/**
 * Blurs [pixels], an image [width] by [height], in place, takes it toward white or, for dark art, toward black, and
 * fades its edges. Returns whether the art was dark.
 */
internal fun blurBackdrop(pixels: IntArray, width: Int, height: Int): Boolean {
    val channels = Array(3) { channel ->
        val shift = 16 - 8 * channel
        IntArray(pixels.size) { pixels[it] shr shift and 0xFF }
    }
    // Three box blurs come close to a gaussian one
    channels.forEach { values ->
        repeat(BLUR_PASSES) {
            boxBlur(values, width, height, horizontal = true)
            boxBlur(values, width, height, horizontal = false)
        }
    }
    val luminance = pixels.indices.sumOf { i ->
        LUMA_RED * channels[0][i] + LUMA_GREEN * channels[1][i] + LUMA_BLUE * channels[2][i]
    } / pixels.size
    val isDark = luminance < DARK_LUMINANCE
    val target = if (isDark) 0 else 255
    for (y in 0..<height) {
        for (x in 0..<width) {
            val i = y * width + x
            val edge = minOf(x, y, width - 1 - x, height - 1 - y)
            val alpha = min(255, (edge + 1) * 255 / (FADE_PIXELS + 1))
            fun mixed(value: Int) = (value + (target - value) * TOWARD_PLAIN).roundToInt()
            pixels[i] = (alpha shl 24) or
                (mixed(channels[0][i]) shl 16) or
                (mixed(channels[1][i]) shl 8) or
                mixed(channels[2][i])
        }
    }
    return isDark
}

/** Averages each of [values] with its [BLUR_RADIUS] neighbors on each side along a row or column, edges repeated. */
private fun boxBlur(values: IntArray, width: Int, height: Int, horizontal: Boolean) {
    val lines = if (horizontal) height else width
    val length = if (horizontal) width else height
    val line = IntArray(length)
    for (l in 0..<lines) {
        fun index(k: Int) = if (horizontal) l * width + k else k * width + l
        for (k in 0..<length) line[k] = values[index(k)]
        for (k in 0..<length) {
            var sum = 0
            for (d in -BLUR_RADIUS..BLUR_RADIUS) sum += line[(k + d).coerceIn(0, length - 1)]
            values[index(k)] = sum / (2 * BLUR_RADIUS + 1)
        }
    }
}

private const val LETTER_PIXELS = 4f
private const val BLUR_RADIUS = 2
private const val BLUR_PASSES = 3
private const val FADE_PIXELS = 3
private const val TOWARD_PLAIN = 0.4f
private const val DARK_LUMINANCE = 110
private const val LUMA_RED = 0.299
private const val LUMA_GREEN = 0.587
private const val LUMA_BLUE = 0.114
