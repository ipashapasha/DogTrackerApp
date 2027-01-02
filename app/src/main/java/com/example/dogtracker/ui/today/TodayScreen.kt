package com.example.dogtracker.ui.today

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.db.displayEmoji
import com.example.dogtracker.data.repo.DueItem
import com.example.dogtracker.domain.calendar.CalendarPeriod
import com.example.dogtracker.domain.calendar.CalendarView
import com.example.dogtracker.domain.calendar.DayMark
import com.example.dogtracker.reminders.hasNotificationPermission
import com.example.dogtracker.reminders.notificationsAllowed
import com.example.dogtracker.ui.components.DogAvatar
import com.example.dogtracker.ui.components.DueCard
import com.example.dogtracker.ui.components.DueRow
import com.example.dogtracker.ui.components.DueRowGroup
import com.example.dogtracker.ui.components.NotificationsOffBanner
import com.example.dogtracker.ui.components.SectionHeader
import com.example.dogtracker.ui.components.ShortDateFormatter
import com.example.dogtracker.ui.components.UndoSnackbarEffect
import com.example.dogtracker.ui.components.procedureName
import com.example.dogtracker.ui.components.rememberShortDateFormatter
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.theme.DogTrackerTheme
import java.time.LocalDate

@Composable
fun TodayScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    /** The app-wide host, shared with voice records, so only one "Записал" bar shows at a time. */
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    /** The calendar widget's month was tapped: show this month's calendar. */
    monthRequested: Boolean = false,
    onMonthShown: () -> Unit = {},
    viewModel: TodayViewModel = viewModel(factory = TodayViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Re-checked on resume: the user may have just changed it in system settings.
    var notificationsOn by remember { mutableStateOf(notificationsAllowed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notificationsOn = notificationsAllowed(context) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsOn = notificationsAllowed(context)
        viewModel.onNotificationPermissionHandled()
    }

    val calendarMarks by viewModel.calendarMarks.collectAsStateWithLifecycle()
    // The calendar's view and period live here, so they survive rotation (docs/calendar.md).
    var calendarView by rememberSaveable { mutableStateOf(CalendarView.WEEK) }
    var calendarAnchor by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(monthRequested) {
        if (!monthRequested) return@LaunchedEffect
        calendarView = CalendarView.MONTH
        calendarAnchor = null
        onMonthShown()
    }

    state?.let { current ->
        val calendarPeriod = CalendarPeriod.of(calendarView, calendarAnchor?.let(LocalDate::ofEpochDay) ?: current.today)
        LaunchedEffect(calendarPeriod) { viewModel.showCalendarPeriod(calendarPeriod) }
        LaunchedEffect(current.requestNotificationPermission) {
            if (!current.requestNotificationPermission) return@LaunchedEffect
            if (hasNotificationPermission(context)) {
                viewModel.onNotificationPermissionHandled()
            } else {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        TodayContent(
            state = current,
            onMarkDone = viewModel::markDone,
            calendarPeriod = calendarPeriod,
            calendarMarks = calendarMarks,
            onCalendarPeriodChange = { period ->
                calendarView = period.view
                calendarAnchor = period.anchor.toEpochDay()
            },
            modifier = modifier,
            contentPadding = contentPadding,
            // Only after we've asked: before that, a banner would nag about something never offered.
            showNotificationsOff = !notificationsOn && current.notificationPermissionAsked,
            onOpenNotificationSettings = { context.startActivity(notificationSettingsIntent(context)) },
        )
        DoneSnackbarEffect(
            message = current.undo,
            today = current.today,
            snackbarHostState = snackbarHostState,
            onUndo = viewModel::undo,
            onDismissed = viewModel::undoDismissed,
        )
    }
}

@Composable
private fun DoneSnackbarEffect(
    message: DoneMessage?,
    today: LocalDate,
    snackbarHostState: SnackbarHostState,
    onUndo: (DoneMessage) -> Unit,
    onDismissed: (DoneMessage) -> Unit,
) {
    if (message == null) return
    val locale = LocalConfiguration.current.locales[0]
    val rawName = procedureName(message.procedureType)
    // Built-in names are title-cased; mid-sentence they read better in lower case ("Записал: когти").
    val name = if (message.procedureType.builtIn != null) rawName.replaceFirstChar { it.lowercase(locale) } else rawName
    val nextDate = rememberShortDateFormatter().dayMonth(message.nextDueDate, today)
    UndoSnackbarEffect(
        message = message,
        text = stringResource(R.string.undo_recorded_today, name, nextDate),
        snackbarHostState = snackbarHostState,
        onUndo = onUndo,
        onDismissed = onDismissed,
    )
}

@Composable
fun TodayContent(
    state: TodayUiState,
    onMarkDone: (ProcedureType) -> Unit,
    modifier: Modifier = Modifier,
    /** Null hides the calendar (previews of the list alone). */
    calendarPeriod: CalendarPeriod? = null,
    calendarMarks: Map<LocalDate, List<DayMark>> = emptyMap(),
    onCalendarPeriodChange: (CalendarPeriod) -> Unit = {},
    /** Space taken by the floating navigation bar; content scrolls under it. */
    contentPadding: PaddingValues = PaddingValues(),
    showNotificationsOff: Boolean = false,
    onOpenNotificationSettings: () -> Unit = {},
) {
    val dates = rememberShortDateFormatter()
    val bottomInset = contentPadding.calculateBottomPadding()
    // For the calendar's TalkBack descriptions; only rebuilt when the procedures or the language change.
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val names = remember(state.sections, locale) {
        state.sections.all.associate { it.item.procedureType.id to procedureName(context, it.item.procedureType) }
    }
    var calendarHeight by remember { mutableIntStateOf(0) }

    BoxWithConstraints(modifier.fillMaxSize()) {
        // The calendar stays pinned while the list scrolls, unless it would take more than half the
        // screen (month view on a small phone, large fonts): then it scrolls away with the list.
        val pinCalendar = calendarHeight <= constraints.maxHeight / 2
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Dimens.screenEdge,
                end = Dimens.screenEdge,
                top = Dimens.space24,
                bottom = bottomInset + Dimens.space24,
            ),
        ) {
            item(key = "header") {
                TodayHeader(dog = state.dog, today = state.today, dates = dates)
                Spacer(Modifier.height(Dimens.space24))
                Text(
                    text = stringResource(R.string.today_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            }
            if (calendarPeriod != null) {
                val calendar: @Composable () -> Unit = {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(top = Dimens.space16, bottom = Dimens.space8)
                            .onSizeChanged { calendarHeight = it.height },
                    ) {
                        TodayCalendar(
                            period = calendarPeriod,
                            today = state.today,
                            marks = calendarMarks,
                            names = names,
                            onPeriodChange = onCalendarPeriodChange,
                        )
                    }
                }
                if (pinCalendar) stickyHeader(key = "calendar") { calendar() } else item(key = "calendar") { calendar() }
            }
            if (showNotificationsOff) {
                item(key = "notifications-off") {
                    NotificationsOffBanner(
                        onOpenSettings = onOpenNotificationSettings,
                        modifier = Modifier.padding(top = Dimens.space16),
                    )
                }
            }

            val sections = state.sections
            cardSection(
                key = "overdue",
                title = R.string.section_overdue,
                titleColor = { MaterialTheme.colorScheme.error },
                entries = sections.overdue,
            ) { entry ->
                DueCard(
                    title = procedureName(entry.item.procedureType),
                    subtitle = overdueSubtitle(entry, state.today, dates),
                    emoji = entry.item.procedureType.displayEmoji,
                    overdue = true,
                    onMarkDone = { onMarkDone(entry.item.procedureType) },
                )
            }
            cardSection(
                key = "week",
                title = R.string.section_this_week,
                entries = sections.thisWeek,
            ) { entry ->
                DueCard(
                    title = procedureName(entry.item.procedureType),
                    subtitle = upcomingSubtitle(entry, dates),
                    emoji = entry.item.procedureType.displayEmoji,
                    overdue = false,
                    onMarkDone = { onMarkDone(entry.item.procedureType) },
                )
            }
            rowSection(key = "later", title = R.string.section_later, entries = sections.later) { entry ->
                DueRow(
                    title = procedureName(entry.item.procedureType),
                    trailingText = dates.dayMonth(entry.item.dueDate!!, state.today),
                    emoji = entry.item.procedureType.displayEmoji,
                )
            }
            rowSection(key = "never", title = R.string.section_never_done, entries = sections.neverDone) { entry ->
                DueRow(
                    title = procedureName(entry.item.procedureType),
                    onMarkDone = { onMarkDone(entry.item.procedureType) },
                    emoji = entry.item.procedureType.displayEmoji,
                )
            }
        }

    }
}

private fun LazyListScope.sectionHeader(
    key: String,
    title: Int,
    titleColor: @Composable () -> Color,
) {
    item(key = "$key-header") {
        SectionHeader(
            text = stringResource(title),
            color = titleColor(),
            modifier = Modifier.padding(top = Dimens.space24, bottom = Dimens.space12),
        )
    }
}

private fun LazyListScope.cardSection(
    key: String,
    title: Int,
    entries: List<DueEntry>,
    titleColor: @Composable () -> Color = { MaterialTheme.colorScheme.onSurfaceVariant },
    card: @Composable (DueEntry) -> Unit,
) {
    if (entries.isEmpty()) return
    sectionHeader(key, title, titleColor)
    items(entries, key = { "$key-${it.item.procedureType.id}" }) { entry ->
        Box(Modifier.padding(bottom = Dimens.space12)) { card(entry) }
    }
}

private fun LazyListScope.rowSection(
    key: String,
    title: Int,
    entries: List<DueEntry>,
    row: @Composable (DueEntry) -> Unit,
) {
    if (entries.isEmpty()) return
    sectionHeader(key, title) { MaterialTheme.colorScheme.onSurfaceVariant }
    item(key = "$key-group") {
        DueRowGroup(rows = entries.map { entry -> { row(entry) } })
    }
}

private fun notificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

@Composable
private fun TodayHeader(dog: DogHeader?, today: LocalDate, dates: ShortDateFormatter) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = dates.capitalize(dates.weekdayDayMonth(today)),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (dog != null) {
            Spacer(Modifier.height(Dimens.space16))
            DogHeaderRow(dog)
        }
    }
}

@Composable
private fun DogHeaderRow(dog: DogHeader) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DogAvatar(name = dog.name, photo = dog.photo, size = 56.dp)
        Spacer(Modifier.width(Dimens.space16))
        Column(Modifier.weight(1f)) {
            Text(dog.name, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            val subtitle = dogSubtitle(dog)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun dogSubtitle(dog: DogHeader): String {
    val locale = LocalConfiguration.current.locales[0]
    val parts = listOfNotNull(
        dog.breed,
        dog.ageYears?.let { pluralStringResource(R.plurals.dog_age_years, it, it) }
            ?: dog.ageMonths?.let { pluralStringResource(R.plurals.dog_age_months, it, it) },
        dog.weightGrams?.let { stringResource(R.string.weight_kg, String.format(locale, "%.1f", it / 1000.0)) },
    )
    return parts.joinToString(stringResource(R.string.list_separator))
}

/** "нужно было 30 дек · 2 дня назад". */
@Composable
private fun overdueSubtitle(entry: DueEntry, today: LocalDate, dates: ShortDateFormatter): String {
    val daysAgo = -entry.daysUntil!!.toInt()
    val relative = if (daysAgo == 1) {
        stringResource(R.string.due_yesterday)
    } else {
        pluralStringResource(R.plurals.due_days_ago, daysAgo, daysAgo)
    }
    val was = stringResource(R.string.due_was, dates.dayMonth(entry.item.dueDate!!, today))
    return was + stringResource(R.string.list_separator) + relative
}

/** "сегодня", "завтра" or "вт, 5 янв · через 4 дня". */
@Composable
private fun upcomingSubtitle(entry: DueEntry, dates: ShortDateFormatter): String {
    val days = entry.daysUntil!!.toInt()
    return when (days) {
        0 -> stringResource(R.string.due_today)
        1 -> stringResource(R.string.due_tomorrow)
        else -> dates.weekdayDayMonth(entry.item.dueDate!!) +
            stringResource(R.string.list_separator) +
            pluralStringResource(R.plurals.due_in_days, days, days)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F2, heightDp = 800)
@Composable
private fun TodayContentPreview() {
    val today = LocalDate.of(2027, 1, 1)
    fun item(id: Long, builtIn: BuiltInProcedure, due: LocalDate?) = DueItem(
        procedureType = ProcedureType(id = id, dogId = 1, builtIn = builtIn, intervalDays = builtIn.defaultIntervalDays),
        dueDate = due,
        lastDoneOn = null,
        isPlanned = false,
    )
    DogTrackerTheme {
        TodayContent(
            state = TodayUiState(
                today = today,
                dog = DogHeader("Арчи", "бордер-колли", ageYears = 3, ageMonths = null, weightGrams = 18_400),
                sections = DueSections.from(
                    listOf(
                        item(1, BuiltInProcedure.FLEA_TICK, LocalDate.of(2026, 12, 30)),
                        item(2, BuiltInProcedure.DEWORM, LocalDate.of(2027, 1, 5)),
                        item(3, BuiltInProcedure.BATH, LocalDate.of(2027, 1, 18)),
                        item(4, BuiltInProcedure.VACCINE, LocalDate.of(2027, 3, 14)),
                        item(5, BuiltInProcedure.NAILS, null),
                    ),
                    today,
                ),
            ),
            onMarkDone = {},
        )
    }
}
