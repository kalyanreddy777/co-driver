package com.example.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HomeScreenUiPolishTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    @Config(qualifiers = "w540dp-h960dp-xxhdpi")
    fun `stopped state shows START horizontal pills and live scanner on 540dp layout`() {
        var toggleClicks = 0
        var lastMinFare = 100
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.setContent {
            MyApplicationTheme {
                HomeScreen(
                    state = CoPilotUiState(
                        engineRunning = false,
                        accessibilityGranted = true,
                        minPayoutRupees = 100,
                        todayAcceptedCount = 3,
                        todayProfitRupees = 420
                    ),
                    onToggleEngine = { toggleClicks++ },
                    onMinPayoutChanged = { lastMinFare = it },
                    setupPending = true
                )
            }
        }
        composeTestRule.mainClock.advanceTimeBy(250)

        composeTestRule.onNodeWithText("START").assertIsDisplayed()
        composeTestRule.onNodeWithText("LIVE SCANNER").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rapido · Uber · Ola").assertIsDisplayed()
        composeTestRule.onNodeWithText("Setup").assertIsDisplayed()
        composeTestRule.onNodeWithText("Edit").performScrollTo().assertIsDisplayed()

        // Ensure Setup, Edit, and START pills stay horizontal (never wrap vertically)
        val setupBounds = composeTestRule.onNodeWithTag("setup_button").fetchSemanticsNode().boundsInRoot
        assertTrue("Setup button must be wider than tall", setupBounds.width > setupBounds.height)

        val editBounds = composeTestRule.onNodeWithTag("min_fare_edit_button").fetchSemanticsNode().boundsInRoot
        assertTrue("Edit button must be wider than tall", editBounds.width > editBounds.height)

        val startBounds = composeTestRule.onNodeWithTag("engine_start_stop_button").fetchSemanticsNode().boundsInRoot
        assertTrue("START button must fit cleanly", startBounds.width > startBounds.height)

        // Verify existing interactive controls trigger cleanly
        composeTestRule.onNodeWithTag("engine_start_stop_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.mainClock.advanceTimeBy(100)
        assertEquals(1, toggleClicks)

        composeTestRule.onNodeWithTag("min_fare_preset_150")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.mainClock.advanceTimeBy(100)
        assertEquals(150, lastMinFare)
    }

    @Test
    @Config(qualifiers = "w840dp-h1280dp-xhdpi")
    fun `running state shows STOP and statistics on large screen layout`() {
        var toggleClicks = 0
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.setContent {
            MyApplicationTheme {
                HomeScreen(
                    state = CoPilotUiState(
                        engineRunning = true,
                        accessibilityGranted = true,
                        minPayoutRupees = 120,
                        todayAcceptedCount = 5,
                        todayProfitRupees = 850
                    ),
                    onToggleEngine = { toggleClicks++ },
                    onMinPayoutChanged = {}
                )
            }
        }
        composeTestRule.mainClock.advanceTimeBy(300)

        composeTestRule.onNodeWithText("STOP").assertIsDisplayed()
        composeTestRule.onNodeWithText("LIVE SCANNER").assertIsDisplayed()
        composeTestRule.onNodeWithText("5").assertIsDisplayed()
        composeTestRule.onNodeWithText("₹850").assertIsDisplayed()

        composeTestRule.onNodeWithTag("engine_start_stop_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.mainClock.advanceTimeBy(100)
        assertEquals(1, toggleClicks)
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun `setup and edit buttons stay horizontal even on 360dp narrow screen`() {
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.setContent {
            MyApplicationTheme {
                HomeScreen(
                    state = CoPilotUiState(
                        engineRunning = false,
                        accessibilityGranted = true,
                        minPayoutRupees = 100
                    ),
                    onToggleEngine = {},
                    onMinPayoutChanged = {},
                    setupPending = true
                )
            }
        }
        composeTestRule.mainClock.advanceTimeBy(250)

        val setupBounds = composeTestRule.onNodeWithTag("setup_button").fetchSemanticsNode().boundsInRoot
        assertTrue("Setup button width (${setupBounds.width}) must exceed height (${setupBounds.height})", setupBounds.width > setupBounds.height)

        composeTestRule.onNodeWithTag("min_fare_edit_button").performScrollTo()
        val editBounds = composeTestRule.onNodeWithTag("min_fare_edit_button").fetchSemanticsNode().boundsInRoot
        assertTrue("Edit button width (${editBounds.width}) must exceed height (${editBounds.height})", editBounds.width > editBounds.height)
    }
}
