package com.example.dogtracker.widget

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.core.net.toUri
import androidx.glance.color.ColorProvider
import com.example.dogtracker.MainActivity
import com.example.dogtracker.R
import com.example.dogtracker.ui.theme.ErrorDark
import com.example.dogtracker.ui.theme.ErrorLight
import com.example.dogtracker.ui.theme.OnPrimaryDark
import com.example.dogtracker.ui.theme.OnPrimaryLight
import com.example.dogtracker.ui.theme.OnSurfaceDark
import com.example.dogtracker.ui.theme.OnSurfaceLight
import com.example.dogtracker.ui.theme.OnSurfaceVariantDark
import com.example.dogtracker.ui.theme.OnSurfaceVariantLight
import com.example.dogtracker.ui.theme.PositiveDark
import com.example.dogtracker.ui.theme.PositiveLight
import com.example.dogtracker.ui.theme.PrimaryDark
import com.example.dogtracker.ui.theme.PrimaryLight

/**
 * Widget text colors: the app's tokens, light or dark by the phone's theme. Drawables use the same
 * tokens as color resources (values/values-night).
 */
internal object WidgetColors {
    val onSurface = ColorProvider(day = OnSurfaceLight, night = OnSurfaceDark)
    val onSurfaceVariant = ColorProvider(day = OnSurfaceVariantLight, night = OnSurfaceVariantDark)
    val primary = ColorProvider(day = PrimaryLight, night = PrimaryDark)
    val onPrimary = ColorProvider(day = OnPrimaryLight, night = OnPrimaryDark)
    val error = ColorProvider(day = ErrorLight, night = ErrorDark)
    val positive = ColorProvider(day = PositiveLight, night = PositiveDark)
}

/** Links from the widgets into the app (docs/widgets): an explicit intent, so no other app can send them. */
internal object WidgetLinks {
    const val VOICE = "telltail://voice"
    fun today(eventId: Long? = null) = "telltail://today" + (eventId?.let { "?event=$it" } ?: "")
    const val TODAY_MONTH = "telltail://today?view=month"
    fun history(date: java.time.LocalDate) = "telltail://history?date=$date"

    fun intent(context: Context, link: String): Intent =
        Intent(Intent.ACTION_VIEW, link.toUri(), context, MainActivity::class.java)
            // An open app gets the link in onNewIntent rather than being restarted.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

/** The widget's background: system corner radius on Android 12+, 24 dp from the drawable on 11. */
internal fun GlanceModifier.widgetBackground(): GlanceModifier {
    val background = appWidgetBackground().background(ImageProvider(R.drawable.widget_background))
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        background.cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        background
    }
}

/** The round 56 dp microphone button: opens the app on "Слушаю" (the widget itself can't record). */
@Composable
internal fun MicButton(context: Context, label: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier
            .size(MIC_SIZE)
            .background(ImageProvider(R.drawable.widget_mic_button))
            .cornerRadius(MIC_SIZE / 2)
            .clickable(actionStartActivity(WidgetLinks.intent(context, WidgetLinks.VOICE)))
            .semantics { contentDescription = label },
    ) {
        Image(ImageProvider(R.drawable.widget_ic_mic), contentDescription = null, modifier = GlanceModifier.size(24.dp))
    }
}

internal val MIC_SIZE = 56.dp
internal val WIDGET_PADDING = 16.dp
