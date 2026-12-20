package tachiyomi.domain.translation

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.Locale

class TargetLanguageTest {

    @Test
    fun `App languages map to the closest translation language`() {
        TargetLanguage.closestTo(Locale.forLanguageTag("pt-BR")) shouldBe TargetLanguage.PT_BR
        TargetLanguage.closestTo(Locale.forLanguageTag("pt-PT")) shouldBe TargetLanguage.PT_BR
        TargetLanguage.closestTo(Locale.forLanguageTag("es-ES")) shouldBe TargetLanguage.ES_ES
        TargetLanguage.closestTo(Locale.forLanguageTag("es-MX")) shouldBe TargetLanguage.ES_419
        TargetLanguage.closestTo(Locale.forLanguageTag("en-GB")) shouldBe TargetLanguage.EN_US
        TargetLanguage.closestTo(Locale.forLanguageTag("de-AT")) shouldBe TargetLanguage.DE
        TargetLanguage.closestTo(Locale.forLanguageTag("ru")) shouldBe null
    }
}
