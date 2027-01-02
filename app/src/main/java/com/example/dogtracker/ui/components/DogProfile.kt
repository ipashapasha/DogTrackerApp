package com.example.dogtracker.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.R
import com.example.dogtracker.data.db.Dog
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Loads a stored photo off the main thread, sized for [size]. */
@Composable
fun rememberDogPhoto(photo: String?, size: Dp): ImageBitmap? {
    val store = (LocalContext.current.applicationContext as DogTrackerApplication).container.photoStore
    val px = with(LocalDensity.current) { size.roundToPx() }
    // Shown right away when it's decoded already (the same avatar on another tab), so it doesn't blink.
    val cached = remember(photo, px) { photo?.let { store.cached(it, px)?.asImageBitmap() } }
    val bitmap by produceState(cached, photo, px) {
        value = photo?.let { store.load(it, px)?.asImageBitmap() }
    }
    return bitmap
}

/** The dog's photo in a circle, or the first letter of its name (a paw while unnamed) on the accent background. */
@Composable
fun DogAvatar(name: String, photo: String?, size: Dp, modifier: Modifier = Modifier) {
    val bitmap = rememberDogPhoto(photo, size)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.profile_photo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        } else if (name.isBlank()) {
            Icon(painterResource(R.drawable.ic_dog), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        } else {
            Text(
                text = name.take(1).uppercase(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** "март 2023" when only the month is known, otherwise a full date. */
@Composable
fun birthDateText(dog: Dog): String? = birthDateText(dog.birthDate, dog.birthDayKnown)

@Composable
fun birthDateText(date: LocalDate?, dayKnown: Boolean): String? {
    date ?: return null
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale, dayKnown) {
        if (dayKnown) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
        } else {
            // Stand-alone month name: "март 2023", not "марта 2023".
            DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "LLLLy"), locale)
        }
    }
    return formatter.format(date).removeSuffix(" г.")
}

/** How an interval reads: round weeks, months and a year where they fit, else a count of days. */
sealed interface IntervalWording {
    data object Day : IntervalWording
    data object Week : IntervalWording
    data object Year : IntervalWording
    data class Weeks(val count: Int) : IntervalWording
    data class Months(val count: Int) : IntervalWording
    data class Days(val count: Int) : IntervalWording
}

fun intervalWording(days: Int): IntervalWording = when {
    days == 1 -> IntervalWording.Day
    days == 7 -> IntervalWording.Week
    days == 365 -> IntervalWording.Year
    days % 7 == 0 && days <= 8 * 7 -> IntervalWording.Weeks(days / 7)
    days % 30 == 0 && days >= 60 -> IntervalWording.Months(days / 30)
    else -> IntervalWording.Days(days)
}

/** "каждые 30 дней", "каждые 3 месяца", "каждые 4 недели", "раз в год", as in the mockup. */
@Composable
fun intervalText(days: Int): String = when (val wording = intervalWording(days)) {
    IntervalWording.Day -> stringResource(R.string.interval_day)
    IntervalWording.Week -> stringResource(R.string.interval_week)
    IntervalWording.Year -> stringResource(R.string.interval_year)
    is IntervalWording.Weeks -> pluralStringResource(R.plurals.interval_weeks, wording.count, wording.count)
    is IntervalWording.Months -> pluralStringResource(R.plurals.interval_months, wording.count, wording.count)
    is IntervalWording.Days -> pluralStringResource(R.plurals.interval_days, wording.count, wording.count)
}
