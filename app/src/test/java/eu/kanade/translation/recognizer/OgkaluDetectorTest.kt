package eu.kanade.translation.recognizer

import android.graphics.Bitmap
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OgkaluDetectorTest {

    @Test
    fun `a box found with both labels is kept once`() {
        val labels = longArrayOf(1, 2, 0, 1)
        val boxes = arrayOf(
            floatArrayOf(281f, 88f, 416f, 277f),
            floatArrayOf(281f, 88f, 416f, 277f),
            floatArrayOf(0f, 0f, 500f, 500f),
            floatArrayOf(600f, 100f, 700f, 200f),
        )
        val scores = floatArrayOf(0.66f, 0.7f, 0.9f, 0.2f)

        val found = ogkaluTextBoxes(labels, boxes, scores)

        assertEquals(listOf(listOf(281f, 88f, 416f, 277f)), found.map { listOf(it.left, it.top, it.right, it.bottom) })
        assertEquals(listOf(0f, 0f, 500f, 500f), found[0].outline?.let { listOf(it.left, it.top, it.right, it.bottom) })
    }

    @Test
    fun `the second detector adds only boxes the first one has no box around`() {
        val column = TextBox(816f, 748f, 939f, 913f)
        val caption = TextBox(281f, 88f, 416f, 277f)
        val sameColumn = TextBox(820f, 750f, 935f, 910f)
        val bothColumns = TextBox(827f, 748f, 1026f, 919f)
        val main = object : TextFinder {
            override fun detect(page: Bitmap) = listOf(column)
        }
        val extra = object : TextFinder {
            override fun detect(page: Bitmap) = listOf(caption, sameColumn, bothColumns)
        }

        val found = JoinedTextFinder(main, extra).detect(mockk())

        assertEquals(listOf(column, caption, bothColumns), found)
        assertEquals(listOf(caption, bothColumns), outermostBoxes(found))
    }
}
