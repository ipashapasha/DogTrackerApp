package com.example.dogtracker.ui.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dogtracker.R
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.domain.calendar.CalendarPeriod
import com.example.dogtracker.domain.calendar.CalendarView
import com.example.dogtracker.domain.calendar.DayMark
import com.example.dogtracker.domain.calendar.MAX_MARKS_PER_DAY
import com.example.dogtracker.domain.calendar.MarkStatus
import com.example.dogtracker.domain.calendar.label
import com.example.dogtracker.domain.calendar.switchTo
import com.example.dogtracker.ui.components.SegmentedToggle
import com.example.dogtracker.ui.components.categoryName
import com.example.dogtracker.ui.theme.Dimens
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.DogTrackerTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/**
 * The week/month calendar on Today (docs/calendar.md). The period is hoisted so it survives
 * rotation; [names] gives procedure names by id for TalkBack. Tapping a day does nothing yet.
 * Periods are pager pages that follow the finger; tapping the label slides the pager back to today.
 */
@Composable
fun TodayCalendar(
    period: CalendarPeriod,
    today: LocalDate,
    marks: Map<LocalDate, List<DayMark>>,
    names: Map<Long, String>,
    onPeriodChange: (CalendarPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentPeriod by rememberUpdatedState(period)
    val currentOnChange by rememberUpdatedState(onPeriodChange)
    // Weeks and months are paged separately; both pagers live here so the grids can crossfade.
    val pagers = mapOf(
        CalendarView.WEEK to rememberPagerState(initialPage = period.switchTo(CalendarView.WEEK, today).index) {
            CalendarPeriod.count(CalendarView.WEEK)
        },
        CalendarView.MONTH to rememberPagerState(initialPage = period.switchTo(CalendarView.MONTH, today).index) {
            CalendarPeriod.count(CalendarView.MONTH)
        },
    )
    // A view switch puts the other pager on the new period before it shows, so it fades in on the right page.
    val select: (CalendarPeriod) -> Unit = { next ->
        if (next.view != period.view) pagers.getValue(next.view).requestScrollToPage(next.index)
        onPeriodChange(next)
    }
    // The page a swipe settles on becomes the period (and so loads the marks around it).
    pagers.forEach { (view, state) ->
        LaunchedEffect(state) {
            snapshotFlow { state.settledPage }.collect { page ->
                val current = currentPeriod
                if (current.view == view && page != current.index) currentOnChange(CalendarPeriod.at(view, page))
            }
        }
    }
    // The label (back to today) changes the period; slide to it.
    LaunchedEffect(period) {
        val state = pagers.getValue(period.view)
        if (state.currentPage != period.index) state.animateScrollToPage(period.index)
    }

    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = Dimens.space12)) {
            val edges = Modifier.padding(horizontal = 10.dp)
            CalendarHeader(
                period = period,
                shown = CalendarPeriod.at(period.view, pagers.getValue(period.view).currentPage),
                today = today,
                onPeriodChange = select,
                modifier = edges,
            )
            Spacer(Modifier.height(Dimens.space12))
            WeekdayRow(edges)
            Spacer(Modifier.height(Dimens.space4))
            // Week ↔ month: the grids crossfade while the card grows or shrinks to the new height.
            AnimatedContent(
                targetState = period.view,
                transitionSpec = {
                    fadeIn(tween(VIEW_FADE_IN_MILLIS, delayMillis = VIEW_FADE_OUT_MILLIS)) togetherWith
                        fadeOut(tween(VIEW_FADE_OUT_MILLIS)) using
                        SizeTransform { _, _ -> tween(VIEW_RESIZE_MILLIS, easing = FastOutSlowInEasing) }
                },
                contentAlignment = Alignment.TopCenter,
                label = "calendar view",
            ) { view ->
                HorizontalPager(
                    state = pagers.getValue(view),
                    verticalAlignment = Alignment.Top,
                    pageSpacing = Dimens.space16,
                    // Months have 4 to 6 rows: the card grows and shrinks smoothly instead of jumping.
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                ) { page ->
                    PeriodGrid(CalendarPeriod.at(view, page), today, marks, names, edges)
                }
            }
        }
    }
}

private const val VIEW_FADE_OUT_MILLIS = 90
private const val VIEW_FADE_IN_MILLIS = 210
private const val VIEW_RESIZE_MILLIS = 300

@Composable
private fun PeriodGrid(
    period: CalendarPeriod,
    today: LocalDate,
    marks: Map<LocalDate, List<DayMark>>,
    names: Map<Long, String>,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        period.days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    DayCell(
                        date = date,
                        period = period,
                        today = today,
                        marks = marks[date].orEmpty(),
                        names = names,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** [period] is where the toggle and the label start from; [shown] is the page under the finger mid-swipe. */
@Composable
private fun CalendarHeader(
    period: CalendarPeriod,
    shown: CalendarPeriod,
    today: LocalDate,
    onPeriodChange: (CalendarPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        val backToToday = stringResource(R.string.calendar_back_to_today)
        Crossfade(
            targetState = shown.label(locale),
            label = "calendar label",
            modifier = Modifier
                .weight(1f)
                .clickable(onClickLabel = backToToday, role = Role.Button) {
                    onPeriodChange(CalendarPeriod.of(period.view, today))
                }
                .padding(horizontal = Dimens.space4, vertical = Dimens.space12),
        ) { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        SegmentedToggle(
            options = listOf(
                CalendarView.WEEK to stringResource(R.string.calendar_week),
                CalendarView.MONTH to stringResource(R.string.calendar_month),
            ),
            selected = period.view,
            onSelect = { view -> onPeriodChange(period.switchTo(view, today)) },
        )
    }
}

@Composable
private fun WeekdayRow(modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    Row(modifier.fillMaxWidth()) {
        DayOfWeek.entries.forEach { day ->
            Text(
                text = day.getDisplayName(TextStyle.SHORT_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clearAndSetSemantics {},
            )
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    period: CalendarPeriod,
    today: LocalDate,
    marks: List<DayMark>,
    names: Map<Long, String>,
    modifier: Modifier = Modifier,
) {
    val isToday = date == today
    val week = period.view == CalendarView.WEEK
    val circle: Dp = if (week) 36.dp else 30.dp
    val description = dayDescription(date, isToday, marks, names)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .padding(vertical = Dimens.space4)
            .alpha(if (period.isInMainMonth(date)) 1f else 0.4f)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        // At least the circle size; grows with large fonts instead of clipping the number.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .defaultMinSize(minWidth = circle, minHeight = circle)
                .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (week) 15.sp else 13.sp),
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(2.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        val markSize = if (week) 14.dp else 11.dp
        Row(
            horizontalArrangement = Arrangement.spacedBy(1.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = markSize + 2.dp),
        ) {
            // One mark per emoji and status; the description still names every procedure.
            marks.distinctBy { it.emoji to it.status }.take(MAX_MARKS_PER_DAY).forEach { MarkIcon(it, markSize) }
        }
    }
}

/**
 * The procedure's emoji: as is when done, faded when planned, with an error-colored dot in the
 * corner when overdue, so the status shows without relying on the emoji's own colors. Sized in
 * dp: it's a mark, and large fonts already make room by growing the day number.
 */
@Composable
private fun MarkIcon(mark: DayMark, size: Dp) {
    val fontSize = with(LocalDensity.current) { size.toSp() }
    Box(Modifier.size(size + 2.dp), contentAlignment = Alignment.Center) {
        Text(
            text = mark.emoji,
            fontSize = fontSize,
            lineHeight = fontSize,
            style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false)),
            modifier = Modifier.alpha(if (mark.status == MarkStatus.PLANNED) PLANNED_ALPHA else 1f),
        )
        if (mark.status == MarkStatus.OVERDUE) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(size * 0.5f)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .padding(1.dp)
                    .background(MaterialTheme.colorScheme.error, CircleShape),
            )
        }
    }
}

private const val PLANNED_ALPHA = 0.4f

/** "30 декабря: клещи и блохи, просрочено, сегодня". */
@Composable
private fun dayDescription(date: LocalDate, isToday: Boolean, marks: List<DayMark>, names: Map<Long, String>): String {
    val locale = LocalConfiguration.current.locales[0]
    // Up to 42 days on screen, recomposed while swiping: one formatter per language, not one per day and frame.
    var text = remember(locale) { DateTimeFormatter.ofPattern("d MMMM", locale) }.format(date)
    if (marks.isNotEmpty()) {
        val parts = marks.map { mark ->
            val name = mark.typeId?.let(names::get) ?: stringResource(categoryName(CareCategory.WEIGHT))
            val status = stringResource(
                when (mark.status) {
                    MarkStatus.DONE -> R.string.calendar_status_done
                    MarkStatus.PLANNED -> R.string.calendar_status_planned
                    MarkStatus.OVERDUE -> R.string.calendar_status_overdue
                }
            )
            stringResource(R.string.calendar_mark, name, status)
        }
        text = stringResource(R.string.calendar_day_marks, text, parts.joinToString(stringResource(R.string.calendar_marks_separator)))
    }
    return if (isToday) stringResource(R.string.calendar_today, text) else text
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F2)
@Composable
private fun TodayCalendarPreview() {
    val today = LocalDate.of(2027, 1, 1)
    DogTrackerTheme {
        TodayCalendar(
            period = CalendarPeriod.of(CalendarView.MONTH, today),
            today = today,
            marks = mapOf(
                LocalDate.of(2026, 12, 29) to listOf(DayMark(null, CareCategory.WEIGHT, MarkStatus.DONE)),
                LocalDate.of(2026, 12, 30) to listOf(DayMark(1, CareCategory.MEDS, MarkStatus.OVERDUE)),
                today to listOf(DayMark(4, CareCategory.CARE, MarkStatus.DONE)),
                LocalDate.of(2027, 1, 5) to listOf(DayMark(2, CareCategory.MEDS, MarkStatus.PLANNED)),
                LocalDate.of(2027, 1, 18) to listOf(DayMark(5, CareCategory.CARE, MarkStatus.PLANNED)),
            ),
            names = emptyMap(),
            onPeriodChange = {},
            modifier = Modifier.padding(Dimens.screenEdge),
        )
    }
}
