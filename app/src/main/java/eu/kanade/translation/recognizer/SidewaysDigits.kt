package eu.kanade.translation.recognizer

import java.text.Normalizer

/**
 * Returns [text] with each number that has a digit missing taken whole from [other], another reading of the same
 * lettering: charspot drops digits of numbers set sideways in vertical text (100 read as 0, 24 as 4). A number is taken
 * only where [other] has it between the same letters, longer and holding the digits [text] read in order, so the rest
 * of [text] stays as it is.
 */
internal fun withDigitsFrom(text: String, other: String): String {
    val donor = Normalizer.normalize(other, Normalizer.Form.NFKC)
    return DIGITS.replace(text) { match ->
        val read = match.value
        val before = text.substring((match.range.first - CONTEXT_LETTERS).coerceAtLeast(0), match.range.first)
        val after = text.getOrNull(match.range.last + 1)?.toString().orEmpty()
        // The letters right around a number can be misread too, so fewer of them are tried after
        val surroundings = listOf(before to after, before.takeLast(1) to after, before.takeLast(1) to "")
        surroundings
            .filter { (letters, _) -> letters.isNotEmpty() }
            .firstNotNullOfOrNull { (letters, next) ->
                Regex(Regex.escape(letters) + "([0-9]+)" + Regex.escape(next)).find(donor)?.groupValues?.get(1)
                    ?.takeIf { it.length > read.length && read.isSubsequenceOf(it) }
            }
            ?: read
    }
}

/**
 * Returns the text of [words] in reading order: columns of vertical text from right to left, lines of horizontal text
 * from top to bottom.
 */
internal fun readingOrderText(words: List<Word>): String {
    val lines = words.groupBy { it.line }.values
    fun List<Word>.left() = minOf { it.x }
    fun List<Word>.right() = maxOf { it.x + it.width }
    fun List<Word>.top() = minOf { it.y }
    fun List<Word>.bottom() = maxOf { it.y + it.height }
    val vertical = lines.count { it.bottom() - it.top() > it.right() - it.left() } * 2 >= lines.size
    val ordered = if (vertical) lines.sortedByDescending { it.right() } else lines.sortedBy { it.top() }
    return ordered.joinToString("") { line -> line.joinToString("") { it.text } }
}

private fun String.isSubsequenceOf(other: String): Boolean {
    var next = 0
    forEach { char ->
        next = other.indexOf(char, next).takeIf { it >= 0 }?.plus(1) ?: return false
    }
    return true
}

private val DIGITS = Regex("[0-9]+")

private const val CONTEXT_LETTERS = 2
