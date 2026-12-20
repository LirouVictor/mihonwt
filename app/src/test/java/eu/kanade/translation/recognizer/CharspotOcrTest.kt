package eu.kanade.translation.recognizer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CharspotOcrTest {

    @Test
    fun `crops are scaled to fill the grid as the model's own code does`() {
        // Scales, rows and columns that manga-ocr-charspot's pad_grid gives for these crops
        val expected = listOf(
            Triple(1.85034f, 17, 15),
            Triple(1.97403f, 19, 13),
            Triple(1.86667f, 7, 35),
            Triple(12.8f, 16, 16),
        )
        val sizes = listOf(128 to 147, 100 to 154, 300 to 60, 20 to 20)
        sizes.zip(expected).forEach { (size, grid) ->
            val (scale, rows, columns) = gridScale(size.first, size.second)
            assertEquals(grid.first, scale, 1e-4f)
            assertEquals(grid.second to grid.third, rows to columns)
        }
    }

    @Test
    fun `a box mostly inside a larger one is left out`() {
        val whole = TextBox(155f, 472f, 309f, 633f)
        val part = TextBox(224f, 480f, 314f, 620f)
        val other = TextBox(0f, 0f, 100f, 100f)
        assertEquals(listOf(whole, other), outermostBoxes(listOf(whole, part, other)))
    }
}
