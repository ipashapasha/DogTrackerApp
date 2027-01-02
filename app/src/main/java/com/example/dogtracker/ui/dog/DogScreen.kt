package com.example.dogtracker.ui.dog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.dogtracker.BuildConfig
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.db.displayEmoji
import com.example.dogtracker.domain.profile.PetIdentifiers
import com.example.dogtracker.ui.components.DogAvatar
import com.example.dogtracker.ui.components.LanguageToggle
import com.example.dogtracker.ui.components.ProcedureEmoji
import com.example.dogtracker.ui.components.SectionHeader
import com.example.dogtracker.ui.components.WeightChart
import com.example.dogtracker.ui.components.birthDateText
import com.example.dogtracker.ui.components.intervalText
import com.example.dogtracker.ui.components.procedureName
import com.example.dogtracker.ui.history.WeightChange
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.voice.kgText
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun DogScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    /** Opens the voice sheet; a bare number said there is taken as the weight. */
    onRecordWeight: () -> Unit = {},
    /** Opens the passport scan. */
    onScanPassport: () -> Unit = {},
    /** The app-wide host, for "Копия сохранена". */
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    viewModel: DogViewModel = viewModel(factory = DogViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var confirmingRestore by rememberSaveable { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME)) { uri ->
        uri?.let { viewModel.exportBackup(it.toString()) }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importBackup(it.toString()) }
    }
    DogNoticeEffect(notice, snackbarHostState, onShown = viewModel::noticeShown)
    if (confirmingRestore) {
        AlertDialog(
            onDismissRequest = { confirmingRestore = false },
            title = { Text(stringResource(R.string.backup_restore_title)) },
            text = { Text(stringResource(R.string.backup_restore_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingRestore = false
                    // Some file managers label JSON as plain text or binary.
                    importLauncher.launch(arrayOf(BACKUP_MIME, "text/plain", "application/octet-stream"))
                }) { Text(stringResource(R.string.backup_restore_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingRestore = false }) { Text(stringResource(R.string.voice_cancel)) }
            },
        )
    }
    val fileName = stringResource(R.string.backup_file_name, state?.today?.toString().orEmpty())

    val current = state ?: return
    var editingProfile by rememberSaveable { mutableStateOf(false) }
    var editingProcedureId by rememberSaveable { mutableStateOf<Long?>(null) }
    var addingProcedure by rememberSaveable { mutableStateOf(false) }

    DogContent(
        state = current,
        onEditProfile = { editingProfile = true },
        onRecordWeight = onRecordWeight,
        onEditProcedure = { editingProcedureId = it.id },
        onAddProcedure = { addingProcedure = true },
        onSaveBackup = { exportLauncher.launch(fileName) },
        onRestoreBackup = { confirmingRestore = true },
        onScanPassport = onScanPassport,
        modifier = modifier,
        contentPadding = contentPadding,
    )

    if (editingProfile) {
        ProfileEditSheet(
            dog = current.dog,
            onSave = {
                viewModel.saveProfile(it)
                editingProfile = false
            },
            onDismiss = { editingProfile = false },
        )
    }
    current.procedures.firstOrNull { it.id == editingProcedureId }?.let { type ->
        ProcedureSheet(
            type = type,
            onSave = { name, days, category, emoji ->
                viewModel.updateProcedure(type, days, name, category, emoji)
                editingProcedureId = null
            },
            onDismiss = { editingProcedureId = null },
        )
    }
    if (addingProcedure) {
        ProcedureSheet(
            type = null,
            onSave = { name, days, category, emoji ->
                viewModel.addProcedure(name.orEmpty(), days, category, emoji)
                addingProcedure = false
            },
            onDismiss = { addingProcedure = false },
        )
    }
}

@Composable
fun DogContent(
    state: DogUiState,
    onEditProfile: () -> Unit,
    onRecordWeight: () -> Unit,
    onEditProcedure: (ProcedureType) -> Unit,
    onAddProcedure: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onSaveBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onScanPassport: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = Dimens.screenEdge, end = Dimens.screenEdge, top = Dimens.space24)
            .padding(bottom = contentPadding.calculateBottomPadding() + Dimens.space24),
    ) {
        ProfileHeader(state.dog, onEditProfile)
        IdentifiersCard(state.dog, onEditProfile)
        Spacer(Modifier.height(Dimens.space16))
        ScanPassportCard(onScanPassport)
        Spacer(Modifier.height(Dimens.space24))
        WeightCard(state, onRecordWeight)
        Spacer(Modifier.height(Dimens.space24))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(stringResource(R.string.dog_procedures), modifier = Modifier.weight(1f))
            TextButton(onClick = onAddProcedure) {
                Text(stringResource(R.string.dog_procedure_add), style = MaterialTheme.typography.titleMedium)
            }
        }
        Spacer(Modifier.height(Dimens.space4))
        ProcedureList(state.procedures, onEditProcedure)
        Spacer(Modifier.height(Dimens.space24))
        LanguageCard()
        Spacer(Modifier.height(Dimens.space24))
        BackupButton(onSaveBackup)
        TextButton(
            onClick = onRestoreBackup,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.minTouchTarget),
        ) { Text(stringResource(R.string.backup_restore), color = MaterialTheme.colorScheme.onSurfaceVariant) }

        // Debug builds only: run the daily reminder check without waiting for 10:00.
        if (BuildConfig.DEBUG) {
            val context = LocalContext.current
            OutlinedButton(
                onClick = {
                    (context.applicationContext as DogTrackerApplication).container.reminderScheduler.runNow()
                },
                modifier = Modifier.padding(top = Dimens.space24),
            ) {
                Text(stringResource(R.string.debug_run_reminders))
            }
        }
    }
}

@Composable
private fun ProfileHeader(dog: Dog, onEdit: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        DogAvatar(name = dog.name, photo = dog.photoUri, size = 56.dp)
        Spacer(Modifier.width(Dimens.space16))
        Column(Modifier.weight(1f)) {
            Text(
                text = dog.name.ifBlank { stringResource(R.string.dog_unnamed) },
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            val details = listOfNotNull(
                dog.breed,
                birthDateText(dog)?.let { stringResource(R.string.dog_born, it) },
            ).joinToString(stringResource(R.string.list_separator))
            if (details.isNotEmpty()) {
                Text(details, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(Dimens.space8))
        OutlinedButton(onClick = onEdit) { Text(stringResource(R.string.dog_edit)) }
    }
}

/** "Сканировать паспорт": fills the profile and history from photos of the passport pages. */
@Composable
private fun ScanPassportCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = DogShapes.card,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 64.dp)
                .padding(horizontal = Dimens.cardPadding, vertical = Dimens.space12),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, DogShapes.icon),
            ) {
                Icon(painterResource(R.drawable.ic_scan), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(Dimens.space16))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.scan_open), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    stringResource(R.string.scan_open_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The chip and tattoo numbers from the passport; only when at least one is known. Tapping edits the profile. */
@Composable
private fun IdentifiersCard(dog: Dog, onEdit: () -> Unit) {
    val rows = listOfNotNull(
        dog.chipNumber?.let { R.string.profile_chip to PetIdentifiers.displayChip(it) },
        dog.tattooNumber?.let { R.string.profile_tattoo to it },
    )
    if (rows.isEmpty()) return
    Spacer(Modifier.height(Dimens.space16))
    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = Dimens.cardPadding))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = stringResource(R.string.dog_edit), onClick = onEdit)
                        .heightIn(min = 56.dp)
                        .padding(horizontal = Dimens.cardPadding, vertical = Dimens.space12),
                ) {
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(Dimens.space12))
                    Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun WeightCard(state: DogUiState, onRecordWeight: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Dimens.cardPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.dog_weight_year),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = onRecordWeight,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(Dimens.minTouchTarget),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_mic), contentDescription = stringResource(R.string.dog_weight_record))
                    }
                }
            }
            val latest = state.latestWeightGrams
            if (latest == null) {
                Spacer(Modifier.height(Dimens.space8))
                Text(
                    text = stringResource(R.string.dog_weight_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                return@Column
            }
            Text(
                text = buildAnnotatedString {
                    append(String.format(locale, "%.1f", latest / 1000.0))
                    withStyle(SpanStyle(fontSize = MaterialTheme.typography.titleMedium.fontSize)) {
                        append("  " + stringResource(R.string.voice_kg) + "  ")
                    }
                },
                style = MaterialTheme.typography.displaySmall.copy(fontFamily = MaterialTheme.typography.headlineLarge.fontFamily),
                color = MaterialTheme.colorScheme.onSurface,
            )
            state.weightChange?.let { WeightChangeText(it) }
            if (state.weights.size >= 2) {
                Spacer(Modifier.height(Dimens.space16))
                WeightChart(
                    points = state.weights,
                    today = state.today,
                    description = stringResource(
                        R.string.dog_weight_chart,
                        kgText(state.weights.minOf { it.grams }),
                        kgText(state.weights.maxOf { it.grams }),
                        kgText(latest),
                    ),
                )
            }
        }
    }
}

@Composable
private fun WeightChangeText(change: WeightChange) {
    val locale = LocalConfiguration.current.locales[0]
    val sign = when {
        change.grams > 0 -> "+"
        change.grams < 0 -> "−"
        else -> "±"
    }
    val value = sign + String.format(locale, "%.1f", abs(change.grams) / 1000.0)
    Text(
        text = stringResource(if (change.overMonth) R.string.dog_weight_month else R.string.dog_weight_previous, value),
        style = MaterialTheme.typography.titleMedium,
        color = DogTrackerTheme.extendedColors.positive,
    )
}

@Composable
private fun ProcedureList(procedures: List<ProcedureType>, onEdit: (ProcedureType) -> Unit) {
    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            procedures.forEachIndexed { index, type ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = Dimens.cardPadding),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.space12),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEdit(type) }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = Dimens.cardPadding, vertical = Dimens.space12),
                ) {
                    ProcedureEmoji(type.displayEmoji)
                    Text(
                        text = procedureName(type),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    // Both sides share the width, so long words don't break mid-word at large font sizes.
                    Text(
                        text = stringResource(R.string.with_chevron, intervalText(type.intervalDays)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F2, heightDp = 900)
@Composable
private fun DogContentPreview() {
    val today = LocalDate.of(2027, 1, 1)
    DogTrackerTheme {
        DogContent(
            state = DogUiState(
                today = today,
                dog = Dog(id = 1, name = "Арчи", breed = "бордер-колли", birthDate = LocalDate.of(2023, 3, 1), birthDayKnown = false),
                weights = (0..11).map { WeightPoint(today.minusMonths(11L - it), 16_000 + it * 240) },
                latestWeightGrams = 18_640,
                weightChange = WeightChange(200, overMonth = true),
                procedures = BuiltInProcedure.entries.mapIndexed { i, kind ->
                    ProcedureType(id = i + 1L, dogId = 1, builtIn = kind, intervalDays = kind.defaultIntervalDays)
                },
            ),
            onEditProfile = {},
            onRecordWeight = {},
            onEditProcedure = {},
            onAddProcedure = {},
        )
    }
}

private const val BACKUP_MIME = "application/json"

/** The dashed "Сохранить копию в файл" button from the mockup. */
@Composable
private fun LanguageCard() {
    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 64.dp)
                .padding(horizontal = Dimens.cardPadding, vertical = Dimens.space12),
        ) {
            Text(
                text = stringResource(R.string.app_language),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            LanguageToggle()
        }
    }
}

@Composable
private fun BackupButton(onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(DogShapes.card)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawRoundRect(
                    color = outline,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(20.dp.toPx()),
                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = Dimens.space16),
    ) {
        Icon(painterResource(R.drawable.ic_download), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(Dimens.space12))
        Text(stringResource(R.string.backup_save), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Success goes to the snackbar; a failure needs reading, so it's a dialog. */
@Composable
private fun DogNoticeEffect(result: DogNotice?, snackbarHostState: SnackbarHostState, onShown: () -> Unit) {
    when (result) {
        null -> Unit
        DogNotice.EXPORTED, DogNotice.RESTORED, DogNotice.PHOTO_FAILED -> {
            val text = stringResource(
                when (result) {
                    DogNotice.EXPORTED -> R.string.backup_saved
                    DogNotice.RESTORED -> R.string.backup_restored
                    else -> R.string.profile_photo_failed
                }
            )
            LaunchedEffect(result) {
                onShown()
                snackbarHostState.showSnackbar(text)
            }
        }
        else -> AlertDialog(
            onDismissRequest = onShown,
            title = { Text(stringResource(R.string.backup_error_title)) },
            text = {
                Text(
                    stringResource(
                        when (result) {
                            DogNotice.NEWER_VERSION -> R.string.backup_error_newer
                            DogNotice.NOT_A_BACKUP -> R.string.backup_error_not_backup
                            else -> R.string.backup_error_io
                        }
                    )
                )
            },
            confirmButton = { TextButton(onClick = onShown) { Text(stringResource(R.string.backup_ok)) } },
        )
    }
}
