package com.example

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.model.ConversionSettings
import com.example.model.QueueItemStatus
import com.example.model.Stabilization
import com.example.service.ConversionService
import com.example.util.SampleVideoProvider
import com.example.viewmodel.ConverterViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test

/**
 * v0.4.11 background-survival proof (owner report 2027-01-01: a
 * long free VidStab conversion had no foreground service and no
 * notification — the system could kill it in the background, and
 * the progress sat at 00:00 through the whole detect pass).
 *
 * Runs as a FREE user on purpose — that is the regression being
 * pinned: until v0.4.10 the ConversionService was gated on Pro,
 * so this exact flow ran unprotected. The test starts a queue of
 * VidStab conversions (two-pass: the phase that used to report
 * nothing) and, while it runs, observes from the OS side:
 *
 *  - the ConversionService in the foreground state,
 *  - its notification posted on the conversions channel,
 *  - queue progress that actually advances (percent / processed /
 *    elapsed — the shared scale the notification renders).
 *
 * After the run it asserts every item is Done and the
 * notification is gone (the service stopped with the run).
 */
class BackgroundConversionSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val vm: ConverterViewModel
        get() = ViewModelProvider(composeRule.activity)[ConverterViewModel::class.java]

    private val appContext: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun sampleUri(): Uri {
        val uri = runBlocking {
            SampleVideoProvider.getOrCreateSampleVideo(appContext)
        }
        assertTrue("Sample video could not be generated", uri != null)
        return uri!!
    }

    @Test
    fun freeVidStabRunIsForegroundServiceBackedWithLiveProgress() {
        // The premise: this is the free tier. If Pro were on, the
        // test would prove nothing about the v0.4.11 fix.
        assertEquals(
            "Test must run as a free user (the regression was the Pro gate)",
            false,
            vm.isPro.value,
        )

        // Android 13+: the FGS notification only surfaces once
        // POST_NOTIFICATIONS is granted (the WL-51 finding — with
        // notifications off, startForeground returns cleanly and
        // activeNotifications stays 0). The app asks at conversion
        // start since v0.4.11; here the grant stands in for the
        // user tapping Allow, exactly as the WL-51 demo does.
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(
                "pm grant ${appContext.packageName} android.permission.POST_NOTIFICATIONS",
            ).close()
        Thread.sleep(500)

        composeRule.waitUntil(120_000) {
            composeRule.onAllNodesWithText("Try sample clip")
                .fetchSemanticsNodes().isNotEmpty()
        }

        val uri = sampleUri()
        composeRule.runOnUiThread { vm.addVideos(listOf(uri, uri, uri, uri)) }
        composeRule.waitUntil(60_000) { vm.queue.value.size == 4 }
        for (item in vm.queue.value) {
            if (item.video.durationMs > 5_000L) {
                composeRule.runOnUiThread { vm.setTrimEndMs(item.id, 5_000L) }
            }
            composeRule.runOnUiThread {
                vm.updateItemSettings(
                    item.id,
                    ConversionSettings(stabilization = Stabilization.VIDSTAB),
                )
            }
        }

        val notifications = appContext.getSystemService(NotificationManager::class.java)
        val activityManager = appContext.getSystemService(ActivityManager::class.java)
        var serviceForegroundSeen = false
        var notificationSeen = false
        var progressSeen = false

        composeRule.runOnUiThread { vm.startQueue() }

        val deadline = System.currentTimeMillis() + 600_000
        while (true) {
            if (notifications.activeNotifications.any {
                    it.notification.channelId == "convert264_conversions"
                }
            ) {
                notificationSeen = true
            }
            @Suppress("DEPRECATION")
            if (activityManager.getRunningServices(50).any {
                    it.service.className == ConversionService::class.java.name && it.foreground
                }
            ) {
                serviceForegroundSeen = true
            }
            if (vm.queue.value.any { item ->
                    val s = item.status
                    s is QueueItemStatus.Converting && s.progress.progressAvailable &&
                        (s.progress.percent > 0 || s.progress.currentTrimProgressMs > 0L ||
                            s.progress.elapsedSeconds > 0L)
                }
            ) {
                progressSeen = true
            }
            val allDone = vm.queue.value.isNotEmpty() &&
                vm.queue.value.all { it.status is QueueItemStatus.Done }
            if (allDone) break
            if (vm.queue.value.any { it.status is QueueItemStatus.Error }) {
                val err = vm.queue.value.first { it.status is QueueItemStatus.Error }
                    .status as QueueItemStatus.Error
                fail("Conversion errored: ${err.summary}\n${err.details}")
            }
            if (System.currentTimeMillis() > deadline) {
                fail(
                    "Timed out waiting for the VidStab queue to finish; " +
                        "statuses=${vm.queue.value.map { it.status::class.simpleName }}",
                )
            }
            Thread.sleep(100)
        }

        assertTrue("ConversionService was never observed in the foreground state", serviceForegroundSeen)
        assertTrue("The conversion notification was never posted", notificationSeen)
        assertTrue("Progress never advanced past the initial 00:00 state", progressSeen)
        println("SMOKE background: service foreground + notification + live progress observed (free user, VidStab)")

        // The service stops with the run: the notification goes away.
        val goneDeadline = System.currentTimeMillis() + 30_000
        var notificationGone = false
        while (System.currentTimeMillis() < goneDeadline) {
            if (notifications.activeNotifications.none {
                    it.notification.channelId == "convert264_conversions"
                }
            ) {
                notificationGone = true
                break
            }
            Thread.sleep(250)
        }
        assertTrue("Notification still posted 30s after the run ended", notificationGone)
        println("SMOKE background: notification cleared after the run")
    }
}
