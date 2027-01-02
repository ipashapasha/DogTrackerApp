package com.example.dogtracker.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.dogtracker.ui.theme.DogTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SwipeActionsRowTest {
    @get:Rule
    val rule = createComposeRule()

    private var open by mutableStateOf(false)
    private val deleted = mutableListOf<Unit>()

    private fun show() = rule.setContent {
        DogTrackerTheme {
            SwipeActionsRow(
                open = open,
                onOpenChange = { open = it },
                actionsWidth = 96.dp,
                shape = RoundedCornerShape(16.dp),
                actions = { TextButton(onClick = { deleted += Unit }) { Text("Delete") } },
                modifier = Modifier.fillMaxWidth().height(72.dp).testTag("row"),
            ) { Text("Nails") }
        }
    }

    @Test
    fun swipingLeftOpensTheActionsAndRightClosesThem() {
        show()
        rule.onNodeWithTag("row").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertTrue(open)
        rule.onNodeWithText("Delete").assertIsDisplayed().performClick()
        assertEquals(1, deleted.size)

        rule.onNodeWithTag("row").performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertFalse(open)
    }

    @Test
    fun anotherRowOpeningClosesThisOne() {
        open = true
        show()
        rule.onNodeWithText("Delete").assertIsDisplayed()

        // The list keeps one row open: opening another sets this one's state to closed.
        open = false
        rule.waitForIdle()
        rule.onNodeWithText("Delete").assertDoesNotExist()
    }
}
