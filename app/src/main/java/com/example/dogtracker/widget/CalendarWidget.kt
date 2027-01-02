package com.example.dogtracker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.R
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.domain.calendar.MarkStatus
import com.example.dogtracker.domain.widget.TwoWeeks
import com.example.dogtracker.domain.widget.WidgetDay
import com.example.dogtracker.ui.components.categoryName
import com.example.dogtracker.ui.components.procedureName
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle

/** A day as the widget shows it, with what TalkBack reads for it. */
internal data class CalendarDayText(val day: WidgetDay, val description: String)

/** The 4×2 widget's texts, worked out in the app's language before composing. */
internal data class CalendarText(
    val month: String,
    val weekdays: List<String>,
    val weeks: List<List<CalendarDayText>>,
    val legendDone: String,
    val legendPlanned: String,
) {
    companion object {
        fun from(context: Context, weeks: TwoWeeks, names: Map<Long, String>): CalendarText {
            val locale = context.resources.configuration.locales[0]
            val dayFormat = DateTimeFormatter.ofPattern("d MMMM", locale)
            fun describe(day: WidgetDay): String {
                var text = dayFormat.format(day.date)
                if (day.marks.isNotEmpty()) {
                    val parts = day.marks.map { mark ->
                        val name = mark.typeId?.let(names::get) ?: context.getString(categoryName(CareCategory.WEIGHT))
                        val status = context.getString(
                            when (mark.status) {
                                MarkStatus.DONE -> R.string.calendar_status_done
                                MarkStatus.PLANNED -> R.string.calendar_status_planned
                                MarkStatus.OVERDUE -> R.string.calendar_status_overdue
                            },
                        )
                        context.getString(R.string.calendar_mark, name, status)
                    }
                    text = context.getString(R.string.calendar_day_marks, text, parts.joinToString(context.getString(R.string.calendar_marks_separator)))
                }
                return if (day.isToday) context.getString(R.string.calendar_today, text) else text
            }
            return CalendarText(
                month = weeks.month.month.getDisplayName(DateTextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) },
                weekdays = DayOfWeek.entries.map { it.getDisplayName(DateTextStyle.SHORT_STANDALONE, locale) },
                weeks = weeks.weeks.map { week -> week.map { CalendarDayText(it, describe(it)) } },
                legendDone = context.getString(R.string.widget_legend_done),
                legendPlanned = context.getString(R.string.widget_legend_plan),
            )
        }
    }
}

/**
 * The 4×2 widget (docs/widgets): this week and the next with one mark per day (done, planned,
 * overdue), and a button to record by voice. A day opens the timeline at it; the month opens
 * Today's calendar in month view.
 */
class CalendarWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as DogTrackerApplication).container
        val calendar = combine(container.widgetRepository.observeTwoWeeks(), container.recordRepository.observeProcedureTypes(), ::Pair)
        // Loaded before composing, so the widget never shows an empty frame.
        val initial = calendar.first()
        provideContent {
            // Observed rather than read once: a session outlives the update that started it.
            val (weeks, types) = calendar.collectAsState(initial).value
            // Texts are made while composing, so an update after a language switch redraws them in the new one.
            val names = types.associate { it.id to procedureName(context, it) }
            CalendarContent(context, CalendarText.from(context, weeks, names), context.getString(R.string.widget_record_voice))
        }
    }
}

class CalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CalendarWidget()
}

private val DAY_CIRCLE = 30.dp

@Composable
private fun CalendarContent(context: Context, text: CalendarText, micLabel: String) {
    val size = LocalSize.current
    val fontScale = context.resources.configuration.fontScale
    // Large fonts or a short cell: the weekday row and the legend make room for the days.
    val roomy = fontScale <= 1.3f && size.height >= 150.dp

    Box(modifier = GlanceModifier.fillMaxSize().widgetBackground()) {
        Column(modifier = GlanceModifier.fillMaxSize().padding(WIDGET_PADDING)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(actionStartActivity(WidgetLinks.intent(context, WidgetLinks.TODAY_MONTH))),
                ) {
                    Image(ImageProvider(R.drawable.widget_logo), contentDescription = null, modifier = GlanceModifier.size(24.dp))
                    Spacer(GlanceModifier.width(8.dp))
                    Text(
                        text = text.month,
                        maxLines = 1,
                        style = TextStyle(color = WidgetColors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    )
                }
                if (roomy) Legend(text)
            }
            Spacer(GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                // The weeks share the height, so a taller cell spreads them out instead of leaving a gap.
                Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                    if (roomy) WeekdayRow(text.weekdays)
                    text.weeks.forEach { week -> WeekRow(context, week, GlanceModifier.defaultWeight()) }
                }
                Spacer(GlanceModifier.width(8.dp))
                Box(modifier = GlanceModifier.fillMaxHeight(), contentAlignment = Alignment.BottomEnd) {
                    MicButton(context, micLabel)
                }
            }
        }
    }
}

@Composable
private fun Legend(text: CalendarText) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(R.drawable.widget_mark_done), contentDescription = null, modifier = GlanceModifier.size(8.dp))
        Spacer(GlanceModifier.width(4.dp))
        Text(text.legendDone, style = TextStyle(color = WidgetColors.onSurfaceVariant, fontSize = 12.sp))
        Spacer(GlanceModifier.width(10.dp))
        Image(ImageProvider(R.drawable.widget_mark_planned), contentDescription = null, modifier = GlanceModifier.size(8.dp))
        Spacer(GlanceModifier.width(4.dp))
        Text(text.legendPlanned, style = TextStyle(color = WidgetColors.onSurfaceVariant, fontSize = 12.sp))
    }
}

@Composable
private fun WeekdayRow(weekdays: List<String>) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 4.dp)) {
        weekdays.forEach { day ->
            Text(
                text = day,
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = WidgetColors.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
            )
        }
    }
}

@Composable
private fun WeekRow(context: Context, week: List<CalendarDayText>, modifier: GlanceModifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        week.forEach { day -> DayCell(context, day, GlanceModifier.defaultWeight()) }
    }
}

@Composable
private fun DayCell(context: Context, day: CalendarDayText, modifier: GlanceModifier) {
    val date = day.day
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clickable(actionStartActivity(WidgetLinks.intent(context, WidgetLinks.history(date.date))))
            .semantics { contentDescription = day.description },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = if (date.isToday) {
                GlanceModifier.size(DAY_CIRCLE).background(ImageProvider(R.drawable.widget_mic_button)).cornerRadius(DAY_CIRCLE / 2)
            } else {
                GlanceModifier.size(DAY_CIRCLE)
            },
        ) {
            Text(
                text = date.date.dayOfMonth.toString(),
                maxLines = 1,
                style = TextStyle(
                    color = when {
                        date.isToday -> WidgetColors.onPrimary
                        date.inMonth -> WidgetColors.onSurface
                        else -> WidgetColors.onSurfaceVariant
                    },
                    fontSize = 15.sp,
                    fontWeight = if (date.isToday) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            )
        }
        Box(modifier = GlanceModifier.size(10.dp), contentAlignment = Alignment.Center) {
            val mark = when (date.mark) {
                MarkStatus.DONE -> R.drawable.widget_mark_done
                MarkStatus.PLANNED -> R.drawable.widget_mark_planned
                MarkStatus.OVERDUE -> R.drawable.widget_mark_overdue
                null -> null
            }
            mark?.let { Image(ImageProvider(it), contentDescription = null, modifier = GlanceModifier.size(if (date.mark == MarkStatus.PLANNED) 8.dp else 6.dp)) }
        }
    }
}
