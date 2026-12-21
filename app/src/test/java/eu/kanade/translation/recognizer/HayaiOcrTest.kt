package eu.kanade.translation.recognizer

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class HayaiOcrTest {

    // Grids the model's own inference_onnx.py picks for crops of these sizes
    @Test
    fun `picks the grid the reference code picks`() {
        val expected = mapOf(
            (70 to 876) to HayaiGrid(64, 6),
            (747 to 260) to HayaiGrid(12, 32),
            (436 to 63) to HayaiGrid(7, 49),
            (120 to 130) to HayaiGrid(20, 19),
            (30 to 25) to HayaiGrid(7, 9),
            (300 to 1200) to HayaiGrid(38, 10),
            (1000 to 90) to HayaiGrid(6, 64),
            (180 to 240) to HayaiGrid(22, 17),
        )
        expected.forEach { (size, grid) -> assertEquals(grid, hayaiGrid(size.first, size.second), "$size") }
    }

    @Test
    fun `resizes the position embeddings as the reference code does`() {
        val side = 16
        val positions = FloatArray(side * side * EMBEDDING) { i ->
            val position = i / EMBEDDING
            position + (i % EMBEDDING) * 0.001f
        }

        fun at(embeddings: FloatArray, patch: Int, d: Int) = embeddings[patch * EMBEDDING + d]

        val wide = positionEmbeddings(positions, HayaiGrid(5, 9), keptPatches(45))
        assertEquals(48 * EMBEDDING, wide.size)
        assertEquals(23.0565f, at(wide, 0, 0), 1e-3f)
        assertEquals(30.0065f, at(wide, 4, 1), 1e-3f)
        assertEquals(128.267f, at(wide, 22, 767), 1e-3f)
        assertEquals(231.9465f, at(wide, 44, 3), 1e-3f)
        assertEquals(0f, at(wide, 45, 0))

        val tall = positionEmbeddings(positions, HayaiGrid(20, 3), keptPatches(60))
        assertEquals(2.68f, at(tall, 0, 0), 1e-3f)
        assertEquals(133.902f, at(tall, 31, 2), 1e-3f)
        assertEquals(252.42f, at(tall, 59, 100), 1e-3f)
    }

    @Test
    fun `lays pixels out patch by patch`() {
        val grid = HayaiGrid(1, 2)
        val colors = IntArray(16 * 32) { i -> if (i % 32 >= 16) 0xFFFFFF else 0x000000 }
        val values = patchValues(colors, grid)
        assertEquals(keptPatches(2) * 768, values.size)
        assertEquals(-1f, values[0])
        assertEquals(-1f, values[767])
        assertEquals(1f, values[768], 1e-6f)
        assertEquals(1f, values[2 * 768 - 1], 1e-6f)
        assertEquals(0f, values[2 * 768])
    }

    @Test
    fun `decodes byte-level tokens`() {
        val tokens = listOf(
            "\u00e7\u00ac\u00ac",
            "120",
            "2",
            "\u00e8\u00a9\u00b1",
            "\u00e2\u0122\u00a6",
            "\u00e3\u0123\u012c",
            "!!",
        )
            .map(::byteLevelBytes)
            .toTypedArray()
        val vocabulary = Array(16000) { ByteArray(0) }
        tokens.forEachIndexed { i, bytes -> vocabulary[100 + i] = bytes }
        val ids = listOf(16001) + (100..106) + listOf(3, 16002)
        assertEquals("第1202話…お!!", decodeTokens(ids, vocabulary))
    }

    @Test
    fun `reads a NumPy array`() {
        val header = "{'descr': '<f4', 'fortran_order': False, 'shape': (3,), }".padEnd(118) + "\n"
        val buffer = ByteBuffer.allocate(10 + header.length + 12).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(byteArrayOf(0x93.toByte(), 'N'.code.toByte(), 'U'.code.toByte(), 'M'.code.toByte()))
        buffer.put(byteArrayOf('P'.code.toByte(), 'Y'.code.toByte(), 1, 0))
        buffer.putShort(header.length.toShort())
        buffer.put(header.toByteArray())
        floatArrayOf(1.5f, -2f, 3.25f).forEach(buffer::putFloat)
        assertArrayEquals(floatArrayOf(1.5f, -2f, 3.25f), readNpyFloats(buffer.array()))
    }

    private companion object {
        const val EMBEDDING = 768
    }
}
