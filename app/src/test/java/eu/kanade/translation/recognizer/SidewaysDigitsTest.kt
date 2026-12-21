package eu.kanade.translation.recognizer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SidewaysDigitsTest {

    @Test
    fun `takes the whole number from the other reading`() {
        assertEquals(
            "彼女さん連れて虎杖がダッシュするとか100Mくらい余裕でちぎれるでしょ",
            withDigitsFrom(
                "彼女さん連れて虎杖がダッシュするとか0Mくらい余裕でちぎれるでしょ",
                "かのじょ彼女さん連れていたどり虎杖がダッシュするとか100Mくらい余裕でちぎれるでしょ",
            ),
        )
        assertEquals("最上階までの高さは150M強", withDigitsFrom("最上階までの高さは10M強", "高さは150M強"))
    }

    @Test
    fun `reads full-width digits of the other reading`() {
        assertEquals("犯人は24時間", withDigitsFrom("犯人は4時間", "犯人は２４時間福沢さん"))
    }

    @Test
    fun `fixes each number of a text on its own`() {
        assertEquals(
            "半径50…害の無さを考慮して100M範囲",
            withDigitsFrom("半径5…害の無さを考慮して0M範囲", "半径50……こうりょ害の無さを考慮して100M範囲には"),
        )
    }

    @Test
    fun `keeps the number when the other reading disagrees`() {
        // Not the same digits in order, nor between the same letters, nor longer
        assertEquals("高さは10M強", withDigitsFrom("高さは10M強", "高さは25M強"))
        assertEquals("高さは10M強", withDigitsFrom("高さは10M強", "幅が150M"))
        assertEquals("高さは150M強", withDigitsFrom("高さは150M強", "高さは15M強"))
        assertEquals("40階建て", withDigitsFrom("40階建て", "タワマン"))
    }

    @Test
    fun `orders columns from right to left`() {
        fun word(text: String, x: Float, line: Int) = Word(text, x, 0f, 20f, 100f, 20f, line, 0f)
        assertEquals("右左", readingOrderText(listOf(word("左", 10f, 0), word("右", 50f, 1))))
    }
}
