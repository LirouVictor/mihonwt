package eu.kanade.translation.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.days

class TranslationModelsTest {

    private val now = 100.days.inWholeMilliseconds

    @Test
    fun `models unused for 30 days are unused`() {
        val old = model("old", lastUsed = now - 30.days.inWholeMilliseconds)
        val recent = model("recent", lastUsed = now - 29.days.inWholeMilliseconds)
        assertEquals(listOf(old), unusedModels(listOf(old, recent), now))
    }

    @Test
    fun `a model in use never is`() {
        val inUse = model("in use", lastUsed = 0, inUse = true)
        assertEquals(emptyList<DownloadedModel>(), unusedModels(listOf(inUse), now))
    }

    private fun model(key: String, lastUsed: Long, inUse: Boolean = false) =
        DownloadedModel(key, key, bytes = 1, bytesEstimated = false, inUse = inUse, lastUsed = lastUsed)
}
