package eu.kanade.translation.translator

import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.TranslationBlock
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.translation.TargetLanguage

class SourceNotesTest {

    private class Recorder(source: SourceLanguage) : LanguageModelTranslator(TargetLanguage.PT_BR, source) {
        override val name = "test"
        var prompt = ""

        override suspend fun models() = emptyList<String>()

        override suspend fun complete(
            systemPrompt: String,
            userText: String,
            images: Map<String, ByteArray>,
            onRetry: (attempt: Int) -> Unit,
            schema: JsonObject?,
        ): String {
            prompt = systemPrompt
            return """{"001.jpg":{"0":"Moça, você conhece ele?"}}"""
        }
    }

    private fun pages() = mapOf(
        "001.jpg" to PageTranslation(
            blocks = mutableListOf(
                TranslationBlock(
                    "彼女さん知り合い?",
                    width = 10f,
                    height = 10f,
                    x = 0f,
                    y = 0f,
                    symHeight = 5f,
                    symWidth = 5f,
                    angle = 0f,
                ),
            ),
        ),
    )

    @Test
    fun `tells the model what Japanese leaves unsaid`() = runBlocking {
        val model = Recorder(SourceLanguage.JAPANESE)
        model.translate(pages(), "Series", emptyMap(), emptyMap(), {}, null)
        assertTrue(model.prompt.contains("The text is Japanese"))
    }

    @Test
    fun `adds nothing for English`() = runBlocking {
        val model = Recorder(SourceLanguage.ENGLISH)
        model.translate(pages(), "Series", emptyMap(), emptyMap(), {}, null)
        assertFalse(model.prompt.contains("The text is Japanese"))
    }
}
