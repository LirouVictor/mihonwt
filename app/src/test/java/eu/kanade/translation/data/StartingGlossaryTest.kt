package eu.kanade.translation.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StartingGlossaryTest {

    @Test
    fun `names are kept with their parts, and single English words left out`() {
        val glossary = startingGlossary(
            characters = listOf("Monkey D. Luffy", "Sanji", "Brook", "Big Mom"),
            terms = mapOf("Supreme King Haki" to "Haki do Rei Supremo", "Fire" to "Fogo", "Germa" to "Germa"),
            isWord = { it.uppercase() in setOf("MONKEY", "BROOK", "BIG", "MOM", "FIRE") },
        )

        assertEquals(
            mapOf(
                "Monkey D. Luffy" to "Monkey D. Luffy",
                "Luffy" to "Luffy",
                "Sanji" to "Sanji",
                "Big Mom" to "Big Mom",
                "Supreme King Haki" to "Haki do Rei Supremo",
                "Germa" to "Germa",
            ),
            glossary,
        )
    }

    @Test
    fun `AniList characters are read by their full names`() {
        val reply = Json.parseToJsonElement(
            """
            {"data":{"Media":{"characters":{"nodes":[
              {"name":{"full":"Zoro Roronoa","alternative":["Pirate Hunter","","Zolo","Lorenor Zorro"]}},
              {"name":{"full":"Nami","alternative":[]}},
              {"name":{"full":"Ken Takakura","alternative":["Okarun (オカルン)", "ジジ"]}}
            ]}}}}
            """,
        ) as JsonObject

        assertEquals(
            listOf("Zoro Roronoa", "Nami", "Ken Takakura"),
            CharacterLookup.characterNamesOf(reply),
        )
        assertEquals(
            emptyList<String>(),
            CharacterLookup.characterNamesOf(Json.parseToJsonElement("""{"data":{"Media":null}}""") as JsonObject),
        )
    }

    @Test
    fun `Jikan characters are read main first, first name first`() {
        val reply = Json.parseToJsonElement(
            """
            {"data":[
              {"character":{"name":"Vinsmoke, Judge"},"role":"Supporting","favorites":10},
              {"character":{"name":"Nami"},"role":"Main","favorites":5},
              {"character":{"name":"Roronoa, Zoro"},"role":"Main","favorites":50}
            ]}
            """,
        ) as JsonObject

        assertEquals(listOf("Zoro Roronoa", "Nami", "Judge Vinsmoke"), CharacterLookup.jikanNamesOf(reply))
    }

    @Test
    fun `AniList characters are given by their Japanese names for Japanese chapters`() {
        val reply = Json.parseToJsonElement(
            """
            {"data":{"Media":{"characters":{"nodes":[
              {"name":{"full":"Yuuji Itadori","native":"虎杖悠仁"}},
              {"name":{"full":"Satoru Gojou","native":"五条悟 (ごじょう さとる)"}},
              {"name":{"full":"Panda","native":null}},
              {"name":{"full":"Rika Orimoto","native":"Rika"}}
            ]}}}}
            """,
        ) as JsonObject

        assertEquals(
            mapOf("虎杖悠仁" to "Yuuji Itadori", "五条悟" to "Satoru Gojou"),
            CharacterLookup.japaneseNamesOf(reply),
        )
    }

    @Test
    fun `Japanese names are spelled as the series spells them in letters`() {
        val glossary = mapOf(
            "五条悟" to "Satoru Gojou",
            "虎杖悠仁" to "Yuuji Itadori",
            "東堂葵" to "Aoi Toudou",
            "Satoru Gojou" to "Satoru Gojou",
        )

        assertEquals(
            mapOf(
                "五条悟" to "Satoru Gojo",
                "虎杖悠仁" to "Yuji Itadori",
                "東堂葵" to "Aoi Toudou",
                "Satoru Gojou" to "Satoru Gojou",
            ),
            withSeriesSpelling(glossary, listOf("Gojo", "Satoru Gojou", "Yuji", "sensei")),
        )
    }

    @Test
    fun `bracketed terms are left out`() {
        assertEquals(false, isGlossaryTerm("Yooji (Yuuji Itadori)") { false })
        assertEquals(true, isGlossaryTerm("Prof. Aoi") { false })
    }

    @Test
    fun `adds only terms the chapter's text holds`() {
        val terms = mapOf(
            "Hyper Geezer" to "Velho Hiper",
            "Velho Hiper" to "Hyper Geezer",
            "死滅回游" to "Jogo do Abate",
            "Jogo do Abate" to "死滅回游",
            "華" to "Hana",
            "虎杖" to "Yuji",
            "釘崎" to "Kugisaki",
            "そらそうだ" to "Faz sentido.",
        )
        val texts = listOf("SO I CALL HIM \"HYPER\nGEEZER.\"", "死滅\n回游は機能を失った", "華と虎杖と釘崎で", "そらそうだ")

        val known = mapOf(
            "虎杖悠仁" to "Yuji Itadori",
            "釘崎野薔薇" to "Nobara Kugisaki",
            "死滅回游泳者" to "Jogador do Jogo do Abate",
        )

        val added = newTerms(terms, texts, known)

        assertEquals(setOf("Hyper Geezer", "死滅回游", "釘崎"), added.keys)
    }
}
