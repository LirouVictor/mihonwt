package eu.kanade.translation.recognizer

import eu.kanade.translation.model.Area
import eu.kanade.translation.model.FoundText
import eu.kanade.translation.model.TranslationBlock
import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** A word read by OCR, at page coordinates, on the line numbered [line]. */
@Serializable
data class Word(
    val text: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val letterHeight: Float,
    val line: Int,
    val angle: Float,
)

/**
 * Groups [words] into one block per speech bubble. ML Kit's own blocks and even its lines can run across bubbles
 * that touch, mixing their text, so each line is first cut where its words are far apart or where a bubble's
 * outline runs between them, read as "|" or seen in [pixels], and the pieces are then joined back by bubble.
 */
fun bubbleBlocks(words: List<Word>, pixels: LightPixels? = null): List<TranslationBlock> {
    val pieces = words.groupBy { it.line }.values.flatMap { line ->
        val sorted = line.sortedBy { it.x }
        val pieces = mutableListOf(mutableListOf<Word>())
        sorted.forEach { word ->
            val previous = pieces.last().lastOrNull()
            val isOutline = word.text.all { it in OUTLINE_CHARS }
            val gap = previous?.let { word.x - (it.x + it.width) } ?: 0f
            val farApart = gap > max(word.letterHeight, previous?.letterHeight ?: 0f) * MAX_WORD_GAP
            if (isOutline || farApart || (previous != null && pixels?.outlineBetween(previous, word) == true)) {
                if (pieces.last().isNotEmpty()) pieces.add(mutableListOf())
            }
            if (!isOutline) pieces.last().add(word)
        }
        pieces.filter { it.isNotEmpty() }.withMarksAttached()
    }
    return mergeBubbleBlocks(pieces.map { it.toBlock() }).filterNot { it.isArt() }
}

/**
 * Returns a block for each text in [found], laid over the OCR [words] inside its box: their union is more exact than
 * a box guessed from a small page image, and their letters give the lettering's size. Words outside every box, like
 * sound effects or signs that the model left out, are dropped. A text without words keeps its own box, with letters
 * as tall as the page's others.
 */
fun blocksOfFoundText(found: List<FoundText>, words: List<Word>): List<TranslationBlock> {
    val pageLetterHeight = words.map { it.letterHeight }.median()
    val wordsByText = words.groupBy { word ->
        val cx = word.x + word.width / 2
        val cy = word.y + word.height / 2
        found
            .filter { text ->
                val margin = word.letterHeight * FOUND_BOX_MARGIN
                cx in text.left - margin..text.right + margin && cy in text.top - margin..text.bottom + margin
            }
            // A word in two boxes belongs to the smaller, as a bubble drawn inside a larger one
            .minByOrNull { (it.right - it.left) * (it.bottom - it.top) }
    }
    return found.mapNotNull { text ->
        if (text.translation.isBlank()) return@mapNotNull null
        val inside = wordsByText[text].orEmpty()
        val letterHeight = inside.map { it.letterHeight }.median()
            ?: pageLetterHeight
            ?: ((text.bottom - text.top) / FALLBACK_LINES)
        val left = inside.minOfOrNull { it.x } ?: text.left
        val top = inside.minOfOrNull { it.y } ?: text.top
        TranslationBlock(
            text = text.text,
            translation = text.translation,
            width = (inside.maxOfOrNull { it.x + it.width } ?: text.right) - left,
            height = (inside.maxOfOrNull { it.y + it.height } ?: text.bottom) - top,
            x = left,
            y = top,
            symHeight = letterHeight,
            symWidth = letterHeight,
            angle = inside.map { it.angle }.median() ?: 0f,
        )
    }
}

internal fun List<Float>.median(): Float? = sorted().getOrNull(size / 2)

/**
 * A box around text that a detector found on a page, at page coordinates, and the box it found around the whole
 * bubble holding it, its [outline], where it found one.
 */
class TextBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val outline: TextBox? = null,
    /** Whether the detector found this text outside any bubble. */
    val isOverArt: Boolean = false,
    /** Whether the detector that found this text also takes sound effects for text. */
    val mayBeSoundEffect: Boolean = false,
)

/**
 * Returns [texts] each with the smallest of [outlines] around most of it, the box the detector found around its whole
 * bubble.
 */
internal fun withOutlines(texts: List<TextBox>, outlines: List<TextBox>): List<TextBox> = texts.map { text ->
    val outline = outlines
        .filter { text.shareInside(it) >= MIN_SHARE_IN_OUTLINE }
        .minByOrNull { (it.right - it.left) * (it.bottom - it.top) }
        ?: return@map text
    TextBox(text.left, text.top, text.right, text.bottom, outline, text.isOverArt, text.mayBeSoundEffect)
}

/**
 * Returns [placed], this block as placed in its bubble, checked against the smallest of the detector's [boxes] around
 * this block's center. Inside the [TextBox.outline] the detector found around its bubble, its bubble and box are cut
 * down to it, as a dashed outline lets the bubble's fill and the box's growth run out into the art. Text the detector
 * found outside bubbles, with art around it, stays this block without a bubble: the light space its fill found was
 * only the white edging around its letters. Other lettering without a bubble keeps the fill only near it, as nothing
 * else stops the fill from running out into the art. [pixels] are those of a page of [imageWidth] by [imageHeight].
 */
fun TranslationBlock.checkedByDetector(
    placed: TranslationBlock,
    boxes: List<TextBox>,
    pixels: LightPixels,
    imageWidth: Int,
    imageHeight: Int,
): TranslationBlock {
    val centerX = x + width / 2
    val centerY = y + height / 2
    val box = boxes
        .filter { centerX in it.left..it.right && centerY in it.top..it.bottom }
        .minByOrNull { (it.right - it.left) * (it.bottom - it.top) }
        ?: return placed
    val outline = box.outline
    val checked = when {
        outline != null -> placed.inOutline(outline)
        box.isOverArt && placed.bubble.isNotEmpty() && isOnArt(pixels, imageWidth, imageHeight) -> this
        box.mayBeSoundEffect -> placed.nearLettering(box, symHeight)
        else -> placed
    }
    return checked.copy(isOverArt = box.isOverArt && outline == null)
}

/** Whether most of a ring around this block's text, from half a letter to a letter and a half out, isn't light. */
private fun TranslationBlock.isOnArt(pixels: LightPixels, imageWidth: Int, imageHeight: Int): Boolean {
    fun grown(letters: Float): IntArray {
        val margin = symHeight * letters
        return intArrayOf(
            (x - margin).toInt().coerceIn(0, imageWidth),
            (y - margin).toInt().coerceIn(0, imageHeight),
            ceil(x + width + margin).toInt().coerceIn(0, imageWidth),
            ceil(y + height + margin).toInt().coerceIn(0, imageHeight),
        )
    }
    val (left, top, right, bottom) = grown(RING_OUTER_LETTERS)
    val (innerLeft, innerTop, innerRight, innerBottom) = grown(RING_INNER_LETTERS)
    if (right <= left || bottom <= top) return false
    val light = pixels.read(left, top, right, bottom)
    val columns = right - left
    var ring = 0
    var dark = 0
    light.forEachIndexed { i, isLight ->
        val px = left + i % columns
        val py = top + i / columns
        if (px in innerLeft..<innerRight && py in innerTop..<innerBottom) return@forEachIndexed
        ring++
        if (!isLight) dark++
    }
    return ring > 0 && dark >= ring * MIN_ART_SHARE
}

/** This block with its bubble and box cut down to [box], the box around its lettering, and [letterSize] around it. */
private fun TranslationBlock.nearLettering(box: TextBox, letterSize: Float): TranslationBlock {
    val area = TextBox(
        left = box.left - letterSize,
        top = box.top - letterSize,
        right = box.right + letterSize,
        bottom = box.bottom + letterSize,
    )
    return inOutline(area).copy(outline = null)
}

/** This block with its bubble and box cut down to [outline], the box a detector found around its whole bubble. */
internal fun TranslationBlock.inOutline(outline: TextBox): TranslationBlock {
    // Detectors' boxes may stop short of the outline's stroke
    val margin = min(outline.right - outline.left, outline.bottom - outline.top) * OUTLINE_MARGIN_SHARE
    val left = outline.left - margin
    val top = outline.top - margin
    val right = outline.right + margin
    val bottom = outline.bottom + margin
    val keptBubble = bubble.mapNotNull { area ->
        val keptLeft = max(area.x, left)
        val keptTop = max(area.y, top)
        val keptRight = min(area.x + area.width, right)
        val keptBottom = min(area.y + area.height, bottom)
        Area(keptLeft, keptTop, keptRight - keptLeft, keptBottom - keptTop)
            .takeIf { it.width > 0 && it.height > 0 }
    }
    val boxLeft = max(x, left)
    val boxTop = max(y, top)
    return copy(
        x = boxLeft,
        y = boxTop,
        width = min(x + width, right) - boxLeft,
        height = min(y + height, bottom) - boxTop,
        bubble = keptBubble,
        outline = Area(outline.left, outline.top, outline.right - outline.left, outline.bottom - outline.top),
    )
}

/**
 * Returns the text boxes among a detector's [rows], each a box's centre x, centre y, width and height on the
 * detector's input, the chance that it holds something, then the scores of a whole bubble, text in a bubble and text
 * outside one. Boxes are scaled back to the page by [pageScale], the page's size over the input's. Boxes around whole
 * bubbles become the [TextBox.outline] of the text inside them, which is found on its own, and of boxes of one kind
 * that cover the same text only the surest is kept.
 */
fun textBoxes(rows: Array<FloatArray>, pageScale: Float): List<TextBox> {
    val found = rows.mapNotNull { row ->
        val label = (LABEL_BUBBLE..LABEL_TEXT_OUTSIDE_BUBBLE).maxBy { row[FIRST_LABEL_SCORE + it] }
        val score = row[OBJECT_SCORE] * row[FIRST_LABEL_SCORE + label]
        val minScore = if (label == LABEL_BUBBLE) MIN_OUTLINE_SCORE else MIN_TEXT_SCORE
        if (score < minScore) return@mapNotNull null
        val (centerX, centerY, width, height) = row.toList()
        val box = TextBox(
            left = (centerX - width / 2) * pageScale,
            top = (centerY - height / 2) * pageScale,
            right = (centerX + width / 2) * pageScale,
            bottom = (centerY + height / 2) * pageScale,
            isOverArt = label == LABEL_TEXT_OUTSIDE_BUBBLE,
        )
        Triple(label, score, box).takeIf { width > 0 && height > 0 }
    }
    val keptByLabel = found.groupBy { it.first }.mapValues { (_, ofLabel) ->
        val kept = mutableListOf<TextBox>()
        ofLabel.sortedByDescending { it.second }.forEach { (_, _, box) ->
            if (kept.none { it.overlapShare(box) >= MAX_SAME_TEXT_OVERLAP }) kept.add(box)
        }
        kept
    }
    val texts = keptByLabel.filterKeys { it != LABEL_BUBBLE }.values.flatten()
    return withOutlines(texts, keptByLabel[LABEL_BUBBLE].orEmpty())
}

/** The area this box shares with [other], over the area the two cover together. */
internal fun TextBox.overlapShare(other: TextBox): Float {
    val width = (min(right, other.right) - max(left, other.left)).coerceAtLeast(0f)
    val height = (min(bottom, other.bottom) - max(top, other.top)).coerceAtLeast(0f)
    val shared = width * height
    val area = (right - left) * (bottom - top) + (other.right - other.left) * (other.bottom - other.top)
    return shared / (area - shared)
}

/** The share of this box's area inside [other]. */
internal fun TextBox.shareInside(other: TextBox): Float {
    val width = min(right, other.right) - max(left, other.left)
    val height = min(bottom, other.bottom) - max(top, other.top)
    return max(width, 0f) * max(height, 0f) / ((right - left) * (bottom - top))
}

/**
 * Groups [words] into one block per box a detector found around a bubble's text or a caption. Words outside every box,
 * like sound effects, are dropped, and so are boxes without words.
 */
fun blocksInBoxes(boxes: List<TextBox>, words: List<Word>): List<TranslationBlock> {
    val wordsByBox = wordsByBox(boxes, words)
    return boxes
        .mapNotNull { box -> wordsByBox[box]?.let(::joinedBlock) }
        .filterNot { it.isArt() }
}

/**
 * Returns the [boxes] that none of [words] is in, whose text OCR missed. A box around the same text as a smaller box
 * isn't one of them, though its words are placed in the smaller box, or its text would be read a second time.
 */
fun boxesWithoutWords(boxes: List<TextBox>, words: List<Word>): List<TextBox> {
    val pageLetterHeight = words.map { it.letterHeight }.median() ?: 0f
    return boxes.filter { box -> words.none { it.isIn(box, pageLetterHeight) } }
}

/** Returns the [words] in each of [boxes], those in more than one of them in the smallest, and with no box those left. */
internal fun wordsByBox(boxes: List<TextBox>, words: List<Word>): Map<TextBox?, List<Word>> {
    val pageLetterHeight = words.map { it.letterHeight }.median() ?: 0f
    return words.groupBy { word ->
        boxes
            .filter { word.isIn(it, pageLetterHeight) }
            // Detectors give the same text more than once, in boxes of different sizes
            .minByOrNull { (it.right - it.left) * (it.bottom - it.top) }
    }
}

private fun Word.isIn(box: TextBox, pageLetterHeight: Float): Boolean {
    val cx = x + width / 2
    val cy = y + height / 2
    // A bubble's outline read as a huge letter would otherwise reach boxes all over the page
    val margin = min(letterHeight, pageLetterHeight) * FOUND_BOX_MARGIN
    return cx in box.left - margin..box.right + margin &&
        cy in box.top - margin..box.bottom + margin &&
        areaInside(box, margin) >= width * height * MIN_WORD_SHARE_IN_BOX
}

private fun Word.areaInside(box: TextBox, margin: Float): Float {
    val width = min(x + this.width, box.right + margin) - max(x, box.left - margin)
    val height = min(y + this.height, box.bottom + margin) - max(y, box.top - margin)
    return max(width, 0f) * max(height, 0f)
}

// Lines are joined by line breaks, top to bottom, so words hyphenated across them are joined back
private fun joinedBlock(words: List<Word>): TranslationBlock? {
    val lines = words.groupBy { it.line }.values.map { line -> line.sortedBy { it.x }.toBlock() }
    if (lines.count { it.isColumn() } > lines.count { it.isRow() }) return columnsBlock(lines)
    return lines.sortedBy { it.y }.reduce(::mergeTextBlock)
}

/**
 * Joins vertical Japanese or Chinese [columns], read from right to left, leaving out furigana: the small kana
 * lettered beside a column to spell its kanji, which would be read twice. Columns are joined without a break, as
 * their text runs on from one to the next. Returns null when only furigana is left.
 */
private fun columnsBlock(columns: List<TranslationBlock>): TranslationBlock? {
    // Furigana can be nearly as wide as a column of kana beside it, but its letters are spaced half as far
    val largestLetter = columns.filter { it.isColumn() }.maxOf { it.letterSpacing() }
    return columns
        .filterNot { it.letterSpacing() < largestLetter * MAX_FURIGANA_SPACING && it.text.all(::isKana) }
        .sortedByDescending { it.x + it.width }
        .reduceOrNull { right, left -> mergeTextBlock(right, left, separator = "") }
}

private fun TranslationBlock.isColumn(): Boolean {
    return height >= width * MIN_COLUMN_RATIO && text.any { it.isCjk() }
}

private fun TranslationBlock.isRow(): Boolean = width >= height * MIN_COLUMN_RATIO

// Furigana over a single kanji is only a letter or two, too short to look like a column
private fun TranslationBlock.letterSpacing(): Float = max(width, height) / text.length

/** Whether this is a letter of Japanese or Chinese: a kanji or kana. */
internal fun Char.isCjk(): Boolean {
    val script = Character.UnicodeScript.of(code)
    return script == Character.UnicodeScript.HAN || isKana(this)
}

private fun isKana(char: Char): Boolean {
    val script = Character.UnicodeScript.of(char.code)
    // The long vowel mark "ー" is common to both kana but counted as neither
    return script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA || char == 'ー'
}

/**
 * Whether a bubble's outline runs between [left] and [right], as where two bubbles touch: a dark stroke across the
 * height of the words with light space on both sides of it, which lettering never leaves between two words.
 */
private fun LightPixels.outlineBetween(left: Word, right: Word): Boolean {
    val gapLeft = ceil(left.x + left.width).toInt()
    val gapRight = right.x.toInt()
    val top = ceil(max(left.y, right.y)).toInt()
    val bottom = min(left.y + left.height, right.y + right.height).toInt()
    val width = gapRight - gapLeft
    val height = bottom - top
    if (width < 3 || height < 3 || gapLeft < 0 || top < 0) return false
    val light = read(gapLeft, top, gapRight, bottom)
    val darkPixels = IntArray(width) { col -> (0..<height).count { row -> !light[row * width + col] } }
    val firstLight = darkPixels.indexOfFirst { it == 0 }
    val lastLight = darkPixels.indexOfLast { it == 0 }
    return (firstLight + 1..<lastLight).any { darkPixels[it] >= height * MIN_OUTLINE_SHARE }
}

/**
 * Joins pieces of a line that hold no letters or digits, like a hyphen or "?!" that OCR read as a word of its own,
 * to the piece before them, or after them at the start of the line, instead of losing them.
 */
private fun List<MutableList<Word>>.withMarksAttached(): List<List<Word>> {
    val pieces = toMutableList()
    var i = 0
    while (i < pieces.size && pieces.size > 1) {
        if (pieces[i].any { word -> word.text.any(Char::isLetterOrDigit) }) {
            i++
        } else if (i > 0) {
            pieces[i - 1].addAll(pieces.removeAt(i))
        } else {
            pieces[1].addAll(0, pieces.removeAt(0))
        }
    }
    return pieces
}

/**
 * Returns the word spelled by [letters], OCR's boxes of each of its letters at page coordinates, leaving out a
 * letter at either end much taller than the rest: a bubble's outline read as "J" or "|", which would otherwise be
 * taken for the size of the lettering. Returns null when no letters are left.
 */
fun wordOf(letters: List<Letter>, line: Int, angle: Float): Word? {
    val median = letters.map { it.height }.sorted().getOrNull(letters.size / 2) ?: return null
    fun isOutline(letter: Letter) = letters.size >= MIN_LETTERS_TO_TRIM && letter.height > median * MAX_LETTER_HEIGHT
    val kept = letters.dropWhile(::isOutline).dropLastWhile(::isOutline).ifEmpty { return null }
    val left = kept.minOf { it.x }
    val top = kept.minOf { it.y }
    return Word(
        text = kept.joinToString("") { it.text },
        x = left,
        y = top,
        width = kept.maxOf { it.x + it.width } - left,
        height = kept.maxOf { it.y + it.height } - top,
        letterHeight = kept.map { it.height }.sorted()[kept.size / 2],
        line = line,
        angle = angle,
    )
}

/** A letter read by OCR, at page coordinates. */
class Letter(val text: String, val x: Float, val y: Float, val width: Float, val height: Float)

/**
 * Whether this block is more likely the artwork read as text than lettering, as marks like "--", prices and numbers
 * on signs, or a lone stroke read as "K". Translating it would only blank part of the drawing. A lone "I" is a word,
 * and so is a lone kanji or kana, as in "何?".
 */
private fun TranslationBlock.isArt(): Boolean {
    val letters = text.filter(Char::isLetter)
    return letters.isEmpty() || (letters.length == 1 && letters != "I" && !letters.single().isCjk())
}

private fun List<Word>.toBlock(): TranslationBlock {
    val left = minOf { it.x }
    val top = minOf { it.y }
    return TranslationBlock(
        text = joinWords().fixLetteringMistakes(),
        width = maxOf { it.x + it.width } - left,
        height = maxOf { it.y + it.height } - top,
        x = left,
        y = top,
        symHeight = first().letterHeight,
        symWidth = first().letterHeight,
        angle = first().angle,
    )
}

// A hyphen or "?!" read as a word of its own is written against the word before it, as it was lettered
private fun List<Word>.joinWords() = buildString {
    this@joinWords.forEachIndexed { i, word ->
        if (i > 0 && word.text.any(Char::isLetterOrDigit)) append(' ')
        append(word.text)
    }
}

/**
 * Joins blocks that look like parts of the same speech bubble. They don't come one after the other, so every pair is
 * compared.
 */
private fun mergeBubbleBlocks(blocks: List<TranslationBlock>): MutableList<TranslationBlock> {
    val merged = blocks.sortedBy { it.y }.toMutableList()
    var i = 0
    while (i < merged.size) {
        val j = (i + 1..<merged.size).firstOrNull { isSameBubble(merged[i], merged[it]) }
        if (j == null) {
            i++
        } else {
            merged[i] = mergeTextBlock(merged[i], merged.removeAt(j))
        }
    }
    return merged
}

/**
 * Whether [below] continues [above]: stacked less than about a line apart and overlapping horizontally. Distances
 * are measured in letter heights, so they hold at any page resolution.
 */
private fun isSameBubble(above: TranslationBlock, below: TranslationBlock): Boolean {
    val lineHeight = max(above.symHeight, below.symHeight)
    val gap = below.y - (above.y + above.height)
    val overlap = min(above.x + above.width, below.x + below.width) - max(above.x, below.x)
    return gap > -lineHeight && gap < lineHeight * 1.2f && overlap > min(above.width, below.width) / 2
}

// Joined by a line break, so a word hyphenated across the lines is joined back before translating
private fun mergeTextBlock(a: TranslationBlock, b: TranslationBlock, separator: String = "\n"): TranslationBlock {
    val newX = min(a.x, b.x)
    val newY = min(a.y, b.y)
    return TranslationBlock(
        text = a.text + separator + b.text,
        width = max(a.x + a.width, b.x + b.width) - newX,
        height = max(a.y + a.height, b.y + b.height) - newY,
        x = newX,
        y = newY,
        symHeight = a.symHeight,
        symWidth = a.symWidth,
        angle = a.angle,
    )
}

private const val OUTLINE_CHARS = "|"

private const val MIN_OUTLINE_SHARE = 0.6f

// Boxes from a model are a little off, by up to about a letter
private const val FOUND_BOX_MARGIN = 1f

private const val FALLBACK_LINES = 3f

private const val MIN_WORD_SHARE_IN_BOX = 0.5f

private const val OBJECT_SCORE = 4
private const val FIRST_LABEL_SCORE = 5
private const val LABEL_BUBBLE = 0
private const val LABEL_TEXT_IN_BUBBLE = 1
private const val LABEL_TEXT_OUTSIDE_BUBBLE = 2

// With pages shrunk in halves, 0.35 found the dense columns of a Japanese chapter and fewer empty boxes than 0.4 did
// before on English ones
private const val MIN_TEXT_SCORE = 0.35f
internal const val MIN_OUTLINE_SCORE = 0.3f
private const val OUTLINE_MARGIN_SHARE = 0.05f
private const val RING_INNER_LETTERS = 0.5f
private const val RING_OUTER_LETTERS = 1.5f
private const val MIN_ART_SHARE = 0.45f
private const val MIN_SHARE_IN_OUTLINE = 0.8f
internal const val MAX_SAME_TEXT_OVERLAP = 0.5f

// PaddleOCR's own ratio for reading a line as a column
private const val MIN_COLUMN_RATIO = 1.5f

// Furigana is lettered at about half the size of the text beside it
private const val MAX_FURIGANA_SPACING = 0.6f

private const val MIN_LETTERS_TO_TRIM = 3
private const val MAX_LETTER_HEIGHT = 1.4f

// Words in a bubble are about half a letter apart, while the text of the next bubble is at least a letter away
private const val MAX_WORD_GAP = 1f
