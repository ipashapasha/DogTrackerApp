package com.example.dogtracker.ui.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private const val BAR_COUNT = 19

// onRmsChanged reports roughly -2..10 dB.
private const val RMS_MIN = -2f
private const val RMS_RANGE = 12f

/**
 * Bars driven by the microphone level: each new level enters on the right and the history scrolls left.
 * With [active] false (not recording yet, or "remove animations") the bars rest as dots.
 */
@Composable
fun VoiceWave(
    rmsDb: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val levels = remember { mutableStateListOf<Float>().apply { repeat(BAR_COUNT) { add(0f) } } }
    LaunchedEffect(rmsDb, active) {
        if (active) {
            levels.removeAt(0)
            levels.add(((rmsDb - RMS_MIN) / RMS_RANGE).coerceIn(0f, 1f))
        } else {
            levels.indices.forEach { levels[it] = 0f }
        }
    }
    val color = MaterialTheme.colorScheme.primary
    Canvas(
        modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        val barWidth = 6.dp.toPx()
        val gap = 6.dp.toPx()
        val total = BAR_COUNT * barWidth + (BAR_COUNT - 1) * gap
        val startX = (size.width - total) / 2 + barWidth / 2
        val maxHeight = size.height - barWidth
        levels.forEachIndexed { index, level ->
            // Taller in the middle, like the mockup.
            val envelope = 0.35f + 0.65f * sin(PI * (index + 0.5) / BAR_COUNT).toFloat()
            val height = maxHeight * level * envelope
            val x = startX + index * (barWidth + gap)
            val centerY = size.height / 2
            drawLine(
                color = color,
                start = Offset(x, centerY - height / 2),
                end = Offset(x, centerY + height / 2),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}
