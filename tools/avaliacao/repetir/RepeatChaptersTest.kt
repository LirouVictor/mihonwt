package eu.kanade.translation.recognizer

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.translator.LanguageModelTranslator
import eu.kanade.translation.translator.SourceLanguage
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import tachiyomi.domain.translation.TargetLanguage
import java.io.File
import java.util.stream.Collectors
import javax.imageio.ImageIO
import kotlin.math.ceil

/**
 * Finds the bubbles of saved chapters with the app's code, as ChapterTranslator.recognizeChapter does, for comparar.py.
 * Chapters with saved words are English ones, whose words ML Kit read on a phone, and the others are Japanese.
 */
class RepeatChaptersTest {

    @Serializable
    private class Found(val block: TranslationBlock, val isAskedAgain: Boolean)

    private val json = Json { ignoreUnknownKeys = true }
    private val models = File(System.getenv("REPETIR_MODELOS"))
    private val appDetector: BubbleDetector = create(session(File("src/main/assets/ascon-bubble-tiny-int8.onnx")))
    private val mangaLens: BubbleSegmenter = create(SegmentationModel.MANGALENS, session(model("mangalens.onnx")))
    private val japaneseFinder by lazy {
        val ogkalu: OgkaluDetector = create(session(model("ogkalu.onnx")))
        val animeText: AnimeTextDetector = create(session(model("animetext.onnx")))
        LooseTextFinder(JoinedTextFinder(appDetector, ogkalu), animeText)
    }
    private val charspot: CharspotOcr by lazy {
        val vocabulary = json.parseToJsonElement(model("charspot-vocab.json").readText())
            .jsonObject.getValue("characters").jsonArray.map { it.jsonPrimitive.content }
        val pairs = "!?".flatMap { a -> "!?".map { b -> "$a$b" } }
        val triples = "!?".flatMap { a -> pairs.map { "$a$it" } }
        create(session(model("charspot.onnx")), vocabulary + List(CLASSES - vocabulary.size) { "" } + pairs + triples)
    }

    private fun model(name: String) = File(models, name)

    private fun session(file: File) =
        OrtEnvironment.getEnvironment().createSession(file.absolutePath, OrtSession.SessionOptions())

    /** Creates a [T] by its private constructor, as its own loader needs an Android context. */
    private inline fun <reified T> create(vararg arguments: Any): T {
        val constructor = T::class.java.declaredConstructors.first { it.parameterCount == arguments.size }
        constructor.isAccessible = true
        return constructor.newInstance(*arguments) as T
    }

    @Test
    fun `finds the bubbles of the saved chapters`() {
        val output = File(System.getenv("REPETIR_SAIDA"))
        System.getenv("REPETIR_CAPITULOS").split(File.pathSeparator).map(::File).forEach { chapter ->
            val saved: Map<String, List<Word>>? = File(chapter, "palavras.json").takeIf { it.exists() }
                ?.let { json.decodeFromString(it.readText()) }
            val pages = File(chapter, "paginas").listFiles().orEmpty().sortedBy { it.name }
            val found = pages.parallelStream()
                .map { file -> file.nameWithoutExtension to blocksOf(file, saved) }
                .collect(Collectors.toList())
                .toMap()
            val asked = askedAgain(found, if (saved == null) SourceLanguage.JAPANESE else SourceLanguage.ENGLISH)
            val result = found.mapValues { (page, blocks) ->
                blocks.mapIndexed { i, block -> Found(block, i in asked[page].orEmpty()) }
            }
            File(output, "${chapter.name}.json").writeText(json.encodeToString(result))
            println("REPETIR ${chapter.name}: ${pages.size} páginas, ${found.values.sumOf { it.size }} blocos")
        }
    }

    private fun blocksOf(file: File, saved: Map<String, List<Word>>?): List<TranslationBlock> {
        val image = ImageIO.read(file)
        val colors = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
        val page = Bitmap(colors, image.width, image.height)
        val pixels = page.lightPixels()
        val boxes = (if (saved == null) japaneseFinder else appDetector).detect(page)
        val words = if (saved == null) {
            outermostBoxes(boxes).mapIndexedNotNull { line, box -> read(page, box, line) }
        } else {
            saved[file.nameWithoutExtension].orEmpty()
        }
        val found = blocksInBoxes(boxes, words)
        val placed = found.map { block ->
            val inBubble = block.inBubble(page.width, page.height, found, pixels, words) ?: block.grownIntoBubble(page)
            block.checkedByDetector(inBubble, boxes, pixels, page.width, page.height)
        }
        val shapes = mangaLens.shapes(page, found.zip(placed, ::shapelessText))
        return found
            .mapIndexed { i, block ->
                shapes[i]?.let { block.inShape(it, placed[i], page.width, page.height, found, pixels, words) }
                    ?: placed[i]
            }
            .inReadingOrder(rightToLeft = true)
            .withOverlapsJoined()
    }

    private fun read(page: Bitmap, box: TextBox, line: Int): Word? {
        val left = (box.left - READ_MARGIN).toInt().coerceIn(0, page.width - 1)
        val top = (box.top - READ_MARGIN).toInt().coerceIn(0, page.height - 1)
        val right = ceil(box.right + READ_MARGIN).toInt().coerceIn(left + 1, page.width)
        val bottom = ceil(box.bottom + READ_MARGIN).toInt().coerceIn(top + 1, page.height)
        val reading = charspot.read(Bitmap.createBitmap(page, left, top, right - left, bottom - top))
        if (reading.text.isBlank() || reading.isArtwork(box)) return null
        if (box.mayBeSoundEffect && !isSpeechOverArt(reading.text)) return null
        return Word(
            text = reading.text,
            x = box.left,
            y = box.top,
            width = box.right - box.left,
            height = box.bottom - box.top,
            letterHeight = reading.letterSize,
            line = line,
            angle = 0f,
        )
    }

    /** The blocks of each page a language model would be asked about again if it took them all for noise. */
    private fun askedAgain(
        pages: Map<String, List<TranslationBlock>>,
        source: SourceLanguage,
    ): Map<String, Set<Int>> {
        val model = NoiseModel(source)
        val chapter = pages.filterValues { it.isNotEmpty() }.mapValues { (_, blocks) ->
            PageTranslation(blocks = blocks.map { it.copy() }.toMutableList())
        }
        runBlocking { model.translate(chapter, "", emptyMap(), emptyMap(), {}, null) }
        val again = model.requests.getOrNull(1) ?: return emptyMap()
        return again.mapValues { (_, blocks) -> blocks.jsonObject.keys.map(String::toInt).toSet() }
    }

    private class NoiseModel(source: SourceLanguage) : LanguageModelTranslator(TargetLanguage.PT_BR, source) {
        override val name = "noise"
        override val readsImages = false
        val requests = mutableListOf<JsonObject>()

        override suspend fun models() = emptyList<String>()

        override suspend fun complete(
            systemPrompt: String,
            userText: String,
            images: Map<String, ByteArray>,
            onRetry: (attempt: Int) -> Unit,
            schema: JsonObject?,
        ): String {
            val request = Json.parseToJsonElement(userText).jsonObject
            requests += request
            return JsonObject(
                request.mapValues { (_, blocks) -> JsonObject(blocks.jsonObject.mapValues { JsonPrimitive("RTMTH") }) },
            ).toString()
        }
    }

    private companion object {
        // CharspotOcr.CLASSES and ChapterTranslator.REREAD_MARGIN, which are private
        const val CLASSES = 6818
        const val READ_MARGIN = 4
    }
}
