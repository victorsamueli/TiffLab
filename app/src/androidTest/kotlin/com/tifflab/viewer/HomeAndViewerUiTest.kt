package com.tifflab.viewer

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class HomeAndViewerUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeScreen_opensSinglePageBlotAndMultiPageMicroscopy() {
        composeRule.onNodeWithText("TiffLab").assertExists()
        composeRule.onNodeWithText("Western Blot").assertExists()
        composeRule.onNodeWithText("Microscopy Stack").assertExists()

        // 1. Open single-page Western Blot
        composeRule.onNodeWithText("Western Blot").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Sample_WesternBlot_16bit.tif")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Invert").assertExists()
        composeRule.onNodeWithText("Clip Alert").assertExists()
        // Single-page image should not show Stack tab
        composeRule.onNodeWithText("Stack (1/1)").assertDoesNotExist()

        // Navigate back to Home
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Microscopy Stack")
                .fetchSemanticsNodes().isNotEmpty()
        }

        // 2. Open 4-page Microscopy Stack
        composeRule.onNodeWithText("Microscopy Stack").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Sample_Microscopy_4page_16bit.tif")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Stack (1/4)").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page 1 of 4").assertExists()
        composeRule.onNodeWithText("DAPI Nuclei").assertExists()

        // Step through to Page 4 (Merged RGB)
        composeRule.onNodeWithText("Next").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("GFP Filaments").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Next").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("RFP Puncta").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Next").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("Merged RGB").fetchSemanticsNodes().isNotEmpty()
        }

        // Switch to 3D mode
        composeRule.onNodeWithText("3D").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Z-Height Scale")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Full Image").assertExists()
    }
}
