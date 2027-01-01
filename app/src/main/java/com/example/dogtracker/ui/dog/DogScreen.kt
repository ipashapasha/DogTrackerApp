package com.example.dogtracker.ui.dog

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.example.dogtracker.BuildConfig
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.R
import com.example.dogtracker.ui.components.ScreenPlaceholder
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.theme.Dimens

@Composable
fun DogScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    ScreenPlaceholder(
        title = stringResource(R.string.dog_title),
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        // Debug builds only: run the daily reminder check without waiting for 10:00.
        if (BuildConfig.DEBUG) {
            OutlinedButton(
                onClick = {
                    (context.applicationContext as DogTrackerApplication).container.reminderScheduler.runNow()
                },
                modifier = Modifier.padding(top = Dimens.space24),
            ) {
                Text(stringResource(R.string.debug_run_reminders))
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F5F2)
@Composable
private fun DogScreenPreview() {
    DogTrackerTheme {
        DogScreen()
    }
}
