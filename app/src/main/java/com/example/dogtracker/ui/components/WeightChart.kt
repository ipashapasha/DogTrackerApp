package com.example.dogtracker.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.dogtracker.ui.dog.WeightPoint
import com.example.dogtracker.ui.theme.Dimens
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private const val GRID_LINES = 3

/**
 * The year's weights as a line on Canvas, the latest point highlighted, month labels below
 * (handoff: WeightChart). [description] is read by TalkBack instead of the drawing.
 */
@Composable
fun WeightChart(
    points: List<WeightPoint>,
    today: LocalDate,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val start = today.minusYears(1)
    val totalDays = ChronoUnit.DAYS.between(start, today).toFloat()
    val minGrams = points.minOf { it.grams }
    val maxGrams = points.maxOf { it.grams }
    // Keep a flat line off the edges and small changes readable.
    val padding = maxOf((maxGrams - minGrams) / 5, 200)
    val low = minGrams - padding
    val high = maxGrams + padding

    Column(modifier.semantics { contentDescription = description }) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
        ) {
            val dot = 5.dp.toPx()
            val left = dot
            val right = size.width - dot
            repeat(GRID_LINES) { i ->
                val y = size.height * i / (GRID_LINES - 1)
                drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            fun position(point: WeightPoint) = Offset(
                x = left + (right - left) * (ChronoUnit.DAYS.between(start, point.date) / totalDays),
                y = size.height * (1 - (point.grams - low).toFloat() / (high - low)),
            )
            val path = Path()
            points.forEachIndexed { i, point ->
                val p = position(point)
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(
                path,
                color = colors.primary,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawCircle(colors.primary, radius = dot, center = position(points.last()))
        }
        Spacer(Modifier.height(Dimens.space12))
        MonthLabels(start, today)
    }
}

/** Five labels across the year, like "янв апр июл окт дек" in the mockup. */
@Composable
private fun MonthLabels(start: LocalDate, end: LocalDate) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "LLL"), locale) }
    val months = listOf(0L, 3L, 6L, 9L).map { start.plusMonths(it) } + end
    Row(Modifier.fillMaxWidth()) {
        months.forEachIndexed { i, month ->
            Text(
                text = formatter.format(month).removeSuffix("."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = when (i) {
                    0 -> TextAlign.Start
                    months.lastIndex -> TextAlign.End
                    else -> TextAlign.Center
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
