package eu.kanade.translation.recognizer

import android.graphics.Bitmap
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnimeTextDetectorTest {

    @Test
    fun `text found twice is kept once, at the page's size, and unsure text is dropped`() {
        val found = arrayOf(
            floatArrayOf(100f, 101f, 300f),
            floatArrayOf(200f, 201f, 300f),
            floatArrayOf(40f, 40f, 40f),
            floatArrayOf(80f, 80f, 40f),
            floatArrayOf(0.5f, 0.6f, 0.2f),
        )

        val boxes = animeTextBoxes(found, pageScale = 2f)

        assertEquals(
            listOf(listOf(162f, 322f, 242f, 482f)),
            boxes.map { listOf(it.left, it.top, it.right, it.bottom) },
        )
    }

    @Test
    fun `only lettering away from the text already found is added`() {
        val bubble = TextBox(100f, 100f, 200f, 300f)
        val partOfBubble = TextBox(110f, 110f, 150f, 280f)
        val aroundBubble = TextBox(50f, 50f, 260f, 350f)
        val shout = TextBox(646f, 756f, 754f, 1076f)
        val main = object : TextFinder {
            override fun detect(page: Bitmap) = listOf(bubble)
        }
        val extra = object : TextFinder {
            override fun detect(page: Bitmap) = listOf(partOfBubble, aroundBubble, shout)
        }

        assertEquals(listOf(bubble, shout), LooseTextFinder(main, extra).detect(mockk()))
    }

    @Test
    fun `speech over the art is told apart from sound effects`() {
        listOf("刀ーッ!!(呪具)", "今日こそ払えよ", "サンダルかります", "あぁ?").forEach {
            assertTrue(isSpeechOverArt(it), it)
        }
        listOf("パチッ", "ドギャーン", "しミンド", "ぽ、", "ズズズ…").forEach {
            assertFalse(isSpeechOverArt(it), it)
        }
    }
}
