package com.example

import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.android.ComposeNotIdleException
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.IdlingResourceTimeoutException
import androidx.test.platform.app.InstrumentationRegistry
import com.example.model.QueueItemStatus
import com.example.util.SampleVideoProvider
import com.example.viewmodel.ConverterViewModel
import java.io.File
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test

/**
 * End-to-end smoke test for ReVid v0.2.0 (FFmpeg engine,
 * queue UI), run on a real emulator via `gradle
 * connectedDebugAndroidTest` (see .github/workflows/emulator-smoke.yml).
 *
 * Runs in-process (no uiautomator dumps, no adb UI driving), which is
 * the only reliable way to drive the UI on the slow GitHub Actions
 * emulator: the system there ANRs repeatedly and uiautomator dumps
 * return empty for minutes at a time.
 *
 * Flow:
 *   1. Launch (light + dark screenshots, no chips/claims).
 *   2. "Try sample clip" -> one queue entry with a real thumbnail
 *      frame + a duration.
 *   3. A second generated clip joins the queue -> 2 entries.
 *   4. Settings dropdowns: Container MKV, Video VP9, Audio Opus
 *      (dropdown-open screenshot) -> summary "MKV · VP9 · Opus".
 *   5. Tap an entry -> detail screen opens, Convert button is
 *      displayed without scrolling (the screen fits on one page).
 *      The landscape sample's preview frame is ~16:9 and the
 *      still is displayed (#61).
 *   6. Play -> converting card -> Stop returns the file to Queued.
 *   6b. Play again immediately -> Stop again (WL-12: the
 *      cancelled session's completion callback fires async and
 *      may land after the new run has started — it must not
 *      touch the new run's staging files).
 *   7. Clear queue empties it; re-add both files.
 *   8. Play -> Pause (row shows "Paused") -> Play resumes ->
 *      both files Done, real _vp9.mkv files on disk.
 *   9. Portrait sample clip joins the queue -> its detail
 *      screen's preview frame is ~9:16 with the still shown
 *      and the Convert button displayed without scrolling (#61).
 *
 * Screenshots are captured in-test at every step
 * (see ScreenshotHelper.kt) and pulled by tool/smoke-test.sh into
 * tool/smoke-screenshots/<run-id>/ — they are the layout evidence
 * and must be looked at, not just collected.
 *
 * Progress: ffmpeg reports real percent via its statistics
 * callback. The test records percents seen while converting and
 * gates on at least one real (available) percent — a 0% that never
 * moves would fail.
 */
class ReVidSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val vm: ConverterViewModel
        get() = ViewModelProvider(composeRule.activity)[ConverterViewModel::class.java]

    /** No chip/claim text may appear on the launch screen. */
    private fun assertNoLaunchClaimText() {
        val forbidden = listOf("OTG", "USB", "Offline", "No Ads", "Browse videos")
        for (text in forbidden) {
            assertTrue(
                "Launch screen still shows \"$text\"",
                composeRule.onAllNodesWithText(text, substring = true)
                    .fetchSemanticsNodes().isEmpty(),
            )
        }
    }

    /**
     * Toggle system night mode via UiMode and recreate the activity
     * so the Compose theme re-reads isSystemInDarkTheme(). The
     * shell command is best-effort: if the toggle or the recreate
     * fails, the test fails loudly instead of screenshotting the
     * wrong mode and calling it dark.
     */
    private fun setNightMode(night: Boolean) {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val fd = uiAutomation.executeShellCommand(
            "cmd uimode night ${if (night) "yes" else "no"}",
        )
        // Let the command land before closing its output pipe.
        Thread.sleep(1_000)
        fd?.close()
        composeRule.runOnUiThread { composeRule.activity.recreate() }
        // The compositor stays busy after the night-mode recreate
        // for a while on this emulator — the setNightMode wait has
        // now timed out in 3 of the last 4 smoke runs (v0.2.4
        // attempt 1, WL-18 repro, v0.2.7 re-run), each time before
        // any conversion ran. 120s tolerates the slow settle; the
        // retry loop inside waitForText still returns as soon as
        // the text appears.
        waitForText("Try sample clip", 120_000)
        Thread.sleep(1_000)
    }

    private fun waitForText(text: String, timeoutMs: Long = 60_000) {
        waitUntilWithIdleRetry(timeoutMs) {
            composeRule.onAllNodesWithText(text)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTextSubstring(text: String, timeoutMs: Long = 60_000) {
        waitUntilWithIdleRetry(timeoutMs) {
            composeRule.onAllNodesWithText(text, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTag(tag: String, timeoutMs: Long = 60_000) {
        waitUntilWithIdleRetry(timeoutMs) {
            composeRule.onAllNodesWithTag(tag)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * waitUntil with retries around Compose idle timeouts: under
     * encode load this emulator's compositor goes unresponsive and
     * fetchSemanticsNodes throws ComposeNotIdleException instead of
     * returning "not found yet". Retry until the deadline — the
     * gate (text/tag appears) is unchanged, only transient
     * busy-compositor periods are tolerated.
     */
    private fun waitUntilWithIdleRetry(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var lastError: Throwable? = null
        while (true) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) {
                if (lastError != null) throw lastError
                fail("Timed out waiting for condition after ${timeoutMs}ms")
            }
            try {
                composeRule.waitUntil(remaining) { condition() }
                return
            } catch (e: ComposeNotIdleException) {
                lastError = e
                Thread.sleep(2_000)
            } catch (e: IdlingResourceTimeoutException) {
                lastError = e
                Thread.sleep(2_000)
            }
        }
    }

    /** Waits until the queue holds exactly [count] items. */
    private fun waitForQueueSize(count: Int, timeoutMs: Long = 120_000) {
        waitUntilWithIdleRetry(timeoutMs) { vm.queue.value.size == count }
    }

    /**
     * Asserts the trim preview frame box ("trim_preview_frame")
     * has the given width/height ratio (±0.05) — the #61 fix:
     * the frame is sized to the video's true aspect ratio
     * within both caps, never cropped to landscape. Bounds are
     * in pixels, so the ratio is scale-invariant.
     */
    private fun assertPreviewAspect(expectedRatio: Float, label: String) {
        val bounds = composeRule.onNodeWithTag("trim_preview_frame")
            .fetchSemanticsNode().boundsInRoot
        val ratio = bounds.width / bounds.height
        println("SMOKE preview aspect $label: bounds=$bounds ratio=$ratio expected=$expectedRatio")
        assertTrue(
            "Preview frame aspect for $label is $ratio, expected $expectedRatio ±0.05 " +
                "(bounds=$bounds)",
            kotlin.math.abs(ratio - expectedRatio) <= 0.05f,
        )
    }

    /** The on-device sample clip (generated + cached by SampleVideoProvider). */
    private fun sampleUri(): Uri {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val uri = runBlocking {
            SampleVideoProvider.getOrCreateSampleVideo(targetContext)
        }
        assertTrue("Sample video could not be generated", uri != null)
        return uri!!
    }

    /**
     * A second generated clip: a copy of the sample file under its
     * own name, so the queue holds two distinct entries.
     */
    private fun secondClipUri(): Uri {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val sampleFile = File(ctx.cacheDir, "sample_clip.mp4")
        assertTrue("Sample clip file missing from cache", sampleFile.exists())
        val secondFile = File(ctx.cacheDir, "sample_clip_2.mp4")
        sampleFile.copyTo(secondFile, overwrite = true)
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", secondFile)
    }

    /** Adds both clips through the ViewModel (same path as the SAF picker). */
    private fun addBothClips() {
        val uri1 = sampleUri()
        val uri2 = secondClipUri()
        composeRule.runOnUiThread { vm.addVideos(listOf(uri1, uri2)) }
        waitForQueueSize(2)
        println("SMOKE queue: 2 entries (${vm.queue.value.map { it.video.name }})")
    }

    /** Trims every queue item to 5s (see step 3 for why). */
    private fun trimAllTo5s() {
        composeRule.runOnUiThread {
            for (item in vm.queue.value) {
                if (item.video.durationMs > 5_000L) {
                    vm.setTrimEndMs(item.id, 5_000L)
                }
            }
        }
        Thread.sleep(1_000)
        println("SMOKE queue trimmed to 5s per file")
    }

    /** Picks one option from a settings dropdown (tag -> menu text). */
    private fun selectDropdownOption(dropdownTag: String, optionText: String) {
        composeRule.onNodeWithTag(dropdownTag).performClick()
        waitForText(optionText, 30_000)
        composeRule.onNodeWithText(optionText).performClick()
        waitForText(optionText, 30_000)
        println("SMOKE settings: $dropdownTag -> $optionText")
    }

    /**
     * Clicks an item in the top-bar overflow menu (v0.3.0: Play /
     * Pause / Stop / Clear icon buttons are gone — Pause, Stop
     * and Clear queue live behind the ⋮ menu).
     */
    private fun clickOverflowItem(itemTag: String) {
        composeRule.onNodeWithTag("queue_overflow_button").performClick()
        waitForTag(itemTag, 30_000)
        composeRule.onNodeWithTag(itemTag).performClick()
        println("SMOKE overflow: $itemTag clicked")
    }

    /** Home -> "Change" -> Settings screen (v0.3.0). */
    private fun openSettings() {
        composeRule.onNodeWithTag("settings_change_button").performClick()
        waitForTag("dropdown_container", 30_000)
        println("SMOKE settings screen opened")
    }

    /** Settings screen -> "Done" -> back on Home. */
    private fun closeSettings() {
        composeRule.onNodeWithTag("settings_done_button").performClick()
        waitForTag("queue_list", 30_000)
        println("SMOKE settings screen closed (Done)")
    }

    @Test
    fun queueConvertsEndToEndWithFfmpeg() {
        // 1. Launch screen.
        waitForText("Try sample clip", 120_000)
        // No chips or claims on the launch screen: the "USB-OTG
        // ready" chip was an unproven claim and was removed in
        // v0.1.5; the "100% Offline • No Ads" chip, the formats
        // chip, and the "Browse videos" button were removed in
        // v0.1.9 — the empty state is now just the headline and
        // a plus button. None of that text may appear anywhere.
        assertNoLaunchClaimText()
        captureScreenshot(composeRule, "01-launch")
        // Dark-mode launch screenshot: the user is on dark mode,
        // so the launch screen must be proven native-looking in
        // night mode too. Toggle UiMode, recreate the activity so
        // the Compose theme re-reads isSystemInDarkTheme(),
        // screenshot, then restore light mode before the rest of
        // the test runs.
        setNightMode(true)
        assertNoLaunchClaimText()
        captureScreenshot(composeRule, "01b-launch-dark")
        setNightMode(false)

        // 2. Sample clip -> one queue entry.
        composeRule.onNodeWithText("Try sample clip").performClick()
        waitForQueueSize(1, 240_000)
        // The row must show the clip's duration, and the
        // thumbnail must be a real extracted frame (the
        // ViewModel holds the bitmap the row renders). The
        // duration is read from the ViewModel, not hardcoded:
        // on a slow emulator the generated sample's frames are
        // timestamped in wall-clock as they encode, so it can
        // report ~37s instead of 3s.
        waitUntilWithIdleRetry(120_000) {
            vm.queue.value.firstOrNull()?.video?.thumbnailBitmap != null
        }
        val sampleDurationMs = vm.queue.value.first().video.durationMs
        val expectedDuration = com.example.util.FormatUtils.formatDuration(sampleDurationMs)
        waitForTextSubstring(expectedDuration, 30_000)
        assertEquals(
            "Expected 1 queue thumbnail rendered",
            1,
            // The thumbnail Image lives inside the row's
            // clickable ListItem, which merges descendants into
            // the row node — in the merged tree the Image's tag
            // is gone, so count it in the unmerged tree.
            composeRule.onAllNodesWithTag("queue_item_thumbnail", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
        println("SMOKE sample loaded: thumbnail + $expectedDuration shown in queue")
        captureScreenshot(composeRule, "02a-queue-1-entry")

        // 3. Second clip -> 2 entries, both with thumbnails.
        val uri2 = secondClipUri()
        composeRule.runOnUiThread { vm.addVideos(listOf(uri2)) }
        waitForQueueSize(2)
        waitUntilWithIdleRetry(120_000) {
            vm.queue.value.all { it.video.thumbnailBitmap != null }
        }
        assertEquals(
            "Expected 2 queue thumbnails rendered",
            2,
            // See the 1-thumbnail assertion above: the row's
            // clickable merges the Image's tag away in the
            // merged tree.
            composeRule.onAllNodesWithTag("queue_item_thumbnail", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithText("sample_clip_2.mp4").assertIsDisplayed()
        println("SMOKE queue: 2 entries with thumbnails + durations")
        captureScreenshot(composeRule, "02b-queue-2-entries")

        // Trim both files to 5s (the generated sample can report
        // ~37s on a slow emulator — encoding the full length in
        // VP9 twice would take many minutes; 5s still proves a
        // real VP9/MKV encode with trim applied).
        trimAllTo5s()

        // 4. Settings: MKV container, VP9 video, Opus audio.
        // v0.3.0: the settings live on their own screen — Home's
        // "Change" opens it, "Done" returns. The container is a
        // dropdown at the top; the codec dropdowns sit in the
        // collapsed "Advanced" section. The container drives the
        // other lists, so pick it first (VP9 is not a valid MP4
        // video codec — the menu would not even list it). Then
        // open the video-codec dropdown for the dropdown-open
        // screenshot, then pick VP9 + Opus.
        openSettings()
        selectDropdownOption("dropdown_container", "Matroska (MKV)")
        composeRule.onNodeWithTag("settings_advanced_header").performClick()
        composeRule.onNodeWithTag("dropdown_video_codec").performClick()
        waitForText("VP9", 30_000)
        captureScreenshot(composeRule, "03-settings-dropdown-open")
        composeRule.onNodeWithText("VP9").performClick()
        selectDropdownOption("dropdown_audio_codec", "Opus")
        captureScreenshot(composeRule, "03b-settings-selected")
        closeSettings()
        // Back on Home, the one-row summary carries the new target.
        waitForTextSubstring("MKV · VP9 · Opus", 30_000)
        println("SMOKE settings: MKV · VP9 · Opus selected")

        // 5. Detail screen: tap the first entry, check the screen
        // fits on one page (its bottom element — the Convert
        // button — is displayed without scrolling).
        composeRule.onNodeWithText("sample_clip.mp4").performClick()
        waitForTag("detail_convert_button", 60_000)
        // Let the navigation transition settle before measuring
        // visibility: the node exists mid-animation while the
        // screen is still sliding in, and assertIsDisplayed fails
        // then even when the finished layout fits. Screenshot
        // first, so the layout is on record even if the assert
        // below still fails.
        Thread.sleep(2_000)
        captureScreenshot(composeRule, "04-detail-screen")
        val buttonBounds = composeRule.onNodeWithTag("detail_convert_button")
            .fetchSemanticsNode().boundsInRoot
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        println("SMOKE detail bounds button=$buttonBounds root=$rootBounds")
        composeRule.onNodeWithTag("detail_convert_button").assertIsDisplayed()
        println("SMOKE detail screen opened, Convert button displayed without scrolling")
        // 5b. Landscape preview keeps 16:9 (#61): the frame box
        // is the video's true aspect ratio and the still is shown.
        waitForTag("trim_preview_still", 60_000)
        assertPreviewAspect(16f / 9f, "landscape sample")
        composeRule.onNodeWithTag("trim_preview_still").assertIsDisplayed()
        println("SMOKE landscape preview: 16:9 frame, still shown")
        composeRule.onNodeWithTag("detail_back_button").performClick()
        waitForTag("queue_list", 30_000)
        println("SMOKE back on queue")

        // 6. Play -> converting row -> Stop returns the file to Queued.
        // v0.3.0: progress lives on the converting queue row (the
        // "conversion_status_card" tag moved there); Stop is an
        // overflow-menu item now.
        composeRule.onNodeWithTag("play_queue_button").performClick()
        waitForTag("conversion_status_card", 60_000)
        println("SMOKE converting row shown after Play")
        captureScreenshot(composeRule, "05-converting")
        // Same fast-encode race step 8 documents for Pause: on a
        // fast run both 5s encodes can be Done before the overflow
        // menu opens — the Stop item only exists while converting
        // or paused, so there is nothing to stop. Accept all-Done
        // then (step 7 clears and re-adds anyway) and exercise the
        // Stop path only when the item is actually shown.
        composeRule.onNodeWithTag("queue_overflow_button").performClick()
        val stopItemShown = composeRule.onAllNodesWithTag("stop_queue_button")
            .fetchSemanticsNodes().isNotEmpty()
        if (stopItemShown) {
            composeRule.onNodeWithTag("stop_queue_button").performClick()
            waitUntilWithIdleRetry(60_000) {
                vm.queue.value.all { it.status is QueueItemStatus.Queued } &&
                    vm.queue.value.isNotEmpty()
            }
            assertTrue(
                "Stop did not return the queue to Queued",
                vm.queue.value.all { it.status is QueueItemStatus.Queued },
            )
            println("SMOKE Stop: queue back to Queued")

            // 6b. Stop -> immediate re-run (WL-12 regression): the
            // cancelled session's completion callback fires async
            // and may land after the new run has started — it must
            // not touch the new run's staging files. Play again
            // right away, then Stop again; the queue must come back
            // to Queued, and the later encodes (step 8/9) must still
            // produce real, non-empty files.
            composeRule.onNodeWithTag("play_queue_button").performClick()
            waitForTag("conversion_status_card", 60_000)
            println("SMOKE Stop->immediate re-run: converting again")
            clickOverflowItem("stop_queue_button")
            waitUntilWithIdleRetry(60_000) {
                vm.queue.value.all { it.status is QueueItemStatus.Queued } &&
                    vm.queue.value.isNotEmpty()
            }
            assertTrue(
                "Stop did not return the queue to Queued after the immediate re-run",
                vm.queue.value.all { it.status is QueueItemStatus.Queued },
            )
            println("SMOKE Stop->immediate re-run: queue back to Queued")
        } else {
            // Nothing to stop — dismiss the menu again.
            androidx.test.espresso.Espresso.pressBack()
            println("SMOKE Stop: encode already finished, no stop item shown")
            waitUntilWithIdleRetry(120_000) {
                vm.queue.value.isNotEmpty() &&
                    vm.queue.value.all { it.status is QueueItemStatus.Done }
            }
        }

        // 7. Clear queue empties it; re-add both files.
        clickOverflowItem("clear_queue_button")
        waitForQueueSize(0)
        waitForText("Select Video to Convert", 30_000)
        println("SMOKE Clear queue: empty state shown")
        addBothClips()
        // Re-adding resets the trim range to the full clip, so
        // trim to 5s again (same reason as step 3).
        trimAllTo5s()
        // The re-added files take the current global settings.
        assertTrue(
            "Re-added files did not take the MKV/VP9/Opus settings",
            vm.queue.value.all { it.settings.targetSummary.contains("MKV · VP9 · Opus") },
        )

        // 8. Play -> Pause -> Play resumes -> both files Done.
        // Observe the queue from a background thread: percents
        // seen, and whether ffmpeg ever reported a real percent.
        val seenPercents = Collections.synchronizedSet(mutableSetOf<Int>())
        var sawAvailable = false
        var sawConverting = false
        val stop = AtomicBoolean(false)
        val poller = thread(start = true) {
            while (!stop.get()) {
                val item = vm.queue.value.firstOrNull()
                val status = item?.status
                if (status is QueueItemStatus.Converting) {
                    sawConverting = true
                    if (status.progress.progressAvailable) {
                        sawAvailable = true
                        seenPercents.add(status.progress.percent)
                    }
                }
                Thread.sleep(200)
            }
        }
        try {
            composeRule.onNodeWithTag("play_queue_button").performClick()
            waitForTag("conversion_status_card", 60_000)
            println("SMOKE second run converting")
            // Pause mid-encode (v0.3.0: an overflow-menu item).
            // The v0.2.12 smoke failed here: on a fast run the
            // encode can already be finished by the time Pause
            // is tapped — the pause item is gone (it only exists
            // while converting) and no row ever shows Paused.
            // Accept "Paused OR all Done" as the outcome; only
            // exercise the Paused row + resume when a pause
            // actually landed.
            composeRule.onNodeWithTag("queue_overflow_button").performClick()
            val pauseItemShown = composeRule.onAllNodesWithTag("pause_queue_button")
                .fetchSemanticsNodes().isNotEmpty()
            if (pauseItemShown) {
                composeRule.onNodeWithTag("pause_queue_button").performClick()
            } else {
                // Nothing to pause — dismiss the menu again.
                androidx.test.espresso.Espresso.pressBack()
                println("SMOKE Pause: encode already finished, no pause item shown")
            }
            waitUntilWithIdleRetry(60_000) {
                vm.queue.value.any { it.status is QueueItemStatus.Paused } ||
                    (vm.queue.value.isNotEmpty() &&
                        vm.queue.value.all { it.status is QueueItemStatus.Done })
            }
            val pausedObserved = vm.queue.value.any { it.status is QueueItemStatus.Paused }
            if (pausedObserved) {
                waitForTextSubstring("Paused", 30_000)
                println("SMOKE Pause: first file Paused")
                captureScreenshot(composeRule, "05b-paused")
                // Resume: Play restarts the paused file from scratch
                // (ffmpeg has no pause/resume — progress visibly resets).
                composeRule.onNodeWithTag("play_queue_button").performClick()
            } else {
                println("SMOKE Pause: skipped — run completed before pause landed")
            }
            waitUntilWithIdleRetry(300_000) {
                vm.queue.value.size == 2 &&
                    vm.queue.value.all { it.status is QueueItemStatus.Done }
            }
        } finally {
            stop.set(true)
            poller.join(5_000)
        }
        println(
            "SMOKE queue PROGRESS percents=$seenPercents " +
                "sawConverting=$sawConverting sawAvailable=$sawAvailable",
        )
        assertTrue(
            "Converting state was never observed during the queue run",
            sawConverting,
        )
        assertTrue(
            "ffmpeg never reported a real percent during the queue run " +
                "(percents seen: $seenPercents)",
            sawAvailable,
        )
        assertTrue(
            "Both queue files must be Done",
            vm.queue.value.all { it.status is QueueItemStatus.Done },
        )
        // Done rows offer Open + Share per file.
        assertEquals(
            "Expected Open action on both Done rows",
            2,
            composeRule.onAllNodesWithContentDescription("Open converted video")
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            "Expected Share action on both Done rows",
            2,
            composeRule.onAllNodesWithContentDescription("Share converted video")
                .fetchSemanticsNodes().size,
        )
        println("SMOKE queue Done: Open + Share on both rows")
        captureScreenshot(composeRule, "06-queue-done")

        // 9. Real MKV files on disk: two _vp9.mkv outputs.
        val outs = newestOutputFiles()
        val mediaStoreHits = queryMediaStore()
        println("SMOKE output dir contents: ${outputDirListing()}")
        println("SMOKE MediaStore ReVid entries: $mediaStoreHits")
        assertTrue(
            "Expected 2 _vp9.mkv outputs in Movies/ReVid " +
                "(dir: ${outputDirListing()}, MediaStore: $mediaStoreHits)",
            outs.size >= 2,
        )
        for (out in outs) {
            println("SMOKE OUTPUT file=${out.name} bytes=${out.length()}")
            assertTrue("Output ${out.name} is empty", out.length() > 0)
        }
        // No 0-byte phantom rows in MediaStore: the row for a real
        // file is created by the ASYNC MediaScanner, which can
        // still show bytes=0 seconds after the success screen (the
        // file itself is complete on disk). Poll until the scanner
        // catches up (bounded) and only fail on a row that STAYS
        // empty.
        var settledHits = mediaStoreHits
        var emptyRows = settledHits.filter { it.contains("bytes=0") }
        val settleDeadline = System.currentTimeMillis() + 60_000
        while (emptyRows.isNotEmpty() && System.currentTimeMillis() < settleDeadline) {
            Thread.sleep(2_000)
            settledHits = queryMediaStore()
            emptyRows = settledHits.filter { it.contains("bytes=0") }
        }
        println("SMOKE MediaStore after settle: $settledHits")
        assertTrue(
            "MediaStore has 0-byte phantom entries: $emptyRows",
            emptyRows.isEmpty(),
        )

        // 9. Portrait preview keeps 9:16 (#61): add the portrait
        // sample clip, open its detail screen, and check the frame
        // box is portrait, the full still is shown, and the
        // Convert button is still displayed without scrolling.
        // Runs last so the extra queue entry cannot disturb the
        // queue-size expectations in the steps above.
        val portraitUri = runBlocking {
            SampleVideoProvider.getOrCreatePortraitSampleVideo(
                InstrumentationRegistry.getInstrumentation().targetContext,
            )
        }
        assertTrue("Portrait sample video could not be generated", portraitUri != null)
        composeRule.runOnUiThread { vm.addVideos(listOf(portraitUri!!)) }
        waitForQueueSize(3)
        composeRule.onNodeWithText("sample_clip_portrait.mp4").performClick()
        waitForTag("detail_convert_button", 60_000)
        waitForTag("trim_preview_still", 60_000)
        Thread.sleep(2_000)
        captureScreenshot(composeRule, "07-detail-portrait")
        assertPreviewAspect(9f / 16f, "portrait sample")
        composeRule.onNodeWithTag("trim_preview_still").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_convert_button").assertIsDisplayed()
        println("SMOKE portrait detail: 9:16 frame, still shown, Convert button displayed")
    }

    private fun outputDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
        "ReVid",
    )

    private fun outputDirListing(): List<String> =
        outputDir().listFiles()?.map { "${it.name} (${it.length()} bytes)" } ?: emptyList()

    private fun newestOutputFiles(): List<File> = outputDir().listFiles()
        // Output names are <base>_vp9.mkv, <base>_vp9_1.mkv, ...
        // (see FormatUtils.generateUniqueOutputName) — a plain
        // endsWith("_vp9.mkv") misses the _1/_2 files.
        ?.filter { it.length() > 0 && OUTPUT_NAME_REGEX.containsMatchIn(it.name) }
        ?.sortedByDescending { it.lastModified() }
        ?: emptyList()

    companion object {
        private val OUTPUT_NAME_REGEX = Regex("""_vp9(_\d+)?\.mkv$""")
    }

    private fun queryMediaStore(): List<String> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val found = mutableListOf<String>()
        ctx.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
            ),
            "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?",
            arrayOf("%ReVid%"),
            null,
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            while (cursor.moveToNext()) {
                found.add(
                    "${cursor.getString(nameIdx)} " +
                        "durationMs=${cursor.getLong(durIdx)} " +
                        "bytes=${cursor.getLong(sizeIdx)}",
                )
            }
        }
        return found
    }
}
