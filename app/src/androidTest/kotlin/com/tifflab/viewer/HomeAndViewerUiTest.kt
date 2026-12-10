package com.tifflab.viewer

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class HomeAndViewerUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeScreen_opensSampleBlotAndSwitchesTo3DAndStack() {
        composeRule.onNodeWithText("TiffLab").assertExists()
        composeRule.onNodeWithText("Open TIFF or Image").assertExists()

        composeRule.onNodeWithText("Try Sample 16-bit Western Blot (2 pages)").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Sample_WesternBlot_16bit.tif")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Invert").assertExists()
        composeRule.onNodeWithText("Clip Alert").assertExists()
        composeRule.onNodeWithText("Clip Alert").performClick()
        composeRule.onNodeWithText("Invert").performClick()

        // Switch to Stack tab and verify multi-page control
        composeRule.onNodeWithText("Stack (1/2)").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page 1 of 2").assertExists()

        // Switch to 3D mode
        composeRule.onNodeWithText("3D").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Z-Height Scale")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Full Image").assertExists()
    }
}
