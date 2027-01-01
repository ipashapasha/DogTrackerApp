package com.example.dogtracker.ui.components

import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.flow.drop

private enum class SwipeState { Closed, Open }

/**
 * A row that, swiped towards the start, reveals actions sliding in over its end (they stay
 * until swiped back or used). [open] lets the list keep only one row open; [onOpenChange] reports swipes.
 * The actions must also be reachable another way (a menu, TalkBack custom actions).
 */
@Composable
fun SwipeActionsRow(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    actionsWidth: Dp,
    shape: Shape,
    actions: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val widthPx = with(LocalDensity.current) { actionsWidth.toPx() }
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    val state = remember(widthPx, sign) {
        AnchoredDraggableState(
            initialValue = if (open) SwipeState.Open else SwipeState.Closed,
            anchors = DraggableAnchors {
                SwipeState.Closed at 0f
                SwipeState.Open at sign * widthPx
            },
        )
    }
    LaunchedEffect(open) {
        val target = if (open) SwipeState.Open else SwipeState.Closed
        if (state.settledValue != target) state.animateTo(target)
    }
    val currentOnOpenChange by rememberUpdatedState(onOpenChange)
    LaunchedEffect(state) {
        snapshotFlow { state.settledValue }.drop(1).collect { currentOnOpenChange(it == SwipeState.Open) }
    }

    val offset = state.offset.takeIf { !it.isNaN() } ?: 0f
    val revealed = with(LocalDensity.current) { abs(offset).toDp() }
    Box(
        modifier
            .clip(shape)
            .anchoredDraggable(
                state = state,
                orientation = Orientation.Horizontal,
                flingBehavior = AnchoredDraggableDefaults.flingBehavior(state, positionalThreshold = { it / 2 }),
            ),
    ) {
        content()
        // The actions slide in over the right end of the row, as in the mockup; the title stays in place.
        if (revealed > 0.dp) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .wrapContentWidth(Alignment.End),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(revealed)
                        .clipToBounds()
                        .wrapContentWidth(Alignment.Start, unbounded = true),
                ) {
                    Row(Modifier.requiredWidth(actionsWidth).fillMaxHeight(), content = actions)
                }
            }
        }
    }
}
