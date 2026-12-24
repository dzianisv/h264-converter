package com.example

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.android.ComposeNotIdleException
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.core.app.NotificationCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.IdlingResourceTimeoutException
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import com.example.model.QueueItemStatus
import com.example.util.SampleVideoProvider
import com.example.viewmodel.ConverterViewModel
import java.io.File
import java.util.regex.Pattern
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test

/**
 * Re-shoots the foreground-service demo video via the Files-app share
 * flow (WL-52, founder request Dec 3, 2026). REPLACES the WL-51 clip
 * (fg-service-demo-trimmed.mp4 — hosting of the old clip is cancelled):
 * in the Files app (dark theme), long-press a video file -> Share ->
 * "Convert to H.264" -> Play/Go -> background the app -> the
 * conversion continues with the foreground-service notification
 * visible in the shade.
 *
 * Run ONLY via tool/fg-demo-test.sh / the fg-service-demo workflow —
 * never inside the full smoke (see [DemoOnly]).
 *
 * TWO MainActivity instances (run 47070970373 — the first WL-52 run
 * failed exactly here, and the fix is this class's shape, not a
 * retry): the test pre-launches MainActivity via ActivityScenario to
 * verify Pro/billing, but the share from Files starts the target
 * with FLAG_ACTIVITY_NEW_TASK, so the system creates a SECOND
 * MainActivity in a NEW task (onCreate with the SEND intent, NOT
 * onNewIntent on the pre-launched instance) — logcat 09:10:29 shows
 * handleIntent running at onCreate:29, and the frame at 09:10:29
 * shows the new instance WITH sample_clip.mp4 queued. The
 * pre-launched instance's ViewModel stays empty forever, so polling
 * it deadlocks the test for 60s. The test therefore NEVER holds a
 * ViewModel across the share: [vm] re-resolves the currently RESUMED
 * MainActivity via ActivityLifecycleMonitorRegistry on every access
 * (falling back to the last-seen instance while the app is
 * backgrounded, when nothing is RESUMED), and every UI tap after
 * the share goes through UiAutomator (text / content-description),
 * which operates on whatever is in the foreground — never through
 * the Compose rule, which is bound to the pre-launched instance.
 * This is test-only: the app behaved correctly (the new instance
 * queued the shared file, frame-proven); no app change.
 *
 * Flow (screen-recorded by the script):
 *   1. Seed `pro_unlocked=true` + grant POST_NOTIFICATIONS (WL-51
 *      run 47054476493: the emulator has the app's notifications OFF,
 *      so without the grant no notification can post and the service
 *      is stopped on "Stop FGS timeout").
 *   2. Enable dark mode (`cmd uimode night yes`) before launch, so
 *      the whole clip — Files app and ReVid — is dark. The mode is
 *      logged (`settings get secure ui_night_mode`, 2 = night yes)
 *      but NOT asserted: the frame verification after the run is
 *      what proves dark theme, not the command's exit code.
 *   3. Launch MainActivity, wait ~20s for billing to settle, assert
 *      Pro is still on.
 *   4. Generate the sample clip (SampleVideoProvider — app-private
 *      cacheDir, invisible to Files) and stage a copy in Downloads
 *      via MediaStore, so the Files app can see it. Raw file writes
 *      to /sdcard/Download fail on API 35 (scoped storage), hence
 *      the MediaStore insert.
 *   5. Home -> launch the Files app (Files by Google first, AOSP
 *      DocumentsUI second — the CI emulator is AOSP, so DocumentsUI
 *      is expected; the package tried is logged) -> Downloads ->
 *      long-press sample_clip.mp4 -> Share -> pick the
 *      "Convert to H.264" target on the system share sheet (scrolled
 *      into view; a missing target fails with a named cause, never a
 *      silent skip).
 *   6. The share lands in the NEW MainActivity instance (onCreate);
 *      the test re-resolves the ViewModel, polls the queue for the
 *      shared item, then adds 5 more copies of the same URI (6
 *      total: one 3s clip encodes in ~3-6s, a single copy gives no
 *      observable backgrounded window). MKV / VP9 / Opus via
 *      UiAutomator taps on the dropdown values.
 *   7. Play (UiAutomator tap on "Start converting queue") -> poll
 *      the ConversionService notification IMMEDIATELY (WL-51 runs
 *      47031339231/47038118116: poll after the card wait misses the
 *      window; three distinct failure messages).
 *   8. Home (UiDevice) -> pull the notification shade so the video
 *      shows the "Converting…" notification -> poll until ALL copies
 *      are Done -> assert a real non-empty _vp9.mkv output in
 *      Movies/ReVid.
 *
 * A direct intent launch is NOT a fallback here: the point of this
 * test is the Files UI path the founder asked for. If the Files app
 * or the share sheet proves undrivable on this emulator, the test
 * FAILS with the exact step named (see the fail() messages) and the
 * run stops — it never fakes the flow by launching the intent
 * directly.
 *
 * FGDEMO markers (epoch millis) delimit the clip window the script
 * trims the recording to: window_start_ms / window_end_ms, plus
 * phase markers (shared, converting, backgrounded, notification
 * shown, done).
 */
@DemoOnly
class ForegroundServiceShareDemoTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private var activity: ComponentActivity? = null

    /**
     * Last MainActivity instance seen RESUMED. The share creates a
     * second instance (see the class comment) — while the app is
     * backgrounded nothing is RESUMED, so the last-seen instance is
     * the fallback. Never null after the first resolution.
     */
    private var lastActivity: ComponentActivity? = null

    /**
     * The ViewModel of the CURRENT MainActivity instance, re-resolved
     * on every access. The pre-launched instance's ViewModel is
     * stale after the share (run 47070970373: polling it deadlocks —
     * the shared file lands in the second instance's queue), so no
     * ViewModel is ever cached across the share boundary.
     */
    private val vm: ConverterViewModel
        get() = ViewModelProvider(currentActivity()!!)[ConverterViewModel::class.java]

    /**
     * The currently RESUMED MainActivity, or the last-seen one while
     * the app is backgrounded (Home / shade: nothing is RESUMED).
     * Falls back to the ActivityScenario instance before any
     * resolution. getActivitiesInStage must run on the main thread.
     */
    private fun currentActivity(): ComponentActivity? {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var resumed: ComponentActivity? = null
        instrumentation.runOnMainSync {
            resumed = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>()
                .firstOrNull()
        }
        if (resumed != null) {
            lastActivity = resumed
            return resumed
        }
        return lastActivity ?: activity
    }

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
     * Runs a shell command via UiAutomation and returns its stdout.
     * Used for the dark-mode toggle + readback (the command's exit
     * code proves nothing — the frame verification proves dark).
     */
    private fun shell(instrumentation: android.app.Instrumentation, cmd: String): String {
        val pfd: ParcelFileDescriptor =
            instrumentation.uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd)
            .bufferedReader().use { it.readText() }.trim()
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

    /**
     * Stages the sample clip where the Files app can see it: a copy
     * in Downloads via MediaStore. SampleVideoProvider stores the
     * clip in the app-private cacheDir, which Files cannot see, and
     * a raw file write to /sdcard/Download fails on API 35 (scoped
     * storage) — hence the MediaStore insert (Downloads root entry
     * in Files shows MediaStore.Downloads entries). Any stale copy
     * from a previous run is deleted first so the file the test
     * long-presses is this run's copy.
     */
    private fun stageSampleInDownloads(): Uri {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        sampleUri()
        val cacheFile = File(targetContext.cacheDir, "sample_clip.mp4")
        assertTrue(
            "Sample clip missing from cacheDir after SampleVideoProvider " +
                "(expected ${cacheFile.absolutePath})",
            cacheFile.exists() && cacheFile.length() > 5000L,
        )
        val resolver = targetContext.contentResolver
        val deleted = resolver.delete(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            "${MediaStore.Downloads.DISPLAY_NAME}=?",
            arrayOf(SAMPLE_FILE_NAME),
        )
        println("FGDEMO stagedownloads: deleted $deleted stale $SAMPLE_FILE_NAME entries")
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, SAMPLE_FILE_NAME)
            put(MediaStore.Downloads.MIME_TYPE, "video/mp4")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val destUri = resolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            values,
        )
        assertTrue(
            "MediaStore.Downloads insert returned null — cannot stage " +
                "$SAMPLE_FILE_NAME where the Files app can see it",
            destUri != null,
        )
        resolver.openOutputStream(destUri!!)?.use { out ->
            cacheFile.inputStream().use { it.copyTo(out) }
        }
        resolver.update(
            destUri,
            ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
            null,
            null,
        )
        println(
            "FGDEMO stagedownloads: $SAMPLE_FILE_NAME (${cacheFile.length()} bytes) " +
                "staged in Downloads as $destUri",
        )
        Thread.sleep(2_000)
        return destUri
    }

    /**
     * Launches the Files app. The CI emulator is AOSP (default
     * target, no GMS), so DocumentsUI is expected — Files by Google
     * is tried first in case the image carries it. Fails with a
     * named cause if neither package resolves: without the Files
     * app there is no share flow to drive.
     */
    private fun launchFilesApp(instrumentation: android.app.Instrumentation): String {
        val targetContext = instrumentation.targetContext
        for (pkg in FILES_PACKAGES) {
            val intent = targetContext.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                targetContext.startActivity(intent)
                println("FGDEMO files app launched: $pkg")
                return pkg
            }
            println("FGDEMO files app package not installed: $pkg")
        }
        // throw, not fail(): JUnit's Assert.fail is Java void, so
        // Kotlin sees it as Unit and a String-returning function
        // ending in fail() does not compile ("Missing return
        // statement"). AssertionError is exactly what fail throws.
        throw AssertionError(
            "Files app not found: neither ${FILES_PACKAGES.joinToString(" nor ")} " +
                "resolves a launch intent on this emulator — the Files share " +
                "flow cannot be driven",
        )
    }

    /**
     * Drives the Files app to the staged clip and shares it to
     * ReVid: Downloads -> long-press sample_clip.mp4 -> Share ->
     * "Convert to H.264" on the system share sheet. Every step
     * fails with the exact step named — a step that cannot be
     * driven is a test failure, never a silent skip or a direct
     * intent launch (WL-52: the Files UI path is the point).
     */
    private fun shareFromFiles(
        instrumentation: android.app.Instrumentation,
        filesPkg: String,
    ) {
        val device = UiDevice.getInstance(instrumentation)
        assertTrue(
            "Files app ($filesPkg) did not come to the foreground within 15s",
            device.wait(Until.hasObject(By.pkg(filesPkg)), 15_000),
        )
        Thread.sleep(2_000)

        // Downloads entry: visible directly, or behind the roots
        // drawer ("Show roots" in DocumentsUI). Fallback: Internal
        // storage -> Download folder.
        var downloads = device.findObject(By.text("Downloads"))
        if (downloads == null) {
            println("FGDEMO files: Downloads not visible, opening roots drawer")
            val drawerBtn = listOf("Show roots", "Open navigation drawer")
                .firstNotNullOfOrNull { device.findObject(By.desc(it)) }
            if (drawerBtn != null) {
                drawerBtn.click()
                Thread.sleep(1_500)
                downloads = device.findObject(By.text("Downloads"))
            } else {
                println("FGDEMO files: no roots-drawer button found")
            }
        }
        if (downloads == null) {
            val internal = device.findObject(By.text("Internal storage"))
            if (internal != null) {
                println("FGDEMO files: opening Internal storage, then Download folder")
                internal.click()
                Thread.sleep(1_500)
                val downloadFolder = device.findObject(By.text("Download"))
                if (downloadFolder != null) {
                    downloadFolder.click()
                    Thread.sleep(1_500)
                }
            }
        } else {
            downloads.click()
            Thread.sleep(2_000)
        }
        println("FGDEMO files: Downloads opened")

        // Find the staged clip, scrolling the list if needed.
        var clipObj: androidx.test.uiautomator.UiObject2? = null
        repeat(6) { attempt ->
            clipObj = device.findObject(By.text(SAMPLE_FILE_NAME))
                ?: device.findObject(By.textContains("sample_clip"))
            if (clipObj != null) return@repeat
            println("FGDEMO files: $SAMPLE_FILE_NAME not visible, scrolling (attempt ${attempt + 1}/6)")
            device.swipe(
                device.displayWidth / 2,
                (device.displayHeight * 0.8).toInt(),
                device.displayWidth / 2,
                (device.displayHeight * 0.3).toInt(),
                20,
            )
            Thread.sleep(1_000)
        }
        if (clipObj == null) {
            fail(
                "Files app: $SAMPLE_FILE_NAME not found in Downloads after " +
                    "scrolling — the staged clip is not visible to Files " +
                    "(MediaStore insert may not have indexed, or the " +
                    "Downloads view shows a different location)",
            )
        }
        println("FGDEMO files: found $SAMPLE_FILE_NAME, long-pressing")
        // UiObject2.longClick() returns Unit in this uiautomator
        // version (not Boolean) — the long-press either works or
        // throws; there is no return value to log.
        clipObj!!.longClick()
        println("FGDEMO files: long-pressed $SAMPLE_FILE_NAME")
        Thread.sleep(1_500)

        // Share action: icon with content-desc "Share" (DocumentsUI
        // action bar) or a "Share" text button.
        val shareBtn = device.findObject(By.desc("Share"))
            ?: device.findObject(By.text("Share"))
            ?: device.findObject(By.descContains("Share"))
        if (shareBtn == null) {
            fail(
                "Files app: no Share action after long-pressing " +
                    "$SAMPLE_FILE_NAME — the selection action bar did not " +
                    "offer Share (long-press may have opened the file " +
                    "instead of selecting it)",
            )
        }
        shareBtn.click()
        println("FGDEMO files: Share tapped, waiting for the share sheet")
        Thread.sleep(2_000)

        // System share sheet: scroll until the "Convert to H.264"
        // target is visible, then tap it. The sheet is a scrolling
        // list — the target may sit below the fold.
        var target: androidx.test.uiautomator.UiObject2? = null
        repeat(15) { attempt ->
            target = device.findObject(By.text(SHARE_TARGET_LABEL))
            if (target != null) return@repeat
            println("FGDEMO share sheet: '$SHARE_TARGET_LABEL' not visible, scrolling (attempt ${attempt + 1}/15)")
            try {
                UiScrollable(UiSelector().scrollable(true)).scrollForward()
            } catch (_: Exception) {
                device.swipe(
                    device.displayWidth / 2,
                    (device.displayHeight * 0.8).toInt(),
                    device.displayWidth / 2,
                    (device.displayHeight * 0.3).toInt(),
                    20,
                )
            }
            Thread.sleep(1_000)
        }
        if (target == null) {
            val visibleTexts = device.findObjects(By.text(Pattern.compile(".+")))
                .mapNotNull { it.text }.distinct().take(40)
            fail(
                "Share sheet: '$SHARE_TARGET_LABEL' target absent after " +
                    "scrolling — ReVid was not offered for this video from " +
                    "Files (intent-filter mismatch or resolver list " +
                    "truncated). Visible texts: ${visibleTexts.joinToString(" | ")}",
            )
        }
        println("FGDEMO share sheet: tapping '$SHARE_TARGET_LABEL'")
        target!!.click()
        fgdemo("shared")
        println("FGDEMO share target '$SHARE_TARGET_LABEL' picked")
    }

    /**
     * Picks one settings dropdown option via UiAutomator (post-share
     * the foreground activity is the SECOND MainActivity instance,
     * which the Compose rule is not bound to — see the class
     * comment). The closed dropdown shows its current value as exact
     * text ("MP4", "H.264", "AAC"); the queue item's "MP4 · H.264 ·
     * AAC" line is a different string, so exact-match taps are
     * unambiguous. Fails with the exact step named.
     */
    private fun selectDropdownOptionUi(
        device: UiDevice,
        dropdownTag: String,
        currentValueText: String,
        optionText: String,
    ) {
        val valueNode = device.findObject(By.text(currentValueText))
        if (valueNode == null) {
            val visibleTexts = device.findObjects(By.text(Pattern.compile(".+")))
                .mapNotNull { it.text }.distinct().take(40)
            fail(
                "Settings dropdown $dropdownTag: current value '$currentValueText' " +
                    "not visible — the settings screen is not on screen (the " +
                    "foreground activity may not be the queue screen). " +
                    "Visible texts: ${visibleTexts.joinToString(" | ")}",
            )
        }
        valueNode!!.click()
        Thread.sleep(1_500)
        val optionNode = device.findObject(By.text(optionText))
        if (optionNode == null) {
            fail(
                "Settings dropdown $dropdownTag: option '$optionText' not " +
                    "visible after opening the '$currentValueText' dropdown",
            )
        }
        optionNode.click()
        Thread.sleep(1_000)
        println("FGDEMO settings: $dropdownTag -> $optionText")
    }

    /**
     * Taps Play via UiAutomator (post-share UI is UiAutomator-only —
     * see the class comment). The v0.3.0 Convert Button keeps the
     * "Start converting queue" content-description as a semantics
     * property (QueueScreen.kt), so this locator is unchanged.
     */
    private fun clickPlayUi(device: UiDevice) {
        val playBtn = device.findObject(By.desc("Start converting queue"))
        if (playBtn == null) {
            fail(
                "Play button ('Start converting queue') not visible — the " +
                    "queue screen's Convert button is not on screen",
            )
        }
        playBtn.click()
        println("FGDEMO Play tapped via UiAutomator")
    }

    /**
     * Best-effort UiAutomator screenshot into Pictures/ReVid-shots
     * (same public dir the script pulls). The Compose capture helper
     * is bound to the pre-launched instance, so post-share shots go
     * through UiDevice instead. Never fails the test.
     */
    private fun captureUiScreenshot(device: UiDevice, name: String) {
        try {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val tmp = File(targetContext.externalCacheDir, "$name.png")
            if (!device.takeScreenshot(tmp)) {
                println("FGDEMO screenshot FAILED for $name: takeScreenshot returned false")
                return
            }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ReVid-shots")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = targetContext.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values,
            ) ?: run {
                println("FGDEMO screenshot FAILED for $name: MediaStore insert returned null")
                return
            }
            targetContext.contentResolver.openOutputStream(uri)?.use { out ->
                tmp.inputStream().use { it.copyTo(out) }
            }
            targetContext.contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )
            println("FGDEMO screenshot saved: $name.png")
        } catch (e: Throwable) {
            println("FGDEMO screenshot FAILED for $name: ${e.message}")
        }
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
        private const val SAMPLE_FILE_NAME = "sample_clip.mp4"
        /** Share-sheet label from the manifest intent-filter. */
        private const val SHARE_TARGET_LABEL = "Convert to H.264"
        /** Files app candidates: Files by Google, then AOSP DocumentsUI. */
        private val FILES_PACKAGES = listOf(
            "com.google.android.apps.nbu.files",
            "com.android.documentsui",
        )
        /**
         * Copies of the sample clip queued for the demo. One copy
         * encodes in ~3-6s on the CI emulator, so a single copy gives
         * no observable backgrounded window (run 47027060536 failed
         * exactly there); six sequential copies give ~20-35s. The
         * first copy arrives via the Files share; the other five are
         * the same URI added programmatically.
         */
        private const val DEMO_QUEUE_COPIES = 6
    }

    @Test
    fun foregroundServiceShareDemoRecordsBackgroundConversion() {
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

        // (b) Dark mode (WL-52, founder request): the whole clip —
        // Files app and ReVid — is dark. Logged, not asserted: the
        // frame verification after the run proves dark theme, not
        // the command's exit code.
        shell(instrumentation, "cmd uimode night yes")
        Thread.sleep(2_000)
        val nightMode = shell(instrumentation, "settings get secure ui_night_mode")
        println("FGDEMO ui_night_mode=$nightMode (2 = night yes)")

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activity = it }

        try {
            // (c) Wait for the launch screen, then ~20s for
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
            println("FGDEMO launched activity identity: ${activity.hashCode()}")

            // (d) Stage the sample in Downloads, drive the Files
            // app share flow. The share creates a SECOND MainActivity
            // instance (NEW_TASK — see the class comment), so from
            // here on the ViewModel is re-resolved on every access
            // ([vm] getter) and the queue wait below reads the NEW
            // instance's queue, not the pre-launched one (run
            // 47070970373 failed here by polling the stale one).
            // Trim to 5s (the generated sample can report ~37s on a
            // slow emulator — never encode the full length), MKV /
            // VP9 / Opus. VP9 software encode is slow — that is what
            // gives a comfortable backgrounded window for the video.
            stageSampleInDownloads()
            val device = UiDevice.getInstance(instrumentation)
            device.pressHome()
            Thread.sleep(1_500)
            val filesPkg = launchFilesApp(instrumentation)
            shareFromFiles(instrumentation, filesPkg)
            val sharedDeadline = System.currentTimeMillis() + 60_000
            var sharedQueueSize = 0
            while (System.currentTimeMillis() < sharedDeadline) {
                sharedQueueSize = vm.queue.value.size
                if (sharedQueueSize >= 1) break
                Thread.sleep(1_000)
            }
            assertTrue(
                "Shared video never arrived in the queue within 60s after " +
                    "picking '$SHARE_TARGET_LABEL' — the re-resolved ViewModel's " +
                    "queue is still empty (queue size $sharedQueueSize; the share " +
                    "may not have delivered to any MainActivity instance)",
                sharedQueueSize >= 1,
            )
            val sharedItem = vm.queue.value.first()
            println(
                "FGDEMO shared item arrived: name=${sharedItem.video.name} " +
                    "uri=${sharedItem.video.uri} durationMs=${sharedItem.video.durationMs} " +
                    "on activity identity ${currentActivity().hashCode()}",
            )
            fgdemo("shared-queued")
            val sharedUri = sharedItem.video.uri
            // The new instance reads the same prefs, so Pro should
            // already be on — but its ViewModel's billing refresh
            // runs async after onCreate, so poll isPro (up to 20s)
            // instead of asserting it once: a refresh landing here
            // would flip isPro to false and startQueue would
            // silently skip the service.
            val proDeadline = System.currentTimeMillis() + 20_000
            while (System.currentTimeMillis() < proDeadline && !vm.isPro.value) {
                Thread.sleep(1_000)
            }
            assertTrue(
                "Pro flag not on in the share-receiving instance within 20s " +
                    "after the share (vm.isPro false — the new instance's " +
                    "billing refresh may have overwritten the cached Pro flag)",
                vm.isPro.value,
            )
            println("FGDEMO pro confirmed in share-receiving instance: isPro=true")
            vm.addVideos(List(DEMO_QUEUE_COPIES - 1) { sharedUri })
            val queueDeadline = System.currentTimeMillis() + 120_000
            while (System.currentTimeMillis() < queueDeadline &&
                vm.queue.value.size != DEMO_QUEUE_COPIES
            ) {
                Thread.sleep(1_000)
            }
            assertTrue(
                "Queue did not reach $DEMO_QUEUE_COPIES copies within 120s " +
                    "(size ${vm.queue.value.size})",
                vm.queue.value.size == DEMO_QUEUE_COPIES,
            )
            for (item in vm.queue.value) {
                if (item.video.durationMs > 5_000L) {
                    vm.setTrimEndMs(item.id, 5_000L)
                }
            }
            Thread.sleep(1_000)
            // v0.3.0: settings live on their own screen — Home's
            // "Change" opens it, the codec dropdowns sit in the
            // collapsed "Advanced" section, "Done" returns to
            // the queue. All driven by visible text (UiAutomator).
            val changeNode = device.findObject(By.text("Change"))
            if (changeNode == null) {
                fail(
                    "Settings 'Change' button not visible on the queue " +
                        "screen — the share-receiving activity is not showing " +
                        "the queue (v0.3.0 summary row missing)",
                )
            }
            changeNode!!.click()
            Thread.sleep(1_500)
            selectDropdownOptionUi(device, "dropdown_container", "MP4", "Matroska (MKV)")
            val advancedNode = device.findObject(By.text("Advanced"))
            if (advancedNode == null) {
                fail(
                    "Settings 'Advanced' section header not visible — the " +
                        "settings screen did not open or the section is missing",
                )
            }
            advancedNode!!.click()
            Thread.sleep(1_000)
            selectDropdownOptionUi(device, "dropdown_video_codec", "H.264", "VP9")
            selectDropdownOptionUi(device, "dropdown_audio_codec", "AAC", "Opus")
            captureUiScreenshot(device, "fg-02-settings")
            val doneNode = device.findObject(By.text("Done"))
            if (doneNode == null) {
                fail("Settings 'Done' button not visible — cannot return to the queue")
            }
            doneNode!!.click()
            Thread.sleep(1_500)

            // (e) Play -> poll the ConversionService notification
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
            // "service ran, notification never visible".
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
            // failure here means channel/icon, not the grant.
            // Known limitation from the WL-51 green run: the probe
            // still reports active=false with channelImportance=null
            // because it posts before the service creates the
            // channel; the poll is the deciding check, the probe is
            // advisory.)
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
            clickPlayUi(device)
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
            captureUiScreenshot(device, "fg-03-converting")

            // (f) Background the app, then pull the notification
            // shade so the video shows the "Converting…"
            // notification. From here on, ONLY direct vm polling
            // (Thread.sleep loop) — the activity is paused, so no
            // Compose APIs. [vm] still resolves: while backgrounded
            // nothing is RESUMED, so currentActivity() falls back
            // to the last-seen (share-receiving) instance.
            device.pressHome()
            fgdemo("backgrounded")
            println("FGDEMO pressed Home, app backgrounded")
            val shadeOpened = device.openNotification()
            println("FGDEMO notification shade opened=$shadeOpened")
            // Hold the shade open a few seconds so the recording
            // captures the "Converting…" notification.
            Thread.sleep(5_000)

            // (g) Poll until ALL copies are Done while backgrounded.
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

            // (h) Real non-empty output on disk.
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
            try {
                scenario.close()
            } catch (e: Exception) {
                // Cleanup only, never the verdict: ActivityScenario
                // .close() races the lifecycle state after Home /
                // the shade — run 47075028650 threw
                // NullPointerException ("Current state was null
                // unexpectedly. Last stage = STARTED") here AFTER
                // the whole test body had passed (all functional
                // assertions green, 6 outputs). The scenario is
                // done; its close failing must not fail the run.
                println("FGDEMO scenario.close failed (best effort, ignoring): $e")
            }
        }
    }
}
