package com.example.dogtracker.ui.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import com.example.dogtracker.domain.calendar.shift
import com.example.dogtracker.domain.calendar.switchTo
import com.example.dogtracker.ui.components.categoryColor
import com.example.dogtracker.ui.components.categoryName
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.theme.Dimens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.abs

/** Swipe this far sideways to go to the next or previous period. */
private val SwipeThreshold = 56.dp

/**
 * The week/month calendar on Today (docs/calendar.md). The period is hoisted so it survives
 * rotation; [names] gives procedure names by id for TalkBack. Tapping a day does nothing yet.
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
    val threshold = with(LocalDensity.current) { SwipeThreshold.toPx() }

    Surface(shape = DogShapes.card, color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier
                .padding(start = 10.dp, end = 10.dp, top = Dimens.space12, bottom = Dimens.space12)
                .pointerInput(Unit) {
                    var drag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = {
                            if (abs(drag) > threshold) currentOnChange(currentPeriod.shift(if (drag < 0) 1 else -1))
                        },
                    ) { _, amount -> drag += amount }
                },
        ) {
            CalendarHeader(period, today, onPeriodChange)
            Spacer(Modifier.height(Dimens.space12))
            WeekdayRow()
            Spacer(Modifier.height(Dimens.space4))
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
            if (period.view == CalendarView.MONTH) {
                Spacer(Modifier.height(Dimens.space8))
                Legend()
            }
        }
    }
}

@Composable
private fun CalendarHeader(period: CalendarPeriod, today: LocalDate, onPeriodChange: (CalendarPeriod) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val week = period.view == CalendarView.WEEK
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        val backToToday = stringResource(R.string.calendar_back_to_today)
        Text(
            text = period.label(locale),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .clickable(onClickLabel = backToToday, role = Role.Button) {
                    onPeriodChange(CalendarPeriod.of(period.view, today))
                }
                .padding(horizontal = Dimens.space4, vertical = Dimens.space12),
        )
        ViewToggle(
            selected = period.view,
            onSelect = { view -> onPeriodChange(period.switchTo(view, today)) },
        )
        IconButton(onClick = { onPeriodChange(period.shift(-1)) }) {
            Icon(
                painterResource(R.drawable.ic_chevron_left),
                contentDescription = stringResource(if (week) R.string.calendar_previous_week else R.string.calendar_previous_month),
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = { onPeriodChange(period.shift(1)) }) {
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = stringResource(if (week) R.string.calendar_next_week else R.string.calendar_next_month),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** "Неделя / Месяц": a track with the selected segment raised on it. */
@Composable
private fun ViewToggle(selected: CalendarView, onSelect: (CalendarView) -> Unit) {
    Row(
        modifier = Modifier
            .background(DogTrackerTheme.extendedColors.segmentedTrack, RoundedCornerShape(12.dp))
            .padding(3.dp)
            .selectableGroup(),
    ) {
        listOf(CalendarView.WEEK to R.string.calendar_week, CalendarView.MONTH to R.string.calendar_month).forEach { (view, label) ->
            val isSelected = view == selected
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                shadowElevation = if (isSelected) 1.dp else 0.dp,
                modifier = Modifier.selectable(selected = isSelected, role = Role.Tab) { onSelect(view) },
            ) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = Dimens.space8),
                )
            }
        }
    }
}

@Composable
private fun WeekdayRow() {
    val locale = LocalConfiguration.current.locales[0]
    Row(Modifier.fillMaxWidth()) {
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 12.dp),
        ) {
            // One mark per category and status; the description still names every procedure.
            marks.distinctBy { it.category to it.status }.take(MAX_MARKS_PER_DAY).forEach { MarkIcon(it) }
        }
    }
}

@Composable
private fun MarkIcon(mark: DayMark) {
    val color = categoryColor(mark.category)
    when (mark.status) {
        MarkStatus.PLANNED -> Box(
            Modifier
                .size(6.dp)
                .background(color, CircleShape),
        )
        MarkStatus.DONE -> CheckMark(color, 11.dp)
        MarkStatus.OVERDUE -> Text(stringResource(R.string.calendar_overdue_symbol), fontSize = 10.sp, lineHeight = 12.sp)
    }
}

@Composable
private fun CheckMark(color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.14f, this@Canvas.size.height * 0.54f)
            lineTo(this@Canvas.size.width * 0.4f, this@Canvas.size.height * 0.78f)
            lineTo(this@Canvas.size.width * 0.88f, this@Canvas.size.height * 0.24f)
        }
        // 2.4 units of a 24-unit icon, as in the mockup.
        drawPath(path, color, style = Stroke(width = this.size.width * 2.4f / 12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** "30 декабря: клещи и блохи, просрочено, сегодня". */
@Composable
private fun dayDescription(date: LocalDate, isToday: Boolean, marks: List<DayMark>, names: Map<Long, String>): String {
    val locale = LocalConfiguration.current.locales[0]
    var text = DateTimeFormatter.ofPattern("d MMMM", locale).format(date)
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

/** Month view only: what the colors and symbols mean. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Dimens.space12, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(Dimens.space4),
        modifier = Modifier.fillMaxWidth(),
    ) {
        listOf(CareCategory.MEDS, CareCategory.CARE, CareCategory.VET, CareCategory.WEIGHT).forEach { category ->
            LegendItem(stringResource(categoryName(category))) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(categoryColor(category), CircleShape),
                )
            }
        }
        LegendItem(stringResource(R.string.calendar_status_done)) { CheckMark(MaterialTheme.colorScheme.onSurfaceVariant, 12.dp) }
        LegendItem(stringResource(R.string.calendar_status_overdue)) {
            Text(stringResource(R.string.calendar_overdue_symbol), fontSize = 11.sp)
        }
    }
}

@Composable
private fun LegendItem(label: String, symbol: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        symbol()
        Spacer(Modifier.width(Dimens.space4))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
