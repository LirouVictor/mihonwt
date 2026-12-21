package eu.kanade.translation.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.translation.model.Translation
import eu.kanade.translation.translationProgressText
import kotlinx.coroutines.flow.Flow
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Error
import mihon.icons.materialsymbols.rounded.Translate
import tachiyomi.i18n.MR
import tachiyomi.i18n.wt.WTMR
import tachiyomi.presentation.core.components.material.IconButtonTokens
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

enum class ChapterTranslationAction {
    START,
    RETRANSLATE,
    CANCEL,
    DELETE,
}

/** Translate button of a chapter row, showing whether the chapter is queued, translating, translated or failed. */
@Composable
fun ChapterTranslationIndicator(
    enabled: Boolean,
    state: Translation.State,
    note: String?,
    progressFlow: Flow<Translation.Progress?>,
    onClick: (ChapterTranslationAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isMenuExpanded by remember { mutableStateOf(false) }
    val progress by progressFlow.collectAsState(null)
    val context = LocalContext.current
    val progressText = when (state) {
        Translation.State.QUEUE, Translation.State.TRANSLATING -> context.translationProgressText(progress)
        Translation.State.TRANSLATED -> stringResource(WTMR.strings.translation_ready_to_read)
        else -> null
    }
    Box(
        modifier = modifier
            .size(IconButtonTokens.StateLayerSize)
            .semantics { progressText?.let { stateDescription = it } }
            .combinedClickable(
                enabled = enabled,
                interactionSource = null,
                indication = ripple(bounded = false, radius = IconButtonTokens.StateLayerSize / 2),
                role = Role.Button,
                onClick = {
                    when (state) {
                        Translation.State.NOT_TRANSLATED -> onClick(ChapterTranslationAction.START)
                        else -> isMenuExpanded = true
                    }
                },
            )
            .then(if (state == Translation.State.NOT_TRANSLATED) Modifier.secondaryItemAlpha() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            Translation.State.NOT_TRANSLATED -> TranslateIcon(
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                contentDescription = stringResource(WTMR.strings.action_translate_chapter),
            )
            Translation.State.QUEUE, Translation.State.TRANSLATING -> {
                val current = progress
                val fraction = when {
                    current == null -> null
                    current.download != null -> current.download.bytes.toFloat() / current.download.size
                    current.page < current.pages -> current.page.toFloat() / current.pages
                    current.toTranslate > 0 -> current.translated.toFloat() / current.toTranslate
                    else -> null
                }
                if (fraction == null) {
                    CircularWavyProgressIndicator(modifier = Modifier.size(IndicatorSize))
                } else {
                    CircularWavyProgressIndicator(progress = { fraction }, modifier = Modifier.size(IndicatorSize))
                }
            }
            Translation.State.TRANSLATED -> TranslateIcon(
                tint = MaterialTheme.colorScheme.primary,
                contentDescription = null,
            )
            Translation.State.ERROR -> Icon(
                imageVector = MaterialSymbols.Rounded.Error,
                contentDescription = stringResource(MR.strings.chapter_error),
                modifier = Modifier.size(IndicatorSize),
                tint = MaterialTheme.colorScheme.error,
            )
        }
        DropdownMenu(expanded = isMenuExpanded, onDismissRequest = { isMenuExpanded = false }) {
            val actions = when (state) {
                Translation.State.TRANSLATED -> listOf(
                    stringResource(WTMR.strings.action_retranslate) to ChapterTranslationAction.RETRANSLATE,
                    stringResource(WTMR.strings.action_delete_translation) to ChapterTranslationAction.DELETE,
                )
                Translation.State.ERROR -> listOf(
                    stringResource(MR.strings.action_retry) to ChapterTranslationAction.START,
                    stringResource(MR.strings.action_remove) to ChapterTranslationAction.CANCEL,
                )
                else -> listOf(stringResource(MR.strings.action_cancel) to ChapterTranslationAction.CANCEL)
            }
            if (state == Translation.State.TRANSLATED) {
                MenuNote(
                    text = progressText.orEmpty(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if ((state == Translation.State.ERROR || state == Translation.State.TRANSLATED) && note != null) {
                MenuNote(
                    text = note,
                    color = if (state == Translation.State.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.clickable { context.copyToClipboard(note, note) },
                )
            }
            if (state == Translation.State.TRANSLATING || state == Translation.State.QUEUE) {
                MenuNote(
                    text = progressText.orEmpty(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            actions.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(text = label) },
                    onClick = {
                        onClick(action)
                        isMenuExpanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun MenuNote(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier
            .widthIn(max = 280.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        color = color,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun TranslateIcon(tint: Color, contentDescription: String?) {
    Icon(
        imageVector = MaterialSymbols.Rounded.Translate,
        contentDescription = contentDescription,
        modifier = Modifier.size(IndicatorSize),
        tint = tint,
    )
}

private val IndicatorSize = 26.dp
