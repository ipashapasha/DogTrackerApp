package com.example.dogtracker.ui.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dogtracker.R
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.components.toLang
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.voice.VoiceError
import com.example.dogtracker.voice.VoiceMode
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch

/** What the sheet's buttons do; kept apart from the ViewModel so the content can be previewed. */
class VoiceSheetActions(
    val onAllowMicrophone: () -> Unit = {},
    val onOpenAppSettings: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onAcceptPartial: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onKeyboard: (text: String) -> Unit = {},
    val onSubmitText: (String) -> Unit = {},
    val onDownloadLanguage: () -> Unit = {},
    /** Cancel, or close after the result. */
    val onClose: () -> Unit = {},
    val onToggleDraft: (index: Int) -> Unit = {},
    val onDraftDate: (index: Int, LocalDate?, LocalTime?) -> Unit = { _, _, _ -> },
    val onDraftDrug: (index: Int, String?) -> Unit = { _, _ -> },
    val onDraftNote: (index: Int, String?) -> Unit = { _, _ -> },
    /** "Исправить" / "Сказать ещё раз" on review: the next phrase edits the drafts. */
    val onCorrect: () -> Unit = {},
    val onSaveReview: () -> Unit = {},
    val onChooseWeight: (grams: Int) -> Unit = {},
    val onSaveAsNote: () -> Unit = {},
)

private fun hasMicPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun Activity?.canAskForMic() =
    this != null && ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.RECORD_AUDIO)

/** Permission state for a tap on the voice button. "Blocked" = asked before and Android won't show the dialog again. */
@Composable
fun rememberMicPermission(asked: Boolean): () -> MicPermission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    return remember(asked, activity) {
        {
            when {
                hasMicPermission(context) -> MicPermission.GRANTED
                asked && !activity.canAskForMic() -> MicPermission.BLOCKED
                else -> MicPermission.ASK
            }
        }
    }
}

/** The voice bottom sheet: listening, permission, errors, keyboard input, review and clarification. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSheetHost(viewModel: VoiceViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current

    val locale = LocalConfiguration.current.locales[0]
    LaunchedEffect(locale) { viewModel.setLanguage(locale.toLang()) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.onPermissionResult(granted, blocked = !granted && !activity.canAskForMic())
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (hasMicPermission(context)) viewModel.onPermissionGrantedInSettings()
    }

    val sheet = state.sheet
    VoiceHaptics(sheet)
    if (sheet == VoiceSheet.Hidden) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val micPermission = rememberMicPermission(state.microphonePermissionAsked)
    val actions = VoiceSheetActions(
        onAllowMicrophone = {
            viewModel.onPermissionRequested()
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        onOpenAppSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            )
        },
        onStop = viewModel::stop,
        onAcceptPartial = viewModel::acceptPartial,
        onRetry = { viewModel.onMicClick(micPermission()) },
        onKeyboard = viewModel::openKeyboard,
        onSubmitText = viewModel::submitText,
        onDownloadLanguage = viewModel::downloadLanguage,
        onClose = {
            scope.launch { sheetState.hide() }.invokeOnCompletion { viewModel.dismiss() }
        },
        onToggleDraft = viewModel::toggleDraft,
        onDraftDate = viewModel::setDraftDate,
        onDraftDrug = viewModel::setDraftDrug,
        onDraftNote = viewModel::setDraftNote,
        onCorrect = { viewModel.startCorrection(micPermission()) },
        onSaveReview = viewModel::saveReview,
        onChooseWeight = viewModel::chooseWeight,
        onSaveAsNote = viewModel::saveAsNote,
    )

    ModalBottomSheet(
        onDismissRequest = viewModel::dismiss,
        sheetState = sheetState,
        shape = DogShapes.sheet,
        // White cards on the review sheet sit on the page background, as in the mockup.
        containerColor = if (sheet is VoiceSheet.Confirm) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surface,
    ) {
        VoiceSheetContent(state = state, actions = actions, animate = animationsEnabled())
    }
}

/** A short vibration when the microphone opens and when recording ends; no sounds. */
@Composable
private fun VoiceHaptics(sheet: VoiceSheet) {
    val view = LocalView.current
    val recording = sheet is VoiceSheet.Listening && sheet.ready && !sheet.processing
    var wasRecording by remember { mutableStateOf(false) }
    LaunchedEffect(recording) {
        if (recording != wasRecording) {
            view.performHapticFeedback(
                if (recording) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.GESTURE_END
            )
            wasRecording = recording
        }
    }
}

/** False when the user turned animations off ("Remove animations" sets the animator scale to 0). */
@Composable
private fun animationsEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
}

@Composable
fun VoiceSheetContent(
    state: VoiceUiState,
    actions: VoiceSheetActions,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = Dimens.space20, end = Dimens.space20, bottom = Dimens.space24)
    ) {
        val keyboard = stringResource(R.string.voice_keyboard)
        val again = stringResource(R.string.voice_again)
        when (val sheet = state.sheet) {
            VoiceSheet.Hidden -> Unit
            is VoiceSheet.Listening -> ListeningContent(sheet, modeLabel(state), actions, animate)
            is VoiceSheet.Permission -> if (sheet.blocked) {
                MessageContent(
                    title = stringResource(R.string.voice_permission_title),
                    body = stringResource(R.string.voice_permission_blocked_body),
                    primary = stringResource(R.string.voice_permission_settings) to actions.onOpenAppSettings,
                    secondary = keyboard to { actions.onKeyboard("") },
                )
            } else {
                MessageContent(
                    title = stringResource(R.string.voice_permission_title),
                    body = stringResource(R.string.voice_permission_body),
                    primary = stringResource(R.string.voice_permission_allow) to actions.onAllowMicrophone,
                    secondary = keyboard to { actions.onKeyboard("") },
                )
            }
            VoiceSheet.Unavailable -> MessageContent(
                title = stringResource(R.string.voice_unavailable_title),
                body = stringResource(R.string.voice_unavailable_body),
                primary = keyboard to { actions.onKeyboard("") },
            )
            is VoiceSheet.LanguageDownload -> if (sheet.started) {
                MessageContent(
                    title = stringResource(R.string.voice_downloading_title),
                    body = stringResource(R.string.voice_downloading_body),
                    primary = keyboard to { actions.onKeyboard("") },
                    secondary = again to actions.onRetry,
                )
            } else {
                MessageContent(
                    title = stringResource(R.string.voice_download_title),
                    body = stringResource(R.string.voice_download_body),
                    primary = stringResource(R.string.voice_download_action) to actions.onDownloadLanguage,
                    secondary = keyboard to { actions.onKeyboard("") },
                )
            }
            is VoiceSheet.Failed -> FailedContent(sheet.error, actions)
            is VoiceSheet.Typing -> TypingContent(
                initialText = sheet.text,
                voiceAvailable = state.mode != VoiceMode.UNAVAILABLE,
                actions = actions,
            )
            is VoiceSheet.Confirm -> ConfirmContent(sheet.review, state.procedureTypes, actions)
            is VoiceSheet.ClarifyWeight -> ClarifyWeightContent(sheet, state.mode != VoiceMode.UNAVAILABLE, actions)
            is VoiceSheet.ClarifyNothing -> ClarifyNothingContent(sheet, actions)
        }
    }
}

@Composable
private fun modeLabel(state: VoiceUiState): String? {
    val lang = stringResource(if (state.lang == Lang.RU) R.string.voice_lang_ru else R.string.voice_lang_en)
    return when (state.mode) {
        VoiceMode.ON_DEVICE -> stringResource(R.string.voice_mode_on_device, lang)
        VoiceMode.PREFER_OFFLINE -> stringResource(R.string.voice_mode_system, lang)
        VoiceMode.UNAVAILABLE -> null
    }
}

@Composable
private fun SheetTitle(text: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        trailing?.invoke()
    }
}

@Composable
private fun ListeningContent(
    sheet: VoiceSheet.Listening,
    modeLabel: String?,
    actions: VoiceSheetActions,
    animate: Boolean,
) {
    SheetTitle(stringResource(if (sheet.processing) R.string.voice_processing else R.string.voice_listening)) {
        if (modeLabel != null) {
            Text(
                text = modeLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .padding(horizontal = Dimens.space12, vertical = Dimens.space4),
            )
        }
    }
    Spacer(Modifier.height(Dimens.space24))
    LiveText(partial = sheet.partial, listening = !sheet.processing)
    Spacer(Modifier.height(Dimens.space32))
    VoiceWave(rmsDb = sheet.rmsDb, active = animate && sheet.ready && !sheet.processing)
    Spacer(Modifier.height(Dimens.space24))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconButton(R.drawable.ic_close, stringResource(R.string.voice_cancel), onClick = actions.onClose)
        StopButton(onClick = actions.onStop)
        RoundIconButton(
            icon = R.drawable.ic_check,
            description = stringResource(R.string.voice_done),
            onClick = actions.onAcceptPartial,
            enabled = sheet.partial.isNotBlank(),
        )
    }
    Spacer(Modifier.height(Dimens.space32))
    Examples(onPick = null)
    Spacer(Modifier.height(Dimens.space16))
    Text(
        text = stringResource(R.string.voice_silence_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The live transcript; the newest word stays grey while it may still change. */
@Composable
private fun LiveText(partial: String, listening: Boolean) {
    val colors = MaterialTheme.colorScheme
    val text = if (partial.isBlank()) {
        AnnotatedString(stringResource(R.string.voice_listening_placeholder))
    } else {
        val settled = if (listening) partial.substringBeforeLast(' ', missingDelimiterValue = "") else partial
        buildAnnotatedString {
            append(settled)
            withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append(partial.substring(settled.length)) }
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = if (partial.isBlank()) colors.onSurfaceVariant else colors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun RoundIconButton(
    icon: Int,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
        modifier = Modifier.size(56.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = description)
        }
    }
}

@Composable
private fun StopButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(116.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(92.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_stop),
                    contentDescription = stringResource(R.string.voice_stop),
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}

/** Example phrases; tappable (to fill the text field) only when [onPick] is given. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Examples(onPick: ((String) -> Unit)?) {
    Text(
        text = stringResource(R.string.voice_examples_title),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Dimens.space12))
    val examples = listOf(
        stringResource(R.string.voice_example_1),
        stringResource(R.string.voice_example_2),
        stringResource(R.string.voice_example_3),
        stringResource(R.string.voice_example_4),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Dimens.space8),
        verticalArrangement = Arrangement.spacedBy(Dimens.space8),
    ) {
        examples.forEach { example ->
            val border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
            val content: @Composable () -> Unit = {
                Text(
                    text = example,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = Dimens.space12, vertical = Dimens.space8),
                )
            }
            if (onPick != null) {
                Surface(onClick = { onPick(example) }, shape = DogShapes.chip, border = border, content = content)
            } else {
                Surface(shape = DogShapes.chip, border = border, content = content)
            }
        }
    }
}

@Composable
private fun MessageContent(
    title: String,
    body: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>? = null,
) {
    SheetTitle(title)
    Spacer(Modifier.height(Dimens.space12))
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(Dimens.space24))
    SheetButtons(primary, secondary)
}

@Composable
internal fun SheetButtons(primary: Pair<String, () -> Unit>, secondary: Pair<String, () -> Unit>?) {
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space12), modifier = Modifier.fillMaxWidth()) {
        if (secondary != null) {
            OutlinedButton(
                onClick = secondary.second,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = Dimens.minTouchTarget),
            ) { Text(secondary.first, textAlign = TextAlign.Center) }
        }
        Button(
            onClick = primary.second,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = Dimens.minTouchTarget),
        ) { Text(primary.first, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun FailedContent(error: VoiceError, actions: VoiceSheetActions) {
    val keyboard = stringResource(R.string.voice_keyboard) to { actions.onKeyboard("") }
    val again = stringResource(R.string.voice_again) to actions.onRetry
    when (error) {
        VoiceError.NO_MATCH -> MessageContent(
            stringResource(R.string.voice_error_no_match_title),
            stringResource(R.string.voice_error_no_match_body),
            primary = again,
            secondary = keyboard,
        )
        // Without the language pack, trying again won't help: the keyboard comes first.
        VoiceError.OFFLINE_UNAVAILABLE -> MessageContent(
            stringResource(R.string.voice_error_offline_title),
            stringResource(R.string.voice_error_offline_body),
            primary = keyboard,
            secondary = again,
        )
        VoiceError.BUSY -> MessageContent(
            stringResource(R.string.voice_error_busy_title),
            stringResource(R.string.voice_error_busy_body),
            primary = again,
            secondary = keyboard,
        )
        VoiceError.PERMISSION, VoiceError.OTHER -> MessageContent(
            stringResource(R.string.voice_error_other_title),
            stringResource(R.string.voice_error_other_body),
            primary = again,
            secondary = keyboard,
        )
    }
}

@Composable
private fun TypingContent(initialText: String, voiceAvailable: Boolean, actions: VoiceSheetActions) {
    var value by rememberSaveable(initialText, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialText, selection = TextRange(initialText.length)))
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    SheetTitle(stringResource(R.string.voice_typing_title))
    Spacer(Modifier.height(Dimens.space16))
    OutlinedTextField(
        value = value,
        // Multi-line so long phrases wrap; Enter submits instead of adding a line.
        onValueChange = { if ('\n' in it.text) actions.onSubmitText(it.text.replace('\n', ' ')) else value = it },
        placeholder = { Text(stringResource(R.string.voice_typing_placeholder)) },
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { actions.onSubmitText(value.text) }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
    )
    Spacer(Modifier.height(Dimens.space16))
    Examples(onPick = { example -> value = TextFieldValue(example, selection = TextRange(example.length)) })
    Spacer(Modifier.height(Dimens.space24))
    SheetButtons(
        primary = stringResource(R.string.voice_done) to { actions.onSubmitText(value.text) },
        secondary = if (voiceAvailable) stringResource(R.string.voice_speak) to actions.onRetry else null,
    )
}

@Preview(showBackground = true)
@Composable
private fun ListeningPreview() {
    DogTrackerTheme {
        VoiceSheetContent(
            state = VoiceUiState(
                sheet = VoiceSheet.Listening(partial = "дал таблетку от клещей вчера веч", rmsDb = 6f, ready = true),
                mode = VoiceMode.ON_DEVICE,
                lang = Lang.RU,
            ),
            actions = VoiceSheetActions(),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PermissionPreview() {
    DogTrackerTheme {
        VoiceSheetContent(
            state = VoiceUiState(sheet = VoiceSheet.Permission(blocked = false), mode = VoiceMode.ON_DEVICE, lang = Lang.RU),
            actions = VoiceSheetActions(),
        )
    }
}
