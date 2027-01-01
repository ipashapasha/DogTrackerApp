package com.example.dogtracker.ui.history

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.example.dogtracker.R
import com.example.dogtracker.ui.components.ScreenPlaceholder
import com.example.dogtracker.ui.theme.DogTrackerTheme

@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    ScreenPlaceholder(
        title = stringResource(R.string.history_title),
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F2)
@Composable
private fun HistoryScreenPreview() {
    DogTrackerTheme {
        HistoryScreen()
    }
}
