package com.example.dogtracker.ui.components

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import com.example.dogtracker.data.settings.AppLanguage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CROSSFADE_MILLIS = 400

/** Switches the app language ("en", "ru") with a crossfade; provided by [LanguageCrossfade]. */
val LocalSwitchLanguage = staticCompositionLocalOf<(String) -> Unit> { {} }

/**
 * Wraps the whole app so a language switch crossfades instead of blinking: the current screen is
 * captured, laid over the app while the language changes underneath, then faded out. The activity
 * handles locale changes itself on Android 13+ (manifest configChanges), so nothing is recreated
 * there; on 11–12 it's recreated, and the new screen fades in instead.
 */
@Composable
fun LanguageCrossfade(content: @Composable () -> Unit) {
    val activity = LocalActivity.current
    val locale = LocalConfiguration.current.locales[0]
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    val snapshotAlpha = remember { Animatable(1f) }
    val contentAlpha = remember { Animatable(if (AppLanguage.consumeRecreatedForSwitch()) 0f else 1f) }

    suspend fun fadeOutSnapshot() {
        snapshotAlpha.animateTo(0f, tween(CROSSFADE_MILLIS))
        snapshot = null
    }

    LaunchedEffect(Unit) { contentAlpha.animateTo(1f, tween(CROSSFADE_MILLIS)) }
    // The new language has been composed underneath: reveal it.
    LaunchedEffect(locale) { if (snapshot != null) fadeOutSnapshot() }

    val switch: (String) -> Unit = { tag ->
        if (activity != null && snapshot == null) {
            scope.launch {
                snapshot = layer.toImageBitmap()
                snapshotAlpha.snapTo(1f)
                AppLanguage.set(activity, tag)
                // Safety net: never leave the picture over the app if no locale change arrives.
                delay(CROSSFADE_MILLIS * 3L)
                if (snapshot != null) fadeOutSnapshot()
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = contentAlpha.value }
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                },
        ) {
            CompositionLocalProvider(LocalSwitchLanguage provides switch, content = content)
        }
        snapshot?.let { picture ->
            Image(
                bitmap = picture,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = snapshotAlpha.value },
            )
        }
    }
}
