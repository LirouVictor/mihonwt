package eu.kanade.translation.translator

import eu.kanade.translation.model.Area
import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.TranslationBlock
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.domain.translation.TargetLanguage

class MissingBlocksTest {

    private class Skipper(private val replies: List<String>) : LanguageModelTranslator(
        TargetLanguage.PT_BR,
        SourceLanguage.JAPANESE,
    ) {
        override val name = "test"
        override val readsImages = true
        val inputs = mutableListOf<String>()
        val images = mutableListOf<Set<String>>()

        override suspend fun models() = emptyList<String>()

        override suspend fun complete(
            systemPrompt: String,
            userText: String,
            images: Map<String, ByteArray>,
            onRetry: (attempt: Int) -> Unit,
            schema: JsonObject?,
        ): String {
            inputs += userText
            this.images += images.keys
            return replies[inputs.size - 1]
        }
    }

    private fun block(text: String) = TranslationBlock(
        text,
        width = 10f,
        height = 10f,
        x = 0f,
        y = 0f,
        symHeight = 5f,
        symWidth = 5f,
        angle = 0f,
    )

    @Test
    fun `asks again only for the blocks the model skipped`() = runBlocking {
        val pages = mapOf(
            "001.jpg" to PageTranslation(blocks = mutableListOf(block("あ"), block("い"))),
            "002.jpg" to PageTranslation(blocks = mutableListOf(block("う"))),
        )
        val model = Skipper(
            listOf(
                """{"001.jpg":{"0":"A"},"002.jpg":{"0":"U"},"glossary":{}}""",
                """{"001.jpg":{"1":"I","0":"other"}}""",
            ),
        )
        val images = mapOf("001.jpg" to byteArrayOf(1), "002.jpg" to byteArrayOf(2))

        model.translate(pages, "Series", images, emptyMap(), {}, null)

        assertEquals(listOf("A", "I"), pages.getValue("001.jpg").blocks.map { it.translation })
        assertEquals(listOf("U"), pages.getValue("002.jpg").blocks.map { it.translation })
        assertEquals("""{"001.jpg":{"1":"い"}}""", model.inputs[1])
        assertEquals(setOf("001.jpg"), model.images[1])
    }

    @Test
    fun `asks again for a bubble taken for noise, but not for art or a site link`() = runBlocking {
        val inBubble = listOf(Area(0f, 0f, 20f, 20f))
        val page = PageTranslation(
            blocks = mutableListOf(
                block("全否定はできないけど").copy(bubble = inBubble),
                block("ドドドドドドドドドド"),
                block("colamanga.com").copy(bubble = inBubble),
                block("リリバリリリリーリバリ").copy(bubble = inBubble, isOverArt = true),
                block("etee\nT").copy(bubble = inBubble),
                block("Δ非").copy(bubble = inBubble),
                block("ちょー").copy(bubble = inBubble),
                block("WHAT?!").copy(bubble = inBubble),
            ),
        )
        val model = Skipper(
            listOf(
                """{"001.jpg":{"0":"RTMTH","1":"RTMTH","2":"RTMTH","3":"RTMTH","4":"RTMTH",
                    |"5":"RTMTH","6":"RTMTH","7":"RTMTH"}}
                """.trimMargin(),
                """{"001.jpg":{"0":"I","6":"A","7":"B"}}""",
            ),
        )

        model.translate(mapOf("001.jpg" to page), "Series", emptyMap(), emptyMap(), {}, null)

        assertEquals(
            """{"001.jpg":{"0":"全否定はできないけど","6":"ちょー","7":"WHAT?!"}}""",
            model.inputs[1],
        )
        assertEquals(listOf("I", "A", "B"), page.blocks.map { it.translation })
    }

    @Test
    fun `asks again for a caption over the art taken for noise, but not for a scribble`() = runBlocking {
        val page = PageTranslation(
            blocks = mutableListOf(
                block("にコしまなんい術式範囲"),
                block("リリバリリリリーリバリ"),
                block("走刀ロVハト"),
            ),
        )
        val model = Skipper(
            listOf(
                """{"001.jpg":{"0":"RTMTH","1":"RTMTH","2":"RTMTH"}}""",
                """{"001.jpg":{"0":"A"}}""",
            ),
        )

        model.translate(mapOf("001.jpg" to page), "Series", emptyMap(), emptyMap(), {}, null)

        assertEquals("""{"001.jpg":{"0":"にコしまなんい術式範囲"}}""", model.inputs[1])
        assertEquals(listOf("A"), page.blocks.map { it.translation })
    }

    @Test
    fun `keeps the first answers when the retry gives nothing`() {
        val output = JsonObject(mapOf("001.jpg" to JsonObject(mapOf("0" to JsonPrimitive("A")))))
        val merged = withAnswers(output, JsonObject(emptyMap()), mapOf("001.jpg" to listOf(1)))
        assertEquals(output, merged)
        assertEquals(JsonPrimitive("A"), merged.getValue("001.jpg").jsonObject["0"])
    }
}
