package com.example.dogtracker.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dogtracker.R
import com.example.dogtracker.ui.components.LanguageToggle
import com.example.dogtracker.ui.components.procedureName
import com.example.dogtracker.ui.components.rememberShortDateFormatter
import com.example.dogtracker.ui.dog.ProfileForm
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.voice.dayText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private const val STEPS = 2

/** Mockup 0: tell about the dog by voice (step 1), then when each procedure was last done (step 2). */
@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onSpeak: (step: OnboardingStep) -> Unit,
    modifier: Modifier = Modifier,
    onScanPassport: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(enabled = state.step == OnboardingStep.LAST_DONE) { viewModel.back() }

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.screenEdge),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Dimens.space8)) {
                if (state.step == OnboardingStep.LAST_DONE) {
                    TextButton(onClick = viewModel::back) { Text(stringResource(R.string.onboarding_back)) }
                }
                Text(
                    text = stringResource(R.string.onboarding_step, state.step.ordinal + 1, STEPS),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                LanguageToggle()
                TextButton(onClick = viewModel::skip) { Text(stringResource(R.string.onboarding_skip)) }
            }
            Spacer(Modifier.height(Dimens.space16))
            when (state.step) {
                OnboardingStep.PROFILE -> ProfileStep(viewModel, state, onScanPassport)
                OnboardingStep.LAST_DONE -> LastDoneStep(state, viewModel::setLastDone)
            }
            Spacer(Modifier.height(Dimens.space24))
        }

        BottomBar(
            primary = stringResource(if (state.step == OnboardingStep.PROFILE) R.string.onboarding_next else R.string.onboarding_finish),
            enabled = viewModel.form.name.isNotBlank(),
            onPrimary = if (state.step == OnboardingStep.PROFILE) viewModel::next else viewModel::finish,
            onSpeak = { onSpeak(state.step) },
        )
        Text(
            text = stringResource(R.string.onboarding_privacy),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.screenEdge, vertical = Dimens.space12),
        )
    }
}

@Composable
private fun Title(text: String, body: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { heading() },
    )
    Spacer(Modifier.height(Dimens.space12))
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(Dimens.space24))
}

@Composable
private fun YouSaidCard(phrase: String?) {
    phrase ?: return
    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Dimens.cardPadding)) {
            Text(
                stringResource(R.string.onboarding_you_said),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Dimens.space4))
            Text(stringResource(R.string.quoted, phrase), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
    Spacer(Modifier.height(Dimens.space16))
}

@Composable
private fun ProfileStep(viewModel: OnboardingViewModel, state: OnboardingUiState, onScanPassport: () -> Unit) {
    Title(stringResource(R.string.onboarding_profile_title), stringResource(R.string.onboarding_profile_body))
    OutlinedButton(
        onClick = onScanPassport,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.minTouchTarget),
    ) {
        Icon(painterResource(R.drawable.ic_scan), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Dimens.space8))
        Text(stringResource(R.string.scan_onboarding))
    }
    Spacer(Modifier.height(Dimens.space16))
    YouSaidCard(state.phrase)
    ProfileForm(viewModel.form, showWeight = true)
    val form = viewModel.form
    if (form.voiceFilled.isNotEmpty() || form.scanFilled.isNotEmpty()) {
        Spacer(Modifier.height(Dimens.space8))
        Text(
            text = stringResource(if (form.scanFilled.isNotEmpty()) R.string.onboarding_scan_hint else R.string.onboarding_voice_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LastDoneStep(state: OnboardingUiState, onDate: (typeId: Long, LocalDate?) -> Unit) {
    var pickingFor by rememberSaveable { mutableStateOf<Long?>(null) }
    val dates = rememberShortDateFormatter()
    Title(stringResource(R.string.onboarding_last_title), stringResource(R.string.onboarding_last_body))
    YouSaidCard(state.phrase)
    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            state.rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = Dimens.cardPadding))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pickingFor = row.type.id }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = Dimens.cardPadding, vertical = Dimens.space12),
                ) {
                    Text(procedureName(row.type), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    val done = row.lastDone
                    Text(
                        text = stringResource(
                            R.string.with_chevron,
                            done?.let { dayText(it.date, state.today, dates) } ?: stringResource(R.string.onboarding_not_remembered),
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        // Filled by voice: the accent color, like the voice-filled fields on step 1.
                        color = when {
                            done == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            done.filledIn -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
    }
    pickingFor?.let { typeId ->
        LastDoneDialog(
            initial = state.rows.firstOrNull { it.type.id == typeId }?.lastDone?.date,
            today = state.today,
            onPicked = {
                onDate(typeId, it)
                pickingFor = null
            },
            onDismiss = { pickingFor = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LastDoneDialog(initial: LocalDate?, today: LocalDate, onPicked: (LocalDate?) -> Unit, onDismiss: () -> Unit) {
    val todayMillis = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayMillis
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = { state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } },
            ) { Text(stringResource(R.string.voice_done)) }
        },
        dismissButton = { TextButton(onClick = { onPicked(null) }) { Text(stringResource(R.string.onboarding_clear_date)) } },
    ) {
        DatePicker(state = state)
    }
}

@Composable
private fun BottomBar(primary: String, enabled: Boolean, onPrimary: () -> Unit, onSpeak: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(Dimens.space12),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.screenEdge),
    ) {
        Surface(
            onClick = onSpeak,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_mic), contentDescription = stringResource(R.string.onboarding_speak))
            }
        }
        Surface(
            onClick = onPrimary,
            enabled = enabled,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier
                .weight(1f)
                .height(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = primary,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = if (enabled) 1f else 0.5f),
                )
            }
        }
    }
}
