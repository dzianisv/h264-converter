package com.example

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.android.ComposeNotIdleException
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.NotificationCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.IdlingResourceTimeoutException
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.example.model.QueueItemStatus
import com.example.util.SampleVideoProvider
import com.example.viewmodel.ConverterViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test

/**
 * Marker for demo-only instrumented tests (WL-51).
 *
 * The foreground-service demo test forces Pro on via a persisted
 * `pro_unlocked` pref and backgrounds the app, so it must never run
 * inside the full smoke: it would leak `pro_unlocked=true` into
 * ProUpsellTest, which expects a free user. The smoke script
 * excludes this annotation
 * (`-Pandroid.testInstrumentationRunnerArguments.notAnnotation=com.example.DemoOnly`).
 * RUNTIME retention so the runner can see it.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class DemoOnly

/**
 * Records the demo video for the Play Console foreground-service
 * declaration (WL-51): FOREGROUND_SERVICE_DATA_SYNC, "Media
 * transcoding". Run ONLY via tool/fg-demo-test.sh / the
 * fg-service-demo workflow — never inside the full smoke (see
 * [DemoOnly]).
 *
 * Flow (screen-recorded by the script):
 *   1. Seed `pro_unlocked=true` in the "convert264" prefs BEFORE
 *      launch (createEmptyComposeRule + ActivityScenario — the
 *      auto-launch rule would start the activity too early).
 *   2. Launch, wait ~20s for billing to settle, assert Pro is
 *      still on (the Play-flavor billing provider reports
 *      UNAVAILABLE on the AOSP emulator and must NOT overwrite
 *      the cached flag).
 *   3. Add the sample clip SIX times, trim to 5s, MKV / VP9 /
 *      Opus. One 3s clip encodes in ~3-6s on the CI emulator
 *      (run 47027060536: the single-copy conversion finished
 *      before the notification poll ever saw the service), so a
 *      single copy gives no observable backgrounded window — six
 *      sequential copies give ~20-35s of it, which is what the
 *      video must show.
 *   4. Play -> poll the ConversionService notification IMMEDIATELY
 *      (before any screenshot AND before waiting for the converting
 *      card — under load the Compose idle-wait for the card can burn
 *      most of the conversion window, and the notification lives only
 *      while the conversion runs; run 47031339231 polled after the
 *      card wait and saw nothing for 30s). Before Play, a plain-notify
 *      probe posts the service's exact notification on the same
 *      channel and logs areNotificationsEnabled + channel importance
 *      (run 47046136816: startForeground returned cleanly yet no
 *      notification ever appeared — the probe says whether the
 *      notify path itself works on this emulator). Each poll second logs
 *      active notification channels, queue status, isPro, AND whether
 *      ConversionService is in the running-services list, so the next
 *      run's evidence distinguishes "service never started" from
 *      "service ran but its notification never appeared". Assert
 *      isPro once more right before Play, with its own message, so a
 *      billing flip is distinguishable from a service failure.
 *      Dismiss a "System UI isn't responding" ANR dialog best-effort
 *      at launch (run 47031339231: the dialog sat over the screen for
 *      the whole run and would make the demo clip unusable).
 *   5. Home (UiDevice) -> pull the notification shade so the
 *      video shows the "Converting…" notification.
 *   6. Poll the ViewModel queue (direct polling only — the
 *      activity is paused, no Compose APIs) until ALL copies
 *      are Done.
 *   7. Assert a real non-empty _vp9.mkv output in Movies/ReVid.
 *
 * FGDEMO markers (epoch millis) delimit the clip window the
 * script trims the recording to: window_start_ms /
 * window_end_ms, plus phase markers (converting, backgrounded,
 * notification shown, done).
 */
@DemoOnly
class ForegroundServiceDemoTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private var activity: ComponentActivity? = null

    private val vm: ConverterViewModel
        get() = ViewModelProvider(activity!!)[ConverterViewModel::class.java]

    private fun fgdemo(phase: String) {
        println("FGDEMO $phase ms=${System.currentTimeMillis()}")
    }

    private fun waitForText(text: String, timeoutMs: Long = 60_000) {
        waitUntilWithIdleRetry(timeoutMs) {
            composeRule.onAllNodesWithText(text)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * waitUntil with retries around Compose idle timeouts — same
     * shape as ReVidSmokeTest: under encode load the emulator's
     * compositor goes unresponsive and fetchSemanticsNodes throws
     * ComposeNotIdleException instead of returning "not found yet".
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

    /**
     * Dismisses the "System UI isn't responding" ANR dialog
     * best-effort (run 47031339231: the dialog sat over the screen
     * from before launch through the whole run — it would make the
     * demo clip unusable and it blocks the notification-shade pull).
     * Only clicks "Wait" when the ANR dialog text itself is present,
     * so no app button is ever touched. Never fails the test.
     */
    private fun dismissSystemUiAnr(instrumentation: android.app.Instrumentation) {
        try {
            val device = UiDevice.getInstance(instrumentation)
            val anr = device.findObject(By.text("System UI isn't responding"))
            if (anr == null) {
                println("FGDEMO no System UI ANR dialog present")
                return
            }
            val wait = device.findObject(By.text("Wait"))
            if (wait != null) {
                // UiObject.click() returns Unit (and throws if the
                // node is gone) — it is not a Boolean condition.
                wait.click()
                println("FGDEMO System UI ANR dialog dismissed via Wait")
            } else {
                println("FGDEMO System UI ANR dialog present but Wait not clickable")
            }
            Thread.sleep(2_000)
        } catch (e: Exception) {
            println("FGDEMO ANR dismiss failed (best effort, continuing): $e")
        }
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

    /** Picks one option from a settings dropdown (tag -> menu text). */
    private fun selectDropdownOption(dropdownTag: String, optionText: String) {
        composeRule.onNodeWithTag(dropdownTag).performClick()
        waitForText(optionText, 30_000)
        composeRule.onNodeWithText(optionText).performClick()
        waitForText(optionText, 30_000)
        println("FGDEMO settings: $dropdownTag -> $optionText")
    }

    private fun outputDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
        "ReVid",
    )

    private fun newestOutputFiles(): List<File> = outputDir().listFiles()
        ?.filter { it.length() > 0 && OUTPUT_NAME_REGEX.containsMatchIn(it.name) }
        ?.sortedByDescending { it.lastModified() }
        ?: emptyList()

    companion object {
        private val OUTPUT_NAME_REGEX = Regex("""_vp9(_\d+)?\.mkv$""")
        private const val CHANNEL_ID = "convert264_conversions"
        /**
         * Copies of the 3s sample clip queued for the demo. One copy
         * encodes in ~3-6s on the CI emulator, so a single copy gives
         * no observable backgrounded window (run 47027060536 failed
         * exactly there); six sequential copies give ~20-35s.
         */
        private const val DEMO_QUEUE_COPIES = 6
    }

    @Test
    fun foregroundServiceDemoRecordsBackgroundConversion() {
        val windowStartMs = System.currentTimeMillis()
        println("FGDEMO window_start_ms=$windowStartMs")

        // (a) Seed Pro BEFORE launch: the ViewModel reads
        // "pro_unlocked" from the "convert264" prefs at init, so
        // the flag must already be there when the activity starts.
        // commit() is synchronous — the write is on disk before
        // launch returns.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        targetContext.getSharedPreferences("convert264", Context.MODE_PRIVATE)
            .edit().putBoolean("pro_unlocked", true).commit()
        println("FGDEMO pro seeded: pro_unlocked=true")

        // WL-51 grant (run 47054476493): the emulator has the app's
        // notifications OFF — areNotificationsEnabled=false, the
        // pre-Play probe notification never appeared, the service's
        // startForeground returned cleanly yet activeNotifications
        // stayed 0 and the system stopped the service on "Stop FGS
        // timeout". Grant POST_NOTIFICATIONS (declared in the
        // manifest) before launch so the notification path is live;
        // fail fast with the cause named if the grant did not take.
        instrumentation.uiAutomation.executeShellCommand(
            "pm grant ${targetContext.packageName} android.permission.POST_NOTIFICATIONS",
        )
        Thread.sleep(1_000)
        val notificationsEnabledAfterGrant = targetContext
            .getSystemService(NotificationManager::class.java)
            ?.areNotificationsEnabled() ?: false
        println("FGDEMO notificationsEnabled after grant=$notificationsEnabledAfterGrant")
        assertTrue(
            "POST_NOTIFICATIONS grant did not take (areNotificationsEnabled=false " +
                "after pm grant) — the FGS notification cannot appear and the " +
                "service will be stopped on FGS timeout (run 47054476493)",
            notificationsEnabledAfterGrant,
        )

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activity = it }

        try {
            // (b) Wait for the launch screen, then ~20s for
            // billing to settle. On the AOSP emulator (no Play
            // Store) the Play-flavor provider reports UNAVAILABLE
            // and must keep the cached flag — if isPro is false
            // here, billing overwrote it.
            waitForText("Try sample clip", 120_000)
            dismissSystemUiAnr(instrumentation)
            captureScreenshot(composeRule, "fg-01-launch")
            Thread.sleep(20_000)
            assertTrue(
                "Pro flag lost after launch: billing overwrote the cached Pro flag " +
                    "(expected pro_unlocked=true to survive refreshPro on the " +
                    "no-Play-Store emulator, but vm.isPro is false)",
                vm.isPro.value,
            )
            println("FGDEMO pro confirmed after billing settle: isPro=true")

            // (c) Sample clip (6 copies — see DEMO_QUEUE_COPIES) ->
            // trim to 5s (the generated sample can report ~37s on a
            // slow emulator — never encode the full length) -> MKV /
            // VP9 / Opus. VP9 software encode is slow — that is what
            // gives a comfortable backgrounded window for the video.
            val uri = sampleUri()
            composeRule.runOnUiThread {
                repeat(DEMO_QUEUE_COPIES) { vm.addVideos(listOf(uri)) }
            }
            waitUntilWithIdleRetry(120_000) { vm.queue.value.size == DEMO_QUEUE_COPIES }
            composeRule.runOnUiThread {
                for (item in vm.queue.value) {
                    if (item.video.durationMs > 5_000L) {
                        vm.setTrimEndMs(item.id, 5_000L)
                    }
                }
            }
            Thread.sleep(1_000)
            // v0.3.0: settings live on their own screen — Home's
            // "Change" opens it, the codec dropdowns sit in the
            // collapsed "Advanced" section, "Done" returns.
            composeRule.onNodeWithTag("settings_change_button").performClick()
            waitForText("Export settings", 30_000)
            selectDropdownOption("dropdown_container", "Matroska (MKV)")
            composeRule.onNodeWithTag("settings_advanced_header").performClick()
            selectDropdownOption("dropdown_video_codec", "VP9")
            selectDropdownOption("dropdown_audio_codec", "Opus")
            captureScreenshot(composeRule, "fg-02-settings")
            composeRule.onNodeWithTag("settings_done_button").performClick()
            // Back on Home: the queue rows are visible again
            // (the empty-state "Try sample clip" card is not —
            // the queue holds the 6 demo copies).
            waitForText("sample_clip.mp4", 30_000)

            // (d) Play -> poll the ConversionService notification
            // IMMEDIATELY. No waitForTag first: under load the Compose
            // idle-wait for the converting card can burn most of the
            // conversion window (run 47031339231 polled only after the
            // card wait and saw nothing for 30s while the first item
            // was already Done). Each poll second records the active
            // notification channels, the queue status, isPro, AND
            // whether ConversionService is in the running-services
            // list — the three outcomes below are distinguishable in
            // the evidence, instead of one "notification not active"
            // line that cannot tell "service never started" from
            // "service ran, notification never visible". Assert Pro
            // once more right before Play: a billing refresh landing
            // between step (b) and here would flip isPro to false
            // and startQueue would silently skip the service — that
            // failure must read as a billing flip, not a service
            // failure.
            assertTrue(
                "Pro flag lost between billing settle and Play: " +
                    "billing refresh overwrote the cached Pro flag " +
                    "(vm.isPro false at Play time, so startQueue " +
                    "never started ConversionService)",
                vm.isPro.value,
            )
            println("FGDEMO pro confirmed at Play: isPro=true")
            // WL-51 probe (run 47046136816): the service's
            // startForeground returned cleanly yet no notification
            // ever appeared, and plain notify() calls also left
            // activeNotifications at 0 — so the notification path
            // itself is unproven on this emulator. Post a plain
            // notification built exactly like the service's, on
            // the same channel, BEFORE Play: if it appears, the
            // notify path works and the fault is
            // startForeground-specific; if it does not, the
            // notification itself is suppressed (channel /
            // app-level block / icon) and the fix is there, not
            // in the service. Cancel it before Play so the poll
            // can only see the service's own notification.
            // (Run 47054476493 proved the app-level block:
            // notificationsEnabled=false. The test now grants
            // POST_NOTIFICATIONS before launch, so a probe
            // failure here means channel/icon, not the grant.)
            val probeManager =
                targetContext.getSystemService(NotificationManager::class.java)
            val probeChannel = probeManager?.getNotificationChannel(CHANNEL_ID)
            println(
                "FGDEMO probe notificationsEnabled=${probeManager?.areNotificationsEnabled()} " +
                    "channelImportance=${probeChannel?.importance}",
            )
            val probeNotification = NotificationCompat.Builder(targetContext, CHANNEL_ID)
                .setContentTitle("ReVid")
                .setContentText("probe")
                .setSmallIcon(android.R.drawable.ic_menu_upload)
                .setOngoing(true)
                .build()
            probeManager?.notify(999, probeNotification)
            Thread.sleep(2_000)
            val probeActive = probeManager?.activeNotifications
                ?.any { it.notification.channelId == CHANNEL_ID } ?: false
            println(
                "FGDEMO probe active=$probeActive " +
                    "activeNotifications=${probeManager?.activeNotifications?.size}",
            )
            probeManager?.cancel(999)
            Thread.sleep(1_000)
            val probeCleared = probeManager?.activeNotifications
                ?.none { it.notification.channelId == CHANNEL_ID } ?: true
            println("FGDEMO probe cleared=$probeCleared")
            assertTrue(
                "Probe notification did not clear after cancel — the poll " +
                    "cannot tell the service's notification from the probe's",
                probeCleared,
            )
            composeRule.onNodeWithTag("play_queue_button").performClick()
            fgdemo("converting")
            val notificationManager =
                targetContext.getSystemService(NotificationManager::class.java)
            val activityManager =
                targetContext.getSystemService(ActivityManager::class.java)
            var notificationActive = false
            var serviceEverRunning = false
            var pollSecondsWhileConverting = 0
            var sawConverting = false
            val notifDeadline = System.currentTimeMillis() + 60_000
            while (System.currentTimeMillis() < notifDeadline) {
                val activeChannels = notificationManager?.activeNotifications
                    ?.map { it.notification.channelId } ?: emptyList()
                val statuses = vm.queue.value.map { it.status }
                val convertingCount = statuses.count { it is QueueItemStatus.Converting }
                val serviceRunning = activityManager
                    ?.getRunningServices(Int.MAX_VALUE)
                    ?.any { it.service.className == "com.example.service.ConversionService" }
                    ?: false
                if (serviceRunning) serviceEverRunning = true
                if (convertingCount > 0) {
                    sawConverting = true
                    pollSecondsWhileConverting++
                }
                println(
                    "FGDEMO poll activeChannels=$activeChannels " +
                        "converting=$convertingCount firstStatus=${statuses.firstOrNull()} " +
                        "isPro=${vm.isPro.value} serviceRunning=$serviceRunning",
                )
                notificationActive = activeChannels.contains(CHANNEL_ID)
                if (notificationActive) break
                Thread.sleep(1_000)
            }
            // Three distinct failures, not one opaque line:
            // (1) the service never started while the queue was
            // converting — start not delivered; (2) the service ran
            // but its notification never appeared — observation /
            // rendering failure, not a missing service; (3) the
            // conversion finished before the poll could observe it —
            // window too short (needs a longer encode, not a re-run).
            val firstStatusAtEnd = vm.queue.value.firstOrNull()?.status
            if (!notificationActive && !serviceEverRunning && sawConverting) {
                fail(
                    "Foreground-service notification is not active after Play " +
                        "AND ConversionService never appeared in the running-services " +
                        "list while the queue was converting ($pollSecondsWhileConverting " +
                        "poll seconds with items Converting; first item status at poll " +
                        "end: $firstStatusAtEnd, isPro=${vm.isPro.value}) — the service " +
                        "start was never delivered for the Pro conversion",
                )
            }
            if (!notificationActive && serviceEverRunning) {
                fail(
                    "Foreground-service notification is not active after Play " +
                        "although ConversionService WAS running ($pollSecondsWhileConverting " +
                        "poll seconds with items Converting; first item status at poll " +
                        "end: $firstStatusAtEnd, isPro=${vm.isPro.value}) — the service " +
                        "ran but its notification never appeared in activeNotifications " +
                        "(observation/rendering failure, not a missing service; " +
                        "pre-Play probe active=$probeActive)",
                )
            }
            assertTrue(
                "Foreground-service notification is not active after Play " +
                    "(no active notification on channel $CHANNEL_ID — " +
                    "the conversion finished before the poll could observe it; " +
                    "first item status at poll end: $firstStatusAtEnd, " +
                    "isPro=${vm.isPro.value}, poll seconds while converting: " +
                    "$pollSecondsWhileConverting)",
                notificationActive,
            )
            fgdemo("notification shown")
            println("FGDEMO foreground-service notification active on $CHANNEL_ID")
            captureScreenshot(composeRule, "fg-03-converting")

            // (e) Background the app, then pull the notification
            // shade so the video shows the "Converting…"
            // notification. From here on, ONLY direct vm polling
            // (Thread.sleep loop) — the activity is paused, so no
            // Compose APIs.
            val device = UiDevice.getInstance(instrumentation)
            device.pressHome()
            fgdemo("backgrounded")
            println("FGDEMO pressed Home, app backgrounded")
            val shadeOpened = device.openNotification()
            println("FGDEMO notification shade opened=$shadeOpened")
            // Hold the shade open a few seconds so the recording
            // captures the "Converting…" notification.
            Thread.sleep(5_000)

            // (f) Poll until ALL copies are Done while backgrounded.
            val doneDeadline = System.currentTimeMillis() + 300_000
            var done = false
            while (System.currentTimeMillis() < doneDeadline) {
                val items = vm.queue.value
                val errored = items.firstOrNull { it.status is QueueItemStatus.Error }
                if (errored != null) {
                    fail("Conversion failed while backgrounded: ${errored.status}")
                }
                if (items.size == DEMO_QUEUE_COPIES &&
                    items.all { it.status is QueueItemStatus.Done }
                ) {
                    done = true
                    break
                }
                Thread.sleep(2_000)
            }
            assertTrue(
                "Conversion did not finish within 300s while backgrounded " +
                    "(final statuses: ${vm.queue.value.map { it.status }})",
                done,
            )
            fgdemo("done")
            println("FGDEMO conversion Done while backgrounded")

            // (g) Real non-empty output on disk.
            val outs = newestOutputFiles()
            println("FGDEMO output dir: ${outputDir().listFiles()?.map { "${it.name} (${it.length()} bytes)" }}")
            assertTrue(
                "No _vp9.mkv output in Movies/ReVid after backgrounded conversion",
                outs.isNotEmpty(),
            )
            val out = outs.first()
            println("FGDEMO OUTPUT file=${out.name} bytes=${out.length()}")
            assertTrue("Output ${out.name} is empty", out.length() > 0)
            assertTrue(
                "Expected all $DEMO_QUEUE_COPIES sample-clip copies to be Done",
                vm.queue.value.all { it.status is QueueItemStatus.Done },
            )
        } finally {
            // End marker here, not after the try: a failing run
            // (notification assert) never reaches the lines below,
            // and without window_end_ms the script cannot trim the
            // clip to the observed window for diagnosis.
            println("FGDEMO window_end_ms=${System.currentTimeMillis()}")
            scenario.close()
        }
    }
}
