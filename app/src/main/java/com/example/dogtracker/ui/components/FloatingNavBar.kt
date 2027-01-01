package com.example.dogtracker.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.dogtracker.R
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.theme.Dimens

data class NavBarItem(
    val label: String,
    @DrawableRes val icon: Int,
)

/** Height of the bar itself; screens add it (plus margins and insets) to their bottom content padding. */
val FloatingNavBarHeight = 64.dp

/** Gap between the bar and the bottom/side edges of the screen. */
val FloatingNavBarMargin = 12.dp

/**
 * Pill-shaped bottom navigation floating above the content. The selection indicator slides
 * between items; Compose scales the spring by the system animation setting, so with animations
 * turned off it jumps instead.
 */
@Composable
fun FloatingNavBar(
    items: List<NavBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .padding(horizontal = Dimens.screenEdge, vertical = FloatingNavBarMargin)
            .fillMaxWidth()
            .height(FloatingNavBarHeight),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        // The design keeps shadows for the voice button; a floating bar needs one to separate from content.
        shadowElevation = 6.dp,
    ) {
        BoxWithConstraints(Modifier.padding(Dimens.space4)) {
            val itemWidth = maxWidth / items.size
            val indicatorOffset by animateDpAsState(
                targetValue = itemWidth * selectedIndex.coerceAtLeast(0),
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "navIndicator",
            )
            if (selectedIndex >= 0) {
                Box(
                    Modifier
                        .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                        .width(itemWidth)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                )
            }
            Row(Modifier.fillMaxSize().selectableGroup()) {
                items.forEachIndexed { index, item ->
                    NavBarItemView(
                        item = item,
                        selected = index == selectedIndex,
                        onClick = { onSelect(index) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun NavBarItemView(
    item: NavBarItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val iconColor by animateColorAsState(
        if (selected) colors.primary else colors.onSurfaceVariant,
        label = "navIconColor",
    )
    val labelColor by animateColorAsState(
        if (selected) colors.onSurface else colors.onSurfaceVariant,
        label = "navLabelColor",
    )
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(item.icon), contentDescription = null, tint = iconColor)
        CappedFontScale {
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F2)
@Composable
private fun FloatingNavBarPreview() {
    DogTrackerTheme {
        FloatingNavBar(
            items = listOf(
                NavBarItem("Сегодня", R.drawable.ic_today),
                NavBarItem("История", R.drawable.ic_history),
                NavBarItem("Собака", R.drawable.ic_dog),
            ),
            selectedIndex = 0,
            onSelect = {},
        )
    }
}
