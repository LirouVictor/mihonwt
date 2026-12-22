package eu.kanade.presentation.more.settings.screen

import android.content.Context
import android.text.format.Formatter
import androidx.compose.material3.AlertDialog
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
        val summary = listOfNotNull(
            engineNames.getValue(engine),
            stringResource(WTMR.strings.translation_settings_review, if (groqReviews) "Groq" else "Gemini")
                .takeIf { reviews },
            serviceNames.getValue(service),
            language.displayName,
        ).joinToString(" → ")

        fun applyPreset(translator: TranslationService, reader: OcrEngine) {
            with(translationPreferences) {
                val appLanguage = TargetLanguage.closestTo(context.resources.configuration.locales[0])
                // English chapters can't be translated into English, so an English app keeps the chosen language
                val readsEnglish = SourceLanguage.readBy(reader) == SourceLanguage.ENGLISH
                appLanguage?.takeUnless { readsEnglish && it == TargetLanguage.EN_US }?.let(targetLanguage::set)
                ocrEngine.set(reader)
                this.bubbleFinder.set(BubbleFinder.DETECTOR)
                correctText.set(false)
                translateAhead.set(false)
                translateOnDownload.set(false)
                this.service.set(translator)
            }
        }

        return listOf(
            Preference.PreferenceItem.TextPreference(
                title = stringResource(WTMR.strings.translation_settings_current),
                subtitle = summary,
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_quick_setup),
                preferenceItems = listOf(
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(WTMR.strings.pref_setup_offline),
                        subtitle = stringResource(WTMR.strings.pref_setup_offline_summary),
                        onClick = { applyPreset(TranslationService.OFFLINE, OcrEngine.ML_KIT) },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(WTMR.strings.pref_setup_gemini),
                        subtitle = stringResource(WTMR.strings.pref_setup_gemini_summary),
                        onClick = { applyPreset(TranslationService.GEMINI, OcrEngine.ML_KIT) },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(WTMR.strings.pref_setup_japanese_offline),
                        subtitle = stringResource(WTMR.strings.pref_setup_japanese_offline_summary),
                        onClick = { applyPreset(TranslationService.OFFLINE, OcrEngine.CHARSPOT) },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(WTMR.strings.pref_setup_japanese_gemini),
                        subtitle = stringResource(WTMR.strings.pref_setup_japanese_gemini_summary),
                        onClick = { applyPreset(TranslationService.GEMINI, OcrEngine.CHARSPOT) },
                    ),
                ),
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_reading),
                preferenceItems = listOf(
                    Preference.PreferenceItem.ListPreference(
                        preference = translationPreferences.ocrEngine,
                        entries = engineNames,
                        title = stringResource(WTMR.strings.pref_ocr_engine),
                        subtitleProvider = { engine, _ ->
                            when (engine) {
                                OcrEngine.ML_KIT -> stringResource(WTMR.strings.ocr_engine_ml_kit_summary)
                                OcrEngine.PP_OCR -> stringResource(WTMR.strings.ocr_engine_pp_ocr_summary)
                                OcrEngine.BABERU -> stringResource(WTMR.strings.ocr_engine_baberu_summary)
                                OcrEngine.CHARSPOT -> stringResource(WTMR.strings.ocr_engine_charspot_summary)
                                OcrEngine.HAYAI -> stringResource(WTMR.strings.ocr_engine_hayai_summary)
                            }
                        },
                    ),
                    Preference.PreferenceItem.ListPreference(
                        preference = translationPreferences.bubbleFinder,
                        entries = buildMap {
                            put(BubbleFinder.DETECTOR, stringResource(WTMR.strings.bubble_finder_detector))
                            // Only Gemini finds bubbles, and only while it translates
                            if (geminiTranslates || bubbleFinder == BubbleFinder.GEMINI) {
                                put(BubbleFinder.GEMINI, stringResource(WTMR.strings.bubble_finder_gemini))
                            }
                            put(BubbleFinder.OCR, stringResource(WTMR.strings.bubble_finder_ocr))
                        },
                        title = stringResource(WTMR.strings.pref_bubble_finder),
                        subtitleProvider = { finder, _ ->
                            when {
                                finder == BubbleFinder.GEMINI && geminiTranslates ->
                                    stringResource(WTMR.strings.bubble_finder_gemini_summary)
                                finder == BubbleFinder.GEMINI ->
                                    stringResource(WTMR.strings.bubble_finder_gemini_unused_summary)
                                finder == BubbleFinder.OCR -> stringResource(WTMR.strings.bubble_finder_ocr_summary)
                                else -> stringResource(WTMR.strings.bubble_finder_detector_summary)
                            }
                        },
                    ),
                    Preference.PreferenceItem.ListPreference(
                        preference = translationPreferences.bubbleFill,
                        entries = BubbleFill.entries.associateWith { stringResource(it.title()) },
                        title = stringResource(WTMR.strings.pref_bubble_fill),
                        subtitleProvider = { fill, _ ->
                            when (fill) {
                                BubbleFill.APP -> stringResource(WTMR.strings.bubble_fill_app_summary)
                                BubbleFill.MANGALENS -> stringResource(WTMR.strings.bubble_fill_mangalens_summary)
                                BubbleFill.KITSUMED -> stringResource(WTMR.strings.bubble_fill_kitsumed_summary)
                                BubbleFill.MOBILE_SAM -> stringResource(WTMR.strings.bubble_fill_mobile_sam_summary)
                            }
                        },
                    ),
                    // Gemini translating already reads the pages, so it would only correct what it then translates
                    Preference.PreferenceItem.SwitchPreference(
                        preference = translationPreferences.correctText,
                        title = stringResource(WTMR.strings.pref_correct_text),
                        subtitle = stringResource(WTMR.strings.pref_correct_text_summary),
                        visible = !geminiTranslates,
                    ),
                    Preference.PreferenceItem.ListPreference(
                        preference = translationPreferences.reviewService,
                        entries = mapOf(TranslationService.GEMINI to "Gemini", TranslationService.GROQ to "Groq"),
                        title = stringResource(WTMR.strings.pref_review_service),
                        subtitleProvider = { _, _ ->
                            if (groqReviews) {
                                stringResource(WTMR.strings.pref_review_service_groq_summary)
                            } else {
                                stringResource(WTMR.strings.pref_review_service_gemini_summary)
                            }
                        },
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
                    if (groqReviews) TranslationService.GROQ else TranslationService.GEMINI,
                    visible = reviews,
                    onPickModel = { pickingModelFor = it },
                ),
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_translation),
                preferenceItems = listOf(
                    Preference.PreferenceItem.ListPreference(
                        preference = translationPreferences.targetLanguage,
                        entries = TargetLanguage.entries.associateWith { it.displayName },
                        title = stringResource(WTMR.strings.pref_target_language),
                        subtitle = stringResource(WTMR.strings.pref_target_language_summary),
                    ),
                    Preference.PreferenceItem.ListPreference(
                        preference = translationPreferences.service,
                        entries = serviceNames,
                        title = stringResource(WTMR.strings.pref_translation_service),
                    ),
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.customBaseUrl,
                        title = stringResource(WTMR.strings.pref_custom_base_url),
                        visible = service == TranslationService.CUSTOM,
                    ),
                ) +
                    serviceItems(translationPreferences, service, visible = true, onPickModel = {
                        pickingModelFor = it
                    }),
            ),
            Preference.PreferenceGroup(
                title = stringResource(WTMR.strings.pref_group_reader),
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
                title = stringResource(WTMR.strings.pref_group_downloaded_models),
                preferenceItems = downloadedModels,
            ),
        )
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

    /** The API key and model of [service], shown only when [visible] and the service needs them. */
    @Composable
    private fun serviceItems(
        translationPreferences: TranslationPreferences,
        service: TranslationService,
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
                title = stringResource(WTMR.strings.pref_api_key),
                subtitle = if (apiKey.isBlank()) {
                    stringResource(WTMR.strings.pref_api_key_missing)
                } else {
                    stringResource(WTMR.strings.pref_api_key_summary)
                },
                visible = visible && service.needsApiKey,
            ),
            Preference.PreferenceItem.TextPreference(
                title = stringResource(WTMR.strings.pref_model),
                subtitle = model.ifBlank { stringResource(WTMR.strings.pref_model_choose) },
                onClick = { onPickModel(service) },
                visible = visible && service.hasModels,
            ),
        )
    }
}
