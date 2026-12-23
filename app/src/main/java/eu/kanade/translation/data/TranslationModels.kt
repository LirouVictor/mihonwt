package eu.kanade.translation.data

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.translation.TranslationNotifier
import eu.kanade.translation.recognizer.AnimeTextDetector
import eu.kanade.translation.recognizer.BaberuOcr
import eu.kanade.translation.recognizer.BubbleSegmenter
import eu.kanade.translation.recognizer.CharspotOcr
import eu.kanade.translation.recognizer.HayaiOcr
import eu.kanade.translation.recognizer.MobileSam
import eu.kanade.translation.recognizer.OgkaluDetector
import eu.kanade.translation.recognizer.PaddleModels
import eu.kanade.translation.recognizer.PaddleOcr
import eu.kanade.translation.recognizer.SegmentationModel
import eu.kanade.translation.translator.OfflineTranslator
import eu.kanade.translation.translator.SourceLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.translation.BubbleFill
import tachiyomi.domain.translation.OcrEngine
import tachiyomi.domain.translation.TargetLanguage
import tachiyomi.domain.translation.TranslationPreferences
import tachiyomi.domain.translation.TranslationService
import tachiyomi.i18n.wt.WTMR
import java.util.Locale
import kotlin.time.Duration.Companion.days

/** A model the app downloaded to translate chapters, which can be deleted to free [bytes] on the device. */
data class DownloadedModel(
    val key: String,
    val name: String,
    val bytes: Long,
    /** Whether [bytes] is ML Kit's usual size for a language, as it doesn't tell how much its models take. */
    val bytesEstimated: Boolean,
    /** Whether the settings read or translate with it, so deleting it would download it again. */
    val inUse: Boolean,
    /** When chapters were last translated with it, in epoch milliseconds. */
    val lastUsed: Long,
)

/**
 * The models the app downloads, PP-OCRv6 and its manga version, Baberu, manga-ocr-charspot, Hayai, ogkalu's and
 * AnimeText detectors, those that outline bubbles and ML Kit's offline languages, with when each was last used, so those left unused can be
 * deleted. The bubble detector comes with the app and can't be.
 */
@Inject
@SingleIn(AppScope::class)
class TranslationModels(
    private val context: Context,
    private val preferences: TranslationPreferences,
    private val notifier: TranslationNotifier,
) {

    suspend fun downloaded(): List<DownloadedModel> = withContext(Dispatchers.IO) {
        listOfNotNull(paddle(), baberu(), charspot(), hayai(), mangaDigits(), ogkalu(), animeText()) +
            BubbleFill.entries.mapNotNull(::bubbleFill) +
            offlineLanguages()
    }

    fun markPaddleUsed() = markUsed(PP_OCR)

    fun markBaberuUsed() = markUsed(BABERU)

    fun markCharspotUsed() = markUsed(CHARSPOT)

    fun markHayaiUsed() = markUsed(HAYAI)

    fun markOgkaluUsed() = markUsed(OGKALU)

    fun markAnimeTextUsed() = markUsed(ANIME_TEXT)

    fun markBubbleFillUsed(fill: BubbleFill) = markUsed(BUBBLE_FILL_PREFIX + fill.name)

    fun markMangaDigitsUsed() = markUsed(MANGA_DIGITS)

    fun markOfflineUsed(language: TargetLanguage) = markUsed(OFFLINE_PREFIX + OfflineTranslator.mlKitLanguage(language))

    fun markOfflineUsed(source: SourceLanguage) = markUsed(OFFLINE_PREFIX + source.mlKitCode)

    suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        when {
            key == PP_OCR -> PaddleOcr.delete(context)
            key == BABERU -> BaberuOcr.delete(context)
            key == CHARSPOT -> CharspotOcr.delete(context)
            key == HAYAI -> HayaiOcr.delete(context)
            key == OGKALU -> OgkaluDetector.delete(context)
            key == ANIME_TEXT -> AnimeTextDetector.delete(context)
            key == MANGA_DIGITS -> PaddleOcr.delete(context, PaddleModels.MANGA)
            key.startsWith(BUBBLE_FILL_PREFIX) -> when (BubbleFill.valueOf(key.removePrefix(BUBBLE_FILL_PREFIX))) {
                BubbleFill.APP -> Unit
                BubbleFill.MANGALENS -> BubbleSegmenter.delete(context, SegmentationModel.MANGALENS)
                BubbleFill.KITSUMED -> BubbleSegmenter.delete(context, SegmentationModel.KITSUMED)
                BubbleFill.MOBILE_SAM -> MobileSam.delete(context)
            }
            else -> {
                val model = TranslateRemoteModel.Builder(key.removePrefix(OFFLINE_PREFIX)).build()
                Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(model))
            }
        }
        preferences.modelLastUsed(key).delete()
        preferences.modelUnusedNoticeShown(key).delete()
    }

    /** Asks, in a notification, to delete the models left unused for [UNUSED_DAYS] days, once for each time unused. */
    suspend fun notifyUnused() {
        val unused = unusedModels(downloaded(), System.currentTimeMillis())
            .filterNot { preferences.modelUnusedNoticeShown(it.key).get() }
        if (unused.isEmpty()) return
        unused.forEach { preferences.modelUnusedNoticeShown(it.key).set(true) }
        notifier.onUnusedModels(unused)
    }

    private fun markUsed(key: String) {
        preferences.modelLastUsed(key).set(System.currentTimeMillis())
        preferences.modelUnusedNoticeShown(key).set(false)
    }

    /** When [key] was last used; a model downloaded before the app kept track counts from the first time asked. */
    private fun lastUsed(key: String): Long {
        val lastUsed = preferences.modelLastUsed(key)
        if (!lastUsed.isSet()) lastUsed.set(System.currentTimeMillis())
        return lastUsed.get()
    }

    private fun paddle(): DownloadedModel? {
        val bytes = PaddleOcr.downloadedBytes(context)
        if (bytes == 0L) return null
        return DownloadedModel(
            key = PP_OCR,
            name = context.stringResource(WTMR.strings.ocr_engine_pp_ocr),
            bytes = bytes,
            bytesEstimated = false,
            inUse = preferences.ocrEngine.get() in setOf(OcrEngine.PP_OCR, OcrEngine.ML_KIT_PP_OCR),
            lastUsed = lastUsed(PP_OCR),
        )
    }

    private fun baberu(): DownloadedModel? {
        val bytes = BaberuOcr.downloadedBytes(context)
        if (bytes == 0L) return null
        return DownloadedModel(
            key = BABERU,
            name = context.stringResource(WTMR.strings.translation_model_baberu),
            bytes = bytes,
            bytesEstimated = false,
            inUse = preferences.ocrEngine.get() == OcrEngine.BABERU,
            lastUsed = lastUsed(BABERU),
        )
    }

    private fun charspot(): DownloadedModel? {
        val bytes = CharspotOcr.downloadedBytes(context)
        if (bytes == 0L) return null
        return DownloadedModel(
            key = CHARSPOT,
            name = context.stringResource(WTMR.strings.translation_model_charspot),
            bytes = bytes,
            bytesEstimated = false,
            inUse = preferences.ocrEngine.get() == OcrEngine.CHARSPOT,
            lastUsed = lastUsed(CHARSPOT),
        )
    }

    private fun hayai(): DownloadedModel? {
        val bytes = HayaiOcr.downloadedBytes(context)
        if (bytes == 0L) return null
        return DownloadedModel(
            key = HAYAI,
            name = context.stringResource(WTMR.strings.translation_model_hayai),
            bytes = bytes,
            bytesEstimated = false,
            inUse = preferences.ocrEngine.get() == OcrEngine.HAYAI,
            lastUsed = lastUsed(HAYAI),
        )
    }

    private fun mangaDigits(): DownloadedModel? {
        val bytes = PaddleOcr.downloadedBytes(context, PaddleModels.MANGA)
        if (bytes == 0L) return null
        return DownloadedModel(
            key = MANGA_DIGITS,
            name = context.stringResource(WTMR.strings.translation_model_manga_digits),
            bytes = bytes,
            bytesEstimated = false,
            inUse = preferences.ocrEngine.get() == OcrEngine.CHARSPOT,
            lastUsed = lastUsed(MANGA_DIGITS),
        )
    }

    private fun ogkalu(): DownloadedModel? {
        val bytes = OgkaluDetector.downloadedBytes(context)
        if (bytes == 0L) return null
        return DownloadedModel(
            key = OGKALU,
            name = context.stringResource(WTMR.strings.translation_model_ogkalu),
            bytes = bytes,
            bytesEstimated = false,
            inUse = preferences.ocrEngine.get() in setOf(OcrEngine.CHARSPOT, OcrEngine.HAYAI),
            lastUsed = lastUsed(OGKALU),
        )
    }

    private fun animeText(): DownloadedModel? {
        val bytes = AnimeTextDetector.downloadedBytes(context)
        if (bytes == 0L) return null
        return DownloadedModel(
            key = ANIME_TEXT,
            name = context.stringResource(WTMR.strings.translation_model_anime_text),
            bytes = bytes,
            bytesEstimated = false,
            inUse = preferences.ocrEngine.get() in setOf(OcrEngine.CHARSPOT, OcrEngine.HAYAI),
            lastUsed = lastUsed(ANIME_TEXT),
        )
    }

    private fun bubbleFill(fill: BubbleFill): DownloadedModel? {
        val bytes = when (fill) {
            BubbleFill.APP -> 0L
            BubbleFill.MANGALENS -> BubbleSegmenter.downloadedBytes(context, SegmentationModel.MANGALENS)
            BubbleFill.KITSUMED -> BubbleSegmenter.downloadedBytes(context, SegmentationModel.KITSUMED)
            BubbleFill.MOBILE_SAM -> MobileSam.downloadedBytes(context)
        }
        if (bytes == 0L) return null
        val key = BUBBLE_FILL_PREFIX + fill.name
        return DownloadedModel(
            key = key,
            name = context.stringResource(fill.title()),
            bytes = bytes,
            bytesEstimated = false,
            inUse = preferences.bubbleFill.get() == fill,
            lastUsed = lastUsed(key),
        )
    }

    private fun offlineLanguages(): List<DownloadedModel> {
        val downloaded = Tasks.await(
            RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java),
        )
        val languagesInUse = if (preferences.service.get() == TranslationService.OFFLINE) {
            val source = SourceLanguage.readBy(preferences.ocrEngine.get())
            setOf(OfflineTranslator.mlKitLanguage(preferences.targetLanguage.get()), source.mlKitCode)
        } else {
            emptySet()
        }
        return downloaded
            .map { it.language }
            // English comes with ML Kit
            .filter { it != TranslateLanguage.ENGLISH }
            .sorted()
            .map { language ->
                val key = OFFLINE_PREFIX + language
                val languageName = Locale.forLanguageTag(language).let { it.getDisplayLanguage(it) }
                    .replaceFirstChar { it.titlecase() }
                DownloadedModel(
                    key = key,
                    name = context.stringResource(WTMR.strings.translation_model_offline, languageName),
                    bytes = OFFLINE_LANGUAGE_BYTES,
                    bytesEstimated = true,
                    inUse = language in languagesInUse,
                    lastUsed = lastUsed(key),
                )
            }
    }

    companion object {
        const val UNUSED_DAYS = 30

        private const val PP_OCR = "pp_ocr"
        private const val BABERU = "baberu"
        private const val CHARSPOT = "charspot"
        private const val HAYAI = "hayai"
        private const val OGKALU = "ogkalu"
        private const val ANIME_TEXT = "anime_text"
        private const val MANGA_DIGITS = "pp_ocr_manga"
        private const val BUBBLE_FILL_PREFIX = "bubble_fill_"
        private const val OFFLINE_PREFIX = "mlkit_translate_"

        // Google gives this size for each of ML Kit's language models
        private const val OFFLINE_LANGUAGE_BYTES = 30_000_000L
    }
}

/** The name of what fills the bubbles, as shown in the settings and the chapter's menu. */
fun BubbleFill.title(): StringResource = when (this) {
    BubbleFill.APP -> WTMR.strings.bubble_fill_app
    BubbleFill.MANGALENS -> WTMR.strings.bubble_fill_mangalens
    BubbleFill.KITSUMED -> WTMR.strings.bubble_fill_kitsumed
    BubbleFill.MOBILE_SAM -> WTMR.strings.bubble_fill_mobile_sam
}

/** Returns those of [models] not in use and not used for [TranslationModels.UNUSED_DAYS] days before [now]. */
internal fun unusedModels(models: List<DownloadedModel>, now: Long): List<DownloadedModel> {
    val unusedSince = now - TranslationModels.UNUSED_DAYS.days.inWholeMilliseconds
    return models.filter { !it.inUse && it.lastUsed <= unusedSince }
}
