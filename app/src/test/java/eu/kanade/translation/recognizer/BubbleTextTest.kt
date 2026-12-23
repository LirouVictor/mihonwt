package eu.kanade.translation.recognizer

import eu.kanade.translation.model.Area
import eu.kanade.translation.model.FoundText
import eu.kanade.translation.model.TranslationBlock
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BubbleTextTest {

    private var line = 0

    /** Words of one line, each 8 px per letter and 6 px apart, starting at [x] or after a [gap] from the last one. */
    private fun line(y: Float, vararg words: Pair<String, Float>): List<Word> {
        val number = line++
        var x = 0f
        return words.map { (text, gap) ->
            x += gap
            Word(text, x, y, text.length * 8f, 13f, 13f, number, 0f).also { x += it.width }
        }
    }

    @Test
    fun `a line running across touching bubbles is cut between them`() {
        val words = line(0f, "KINDS" to 100f, "I" to 50f) +
            line(16f, "TORTURE" to 0f, "|" to 6f, "VIRUSES..." to 6f, "SUBJECT!" to 20f) +
            line(32f, "HER" to 10f)
        assertEquals(
            listOf("KINDS\nVIRUSES...", "I\nSUBJECT!", "TORTURE\nHER"),
            bubbleBlocks(words).map { it.text },
        )
    }

    @Test
    fun `words of a bubble stay together and lines are joined`() {
        val words = line(0f, "HOW" to 0f, "TRULY" to 6f) + line(16f, "MARVEL-" to 4f) + line(32f, "OUS!" to 14f)
        assertEquals(listOf("HOW TRULY\nMARVEL-\nOUS!"), bubbleBlocks(words).map { it.text })
    }

    @Test
    fun `marks without letters are dropped`() {
        assertEquals(emptyList<String>(), bubbleBlocks(line(0f, "--" to 0f)).map { it.text })
    }

    @Test
    fun `numbers and lone strokes from the art are dropped, a lone I is kept`() {
        val words = line(0f, "260" to 0f) + line(100f, "K" to 0f) + line(200f, "I" to 0f)
        assertEquals(listOf("I"), bubbleBlocks(words).map { it.text })
    }

    @Test
    fun `a hyphen or punctuation read apart stays with its word`() {
        val words = line(0f, "MARVEL" to 0f, "-" to 20f) + line(16f, "OUS" to 0f, "?!" to 20f)
        assertEquals(listOf("MARVEL-\nOUS?!"), bubbleBlocks(words).map { it.text })
    }

    @Test
    fun `a bubble outline read as a tall letter is left out of the word`() {
        val letters = listOf(Letter("J", 0f, -10f, 4f, 40f)) +
            "DONT".mapIndexed { i, c -> Letter(c.toString(), 6f + i * 8f, 0f, 8f, 13f) }
        val word = wordOf(letters, 0, 0f)!!
        assertEquals("DONT", word.text)
        assertEquals(6f, word.x)
        assertEquals(13f, word.letterHeight)
    }

    @Test
    fun `a line is cut where a bubble outline runs between two words`() {
        val outlineX = 86
        val pixels = LightPixels { left, top, right, bottom ->
            BooleanArray((right - left) * (bottom - top)) { left + it % (right - left) != outlineX }
        }
        val words = line(0f, "VIRUSES..." to 0f, "SUBJECT!" to 12f) + line(100f, "OF" to 0f, "US" to 6f)
        assertEquals(listOf("VIRUSES...", "SUBJECT!", "OF US"), bubbleBlocks(words, pixels).map { it.text })
    }

    @Test
    fun `found text is laid over the OCR words in its box, and words outside every box are dropped`() {
        val words =
            line(0f, "DONT" to 0f, "GOT" to 40f) + line(16f, "WAN-" to 0f, "IT!" to 40f) + line(200f, "260" to 0f)
        val found = listOf(
            FoundText(0f, 0f, 30f, 28f, "DON'T WAN-NA!", "Não quero!"),
            FoundText(74f, 2f, 100f, 30f, "GOT IT!", "Entendi!"),
            FoundText(300f, 300f, 330f, 340f, "WHAT?!", "Quê?!"),
        )
        val blocks = blocksOfFoundText(found, words)
        assertEquals(listOf("Não quero!", "Entendi!", "Quê?!"), blocks.map { it.translation })
        // From the words: DONT and WAN- span 0..32 across, 0..29 down
        assertEquals(listOf(0f, 0f, 32f, 29f), blocks[0].let { listOf(it.x, it.y, it.width, it.height) })
        // Without words, the box itself with the page's letter height
        assertEquals(
            listOf(300f, 300f, 30f, 40f, 13f),
            blocks[2].let {
                listOf(it.x, it.y, it.width, it.height, it.symHeight)
            },
        )
    }

    @Test
    fun `detections keep text boxes sure enough, with the bubble around them as their outline`() {
        fun row(objectScore: Float, vararg labelScores: Float) =
            floatArrayOf(5f, 5f, 10f, 10f, objectScore) + labelScores
        val boxes = textBoxes(
            rows = arrayOf(
                row(0.9f, 0.8f, 0.1f, 0.1f),
                row(0.9f, 0.1f, 0.8f, 0.1f),
                row(0.5f, 0.1f, 0.6f, 0.1f),
            ),
            pageScale = 2f,
        )
        assertEquals(listOf(listOf(0f, 0f, 20f, 20f)), boxes.map { listOf(it.left, it.top, it.right, it.bottom) })
        assertEquals(listOf(0f, 0f, 20f, 20f), boxes[0].outline?.let { listOf(it.left, it.top, it.right, it.bottom) })
    }

    @Test
    fun `text the detector found outside bubbles loses the bubble found around it only on art`() {
        val boxes = listOf(TextBox(100f, 100f, 160f, 200f, isOverArt = true))
        val block = TranslationBlock(
            text = "A",
            width = 40f,
            height = 80f,
            x = 110f,
            y = 110f,
            symHeight = 10f,
            symWidth = 10f,
            angle = 0f,
        )
        val placed = block.copy(bubble = listOf(Area(105f, 105f, 50f, 90f)))
        fun page(isLight: Boolean) = LightPixels { left, top, right, bottom ->
            BooleanArray((right - left) * (bottom - top)) { isLight }
        }

        val overArt = block.copy(isOverArt = true)
        assertEquals(overArt, block.checkedByDetector(placed, boxes, page(isLight = false), 1000, 1000))
        assertEquals(
            placed.copy(isOverArt = true),
            block.checkedByDetector(placed, boxes, page(isLight = true), 1000, 1000),
        )
    }

    @Test
    fun `lettering without a bubble keeps the light space only near it`() {
        val boxes = listOf(TextBox(100f, 100f, 200f, 300f, isOverArt = true, mayBeSoundEffect = true))
        val block = TranslationBlock(
            text = "A",
            width = 100f,
            height = 200f,
            x = 100f,
            y = 100f,
            symHeight = 50f,
            symWidth = 50f,
            angle = 0f,
        )
        val placed = block.copy(bubble = listOf(Area(0f, 150f, 600f, 20f), Area(0f, 600f, 600f, 20f)))
        val light = LightPixels { left, top, right, bottom -> BooleanArray((right - left) * (bottom - top)) { true } }

        val kept = block.checkedByDetector(placed, boxes, light, 1000, 1000)

        // A letter around the lettering, and 10 more for the margin, a twentieth of that width
        assertEquals(listOf(Area(40f, 150f, 220f, 20f)), kept.bubble)
        assertEquals(null, kept.outline)
    }

    @Test
    fun `a block's bubble that ran out of the outline around it is cut back to it`() {
        val outline = TextBox(100f, 100f, 200f, 300f)
        val boxes = listOf(TextBox(120f, 150f, 180f, 250f, outline), TextBox(400f, 400f, 450f, 450f))
        val block = TranslationBlock(
            text = "A",
            width = 60f,
            height = 180f,
            x = 120f,
            y = 60f,
            symHeight = 10f,
            symWidth = 10f,
            angle = 0f,
            bubble = listOf(Area(110f, 50f, 200f, 20f), Area(110f, 150f, 200f, 20f)),
        )

        val light = LightPixels { left, top, right, bottom -> BooleanArray((right - left) * (bottom - top)) { true } }

        val kept = block.checkedByDetector(block, boxes, light, 1000, 1000)

        // 5 for the margin, a twentieth of the outline's width
        assertEquals(listOf(Area(110f, 150f, 95f, 20f)), kept.bubble)
        assertEquals(listOf(120f, 95f, 60f, 145f), listOf(kept.x, kept.y, kept.width, kept.height))
        assertEquals(Area(100f, 100f, 100f, 200f), kept.outline)
        val elsewhere = block.copy(x = 410f, y = 410f, width = 20f, height = 20f)
        assertEquals(elsewhere, elsewhere.checkedByDetector(elsewhere, boxes, light, 1000, 1000))
    }

    @Test
    fun `of detections over the same text only the surest is kept`() {
        val boxes = textBoxes(
            rows = arrayOf(
                floatArrayOf(5f, 5f, 10f, 10f, 0.6f, 0f, 0.9f, 0f),
                floatArrayOf(6f, 5f, 10f, 10f, 0.9f, 0f, 0.9f, 0f),
                floatArrayOf(6f, 5f, 10f, 10f, 0.9f, 0f, 0f, 0.9f),
                floatArrayOf(50f, 5f, 10f, 10f, 0.9f, 0f, 0.9f, 0f),
            ),
            pageScale = 1f,
        )
        assertEquals(listOf(1f, 45f, 1f), boxes.map { it.left })
    }

    @Test
    fun `words are grouped by the detected box around them, in lines`() {
        val words = line(0f, "DONT" to 0f, "GOT" to 40f) + line(16f, "WAN-" to 0f, "IT!" to 40f) +
            line(200f, "BOOM" to 0f)
        val boxes = listOf(TextBox(0f, 0f, 32f, 29f), TextBox(72f, 0f, 96f, 29f), TextBox(0f, -5f, 100f, 40f))
        assertEquals(listOf("DONT\nWAN-", "GOT\nIT!"), blocksInBoxes(boxes, words).map { it.text })
    }

    /** A vertical column of [text] with its top at [y], its letters [size] apart, as PaddleOCR reads Japanese. */
    private fun column(text: String, x: Float, y: Float, size: Float = 20f): Word {
        return Word(text, x, y, size, text.length * size, size, line++, 0f)
    }

    @Test
    fun `japanese columns are read from right to left and joined without breaks`() {
        val words = listOf(
            column("誰もいねえ", 30f, 10f),
            column("平野まで", 0f, 10f),
            column("そんじゃ", 60f, 10f),
        )
        val boxes = listOf(TextBox(0f, 0f, 80f, 120f))
        assertEquals(listOf("そんじゃ誰もいねえ平野まで"), blocksInBoxes(boxes, words).map { it.text })
    }

    @Test
    fun `furigana beside a column is left out`() {
        val words = listOf(
            column("くきさき", 50f, 10f, size = 10f),
            column("釘崎", 25f, 10f),
            column("いきまーす", 0f, 10f),
        )
        val boxes = listOf(TextBox(0f, 0f, 60f, 120f))
        assertEquals(listOf("釘崎いきまーす"), blocksInBoxes(boxes, words).map { it.text })
    }

    @Test
    fun `a lone kanji or kana is a word, but marks and a lone latin letter are art`() {
        val texts = listOf("何?", "え", "…!", "K")
        val words = texts.mapIndexed { i, text -> Word(text, i * 100f, 0f, 20f, 40f, 20f, line = i, angle = 0f) }
        val boxes = words.map { TextBox(it.x, it.y, it.x + it.width, it.y + it.height) }
        assertEquals(listOf("何?", "え"), blocksInBoxes(boxes, words).map { it.text })
    }

    @Test
    fun `furigana over a single kanji is left out`() {
        val words = listOf(
            Word("はん", 60f, 10f, 10f, 10f, 10f, line++, 0f),
            column("その鞄は", 30f, 10f),
        )
        val boxes = listOf(TextBox(0f, 0f, 80f, 120f))
        assertEquals(listOf("その鞄は"), blocksInBoxes(boxes, words).map { it.text })
    }

    @Test
    fun `small lettering with kanji is kept`() {
        val words = listOf(column("40階建て", 30f, 10f, size = 10f), column("タワマン", 0f, 10f))
        val boxes = listOf(TextBox(0f, 0f, 60f, 120f))
        assertEquals(listOf("40階建てタワマン"), blocksInBoxes(boxes, words).map { it.text })
    }

    @Test
    fun `a column beside a short line is still read from right to left`() {
        val words = listOf(column("釘崎", 40f, 10f), Word("あっ", 0f, 10f, 30f, 30f, 30f, line++, 0f))
        val boxes = listOf(TextBox(0f, 0f, 60f, 120f))
        assertEquals(listOf("釘崎あっ"), blocksInBoxes(boxes, words).map { it.text })
    }

    @Test
    fun `an outline read as a huge letter joins no box`() {
        val words = line(0f, "WRONG." to 0f) + line(100f, "GOT" to 0f, "YOU" to 6f) +
            Word("o", 60f, -150f, 90f, 280f, 280f, line++, 0f)
        val boxes = listOf(TextBox(0f, 0f, 48f, 13f), TextBox(0f, 100f, 60f, 113f))
        val blocks = blocksInBoxes(boxes, words)
        assertEquals(listOf("WRONG.", "GOT YOU"), blocks.map { it.text })
        assertEquals(listOf(13f, 13f), blocks.map { it.symHeight })
    }

    @Test
    fun `boxes without words are the ones OCR missed`() {
        val words = line(0f, "GOT" to 0f, "YOU" to 6f)
        val missed = TextBox(200f, 0f, 240f, 100f)
        assertEquals(listOf(missed), boxesWithoutWords(listOf(TextBox(0f, 0f, 60f, 13f), missed), words))
    }

    @Test
    fun `a box around text already placed in a smaller box isn't read again`() {
        val words = line(0f, "GOT" to 0f, "YOU" to 6f)
        val boxes = listOf(TextBox(0f, 0f, 60f, 13f), TextBox(-2f, -2f, 62f, 15f))
        assertEquals(emptyList<TextBox>(), boxesWithoutWords(boxes, words))
    }
}
