package eu.kanade.translation.translator

import com.google.mlkit.nl.translate.TranslateLanguage
import tachiyomi.domain.translation.OcrEngine

/** The language a chapter's lettering is translated from. */
enum class SourceLanguage(val englishName: String, val deepLCode: String, val mlKitCode: String) {
    ENGLISH("English", "EN", TranslateLanguage.ENGLISH),
    JAPANESE("Japanese", "JA", TranslateLanguage.JAPANESE),
    ;

    companion object {
        /** The language [engine] reads: manga-ocr-charspot and Hayai read Japanese, the others are for English. */
        fun readBy(engine: OcrEngine) = when (engine) {
            OcrEngine.CHARSPOT, OcrEngine.HAYAI -> JAPANESE
            OcrEngine.ML_KIT, OcrEngine.PP_OCR, OcrEngine.ML_KIT_PP_OCR, OcrEngine.BABERU -> ENGLISH
        }
    }
}
