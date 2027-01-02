package com.example.dogtracker.ui.components

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.example.dogtracker.R
import com.example.dogtracker.data.settings.AppLanguage

/** "Eng / Рус" on the Pet tab and in onboarding; shows the language the app is in now. */
@Composable
fun LanguageToggle(modifier: Modifier = Modifier) {
    val activity = LocalActivity.current
    val current = if (LocalConfiguration.current.locales[0].language == "ru") "ru" else "en"
    SegmentedToggle(
        options = listOf("en" to stringResource(R.string.language_en), "ru" to stringResource(R.string.language_ru)),
        selected = current,
        onSelect = { tag -> if (tag != current && activity != null) AppLanguage.set(activity, tag) },
        modifier = modifier,
    )
}
