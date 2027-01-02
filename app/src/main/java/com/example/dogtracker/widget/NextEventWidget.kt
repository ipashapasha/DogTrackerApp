package com.example.dogtracker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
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
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.R
import com.example.dogtracker.domain.widget.NextEvent
import com.example.dogtracker.ui.components.ShortDateFormatter
import com.example.dogtracker.ui.components.procedureName
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** What the 2×2 widget says, worked out in the app's language before composing. */
internal data class NextEventText(
    val label: String,
    val headline: String,
    val title: String,
    val overdue: Boolean,
    /** Opened by a tap on the text. */
    val link: String,
) {
    companion object {
        /** Past this, a date reads better than "Через N дней". */
        private const val MAX_DAYS_IN_WORDS = 6

        fun from(context: Context, event: NextEvent, today: LocalDate): NextEventText {
            val resources = context.resources
            val locale = resources.configuration.locales[0]
            return when (event) {
                is NextEvent.Overdue -> NextEventText(
                    label = context.getString(R.string.widget_label_overdue),
                    headline = resources.getQuantityString(R.plurals.widget_overdue_days, event.days.toInt(), event.days.toInt()),
                    title = procedureName(context, event.item.procedureType),
                    overdue = true,
                    link = WidgetLinks.today(event.item.procedureType.id),
                )
                is NextEvent.Today -> NextEventText(
                    label = context.getString(R.string.widget_label_today),
                    // Procedures have a day, not a time.
                    headline = context.getString(R.string.widget_today),
                    title = procedureName(context, event.item.procedureType),
                    overdue = false,
                    link = WidgetLinks.today(event.item.procedureType.id),
                )
                is NextEvent.Upcoming -> NextEventText(
                    label = context.getString(R.string.widget_label_next),
                    headline = when {
                        event.days == 1L -> context.getString(R.string.widget_tomorrow)
                        event.days <= MAX_DAYS_IN_WORDS ->
                            resources.getQuantityString(R.plurals.widget_in_days, event.days.toInt(), event.days.toInt())
                        else -> ShortDateFormatter(locale).dayMonth(event.item.dueDate!!, today)
                    },
                    title = procedureName(context, event.item.procedureType),
                    overdue = false,
                    link = WidgetLinks.today(event.item.procedureType.id),
                )
                NextEvent.Nothing -> NextEventText(
                    label = context.getString(R.string.widget_label_next),
                    headline = context.getString(R.string.widget_empty),
                    title = context.getString(R.string.widget_empty_hint),
                    overdue = false,
                    link = WidgetLinks.today(),
                )
            }
        }
    }
}

/**
 * The 2×2 widget (docs/widgets): the most pressing procedure (overdue, today or next) and a
 * button to record by voice. Sized exactly, so large fonts or a small cell drop the title's
 * second line rather than running into the button.
 */
class NextEventWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val next = (context.applicationContext as DogTrackerApplication).container.widgetRepository.observeNextEvent()
        // Loaded before composing, so the widget never shows an empty frame.
        val initial = next.first()
        provideContent {
            // Observed rather than read once: a session outlives the update that started it.
            val state by next.collectAsState(initial)
            // Texts are made while composing, so an update after a language switch redraws them in the new one.
            NextEventContent(context, NextEventText.from(context, state.event, state.today), context.getString(R.string.widget_record_voice))
        }
    }
}

class NextEventWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextEventWidget()
}

@Composable
private fun NextEventContent(context: Context, text: NextEventText, micLabel: String) {
    val size = LocalSize.current
    val fontScale = context.resources.configuration.fontScale
    // Room for the title's second line: a tall enough cell at a moderate font size.
    val titleLines = if (size.height >= TWO_LINE_HEIGHT && fontScale <= 1.3f) 2 else 1
    val wide = size.width >= WIDE

    Box(modifier = GlanceModifier.fillMaxSize().widgetBackground()) {
        // Decorations behind the text: the pale dog in the bottom-left corner, hearts top-right.
        Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
            Image(ImageProvider(R.drawable.widget_dog_face), contentDescription = null, modifier = GlanceModifier.size(faceSize(size)))
        }
        Box(modifier = GlanceModifier.fillMaxSize().padding(top = 8.dp, end = 8.dp), contentAlignment = Alignment.TopEnd) {
            Image(ImageProvider(R.drawable.widget_hearts), contentDescription = null, modifier = GlanceModifier.size(30.dp, 42.dp))
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(WIDGET_PADDING)
                .clickable(actionStartActivity(WidgetLinks.intent(context, text.link))),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.widget_logo), contentDescription = null, modifier = GlanceModifier.size(24.dp))
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    text = text.label.uppercase(context.resources.configuration.locales[0]),
                    maxLines = 1,
                    style = TextStyle(
                        color = if (text.overdue) WidgetColors.error else WidgetColors.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            Text(
                text = text.headline,
                maxLines = 1,
                style = TextStyle(
                    color = if (text.overdue) WidgetColors.error else WidgetColors.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Text(
                text = text.title,
                // Wider than 3 cells the title gets a full line of its own.
                maxLines = if (wide) 1 else titleLines,
                modifier = GlanceModifier.fillMaxWidth(),
                style = TextStyle(color = WidgetColors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            )
        }

        Box(modifier = GlanceModifier.fillMaxSize().padding(WIDGET_PADDING - 2.dp), contentAlignment = Alignment.BottomEnd) {
            MicButton(context, micLabel)
        }
    }
}

/** The dog takes about 60% of the widget's width, as in the mockup. */
private fun faceSize(size: DpSize) = (minOf(size.width, size.height) * 0.62f).coerceAtMost(130.dp)

private val TWO_LINE_HEIGHT = 160.dp
private val WIDE = 250.dp
