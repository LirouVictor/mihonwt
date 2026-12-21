package eu.kanade.translation.recognizer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TextCorrectionTest {

    @Test
    fun `fixed misreadings and a missed line are corrections`() {
        assertTrue(
            isCorrectionOf(
                "JUST DUT THEm on THE SHID, AND IS DOne!! HA",
                "JUST PUT THEM ON THE SHIP, AND YOUR JOB IS DONE!!",
            ),
        )
        assertTrue(isCorrectionOf("WHO IS THAT2!!", "WHO IS THAT?!!"))
    }

    @Test
    fun `corrections given in another order are matched to their block`() {
        val page = listOf("HEY!\nLOOK!", "LOOK\nAT 'IM!", "IT'S\nTAKA-\nKURA!")
        assertEquals("IT'S\nTAKA-\nKURA!", correctionOf("IT'S TAKA KURA!", page, sawPage = true))
        assertEquals("LOOK\nAT 'IM!", correctionOf("LOOK Be AT \"IM!", page, sawPage = true))
        assertEquals(null, correctionOf("PLEASE COME TO ME, ALIENS!", page, sawPage = true))
    }

    @Test
    fun `letters of another script aren't a fix`() {
        assertFalse(isCorrectionOf("THEY'LL FALL ALL THE WAY", "THEY'لل FALL ALL THE WAY"))
        assertTrue(isCorrectionOf("CONGRATULATIONS", "CONGRATULATIÓNS"))
    }

    @Test
    fun `a Japanese fix may swap kana for kanji and restore digits`() {
        assertTrue(isCorrectionOf("最上階までの高さは10M強", "最上階までの高さは150M強"))
        assertTrue(isCorrectionOf("一階のオートロックや非常口は伊地知さんと窓いの人が張ってる", "一階のオートロックや非常口は伊地知さんと窓の人が張ってる"))
        assertTrue(isCorrectionOf("聡い仲間た、", "聡い仲間だ、"))
        assertTrue(isCorrectionOf("ちょっと厄介かもた", "ちょっと厄介かもな"))
        assertTrue(isCorrectionOf("そうかもしれない", "ソウかもしれない"))
        assertFalse(isCorrectionOf("WHERE IS IT", "WHERE IS イット"))
    }

    @Test
    fun `other text or nothing isn't`() {
        assertFalse(isCorrectionOf("HEY! LOOK!", "WE FOUND 'IM!"))
        assertFalse(isCorrectionOf("MOMMY", ""))
    }

    @Test
    fun `without the page a misread word may be fixed but not replaced`() {
        val read = "I MEAN JJI AND AIRA, YOU SHIT-FOR BRAINS!"
        assertTrue(keepsWordsOf(read, "I MEAN JIJI AND AIRA, YOU SHIT-FOR-BRAINS!"))
        assertFalse(keepsWordsOf(read, "MEAN OKARUN AND AIRA, YOU SHIT-FOR BRAINS!"))
        assertTrue(keepsWordsOf("DAMN 1, I'VE GO1 10 HURRY!", "DAMN IT, I'VE GOT TO HURRY!!"))
        assertTrue(keepsWordsOf("CONGRAT- ULATIONS ISAID", "CONGRATULATIONS I SAID"))
        assertEquals(null, correctionOf(read, listOf("MEAN OKARUN AND AIRA, YOU SHIT-FOR BRAINS!"), sawPage = false))
    }
}
