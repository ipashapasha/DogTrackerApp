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

enum class ProfileField { NAME, BREED, BIRTH, WEIGHT, CHIP, TATTOO }

/**
 * Editable profile fields. [voiceFilled] and [scanFilled] mark the ones a phrase or the passport
 * scan filled: they get a blue border until edited.
 */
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
    val scanFilled = mutableStateSetOf<ProfileField>()

    fun filled(field: ProfileField) = field in voiceFilled || field in scanFilled

    /** Typed over: no longer what the voice or the scan gave. */
    fun edited(field: ProfileField) {
        voiceFilled -= field
        scanFilled -= field
    }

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
            onValueChange = { state.name = it; state.edited(ProfileField.NAME) },
            label = stringResource(R.string.profile_name),
            highlighted = state.filled(ProfileField.NAME),
            capitalization = KeyboardCapitalization.Words,
        )
        ProfileTextField(
            value = state.breed,
            onValueChange = { state.breed = it; state.edited(ProfileField.BREED) },
            label = stringResource(R.string.profile_breed),
            highlighted = state.filled(ProfileField.BREED),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space12)) {
            ProfileTextField(
                value = birthDateText(state.birthDate, state.birthDayKnown).orEmpty(),
                onValueChange = {},
                label = stringResource(R.string.profile_birth),
                highlighted = state.filled(ProfileField.BIRTH),
                readOnly = true,
                onClick = { pickingBirth = true },
                modifier = Modifier.weight(1f),
            )
            if (showWeight) {
                ProfileTextField(
                    value = state.weight,
                    onValueChange = { state.weight = it; state.edited(ProfileField.WEIGHT) },
                    label = stringResource(R.string.profile_weight),
                    highlighted = state.filled(ProfileField.WEIGHT),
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
                        state.edited(ProfileField.BIRTH)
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
            onValueChange = { state.chipNumber = it; state.edited(ProfileField.CHIP) },
            label = stringResource(R.string.profile_chip),
            highlighted = state.filled(ProfileField.CHIP),
            keyboardType = KeyboardType.Number,
        )
        ProfileTextField(
            value = state.tattooNumber,
            onValueChange = { state.tattooNumber = it; state.edited(ProfileField.TATTOO) },
            label = stringResource(R.string.profile_tattoo),
            highlighted = state.filled(ProfileField.TATTOO),
            capitalization = KeyboardCapitalization.Characters,
        )
    }
    if (pickingBirth) {
        BirthDateDialog(
            initial = state.birthDate,
            onPicked = {
                state.birthDate = if (state.birthDayKnown) it else it.withDayOfMonth(1)
                state.edited(ProfileField.BIRTH)
                pickingBirth = false
            },
            onDismiss = { pickingBirth = false },
        )
    }
}

/** An outlined field whose border is the accent color while it holds what a phrase or the scan filled. */
@Composable
private fun ProfileTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    highlighted: Boolean,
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
            unfocusedBorderColor = if (highlighted) colors.primary else colors.outlineVariant,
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
