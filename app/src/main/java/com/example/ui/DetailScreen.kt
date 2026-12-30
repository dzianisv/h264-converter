package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.QueueItemStatus
import com.example.ui.components.ErrorDetailsDialog
import com.example.ui.components.ExactTimeEditDialog
import com.example.ui.components.PremiereWorkspaceBar
import com.example.ui.components.TimelinePanel
import com.example.ui.components.TrimVideoPreview
import com.example.ui.components.Workspace
import com.example.ui.theme.PremiereColors
import com.example.ui.theme.PremiereSquare
import com.example.util.FormatUtils
import com.example.viewmodel.ConverterViewModel
import java.io.File

/**
 * Second screen: one file's trim + conversion properties.
 * A real navigation destination, NOT a dialog — and it must fit
 * on ONE Pixel-size screen without scrolling, so everything is
 * compact: a capped preview on a black "program monitor" area,
 * Premiere timecode readouts (IN / OUT / DUR, monospace), one
 * slider, one row of start/end times with inline step buttons,
 * the per-file settings as a one-row summary + Change (the full
 * choices live on the Settings screen), one action button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    itemId: String,
    viewModel: ConverterViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val item = queue.firstOrNull { it.id == itemId }
    var showExactTimeDialog by remember { mutableStateOf(false) }
    var showErrorDialog by remember { mutableStateOf(false) }

    // The item can disappear (deleted from the queue) — go back
    // instead of showing a dead screen.
    LaunchedEffect(item) {
        if (item == null) onBack()
    }
    if (item == null) return

    val video = item.video
    val trimRange = item.trimRange
    val startMs = trimRange.start.toLong().coerceAtLeast(0L)
    val endMs = trimRange.endInclusive.toLong().coerceAtMost(video.durationMs)
    val trimmedDurationMs = (endMs - startMs).coerceAtLeast(0L)

    if (showExactTimeDialog) {
        ExactTimeEditDialog(
            initialStartMs = startMs,
            initialEndMs = endMs,
            totalDurationMs = video.durationMs,
            onDismiss = { showExactTimeDialog = false },
            onConfirm = { newStart, newEnd ->
                viewModel.setTrimStartMs(item.id, newStart)
                viewModel.setTrimEndMs(item.id, newEnd)
                showExactTimeDialog = false
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            PremiereWorkspaceBar(
                centerTitle = video.name,
                active = Workspace.Edit,
                onWorkspace = { workspace ->
                    when (workspace) {
                        Workspace.Queue -> onBack()
                        Workspace.Export -> onOpenSettings()
                        Workspace.Edit -> Unit
                    }
                },
                leading = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to queue"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Preview: the real frame at the trim position, on
            // a black program-monitor area (v0.3.0 design). The
            // frame is sized to the video's true aspect ratio
            // within both caps (available width and 140dp height)
            // and centered — a portrait clip shows as a tall
            // narrow frame, never cropped to landscape (#61).
            // The height cap is what keeps the screen from
            // scrolling: a portrait video's aspect ratio would
            // otherwise make the frame ~675dp tall.
            // Program Monitor panel (v0.4.0): a Premiere panel
            // header strip over the black monitor well.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PremiereColors.PanelHeader)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PROGRAM: ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = video.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(vertical = 8.dp)
            ) {
                TrimVideoPreview(
                    sourceUri = video.uri,
                    videoWidth = video.width,
                    videoHeight = video.height,
                    trimRange = trimRange,
                    maxPreviewHeight = 120.dp,
                    onMarkIn = { positionMs ->
                        viewModel.setTrimStartMs(item.id, positionMs)
                    },
                    onMarkOut = { positionMs ->
                        viewModel.setTrimEndMs(item.id, positionMs)
                    }
                )
            }

            // Premiere timecode readouts: IN / OUT / DUR at
            // 30 fps, monospace (v0.3.0 design).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "IN ${FormatUtils.formatTimecode(startMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = PremiereColors.BlueText,
                    modifier = Modifier.testTag("detail_timecode_in_text")
                )
                Text(
                    text = "OUT ${FormatUtils.formatTimecode(endMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("detail_timecode_out_text")
                )
                Text(
                    text = "DUR ${FormatUtils.formatTimecode(trimmedDurationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("detail_timecode_dur_text")
                )
            }

            // Durations, one line.
            Text(
                text = "Original ${FormatUtils.formatDuration(video.durationMs)}  →  " +
                    "Trimmed ${FormatUtils.formatDuration(trimmedDurationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("detail_durations_text")
            )

            RangeSlider(
                value = trimRange,
                onValueChange = { viewModel.onTrimSliderChange(item.id, it) },
                valueRange = 0f..(if (video.durationMs > 0) video.durationMs.toFloat() else 1000f),
                startThumb = { SlimRangeThumb() },
                endThumb = { SlimRangeThumb() },
                track = { state -> SlimRangeTrack(state) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("detail_trim_range_slider")
            )

            // The Timeline panel (v0.4.0): V1/A1 tracks that
            // visualize the trim range the slider edits.
            TimelinePanel(
                fileName = video.name,
                durationMs = video.durationMs,
                startMs = startMs,
                endMs = endMs
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactTrimTime(
                    label = "Start",
                    timeMs = startMs,
                    onAdjust = { viewModel.adjustTrimStart(item.id, it) },
                    onTapToEdit = { showExactTimeDialog = true },
                    modifier = Modifier.weight(1f),
                    testTagPrefix = "detail_start_time"
                )
                CompactTrimTime(
                    label = "End",
                    timeMs = endMs,
                    onAdjust = { viewModel.adjustTrimEnd(item.id, it) },
                    onTapToEdit = { showExactTimeDialog = true },
                    modifier = Modifier.weight(1f),
                    testTagPrefix = "detail_end_time"
                )
            }

            // Per-file settings (default = the main screen's
            // choices; editing marks the file customized) — one
            // summary row + Change, same as Home; the full
            // choices live on the Settings screen.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OUTPUT",
                        style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = settingsSummaryText(item.settings),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("detail_settings_summary_text")
                    )
                }
                TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("detail_settings_change_button")
                ) {
                    Text("Change")
                }
            }

            // Action: convert this file, watch its progress, or
            // open/share the finished result.
            when (val status = item.status) {
                is QueueItemStatus.Converting -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (status.progress.progressAvailable) {
                            LinearProgressIndicator(
                                progress = { (status.progress.percent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("detail_progress")
                            )
                            Text(
                                text = "Converting… ${status.progress.percent}%",
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.testTag("detail_progress_text")
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("detail_progress_indeterminate")
                            )
                            Text(
                                text = "Converting…",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                is QueueItemStatus.Done -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Done: ${status.result.fileName} · " +
                                FormatUtils.formatFileSize(status.result.sizeBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("detail_done_text")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Button(
                                onClick = { openVideoFile(context, status.result.filePath, status.result.fileUri) },
                                modifier = Modifier.height(40.dp),
                                shape = PremiereSquare,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PremiereColors.ButtonFace,
                                    contentColor = PremiereColors.ButtonFaceText
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("detail_open_button")
                            ) {
                                Text("Open")
                            }
                            TextButton(
                                onClick = {
                                    shareVideoFile(
                                        context,
                                        status.result.filePath,
                                        status.result.fileUri,
                                        status.result.fileName
                                    )
                                },
                                modifier = Modifier.testTag("detail_share_button")
                            ) {
                                Text("Share")
                            }
                            TextButton(
                                onClick = {
                                    viewModel.requeueItem(item.id)
                                    viewModel.startQueue(fromId = item.id)
                                },
                                modifier = Modifier.testTag("detail_convert_again_button")
                            ) {
                                Text("Convert again")
                            }
                        }
                    }
                }
                // WL-17: a failed item used to fall through to the
                // generic "Convert" button with no error shown at
                // all. The full error lives here now: summary line
                // + "Show details", which opens the error dialog
                // (v0.3.0: the error is a dialog, same as the
                // queue row).
                is QueueItemStatus.Error -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Failed: ${status.summary}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("detail_error_summary")
                        )
                        TextButton(
                            onClick = { showErrorDialog = true },
                            modifier = Modifier.testTag("detail_error_details_button")
                        ) {
                            Text("Show details")
                        }
                    }
                    if (showErrorDialog) {
                        ErrorDetailsDialog(
                            summary = status.summary,
                            details = status.details,
                            onRetry = {
                                showErrorDialog = false
                                viewModel.requeueItem(item.id)
                                viewModel.startQueue(fromId = item.id)
                            },
                            onDismiss = { showErrorDialog = false },
                            testTagPrefix = "detail_error"
                        )
                    }
                }
                else -> {
                    Button(
                        onClick = {
                            viewModel.requeueItem(item.id)
                            viewModel.startQueue(fromId = item.id)
                        },
                        modifier = Modifier.height(40.dp),
                        shape = PremiereSquare,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PremiereColors.ButtonFace,
                            contentColor = PremiereColors.ButtonFaceText
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("detail_convert_button")
                    ) {
                        Text("Convert this file")
                    }
                }
            }
        }
    }
}

/**
 * One side of the trim range, compact: label + time (tap for
 * exact input) + four step buttons in a single row.
 */
@Composable
private fun CompactTrimTime(
    label: String,
    timeMs: Long,
    onAdjust: (Long) -> Unit,
    onTapToEdit: () -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = FormatUtils.formatDurationWithMillis(timeMs),
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .clickable { onTapToEdit() }
                .testTag("${testTagPrefix}_text")
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Each button takes an equal quarter: at half-screen
            // width the four default TextButtons overflowed and
            // the "+1s" was clipped off the edge (run 42926135450
            // detail screenshot). Tight padding is still the
            // standard TextButton, just less empty space.
            val buttonPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
            TextButton(
                onClick = { onAdjust(-1000L) },
                contentPadding = buttonPadding,
                modifier = Modifier.weight(1f)
            ) { Text("-1s", maxLines = 1) }
            TextButton(
                onClick = { onAdjust(-100L) },
                contentPadding = buttonPadding,
                modifier = Modifier.weight(1f)
            ) { Text("-0.1s", maxLines = 1) }
            TextButton(
                onClick = { onAdjust(100L) },
                contentPadding = buttonPadding,
                modifier = Modifier.weight(1f)
            ) { Text("+0.1s", maxLines = 1) }
            TextButton(
                onClick = { onAdjust(1000L) },
                contentPadding = buttonPadding,
                modifier = Modifier.weight(1f)
            ) { Text("+1s", maxLines = 1) }
        }
    }
}

/** Open a converted video in an external player (FileProvider). */
fun openVideoFile(context: Context, filePath: String, fallbackUri: Uri) {
    try {
        val file = File(filePath)
        val uri = if (file.exists()) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            fallbackUri
        }
        val mime = when (file.extension.lowercase()) {
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open video"))
    } catch (_: Exception) {
        Toast.makeText(context, "Cannot open video. No compatible video player found.", Toast.LENGTH_SHORT).show()
    }
}

/** Share a converted video via the Android share sheet. */
fun shareVideoFile(context: Context, filePath: String, fallbackUri: Uri, title: String) {
    try {
        val file = File(filePath)
        val uri = if (file.exists()) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            fallbackUri
        }
        val mime = when (file.extension.lowercase()) {
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share converted video"))
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to share video file.", Toast.LENGTH_SHORT).show()
    }
}

/**
 * v0.4.1 form pass: the stock RangeSlider's M3-1.3 default track
 * is a thick expressive bar — the least Premiere element on the
 * screen. The slider's own slot API slims it to a 4dp rule with
 * a blue active segment, and the thumbs become 5dp blue trim
 * handles. Gesture logic is unchanged (stock RangeSlider).
 */
@Composable
private fun SlimRangeThumb() {
    Box(
        modifier = Modifier
            .size(width = 5.dp, height = 26.dp)
            .background(PremiereColors.Blue)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlimRangeTrack(state: androidx.compose.material3.RangeSliderState) {
    val span = state.valueRange.endInclusive - state.valueRange.start
    val startFrac = if (span > 0f) {
        (state.activeRangeStart - state.valueRange.start) / span
    } else 0f
    val endFrac = if (span > 0f) {
        (state.activeRangeEnd - state.valueRange.start) / span
    } else 1f
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(MaterialTheme.colorScheme.outline)
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = maxWidth * startFrac)
                .width(maxWidth * (endFrac - startFrac).coerceAtLeast(0f))
                .height(4.dp)
                .background(PremiereColors.Blue)
        )
    }
}
