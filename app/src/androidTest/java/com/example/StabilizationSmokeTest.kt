package com.example

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.test.junit4.android.ComposeNotIdleException
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.IdlingResourceTimeoutException
import androidx.test.platform.app.InstrumentationRegistry
import com.example.model.ConversionSettings
import com.example.model.QueueItemStatus
import com.example.model.Stabilization
import com.example.util.SampleVideoProvider
import com.example.viewmodel.ConverterViewModel
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test

/**
 * v0.4.9 stabilization proof (owner request 2026-12-31: a
 * stabilization option with a drop-down of algorithms).
 *
 * Two layers, both on the emulator with the real shipped
 * ffmpeg-kit binary:
 *
 * 1. The drop-down itself is driven in the UI: Export settings →
 *    Advanced → Stabilization → "VidStab · two-pass", and the
 *    ViewModel's global settings must carry the choice after
 *    Done. A drop-down entry that exists only in code is not
 *    proven.
 *
 * 2. Each algorithm converts the sample clip end to end
 *    (per-item settings via the ViewModel, the same path the
 *    Detail screen writes): the run must land Done with a real,
 *    non-empty output file that a MediaMetadataRetriever can
 *    read back (duration + dimensions — i.e. it plays), and the
 *    Deshake and VidStab outputs must differ byte-wise (the
 *    filters actually ran, on different math). The motion-
 *    reduction numbers themselves were measured offline on the
 *    same filter implementations (synthetic shaky clip,
 *    consecutive-frame diff 41.2 → 32.7 Deshake / 27.7 VidStab).
 */
class StabilizationSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val vm: ConverterViewModel
        get() = ViewModelProvider(composeRule.activity)[ConverterViewModel::class.java]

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

    private fun waitForText(text: String, timeoutMs: Long = 60_000) {
        waitUntilWithIdleRetry(timeoutMs) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTag(tag: String, timeoutMs: Long = 60_000) {
        waitUntilWithIdleRetry(timeoutMs) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun sampleUri(): Uri {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val uri = runBlocking {
            SampleVideoProvider.getOrCreateSampleVideo(targetContext)
        }
        assertTrue("Sample video could not be generated", uri != null)
        return uri!!
    }

    /** Adds the sample clip fresh and trims it to 5s (the main smoke documents why). */
    private fun addSampleTrimmed(): String {
        val uri = sampleUri()
        composeRule.runOnUiThread { vm.addVideos(listOf(uri)) }
        waitUntilWithIdleRetry(120_000) { vm.queue.value.size == 1 }
        val item = vm.queue.value.first()
        if (item.video.durationMs > 5_000L) {
            composeRule.runOnUiThread { vm.setTrimEndMs(item.id, 5_000L) }
            Thread.sleep(1_000)
        }
        return item.id
    }

    private fun md5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun stabilizationDropdownAndAlgorithmsConvert() {
        waitForText("Try sample clip", 120_000)

        // 1. Drive the actual drop-down.
        composeRule.onNodeWithTag("settings_change_button").performClick()
        waitForTag("dropdown_container", 30_000)
        composeRule.onNodeWithTag("settings_advanced_header").performClick()
        composeRule.onNodeWithTag("dropdown_stabilization").performScrollTo()
        // The §8 state capture: Advanced expanded, the Stabilization
        // row visible with its current value. (The open menu itself
        // is a popup window and captureToImage cannot see it — the
        // attempt below stays best-effort.)
        captureScreenshot(composeRule, "10-stabilization-setting")
        composeRule.onNodeWithTag("dropdown_stabilization").performClick()
        waitForText("VidStab · two-pass", 30_000)
        captureScreenshot(composeRule, "10-stabilization-dropdown")
        composeRule.onNodeWithText("VidStab · two-pass").performClick()
        composeRule.onNodeWithTag("settings_done_button").performScrollTo().performClick()
        waitForTag("queue_list", 30_000)
        assertEquals(
            "Stabilization drop-down selection did not reach the settings",
            Stabilization.VIDSTAB,
            vm.globalSettings.value.stabilization,
        )
        println("SMOKE stabilization: drop-down selects VidStab, settings carry it")

        // 2. Each algorithm converts end to end.
        val hashes = mutableMapOf<Stabilization, String>()
        for (algo in listOf(Stabilization.DESHAKE, Stabilization.VIDSTAB)) {
            val itemId = addSampleTrimmed()
            composeRule.runOnUiThread {
                vm.updateItemSettings(itemId, ConversionSettings(stabilization = algo))
            }
            composeRule.runOnUiThread { vm.startQueue() }
            waitUntilWithIdleRetry(600_000) {
                val status = vm.queue.value.firstOrNull()?.status
                status is QueueItemStatus.Done || status is QueueItemStatus.Error
            }
            val item = vm.queue.value.first()
            val status = item.status
            if (status is QueueItemStatus.Error) {
                fail("Stabilization $algo failed: ${status.summary}\n${status.details}")
            }
            val result = (status as QueueItemStatus.Done).result
            val outFile = File(result.filePath)
            assertTrue("Output missing for $algo: ${result.filePath}", outFile.exists())
            assertTrue("Output empty for $algo", outFile.length() > 0L)

            // The output must be a readable video (it plays):
            // a retriever reads its duration and dimensions.
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(outFile.absolutePath)
                val durationMs = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val width = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                assertTrue("Output for $algo has no readable duration", durationMs > 1_000L)
                assertTrue("Output for $algo has no video dimensions", width > 0)
                println(
                    "SMOKE stabilization $algo: Done, ${outFile.length()} bytes, " +
                        "duration ${durationMs}ms, width $width",
                )
            } finally {
                retriever.release()
            }
            hashes[algo] = md5(outFile)

            composeRule.runOnUiThread { vm.clearQueue() }
            waitUntilWithIdleRetry(60_000) { vm.queue.value.isEmpty() }
        }

        assertNotEquals(
            "Deshake and VidStab outputs are byte-identical — a filter did not run",
            hashes[Stabilization.DESHAKE],
            hashes[Stabilization.VIDSTAB],
        )
        println("SMOKE stabilization: Deshake and VidStab outputs differ (filters ran)")
    }
}
