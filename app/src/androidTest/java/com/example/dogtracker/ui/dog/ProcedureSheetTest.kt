package com.example.dogtracker.ui.dog

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProcedureSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val saved = mutableListOf<Pair<CareCategory, String?>>()

    private fun show(type: ProcedureType) {
        rule.setContent {
            DogTrackerTheme {
                ProcedureSheet(type, onSave = { _, _, category, emoji -> saved += category to emoji }, onDismiss = {})
            }
        }
    }

    private fun save() {
        rule.onNodeWithText(context.getString(R.string.history_save)).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test
    fun aCustomProcedureTakesThePickedEmoji() {
        show(ProcedureType(id = 7, dogId = 1, name = "Уши", intervalDays = 14, category = CareCategory.VET))
        // Nothing picked yet: the category's emoji shows as the choice.
        rule.onNodeWithText("🩺").performScrollTo().assertIsSelected()

        rule.onNodeWithText("👂").performScrollTo().performClick()
        rule.onNodeWithText("👂").assertIsSelected()
        save()

        assertEquals(listOf(CareCategory.VET to "👂"), saved)
    }

    @Test
    fun anUnpickedEmojiFollowsTheCategory() {
        show(ProcedureType(id = 7, dogId = 1, name = "Уши", intervalDays = 14, category = CareCategory.VET))
        rule.onNodeWithText(context.getString(R.string.category_care)).performScrollTo().performClick()
        rule.onNodeWithText("🐾").performScrollTo().assertIsSelected()
        save()

        assertEquals(listOf(CareCategory.CARE to null), saved)
    }

    @Test
    fun builtInsHaveNoEmojiChoice() {
        show(ProcedureType(id = 4, dogId = 1, builtIn = BuiltInProcedure.NAILS, intervalDays = 28))
        rule.onNodeWithText(context.getString(R.string.procedure_emoji_title)).assertDoesNotExist()
        rule.onNodeWithText("⭐").assertDoesNotExist()
    }
}
