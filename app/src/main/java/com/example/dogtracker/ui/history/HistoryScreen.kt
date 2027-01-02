package com.example.dogtracker.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.Event
import com.example.dogtracker.data.db.EventKind
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.db.displayEmoji
import com.example.dogtracker.ui.components.ProcedureEmoji
import com.example.dogtracker.ui.components.SectionHeader
import com.example.dogtracker.ui.components.ShortDateFormatter
import com.example.dogtracker.ui.components.SwipeActionsRow
import com.example.dogtracker.ui.components.UndoSnackbarEffect
import com.example.dogtracker.ui.components.procedureName
import com.example.dogtracker.ui.components.rememberShortDateFormatter
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.voice.kgText
import com.example.dogtracker.ui.voice.timeFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    /** The app-wide host, so the "Удалил … / Отменить" bar sits above the voice bar. */
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    /** A day tapped in the calendar widget: the list scrolls to it once. */
    scrollToDate: LocalDate? = null,
    onScrolledToDate: () -> Unit = {},
    viewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val current = state ?: return
    HistoryContent(
        state = current,
        onFilter = viewModel::setFilter,
        onEdit = viewModel::startEdit,
        onDelete = viewModel::delete,
        modifier = modifier,
        contentPadding = contentPadding,
        scrollToDate = scrollToDate,
        onScrolledToDate = onScrolledToDate,
    )
    current.editing?.let { item ->
        HistoryEditSheet(
            item = item,
            today = current.today,
            onSave = { at, drug, grams, note -> viewModel.saveEdit(item, at, drug, grams, note) },
            onDismiss = viewModel::cancelEdit,
        )
    }
    DeletedSnackbarEffect(
        message = current.deleted,
        snackbarHostState = snackbarHostState,
        onUndo = viewModel::undoDelete,
        onDismissed = viewModel::deleteDismissed,
    )
}

@Composable
private fun DeletedSnackbarEffect(
    message: DeletedMessage?,
    snackbarHostState: SnackbarHostState,
    onUndo: (DeletedMessage) -> Unit,
    onDismissed: (DeletedMessage) -> Unit,
) {
    if (message == null) return
    val locale = LocalConfiguration.current.locales[0]
    val event = message.item.event
    val text = when (event.kind) {
        EventKind.PROCEDURE -> {
            val name = message.item.type?.let { type ->
                procedureName(type).let { if (type.builtIn != null) it.replaceFirstChar { c -> c.lowercase(locale) } else it }
            }.orEmpty()
            stringResource(R.string.history_deleted, name)
        }
        EventKind.WEIGHT -> stringResource(R.string.history_deleted_weight, kgText(event.weightGrams ?: 0))
        EventKind.NOTE -> stringResource(R.string.history_deleted_note)
    }
    UndoSnackbarEffect(message, text, snackbarHostState, onUndo, onDismissed)
}

@Composable
fun HistoryContent(
    state: HistoryUiState,
    onFilter: (HistoryFilter) -> Unit,
    onEdit: (HistoryItem) -> Unit,
    onDelete: (HistoryItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    scrollToDate: LocalDate? = null,
    onScrolledToDate: () -> Unit = {},
) {
    val dates = rememberShortDateFormatter()
    // Only one row shows its swipe actions at a time.
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(scrollToDate, state.days) {
        val date = scrollToDate ?: return@LaunchedEffect
        HistoryList.indexOfDay(state.days, date)?.let { listState.scrollToItem(it) }
        onScrolledToDate()
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Dimens.screenEdge,
            end = Dimens.screenEdge,
            top = Dimens.space24,
            bottom = contentPadding.calculateBottomPadding() + Dimens.space24,
        ),
    ) {
        item(key = "header") {
            Text(
                text = stringResource(R.string.history_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(Dimens.space16))
            if (!state.noRecords) FilterRow(state.filter, onFilter)
        }

        when {
            state.noRecords -> item(key = "empty") {
                Column(Modifier.padding(top = Dimens.space8)) {
                    Text(
                        stringResource(R.string.placeholder_empty),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(Dimens.space4))
                    Text(
                        stringResource(R.string.history_empty_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            state.days.isEmpty() -> item(key = "empty-filter") {
                Text(
                    text = stringResource(R.string.history_empty_filter),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Dimens.space32),
                )
            }
        }

        state.days.forEach { day ->
            item(key = "day-${day.date}") {
                SectionHeader(
                    text = dayHeader(day.date, state.today, dates),
                    modifier = Modifier.padding(top = Dimens.space24, bottom = Dimens.space12),
                )
            }
            items(day.items, key = { it.event.id }) { item ->
                HistoryRow(
                    item = item,
                    open = openId == item.event.id,
                    onOpenChange = { open ->
                        if (open) openId = item.event.id else if (openId == item.event.id) openId = null
                    },
                    onEdit = {
                        openId = null
                        onEdit(item)
                    },
                    onDelete = {
                        openId = null
                        onDelete(item)
                    },
                    modifier = Modifier
                        .padding(bottom = Dimens.space12)
                        .animateItem(),
                )
            }
        }
    }
}

@Composable
private fun FilterRow(selected: HistoryFilter, onFilter: (HistoryFilter) -> Unit) {
    val labels = mapOf(
        HistoryFilter.ALL to R.string.history_filter_all,
        HistoryFilter.PROCEDURES to R.string.history_filter_procedures,
        HistoryFilter.WEIGHT to R.string.history_filter_weight,
        HistoryFilter.NOTES to R.string.history_filter_notes,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(Dimens.space8),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        labels.forEach { (filter, label) ->
            val isSelected = filter == selected
            Surface(
                selected = isSelected,
                onClick = { onFilter(filter) },
                shape = DogShapes.chip,
                color = if (isSelected) MaterialTheme.colorScheme.inverseSurface else MaterialTheme.colorScheme.surface,
                contentColor = if (isSelected) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurface,
                border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.heightIn(min = Dimens.minTouchTarget),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = Dimens.space16)) {
                    Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

/** "Сегодня", "Вчера, 31 дек", "24 дек". */
@Composable
private fun dayHeader(date: LocalDate, today: LocalDate, dates: ShortDateFormatter): String = when (date) {
    today -> stringResource(R.string.history_today)
    today.minusDays(1) -> stringResource(R.string.history_yesterday, dates.dayMonth(date, today))
    else -> dates.dayMonth(date, today)
}

private val ActionWidth = 96.dp

@Composable
private fun HistoryRow(
    item: HistoryItem,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = historyTitle(item)
    val editLabel = stringResource(R.string.history_edit)
    val deleteLabel = stringResource(R.string.history_delete)
    SwipeActionsRow(
        open = open,
        onOpenChange = onOpenChange,
        actionsWidth = ActionWidth * 2,
        shape = DogShapes.card,
        modifier = modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(editLabel) { onEdit(); true },
                CustomAccessibilityAction(deleteLabel) { onDelete(); true },
            )
        },
        actions = {
            SwipeAction(editLabel, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface, onEdit)
            SwipeAction(deleteLabel, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, onDelete)
        },
    ) {
        Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = Dimens.cardPadding, top = Dimens.space12, bottom = Dimens.space12, end = Dimens.space4),
            ) {
                ProcedureEmoji(historyEmoji(item))
                Spacer(Modifier.width(Dimens.space12))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    item.noteText?.let { note ->
                        Text(
                            text = stringResource(R.string.quoted, note),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = historySubtitle(item),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MoreMenu(title, editLabel, deleteLabel, onEdit, onDelete)
            }
        }
    }
}

@Composable
private fun RowScope.SwipeAction(
    label: String,
    background: Color,
    content: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = background,
        contentColor = content,
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

@Composable
private fun MoreMenu(title: String, editLabel: String, deleteLabel: String, onEdit: () -> Unit, onDelete: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                painterResource(R.drawable.ic_more),
                contentDescription = stringResource(R.string.history_more, title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(editLabel) }, onClick = { expanded = false; onEdit() })
            DropdownMenuItem(
                text = { Text(deleteLabel, color = MaterialTheme.colorScheme.error) },
                onClick = { expanded = false; onDelete() },
            )
        }
    }
}

/** The record's emoji: its procedure's, the scales for a weight, a memo for a note. */
internal fun historyEmoji(item: HistoryItem): String = when (item.event.kind) {
    EventKind.PROCEDURE -> item.type?.displayEmoji ?: CareCategory.CARE.emoji
    EventKind.WEIGHT -> CareCategory.WEIGHT.emoji
    EventKind.NOTE -> NOTE_EMOJI
}

private const val NOTE_EMOJI = "📝"

/** "Когти", "Вес 18,6 кг", "Заметка". */
@Composable
internal fun historyTitle(item: HistoryItem): String = when (item.event.kind) {
    EventKind.PROCEDURE -> item.type?.let { procedureName(it) }.orEmpty()
    EventKind.WEIGHT -> stringResource(R.string.voice_weight_title, kgText(item.event.weightGrams ?: 0))
    EventKind.NOTE -> stringResource(R.string.voice_draft_note)
}

/** "09:12 · голосом · мильбемакс", "20:00 · голосом · +0,2 кг за месяц". */
@Composable
private fun historySubtitle(item: HistoryItem): String {
    val locale = LocalConfiguration.current.locales[0]
    val event = item.event
    val source = stringResource(
        when (event.source) {
            EventSource.VOICE -> R.string.history_source_voice
            EventSource.TAP -> R.string.history_source_tap
            EventSource.TEXT -> R.string.history_source_text
            EventSource.SCAN -> R.string.history_source_scan
        }
    )
    val change = item.weightChange?.let { change ->
        val sign = when {
            change.grams > 0 -> "+"
            change.grams < 0 -> "−"
            else -> "±"
        }
        val kg = sign + stringResource(R.string.weight_kg, String.format(locale, "%.1f", abs(change.grams) / 1000.0))
        stringResource(if (change.overMonth) R.string.history_weight_month else R.string.history_weight_previous, kg)
    }
    val parts = listOfNotNull(timeFormatter(locale).format(item.localAt), source, event.drug?.takeIf { item.showsDrug }, event.rawValue, change)
    return parts.joinToString(stringResource(R.string.list_separator))
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F2, heightDp = 800)
@Composable
private fun HistoryContentPreview() {
    val today = LocalDate.of(2027, 1, 1)
    fun event(id: Long, kind: EventKind, at: String, source: EventSource, typeId: Long? = null, grams: Int? = null, note: String? = null) =
        Event(
            id = id, dogId = 1, kind = kind, procedureTypeId = typeId, at = Instant.parse(at), weightGrams = grams,
            note = note, source = source, createdAt = Instant.parse(at),
        )
    val types = listOf(
        ProcedureType(id = 1, dogId = 1, builtIn = BuiltInProcedure.NAILS, intervalDays = 28),
        ProcedureType(id = 2, dogId = 1, builtIn = BuiltInProcedure.FLEA_TICK, intervalDays = 30),
        ProcedureType(id = 3, dogId = 1, builtIn = BuiltInProcedure.BATH, intervalDays = 21),
    )
    val events = listOf(
        event(1, EventKind.PROCEDURE, "2027-01-01T09:12:00Z", EventSource.VOICE, typeId = 1),
        event(2, EventKind.PROCEDURE, "2026-12-31T20:00:00Z", EventSource.VOICE, typeId = 2),
        event(3, EventKind.WEIGHT, "2026-12-31T19:00:00Z", EventSource.VOICE, grams = 18_600),
        event(4, EventKind.PROCEDURE, "2026-12-24T10:00:00Z", EventSource.TAP, typeId = 3),
        event(5, EventKind.NOTE, "2026-12-24T09:00:00Z", EventSource.VOICE, note = "хромал на переднюю лапу после прогулки"),
        event(6, EventKind.WEIGHT, "2026-11-30T19:00:00Z", EventSource.TAP, grams = 18_400),
    )
    DogTrackerTheme {
        HistoryContent(
            state = HistoryUiState(
                today = today,
                days = HistoryList.build(events, types, HistoryFilter.ALL, ZoneOffset.UTC),
                noRecords = false,
            ),
            onFilter = {},
            onEdit = {},
            onDelete = {},
        )
    }
}
