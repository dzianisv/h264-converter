package com.example.ui

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.ConversionSettings
import com.example.model.QueueItem
import com.example.model.QueueItemStatus
import com.example.ui.components.ConversionHistoryCard
import com.example.ui.components.PremiereWorkspaceBar
import com.example.ui.components.QueueItemRow
import com.example.ui.components.VideoPickerCard
import com.example.ui.components.Workspace
import com.example.ui.theme.PremiereColors
import com.example.ui.theme.PremiereSquare
import com.example.util.ProProduct
import com.example.util.ReviewPrompt
import com.example.viewmodel.ConverterViewModel

/**
 * First screen: the conversion queue (v0.3.0, the v0.3/v0.4
 * design).
 *
 * TopAppBar: title + overflow (⋮) ONLY — Pause / Stop / Clear
 * queue and the Pro/rate entries live in the overflow menu,
 * shown only when relevant. The settings are ONE summary row
 * ("OUTPUT — MP4 · H.264 · Medium · 5 Mbps" + Change, which
 * opens the Settings screen). One primary "Convert" Button
 * starts the queue. Conversion progress lives only on the
 * converting queue row — there is no separate status card.
 * Recent conversions (history) sit below the queue. The plus
 * FloatingActionButton is at the bottom-start.
 *
 * Stock Material 3 only — default shapes, theme colors, type
 * scale. No chips anywhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
    viewModel: ConverterViewModel,
    onOpenDetail: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onPickVideo: () -> Unit,
    onPickFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val globalSettings by viewModel.globalSettings.collectAsStateWithLifecycle()
    val isConverting by viewModel.isConverting.collectAsStateWithLifecycle()
    val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()
    val isLoadingVideo by viewModel.isLoadingVideo.collectAsStateWithLifecycle()
    val historyList by viewModel.historyList.collectAsStateWithLifecycle()
    val isPro by viewModel.isPro.collectAsStateWithLifecycle()
    val proPriceText by viewModel.proPriceText.collectAsStateWithLifecycle()
    val billingReady by viewModel.billingReady.collectAsStateWithLifecycle()
    val purchaseFailed by viewModel.purchaseFailed.collectAsStateWithLifecycle()

    var showProDialog by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    // A completed purchase closes the upsell.
    LaunchedEffect(isPro) {
        if (isPro) showProDialog = false
    }

    val canStart = !isConverting && queue.any {
        it.status is QueueItemStatus.Queued ||
            it.status is QueueItemStatus.Paused ||
            it.status is QueueItemStatus.Error
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            PremiereWorkspaceBar(
                centerTitle = queueCenterTitle(queue, isConverting),
                active = Workspace.Queue,
                onWorkspace = { workspace ->
                    when (workspace) {
                        Workspace.Edit -> queue.firstOrNull()?.let { onOpenDetail(it.id) }
                        Workspace.Export -> onOpenSettings()
                        Workspace.Queue -> Unit
                    }
                },
                trailing = {
                  Box {
                    IconButton(
                        onClick = { overflowOpen = true },
                        modifier = Modifier.testTag("queue_overflow_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options"
                        )
                    }
                    DropdownMenu(
                        expanded = overflowOpen,
                        onDismissRequest = { overflowOpen = false }
                    ) {
                        if (isConverting) {
                            DropdownMenuItem(
                                text = { Text("Pause queue") },
                                onClick = {
                                    overflowOpen = false
                                    viewModel.pauseQueue()
                                },
                                modifier = Modifier.testTag("pause_queue_button")
                            )
                        }
                        if (isConverting || isPaused) {
                            DropdownMenuItem(
                                text = { Text("Stop") },
                                onClick = {
                                    overflowOpen = false
                                    viewModel.stopQueue()
                                },
                                modifier = Modifier.testTag("stop_queue_button")
                            )
                        }
                        if (queue.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Clear queue") },
                                onClick = {
                                    overflowOpen = false
                                    viewModel.clearQueue()
                                },
                                modifier = Modifier.testTag("clear_queue_button")
                            )
                        }
                        // Pro (v0.2.6, WL-14): whole-folder batch.
                        // Free users tapping it see the upsell;
                        // Pro users get the folder picker.
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isPro) "Add a whole folder"
                                    else "Add a whole folder (Pro)"
                                )
                            },
                            onClick = {
                                overflowOpen = false
                                if (isPro) onPickFolder()
                                else showProDialog = true
                            },
                            modifier = Modifier.testTag("add_folder_button")
                        )
                        // Pro entry point (v0.2.6, WL-14): hidden
                        // once Pro is unlocked.
                        if (!isPro) {
                            DropdownMenuItem(
                                text = { Text("Get ReVid Pro") },
                                onClick = {
                                    overflowOpen = false
                                    showProDialog = true
                                },
                                modifier = Modifier.testTag("get_pro_button")
                            )
                        }
                        // Play Store feedback (v0.2.1): a plain
                        // link to the listing.
                        DropdownMenuItem(
                            text = { Text("Rate ReVid") },
                            onClick = {
                                overflowOpen = false
                                ReviewPrompt.openStoreListing(context)
                            },
                            modifier = Modifier.testTag("rate_app_button")
                        )
                    }
                  }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onPickVideo,
                shape = PremiereSquare,
                containerColor = PremiereColors.ButtonFace,
                contentColor = PremiereColors.ButtonFaceText,
                modifier = Modifier.testTag("add_video_fab")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add video to queue"
                )
            }
        },
        floatingActionButtonPosition = FabPosition.Start
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // The settings, as ONE summary row: the full choices
            // live on the Settings screen ("Change").
            OutputSummaryRow(
                settings = globalSettings,
                onChangeClick = onOpenSettings
            )

            // The one primary action: start the queue.
            if (canStart) {
                Button(
                    onClick = { viewModel.startQueue() },
                    modifier = Modifier.height(40.dp),
                    shape = PremiereSquare,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PremiereColors.ButtonFace,
                        contentColor = PremiereColors.ButtonFaceText
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("play_queue_button")
                        .semantics { contentDescription = "Start converting queue" }
                ) {
                    Text("Convert")
                }
            }

            // Project panel header (v0.4.0 Premiere chrome).
            Text(
                text = "PROJECT: QUEUE · ${queue.size} ITEMS",
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("queue_project_header")
            )

            // Queue + history, scrolling.
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .testTag("queue_list"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                if (queue.isEmpty()) {
                    item {
                        VideoPickerCard(
                            onPickVideoClick = onPickVideo,
                            onTrySampleClick = { viewModel.loadSampleVideo() }
                        )
                    }
                } else {
                    items(queue, key = { it.id }) { item ->
                        QueueItemRow(
                            item = item,
                            onClick = { onOpenDetail(item.id) },
                            onDelete = { viewModel.removeQueueItem(item.id) },
                            onOpenResult = { result ->
                                openVideoFile(context, result.filePath, result.fileUri)
                            },
                            onShareResult = { result ->
                                shareVideoFile(
                                    context,
                                    result.filePath,
                                    result.fileUri,
                                    result.fileName
                                )
                            },
                            onRetry = { id ->
                                viewModel.requeueItem(id)
                                viewModel.startQueue(fromId = id)
                            },
                            onCancel = { viewModel.stopQueue() }
                        )
                    }
                }

                item {
                    ConversionHistoryCard(
                        historyList = historyList,
                        onOpenItem = { historyItem ->
                            openVideoFile(
                                context,
                                historyItem.filePath,
                                android.net.Uri.parse(historyItem.fileUriString)
                            )
                        },
                        onShareItem = { historyItem ->
                            shareVideoFile(
                                context,
                                historyItem.filePath,
                                android.net.Uri.parse(historyItem.fileUriString),
                                historyItem.fileName
                            )
                        },
                        onDeleteItem = { viewModel.deleteHistoryItem(it) },
                        onClearAll = { viewModel.clearAllHistory() }
                    )
                }
            }

            if (isLoadingVideo) {
                Text(
                    text = "Loading video…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("loading_video_text")
                )
            }
        }

        // Pro upsell dialog (v0.2.6, WL-14): batch + background
        // conversion are Pro. The purchase button is enabled only
        // when Play returned the Pro product (billingReady) — on a
        // device without Play, or before the product exists in
        // Play Console, the dialog says so instead of offering a
        // purchase that cannot complete.
        if (showProDialog) {
            AlertDialog(
                onDismissRequest = {
                    showProDialog = false
                    viewModel.clearPurchaseFailed()
                },
                title = { Text(text = "ReVid Pro") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Batch conversion — add many videos at once, " +
                                "or a whole folder — and background conversion, " +
                                "so encodes keep running while the app is in " +
                                "the background."
                        )
                        Text(
                            text = "One-time purchase, " +
                                "${ProProduct.displayPrice(proPriceText)}. " +
                                "No subscription."
                        )
                        if (!billingReady) {
                            Text(
                                text = "Google Play billing isn't available on " +
                                    "this device yet — Pro unlock arrives with " +
                                    "the Play Store listing."
                            )
                        }
                        if (purchaseFailed) {
                            Text(text = "Couldn't complete the purchase. Try again.")
                        }
                    }
                },
                confirmButton = {
                    val activity = context as? Activity
                    TextButton(
                        enabled = billingReady && activity != null,
                        onClick = { activity?.let { viewModel.buyPro(it) } },
                        modifier = Modifier.testTag("buy_pro_button")
                    ) {
                        Text(text = "Get Pro")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showProDialog = false
                            viewModel.clearPurchaseFailed()
                        }
                    ) {
                        Text(text = "Not now")
                    }
                },
                modifier = Modifier.testTag("pro_dialog")
            )
        }
    }
}

/**
 * The one-row settings summary on Home: small-caps "OUTPUT"
 * label, the settings in one line ("MP4 · H.264 · Medium ·
 * 5 Mbps", monospace), and the "Change" TextButton that opens
 * the Settings screen.
 */
@Composable
private fun OutputSummaryRow(
    settings: ConversionSettings,
    onChangeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "OUTPUT",
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = settingsSummaryText(settings),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.testTag("settings_summary_text")
            )
        }
        TextButton(
            onClick = onChangeClick,
            modifier = Modifier.testTag("settings_change_button")
        ) {
            Text("Change")
        }
    }
}

/**
 * The workspace bar's center title on the Queue screen
 * (v0.4.0): Premiere shows the project name there; ours shows
 * the live state — the converting file while converting, else
 * the queue size.
 */
private fun queueCenterTitle(queue: List<QueueItem>, isConverting: Boolean): String {
    if (isConverting) {
        val current = queue.firstOrNull { it.status is QueueItemStatus.Converting }
        if (current != null) return current.video.name
    }
    return when {
        queue.isEmpty() -> "Empty queue"
        queue.size == 1 -> "1 file in queue"
        else -> "${queue.size} files in queue"
    }
}
