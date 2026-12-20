package eu.kanade.translation.translator

import com.google.mlkit.nl.translate.TranslateLanguage
import tachiyomi.domain.translation.OcrEngine

/** The language a chapter's lettering is translated from. */
enum class SourceLanguage(val englishName: String, val deepLCode: String, val mlKitCode: String) {
    ENGLISH("English", "EN", TranslateLanguage.ENGLISH),
    JAPANESE("Japanese", "JA", TranslateLanguage.JAPANESE),
    ;

    companion object {
        /** The language [engine] reads: manga-ocr-charspot reads only Japanese, the others are for English. */
        fun readBy(engine: OcrEngine) = if (engine == OcrEngine.CHARSPOT) JAPANESE else ENGLISH
    }
}
