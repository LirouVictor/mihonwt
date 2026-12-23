package eu.kanade.translation.data

import eu.kanade.translation.recognizer.isCjk

/**
 * Returns the glossary to start a series with: the names of its [characters], kept as they are, each also by its
 * parts, as "Monkey D. Luffy" is mostly called "Luffy", and the [terms] a language model knows it by, with their
 * translations. A single word that [isWord] says is English is left out, as a character called "Brook" would otherwise
 * keep the word untranslated wherever it's used.
 */
fun startingGlossary(
    characters: List<String>,
    terms: Map<String, String>,
    isWord: (String) -> Boolean,
): Map<String, String> {
    fun isKept(term: String) = isGlossaryTerm(term, isWord)
    val names = characters.flatMap { name ->
        val parts = name.split(' ').map { it.trim('.', ',', '"', '\'', '(', ')') }.filter {
            it.length >=
                MIN_PART_LETTERS
        }
        listOf(name) + parts.takeIf { it.size > 1 }.orEmpty()
    }
    return names.filter(::isKept).associateWith { it } + terms.filterKeys(::isKept)
}

/**
 * Whether [term] is worth keeping in a glossary: a single English word isn't, as "Bat" kept as "Morcego" would be
 * written so, capitalized, wherever the word is used.
 */
fun isGlossaryTerm(term: String, isWord: (String) -> Boolean): Boolean =
    term.any(Char::isLetter) && term.none { it in BRACKETS } && (' ' in term || !isWord(term))

/**
 * Returns which of the [terms] a language model gave for [texts] to add to the series' glossary, which [known] is. A term
 * not in the texts, however capitalized and spaced, was given already translated, or with its translation first. One
 * translated to a sentence is a line of speech, and a lone kanji is also part of other words.
 */
fun newTerms(terms: Map<String, String>, texts: List<String>, known: Map<String, String>): Map<String, String> {
    fun letters(text: String) = text.filter(Char::isLetterOrDigit).lowercase()
    val read = letters(texts.joinToString(""))
    return terms.filter { (term, translation) ->
        val isSentence = translation.isBlank() || translation.last() in SENTENCE_ENDS
        val spelling = letters(term)
        spelling.length > 1 && spelling in read && !isSentence && !isOtherName(term, translation, known)
    }
}

/**
 * Whether [translation] is the wrong part of a name [known] in full, or all of it, as models give 虎杖 as "Yuji" where
 * 虎杖悠仁 is "Yuji Itadori": the family name comes first in Japanese and last in letters.
 */
private fun isOtherName(term: String, translation: String, known: Map<String, String>): Boolean =
    term.any(Char::isCjk) && known.any { (fullTerm, fullName) ->
        val isFirst = fullTerm.startsWith(term)
        val isLast = fullTerm.endsWith(term)
        fullTerm != term &&
            (isFirst || isLast) &&
            (
                fullName == translation ||
                    (isFirst && fullName.startsWith("$translation ")) ||
                    (isLast && fullName.endsWith(" $translation"))
                )
    }

/**
 * Returns [glossary] with each romanized word its Japanese terms translate to spelled without long vowels where one of the
 * [termsInLetters] does so, as "Satoru Gojou", AniList's spelling of 五条悟, becomes "Satoru Gojo" in a series whose
 * English chapters wrote "Gojo".
 */
fun withSeriesSpelling(glossary: Map<String, String>, termsInLetters: Collection<String>): Map<String, String> {
    val shortSpellings = termsInLetters.flatMap { it.split(' ') }
        .filter { word -> word.isNotEmpty() && withoutLongVowels(word) == word.lowercase() }
        .associateBy { it.lowercase() }
    fun respelled(word: String): String {
        val short = withoutLongVowels(word)
        return if (short == word.lowercase()) word else shortSpellings[short] ?: word
    }
    return glossary.mapValues { (term, translation) ->
        if (term.any(Char::isCjk)) translation.split(' ').joinToString(" ", transform = ::respelled) else translation
    }
}

// Hepburn writes a long vowel doubled, or "o" as "ou", where most translations write it once
private fun withoutLongVowels(word: String) = word.lowercase().replace(DOUBLED_VOWEL, "$1").replace("ou", "o")

private val DOUBLED_VOWEL = Regex("([aeiou])\\1")

// Language models add who a nickname stands for in brackets, as "Yooji (Yuuji Itadori)", which no text spells so
private const val BRACKETS = "()（）"

private const val SENTENCE_ENDS = ".!?…"

private const val MIN_PART_LETTERS = 3
