package eu.kanade.translation.presentation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ArtBackdropTest {

    @Test
    fun `wipes out thin strokes`() {
        val width = 20
        val height = 20
        // A white square with a black stroke down its middle, as a letter on light art
        val pixels = IntArray(width * height) { if (it % width == 10) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        assertFalse(blurBackdrop(pixels, width, height))
        val middle = pixels[10 * width + 10] and 0xFF
        assertTrue(middle > 200, "stroke still dark: $middle")
    }

    @Test
    fun `darkens dark art and fades its edges`() {
        val width = 12
        val height = 12
        val pixels = IntArray(width * height) { 0xFF303030.toInt() }
        assertTrue(blurBackdrop(pixels, width, height))
        assertTrue((pixels[6 * width + 6] and 0xFF) < 0x30)
        assertEquals(0xFF, pixels[6 * width + 6] ushr 24)
        assertTrue((pixels[0] ushr 24) < 0xFF)
    }
}
