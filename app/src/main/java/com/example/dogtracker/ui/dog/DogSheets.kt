package com.example.dogtracker.ui.dog

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.R
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.ui.components.DogAvatar
import com.example.dogtracker.ui.components.ProcedureEmojiChoices
import com.example.dogtracker.ui.components.categoryName
import com.example.dogtracker.ui.components.intervalText
import com.example.dogtracker.ui.components.procedureName
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.theme.DogShapes
import kotlinx.coroutines.launch

private val AvatarSize = 72.dp

/** Name, breed, birth date and photo. The photo comes from the system photo picker (no storage permission). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditSheet(dog: Dog, onSave: (ProfileInput) -> Unit, onDismiss: () -> Unit) {
    val form = remember(dog.id) { ProfileFormState.from(dog) }
    var photo by remember { mutableStateOf<PhotoChange>(PhotoChange.Keep) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photo = PhotoChange.Replace(uri.toString())
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { then() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, shape = DogShapes.sheet) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = Dimens.space20, end = Dimens.space20, bottom = Dimens.space24),
        ) {
            Text(stringResource(R.string.profile_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(Dimens.space16))
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (val change = photo) {
                    is PhotoChange.Replace -> PickedPhoto(change.uri.toUri())
                    PhotoChange.Remove -> DogAvatar(form.name, null, AvatarSize)
                    PhotoChange.Keep -> DogAvatar(form.name, dog.photoUri, AvatarSize)
                }
                Spacer(Modifier.width(Dimens.space16))
                Column {
                    TextButton(onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text(stringResource(R.string.profile_photo_pick)) }
                    val hasPhoto = photo is PhotoChange.Replace || (photo == PhotoChange.Keep && dog.photoUri != null)
                    if (hasPhoto) {
                        TextButton(onClick = { photo = PhotoChange.Remove }) {
                            Text(stringResource(R.string.profile_photo_remove), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            Spacer(Modifier.height(Dimens.space16))
            ProfileForm(form, showWeight = false)
            Spacer(Modifier.height(Dimens.space24))
            SheetActions(
                confirm = stringResource(R.string.history_save),
                enabled = form.name.isNotBlank(),
                onConfirm = { close { onSave(form.toInput(photo)) } },
                onCancel = { close(onDismiss) },
            )
        }
    }
}

@Composable
private fun PickedPhoto(uri: Uri) {
    val store = (LocalContext.current.applicationContext as DogTrackerApplication).container.photoStore
    val px = with(LocalDensity.current) { AvatarSize.roundToPx() }
    val bitmap by produceState<ImageBitmap?>(null, uri) { value = store.loadUri(uri, px)?.asImageBitmap() }
    Box(
        Modifier
            .size(AvatarSize)
            .clip(CircleShape),
    ) {
        bitmap?.let {
            Image(it, stringResource(R.string.profile_photo), contentScale = ContentScale.Crop, modifier = Modifier.size(AvatarSize))
        }
    }
}

/** Interval presets from a week to a year; the exact field takes any number of days. */
private val IntervalPresets = listOf(7, 14, 21, 28, 30, 60, 90, 180, 365)
private const val MAX_INTERVAL_DAYS = 3 * 365

/**
 * Edits a procedure's interval (and a custom one's name, category and emoji), or creates a new
 * procedure when [type] is null. An emoji left unpicked (null) follows the category.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProcedureSheet(
    type: ProcedureType?,
    onSave: (name: String?, intervalDays: Int, category: CareCategory, emoji: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(type?.name.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(type?.category ?: CareCategory.CARE) }
    var emoji by rememberSaveable { mutableStateOf(type?.emoji) }
    var days by rememberSaveable { mutableStateOf((type?.intervalDays ?: 30).toString()) }
    val intervalDays = days.toIntOrNull()?.takeIf { it in 1..MAX_INTERVAL_DAYS }
    val editableName = type == null || type.builtIn == null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { then() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, shape = DogShapes.sheet) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = Dimens.space20, end = Dimens.space20, bottom = Dimens.space24),
        ) {
            Text(
                text = type?.let { procedureName(it) } ?: stringResource(R.string.procedure_new_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(Dimens.space16))
            if (editableName) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.procedure_name_field)) },
                    placeholder = { Text(stringResource(R.string.procedure_new_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = DogShapes.field,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Dimens.space16))
                // Built-ins keep their emoji; the user's own procedures pick one for the lists and the calendar.
                Text(
                    text = stringResource(R.string.procedure_emoji_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Dimens.space8))
                EmojiGrid(selected = emoji ?: category.emoji, onSelect = { emoji = it })
                Spacer(Modifier.height(Dimens.space16))
                // The category decides what a record asks for: a drug (meds, vet) or a note (care).
                Text(
                    text = stringResource(R.string.procedure_category_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Dimens.space8))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Dimens.space8),
                    verticalArrangement = Arrangement.spacedBy(Dimens.space8),
                ) {
                    ProcedureCategories.forEach { option ->
                        SelectChip(
                            text = stringResource(categoryName(option)),
                            selected = category == option,
                            onClick = { category = option },
                        )
                    }
                }
                Spacer(Modifier.height(Dimens.space16))
            }
            Text(
                text = stringResource(R.string.interval_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Dimens.space8))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Dimens.space8),
                verticalArrangement = Arrangement.spacedBy(Dimens.space8),
            ) {
                IntervalPresets.forEach { preset ->
                    SelectChip(text = intervalText(preset), selected = intervalDays == preset, onClick = { days = preset.toString() })
                }
            }
            Spacer(Modifier.height(Dimens.space16))
            OutlinedTextField(
                value = days,
                onValueChange = { days = it.filter(Char::isDigit).take(4) },
                label = { Text(stringResource(R.string.interval_days_field)) },
                singleLine = true,
                isError = intervalDays == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = DogShapes.field,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Dimens.space24))
            SheetActions(
                confirm = stringResource(if (type == null) R.string.procedure_add_action else R.string.history_save),
                enabled = intervalDays != null && (!editableName || name.isNotBlank()),
                onConfirm = { close { onSave(name.takeIf { editableName }, intervalDays!!, category, emoji) } },
                onCancel = { close(onDismiss) },
            )
        }
    }
}

private val ProcedureCategories = listOf(CareCategory.MEDS, CareCategory.CARE, CareCategory.VET)

/** The emoji a custom procedure can take, as a grid of selectable cells. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmojiGrid(selected: String, onSelect: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Dimens.space4),
        verticalArrangement = Arrangement.spacedBy(Dimens.space4),
        modifier = Modifier.selectableGroup(),
    ) {
        ProcedureEmojiChoices.forEach { option ->
            val isSelected = option == selected
            Surface(
                selected = isSelected,
                onClick = { onSelect(option) },
                shape = DogShapes.chip,
                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.size(Dimens.minTouchTarget),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(option, fontSize = 22.sp)
                }
            }
        }
    }
}

@Composable
private fun SelectChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        selected = selected,
        onClick = onClick,
        shape = DogShapes.chip,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.heightIn(min = Dimens.minTouchTarget),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = Dimens.space12)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun SheetActions(confirm: String, enabled: Boolean, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space12), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = Dimens.minTouchTarget),
        ) { Text(stringResource(R.string.voice_cancel)) }
        Button(
            onClick = onConfirm,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = Dimens.minTouchTarget),
        ) { Text(confirm) }
    }
}
