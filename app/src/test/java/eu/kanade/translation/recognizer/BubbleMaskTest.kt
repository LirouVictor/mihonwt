package eu.kanade.translation.recognizer

import eu.kanade.translation.model.Area
import eu.kanade.translation.model.TranslationBlock
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.hypot

class BubbleMaskTest {

    private val width = 400
    private val height = 300

    /** An ellipse outlined in black around 200, 150 with radii 120 and 80, its inside white. */
    private fun page(): Array<BooleanArray> = Array(height) { y ->
        BooleanArray(width) { x -> abs(hypot((x - 200) / 120.0, (y - 150) / 80.0) - 1) * 100 > 2.5 }
    }

    private fun Array<BooleanArray>.dark(left: Int, top: Int, right: Int, bottom: Int) {
        for (y in top..<bottom) for (x in left..<right) this[y][x] = false
    }

    private fun Array<BooleanArray>.light(left: Int, top: Int, right: Int, bottom: Int) {
        for (y in top..<bottom) for (x in left..<right) this[y][x] = true
    }

    private fun Array<BooleanArray>.pixels() = LightPixels { left, top, right, bottom ->
        BooleanArray((right - left) * (bottom - top)) { this[top + it / (right - left)][left + it % (right - left)] }
    }

    private fun block(x: Float, y: Float, width: Float, height: Float) = TranslationBlock(
        text = "SEE.",
        x = x,
        y = y,
        width = width,
        height = height,
        symWidth = 10f,
        symHeight = 16f,
        angle = 0f,
    )

    private fun TranslationBlock.covers(px: Float, py: Float) =
        bubble.any { px >= it.x && px < it.x + it.width && py >= it.y && py < it.y + it.height }

    @Test
    fun `covers the bubble with its stray marks and stays inside the outline`() {
        val page = page()
        page.dark(160, 142, 240, 158)
        // An "I" OCR missed, on the line above
        page.dark(196, 118, 204, 134)
        val text = block(160f, 142f, 80f, 16f)

        val placed = text.inBubble(width, height, listOf(text), page.pixels())

        assertNotNull(placed)
        placed!!
        assertTrue(placed.covers(200f, 126f))
        assertTrue(placed.covers(200f, 150f))
        assertTrue(placed.covers(110f, 150f))
        assertFalse(placed.covers(60f, 150f))
        assertFalse(placed.covers(200f, 60f))
        for ((cx, cy) in listOf(placed.x to placed.y, placed.x + placed.width to placed.y + placed.height)) {
            assertTrue(hypot((cx - 200.0) / 120, (cy - 150.0) / 80) < 1)
        }
        assertTrue(placed.width * placed.height > text.width * text.height)
    }

    @Test
    fun `keeps the text in the part of the bubble where it was lettered`() {
        val page = Array(height) { BooleanArray(width) }
        // A narrow bubble whose outline opens at the top onto a wider white ceiling
        page.light(300, 100, 340, 220)
        page.light(120, 100, 300, 112)
        page.light(120, 112, 296, 170)
        page.dark(312, 130, 328, 190)
        val text = block(312f, 130f, 16f, 60f)

        val placed = text.inBubble(width, height, listOf(text), page.pixels())

        assertNotNull(placed)
        assertTrue(placed!!.x >= 296f)
    }

    @Test
    fun `covers letters touching the outline`() {
        val page = page()
        page.dark(82, 142, 160, 158)
        page.dark(170, 142, 240, 158)
        val text = block(82f, 142f, 158f, 16f)

        val placed = text.inBubble(width, height, listOf(text), page.pixels())

        assertNotNull(placed)
        assertTrue(placed!!.covers(100f, 150f))
        assertFalse(placed.covers(60f, 150f))
    }

    @Test
    fun `leaves art that its box overlaps beside a short line unpainted`() {
        val page = page()
        // Two lines, the lower one short, and a fist reaching in over the outline beside it
        page.dark(140, 130, 260, 146)
        page.dark(140, 154, 180, 170)
        page.dark(220, 150, 340, 230)
        val text = block(140f, 130f, 120f, 40f)
        val words = listOf(
            Word("SHUT UP", 140f, 130f, 120f, 16f, 16f, line = 0, angle = 0f),
            Word("NOW", 140f, 154f, 40f, 16f, 16f, line = 1, angle = 0f),
        )

        val placed = text.inBubble(width, height, listOf(text), page.pixels(), words)

        assertNotNull(placed)
        assertTrue(placed!!.covers(160f, 162f))
        assertFalse(placed.covers(240f, 162f))
    }

    @Test
    fun `finds nothing around text outside a closed bubble`() {
        val page = Array(height) { BooleanArray(width) { true } }
        page.dark(160, 142, 240, 158)
        val text = block(160f, 142f, 80f, 16f)

        assertNull(text.inBubble(width, height, listOf(text), page.pixels()))
    }

    @Test
    fun `leaves the bubble its box reaches over to the block inside`() {
        // One Piece 1199 p.13: "A LETTER FROM 800 YEARS AGO?!" lettered on the art beside a bubble
        val page = page()
        page.dark(160, 142, 240, 158)
        for (y in 140..<180 step 6) page.dark(40, y, 100, y + 3)
        val inside = block(160f, 142f, 80f, 16f)
        val caption = block(40f, 140f, 60f, 40f)

        assertNull(caption.inBubble(width, height, listOf(inside, caption), page.pixels()))
        assertNotNull(inside.inBubble(width, height, listOf(inside, caption), page.pixels()))
    }

    @Test
    fun `splits a bubble shared by two blocks between them`() {
        val page = page()
        page.dark(110, 120, 170, 136)
        page.dark(230, 164, 290, 180)
        val first = block(110f, 120f, 60f, 16f)
        val second = block(230f, 164f, 60f, 16f)
        val blocks = listOf(first, second)

        val a = first.inBubble(width, height, blocks, page.pixels())!!
        val b = second.inBubble(width, height, blocks, page.pixels())!!

        val overlapX = minOf(a.x + a.width, b.x + b.width) - maxOf(a.x, b.x)
        val overlapY = minOf(a.y + a.height, b.y + b.height) - maxOf(a.y, b.y)
        assertTrue(overlapX <= 0 || overlapY <= 0)
    }

    @Test
    fun `splits a bubble between two blocks whose boxes overlap`() {
        val page = page()
        // A note beside the text, one of whose lines OCR read across both
        page.dark(110, 110, 170, 190)
        page.dark(150, 120, 290, 180)
        val note = block(110f, 110f, 60f, 80f)
        val text = block(150f, 120f, 140f, 60f)
        val blocks = listOf(note, text)

        val a = note.inBubble(width, height, blocks, page.pixels())!!
        val b = text.inBubble(width, height, blocks, page.pixels())!!

        val overlapX = minOf(a.x + a.width, b.x + b.width) - maxOf(a.x, b.x)
        val overlapY = minOf(a.y + a.height, b.y + b.height) - maxOf(a.y, b.y)
        assertTrue(overlapX <= 0 || overlapY <= 0)
    }

    @Test
    fun `finds a bubble cut by the page's edge, but not the page's margin`() {
        // The ellipse moved up so the top of the page cuts it, as One Piece 1199 p.7
        val page = Array(height) { y ->
            BooleanArray(width) { x -> abs(hypot((x - 200) / 120.0, (y - 40) / 80.0) - 1) * 100 > 2.5 }
        }
        val text = block(140f, 20f, 120f, 40f)
        page.dark(140, 20, 260, 30)
        page.dark(140, 50, 260, 60)

        val placed = text.inBubble(width, height, listOf(text), page.pixels())

        assertNotNull(placed)
        assertTrue(placed!!.covers(200f, 2f))
        assertFalse(placed.covers(200f, 200f))

        // A blank page has light space along all its edges
        val blank = Array(height) { BooleanArray(width) { true } }
        blank.dark(140, 20, 260, 30)
        blank.dark(140, 50, 260, 60)
        assertNull(text.inBubble(width, height, listOf(text), blank.pixels()))

        // One Piece 1199 p.13: "...CH.1199/ END" on the art's light space, which reaches the page's bottom
        val art = Array(height) { BooleanArray(width) { false } }
        for (y in 100..<300) for (x in 300..<340) art[y][x] = true
        for (y in 260..<300) for (x in 100..<340) art[y][x] = true
        val caption = block(150f, 265f, 100f, 30f)
        for (y in 265..<295 step 6) art.dark(150, y, 250, y + 3)
        assertNull(caption.inBubble(width, height, listOf(caption), art.pixels()))
    }

    @Test
    fun `finds a bubble of screentone around tilted text`() {
        // One Piece 1199 p.8: "GRAB" tilted in a round bubble of dots
        fun luminances(inBubble: Boolean) = Array(height) { y ->
            IntArray(width) { x ->
                val distance = hypot((x - 200) / 120.0, (y - 150) / 80.0)
                when {
                    inBubble && abs(distance - 1) * 100 <= 2.5 -> 0
                    inBubble && distance > 1 -> 255
                    x in 150..250 && y in 130..170 && y % 10 < 3 -> 0
                    (x / 2 + y / 2) % 2 == 0 -> 0
                    else -> 255
                }
            }
        }
        fun pixelsOf(page: Array<IntArray>) = tonePixels(width, height, 127) { left, top, right, bottom ->
            IntArray((right - left) * (bottom - top)) { page[top + it / (right - left)][left + it % (right - left)] }
        }
        val text = block(150f, 130f, 100f, 40f).copy(angle = -19f)

        val placed = text.inToneBubble(width, height, listOf(text), pixelsOf(luminances(inBubble = true)))

        assertNotNull(placed)
        assertTrue(placed!!.covers(110f, 150f))
        assertTrue(placed.covers(200f, 85f))
        assertFalse(placed.covers(20f, 20f))
        assertEquals(150f, placed.x)
        // Screentone over the whole panel is art, not a bubble
        assertNull(text.inToneBubble(width, height, listOf(text), pixelsOf(luminances(inBubble = false))))
    }

    @Test
    fun `joins blocks placed over each other`() {
        val note = block(110f, 110f, 60f, 80f).copy(text = "(NOTE)")
        val text = block(100f, 100f, 140f, 100f).copy(text = "THIS BODY")
        val apart = block(300f, 100f, 40f, 20f).copy(text = "HEY")

        val joined = listOf(note, text, apart).withOverlapsJoined()

        assertEquals(listOf("(NOTE)\nTHIS BODY", "HEY"), joined.map { it.text })
        assertEquals(140f, joined[0].width)
    }

    @Test
    fun `blocks joined outside bubbles take both boxes`() {
        // One Piece 1199 p.7: "HOW ELSE CAN WE EXPLAIN IT?" beside a bubble's text on the same light art
        val left = block(800f, 70f, 120f, 110f).copy(text = "HOW ELSE")
        val right = block(870f, 40f, 160f, 140f).copy(text = "BUT HE LOOKS LIKE HIM")

        val joined = listOf(right, left).withOverlapsJoined().single()

        assertEquals(800f, joined.x)
        assertEquals(40f, joined.y)
        assertEquals(230f, joined.width)
        assertEquals(140f, joined.height)
    }

    @Test
    fun `a caption joined to art read as huge letters keeps its own place and size`() {
        // Jujutsu Kaisen 271 p.7: a caption over a tower, whose windows were read as five letters half a page tall
        val caption = block(882f, 678f, 92f, 192f).copy(text = "最上階までの高さは150M強", symHeight = 19.6f)
        val tower = block(708f, 188f, 209f, 775f).copy(text = "〜ーダい出", symHeight = 49.5f)

        val joined = listOf(tower, caption).withOverlapsJoined().single()

        assertEquals("〜ーダい出\n最上階までの高さは150M強", joined.text)
        assertEquals(
            listOf(882f, 678f, 92f, 192f, 19.6f),
            listOf(joined.x, joined.y, joined.width, joined.height, joined.symHeight),
        )
    }

    @Test
    fun `letters outside a bubble joined to one are painted over`() {
        val note = block(100f, 100f, 60f, 30f).copy(text = "(NOTE)")
        val text = block(100f, 100f, 140f, 100f).copy(text = "THIS BODY", bubble = listOf(Area(90f, 90f, 160f, 120f)))

        val joined = listOf(text, note).withOverlapsJoined().single()

        assertEquals(listOf(Area(90f, 90f, 160f, 120f), Area(100f, 100f, 60f, 30f)), joined.bubble)
    }

    @Test
    fun `blocks are read in rows, right to left for manga`() {
        fun block(text: String, x: Float, y: Float, width: Float, height: Float) =
            block(x, y, width, height).copy(text = text)
        val blocks = listOf(
            block("NORMAL LIFE", 40f, 615f, 110f, 135f),
            block("SAVE MY HEART?", 40f, 100f, 110f, 120f),
            block("I'LL BE A CRIMINAL.", 530f, 650f, 90f, 105f),
            block("BUT IF I KILL", 640f, 595f, 80f, 73f),
            block("WHAT DO I DO", 600f, 95f, 100f, 60f),
            block("I WOULDN'T BE ABLE", 230f, 595f, 110f, 120f),
        )

        assertEquals(
            listOf(
                "WHAT DO I DO",
                "SAVE MY HEART?",
                "BUT IF I KILL",
                "I'LL BE A CRIMINAL.",
                "I WOULDN'T BE ABLE",
                "NORMAL LIFE",
            ),
            blocks.inReadingOrder(rightToLeft = true).map { it.text },
        )
        assertEquals("SAVE MY HEART?", blocks.inReadingOrder(rightToLeft = false).first().text)
    }

    private val ellipse = BubbleShape(80f, 70f, 320f, 230f, inset = 2f) { x, y ->
        hypot((x - 200) / 120.0, (y - 150) / 80.0) < 1
    }

    @Test
    fun `fills the whole shape of a bubble crossed by the art`() {
        val page = page()
        page.dark(160, 142, 240, 158)
        // A line of the art seen through the bubble, which the light space stops at
        page.dark(270, 60, 274, 240)
        val text = block(160f, 142f, 80f, 16f)
        val others = listOf(text)
        val pixels = page.pixels()
        val byLight = text.inBubble(width, height, others, pixels)!!
        assertFalse(byLight.covers(295f, 150f))

        val placed = text.inShape(ellipse, byLight, width, height, others, pixels)

        assertTrue(placed.covers(295f, 150f))
        assertTrue(placed.covers(200f, 150f))
        assertFalse(placed.covers(90f, 80f))
        assertNull(placed.outline)
    }

    @Test
    fun `a face the shape reaches over is left alone`() {
        val page = page()
        page.dark(180, 142, 260, 158)
        // Crossing lines, as those of a face
        page.dark(100, 148, 140, 152)
        page.dark(118, 130, 122, 170)
        val text = block(180f, 142f, 80f, 16f)
        val others = listOf(text)
        val pixels = page.pixels()
        val byLight = text.inBubble(width, height, others, pixels)!!

        val placed = text.inShape(ellipse, byLight, width, height, others, pixels)

        assertFalse(placed.covers(105f, 150f))
        assertFalse(placed.covers(120f, 135f))
        assertTrue(placed.covers(200f, 150f))
    }

    @Test
    fun `art the shape leaves out is left alone though a thin line joins it to the text`() {
        val page = page()
        page.dark(180, 142, 260, 158)
        page.dark(100, 130, 140, 170)
        page.dark(140, 150, 180, 151)
        val text = block(180f, 142f, 80f, 16f)
        val others = listOf(text)
        val pixels = page.pixels()
        val byLight = text.inBubble(width, height, others, pixels)!!

        val aroundArt = BubbleShape(80f, 70f, 320f, 230f, inset = 2f) { x, y ->
            hypot((x - 200) / 120.0, (y - 150) / 80.0) < 1 && !(x in 98f..142f && y in 128f..172f)
        }

        val placed = text.inShape(aroundArt, byLight, width, height, others, pixels)

        assertFalse(placed.covers(120f, 150f))
        assertTrue(placed.covers(200f, 150f))
    }

    @Test
    fun `corners of the text's box past the outline stay unpainted`() {
        val page = page()
        val text = block(110f, 80f, 180f, 140f)
        val words = listOf(Word("何?", 110f, 80f, 180f, 140f, 16f, line = 0, angle = 0f))
        val others = listOf(text)
        val pixels = page.pixels()

        val byLight = text.inBubble(width, height, others, pixels, words)!!
        val byShape = text.inShape(ellipse, byLight, width, height, others, pixels, words)

        listOf(byLight, byShape).forEach { placed ->
            assertTrue(placed.covers(200f, 150f))
            assertFalse(placed.covers(114f, 84f))
            assertFalse(placed.covers(286f, 216f))
        }
    }

    @Test
    fun `a shout's large letters don't push the paint over the outline`() {
        val page = page()
        val text = block(140f, 110f, 120f, 80f).copy(symHeight = 90f)

        val placed = text.inShape(ellipse, text, width, height, listOf(text), page.pixels())

        val paintedOutside = (70..230).sumOf { y ->
            (80..320).count { x -> placed.covers(x + 0.5f, y + 0.5f) && !ellipse.contains(x + 0.5f, y + 0.5f) }
        }
        assertTrue(placed.covers(200f, 150f))
        assertEquals(0, paintedOutside)
    }

    @Test
    fun `only outlines a bubble over dark art`() {
        val page = Array(height) { BooleanArray(width) }
        val text = block(160f, 142f, 80f, 16f)

        val placed = text.inShape(ellipse, text, width, height, listOf(text), page.pixels())

        assertTrue(placed.bubble.isEmpty())
        assertEquals(Area(80f, 70f, 240f, 160f), placed.outline)
    }
}
