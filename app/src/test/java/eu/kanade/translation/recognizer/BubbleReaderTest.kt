package eu.kanade.translation.recognizer

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BubbleReaderTest {

    @Test
    fun `an unsure reading is of the art only outside bubbles`() {
        val overArt = TextBox(0f, 0f, 100f, 100f, isOverArt = true)
        val inBubble = TextBox(0f, 0f, 100f, 100f)
        val strokes = Reading("ミもー", letterSize = 20f, confidence = 0.52f)

        assertTrue(strokes.isArtwork(overArt))
        assertFalse(strokes.isArtwork(inBubble))
        assertFalse(Reading("刀ーッ!!", letterSize = 20f, confidence = 0.75f).isArtwork(overArt))
        assertFalse(Reading("刀ーッ!!", letterSize = 20f).isArtwork(overArt))
    }
}
