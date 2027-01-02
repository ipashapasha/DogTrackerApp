package com.example.dogtracker.ui.dog

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.ui.components.LocalSwitchLanguage
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class DogContentTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2027, 1, 1)
    private val procedures = BuiltInProcedure.entries.mapIndexed { i, kind ->
        ProcedureType(id = i + 1L, dogId = 1, builtIn = kind, intervalDays = kind.defaultIntervalDays)
    }

    private val editedProcedures = mutableListOf<Long>()
    private val languages = mutableListOf<String>()
    private var scans = 0

    @Before
    fun setUp() {
        val state = DogUiState(
            today = today,
            dog = Dog(
                id = 1, name = "Archie", breed = "border collie", birthDate = LocalDate.of(2023, 3, 1),
                chipNumber = "643098100012345",
            ),
            weights = emptyList(),
            latestWeightGrams = null,
            weightChange = null,
            procedures = procedures,
        )
        rule.setContent {
            CompositionLocalProvider(LocalSwitchLanguage provides { languages += it }) {
                DogTrackerTheme {
                    DogContent(
                        state = state,
                        onEditProfile = {},
                        onRecordWeight = {},
                        onEditProcedure = { editedProcedures += it.id },
                        onAddProcedure = {},
                        onScanPassport = { scans++ },
                    )
                }
            }
        }
    }

    private val appIsRussian get() = context.resources.configuration.locales[0].language == "ru"

    @Test
    fun proceduresShowTheirIntervalsAndOpenForEditing() {
        val monthly = context.getString(R.string.with_chevron, context.resources.getQuantityString(R.plurals.interval_days, 30, 30))
        val yearly = context.getString(R.string.with_chevron, context.getString(R.string.interval_year))
        rule.onNodeWithText(monthly).performScrollTo().assertExists()
        rule.onNodeWithText(yearly).performScrollTo().assertExists()

        rule.onNodeWithText(context.getString(R.string.procedure_vaccine)).performScrollTo().performClick()
        assertEquals(listOf(3L), editedProcedures)
    }

    @Test
    fun theScanCardOpensTheScan() {
        rule.onNodeWithText(context.getString(R.string.scan_open)).performClick()
        assertEquals(1, scans)
    }

    @Test
    fun theChipNumberShowsInGroupsAndTheMissingTattooIsLeftOut() {
        rule.onNodeWithText(context.getString(R.string.profile_chip)).assertExists()
        rule.onNodeWithText("643 098 100 012 345").assertExists()
        rule.onNodeWithText(context.getString(R.string.profile_tattoo)).assertDoesNotExist()
    }

    @Test
    fun theLanguageToggleShowsTheCurrentLanguageAndSwitchesToTheOther() {
        val current = context.getString(if (appIsRussian) R.string.language_ru else R.string.language_en)
        val other = context.getString(if (appIsRussian) R.string.language_en else R.string.language_ru)
        rule.onNodeWithText(context.getString(R.string.app_language)).performScrollTo().assertExists()
        rule.onNodeWithText(current).assertIsSelected()

        // Tapping the current language does nothing; the other one switches.
        rule.onNodeWithText(current).performClick()
        rule.onNodeWithText(other).performClick()
        assertEquals(listOf(if (appIsRussian) "en" else "ru"), languages)
    }
}
