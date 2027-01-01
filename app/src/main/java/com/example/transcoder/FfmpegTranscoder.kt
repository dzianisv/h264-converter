package com.example.transcoder

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import com.example.model.ConversionError
import com.example.model.ConversionProgress
import com.example.model.ConversionResult
import com.example.model.ConversionSettings
import com.example.model.Stabilization
import com.example.model.VideoInfo
import com.example.model.buildFfmpegCommand
import com.example.model.buildVidstabDetectCommand
import com.example.model.hardwareEncoderFor
import com.example.util.ErrorMessages
import com.example.util.FormatUtils
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The conversion engine (v0.2.0): FFmpeg via the maintained
 * ffmpeg-kit fork (dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl,
 * FFmpeg 8.1 LTS). Replaces the Media3 Transformer engine, which
 * could only mux MP4 with device-dependent encoders.
 *
 * One run: the input Uri is staged to a plain file in the app
 * cache (ffmpeg reads file paths, not content:// URIs), the
 * command is built from [ConversionSettings], progress comes from
 * ffmpeg's own statistics callback (output time / trimmed
 * duration — a real percent, never a time-based estimate), and
 * the finished file is published to Movies/ReVid exactly
 * like the old engine did.
 *
 * Cancellation: [cancel] cancels the running FFmpeg session.
 * The session's completion callback then fires with a cancel
 * return code — that is swallowed (not reported as an error),
 * because the caller (pause/stop) already owns the resulting
 * state. Pause is cancel + re-run from scratch on resume:
 * ffmpeg has no pause/resume of an in-progress encode.
 *
 * Session-scoped lifecycle (WL-12, issue #1): each [transcode]
 * call owns its staging files and its cancelled flag in locals
 * the session's callbacks close over. A session's completion
 * callback may only touch that session's own staging files and
 * flags — never shared mutable state — so a late callback from
 * a cancelled session is a no-op for any newer run. [cancel]
 * only signals the current session; it never deletes files.
 * The session's own completion callback deletes its staging
 * files (FFmpegKit.cancel() is async — the callback is the
 * only place that knows the session is really finished).
 */
class FfmpegTranscoder(private val context: Context) {

    /**
     * Per-session cancellation state (WL-12): one handle per
     * [transcode] call. [cancel] signals the current handle
     * only; the session's completion callback closes over its
     * own handle and staging files, never shared state.
     */
    private class SessionHandle {
        @Volatile
        var sessionId: Long? = null
        val cancelled = AtomicBoolean(false)
    }

    @Volatile
    private var currentSession: SessionHandle? = null

    suspend fun transcode(
        videoInfo: VideoInfo,
        startMs: Long,
        endMs: Long,
        settings: ConversionSettings,
        onProgress: (ConversionProgress) -> Unit,
        onSuccess: (ConversionResult) -> Unit,
        onError: (ConversionError) -> Unit,
        /** Called when the run was cancelled via [cancel] (pause / stop). */
        onCancelled: () -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        val trimStart = startMs.coerceAtLeast(0L)
        val trimEnd = if (endMs in 1L..videoInfo.durationMs) endMs else videoInfo.durationMs
        val totalTrimDurationMs = (trimEnd - trimStart).coerceAtLeast(100L)

        // One clock and one progress scale for the WHOLE
        // conversion (v0.4.11, owner report 2027-01-01): before
        // this, the VidStab detect pass reported no progress at
        // all — his 456 MB clip sat at 00:00 / indeterminate for
        // the whole pass while the app looked frozen — and the
        // elapsed timer only started with the main pass. Now
        // every phase feeds the same ConversionProgress the queue
        // row and the foreground-service notification render: a
        // two-pass conversion counts pass 1 as the first half of
        // the scale and pass 2 as the second half; elapsed counts
        // from here (before staging) to the end of the main pass.
        val conversionStartMs = System.currentTimeMillis()
        val phaseCount = if (settings.stabilization == Stabilization.VIDSTAB) 2 else 1
        fun emitProgress(phaseIndex: Int, outputTimeMs: Long) {
            val phaseFraction = (outputTimeMs.toDouble() / totalTrimDurationMs)
                .coerceIn(0.0, 1.0)
            val overall = (phaseIndex + phaseFraction) / phaseCount
            onProgress(
                ConversionProgress(
                    percent = (overall * 100).toInt().coerceIn(0, 100),
                    currentTrimProgressMs = (overall * totalTrimDurationMs).toLong(),
                    totalTrimDurationMs = totalTrimDurationMs,
                    elapsedSeconds = (System.currentTimeMillis() - conversionStartMs) / 1000,
                    progressAvailable = true,
                ),
            )
        }

        val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val revidDir = File(moviesDir, "ReVid").apply { if (!exists()) mkdirs() }

        val outputName = FormatUtils.generateUniqueOutputName(
            originalName = videoInfo.name,
            targetDirectory = revidDir,
            suffix = settings.videoCodec.shortName,
            extension = settings.container.extension,
        )
        val finalOutputFile = File(revidDir, outputName)

        // Stage input + output in the app cache so cancellation /
        // errors leave no partial files in Movies/.
        val inputExt = videoInfo.name.substringAfterLast('.', "").lowercase()
            .takeIf { it.isNotBlank() } ?: "mp4"
        val stagedInput = File(context.cacheDir, "input_${UUID.randomUUID()}.$inputExt")
        val stagedOutput = File(context.cacheDir, "staging_${UUID.randomUUID()}.$outputName")
        // VidStab pass-1 output (v0.4.9): session-scoped like the
        // staging files, deleted by the same cleanup calls.
        val transformsFile = File(context.cacheDir, "transforms_${UUID.randomUUID()}.trf")

        try {
            context.contentResolver.openInputStream(videoInfo.uri)?.use { input ->
                FileOutputStream(stagedInput).use { out -> input.copyTo(out) }
            } ?: run {
                cleanupStaging(stagedInput, stagedOutput)
                withContext(Dispatchers.Main) {
                    onError(
                        ConversionError(
                            summary = "Couldn't read the video file.",
                            details = "Cannot read the source video.\nFile: ${videoInfo.name}",
                        )
                    )
                }
                return@withContext
            }
        } catch (e: Exception) {
            cleanupStaging(stagedInput, stagedOutput)
            withContext(Dispatchers.Main) {
                onError(
                    ConversionError(
                        summary = "Couldn't read the video file.",
                        details = "Cannot read the source video: " +
                            "${e.localizedMessage ?: "unknown error"}\n" +
                            "File: ${videoInfo.name}",
                    )
                )
            }
            return@withContext
        }

        // Probe the input's video codec (ffprobe on the staged
        // file): the hardware path needs it to pick a MediaCodec
        // decoder. Null on any failure — the software path and the
        // hardware-encoder-only path both still work without it.
        val inputVideoCodec = probeInputVideoCodec(stagedInput.absolutePath)

        // VidStab pass 1 (v0.4.9): analyze the trimmed segment and
        // write the transforms file the main command's
        // vidstabtransform filter reads. Runs once, before the
        // main run — a hardware retry of the main run reuses the
        // same transforms. A failed analysis fails the conversion:
        // silently dropping the stabilization would change the
        // output the user asked for.
        //
        // v0.4.11: the pass runs as a session with a statistics
        // callback feeding emitProgress (phase 0 of 2) instead of
        // a bare blocking execute — the user watches real progress
        // during the analysis instead of a frozen 00:00 — and the
        // session is registered in currentSession, so Pause/Stop
        // cancels the analysis too (before, cancel only reached
        // the main session and a long analysis ignored it).
        if (settings.stabilization == Stabilization.VIDSTAB) {
            val detectHandle = SessionHandle()
            currentSession = detectHandle
            val detectLatch = java.util.concurrent.CountDownLatch(1)
            var detectRc: ReturnCode? = null
            val detectSession = FFmpegKit.executeAsync(
                buildVidstabDetectCommand(
                    inputPath = stagedInput.absolutePath,
                    transformsPath = transformsFile.absolutePath,
                    startMs = trimStart,
                    endMs = trimEnd,
                ),
                { completed ->
                    detectRc = completed.returnCode
                    detectLatch.countDown()
                },
                { /* detect logs are not surfaced */ },
                { statistics -> emitProgress(0, statistics.time.toLong()) },
            )
            detectHandle.sessionId = detectSession.sessionId
            if (detectHandle.cancelled.get()) {
                // Same guard as the main run: a cancel that landed
                // before the session id existed is re-issued now.
                try {
                    FFmpegKit.cancel(detectSession.sessionId)
                } catch (_: Exception) {
                    // Ignore
                }
            }
            detectLatch.await()
            if (currentSession === detectHandle) currentSession = null
            if (detectHandle.cancelled.get() || ReturnCode.isCancel(detectRc)) {
                cleanupStaging(stagedInput, stagedOutput, transformsFile)
                withContext(Dispatchers.Main) { onCancelled() }
                return@withContext
            }
            if (!ReturnCode.isSuccess(detectRc)) {
                cleanupStaging(stagedInput, stagedOutput, transformsFile)
                withContext(Dispatchers.Main) {
                    onError(
                        ConversionError(
                            summary = "Stabilization analysis failed.",
                            details = "vidstabdetect exited with code ${detectRc?.value}\n" +
                                "File: ${videoInfo.name} → ${settings.targetSummary}",
                        )
                    )
                }
                return@withContext
            }
        }

        // Hardware first (v0.2.11, the iPhone stall): an iPhone
        // clip is HEVC, often 10-bit HDR at 4K — software decode +
        // libx264 "medium" ran at ~2 s of output in 8 minutes on a
        // real phone (11% of a 25 s / 161 MB clip). MediaCodec
        // decode + encode is the phone's hardware pipeline and is
        // an order of magnitude faster. If the hardware session
        // fails for any reason (a device/codec quirk), the run is
        // retried ONCE with the software encoders at the (now
        // "veryfast") preset — the user sees a slower conversion,
        // never a dead one.
        //
        // Stabilization is the exception (v0.4.10): the filters
        // are CPU filters that need every decoded frame in system
        // memory, and the MediaCodec decode → filter → encode
        // handoff is the fragile part of ffmpeg-kit — the v0.4.9
        // emulator smoke hung there for the full 600 s test budget
        // without finishing or failing (run 53072632758), while
        // the same build's unstabilized hardware conversions
        // completed. A stabilized conversion is a deliberate,
        // quality-first choice, so it runs the software path end
        // to end — the detect pass already did, for the same
        // reason. Slower, and it finishes.
        val canHardware = hardwareEncoderFor(settings.videoCodec) != null &&
            settings.stabilization == Stabilization.OFF
        val lastLogs = ArrayDeque<String>()
        var statsSeen = false

        lateinit var startRun: (Boolean) -> Unit
        startRun = { useHardware: Boolean ->
            val command = buildFfmpegCommand(
                inputPath = stagedInput.absolutePath,
                outputPath = stagedOutput.absolutePath,
                startMs = trimStart,
                endMs = trimEnd,
                settings = settings,
                useHardware = useHardware,
                inputVideoCodec = inputVideoCodec,
                vidstabTransformsPath = if (settings.stabilization == Stabilization.VIDSTAB) {
                    transformsFile.absolutePath
                } else {
                    null
                },
            )
            synchronized(lastLogs) { lastLogs.clear() }

            // executeAsync returns the session immediately; the
            // callbacks below run on FFmpegKit's own threads, so
            // onProgress/onSuccess/onError must be thread-safe (they
            // only touch StateFlow / post back to Main where needed).
            // The handle is registered BEFORE executeAsync so cancel()
            // can signal this session even if it fires immediately;
            // the session id lands as soon as executeAsync returns
            // (and a cancel that slipped in between is re-issued below).
            val handle = SessionHandle()
            currentSession = handle
            val session = FFmpegKit.executeAsync(
                command,
                { completed ->
                    val rc = completed.returnCode
                    // This callback belongs to ONE session: it may only
                    // touch that session's own staging files/flag.
                    // A late callback (cancel fired, a newer run has
                    // already started) is a no-op for the newer run:
                    // it cleans up only its own staging files and
                    // notifies only its own waiter (already gone by
                    // then — runOne guards on cont.isActive).
                    val superseded = currentSession !== handle
                    if (handle.cancelled.get() || superseded || ReturnCode.isCancel(rc)) {
                        // Pause / Stop / Clear owns the state now.
                        // Still notify, or the queue runner waiting on
                        // this run would hang forever.
                        cleanupStaging(stagedInput, stagedOutput, transformsFile)
                        if (currentSession === handle) currentSession = null
                        onCancelled()
                        return@executeAsync
                    }
                    if (ReturnCode.isSuccess(rc)) {
                        try {
                            val published = publishFinalFile(
                                stagingFile = stagedOutput,
                                targetFile = finalOutputFile,
                                displayName = outputName,
                                mimeType = settings.container.mimeType,
                            )
                            if (!published || !finalOutputFile.exists() || finalOutputFile.length() <= 0L) {
                                onError(
                                    ConversionError(
                                        summary = "The conversion produced an empty file.",
                                        details = "FFmpeg reported success but wrote 0 bytes.\n" +
                                            "File: ${videoInfo.name} → ${settings.targetSummary}",
                                    )
                                )
                            } else {
                                val finalSize = finalOutputFile.length()
                                val contentUri = try {
                                    FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        finalOutputFile,
                                    )
                                } catch (_: Exception) {
                                    Uri.fromFile(finalOutputFile)
                                }
                                val result = ConversionResult(
                                    fileName = outputName,
                                    filePath = finalOutputFile.absolutePath,
                                    fileUri = contentUri,
                                    sizeBytes = finalSize,
                                    durationMs = totalTrimDurationMs,
                                    originalSizeBytes = videoInfo.sizeBytes,
                                    originalDurationMs = videoInfo.durationMs,
                                    targetLabel = settings.targetSummary,
                                )
                                onSuccess(result)
                            }
                        } catch (e: Exception) {
                            onError(
                                ConversionError(
                                    summary = "Couldn't save the converted video.",
                                    details = "Failed to save final video: " +
                                        "${e.localizedMessage ?: "Unknown error"}\n" +
                                        "File: ${videoInfo.name} → ${settings.targetSummary}",
                                )
                            )
                        } finally {
                            cleanupStaging(stagedInput, stagedOutput, transformsFile)
                            if (currentSession === handle) currentSession = null
                        }
                    } else if (useHardware) {
                        // Hardware path failed on this device/clip:
                        // drop the partial output and retry once in
                        // software. NOT an error yet — onError fires
                        // only if the software run also fails.
                        try { stagedOutput.delete() } catch (_: Exception) { }
                        if (currentSession === handle) currentSession = null
                        startRun(false)
                        return@executeAsync
                    } else {
                        // The full log tail, never truncated: WL-17.
                        // The old code kept 3 lines cut to 300 chars,
                        // which hid the real cause on the user's phone.
                        val tail = synchronized(lastLogs) { lastLogs.joinToString("\n") }
                        onError(
                            ConversionError(
                                summary = ErrorMessages.summarizeFfmpegLog(tail),
                                details = "ffmpeg exited with code ${rc?.value}\n" +
                                    "File: ${videoInfo.name} → ${settings.targetSummary}\n\n" +
                                    tail.ifBlank { "no ffmpeg output captured" },
                            )
                        )
                        cleanupStaging(stagedInput, stagedOutput, transformsFile)
                        if (currentSession === handle) currentSession = null
                    }
                },
                { log ->
                    synchronized(lastLogs) {
                        lastLogs.addLast(log.message)
                        while (lastLogs.size > 30) lastLogs.removeFirst()
                    }
                },
                { statistics: Statistics ->
                    statsSeen = true
                    // Statistics.getTime() is a Double (ms) in
                    // ffmpeg-kit 8.x; the rest of the app is Long
                    // ms. The main pass is the LAST phase: phase 0
                    // of 1 normally, phase 1 of 2 after a VidStab
                    // detect — emitProgress maps it onto the one
                    // shared scale (v0.4.11).
                    emitProgress(phaseCount - 1, statistics.time.toLong())
                },
            )
            handle.sessionId = session.sessionId
            if (handle.cancelled.get()) {
                // Cancel landed between registering the handle and
                // the session existing: re-issue it now that the
                // session id is known.
                try {
                    FFmpegKit.cancel(session.sessionId)
                } catch (_: Exception) {
                    // Ignore
                }
            }
            // Report the waiting state until the first statistics
            // callback arrives, so the UI shows an indeterminate bar
            // instead of a fake 0%.
            if (!statsSeen) {
                onProgress(
                    ConversionProgress(
                        percent = 0,
                        currentTrimProgressMs = 0L,
                        totalTrimDurationMs = totalTrimDurationMs,
                        elapsedSeconds = 0L,
                        progressAvailable = false,
                    ),
                )
            }
        }
        startRun(canHardware)
    }

    /**
     * The staged input's video codec name as ffprobe reports it
     * ("hevc", "h264", …), or null when probing fails. Used only
     * to pick a MediaCodec decoder for the hardware path.
     */
    private fun probeInputVideoCodec(path: String): String? = try {
        val info = FFprobeKit.getMediaInformation(path)?.mediaInformation
        info?.streams?.firstOrNull { it.type == "video" }?.codec
    } catch (_: Exception) {
        null
    }

    /**
     * Copies the staging file to Movies/ReVid, registers with
     * MediaStore & MediaScanner. Same behaviour as the old Media3
     * engine: the MediaStore insert is a fallback ONLY when the
     * direct file write failed — inserting unconditionally left
     * 0-byte phantom rows next to every real file.
     *
     * Returns true only if the published file exists and is
     * non-empty (WL-12): the MediaStore fallback insert creates
     * a 0-byte row when its copy fails, and a 0-byte "success"
     * must be an Error, never Done.
     */
    private fun publishFinalFile(
        stagingFile: File,
        targetFile: File,
        displayName: String,
        mimeType: String,
    ): Boolean {
        if (targetFile.parentFile?.exists() != true) {
            targetFile.parentFile?.mkdirs()
        }
        val copied = try {
            if (stagingFile.renameTo(targetFile)) {
                true
            } else {
                FileInputStream(stagingFile).use { input ->
                    FileOutputStream(targetFile).use { output -> input.copyTo(output) }
                }
                stagingFile.delete()
                true
            }
        } catch (_: Exception) {
            false
        }

        val directWriteOk = copied && targetFile.exists() && targetFile.length() > 0L
        if (!directWriteOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ReVid")
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                context.contentResolver.insert(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    values,
                )?.let { mediaStoreUri ->
                    context.contentResolver.openOutputStream(mediaStoreUri)?.use { out ->
                        FileInputStream(stagingFile).use { input -> input.copyTo(out) }
                    }
                }
            } catch (_: Exception) {
                // MediaStore optional fallback
            }
        }

        try {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(mimeType),
                null,
            )
        } catch (_: Exception) {
            // Ignore
        }

        // Success means the file the result points at is real
        // and non-empty. The MediaStore fallback above lands at
        // this same path (Movies/ReVid/<displayName>), so a
        // fallback-only success still counts — but a 0-byte row
        // left behind by a failed fallback copy does not.
        return targetFile.exists() && targetFile.length() > 0L
    }

    /**
     * Signals the current session to cancel (WL-12). Never
     * deletes files: the session's own completion callback
     * deletes its staging files when it fires — FFmpegKit.cancel()
     * is async, so deleting here could remove a newer run's
     * staging files. No-op when nothing is running.
     */
    fun cancel() {
        val handle = currentSession ?: return
        handle.cancelled.set(true)
        try {
            handle.sessionId?.let { FFmpegKit.cancel(it) }
        } catch (_: Exception) {
            // Ignore
        }
    }

    /** Deletes ONLY the given staging files (WL-12: never shared state). */
    private fun cleanupStaging(vararg files: File?) {
        for (file in files) {
            try {
                file?.delete()
            } catch (_: Exception) {
                // Ignore
            }
        }
    }
}
