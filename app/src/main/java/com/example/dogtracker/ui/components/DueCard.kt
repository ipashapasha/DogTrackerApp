package com.example.dogtracker.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.dogtracker.R
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.theme.Dimens

/** Upper-case section title, e.g. "ПРОСРОЧЕНО". */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier.semantics { heading() },
    )
}

/** Large card for overdue and this-week procedures, with a one-tap check button. */
@Composable
fun DueCard(
    title: String,
    subtitle: String,
    @DrawableRes icon: Int,
    overdue: Boolean,
    onMarkDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = DogShapes.card,
        colors = CardDefaults.cardColors(containerColor = colors.surface),
    ) {
        Row(
            modifier = Modifier.padding(Dimens.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        color = if (overdue) colors.errorContainer else colors.primaryContainer,
                        shape = DogShapes.icon,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = if (overdue) colors.error else colors.primary,
                )
            }
            Spacer(Modifier.width(Dimens.space16))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (overdue) colors.error else colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(Dimens.space12))
            CheckButton(title = title, onClick = onMarkDone)
        }
    }
}

/** A white card holding [DueRow]s separated by dividers. */
@Composable
fun DueRowGroup(
    modifier: Modifier = Modifier,
    rows: List<@Composable () -> Unit>,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = DogShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        rows.forEachIndexed { index, row ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = Dimens.cardPadding),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            row()
        }
    }
}

/**
 * Compact row for later or never-done procedures: name, then a date or a check button.
 * [dotColor] puts a small dot before the name (the category's color in the calendar).
 */
@Composable
fun DueRow(
    title: String,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    onMarkDone: (() -> Unit)? = null,
    dotColor: Color? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = Dimens.cardPadding, vertical = Dimens.space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.space12),
    ) {
        if (dotColor != null) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(dotColor, CircleShape),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onMarkDone != null) {
            CheckButton(title = title, onClick = onMarkDone, size = Dimens.minTouchTarget)
        }
    }
}

@Composable
fun CheckButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    OutlinedIconButton(
        onClick = onClick,
        modifier = modifier.size(size),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = stringResource(R.string.mark_done, title),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F2)
@Composable
private fun DueCardPreview() {
    DogTrackerTheme {
        Column(Modifier.padding(Dimens.screenEdge), verticalArrangement = Arrangement.spacedBy(Dimens.space12)) {
            DueCard("Клещи и блохи", "нужно было 30 дек · 2 дня назад", R.drawable.ic_flea_tick, overdue = true, onMarkDone = {})
            DueCard("Глистогонное", "вт, 5 янв · через 4 дня", R.drawable.ic_deworm, overdue = false, onMarkDone = {})
            DueRowGroup(
                rows = listOf(
                    { DueRow("Купание", trailingText = "18 янв") },
                    { DueRow("Когти", onMarkDone = {}) },
                )
            )
        }
    }
}
