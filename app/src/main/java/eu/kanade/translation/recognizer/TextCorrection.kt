package eu.kanade.translation.recognizer

import kotlin.math.max
import kotlin.math.min

/**
 * Returns which of [corrections], a model's readings of the blocks of a page, is [read] by OCR with its mistakes
 * fixed: the closest one that [isCorrectionOf] it. Models now and then give a page's blocks in another order, so
 * all of them are compared. A model that didn't see the page, as when [sawPage] is false, must also leave each word
 * it changes recognisable, see [keepsWordsOf].
 */
fun correctionOf(read: String, corrections: Collection<String>, sawPage: Boolean): String? {
    val letters = read.lettersAndDigits()
    return corrections
        .filter { isCorrectionOf(read, it) && (sawPage || keepsWordsOf(read, it)) }
        .minByOrNull {
            val other = it.lettersAndDigits()
            editDistance(letters, other).toFloat() / max(letters.length, other.length)
        }
}

/**
 * Whether [corrected], a model's reading of a block's lettering, is likely the same text as [read] by OCR with its
 * mistakes fixed rather than text from elsewhere on the page or a rewrite: at most [MAX_CHANGED] of their letters and
 * digits differ. A missed line or word is within that, a different bubble isn't. Letters of a script [read] has none
 * of are never a fix, as Gemini once gave Arabic "لل" for the "LL" of "THEY'LL".
 */
fun isCorrectionOf(read: String, corrected: String): Boolean {
    val a = read.lettersAndDigits()
    val b = corrected.lettersAndDigits()
    if (b.isEmpty()) return false
    if (!a.scripts().containsAll(b.scripts())) return false
    return editDistance(a, b) <= max(a.length, b.length) * MAX_CHANGED
}

/**
 * Whether each word of [read] that [corrected] changes shares at least half its letters with its replacement. A
 * model reading only the text can't know what a badly misread word was and guesses: once "OKARUN", a character of the
 * series, for "JJI", misread from "JIJI". Words added or dropped are left to [isCorrectionOf].
 */
fun keepsWordsOf(read: String, corrected: String): Boolean {
    val readWords = read.words()
    val correctedWords = corrected.words()
    // Aligns the words at the least cost: replacing one costs the share of its letters that change, adding or
    // dropping one costs a whole word
    val cost = Array(readWords.size + 1) { i -> FloatArray(correctedWords.size + 1) { j -> (i + j).toFloat() } }
    for (i in 1..readWords.size) {
        for (j in 1..correctedWords.size) {
            cost[i][j] = minOf(
                cost[i - 1][j - 1] + replacementCost(readWords[i - 1], correctedWords[j - 1]),
                cost[i - 1][j] + 1,
                cost[i][j - 1] + 1,
            )
        }
    }
    var i = readWords.size
    var j = correctedWords.size
    while (i > 0 && j > 0) {
        val readWord = readWords[i - 1]
        val correctedWord = correctedWords[j - 1]
        when (cost[i][j]) {
            cost[i - 1][j - 1] + replacementCost(readWord, correctedWord) -> {
                val shared = commonLetters(readWord, correctedWord)
                if (shared * 2 < min(readWord.length, correctedWord.length)) return false
                i--
                j--
            }
            cost[i - 1][j] + 1 -> i--
            else -> j--
        }
    }
    return true
}

/** The words of this text in capitals, without punctuation, with digits as the letters OCR mistakes them for. */
private fun String.words() = split(Regex("\\s+"))
    .map { word -> word.lettersAndDigits().map { DIGIT_LOOKALIKES[it] ?: it }.joinToString("") }
    .filter { it.isNotEmpty() }

private fun replacementCost(a: String, b: String) = editDistance(a, b).toFloat() / max(a.length, b.length)

/** How many letters [a] and [b] have in the same order, as their longest common subsequence. */
private fun commonLetters(a: String, b: String): Int {
    var previous = IntArray(b.length + 1)
    for (i in 1..a.length) {
        val current = IntArray(b.length + 1)
        for (j in 1..b.length) {
            current[j] = if (a[i - 1] == b[j - 1]) previous[j - 1] + 1 else max(previous[j], current[j - 1])
        }
        previous = current
    }
    return previous[b.length]
}

private fun String.lettersAndDigits() = uppercase().filter(Char::isLetterOrDigit)

private fun String.scripts(): Set<Character.UnicodeScript> = codePoints().toArray()
    .map(Character.UnicodeScript::of)
    .filterNot { it == Character.UnicodeScript.COMMON || it == Character.UnicodeScript.INHERITED }
    // Japanese writes a word in kanji or kana alike, so a fix may change which
    .map { if (it in JAPANESE_SCRIPTS) Character.UnicodeScript.HAN else it }
    .toSet()

private fun editDistance(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val current = IntArray(b.length + 1)
        current[0] = i
        for (j in 1..b.length) {
            val replace = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = min(replace, min(previous[j], current[j - 1]) + 1)
        }
        previous = current
    }
    return previous[b.length]
}

private const val MAX_CHANGED = 0.5f

private val JAPANESE_SCRIPTS = setOf(
    Character.UnicodeScript.HAN,
    Character.UnicodeScript.HIRAGANA,
    Character.UnicodeScript.KATAKANA,
)

private val DIGIT_LOOKALIKES = mapOf(
    '0' to 'O',
    '1' to 'I',
    '2' to 'Z',
    '5' to 'S',
    '6' to 'G',
    '7' to 'T',
    '8' to 'B',
)
