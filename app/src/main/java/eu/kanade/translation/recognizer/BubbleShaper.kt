package eu.kanade.translation.recognizer

import android.graphics.Bitmap
import eu.kanade.translation.model.Area
import eu.kanade.translation.model.TranslationBlock
import java.io.Closeable
import kotlin.math.max
import kotlin.math.min

/** Finds the exact inside of the speech bubbles around texts already found on a page. */
interface BubbleShaper : Closeable {
    /** Returns the bubble around each of [texts] on [page], or null for those it finds none around. */
    fun shapes(page: Bitmap, texts: List<ShapelessText>): List<BubbleShape?>
}

/**
 * The box around a text on a page and the one its bubble likely fills, both at page coordinates. [bubble] is null for
 * text that seems to be in none, as text over art.
 */
class ShapelessText(val text: Area, val bubble: Area?)

/** Returns where [block]'s text is, and its bubble going by [placed], the same block placed in it by the app. */
internal fun shapelessText(block: TranslationBlock, placed: TranslationBlock): ShapelessText {
    val bubble = placed.outline
        ?: placed.bubble.ifEmpty { null }?.let { areas ->
            val left = areas.minOf { it.x }
            val top = areas.minOf { it.y }
            Area(left, top, areas.maxOf { it.x + it.width } - left, areas.maxOf { it.y + it.height } - top)
        }
    return ShapelessText(Area(block.x, block.y, block.width, block.height), bubble)
}

/**
 * The inside of a speech bubble within the box from [left], [top] to [right], [bottom], at page coordinates. Its edge
 * runs over the bubble's outline, so it is painted [inset] pixels short of it. [isInside] tells the points of the box
 * that are in the bubble.
 */
class BubbleShape(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val inset: Float,
    private val isInside: (x: Float, y: Float) -> Boolean,
) {
    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom && isInside(x, y)

    /** Whether the whole circle [inset] around [x], [y] is in the bubble. */
    fun containsInset(x: Float, y: Float): Boolean {
        val diagonal = inset * DIAGONAL
        return contains(x, y) &&
            contains(x - inset, y) &&
            contains(x + inset, y) &&
            contains(x, y - inset) &&
            contains(x, y + inset) &&
            contains(x - diagonal, y - diagonal) &&
            contains(x + diagonal, y - diagonal) &&
            contains(x - diagonal, y + diagonal) &&
            contains(x + diagonal, y + diagonal)
    }

    /** This shape on the page that the image it was found on was cut from at [x], [y]. */
    fun movedBy(x: Float, y: Float) = BubbleShape(left + x, top + y, right + x, bottom + y, inset) { px, py ->
        isInside(px - x, py - y)
    }
}

/** Returns the one of these shapes that holds the most of [text], if it holds most of it. */
internal fun List<BubbleShape>.around(text: Area): BubbleShape? = map { it to it.shareOf(text) }
    .filter { (_, share) -> share >= MIN_SHARE_IN_SHAPE }
    .maxByOrNull { (_, share) -> share }
    ?.first

private fun BubbleShape.shareOf(area: Area): Float {
    val points = (0..<SAMPLES * SAMPLES).count { i ->
        val x = area.x + area.width * (i % SAMPLES + 0.5f) / SAMPLES
        val y = area.y + area.height * (i / SAMPLES + 0.5f) / SAMPLES
        contains(x, y)
    }
    return points.toFloat() / (SAMPLES * SAMPLES)
}

/** Scores laid out in a grid of [width] by [height], row by row, above 0 inside a bubble. */
internal class MaskScores(private val values: FloatArray, private val width: Int, private val height: Int) {
    /** The score at a point of the grid, between those of the four cells around it. */
    fun at(x: Float, y: Float): Float {
        val fromX = (x - 0.5f).coerceIn(0f, width - 1f)
        val fromY = (y - 0.5f).coerceIn(0f, height - 1f)
        val left = fromX.toInt()
        val top = fromY.toInt()
        val right = min(left + 1, width - 1)
        val bottom = min(top + 1, height - 1)
        val shareX = fromX - left
        val shareY = fromY - top
        val upper = values[top * width + left] * (1 - shareX) + values[top * width + right] * shareX
        val lower = values[bottom * width + left] * (1 - shareX) + values[bottom * width + right] * shareX
        return upper * (1 - shareY) + lower * shareY
    }
}

/** How far short of a bubble's edge to paint on a page of [width] by [height], whose masks are far coarser than it. */
internal fun shapeInset(width: Int, height: Int): Float = max(width, height) * INSET_SHARE

private const val DIAGONAL = 0.7071f
private const val SAMPLES = 12
private const val MIN_SHARE_IN_SHAPE = 0.6f

// 3 pixels on a page 1600 high, which kept the outlines of test pages
private const val INSET_SHARE = 0.002f
