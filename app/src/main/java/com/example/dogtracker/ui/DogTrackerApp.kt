package com.example.dogtracker.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import com.example.dogtracker.R
import com.example.dogtracker.ui.components.FloatingNavBar
import com.example.dogtracker.ui.components.FloatingNavBarHeight
import com.example.dogtracker.ui.components.FloatingNavBarMargin
import com.example.dogtracker.ui.components.NavBarItem
import com.example.dogtracker.ui.components.UndoSnackbar
import com.example.dogtracker.ui.components.VoiceBar
import com.example.dogtracker.ui.components.VoiceBarHeight
import com.example.dogtracker.ui.dog.DogScreen
import com.example.dogtracker.parser.Lang
import com.example.dogtracker.ui.history.HistoryScreen
import com.example.dogtracker.ui.onboarding.OnboardingScreen
import com.example.dogtracker.ui.onboarding.OnboardingStep
import com.example.dogtracker.ui.onboarding.OnboardingViewModel
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.today.TodayScreen
import com.example.dogtracker.ui.voice.CaptureMode
import com.example.dogtracker.ui.voice.VoiceSavedSnackbarEffect
import com.example.dogtracker.ui.voice.VoiceSheetHost
import com.example.dogtracker.ui.voice.VoiceViewModel
import com.example.dogtracker.ui.voice.rememberMicPermission
import kotlinx.serialization.Serializable

@Serializable
data object TodayRoute

@Serializable
data object HistoryRoute

@Serializable
data object DogRoute

private enum class TopLevelDestination(
    val route: Any,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
) {
    TODAY(TodayRoute, R.string.tab_today, R.drawable.ic_today),
    HISTORY(HistoryRoute, R.string.tab_history, R.drawable.ic_history),
    DOG(DogRoute, R.string.tab_dog, R.drawable.ic_dog),
}

/** Tabs with the voice bar above the navigation (the mockups show it on Today and History). */
private val voiceTabs = setOf(TopLevelDestination.TODAY, TopLevelDestination.HISTORY)

// Material "fade through" for switching between top-level tabs.
private const val FADE_OUT_MILLIS = 90
private const val FADE_IN_MILLIS = 210
private val tabEnter: EnterTransition =
    fadeIn(tween(FADE_IN_MILLIS, delayMillis = FADE_OUT_MILLIS)) +
        scaleIn(tween(FADE_IN_MILLIS, delayMillis = FADE_OUT_MILLIS), initialScale = 0.96f)
private val tabExit: ExitTransition = fadeOut(tween(FADE_OUT_MILLIS))

@Composable
fun DogTrackerApp(
    voiceViewModel: VoiceViewModel = viewModel(factory = VoiceViewModel.Factory),
    onboardingViewModel: OnboardingViewModel = viewModel(factory = OnboardingViewModel.Factory),
) {
    val showOnboarding by onboardingViewModel.show.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val currentLocale by rememberUpdatedState(locale)
    LaunchedEffect(voiceViewModel, onboardingViewModel) {
        voiceViewModel.captures.collect { phrase ->
            onboardingViewModel.onPhrase(phrase, if (currentLocale.language == "ru") Lang.RU else Lang.EN)
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val selectedIndex = TopLevelDestination.entries.indexOfFirst { destination ->
        currentDestination?.hierarchy?.any { it.hasRoute(destination.route::class) } == true
    }

    val showVoiceBar = TopLevelDestination.entries.getOrNull(selectedIndex) in voiceTabs
    val voiceState by voiceViewModel.uiState.collectAsStateWithLifecycle()
    val micPermission = rememberMicPermission(voiceState.microphonePermissionAsked)

    // The bars float over the content, so screens pad their scrollable content to clear them.
    val navBarSpace = FloatingNavBarHeight + FloatingNavBarMargin * 2 +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentPadding = PaddingValues(bottom = navBarSpace)
    val voiceContentPadding = PaddingValues(bottom = navBarSpace + VoiceBarHeight + FloatingNavBarMargin)
    val snackbarHostState = remember { SnackbarHostState() }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when (showOnboarding) {
            // Still loading: keep the background so Today doesn't flash before onboarding.
            null -> Unit
            true -> OnboardingScreen(
                viewModel = onboardingViewModel,
                onSpeak = { step ->
                    val mode = if (step == OnboardingStep.PROFILE) CaptureMode.PROFILE else CaptureMode.LAST_DONE
                    voiceViewModel.capture(mode, micPermission())
                },
            )
            false -> MainTabs(
                navController = navController,
                selectedIndex = selectedIndex,
                showVoiceBar = showVoiceBar,
                contentPadding = contentPadding,
                voiceContentPadding = voiceContentPadding,
                snackbarHostState = snackbarHostState,
                onVoice = { voiceViewModel.onMicClick(micPermission()) },
                onKeyboard = { voiceViewModel.openKeyboard() },
            )
        }

        VoiceSheetHost(voiceViewModel)
        VoiceSavedSnackbarEffect(
            message = voiceState.saved,
            snackbarHostState = snackbarHostState,
            onUndo = voiceViewModel::undo,
            onDismissed = voiceViewModel::undoDismissed,
        )
    }
}

@Composable
private fun BoxScope.MainTabs(
    navController: NavHostController,
    selectedIndex: Int,
    showVoiceBar: Boolean,
    contentPadding: PaddingValues,
    voiceContentPadding: PaddingValues,
    snackbarHostState: SnackbarHostState,
    onVoice: () -> Unit,
    onKeyboard: () -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = TodayRoute,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        enterTransition = { tabEnter },
        exitTransition = { tabExit },
        popEnterTransition = { tabEnter },
        popExitTransition = { tabExit },
    ) {
        composable<TodayRoute> {
            TodayScreen(contentPadding = voiceContentPadding, snackbarHostState = snackbarHostState)
        }
        composable<HistoryRoute> {
            HistoryScreen(contentPadding = voiceContentPadding, snackbarHostState = snackbarHostState)
        }
        composable<DogRoute> {
            DogScreen(contentPadding = contentPadding, onRecordWeight = onVoice, snackbarHostState = snackbarHostState)
        }
    }

    AnimatedVisibility(
        visible = showVoiceBar,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = FloatingNavBarHeight + FloatingNavBarMargin * 2),
    ) {
        VoiceBar(onVoice = onVoice, onKeyboard = onKeyboard)
    }

    FloatingNavBar(
        items = TopLevelDestination.entries.map { NavBarItem(stringResource(it.label), it.icon) },
        selectedIndex = selectedIndex,
        onSelect = { index ->
            navController.navigate(TopLevelDestination.entries[index].route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding(),
    )

    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(
                bottom = (if (showVoiceBar) voiceContentPadding else contentPadding).calculateBottomPadding(),
            ),
    ) { data -> UndoSnackbar(data) }
}

@Preview(showBackground = true)
@Composable
private fun DogTrackerAppPreview() {
    DogTrackerTheme {
        DogTrackerApp()
    }
}
