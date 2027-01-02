package com.example.dogtracker.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.NavBackStackEntry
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
import com.example.dogtracker.ui.components.toLang
import com.example.dogtracker.ui.dog.DogScreen
import com.example.dogtracker.ui.history.HistoryScreen
import com.example.dogtracker.ui.onboarding.OnboardingScreen
import com.example.dogtracker.ui.onboarding.OnboardingStep
import com.example.dogtracker.ui.onboarding.OnboardingViewModel
import com.example.dogtracker.ui.theme.DogTrackerTheme
import com.example.dogtracker.ui.scan.PassportImportSnackbarEffect
import com.example.dogtracker.ui.scan.ScanOrigin
import com.example.dogtracker.ui.scan.ScanScreen
import com.example.dogtracker.ui.scan.ScanViewModel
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

// Switching tabs: the new screen fades in over the old one while both drift a little toward
// the side of the tab that was picked (Material "shared axis X", with a crossfade instead of a blank gap).
private const val TAB_SLIDE_MILLIS = 320
private const val TAB_FADE_IN_MILLIS = 260
private const val TAB_FADE_OUT_MILLIS = 200
private const val TAB_SLIDE_FRACTION = 12
private const val SCAN_SLIDE_MILLIS = 280

private fun NavBackStackEntry.tabIndex() =
    TopLevelDestination.entries.indexOfFirst { tab -> destination.hierarchy.any { it.hasRoute(tab.route::class) } }

/** 1 when moving to a tab on the right, -1 to the left. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabDirection() =
    if (targetState.tabIndex() >= initialState.tabIndex()) 1 else -1

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(): EnterTransition {
    val direction = tabDirection()
    return fadeIn(tween(TAB_FADE_IN_MILLIS, easing = LinearOutSlowInEasing)) +
        slideInHorizontally(tween(TAB_SLIDE_MILLIS, easing = FastOutSlowInEasing)) { direction * it / TAB_SLIDE_FRACTION }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExit(): ExitTransition {
    val direction = tabDirection()
    return fadeOut(tween(TAB_FADE_OUT_MILLIS, easing = FastOutLinearInEasing)) +
        slideOutHorizontally(tween(TAB_SLIDE_MILLIS, easing = FastOutSlowInEasing)) { -direction * it / TAB_SLIDE_FRACTION }
}

/** Screens get their own background so the crossfade doesn't show one screen's text through the other's. */
@Composable
private fun TabScreen(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) { content() }
}

@Composable
fun DogTrackerApp(
    voiceViewModel: VoiceViewModel = viewModel(factory = VoiceViewModel.Factory),
    onboardingViewModel: OnboardingViewModel = viewModel(factory = OnboardingViewModel.Factory),
    scanViewModel: ScanViewModel = viewModel(factory = ScanViewModel.Factory),
    /** A link from a home screen widget; [onLinkHandled] once it's acted on. */
    link: AppLink? = null,
    onLinkHandled: () -> Unit = {},
) {
    val scanState by scanViewModel.uiState.collectAsStateWithLifecycle()
    val importMessage by scanViewModel.importMessage.collectAsStateWithLifecycle()
    val showOnboarding by onboardingViewModel.show.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val currentLocale by rememberUpdatedState(locale)
    LaunchedEffect(voiceViewModel, onboardingViewModel) {
        voiceViewModel.captures.collect { phrase ->
            onboardingViewModel.onPhrase(phrase, currentLocale.toLang())
        }
    }
    LaunchedEffect(scanViewModel, onboardingViewModel) {
        scanViewModel.handOffs.collect(onboardingViewModel::applyScan)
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

    // Requests from widget links to the screens, cleared once they're shown.
    var todayMonthRequested by rememberSaveable { mutableStateOf(false) }
    var historyDate by rememberSaveable { mutableStateOf<Long?>(null) }
    val currentOnLinkHandled by rememberUpdatedState(onLinkHandled)
    LaunchedEffect(link, showOnboarding) {
        val pending = link ?: return@LaunchedEffect
        // Still loading, or onboarding: the tabs aren't there yet.
        if (showOnboarding == null) return@LaunchedEffect
        if (showOnboarding == false) {
            when (pending) {
                AppLink.Voice -> voiceViewModel.onMicClick(micPermission())
                is AppLink.Today -> {
                    navController.navigateToTab(TopLevelDestination.TODAY)
                    if (pending.monthView) todayMonthRequested = true
                }
                is AppLink.History -> {
                    navController.navigateToTab(TopLevelDestination.HISTORY)
                    historyDate = pending.date.toEpochDay()
                }
            }
        }
        currentOnLinkHandled()
    }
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
                onScanPassport = { scanViewModel.open(ScanOrigin.ONBOARDING) },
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
                onScanPassport = { scanViewModel.open(ScanOrigin.PET) },
                todayMonthRequested = todayMonthRequested,
                onTodayMonthShown = { todayMonthRequested = false },
                historyDate = historyDate?.let(java.time.LocalDate::ofEpochDay),
                onHistoryDateShown = { historyDate = null },
            )
        }

        // The passport scan covers the tabs or onboarding while it's open.
        AnimatedVisibility(
            visible = scanState.isOpen,
            enter = slideInVertically(tween(SCAN_SLIDE_MILLIS)) { it / 4 } + fadeIn(tween(SCAN_SLIDE_MILLIS)),
            exit = slideOutVertically(tween(SCAN_SLIDE_MILLIS)) { it / 4 } + fadeOut(tween(SCAN_SLIDE_MILLIS)),
        ) {
            ScanScreen(scanViewModel)
        }

        VoiceSheetHost(voiceViewModel)
        VoiceSavedSnackbarEffect(
            message = voiceState.saved,
            snackbarHostState = snackbarHostState,
            onUndo = voiceViewModel::undo,
            onDismissed = voiceViewModel::undoDismissed,
        )
        PassportImportSnackbarEffect(
            message = importMessage,
            snackbarHostState = snackbarHostState,
            onUndo = scanViewModel::undoImport,
            onDismissed = scanViewModel::importMessageDismissed,
        )
    }
}

/** Switches tabs the way the navigation bar does: one copy of each, state kept. */
private fun NavHostController.navigateToTab(tab: TopLevelDestination) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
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
    onScanPassport: () -> Unit,
    todayMonthRequested: Boolean,
    onTodayMonthShown: () -> Unit,
    historyDate: java.time.LocalDate?,
    onHistoryDateShown: () -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = TodayRoute,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        enterTransition = { tabEnter() },
        exitTransition = { tabExit() },
        popEnterTransition = { tabEnter() },
        popExitTransition = { tabExit() },
    ) {
        composable<TodayRoute> {
            TabScreen {
                TodayScreen(
                    contentPadding = voiceContentPadding,
                    snackbarHostState = snackbarHostState,
                    monthRequested = todayMonthRequested,
                    onMonthShown = onTodayMonthShown,
                )
            }
        }
        composable<HistoryRoute> {
            TabScreen {
                HistoryScreen(
                    contentPadding = voiceContentPadding,
                    snackbarHostState = snackbarHostState,
                    scrollToDate = historyDate,
                    onScrolledToDate = onHistoryDateShown,
                )
            }
        }
        composable<DogRoute> {
            TabScreen {
                DogScreen(
                    contentPadding = contentPadding,
                    onRecordWeight = onVoice,
                    onScanPassport = onScanPassport,
                    snackbarHostState = snackbarHostState,
                )
            }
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
        onSelect = { index -> navController.navigateToTab(TopLevelDestination.entries[index]) },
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
