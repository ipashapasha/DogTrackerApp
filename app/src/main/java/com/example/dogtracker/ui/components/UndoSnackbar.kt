package com.example.dogtracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.example.dogtracker.R
import com.example.dogtracker.ui.theme.DogShapes
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.theme.Dimens
import kotlinx.coroutines.withTimeoutOrNull

/** How long "Записал: … / Отменить" stays on screen (handoff: 5 s). */
const val UNDO_TIMEOUT_MILLIS = 5_000L

/**
 * Shows an undo snackbar for [UNDO_TIMEOUT_MILLIS] (longer if accessibility services ask for it)
 * and returns true if the user tapped the action.
 */
suspend fun SnackbarHostState.showUndo(
    message: String,
    actionLabel: String,
    accessibilityManager: AccessibilityManager?,
): Boolean {
    val timeout = accessibilityManager?.calculateRecommendedTimeoutMillis(
        UNDO_TIMEOUT_MILLIS, containsIcons = true, containsText = true, containsControls = true
    ) ?: UNDO_TIMEOUT_MILLIS
    val result = withTimeoutOrNull(timeout) {
        showSnackbar(message, actionLabel, duration = SnackbarDuration.Indefinite)
    }
    return result == SnackbarResult.ActionPerformed
}

/**
 * Shows the undo snackbar for [message] (keyed by it) and reports the outcome exactly once.
 * If the effect is cancelled first (a newer message, or the screen left composition, e.g. a tab
 * switch), that counts as dismissed, so a stale "Отменить" never comes back later.
 */
@Composable
fun <T : Any> UndoSnackbarEffect(
    message: T,
    text: String,
    snackbarHostState: SnackbarHostState,
    onUndo: (T) -> Unit,
    onDismissed: (T) -> Unit,
) {
    val action = stringResource(R.string.undo_action)
    val accessibilityManager = LocalAccessibilityManager.current
    val currentOnUndo by rememberUpdatedState(onUndo)
    val currentOnDismissed by rememberUpdatedState(onDismissed)
    LaunchedEffect(message) {
        var undone = false
        try {
            undone = snackbarHostState.showUndo(text, action, accessibilityManager)
        } finally {
            if (undone) currentOnUndo(message) else currentOnDismissed(message)
        }
    }
}

/** Dark "Записал: …" bar with a green check and an "Отменить" action. */
@Composable
fun UndoSnackbar(data: SnackbarData, modifier: Modifier = Modifier) {
    Snackbar(
        modifier = modifier.padding(horizontal = Dimens.screenEdge, vertical = Dimens.space8),
        shape = DogShapes.field,
        containerColor = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        action = data.visuals.actionLabel?.let { label ->
            {
                TextButton(onClick = data::performAction) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.inversePrimary,
                    )
                }
            }
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.space12),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = DogTrackerTheme.extendedColors.inversePositive,
            )
            Text(data.visuals.message, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
