package eu.kanade.translation.recognizer

import eu.kanade.translation.model.Area
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BubbleShaperTest {

    private fun box(left: Float, top: Float, right: Float, bottom: Float) =
        BubbleShape(left, top, right, bottom, inset = 2f) { _, _ -> true }

    @Test
    fun `picks the shape that holds most of the text`() {
        val beside = box(0f, 0f, 50f, 100f)
        val around = box(40f, 0f, 200f, 100f)

        assertSame(around, listOf(beside, around).around(Area(45f, 20f, 60f, 40f)))
        assertNull(listOf(beside).around(Area(45f, 20f, 60f, 40f)))
    }

    @Test
    fun `stays short of the edge by the inset`() {
        val shape = box(0f, 0f, 50f, 50f)

        assertTrue(shape.contains(1f, 25f))
        assertFalse(shape.containsInset(1f, 25f))
        assertTrue(shape.containsInset(3f, 25f))
        assertTrue(shape.movedBy(100f, 200f).contains(101f, 225f))
        assertFalse(shape.movedBy(100f, 200f).contains(1f, 25f))
    }

    @Test
    fun `scores between cells are blended`() {
        val scores = MaskScores(floatArrayOf(0f, 1f, 2f, 3f), width = 2, height = 2)

        assertEquals(0f, scores.at(0f, 0f))
        assertEquals(1.5f, scores.at(1f, 1f))
        assertEquals(3f, scores.at(9f, 9f))
    }

    @Test
    fun `reads each bubble once from the model's output, at the image's scale`() {
        val candidates = 3
        val found = FloatArray(37 * candidates)
        fun candidate(index: Int, vararg values: Float) =
            values.forEachIndexed { row, value -> found[row * candidates + index] = value }
        candidate(0, 32f, 32f, 32f, 32f, 0.6f, 1f)
        // The same bubble again, less surely, and one too unsure to count
        candidate(1, 33f, 32f, 32f, 32f, 0.5f, 1f)
        candidate(2, 8f, 8f, 8f, 8f, 0.1f, 1f)
        // The first mask is above 0 on the left half of the 64 by 64 input only
        val masks = FloatArray(32 * 16 * 16)
        for (i in 0..<16 * 16) masks[i] = if (i % 16 < 8) 1f else -1f

        val shapes = segmentedShapes(found, masks, 64, 64, scale = 0.5f, minScore = 0.25f, inset = 1f)

        val shape = shapes.single()
        assertEquals(32f, shape.left)
        assertEquals(96f, shape.right)
        assertTrue(shape.contains(50f, 64f))
        assertFalse(shape.contains(80f, 64f))
        // Lit in the mask, but outside the bubble's box
        assertFalse(shape.contains(20f, 64f))
    }
}
