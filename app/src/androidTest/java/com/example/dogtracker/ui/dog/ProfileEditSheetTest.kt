package com.example.dogtracker.ui.dog

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.dogtracker.R
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileEditSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val saved = mutableListOf<ProfileInput>()

    @Before
    fun setUp() {
        val dog = Dog(id = 1, name = "Archie", chipNumber = "643098100012345")
        rule.setContent { DogTrackerTheme { ProfileEditSheet(dog, onSave = { saved += it }, onDismiss = {}) } }
    }

    @Test
    fun passportNumbersAreEditedWithTheProfile() {
        // The saved chip shows grouped, as on the sticker.
        rule.onNodeWithText("643 098 100 012 345").performScrollTo().assertExists()
        rule.onNodeWithText(context.getString(R.string.profile_chip)).performTextClearance()
        rule.onNodeWithText(context.getString(R.string.profile_chip)).performTextInput("250269604123456")
        rule.onNodeWithText(context.getString(R.string.profile_tattoo)).performScrollTo().performTextInput("ABC 1234")
        rule.onNodeWithText(context.getString(R.string.history_save)).performScrollTo().performClick()
        rule.waitForIdle()

        val input = saved.single()
        assertEquals("250269604123456", input.chipNumber)
        assertEquals("ABC 1234", input.tattooNumber)
        assertEquals("Archie", input.name)
    }
}
