package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test

/**
 * Instrumented test for the Pro upsell (v0.2.6, WL-14).
 *
 * On the CI emulator there is no Play Store, so BillingClient can
 * never connect: the upsell dialog must still open, and the Get Pro
 * button must be disabled (no purchase can be launched). The real
 * purchase flow is verified by the sandbox purchase once the Play
 * Console product exists (WL-36).
 *
 * v0.3.0: the Pro entry points live in the top-bar overflow menu
 * (they used to be TextButtons at the bottom of the queue
 * LazyColumn), so the test opens the menu and clicks the items
 * there — same tags, same dialog, same assertions.
 */
class ProUpsellTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    /** Opens the top-bar overflow menu and clicks the tagged item. */
    private fun clickOverflowItem(tag: String) {
        composeRule.onNodeWithTag("queue_overflow_button").performClick()
        // The DropdownMenu is a popup: on a loaded emulator its content
        // can compose a beat after the click, and assertIsDisplayed
        // does not wait (v0.3.0 smoke run 51911177777: the second menu
        // open raced the popup and failed "not displayed"). Menu items
        // are only composed while the menu is expanded, so existence
        // is the waitable signal.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(tag).assertIsDisplayed()
        composeRule.onNodeWithTag(tag).performClick()
    }

    /**
     * assertIsDisplayed does not wait, and dialog content can take a
     * beat to settle on the loaded CI emulator: v0.3.0 smoke run
     * 51911177777 failed on a menu item, run 51918130963 got past the
     * menu and failed on this dialog's price line instead — same
     * class. Wait-retry the visibility assert (the assertion itself
     * is unchanged and must still hold inside the window).
     */
    private fun waitUntilDisplayed(interaction: () -> androidx.compose.ui.test.SemanticsNodeInteraction) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            try {
                interaction().assertIsDisplayed()
                true
            } catch (e: AssertionError) {
                false
            }
        }
    }

    @Test
    fun freeUserSeesUpsellAndPurchaseIsDisabledWithoutPlay() {
        // Fresh install on the emulator: not Pro.
        clickOverflowItem("get_pro_button")
        waitUntilDisplayed { composeRule.onNodeWithText("ReVid Pro") }
        // Diagnostic (#77): the price line assert keeps failing
        // "not displayed" although the dialog code is byte-identical
        // to v0.2.12, where it passed. Log the node's real bounds
        // (onRoot() is unusable here — a dialog means two roots,
        // run 51925825162), then fall back to scrolling it into
        // view (the dialog text area scrolls when it exceeds the
        // dialog's max height).
        try {
            val node = composeRule.onNodeWithText(
                "One-time purchase, \\$9.99. No subscription.", substring = true
            ).fetchSemanticsNode()
            android.util.Log.d(
                "PRODBG",
                "price node boundsInWindow=${node.boundsInWindow} " +
                    "boundsInRoot=${node.boundsInRoot} isPlaced=${node.isPlaced}"
            )
        } catch (e: Throwable) {
            android.util.Log.d("PRODBG", "price node fetch failed: $e")
        }
        try {
            composeRule.onNodeWithText(
                "One-time purchase, \\$9.99. No subscription.", substring = true
            ).assertIsDisplayed()
        } catch (e: AssertionError) {
            composeRule.onNodeWithText(
                "One-time purchase, \\$9.99. No subscription.", substring = true
            ).performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithTag("buy_pro_button").assertIsNotEnabled()
        composeRule.onNodeWithText("Not now").performClick()

        // The whole-folder entry opens the same upsell for free users.
        clickOverflowItem("add_folder_button")
        waitUntilDisplayed { composeRule.onNodeWithText("ReVid Pro") }
    }
}
