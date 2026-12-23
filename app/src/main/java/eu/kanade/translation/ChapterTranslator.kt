// Adapted from https://github.com/mannu691/TachiyomiAT
// Copyright mannu691 and TachiyomiAT contributors, Apache License 2.0

package eu.kanade.translation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.widget.Toast
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import ca.mpreg.imagedecoder.ImageDecoder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.hippo.unifile.UniFile
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.manga.model.readingMode
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.translation.data.ApiKeyCipher
import eu.kanade.translation.data.CharacterLookup
import eu.kanade.translation.data.TranslationModels
import eu.kanade.translation.data.TranslationProvider
import eu.kanade.translation.data.isGlossaryTerm
import eu.kanade.translation.data.newTerms
import eu.kanade.translation.data.startingGlossary
import eu.kanade.translation.data.title
import eu.kanade.translation.data.withSeriesSpelling
import eu.kanade.translation.model.Area
import eu.kanade.translation.model.FoundText
import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.Translation
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.model.joinLines
import eu.kanade.translation.model.onlinePageName
import eu.kanade.translation.recognizer.AnimeTextDetector
import eu.kanade.translation.recognizer.BaberuOcr
import eu.kanade.translation.recognizer.BubbleDetector
import eu.kanade.translation.recognizer.BubbleReader
import eu.kanade.translation.recognizer.BubbleSegmenter
import eu.kanade.translation.recognizer.BubbleShaper
import eu.kanade.translation.recognizer.CharspotOcr
import eu.kanade.translation.recognizer.DownloadListener
import eu.kanade.translation.recognizer.HayaiOcr
import eu.kanade.translation.recognizer.JoinedTextFinder
import eu.kanade.translation.recognizer.Letter
import eu.kanade.translation.recognizer.LightPixels
import eu.kanade.translation.recognizer.LooseTextFinder
import eu.kanade.translation.recognizer.MobileSam
import eu.kanade.translation.recognizer.OcrSpelling
import eu.kanade.translation.recognizer.OgkaluDetector
import eu.kanade.translation.recognizer.PaddleModels
import eu.kanade.translation.recognizer.PaddleOcr
import eu.kanade.translation.recognizer.SegmentationModel
import eu.kanade.translation.recognizer.TextBox
import eu.kanade.translation.recognizer.TextFinder
import eu.kanade.translation.recognizer.TextRecognizer
import eu.kanade.translation.recognizer.Word
import eu.kanade.translation.recognizer.blocksAcrossSeam
import eu.kanade.translation.recognizer.blocksInBoxes
import eu.kanade.translation.recognizer.blocksNearBottom
import eu.kanade.translation.recognizer.blocksOfFoundText
import eu.kanade.translation.recognizer.boxesToReread
import eu.kanade.translation.recognizer.boxesWithoutWords
import eu.kanade.translation.recognizer.bubbleBlocks
import eu.kanade.translation.recognizer.checkedByDetector
import eu.kanade.translation.recognizer.correctionOf
import eu.kanade.translation.recognizer.detectorScale
import eu.kanade.translation.recognizer.fixLetteringMistakes
import eu.kanade.translation.recognizer.grownIntoBubble
import eu.kanade.translation.recognizer.inBubble
import eu.kanade.translation.recognizer.inReadingOrder
import eu.kanade.translation.recognizer.inShape
import eu.kanade.translation.recognizer.isArtwork
import eu.kanade.translation.recognizer.isCjk
import eu.kanade.translation.recognizer.isCorrectionOf
import eu.kanade.translation.recognizer.isSpeechOverArt
import eu.kanade.translation.recognizer.isStripPiece
import eu.kanade.translation.recognizer.joinedText
import eu.kanade.translation.recognizer.letterShare
import eu.kanade.translation.recognizer.letterShareAbove
import eu.kanade.translation.recognizer.lightPixels
import eu.kanade.translation.recognizer.median
import eu.kanade.translation.recognizer.outermostBoxes
import eu.kanade.translation.recognizer.paintedToEdge
import eu.kanade.translation.recognizer.readingOrderText
import eu.kanade.translation.recognizer.shapelessText
import eu.kanade.translation.recognizer.splitTranslation
import eu.kanade.translation.recognizer.stackedLetters
import eu.kanade.translation.recognizer.stackedWordBreakBefore
import eu.kanade.translation.recognizer.withBackground
import eu.kanade.translation.recognizer.withDigitsFrom
import eu.kanade.translation.recognizer.withOverlapsJoined
import eu.kanade.translation.recognizer.withToneBubble
import eu.kanade.translation.recognizer.withoutStrayMarks
import eu.kanade.translation.recognizer.wordOf
import eu.kanade.translation.recognizer.wordsByBox
import eu.kanade.translation.translator.GeminiTranslator
import eu.kanade.translation.translator.LanguageModelTranslator
import eu.kanade.translation.translator.OfflineTranslator
import eu.kanade.translation.translator.OpenAiCompatibleTranslator
import eu.kanade.translation.translator.PageTranslator
import eu.kanade.translation.translator.SourceLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.core.archive.archiveReader
import mihon.data.cache.ChapterCache
import okhttp3.OkHttpClient
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.translation.BubbleFill
import tachiyomi.domain.translation.BubbleFinder
import tachiyomi.domain.translation.OcrEngine
import tachiyomi.domain.translation.TranslationPreferences
import tachiyomi.domain.translation.TranslationService
import tachiyomi.i18n.wt.WTMR
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Queue that runs OCR and translation on chapters, downloaded or online, and saves the result by the downloads. */
@Inject
@SingleIn(AppScope::class)
class ChapterTranslator(
    private val context: Context,
    private val provider: TranslationProvider,
    private val downloadProvider: DownloadProvider,
    private val chapterCache: ChapterCache,
    private val sourceManager: SourceManager,
    private val translationPreferences: TranslationPreferences,
    private val readerPreferences: ReaderPreferences,
    private val notifier: TranslationNotifier,
    private val models: TranslationModels,
) {

    private val _queueState = MutableStateFlow<List<Translation>>(emptyList())
    val queueState = _queueState.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var translationJob: Job? = null

    val isRunning: Boolean
        get() = translationJob?.isActive == true

    private val textRecognizer by lazy { TextRecognizer() }

    private val recognizedChapters = ConcurrentHashMap<Long, Map<String, PageTranslation>>()

    /** How long reading the pages of [recognizedChapters] took, shown again when a retry reuses them. */
    private val readingTimes = ConcurrentHashMap<Long, Times>()

    /** Small JPEG copies of the pages of [recognizedChapters], for translators that read them. */
    private val recognizedImages = ConcurrentHashMap<Long, MutableMap<String, ByteArray>>()

    private val _partialTranslations = MutableStateFlow<Map<Long, Map<String, PageTranslation>>>(emptyMap())

    /**
     * Pages translated so far of each chapter still in the queue, by chapter id, so the reader can show them before
     * the chapter's file is saved. A failed chapter keeps them, and a retry only translates the rest.
     */
    val partialTranslations = _partialTranslations.asStateFlow()

    /** How long each step of the chapters translated since the app started took, by chapter id. */
    val stepTimes = ConcurrentHashMap<Long, String>()

    fun start(): Boolean {
        if (isRunning || queueState.value.isEmpty()) {
            return false
        }

        val pending = queueState.value.filter { it.status != Translation.State.TRANSLATED }
        pending.forEach { if (it.status != Translation.State.QUEUE) it.status = Translation.State.QUEUE }
        launchTranslatorJob()
        return pending.isNotEmpty()
    }

    fun stop() {
        cancelTranslatorJob()
        queueState.value.filter { it.status == Translation.State.TRANSLATING }
            .forEach { it.status = Translation.State.ERROR }
    }

    fun pause() {
        cancelTranslatorJob()
        queueState.value.filter { it.status == Translation.State.TRANSLATING }
            .forEach { it.status = Translation.State.QUEUE }
    }

    private fun launchTranslatorJob() {
        if (isRunning) return

        translationJob = scope.launch {
            // One chapter at a time per source, up to five sources; a failed chapter frees its slot
            val activeTranslationFlow = queueState.transformLatest { queue ->
                while (true) {
                    val activeTranslations = queue.asSequence()
                        .filter { it.status.value <= Translation.State.TRANSLATING.value }
                        .groupBy { it.source }
                        .toList()
                        .take(5)
                        .map { (_, translations) -> translations.next() }
                    emit(activeTranslations)

                    if (activeTranslations.isEmpty()) break
                    combine(activeTranslations.map(Translation::statusFlow)) { states ->
                        states.contains(Translation.State.ERROR)
                    }
                        .filter { it }
                        .first()
                }
            }.distinctUntilChanged()

            supervisorScope {
                val translationJobs = mutableMapOf<Translation, Job>()

                activeTranslationFlow.collectLatest { activeTranslations ->
                    translationJobs.filter { it.key !in activeTranslations }.forEach { (translation, job) ->
                        job.cancel()
                        translationJobs.remove(translation)
                    }

                    activeTranslations.filter { it !in translationJobs }.forEach { translation ->
                        translationJobs[translation] = launchTranslationJob(translation)
                    }
                }
            }
        }
    }

    /**
     * The one of these translations, all from one source, to run now: the one running, so it isn't cancelled, or else
     * the lowest chapter of the first queued series. Chapters downloaded together finish downloading in any order, and
     * the reader needs the earliest first.
     */
    private fun List<Translation>.next(): Translation {
        return firstOrNull { it.status == Translation.State.TRANSLATING }
            ?: filter { it.manga.id == first().manga.id }.minBy { it.chapter.chapterNumber }
    }

    private fun CoroutineScope.launchTranslationJob(translation: Translation) = launch {
        try {
            translateChapter(translation)
            if (translation.status == Translation.State.TRANSLATED) {
                removeFromQueue(translation)
            }
            if (areAllTranslationsFinished()) {
                stop()
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            stop()
        }
    }

    private fun cancelTranslatorJob() {
        translationJob?.cancel()
        translationJob = null
    }

    suspend fun queueChapter(manga: Manga, chapter: Chapter) {
        val source = sourceManager.get(manga.source) as? HttpSource ?: return
        if (provider.findTranslationFile(chapter.name, chapter.scanlator, manga.title, source) != null) return
        val queued = queueState.value.find { it.chapter.id == chapter.id }
        if (queued != null) {
            if (queued.status != Translation.State.ERROR) return
            // Queued again rather than reset, so a running queue notices it
            removeFromQueue(queued)
        }
        addToQueue(Translation(source, manga, chapter))
    }

    private suspend fun translateChapter(translation: Translation) {
        try {
            translation.error = null
            translation.status = Translation.State.TRANSLATING
            translation.progress = null
            val times = Times()
            val source = SourceLanguage.readBy(translationPreferences.ocrEngine.get())
            val translator = createTranslator(source)
            val service = translationPreferences.service.get()
            val translatedWith = translator.name +
                translationPreferences.model(service).get().takeIf { service.hasModels }?.let { " ($it)" }.orEmpty()
            val mangaDir = provider.getMangaDir(translation.manga.title, translation.source)
            val chapterPages = chapterPages(translation)

            val chapterId = translation.chapter.id
            val done = partialTranslations.value[chapterId].orEmpty().toMutableMap()
            val images = recognizedImages.getOrPut(chapterId) { ConcurrentHashMap() }
            val language = translationPreferences.targetLanguage.get()
            if (service == TranslationService.OFFLINE) {
                models.markOfflineUsed(language)
                models.markOfflineUsed(source)
            }
            // Glossaries saved before single English words and bracketed terms were left out drop them now
            val glossary = provider.getGlossary(mangaDir, language).filterKeys(::isGlossaryTerm).toMutableMap()

            // A series is looked up once per run of the app while its glossary has no terms in the chapter's
            // language, so a series nothing knows isn't asked about again for every chapter. Japanese terms are in
            // kanji or kana, English ones in letters
            fun isSourceTerm(term: String) = term.any(Char::isCjk) == (source == SourceLanguage.JAPANESE)
            if (glossary.keys.none(::isSourceTerm) && lookedUpSeries.add(translation.manga.id to source)) {
                glossary += lookUpGlossary(translation.manga.title, translator, source)
            }
            // Names are the same in any language, so those a glossary in another language knows fix OCR here too
            val glossaryTerms = provider.getGlossaryTerms(mangaDir).filter(::isGlossaryTerm) + glossary.keys
            glossary.putAll(withSeriesSpelling(glossary, glossaryTerms.filterNot { term -> term.any(Char::isCjk) }))
            val chapterFileName =
                provider.getTranslationFileName(translation.chapter.name, translation.chapter.scanlator)
            val seenWords = provider.getSeenWords(mangaDir).toMutableMap()
            val readWords = ConcurrentHashMap.newKeySet<String>()
            // A translator that reads the pages fixes OCR's mistakes itself
            val correctors = if (!translator.readsImages && translationPreferences.correctText.get()) {
                reviewers(source)
            } else {
                emptyList()
            }
            val reviewsImages = correctors.any { it.readsImages } && translationPreferences.reviewWithImages.get()
            times.reviewer = reviewerName(reviewsImages)
            val findsText = translator is LanguageModelTranslator &&
                translator.readsImages &&
                translationPreferences.bubbleFinder.get() == BubbleFinder.GEMINI
            val shaper = bubbleShaper(translation)
            if (shaper != null) {
                val fill = translationPreferences.bubbleFill.get()
                models.markBubbleFillUsed(fill)
                times.bubbleShaper = context.stringResource(fill.title())
            }
            val pages = coroutineScope {
                val recognized = Channel<Pair<String, PageTranslation>>(Channel.UNLIMITED)
                val ocr = async {
                    val readStart = TimeSource.Monotonic.markNow()
                    // A retry usually follows a translator error, so it reuses the OCR instead of reading every page
                    // again
                    val cached = recognizedChapters[chapterId]
                    if (cached != null) {
                        readingTimes[chapterId]?.let(times::copyReadingFrom)
                        times.readingReused = true
                        cached.forEach { recognized.send(it.toPair()) }
                        cached
                    } else {
                        val pageImages = images.takeIf { translator.readsImages || reviewsImages }
                        // charspot only reads the detector's boxes, and Gemini still needs its text where it skips
                        // a page or reads small letters
                        val detector = if (findsText && source == SourceLanguage.ENGLISH) null else bubbleDetector()
                        val rereadsMisread = translationPreferences.ocrEngine.get() == OcrEngine.ML_KIT_PP_OCR
                        // To read bubbles again, PP-OCRv6 needs the detector to find them
                        val ocr = if (rereadsMisread && detector == null) null else paddleOcr(translation)
                        if (ocr != null) models.markPaddleUsed()
                        // Baberu only rereads bubbles the detector found
                        val baberu = detector?.let { baberuOcr(translation) }
                        if (baberu != null) models.markBaberuUsed()
                        val bubbleReader = detector?.let { bubbleReader(translation) }
                        val ogkalu = bubbleReader?.let { ogkaluDetector(translation) }
                        if (ogkalu != null) models.markOgkaluUsed()
                        val animeText = bubbleReader?.let { animeTextDetector(translation) }
                        if (animeText != null) models.markAnimeTextUsed()
                        // charspot loses digits of numbers set sideways in columns, which Hayai keeps
                        val digitReader = bubbleReader
                            ?.takeIf { translationPreferences.ocrEngine.get() == OcrEngine.CHARSPOT }
                            ?.let { mangaDigitReader(translation) }
                        if (digitReader != null) models.markMangaDigitsUsed()
                        // Bubble readers read only what the detectors find. On Japanese pages the app's detector misses
                        // captions over the art, which ogkalu finds, and shouts drawn without a bubble, which AnimeText
                        // finds
                        val bubbleFinder = if (detector != null && ogkalu != null) {
                            JoinedTextFinder(detector, ogkalu)
                        } else {
                            detector
                        }
                        val finder = if (bubbleFinder != null && animeText != null) {
                            LooseTextFinder(bubbleFinder, animeText)
                        } else {
                            bubbleFinder
                        }
                        times.ocrEngine = context.stringResource(
                            when {
                                bubbleReader != null &&
                                    translationPreferences.ocrEngine.get() == OcrEngine.HAYAI ->
                                    WTMR.strings.ocr_engine_hayai
                                bubbleReader != null -> WTMR.strings.ocr_engine_charspot
                                ocr != null && rereadsMisread -> WTMR.strings.ocr_engine_ml_kit_pp_ocr
                                ocr != null -> WTMR.strings.ocr_engine_pp_ocr
                                baberu != null -> WTMR.strings.ocr_engine_baberu
                                else -> WTMR.strings.ocr_engine_ml_kit
                            },
                        )
                        val learnedNames = seenWords.filterValues { it != chapterFileName }.keys
                        val names = OcrSpelling.namesOf(glossaryTerms) + learnedNames
                        val fixText: (String) -> String = when (source) {
                            // Only words left unknown after fixing are kept, so a misreading fixed once isn't taken
                            // for a name
                            SourceLanguage.ENGLISH -> { text ->
                                // Lettering fixes run again on the whole block, as they need the line after an
                                // ellipsis
                                spelling.fix(
                                    text.fixLetteringMistakes().withoutStrayMarks(),
                                    names,
                                    anyLetter = names.isNotEmpty(),
                                    seen = seenWords.keys + readWords,
                                )
                                    .also { readWords += spelling.unknownWords(it) }
                            }
                            // The fixes and the dictionary are English, and would take Japanese for unknown names
                            SourceLanguage.JAPANESE -> { text -> text }
                        }
                        // What PP-OCRv6 has read counts as known, so a name isn't read again in every bubble
                        val isMisread: (String) -> Boolean = { text -> spelling.looksMisread(text, names + readWords) }
                        recognizeChapter(
                            chapterPages,
                            translation,
                            pageImages,
                            finder,
                            ocr,
                            isMisread.takeIf { rereadsMisread && ocr != null },
                            baberu,
                            bubbleReader,
                            digitReader,
                            shaper,
                            fixText,
                            times,
                            joinsSeams = !findsText,
                        ) {
                                name,
                                page,
                            ->
                            recognized.send(name to page)
                        }
                            .also {
                                times.read.set(readStart.elapsedNow().inWholeMilliseconds)
                                readingTimes[chapterId] = times
                                recognizedChapters[chapterId] = it
                            }
                    }.also { recognized.close() }
                }
                // Batches go out as soon as OCR has read their pages, so the reader shows the first pages while the
                // rest are still being read. Small batches also keep each reply within the model's output limit, and a
                // few at a time keep a chapter from waiting on each reply in turn
                val onRetry: (Int) -> Unit = { attempt ->
                    translation.updateProgress { progress -> progress.copy(retries = attempt) }
                }
                val inFlight = Semaphore(PARALLEL_BATCHES)
                val results = Mutex()
                suspend fun translateBatch(
                    batch: Map<String, PageTranslation>,
                    before: PageTranslation?,
                ) = inFlight.withPermit {
                    val title = translation.manga.title
                    // Terms in the other language's script, kept for its chapters, never appear in this one's text
                    val known = results.withLock { glossary.filterKeys(::isSourceTerm) }
                    if (correctors.isNotEmpty()) {
                        times.correct.measure {
                            correctText(correctors, batch, title, images.takeIf { reviewsImages }.orEmpty(), times)
                        }
                    }
                    val terms = times.translate.measure {
                        var foundTerms = emptyMap<String, String>()
                        var answered = emptySet<String>()
                        if (findsText) {
                            val (found, terms) = (translator as LanguageModelTranslator)
                                .findText(batch, title, images, known, onRetry)
                            found.forEach { (name, texts) ->
                                batch.getValue(name).useText(chapterPages, name, texts, shaper, times)
                            }
                            foundTerms = terms
                            answered = found.keys
                        }
                        // Pages the model skipped still get the text OCR grouped translated
                        val left = batch.filterKeys { it !in answered }
                        if (left.isEmpty()) {
                            foundTerms
                        } else {
                            // A text cut by a strip's page edge is translated whole with the piece above
                            val pieces = left.withoutContinuations()
                            foundTerms + translator.translate(pieces, title, images, known, onRetry, before)
                                .also { pieces.keepDroppedBlocksOutOf(left) }
                        }
                    }
                    batch.values.forEach { page ->
                        page.blocks.forEach { block ->
                            val rest = block.continuation ?: return@forEach
                            val (here, below) = splitTranslation(block.translation, block.shareAbove)
                            block.translation = here
                            rest.translation = below
                        }
                    }
                    val texts = batch.values.flatMap { page -> page.blocks.map { it.text } }
                    results.withLock {
                        // Terms the model gives again move to the end, keeping how they were first translated, so a
                        // full glossary drops those not seen for longest rather than refusing new characters
                        newTerms(terms, texts, glossary)
                            .filterKeys { isGlossaryTerm(it) && isSourceTerm(it) }
                            .forEach { (term, translated) -> glossary[term] = glossary.remove(term) ?: translated }
                        glossary.keys.take(max(0, glossary.size - MAX_GLOSSARY_TERMS)).forEach(glossary::remove)
                        batch.values.forEach { it.language = language.tag }
                        done.putAll(batch)
                        translation.updateProgress { it.copy(translated = done.size, retries = 0) }
                        _partialTranslations.update { it + (chapterId to done.toMap()) }
                    }
                }
                val alreadyDone = done.keys.toSet()
                times.reusedPages = alreadyDone.size
                var batch = mutableMapOf<String, PageTranslation>()
                var lastPage: PageTranslation? = null
                var beforeBatch: PageTranslation? = null
                for ((name, page) in recognized) {
                    translation.updateProgress { it.copy(toTranslate = it.toTranslate + 1) }
                    val previous = lastPage
                    lastPage = page
                    if (name in alreadyDone) continue
                    if (batch.isEmpty()) beforeBatch = previous
                    batch[name] = page
                    if (batch.size == BATCH_SIZE) {
                        val full = batch
                        val before = beforeBatch
                        launch { translateBatch(full, before) }
                        batch = mutableMapOf()
                    }
                }
                if (batch.isNotEmpty()) {
                    val before = beforeBatch
                    launch { translateBatch(batch, before) }
                }
                ocr.await()
            }

            mangaDir.createFile(chapterFileName)!!.openOutputStream().use {
                it.write(Json.encodeToString(pages).toByteArray())
            }
            provider.saveGlossary(mangaDir, language, glossary)
            if (readWords.isNotEmpty()) {
                // Words read again move to the end, so a full list drops those not read for longest
                readWords.forEach { seenWords[it] = seenWords.remove(it) ?: chapterFileName }
                seenWords.keys.take(max(0, seenWords.size - MAX_SEEN_WORDS)).forEach(seenWords::remove)
                provider.saveSeenWords(mangaDir, seenWords)
            }
            clearChapterCache(chapterId)
            translation.progress = null
            stepTimes[chapterId] = buildString {
                appendLine(
                    context.stringResource(
                        WTMR.strings.translation_times,
                        translatedWith,
                        times.start.elapsedNow().inWholeMilliseconds.seconds(),
                        times.read.get().seconds(),
                        times.decode.get().seconds(),
                        times.ocr.get().seconds(),
                        times.detect.get().seconds(),
                        times.bubbles.get().seconds(),
                        times.ocrEngine,
                        times.reread.get().seconds(),
                    ),
                )
                times.bubbleShaper?.let { model ->
                    appendLine(
                        context.stringResource(
                            WTMR.strings.translation_times_bubble_fill,
                            model,
                            times.shapes.get().seconds(),
                        ),
                    )
                }
                if (times.readingReused) {
                    appendLine(context.stringResource(WTMR.strings.translation_times_reused_reading))
                }
                if (times.reusedPages > 0) {
                    appendLine(context.stringResource(WTMR.strings.translation_times_reused_pages, times.reusedPages))
                }
                if (times.correct.hasBatches) {
                    appendLine(
                        context.stringResource(
                            WTMR.strings.translation_times_corrected,
                            times.correct.elapsed.inWholeMilliseconds.seconds(),
                            times.corrected.get(),
                            times.correctable.get(),
                            times.correct.total.inWholeMilliseconds.seconds(),
                            times.reviewer,
                        ),
                    )
                }
                if (times.correctFallbacks.get() > 0) {
                    appendLine(
                        context.stringResource(
                            WTMR.strings.translation_times_correct_fallback,
                            times.correctFallbacks.get(),
                            REVIEW_FALLBACK_MODEL,
                        ),
                    )
                }
                times.correctError?.let { error ->
                    appendLine(
                        context.stringResource(
                            WTMR.strings.translation_times_correct_failed,
                            times.correctFailed.get(),
                            times.correctBatches.get(),
                            error,
                            times.reviewer,
                        ),
                    )
                }
                if (times.translate.hasBatches) {
                    appendLine(
                        context.stringResource(
                            WTMR.strings.translation_times_batches,
                            times.translate.elapsed.inWholeMilliseconds.seconds(),
                            times.translate.total.inWholeMilliseconds.seconds(),
                        ),
                    )
                    append(context.stringResource(WTMR.strings.translation_times_overlap))
                }
            }.trimEnd()
            translation.status = Translation.State.TRANSLATED
            notifier.onTranslated(translation)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            val error = if (e is PageTranslator.QuotaExceededException) {
                context.stringResource(WTMR.strings.translation_error_quota, e.service)
            } else {
                e.message ?: e.toString()
            }
            translation.error = error
            translation.progress = null
            translation.status = Translation.State.ERROR
            notifier.onFailed(translation, error)
            val message = context.stringResource(WTMR.strings.translation_failed, translation.chapter.name, error)
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
        }
    }

    /**
     * Returns the names and terms of the series titled [title] to start its glossary with: its characters from
     * AniList or MyAnimeList, and what a language model knows of it, the [translator] if it is one or else Gemini if it has a key.
     */
    private suspend fun lookUpGlossary(
        title: String,
        translator: PageTranslator,
        source: SourceLanguage,
    ): Map<String, String> = coroutineScope {
        val model = translator as? LanguageModelTranslator ?: gemini(source)
        val terms = async { model?.let { lookUp { it.seriesTerms(title) } }.orEmpty() }
        when (source) {
            SourceLanguage.ENGLISH -> {
                val characters = async { lookUp { characterLookup.characterNames(title) }.orEmpty() }
                startingGlossary(characters.await(), terms.await(), spelling::isWord)
            }
            SourceLanguage.JAPANESE -> {
                val characters = async { lookUp { characterLookup.japaneseNames(title) }.orEmpty() }
                characters.await() + terms.await().filterKeys { term -> term.any(Char::isCjk) }
            }
        }
    }

    // A glossary only helps, so a failed lookup leaves it to grow as before
    private suspend fun <T> lookUp(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Series lookup failed" }
        null
    }

    private fun gemini(source: SourceLanguage): GeminiTranslator? {
        val apiKey = ApiKeyCipher.decrypt(translationPreferences.apiKey(TranslationService.GEMINI).get())
        val model = translationPreferences.model(TranslationService.GEMINI).get()
        val language = translationPreferences.targetLanguage.get()
        return if (apiKey.isBlank() || model.isBlank()) null else GeminiTranslator(apiKey, model, language, source)
    }

    /**
     * Returns the models that review the text OCR read in [source], each tried when the one before is overloaded or
     * out of quota. For Gemini, the chosen one, then [REVIEW_FALLBACK_MODEL], which answered in seconds while larger models
     * were overloaded; a failed review only leaves OCR's text, so the last one waits less on an overloaded server than
     * translation does. For Groq, its chosen model.
     */
    private fun reviewers(source: SourceLanguage): List<LanguageModelTranslator> {
        val service = reviewService()
        val apiKey = ApiKeyCipher.decrypt(translationPreferences.apiKey(service).get())
        val model = translationPreferences.model(service).get()
        val language = translationPreferences.targetLanguage.get()
        if (apiKey.isBlank() || model.isBlank()) return emptyList()
        if (service == TranslationService.GROQ) {
            return listOf(OpenAiCompatibleTranslator(service.baseUrl!!, apiKey, model, language, source))
        }
        val models = listOf(model, REVIEW_FALLBACK_MODEL).distinct()
        return models.mapIndexed { i, it ->
            GeminiTranslator(
                apiKey,
                it,
                language,
                source,
                if (i == models.lastIndex) REVIEW_RETRY_DELAYS else emptyList(),
            )
        }
    }

    private fun reviewService() = translationPreferences.reviewService.get()
        .takeIf { it == TranslationService.GROQ } ?: TranslationService.GEMINI

    /** The service and model that review the text, as the chapter menu shows them. */
    private fun reviewerName(withImages: Boolean): String {
        val service = reviewService()
        val name = (if (service == TranslationService.GROQ) "Groq" else "Gemini") +
            " (${translationPreferences.model(service).get()})"
        return if (withImages) name else context.stringResource(WTMR.strings.translation_reviewer_text_only, name)
    }

    private fun createTranslator(source: SourceLanguage): PageTranslator {
        val prefs = translationPreferences
        val service = prefs.service.get()
        val apiKey = ApiKeyCipher.decrypt(prefs.apiKey(service).get())
        val model = prefs.model(service).get()
        val customBaseUrl = prefs.customBaseUrl.get()
        if (service == TranslationService.CUSTOM && customBaseUrl.isBlank()) {
            throw IOException(context.stringResource(WTMR.strings.translation_error_no_base_url))
        }
        if (service.needsApiKey && apiKey.isBlank()) {
            throw IOException(context.stringResource(WTMR.strings.translation_error_no_api_key))
        }
        if (service.hasModels && model.isBlank()) {
            throw IOException(context.stringResource(WTMR.strings.translation_error_no_model))
        }
        val language = prefs.targetLanguage.get()
        if (OfflineTranslator.mlKitLanguage(language) == source.mlKitCode) {
            throw IOException(context.stringResource(WTMR.strings.translation_error_same_language))
        }
        return PageTranslator.create(service, apiKey, model, customBaseUrl, language, source)
    }

    /**
     * Returns the text blocks of each page that has any, keyed by the page's file name, passing each such page to
     * [onPage] as soon as it is read, with the blocks' text passed through [fixText]. Puts a small image of each such
     * page in [images] when given. With [isMisread], ML Kit reads the pages and [paddleOcr] only the bubbles whose text
     * it takes for misread.
     */
    private suspend fun recognizeChapter(
        chapterPages: ChapterPages,
        translation: Translation,
        images: MutableMap<String, ByteArray>?,
        detector: TextFinder?,
        paddleOcr: PaddleOcr?,
        isMisread: ((String) -> Boolean)?,
        baberu: BaberuOcr?,
        bubbleReader: BubbleReader?,
        digitReader: PaddleOcr?,
        shaper: BubbleShaper?,
        fixText: (String) -> String,
        times: Times,
        joinsSeams: Boolean,
        onPage: suspend (String, PageTranslation) -> Unit,
    ): Map<String, PageTranslation> {
        val pages = mutableMapOf<String, PageTranslation>()
        val paddleReadsBoxes = paddleOcr != null && isMisread == null && detector != null
        // A strip piece with text at its bottom waits for the next one, which may go on with that text
        var above: StripPiece? = null
        chapterPages.forEach { index, count, fileName, openStream ->
            currentCoroutineContext().ensureActive()
            translation.updateProgress { it.copy(page = index, pages = count) }
            val decodeStart = TimeSource.Monotonic.markNow()
            var piece: StripPiece? = null
            val bitmap = decodePage(openStream)
            times.decode.addAndGet(decodeStart.elapsedNow().inWholeMilliseconds)
            try {
                val (ocr, textBoxes) = coroutineScope {
                    // The detector reads the page while OCR does
                    val detection = detector?.let {
                        async(Dispatchers.Default) {
                            val detectStart = TimeSource.Monotonic.markNow()
                            it.detect(bitmap).also {
                                times.detect.addAndGet(detectStart.elapsedNow().inWholeMilliseconds)
                            }
                        }
                    }
                    val ocrStart = TimeSource.Monotonic.markNow()
                    val ocr = try {
                        when {
                            // They read the detector's boxes once they are found
                            bubbleReader != null || paddleReadsBoxes -> emptyList<Word>() to 1f
                            paddleOcr != null && isMisread == null -> paddleOcr.read(bitmap) to 1f
                            else -> readWithMlKit(bitmap)
                        }
                    } finally {
                        times.ocr.addAndGet(ocrStart.elapsedNow().inWholeMilliseconds)
                    }
                    ocr to detection?.await()
                }
                val bubblesStart = TimeSource.Monotonic.markNow()
                val pixels = bitmap.lightPixels()
                times.bubbles.addAndGet(bubblesStart.elapsedNow().inWholeMilliseconds)
                val (pageWords, ocrScale) = ocr
                val boxesStart = TimeSource.Monotonic.markNow()
                val wordsInBoxes = when {
                    paddleOcr == null || textBoxes == null -> pageWords
                    isMisread != null -> withMisreadBoxes(bitmap, textBoxes, pageWords, paddleOcr, isMisread)
                    else -> readBoxes(bitmap, textBoxes, paddleOcr)
                }
                val boxesMs = boxesStart.elapsedNow().inWholeMilliseconds
                times.ocr.addAndGet(boxesMs)
                if (isMisread != null) times.reread.addAndGet(boxesMs)
                var words = if (bubbleReader != null) {
                    val readerStart = TimeSource.Monotonic.markNow()
                    outermostBoxes(textBoxes.orEmpty())
                        .mapIndexedNotNull { line, box ->
                            readBox(bitmap, box, bubbleReader, digitReader, line, times)
                                ?.takeIf { !box.mayBeSoundEffect || isSpeechOverArt(it.text) }
                        }
                        .also { times.ocr.addAndGet(readerStart.elapsedNow().inWholeMilliseconds) }
                } else {
                    val stackedStart = TimeSource.Monotonic.markNow()
                    val withStacked = textBoxes?.let { withStackedText(bitmap, it, wordsInBoxes, pixels, paddleOcr) }
                    val stackedMs = stackedStart.elapsedNow().inWholeMilliseconds
                    times.ocr.addAndGet(stackedMs)
                    times.reread.addAndGet(stackedMs)
                    withStacked ?: wordsInBoxes
                }
                textBoxes?.takeIf { bubbleReader == null }?.let { boxesWithoutWords(it, words) }?.forEach { box ->
                    val rereadStart = TimeSource.Monotonic.markNow()
                    val firstLine = (words.maxOfOrNull { it.line } ?: -1) + 1
                    words = words + if (paddleOcr != null) {
                        readBox(bitmap, box, paddleOcr, firstLine)
                    } else {
                        readBox(bitmap, box, ocrScale, firstLine)
                    }
                    val boxMs = rereadStart.elapsedNow().inWholeMilliseconds
                    times.ocr.addAndGet(boxMs)
                    times.reread.addAndGet(boxMs)
                }
                val groupStart = TimeSource.Monotonic.markNow()
                var rereadMs = 0L
                val page = toPageTranslation(words, bitmap.width, bitmap.height, pixels, textBoxes)
                val found = page.blocks
                page.blocks = found
                    .inBubbles(bitmap, pixels, words, textBoxes, shaper, times)
                    .inReadingOrder(translation.isRightToLeft())
                    .withOverlapsJoined()
                    .let { blocks ->
                        if (baberu == null || textBoxes == null) return@let blocks
                        val rereadStart = TimeSource.Monotonic.markNow()
                        rereadWithBaberu(bitmap, blocks, textBoxes, baberu)
                            .also { rereadMs = rereadStart.elapsedNow().inWholeMilliseconds }
                    }
                    .mapTo(mutableListOf()) { block ->
                        block.withBackground(bitmap)
                            .withToneBubble(bitmap, found)
                            .let { it.copy(text = fixText(it.text)) }
                    }
                // Baberu's rereading counts as OCR rather than finding bubbles
                times.ocr.addAndGet(rereadMs)
                times.bubbles.addAndGet(groupStart.elapsedNow().inWholeMilliseconds - rereadMs)
                if (page.blocks.isNotEmpty()) {
                    pages[fileName] = page
                    images?.put(fileName, bitmap.toSmallJpeg())
                }
                val stripPiece = page.takeIf {
                    joinsSeams && it.blocks.isNotEmpty() && isStripPiece(bitmap.width, bitmap.height)
                }
                if (stripPiece != null) {
                    above?.takeIf { it.width == bitmap.width }?.let { upper ->
                        val seamStart = TimeSource.Monotonic.markNow()
                        joinSeam(upper, stripPiece, bitmap, ocrScale, paddleOcr, fixText)
                        times.ocr.addAndGet(seamStart.elapsedNow().inWholeMilliseconds)
                    }
                    piece = StripPiece.of(fileName, stripPiece, bitmap)
                }
            } finally {
                bitmap.recycle()
            }
            above?.let { onPage(it.name, it.page) }
            above?.band?.recycle()
            above = piece
            if (piece == null) pages[fileName]?.let { onPage(fileName, it) }
            translation.updateProgress { it.copy(page = index + 1, pages = count) }
        }
        above?.let { onPage(it.name, it.page) }
        above?.band?.recycle()
        return pages
    }

    /** The bottom of a strip piece whose [page] has text near its bottom edge, from [bandTop] down, kept as [band]. */
    private class StripPiece(
        val name: String,
        val page: PageTranslation,
        val width: Int,
        val height: Int,
        val band: Bitmap,
        val bandTop: Int,
    ) {
        companion object {
            fun of(name: String, page: PageTranslation, bitmap: Bitmap): StripPiece? {
                val near = blocksNearBottom(page).takeIf { it.isNotEmpty() } ?: return null
                val top = near.minOf { it.y - it.symHeight }.toInt().coerceIn(0, bitmap.height - 1)
                val band = Bitmap.createBitmap(bitmap, 0, top, bitmap.width, bitmap.height - top)
                return StripPiece(name, page, bitmap.width, bitmap.height, band, top)
            }
        }
    }

    /**
     * Reads each text cut by the edge between [above] and [below], the piece after it, from both pieces put back
     * together, and keeps it whole in its block above, with the block below as its [TranslationBlock.continuation]. The
     * text both blocks were read as stays when reading it whole finds fewer English words.
     */
    private fun joinSeam(
        above: StripPiece,
        below: PageTranslation,
        belowBitmap: Bitmap,
        ocrScale: Float,
        paddleOcr: PaddleOcr?,
        fixText: (String) -> String,
    ) {
        blocksAcrossSeam(above.page, below).forEach { (upper, lower) ->
            val margin = max(upper.symHeight, lower.symHeight)
            val left = (min(upper.x, lower.x) - margin).toInt().coerceIn(0, above.width - 1)
            val right = ceil(max(upper.x + upper.width, lower.x + lower.width) + margin).toInt()
                .coerceIn(left + 1, above.width)
            val top = (upper.y - margin).toInt().coerceIn(above.bandTop, above.height - 1)
            val bottom = ceil(lower.y + lower.height + margin).toInt().coerceIn(1, belowBitmap.height)
            val upperHeight = above.height - top
            val seam = createBitmap(right - left, upperHeight + bottom)
            val words = try {
                Canvas(seam).apply {
                    drawBitmap(
                        above.band,
                        Rect(left, top - above.bandTop, right, above.height - above.bandTop),
                        Rect(0, 0, right - left, upperHeight),
                        null,
                    )
                    drawBitmap(
                        belowBitmap,
                        Rect(left, 0, right, bottom),
                        Rect(0, upperHeight, right - left, upperHeight + bottom),
                        null,
                    )
                }
                if (paddleOcr != null) {
                    paddleOcr.read(seam, 0)
                } else {
                    readCrop(seam, Rect(0, 0, seam.width, seam.height), ocrScale, 1f, 0)
                }
            } finally {
                seam.recycle()
            }
            val pieces = upper.text + "\n" + lower.text
            val read = fixText(joinedText(words)).takeIf { englishScore(it) >= englishScore(pieces) }
            val textLeft = min(upper.x, lower.x)
            val textRight = max(upper.x + upper.width, lower.x + lower.width)
            val joined = upper.paintedToEdge(above.height.toFloat(), textLeft, textRight).apply {
                text = read ?: pieces
                shareAbove = read?.let { letterShareAbove(words, upperHeight.toFloat()) }
                    ?: letterShare(upper.text, lower.text)
            }
            val rest = lower.paintedToEdge(0f, textLeft, textRight).apply { continuesAbove = true }
            joined.continuation = rest
            above.page.blocks[above.page.blocks.indexOfFirst { it === upper }] = joined
            below.blocks[below.blocks.indexOfFirst { it === lower }] = rest
        }
    }

    private fun englishScore(text: String): Int = text.split(WHITESPACE).sumOf { word ->
        val letters = word.filter(Char::isLetter)
        (if (spelling.isWord(letters)) letters.length * ENGLISH_LETTER_WEIGHT else 0) + word.length
    }

    /** Returns these pages without blocks that go on from the piece above, as the block above holds their text. */
    private fun Map<String, PageTranslation>.withoutContinuations(): Map<String, PageTranslation> =
        mapValues { (_, page) ->
            if (page.blocks.none { it.continuesAbove }) {
                page
            } else {
                page.copy(blocks = page.blocks.filterNot { it.continuesAbove }.toMutableList())
            }
        }

    /** Drops from [pages] the blocks a translator dropped from these copies of them, as watermarks. */
    private fun Map<String, PageTranslation>.keepDroppedBlocksOutOf(pages: Map<String, PageTranslation>) {
        forEach { (name, copy) ->
            val page = pages.getValue(name)
            if (copy === page) return@forEach
            page.blocks.retainAll { block -> block.continuesAbove || copy.blocks.any { it === block } }
        }
    }

    /** Returns the words ML Kit reads on [page], at its coordinates, and how much the page was enlarged for it. */
    private fun readWithMlKit(page: Bitmap): Pair<List<Word>, Float> {
        val ocrScale = page.ocrScale()
        val ocrBitmap = if (ocrScale > 1f) {
            page.scale((page.width * ocrScale).toInt(), (page.height * ocrScale).toInt())
        } else {
            page
        }
        val blocks = try {
            textRecognizer.recognize(InputImage.fromBitmap(ocrBitmap, 0)).textBlocks
        } finally {
            if (ocrBitmap !== page) ocrBitmap.recycle()
        }
            // Single letters are kept: an "I" alone on its line would stay in English beside the translation
            .filter { it.boundingBox != null && it.text.isNotBlank() }
        return wordsOf(blocks, ocrScale) to ocrScale
    }

    /**
     * Milliseconds a chapter spent on each step, shown in its menu to see which step to speed up. Batches run in
     * parallel with each other and with reading, so the steps add up to more than the whole.
     */
    private class Times {
        val start = TimeSource.Monotonic.markNow()
        val read = AtomicLong()
        val decode = AtomicLong()
        val ocr = AtomicLong()

        /** The part of [ocr] spent reading again the detector's boxes that the page's reading missed or read badly. */
        val reread = AtomicLong()
        val bubbles = AtomicLong()
        val detect = AtomicLong()

        /** The part of [bubbles] spent by [bubbleShaper] outlining them. */
        val shapes = AtomicLong()
        val translate = BatchTimes(start)
        val correct = BatchTimes(start)
        val corrected = AtomicInteger()
        val correctable = AtomicInteger()
        val correctBatches = AtomicInteger()
        val correctFailed = AtomicInteger()
        val correctFallbacks = AtomicInteger()

        @Volatile
        var correctError: String? = null

        @Volatile
        var correctUnavailable = false

        @Volatile
        var reviewer = "-"

        @Volatile
        var ocrEngine = "-"

        /** The model that outlined the bubbles, or null when the app did. */
        @Volatile
        var bubbleShaper: String? = null

        @Volatile
        var readingReused = false

        @Volatile
        var reusedPages = 0

        fun copyReadingFrom(other: Times) {
            read.set(other.read.get())
            decode.set(other.decode.get())
            ocr.set(other.ocr.get())
            reread.set(other.reread.get())
            bubbles.set(other.bubbles.get())
            detect.set(other.detect.get())
            shapes.set(other.shapes.get())
            bubbleShaper = other.bubbleShaper
            ocrEngine = other.ocrEngine
        }
    }

    private class BatchTimes(private val origin: TimeSource.Monotonic.ValueTimeMark) {
        private var first = Duration.INFINITE
        private var last = Duration.ZERO
        var total = Duration.ZERO
            private set

        val hasBatches: Boolean get() = first.isFinite()
        val elapsed: Duration get() = last - first

        suspend fun <T> measure(block: suspend () -> T): T {
            val start = origin.elapsedNow()
            val result = block()
            record(start, origin.elapsedNow())
            return result
        }

        @Synchronized
        private fun record(start: Duration, end: Duration) {
            first = minOf(first, start)
            last = maxOf(last, end)
            total += end - start
        }
    }

    /**
     * Replaces the text of the blocks of [pages] with how the first of [correctors] that answers reads it on their
     * [images], where that is the same text with OCR's mistakes fixed. The text OCR read stays if they all fail, as it
     * is only a correction.
     */
    private suspend fun correctText(
        correctors: List<LanguageModelTranslator>,
        pages: Map<String, PageTranslation>,
        series: String,
        images: Map<String, ByteArray>,
        times: Times,
    ) {
        times.correctBatches.incrementAndGet()
        // An overloaded server or a used up quota fails the next batches too, after the same wait
        if (times.correctUnavailable) {
            times.correctFailed.incrementAndGet()
            return
        }
        // Text joined across a strip's page edge isn't all on one page image, so the model would cut it
        val corrected = pages.mapValues { (_, page) ->
            page.copy(blocks = page.blocks.filterNot { it.isAcrossSeam() }.toMutableList())
        }
        var corrections = emptyMap<String, Map<Int, String>>()
        for ((i, corrector) in correctors.withIndex()) {
            try {
                corrections = corrector.correctText(corrected, series, images) {}
                if (i > 0) times.correctFallbacks.incrementAndGet()
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val isUnavailable = e is PageTranslator.QuotaExceededException ||
                    (e as? PageTranslator.ApiException)?.status in 500..599
                if (isUnavailable && i < correctors.lastIndex) continue
                logcat(LogPriority.WARN, e) { "Text correction failed" }
                times.correctFailed.incrementAndGet()
                times.correctError = e.message ?: e.toString()
                if (isUnavailable) times.correctUnavailable = true
                break
            }
        }
        pages.forEach { (name, page) ->
            val fixed = corrections[name].orEmpty()
            times.correctable.addAndGet(page.blocks.size)
            page.blocks = page.blocks.mapTo(mutableListOf()) { block ->
                if (block.isAcrossSeam()) return@mapTo block
                val text = correctionOf(block.text, fixed.values, sawPage = images.isNotEmpty())
                    ?.takeIf { it.joinLines() != block.text.joinLines() }
                    ?: return@mapTo block
                times.corrected.incrementAndGet()
                block.copy(text = text)
            }
        }
    }

    private fun TranslationBlock.isAcrossSeam() = continuation != null || continuesAbove

    /** Whether the reader shows [Translation.manga] right to left, as manga, so its bubbles are read that way too. */
    private fun Translation.isRightToLeft(): Boolean {
        val mode = ReadingMode.fromPreference(manga.readingMode.toInt()).takeUnless { it == ReadingMode.DEFAULT }
            ?: ReadingMode.fromPreference(readerPreferences.defaultReadingMode.get())
        return mode == ReadingMode.RIGHT_TO_LEFT
    }

    private fun Long.seconds() = this / 1000f

    private var detector: BubbleDetector? = null

    private var paddleOcr: PaddleOcr? = null

    private var baberuOcr: BaberuOcr? = null

    private var charspotOcr: CharspotOcr? = null

    private var hayaiOcr: HayaiOcr? = null

    private var ogkalu: OgkaluDetector? = null
    private var animeText: AnimeTextDetector? = null

    private var mangaDigitReader: PaddleOcr? = null

    private val bubbleShapers = ConcurrentHashMap<BubbleFill, BubbleShaper>()

    private val spelling by lazy { OcrSpelling.load(context) }

    private fun isGlossaryTerm(term: String) = isGlossaryTerm(term, spelling::isWord)

    private val characterLookup by lazy { CharacterLookup(OkHttpClient.Builder().callTimeout(LOOKUP_TIMEOUT).build()) }

    private val lookedUpSeries = ConcurrentHashMap.newKeySet<Pair<Long, SourceLanguage>>()

    /**
     * Returns PP-OCRv6 when it is chosen to read the pages, alone or after ML Kit, loading it the first time, which downloads its models. When
     * it can't be loaded, as without a connection, says why and returns null, so ML Kit reads the chapter.
     */
    private suspend fun paddleOcr(translation: Translation): PaddleOcr? {
        val engine = translationPreferences.ocrEngine.get()
        if (engine != OcrEngine.PP_OCR && engine != OcrEngine.ML_KIT_PP_OCR) return null
        paddleOcr?.let { return it }
        if (!PaddleOcr.isDownloaded(context)) {
            val message = context.stringResource(WTMR.strings.translation_pp_ocr_downloading)
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
        }
        return try {
            translation.downloading(WTMR.strings.ocr_engine_pp_ocr) { listener ->
                PaddleOcr.load(context, PaddleModels.SMALL, listener)
            }.also { paddleOcr = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            val message = context.stringResource(WTMR.strings.translation_ocr_unavailable, e.message ?: e.toString())
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
            null
        }
    }

    /**
     * Returns Baberu when it is chosen to read the bubbles, loading it the first time, which downloads its models. When
     * it can't be loaded, as without a connection, says why and returns null, so ML Kit's reading stays.
     */
    private suspend fun baberuOcr(translation: Translation): BaberuOcr? {
        if (translationPreferences.ocrEngine.get() != OcrEngine.BABERU) return null
        baberuOcr?.let { return it }
        if (!BaberuOcr.isDownloaded(context)) {
            val message = context.stringResource(WTMR.strings.translation_baberu_downloading)
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
        }
        return try {
            translation.downloading(WTMR.strings.translation_model_baberu) { listener ->
                BaberuOcr.load(context, listener)
            }.also { baberuOcr = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            val message = context.stringResource(WTMR.strings.translation_baberu_unavailable, e.message ?: e.toString())
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
            null
        }
    }

    /**
     * Returns the model chosen to read the bubbles, manga-ocr-charspot or Hayai, loading it the first time, which
     * downloads it. When it can't be loaded, as without a connection, says why and returns null, so ML Kit reads the
     * chapter.
     */
    private suspend fun bubbleReader(
        translation: Translation,
    ): BubbleReader? = when (translationPreferences.ocrEngine.get()) {
        OcrEngine.CHARSPOT -> {
            val charspot = charspotOcr ?: loadBubbleReader(
                isDownloaded = CharspotOcr.isDownloaded(context),
                downloading = WTMR.strings.translation_charspot_downloading,
                unavailable = WTMR.strings.translation_charspot_unavailable,
            ) {
                translation.downloading(WTMR.strings.translation_model_charspot) { listener ->
                    CharspotOcr.load(context, listener)
                }
            }?.also { charspotOcr = it }
            charspot?.also { models.markCharspotUsed() }
        }
        OcrEngine.HAYAI -> {
            val hayai = hayaiOcr ?: loadBubbleReader(
                isDownloaded = HayaiOcr.isDownloaded(context),
                downloading = WTMR.strings.translation_hayai_downloading,
                unavailable = WTMR.strings.translation_hayai_unavailable,
            ) {
                translation.downloading(WTMR.strings.translation_model_hayai) { listener ->
                    HayaiOcr.load(context, listener)
                }
            }?.also { hayaiOcr = it }
            hayai?.also { models.markHayaiUsed() }
        }
        else -> null
    }

    /**
     * Returns what [load] loads, first saying it is [downloading] when it is not on the device, or null after saying
     * why it is [unavailable].
     */
    private suspend fun <T : BubbleReader> loadBubbleReader(
        isDownloaded: Boolean,
        downloading: StringResource,
        unavailable: StringResource,
        load: suspend () -> T,
    ): T? {
        if (!isDownloaded) {
            val message = context.stringResource(downloading)
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
        }
        return try {
            load()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            val message = context.stringResource(unavailable, e.message ?: e.toString())
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
            null
        }
    }

    /**
     * Returns PP-OCRv6_manga to read numbers again on Japanese pages, loading it the first time, which downloads its
     * models. When it can't be loaded, says why and returns null, so charspot's numbers stay as read.
     */
    private suspend fun mangaDigitReader(translation: Translation): PaddleOcr? {
        mangaDigitReader?.let { return it }
        if (!PaddleOcr.isDownloaded(context, PaddleModels.MANGA)) {
            val message = context.stringResource(WTMR.strings.translation_manga_digits_downloading)
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
        }
        return try {
            translation.downloading(WTMR.strings.translation_model_manga_digits) { listener ->
                PaddleOcr.load(context, PaddleModels.MANGA, listener)
            }.also { mangaDigitReader = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            val message = context.stringResource(
                WTMR.strings.translation_manga_digits_unavailable,
                e.message ?: e.toString(),
            )
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
            null
        }
    }

    /**
     * Returns ogkalu's detector, loading it the first time, which downloads its model. When it can't be loaded, says
     * why and returns null, so the app's own detector finds the bubbles alone.
     */
    private suspend fun ogkaluDetector(translation: Translation): OgkaluDetector? {
        ogkalu?.let { return it }
        if (!OgkaluDetector.isDownloaded(context)) {
            val message = context.stringResource(WTMR.strings.translation_ogkalu_downloading)
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
        }
        return try {
            translation.downloading(WTMR.strings.translation_model_ogkalu) { listener ->
                OgkaluDetector.load(context, listener)
            }.also { ogkalu = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            val message = context.stringResource(
                WTMR.strings.translation_ogkalu_unavailable,
                e.message ?: e.toString(),
            )
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
            null
        }
    }

    /**
     * Returns the detector of lettering without a bubble, loading it the first time, which downloads its model. When it
     * can't be loaded, says why and returns null, so that lettering is left as drawn.
     */
    private suspend fun animeTextDetector(translation: Translation): AnimeTextDetector? {
        animeText?.let { return it }
        if (!AnimeTextDetector.isDownloaded(context)) {
            val message = context.stringResource(WTMR.strings.translation_anime_text_downloading)
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
        }
        return try {
            translation.downloading(WTMR.strings.translation_model_anime_text) { listener ->
                AnimeTextDetector.load(context, listener)
            }.also { animeText = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            val message = context.stringResource(
                WTMR.strings.translation_anime_text_unavailable,
                e.message ?: e.toString(),
            )
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
            null
        }
    }

    /**
     * Returns the model chosen to outline the bubbles, loading it the first time, which downloads it. When it can't be
     * loaded, says why and returns null, so the app finds their inside itself.
     */
    private suspend fun bubbleShaper(translation: Translation): BubbleShaper? {
        val fill = translationPreferences.bubbleFill.get()
        if (fill == BubbleFill.APP) return null
        bubbleShapers[fill]?.let { return it }
        val name = context.stringResource(fill.title())
        return try {
            translation.downloading(fill.title()) { listener ->
                when (fill) {
                    BubbleFill.APP -> error("The app needs no model")
                    BubbleFill.MANGALENS -> BubbleSegmenter.load(context, SegmentationModel.MANGALENS, listener)
                    BubbleFill.KITSUMED -> BubbleSegmenter.load(context, SegmentationModel.KITSUMED, listener)
                    BubbleFill.MOBILE_SAM -> MobileSam.load(context, listener)
                }
            }.also { bubbleShapers[fill] = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            val message = context.stringResource(
                WTMR.strings.translation_bubble_fill_unavailable,
                name,
                e.message ?: e.toString(),
            )
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
            null
        }
    }

    /**
     * Returns what [load] loads, showing in [this] translation's progress how much of the model named [model] has
     * arrived while it downloads.
     */
    private suspend fun <T> Translation.downloading(model: StringResource, load: suspend (DownloadListener) -> T): T {
        val name = context.stringResource(model)
        try {
            return load { bytes, size ->
                updateProgress { it.copy(download = Translation.ModelDownload(name, bytes, size)) }
            }
        } finally {
            if (progress?.download != null) updateProgress { it.copy(download = null) }
        }
    }

    /**
     * Returns the bubble detector when it is turned on, loading it the first time. When it can't be loaded, as without
     * a connection for the first download, says why and returns null, so the chapter is grouped without it.
     */
    private suspend fun bubbleDetector(): BubbleDetector? {
        if (translationPreferences.bubbleFinder.get() == BubbleFinder.OCR) return null
        detector?.let { return it }
        return try {
            BubbleDetector.load(context).also { detector = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            val message = context.stringResource(
                WTMR.strings.translation_detector_unavailable,
                e.message ?: e.toString(),
            )
            withContext(Dispatchers.Main) { context.toast(message, Toast.LENGTH_LONG) }
            null
        }
    }

    /**
     * Replaces the blocks OCR grouped on this page with the [texts] a model found on it, each placed in its speech
     * bubble.
     */
    private suspend fun PageTranslation.useText(
        chapterPages: ChapterPages,
        name: String,
        texts: List<FoundText>,
        shaper: BubbleShaper?,
        times: Times,
    ) {
        val bitmap = chapterPages.open(name) { decodePage(it) }
        try {
            val pixels = bitmap.lightPixels()
            val found = blocksOfFoundText(texts, words)
            blocks = found
                .inBubbles(bitmap, pixels, words, textBoxes = null, shaper, times)
                .withOverlapsJoined()
                .mapTo(mutableListOf()) { it.withBackground(bitmap).withToneBubble(bitmap, found) }
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Returns these blocks each placed in its speech bubble on [bitmap], which [shaper] outlines when given, or else
     * the light space around its text, checked against the detector's [textBoxes], tells.
     */
    private fun List<TranslationBlock>.inBubbles(
        bitmap: Bitmap,
        pixels: LightPixels,
        words: List<Word>,
        textBoxes: List<TextBox>?,
        shaper: BubbleShaper?,
        times: Times,
    ): List<TranslationBlock> {
        val placed = map { block ->
            val inBubble = block.inBubble(bitmap.width, bitmap.height, this, pixels, words)
                ?: block.grownIntoBubble(bitmap)
            textBoxes?.let { block.checkedByDetector(inBubble, it, pixels, bitmap.width, bitmap.height) } ?: inBubble
        }
        if (shaper == null) return placed
        val start = TimeSource.Monotonic.markNow()
        val shapes = shaper.shapes(bitmap, zip(placed, ::shapelessText))
        return mapIndexed { i, block ->
            shapes[i]?.let { block.inShape(it, placed[i], bitmap.width, bitmap.height, this, pixels, words) }
                ?: placed[i]
        }
            .also { times.shapes.addAndGet(start.elapsedNow().inWholeMilliseconds) }
    }

    /**
     * Returns how much to enlarge this page for OCR. ML Kit misses or misreads lettering under about 20 px tall, which
     * pages around 800 px wide have, so they are read at about twice the size. Spreads count as two pages, and long
     * strips are enlarged less to keep the bitmap's memory in bounds.
     */
    private fun Bitmap.ocrScale(): Float {
        val pageWidth = if (width > height) width / 2 else width
        val byWidth = OCR_PAGE_WIDTH.toFloat() / pageWidth
        val byMemory = sqrt(MAX_OCR_PIXELS.toFloat() / (width.toLong() * height))
        return min(min(byWidth, byMemory), MAX_OCR_SCALE).coerceAtLeast(1f)
    }

    /** Returns this page shrunk to a size the model reads the lettering at, without many image tokens. */
    private fun Bitmap.toSmallJpeg(): ByteArray {
        val scale = min(1f, MODEL_IMAGE_SIZE.toFloat() / max(width, height))
        val small = scale((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
        return ByteArrayOutputStream().use { out ->
            small.compress(Bitmap.CompressFormat.JPEG, MODEL_IMAGE_QUALITY, out)
            if (small !== this) small.recycle()
            out.toByteArray()
        }
    }

    // ML Kit decodes with Android's own decoders, which return nothing for formats like AVIF or JPEG XL on many
    // devices, so pages go through the reader's decoder instead
    private fun decodePage(openStream: () -> InputStream): Bitmap {
        val bitmap = openStream().use { input -> ImageDecoder.open(input).use { it.decodeToBitmap(null) } }
        if (bitmap.config == Bitmap.Config.ARGB_8888) return bitmap
        return bitmap.copy(Bitmap.Config.ARGB_8888, false).also { bitmap.recycle() }
    }

    /** Returns the pages of the chapter, from its download when it has one, otherwise from its source. */
    private suspend fun chapterPages(translation: Translation): ChapterPages {
        val chapter = translation.chapter
        val chapterDir = downloadProvider.findChapterDir(
            chapter.name,
            chapter.scanlator,
            chapter.url,
            translation.manga.title,
            translation.source,
        )
        return if (chapterDir != null) DownloadedPages(chapterDir) else OnlinePages(translation.source, chapter)
    }

    /** The page images of a chapter, each under the name its translation is saved under. */
    private interface ChapterPages {
        suspend fun forEach(
            block: suspend (index: Int, count: Int, name: String, openStream: () -> InputStream) -> Unit,
        )

        suspend fun <T> open(name: String, block: (() -> InputStream) -> T): T
    }

    private inner class DownloadedPages(private val chapterDir: UniFile) : ChapterPages {

        override suspend fun forEach(
            block: suspend (index: Int, count: Int, name: String, openStream: () -> InputStream) -> Unit,
        ) {
            if (chapterDir.isFile) {
                chapterDir.archiveReader(context).use { reader ->
                    val names = reader.useEntries { entries ->
                        entries
                            .filter { it.isFile && ImageUtil.isImage(it.name) { reader.getInputStream(it.name)!! } }
                            .map { it.name }
                            .sortedWith { n1, n2 -> n1.compareToCaseInsensitiveNaturalOrder(n2) }
                            .toList()
                    }
                    names.forEachIndexed { i, name -> block(i, names.size, name) { reader.getInputStream(name)!! } }
                }
            } else {
                val files = chapterDir.listFiles().orEmpty()
                    .filter { ImageUtil.isImage(it.name) }
                    .sortedWith { f1, f2 ->
                        f1.name.orEmpty().compareToCaseInsensitiveNaturalOrder(f2.name.orEmpty())
                    }
                files.forEachIndexed { i, file -> block(i, files.size, file.name!!) { file.openInputStream() } }
            }
        }

        override suspend fun <T> open(name: String, block: (() -> InputStream) -> T): T {
            if (chapterDir.isFile) {
                return chapterDir.archiveReader(context).use { reader -> block { reader.getInputStream(name)!! } }
            }
            val file = chapterDir.findFile(name) ?: throw IOException("Page $name not found")
            return block { file.openInputStream() }
        }
    }

    /**
     * The pages of a chapter that isn't downloaded, fetched through the cache the reader uses, so reading the chapter
     * while it is translated or after doesn't fetch them again.
     */
    private inner class OnlinePages(private val source: HttpSource, private val chapter: Chapter) : ChapterPages {

        private val pages = mutableMapOf<String, Page>()

        override suspend fun forEach(
            block: suspend (index: Int, count: Int, name: String, openStream: () -> InputStream) -> Unit,
        ) {
            val list = chapterCache.getPageList(chapter)
                ?: source.getPageList(chapter.toSChapter()).also { chapterCache.putPageList(chapter, it) }
            list.forEachIndexed { i, page -> pages[onlinePageName(i, list.size)] = page }
            coroutineScope {
                // The next page downloads while this one is read
                var next = list.firstOrNull()?.let { async { imageFile(it) } }
                list.forEachIndexed { i, page ->
                    val file = next!!.await()
                    next = list.getOrNull(i + 1)?.let { async { imageFile(it) } }
                    block(i, list.size, onlinePageName(i, list.size)) { file.inputStream() }
                }
            }
        }

        override suspend fun <T> open(name: String, block: (() -> InputStream) -> T): T {
            val file = imageFile(pages[name] ?: throw IOException("Page $name not found"))
            return block { file.inputStream() }
        }

        private suspend fun imageFile(page: Page): File {
            val imageUrl = page.imageUrl?.takeIf { it.isNotEmpty() }
                ?: source.getImageUrl(page).also { page.imageUrl = it }
            return chapterCache.getImageFile(imageUrl) ?: chapterCache.putImage(imageUrl, source.getImage(page))
        }
    }

    /**
     * Returns the words of [blocks] read on an image enlarged [scale] times from the page, and [scaleX] times across,
     * whose top left corner is at [left], [top] on the page, at the page's coordinates. Lines are numbered from
     * [firstLine].
     */
    private fun wordsOf(
        blocks: List<Text.TextBlock>,
        scale: Float,
        scaleX: Float = scale,
        left: Float = 0f,
        top: Float = 0f,
        firstLine: Int = 0,
    ): List<Word> {
        var lineNumber = firstLine
        return blocks.flatMap { block ->
            block.lines.flatMap { line ->
                val number = lineNumber++
                line.elements.mapNotNull { element ->
                    val letters = element.symbols.mapNotNull { symbol ->
                        val bounds = symbol.boundingBox ?: return@mapNotNull null
                        Letter(
                            text = symbol.text,
                            x = left + bounds.left / scaleX,
                            y = top + bounds.top / scale,
                            width = bounds.width() / scaleX,
                            height = bounds.height() / scale,
                        )
                    }
                    wordOf(letters, number, line.angle)
                }
            }
        }
    }

    /**
     * Reads the text in [box] of [page] on its own, more enlarged than the page was for OCR, on a white margin. ML Kit
     * can miss lettering squeezed into a narrow bubble, like a tall column of short words, while reading the whole page.
     * Such lettering is often condensed too, which ML Kit reads better stretched across, so the box is also read
     * stretched and the reading with more English is kept.
     */
    private fun readBox(page: Bitmap, box: TextBox, pageScale: Float, firstLine: Int): List<Word> {
        val crop = Rect(
            box.left.toInt().coerceIn(0, page.width - 1),
            box.top.toInt().coerceIn(0, page.height - 1),
            ceil(box.right).toInt().coerceIn(1, page.width),
            ceil(box.bottom).toInt().coerceIn(1, page.height),
        )
        if (crop.isEmpty) return emptyList()
        return listOf(1f, BOX_OCR_STRETCH)
            .map { stretch -> readCrop(page, crop, pageScale, stretch, firstLine) }
            .maxBy { words ->
                words.sumOf { it.englishLetters() } * ENGLISH_LETTER_WEIGHT +
                    words.sumOf { it.text.length }
            }
    }

    /**
     * Returns [blocks] with the text of each one alone in a box of [boxes] read again by [baberu], where its reading is
     * the same text as OCR's with mistakes fixed. Otherwise, as when it answers in Japanese, OCR's text stays.
     */
    private fun rereadWithBaberu(
        page: Bitmap,
        blocks: List<TranslationBlock>,
        boxes: List<TextBox>,
        baberu: BaberuOcr,
    ): List<TranslationBlock> {
        val reread = boxesToReread(blocks, boxes)
        return blocks.mapIndexed { i, block ->
            val box = reread[i] ?: return@mapIndexed block
            val text = readAround(page, box) { baberu.read(it) }
            if (isCorrectionOf(block.text, text)) block.copy(text = text) else block
        }
    }

    /**
     * Returns the word [reader] reads in [box], on line [line], or null when it reads no text there. A number in it is
     * read again by [digitReader], whose digits it takes where the reader lost some.
     */
    private fun readBox(
        page: Bitmap,
        box: TextBox,
        reader: BubbleReader,
        digitReader: PaddleOcr?,
        line: Int,
        times: Times,
    ): Word? {
        val reading = readAround(page, box) { reader.read(it) }
        if (reading.text.isBlank() || reading.isArtwork(box)) return null
        val text = if (digitReader != null && reading.text.any { it in '0'..'9' }) {
            val rereadStart = TimeSource.Monotonic.markNow()
            val other = readAround(page, box) { readingOrderText(digitReader.read(it)) }
            times.reread.addAndGet(rereadStart.elapsedNow().inWholeMilliseconds)
            withDigitsFrom(reading.text, other)
        } else {
            reading.text
        }
        return Word(
            text = text,
            x = box.left,
            y = box.top,
            width = box.right - box.left,
            height = box.bottom - box.top,
            letterHeight = reading.letterSize,
            line = line,
            angle = 0f,
        )
    }

    /** Returns what [read] finds in [box] cropped out of [page] with a little room around it. */
    private fun <T> readAround(page: Bitmap, box: TextBox, read: (Bitmap) -> T): T {
        val left = (box.left - REREAD_MARGIN).toInt().coerceIn(0, page.width - 1)
        val top = (box.top - REREAD_MARGIN).toInt().coerceIn(0, page.height - 1)
        val right = ceil(box.right + REREAD_MARGIN).toInt().coerceIn(left + 1, page.width)
        val bottom = ceil(box.bottom + REREAD_MARGIN).toInt().coerceIn(top + 1, page.height)
        val crop = Bitmap.createBitmap(page, left, top, right - left, bottom - top)
        return try {
            read(crop)
        } finally {
            if (crop !== page) crop.recycle()
        }
    }

    /**
     * Returns [words] with the text of each of [boxes] that is stacked a letter per line read again from its letters
     * set side by side, where that reads at least as many letters as OCR found in the box.
     */
    private fun withStackedText(
        page: Bitmap,
        boxes: List<TextBox>,
        words: List<Word>,
        pixels: LightPixels,
        paddleOcr: PaddleOcr?,
    ): List<Word> {
        var result = words
        boxes.forEach { box ->
            val letters = stackedLetters(box, pixels) ?: return@forEach
            val firstLine = (result.maxOfOrNull { it.line } ?: -1) + 1
            val stacked = readStacked(page, letters, paddleOcr, firstLine) ?: return@forEach
            val inBox = result.filter { word ->
                (word.x + word.width / 2) in box.left..box.right && (word.y + word.height / 2) in box.top..box.bottom
            }
            // Upright OCR can at best read a stack's letters one by one, and a column read sideways is no reading
            val read = inBox.filter { abs(it.angle) < MAX_STACKED_WORD_ANGLE }.sumOf { it.text.count(Char::isLetter) }
            if (stacked.text.count(Char::isLetter) >= read) {
                result = result - inBox.toSet() + stacked
            }
        }
        return result
    }

    /** Reads [letters] of [page] stacked a letter per line, set side by side on a line of their own. */
    private fun readStacked(page: Bitmap, letters: List<Area>, paddleOcr: PaddleOcr?, line: Int): Word? {
        val letterHeight = letters.map { it.height }.median() ?: return null
        val scale = (STACKED_LETTER_HEIGHT / letterHeight).coerceIn(1f, MAX_STACKED_SCALE)
        val margin = (letterHeight * scale * STACKED_MARGIN).toInt()
        val gaps = letters.indices.drop(1).map { i ->
            letterHeight * scale * if (stackedWordBreakBefore(letters, i)) STACKED_WORD_GAP else STACKED_LETTER_GAP
        }
        val width = (letters.sumOf { it.width.toDouble() * scale } + gaps.sum()).toInt() + 2 * margin
        val height = ceil(letters.maxOf { it.height } * scale).toInt() + 2 * margin
        val image = createBitmap(width, height)
        val text = try {
            Canvas(image).apply {
                drawColor(Color.WHITE)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                var x = margin.toFloat()
                letters.forEachIndexed { i, letter ->
                    if (i > 0) x += gaps[i - 1]
                    val source = Rect(
                        letter.x.toInt(),
                        letter.y.toInt(),
                        ceil(letter.x + letter.width).toInt(),
                        ceil(letter.y + letter.height).toInt(),
                    )
                    // On a common baseline, so a period stays low and reads as one
                    val bottom = (height - margin).toFloat()
                    drawBitmap(
                        page,
                        source,
                        RectF(x, bottom - letter.height * scale, x + letter.width * scale, bottom),
                        paint,
                    )
                    x += letter.width * scale
                }
            }
            if (paddleOcr != null) {
                paddleOcr.read(image).sortedBy { it.x }.joinToString(" ") { it.text }
            } else {
                textRecognizer.recognize(InputImage.fromBitmap(image, 0)).text.joinLines()
            }
        } finally {
            image.recycle()
        }
        if (text.count(Char::isLetter) < MIN_STACKED_LETTERS) return null
        val left = letters.minOf { it.x }
        val top = letters.minOf { it.y }
        return Word(
            text = text,
            x = left,
            y = top,
            width = letters.maxOf { it.x + it.width } - left,
            height = letters.maxOf { it.y + it.height } - top,
            letterHeight = letterHeight,
            line = line,
            angle = 0f,
        )
    }

    /** Returns the words in [boxes] of [page], each box read on its own with [paddleOcr]. */
    private fun readBoxes(page: Bitmap, boxes: List<TextBox>, paddleOcr: PaddleOcr): List<Word> {
        val outermost = outermostBoxes(boxes)
        var firstLine = 0
        return outermost.flatMap { box ->
            readOnlyBox(page, box, outermost, paddleOcr, firstLine)
                .also { words -> firstLine = words.maxOfOrNull { it.line + 1 } ?: firstLine }
        }
    }

    /**
     * Returns [words], those of each of [boxes] of [page] whose text [isMisread] replaced with what [paddleOcr] reads
     * there.
     */
    private fun withMisreadBoxes(
        page: Bitmap,
        boxes: List<TextBox>,
        words: List<Word>,
        paddleOcr: PaddleOcr,
        isMisread: (String) -> Boolean,
    ): List<Word> {
        val outermost = outermostBoxes(boxes)
        var firstLine = words.maxOfOrNull { it.line + 1 } ?: 0
        return wordsByBox(outermost, words).flatMap { (box, wordsInBox) ->
            if (box == null || !isMisread(joinedText(wordsInBox))) return@flatMap wordsInBox
            readOnlyBox(page, box, outermost, paddleOcr, firstLine)
                .ifEmpty { return@flatMap wordsInBox }
                .also { reread -> firstLine = reread.maxOf { it.line + 1 } }
        }
    }

    /** Returns what [paddleOcr] reads in [box] of [page], without the words of others of [boxes] beside it. */
    private fun readOnlyBox(
        page: Bitmap,
        box: TextBox,
        boxes: List<TextBox>,
        paddleOcr: PaddleOcr,
        firstLine: Int,
    ): List<Word> {
        val left = (box.left - REREAD_MARGIN).toInt().coerceIn(0, page.width - 1)
        val top = (box.top - REREAD_MARGIN).toInt().coerceIn(0, page.height - 1)
        val words = readAround(page, box) { paddleOcr.read(it, firstLine, detectorScale(page.width, page.height)) }
            .map { it.copy(x = it.x + left, y = it.y + top) }
        return wordsByBox(boxes, words)[box].orEmpty()
    }

    /** Reads the text in [box] of [page] on its own with [paddleOcr], which enlarges small images itself. */
    private fun readBox(page: Bitmap, box: TextBox, paddleOcr: PaddleOcr, firstLine: Int): List<Word> {
        val left = box.left.toInt().coerceIn(0, page.width - 1)
        val top = box.top.toInt().coerceIn(0, page.height - 1)
        val right = ceil(box.right).toInt().coerceIn(left + 1, page.width)
        val bottom = ceil(box.bottom).toInt().coerceIn(top + 1, page.height)
        val crop = Bitmap.createBitmap(page, left, top, right - left, bottom - top)
        return try {
            paddleOcr.read(crop, firstLine).map { it.copy(x = it.x + left, y = it.y + top) }
        } finally {
            if (crop !== page) crop.recycle()
        }
    }

    private fun Word.englishLetters(): Int = text.filter(Char::isLetter).takeIf(spelling::isWord)?.length ?: 0

    private fun readCrop(page: Bitmap, crop: Rect, pageScale: Float, stretch: Float, firstLine: Int): List<Word> {
        val byMemory = sqrt(MAX_OCR_PIXELS.toFloat() / (crop.width().toLong() * crop.height() * stretch))
        val scale = min(max(pageScale, 1f) * BOX_OCR_SCALE, byMemory)
        val width = (crop.width() * scale * stretch).toInt()
        val height = (crop.height() * scale).toInt()
        val image = createBitmap(width + 2 * BOX_OCR_MARGIN, height + 2 * BOX_OCR_MARGIN)
        return try {
            Canvas(image).apply {
                drawColor(Color.WHITE)
                val target = RectF(
                    BOX_OCR_MARGIN.toFloat(),
                    BOX_OCR_MARGIN.toFloat(),
                    (BOX_OCR_MARGIN + width).toFloat(),
                    (BOX_OCR_MARGIN + height).toFloat(),
                )
                drawBitmap(page, crop, target, Paint(Paint.FILTER_BITMAP_FLAG))
            }
            val blocks = textRecognizer.recognize(InputImage.fromBitmap(image, 0)).textBlocks
            wordsOf(
                blocks,
                scale,
                scaleX = scale * stretch,
                left = crop.left - BOX_OCR_MARGIN / (scale * stretch),
                top = crop.top - BOX_OCR_MARGIN / scale,
                firstLine = firstLine,
            )
        } finally {
            image.recycle()
        }
    }

    /** Returns a page of [width] by [height] with [words] grouped by bubble, or by the detector's [textBoxes]. */
    private fun toPageTranslation(
        words: List<Word>,
        width: Int,
        height: Int,
        pixels: LightPixels,
        textBoxes: List<TextBox>?,
    ): PageTranslation {
        return PageTranslation(
            blocks = textBoxes?.let { blocksInBoxes(it, words) }?.toMutableList()
                ?: bubbleBlocks(words, pixels).toMutableList(),
            imgWidth = width.toFloat(),
            imgHeight = height.toFloat(),
            words = words,
        )
    }

    private companion object {
        const val BATCH_SIZE = 5
        const val PARALLEL_BATCHES = 3

        const val REVIEW_FALLBACK_MODEL = "gemini-3.5-flash-lite"

        // One retry: a review still overloaded after it is likely to stay so for this chapter
        val REVIEW_RETRY_DELAYS = listOf(15.seconds)

        const val MODEL_IMAGE_SIZE = 1024
        const val MODEL_IMAGE_QUALITY = 75

        const val OCR_PAGE_WIDTH = 1600
        const val MAX_OCR_SCALE = 2.5f
        const val MAX_OCR_PIXELS = 16_000_000
        const val BOX_OCR_SCALE = 1.5f
        const val BOX_OCR_MARGIN = 32
        const val BOX_OCR_STRETCH = 2f

        // Stacked letters are read set side by side at about the size OCR reads best, a word's letters closer
        // together than its words
        const val STACKED_LETTER_HEIGHT = 48f
        const val MAX_STACKED_SCALE = 4f
        const val STACKED_MARGIN = 0.5f
        const val STACKED_LETTER_GAP = 0.2f
        const val STACKED_WORD_GAP = 0.8f
        const val MIN_STACKED_LETTERS = 2
        const val MAX_STACKED_WORD_ANGLE = 45f

        // As much room around a box as Baberu and manga-ocr-charspot were tested with
        const val REREAD_MARGIN = 4

        // Letters of English words count far more than other letters, which a bubble's outline also gives
        const val ENGLISH_LETTER_WEIGHT = 10

        val WHITESPACE = Regex("""\s+""")
        const val MAX_GLOSSARY_TERMS = 300
        const val MAX_SEEN_WORDS = 5000
        val LOOKUP_TIMEOUT = 15.seconds
    }

    private fun areAllTranslationsFinished(): Boolean {
        return queueState.value.none { it.status.value <= Translation.State.TRANSLATING.value }
    }

    private fun addToQueue(translation: Translation) {
        translation.status = Translation.State.QUEUE
        _queueState.update { it + translation }
    }

    private fun removeFromQueue(translation: Translation) {
        removeFromQueueIf { it == translation }
    }

    fun removeFromQueue(chapter: Chapter) {
        clearChapterCache(chapter.id)
        removeFromQueueIf { it.chapter.id == chapter.id }
    }

    private fun clearChapterCache(chapterId: Long) {
        recognizedChapters.remove(chapterId)
        readingTimes.remove(chapterId)
        recognizedImages.remove(chapterId)
        _partialTranslations.update { it - chapterId }
    }

    private inline fun removeFromQueueIf(predicate: (Translation) -> Boolean) {
        _queueState.update { queue ->
            val translations = queue.filter(predicate)
            translations.forEach { translation ->
                if (translation.status == Translation.State.TRANSLATING ||
                    translation.status == Translation.State.QUEUE
                ) {
                    translation.status = Translation.State.NOT_TRANSLATED
                }
            }
            queue - translations.toSet()
        }
    }
}
