package com.example.dogtracker.ui.dog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.example.dogtracker.R
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.domain.profile.PetIdentifiers
import com.example.dogtracker.ui.components.birthDateText
import com.example.dogtracker.ui.components.parseKgToGrams
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.theme.DogShapes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

enum class ProfileField { NAME, BREED, BIRTH, WEIGHT }

/** Editable profile fields; [voiceFilled] marks the ones a phrase filled (blue border until edited). */
class ProfileFormState(
    name: String = "",
    breed: String = "",
    birthDate: LocalDate? = null,
    birthDayKnown: Boolean = true,
    weight: String = "",
    chipNumber: String = "",
    tattooNumber: String = "",
) {
    var name by mutableStateOf(name)
    var breed by mutableStateOf(breed)
    var birthDate by mutableStateOf(birthDate)
    var birthDayKnown by mutableStateOf(birthDayKnown)
    var weight by mutableStateOf(weight)
    var chipNumber by mutableStateOf(chipNumber)
    var tattooNumber by mutableStateOf(tattooNumber)
    val voiceFilled = mutableStateSetOf<ProfileField>()

    val weightGrams: Int?
        get() = parseKgToGrams(weight)

    fun toInput(photo: PhotoChange = PhotoChange.Keep) =
        ProfileInput(name, breed, birthDate, birthDayKnown, photo, chipNumber, tattooNumber)

    companion object {
        fun from(dog: Dog) = ProfileFormState(
            name = dog.name,
            breed = dog.breed.orEmpty(),
            birthDate = dog.birthDate,
            birthDayKnown = dog.birthDayKnown,
            chipNumber = dog.chipNumber?.let(PetIdentifiers::displayChip).orEmpty(),
            tattooNumber = dog.tattooNumber.orEmpty(),
        )
    }
}

@Composable
fun ProfileForm(state: ProfileFormState, showWeight: Boolean, modifier: Modifier = Modifier) {
    var pickingBirth by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.space12)) {
        ProfileTextField(
            value = state.name,
            onValueChange = { state.name = it; state.voiceFilled -= ProfileField.NAME },
            label = stringResource(R.string.profile_name),
            voiceFilled = ProfileField.NAME in state.voiceFilled,
            capitalization = KeyboardCapitalization.Words,
        )
        ProfileTextField(
            value = state.breed,
            onValueChange = { state.breed = it; state.voiceFilled -= ProfileField.BREED },
            label = stringResource(R.string.profile_breed),
            voiceFilled = ProfileField.BREED in state.voiceFilled,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space12)) {
            ProfileTextField(
                value = birthDateText(state.birthDate, state.birthDayKnown).orEmpty(),
                onValueChange = {},
                label = stringResource(R.string.profile_birth),
                voiceFilled = ProfileField.BIRTH in state.voiceFilled,
                readOnly = true,
                onClick = { pickingBirth = true },
                modifier = Modifier.weight(1f),
            )
            if (showWeight) {
                ProfileTextField(
                    value = state.weight,
                    onValueChange = { state.weight = it; state.voiceFilled -= ProfileField.WEIGHT },
                    label = stringResource(R.string.profile_weight),
                    voiceFilled = ProfileField.WEIGHT in state.voiceFilled,
                    suffix = stringResource(R.string.voice_kg),
                    keyboardType = KeyboardType.Decimal,
                    isError = state.weight.isNotBlank() && state.weightGrams == null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (state.birthDate != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = Dimens.minTouchTarget)
                    .toggleable(value = !state.birthDayKnown, role = Role.Checkbox) {
                        state.birthDayKnown = !state.birthDayKnown
                        state.voiceFilled -= ProfileField.BIRTH
                    },
            ) {
                Checkbox(checked = !state.birthDayKnown, onCheckedChange = null)
                Text(
                    text = stringResource(R.string.profile_birth_month_only),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = Dimens.space12),
                )
            }
        }
        // From the passport; optional.
        ProfileTextField(
            value = state.chipNumber,
            onValueChange = { state.chipNumber = it },
            label = stringResource(R.string.profile_chip),
            voiceFilled = false,
            keyboardType = KeyboardType.Number,
        )
        ProfileTextField(
            value = state.tattooNumber,
            onValueChange = { state.tattooNumber = it },
            label = stringResource(R.string.profile_tattoo),
            voiceFilled = false,
            capitalization = KeyboardCapitalization.Characters,
        )
    }
    if (pickingBirth) {
        BirthDateDialog(
            initial = state.birthDate,
            onPicked = {
                state.birthDate = if (state.birthDayKnown) it else it.withDayOfMonth(1)
                state.voiceFilled -= ProfileField.BIRTH
                pickingBirth = false
            },
            onDismiss = { pickingBirth = false },
        )
    }
}

/** VoiceFilledField: an outlined field whose border is the accent color while it holds what a phrase filled. */
@Composable
private fun ProfileTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    voiceFilled: Boolean,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    onClick: (() -> Unit)? = null,
    suffix: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    isError: Boolean = false,
) {
    val interactions = remember { MutableInteractionSource() }
    if (onClick != null) {
        // A read-only field opens its picker on tap.
        LaunchedEffect(interactions) {
            interactions.interactions.collect { if (it is PressInteraction.Release) onClick() }
        }
    }
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        readOnly = readOnly,
        singleLine = true,
        isError = isError,
        suffix = suffix?.let { { Text(it) } },
        textStyle = MaterialTheme.typography.titleMedium,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
        interactionSource = interactions,
        shape = DogShapes.field,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = if (voiceFilled) colors.primary else colors.outlineVariant,
            unfocusedContainerColor = colors.surface,
            focusedContainerColor = colors.surface,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirthDateDialog(initial: LocalDate?, onPicked: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val today = LocalDate.now()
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
                onClick = {
                    state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                },
            ) { Text(stringResource(R.string.voice_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.voice_cancel)) } },
    ) {
        DatePicker(state = state)
    }
}
