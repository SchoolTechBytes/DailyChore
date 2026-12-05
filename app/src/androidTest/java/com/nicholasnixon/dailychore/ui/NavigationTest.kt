package com.nicholasnixon.dailychore.ui

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nicholasnixon.dailychore.data.FakeChoreRepository
import com.nicholasnixon.dailychore.data.repository.PinRepository
import com.nicholasnixon.dailychore.ui.theme.DailyChoreTheme
import com.nicholasnixon.dailychore.viewmodel.ChoreViewModel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Shows the real app (bottom bar + three screens) and taps the tabs, like a user would.
 *
 * It starts at DailyChoreApp, i.e. just after the sign-in screen, with a ViewModel built on
 * FakeChoreRepository. So it needs no password, no internet, and never touches the real data.
 * isSelectable() picks the tab button (not the screen title, which has the same text).
 */
@RunWith(AndroidJUnit4::class)
class NavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    // A test-only PIN file, so the real PIN on the emulator isn't changed.
    private val pins = PinRepository(
        InstrumentationRegistry.getInstrumentation().targetContext,
        prefsName = "pin_nav_test"
    )

    @Before
    fun setUp() {
        pins.clearPin()
        // ChoreViewModel uses viewModelScope (main thread), so create it there.
        lateinit var vm: ChoreViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            vm = ChoreViewModel(FakeChoreRepository(), pins) { _, onResult -> onResult(null) }
        }
        composeRule.setContent {
            DailyChoreTheme {
                DailyChoreApp(signedInEmail = "parent@example.com", onSignOut = {}, vm = vm)
            }
        }
    }

    @After
    fun tearDown() {
        pins.clearPin()
    }

    private fun tab(label: String) = composeRule.onNode(hasText(label) and isSelectable())

    @Test
    fun startsOnTodayAndSwitchesTabs() {
        tab("Today").assertIsSelected()
        composeRule.onNodeWithText("⭐", substring = true).assertExists()

        tab("Parent").performClick()
        tab("Parent").assertIsSelected()
        // Parent is behind the PIN, so the PIN screen shows (no PIN yet → "Create a … parent PIN").
        composeRule.onNodeWithText("parent PIN", substring = true).assertExists()
        composeRule.onNodeWithText("Add chore").assertDoesNotExist()

        tab("Rewards").performClick()
        tab("Rewards").assertIsSelected()
        composeRule.onNodeWithText("points to spend", substring = true).assertExists()
    }
}
