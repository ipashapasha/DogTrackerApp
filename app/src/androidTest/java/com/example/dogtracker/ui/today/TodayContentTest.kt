package com.example.dogtracker.ui.today

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DueItem
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class TodayContentTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2027, 1, 1)

    private fun type(id: Long, kind: BuiltInProcedure) =
        ProcedureType(id = id, dogId = 1, builtIn = kind, intervalDays = kind.defaultIntervalDays)

    private val flea = type(1, BuiltInProcedure.FLEA_TICK)
    private val deworm = type(2, BuiltInProcedure.DEWORM)
    private val vaccine = type(3, BuiltInProcedure.VACCINE)
    private val bath = type(4, BuiltInProcedure.BATH)

    private val marked = mutableListOf<ProcedureType>()

    private fun show(dog: Dog? = null) {
        val items = listOf(
            DueItem(flea, today.minusDays(2), today.minusDays(32), isPlanned = false),
            DueItem(deworm, today.plusDays(4), today.minusDays(86), isPlanned = false),
            DueItem(vaccine, today.plusDays(72), today.minusDays(293), isPlanned = false),
            DueItem(bath, null, null, isPlanned = false),
        )
        val state = TodayUiState(
            today = today,
            dog = dog?.let { DogHeader.from(it, null, today) },
            sections = DueSections.from(items, today),
        )
        rule.setContent { DogTrackerTheme { TodayContent(state = state, onMarkDone = { marked += it }) } }
    }

    private fun name(id: Int) = context.getString(id)

    @Test
    fun everySectionShowsItsProcedures() {
        show()
        listOf(R.string.section_overdue, R.string.section_this_week, R.string.section_later, R.string.section_never_done).forEach {
            rule.onNodeWithText(context.getString(it).uppercase()).performScrollTo().assertExists()
        }
        listOf(R.string.procedure_flea_tick, R.string.procedure_deworm, R.string.procedure_vaccine, R.string.procedure_bath).forEach {
            rule.onNodeWithText(name(it)).performScrollTo().assertExists()
        }
    }

    @Test
    fun theCheckButtonMarksThatProcedure() {
        show()
        rule.onNodeWithContentDescription(context.getString(R.string.mark_done, name(R.string.procedure_deworm))).performClick()
        rule.onNodeWithContentDescription(context.getString(R.string.mark_done, name(R.string.procedure_bath)))
            .performScrollTo()
            .performClick()

        assertEquals(listOf(deworm, bath), marked)
    }

    @Test
    fun theHeaderShowsTheNamedPet() {
        show(Dog(id = 1, name = "Archie", breed = "border collie", birthDate = LocalDate.of(2023, 3, 1)))
        rule.onNodeWithText("Archie").assertExists()
    }
}
