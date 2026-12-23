package eu.kanade.presentation.more.settings.screen

import android.content.Context
import android.text.format.Formatter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.translation.data.ApiKeyCipher
import eu.kanade.translation.data.DownloadedModel
import eu.kanade.translation.data.TranslationModels
import eu.kanade.translation.data.title
import eu.kanade.translation.presentation.ModelPickerDialog
import eu.kanade.translation.translator.LanguageModelTranslator
import eu.kanade.translation.translator.PageTranslator
import eu.kanade.translation.translator.SourceLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import logcat.LogPriority
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.translation.BubbleFill
import tachiyomi.domain.translation.BubbleFinder
import tachiyomi.domain.translation.OcrEngine
import tachiyomi.domain.translation.TargetLanguage
import tachiyomi.domain.translation.TranslationFont
import tachiyomi.domain.translation.TranslationPreferences
import tachiyomi.domain.translation.TranslationService
import tachiyomi.i18n.MR
import tachiyomi.i18n.wt.WTMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import tachiyomi.core.common.preference.Preference as PreferenceData

@Serializable
data object SettingsTranslationScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = WTMR.strings.pref_category_translation

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val translationPreferences = remember { context.appGraph.translationPreferences }
        val service by translationPreferences.service.collectAsState()
        val correctsText by translationPreferences.correctText.collectAsState()
        val reviewService by translationPreferences.reviewService.collectAsState()
        val engine by translationPreferences.ocrEngine.collectAsState()
        val language by translationPreferences.targetLanguage.collectAsState()
        val bubbleFinder by translationPreferences.bubbleFinder.collectAsState()
        val geminiTranslates = service == TranslationService.GEMINI
        val groqReviews = reviewService == TranslationService.GROQ
        val reviews = correctsText && !geminiTranslates

        val downloadedModels = downloadedModelItems(translationPreferences)

        var pickingModelFor by remember { mutableStateOf<TranslationService?>(null) }
        pickingModelFor?.let { picked ->
            val modelPref = remember(picked) { translationPreferences.model(picked) }
            val model by modelPref.collectAsState()
            ModelPickerDialog(
                title = stringResource(WTMR.strings.pref_model),
                value = model,
                loadModels = {
                    val apiKey = ApiKeyCipher.decrypt(translationPreferences.apiKey(picked).get())
                    val customBaseUrl = translationPreferences.customBaseUrl.get()
                    val language = translationPreferences.targetLanguage.get()
                    val source = SourceLanguage.readBy(translationPreferences.ocrEngine.get())
                    val translator = PageTranslator.create(picked, apiKey, "", customBaseUrl, language, source)
                    (translator as LanguageModelTranslator).models()
                },
                onConfirm = modelPref::set,
                onDismissRequest = { pickingModelFor = null },
            )
        }

        val engineNames = mapOf(
            OcrEngine.ML_KIT to stringResource(WTMR.strings.ocr_engine_ml_kit),
            OcrEngine.ML_KIT_PP_OCR to stringResource(WTMR.strings.ocr_engine_ml_kit_pp_ocr),
            OcrEngine.PP_OCR to stringResource(WTMR.strings.ocr_engine_pp_ocr),
            OcrEngine.BABERU to stringResource(WTMR.strings.ocr_engine_baberu),
            OcrEngine.CHARSPOT to stringResource(WTMR.strings.ocr_engine_charspot),
            OcrEngine.HAYAI to stringResource(WTMR.strings.ocr_engine_hayai),
        )
        val serviceNames = TranslationService.entries.associateWith {
            when (it) {
                TranslationService.GEMINI -> "Gemini"
                TranslationService.GROQ -> "Groq"
                TranslationService.OPENROUTER -> "OpenRouter"
                TranslationService.CEREBRAS -> "Cerebras"
                TranslationService.DEEPL -> "DeepL"
                TranslationService.OFFLINE ->
                    stringResource(WTMR.strings.translation_service_offline)
                TranslationService.CUSTOM -> stringResource(WTMR.strings.translation_service_custom)
            }
        }
        val source = SourceLanguage.readBy(engine)
        val sourceNames = SourceLanguage.entries.associateWith {
            when (it) {
                SourceLanguage.ENGLISH -> stringResource(WTMR.strings.source_language_english)
                SourceLanguage.JAPANESE -> stringResource(WTMR.strings.source_language_japanese)
            }
        }
        val languages = "${sourceNames.getValue(source)} → ${language.displayName}"
        val tools = listOfNotNull(
            engineNames.getValue(engine),
            stringResource(WTMR.strings.translation_settings_review, if (groqReviews) "Groq" else "Gemini")
                .takeIf { reviews },
            serviceNames.getValue(service),
        ).joinToString(" → ")

        fun readerFor(source: SourceLanguage) = when (source) {
            SourceLanguage.ENGLISH -> translationPreferences.englishReader
            SourceLanguage.JAPANESE -> translationPreferences.japaneseReader
        }

        var confirmingSetup by remember { mutableStateOf<QuickSetup?>(null) }
        confirmingSetup?.let { setup ->
            AlertDialog(
                onDismissRequest = { confirmingSetup = null },
                title = { Text(stringResource(setup.title)) },
                text = { Text(stringResource(WTMR.strings.pref_setup_confirm)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmingSetup = null
                            setup.applyTo(translationPreferences, context.resources.configuration.locales[0])
                        },
                    ) {
                        Text(stringResource(WTMR.strings.pref_setup_apply))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmingSetup = null }) {
                        Text(stringResource(MR.strings.action_cancel))
                    }
                },
            )
        }

        val reviewer = if (groqReviews) TranslationService.GROQ else TranslationService.GEMINI

        return listOf(
            Preference.PreferenceItem.TextPreference(
                title = stringResource(WTMR.strings.translation_settings_current),
                subtitle = "$languages\n$tools",
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_quick_setup),
                preferenceItems = QuickSetup.entries.map { setup ->
                    val isActive = setup.reader == engine &&
                        setup.service == service &&
                        bubbleFinder == BubbleFinder.DETECTOR &&
                        !reviews
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(setup.title),
                        subtitle = stringResource(setup.summary),
                        widget = if (isActive) {
                            {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.Check,
                                    contentDescription = stringResource(WTMR.strings.pref_setup_active),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            null
                        },
                        onClick = { confirmingSetup = setup },
                    )
                },
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_basic),
                preferenceItems = listOf(
                    Preference.PreferenceItem.BasicListPreference(
                        value = source.name,
                        entries = sourceNames.mapKeys { (source, _) -> source.name },
                        title = stringResource(WTMR.strings.pref_source_language),
                        onValueChanged = { chosen ->
                            readerFor(source).set(engine)
                            translationPreferences.ocrEngine.set(readerFor(SourceLanguage.valueOf(chosen)).get())
                        },
                    ),
                    Preference.PreferenceItem.ListPreference(
                        preference = translationPreferences.targetLanguage,
                        entries = TargetLanguage.entries.associateWith { it.displayName },
                        title = stringResource(WTMR.strings.pref_target_language),
                        subtitle = stringResource(WTMR.strings.pref_target_language_summary),
                    ),
                    describedList(
                        preference = translationPreferences.service,
                        entries = serviceNames,
                        descriptions = TranslationService.entries.associateWith { stringResource(it.description()) },
                        title = stringResource(WTMR.strings.pref_translation_service),
                    ),
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.customBaseUrl,
                        title = stringResource(WTMR.strings.pref_custom_base_url),
                        visible = service == TranslationService.CUSTOM,
                    ),
                ) + serviceItems(
                    translationPreferences,
                    service,
                    serviceNames.getValue(service),
                    visible = true,
                    onPickModel = { pickingModelFor = it },
                ),
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_automatic),
                preferenceItems = listOf(
                    Preference.PreferenceItem.SwitchPreference(
                        preference = translationPreferences.translateOnDownload,
                        title = stringResource(WTMR.strings.pref_translate_on_download),
                        subtitle = stringResource(WTMR.strings.pref_translate_on_download_summary),
                    ),
                    Preference.PreferenceItem.SwitchPreference(
                        preference = translationPreferences.translateAhead,
                        title = stringResource(WTMR.strings.pref_translate_ahead),
                        subtitle = stringResource(WTMR.strings.pref_translate_ahead_summary),
                    ),
                ),
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_appearance),
                preferenceItems = listOf(
                    Preference.PreferenceItem.ListPreference(
                        preference = translationPreferences.font,
                        entries = TranslationFont.entries.associateWith { it.displayName },
                        title = stringResource(WTMR.strings.pref_translation_font),
                        subtitle = stringResource(WTMR.strings.pref_translation_font_summary),
                    ),
                    Preference.PreferenceItem.SwitchPreference(
                        preference = translationPreferences.tapToReveal,
                        title = stringResource(WTMR.strings.pref_tap_to_reveal),
                        subtitle = stringResource(WTMR.strings.pref_tap_to_reveal_summary),
                    ),
                    Preference.PreferenceItem.SwitchPreference(
                        preference = translationPreferences.shortHyphenation,
                        title = stringResource(WTMR.strings.pref_short_hyphenation),
                        subtitle = stringResource(WTMR.strings.pref_short_hyphenation_summary),
                    ),
                ),
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_reading_quality),
                preferenceItems = listOf(
                    describedList(
                        preference = translationPreferences.ocrEngine,
                        entries = engineNames.filterKeys { SourceLanguage.readBy(it) == source },
                        descriptions = mapOf(
                            OcrEngine.ML_KIT to stringResource(WTMR.strings.ocr_engine_ml_kit_summary),
                            OcrEngine.ML_KIT_PP_OCR to
                                stringResource(WTMR.strings.ocr_engine_ml_kit_pp_ocr_summary),
                            OcrEngine.PP_OCR to stringResource(WTMR.strings.ocr_engine_pp_ocr_summary),
                            OcrEngine.BABERU to stringResource(WTMR.strings.ocr_engine_baberu_summary),
                            OcrEngine.CHARSPOT to stringResource(WTMR.strings.ocr_engine_charspot_summary),
                            OcrEngine.HAYAI to stringResource(WTMR.strings.ocr_engine_hayai_summary),
                        ),
                        title = stringResource(WTMR.strings.pref_ocr_engine),
                    ),
                    describedList(
                        preference = translationPreferences.bubbleFinder,
                        entries = buildMap {
                            put(BubbleFinder.DETECTOR, stringResource(WTMR.strings.bubble_finder_detector))
                            // Only Gemini finds bubbles, and only while it translates
                            if (geminiTranslates || bubbleFinder == BubbleFinder.GEMINI) {
                                put(BubbleFinder.GEMINI, stringResource(WTMR.strings.bubble_finder_gemini))
                            }
                            put(BubbleFinder.OCR, stringResource(WTMR.strings.bubble_finder_ocr))
                        },
                        descriptions = mapOf(
                            BubbleFinder.DETECTOR to stringResource(WTMR.strings.bubble_finder_detector_summary),
                            BubbleFinder.GEMINI to if (geminiTranslates) {
                                stringResource(WTMR.strings.bubble_finder_gemini_summary)
                            } else {
                                stringResource(WTMR.strings.bubble_finder_gemini_unused_summary)
                            },
                            BubbleFinder.OCR to stringResource(WTMR.strings.bubble_finder_ocr_summary),
                        ),
                        title = stringResource(WTMR.strings.pref_bubble_finder),
                    ),
                    describedList(
                        preference = translationPreferences.bubbleFill,
                        entries = BubbleFill.entries.associateWith { stringResource(it.title()) },
                        descriptions = mapOf(
                            BubbleFill.APP to stringResource(WTMR.strings.bubble_fill_app_summary),
                            BubbleFill.MANGALENS to stringResource(WTMR.strings.bubble_fill_mangalens_summary),
                            BubbleFill.KITSUMED to stringResource(WTMR.strings.bubble_fill_kitsumed_summary),
                            BubbleFill.MOBILE_SAM to stringResource(WTMR.strings.bubble_fill_mobile_sam_summary),
                        ),
                        title = stringResource(WTMR.strings.pref_bubble_fill),
                    ),
                    // Gemini translating already reads the pages, so it would only correct what it then translates
                    Preference.PreferenceItem.SwitchPreference(
                        preference = translationPreferences.correctText,
                        title = stringResource(WTMR.strings.pref_correct_text),
                        subtitle = stringResource(WTMR.strings.pref_correct_text_summary),
                        visible = !geminiTranslates,
                    ),
                    describedList(
                        preference = translationPreferences.reviewService,
                        entries = mapOf(TranslationService.GEMINI to "Gemini", TranslationService.GROQ to "Groq"),
                        descriptions = mapOf(
                            TranslationService.GEMINI to stringResource(
                                WTMR.strings.pref_review_service_gemini_summary,
                            ),
                            TranslationService.GROQ to stringResource(WTMR.strings.pref_review_service_groq_summary),
                        ),
                        title = stringResource(WTMR.strings.pref_review_service),
                        visible = reviews,
                    ),
                    Preference.PreferenceItem.SwitchPreference(
                        preference = translationPreferences.reviewWithImages,
                        title = stringResource(WTMR.strings.pref_review_with_images),
                        subtitle = stringResource(WTMR.strings.pref_review_with_images_summary),
                        visible = reviews && !groqReviews,
                    ),
                ) + serviceItems(
                    translationPreferences,
                    reviewer,
                    serviceNames.getValue(reviewer),
                    // The translator's key and model are already above
                    visible = reviews && reviewer != service,
                    onPickModel = { pickingModelFor = it },
                ),
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_downloaded_models),
                preferenceItems = downloadedModels,
            ),
        )
    }

    /** A list whose entries each show their description, in the dialog and under the title when chosen. */
    private fun <T> describedList(
        preference: PreferenceData<T>,
        entries: Map<T, String>,
        descriptions: Map<T, String>,
        title: String,
        visible: Boolean = true,
    ) = Preference.PreferenceItem.ListPreference(
        preference = preference,
        entries = entries,
        entryDescriptions = descriptions,
        title = title,
        subtitleProvider = { value, names -> listOfNotNull(names[value], descriptions[value]).joinToString("\n") },
        visible = visible,
    )

    private fun TranslationService.description() = when (this) {
        TranslationService.GEMINI -> WTMR.strings.translation_service_gemini_summary
        TranslationService.GROQ,
        TranslationService.OPENROUTER,
        TranslationService.CEREBRAS,
        TranslationService.CUSTOM,
        -> WTMR.strings.translation_service_language_model_summary
        TranslationService.DEEPL -> WTMR.strings.translation_service_deepl_summary
        TranslationService.OFFLINE -> WTMR.strings.translation_service_offline_summary
    }

    /**
     * The models the app downloaded, with their size and when they were last used, each deleted on tap unless in use,
     * followed by a note on the models that come with the app.
     */
    @Composable
    private fun downloadedModelItems(
        translationPreferences: TranslationPreferences,
    ): List<Preference.PreferenceItem<out Any, out Any>> {
        val context = LocalContext.current
        val translationModels = remember { context.appGraph.translationModels }
        val scope = rememberCoroutineScope()
        val engine by translationPreferences.ocrEngine.collectAsState()
        val service by translationPreferences.service.collectAsState()
        val language by translationPreferences.targetLanguage.collectAsState()
        val bubbleFill by translationPreferences.bubbleFill.collectAsState()
        var deletions by remember { mutableIntStateOf(0) }
        // Reloaded when a setting changes which model is in use, or one is deleted
        val models by produceState(
            emptyList<DownloadedModel>(),
            engine,
            bubbleFill,
            service,
            language,
            deletions,
        ) {
            value = try {
                translationModels.downloaded()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR, e)
                emptyList()
            }
        }

        var deleting by remember { mutableStateOf<DownloadedModel?>(null) }
        deleting?.let { model ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text(model.name) },
                text = { Text(stringResource(WTMR.strings.translation_model_delete_confirm, model.sizeText(context))) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            deleting = null
                            scope.launch {
                                try {
                                    translationModels.delete(model.key)
                                } catch (e: Exception) {
                                    if (e is CancellationException) throw e
                                    logcat(LogPriority.ERROR, e)
                                }
                                deletions++
                            }
                        },
                    ) {
                        Text(stringResource(MR.strings.action_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleting = null }) {
                        Text(stringResource(MR.strings.action_cancel))
                    }
                },
            )
        }

        val dateFormat = remember { DateFormat.getDateInstance(DateFormat.SHORT) }
        val inUse = stringResource(WTMR.strings.translation_model_in_use)
        return models.map { model ->
            val usage = if (model.inUse) {
                inUse
            } else {
                stringResource(WTMR.strings.translation_model_last_used, dateFormat.format(Date(model.lastUsed)))
            }
            Preference.PreferenceItem.TextPreference(
                title = model.name,
                subtitle = "${model.sizeText(context)} · $usage",
                onClick = { deleting = model }.takeUnless { model.inUse },
            )
        } + Preference.PreferenceItem.InfoPreference(
            title = if (models.isEmpty()) {
                stringResource(WTMR.strings.translation_models_none)
            } else {
                stringResource(WTMR.strings.translation_models_info, TranslationModels.UNUSED_DAYS)
            },
        )
    }

    private fun DownloadedModel.sizeText(context: Context): String {
        val size = Formatter.formatShortFileSize(context, bytes)
        return if (bytesEstimated) context.stringResource(WTMR.strings.translation_model_size_about, size) else size
    }

    /**
     * The API key and model of [service], whose name tells them from those of the other service on the screen, shown
     * only when [visible] and the service needs them.
     */
    @Composable
    private fun serviceItems(
        translationPreferences: TranslationPreferences,
        service: TranslationService,
        serviceName: String,
        visible: Boolean,
        onPickModel: (TranslationService) -> Unit,
    ): List<Preference.PreferenceItem<out Any, out Any>> {
        val context = LocalContext.current
        val keyPage = when (service) {
            TranslationService.GEMINI -> "Google AI Studio" to "https://aistudio.google.com/apikey"
            TranslationService.DEEPL -> "DeepL" to "https://www.deepl.com/pro-api"
            TranslationService.GROQ -> "Groq" to "https://console.groq.com/keys"
            TranslationService.OPENROUTER -> "OpenRouter" to "https://openrouter.ai/settings/keys"
            TranslationService.CEREBRAS -> "Cerebras" to "https://cloud.cerebras.ai/"
            TranslationService.OFFLINE, TranslationService.CUSTOM -> null
        }
        val apiKeyPref = remember(service) { ApiKeyCipher.wrap(translationPreferences.apiKey(service)) }
        val apiKey by apiKeyPref.collectAsState()
        val model by remember(service) { translationPreferences.model(service) }.collectAsState()
        return listOfNotNull(
            keyPage?.let { (site, url) ->
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(WTMR.strings.pref_get_api_key, site),
                    subtitle = stringResource(WTMR.strings.pref_get_api_key_summary),
                    visible = visible && apiKey.isBlank(),
                    onClick = { context.openInBrowser(url, forceDefaultBrowser = true) },
                )
            },
            Preference.PreferenceItem.EditTextPreference(
                preference = apiKeyPref,
                title = "${stringResource(WTMR.strings.pref_api_key)} · $serviceName",
                subtitle = if (apiKey.isBlank()) {
                    stringResource(WTMR.strings.pref_api_key_missing)
                } else {
                    stringResource(WTMR.strings.pref_api_key_summary)
                },
                visible = visible && service.needsApiKey,
            ),
            Preference.PreferenceItem.TextPreference(
                title = "${stringResource(WTMR.strings.pref_model)} · $serviceName",
                subtitle = model.ifBlank { stringResource(WTMR.strings.pref_model_choose) },
                onClick = { onPickModel(service) },
                visible = visible && service.hasModels,
            ),
        )
    }
}

/** Settings applied together, for manga [reader] reads, translated by [service]. */
private enum class QuickSetup(
    val title: StringResource,
    val summary: StringResource,
    val reader: OcrEngine,
    val service: TranslationService,
) {
    ENGLISH_OFFLINE(
        WTMR.strings.pref_setup_offline,
        WTMR.strings.pref_setup_offline_summary,
        OcrEngine.ML_KIT,
        TranslationService.OFFLINE,
    ),
    ENGLISH_GEMINI(
        WTMR.strings.pref_setup_gemini,
        WTMR.strings.pref_setup_gemini_summary,
        OcrEngine.ML_KIT,
        TranslationService.GEMINI,
    ),
    JAPANESE_OFFLINE(
        WTMR.strings.pref_setup_japanese_offline,
        WTMR.strings.pref_setup_japanese_offline_summary,
        OcrEngine.CHARSPOT,
        TranslationService.OFFLINE,
    ),
    JAPANESE_GEMINI(
        WTMR.strings.pref_setup_japanese_gemini,
        WTMR.strings.pref_setup_japanese_gemini_summary,
        OcrEngine.CHARSPOT,
        TranslationService.GEMINI,
    ),
    ;

    fun applyTo(preferences: TranslationPreferences, appLocale: Locale) {
        val appLanguage = TargetLanguage.closestTo(appLocale)
        // English chapters can't be translated into English, so an English app keeps the chosen language
        val readsEnglish = SourceLanguage.readBy(reader) == SourceLanguage.ENGLISH
        appLanguage
            ?.takeUnless { readsEnglish && it == TargetLanguage.EN_US }
            ?.let(preferences.targetLanguage::set)
        preferences.ocrEngine.set(reader)
        preferences.bubbleFinder.set(BubbleFinder.DETECTOR)
        preferences.correctText.set(false)
        preferences.translateAhead.set(false)
        preferences.translateOnDownload.set(false)
        preferences.service.set(service)
    }
}
