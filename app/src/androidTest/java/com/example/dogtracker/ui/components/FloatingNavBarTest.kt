package com.example.dogtracker.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.dogtracker.R
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FloatingNavBarTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun aTapSelectsTheTabAndOnlyThatOne() {
        var selected by mutableIntStateOf(0)
        val taps = mutableListOf<Int>()
        val items = listOf("Today", "Timeline", "Pet").map { NavBarItem(it, R.drawable.ic_dog) }
        rule.setContent {
            DogTrackerTheme {
                FloatingNavBar(items, selected, onSelect = { taps += it; selected = it })
            }
        }
        rule.onNodeWithText("Today").assertIsSelected()

        rule.onNodeWithText("Pet").performClick()

        assertEquals(listOf(2), taps)
        rule.onNodeWithText("Pet").assertIsSelected()
        rule.onNodeWithText("Today").assertIsNotSelected()
        rule.onNodeWithText("Timeline").assertIsNotSelected()
    }
}
