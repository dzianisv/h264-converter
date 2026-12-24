package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/**
 * The full error, as a stock Material 3 AlertDialog (v0.3.0 —
 * the owner asked for the error as a dialog, replacing the
 * inline expanding error card).
 *
 * - title: the plain-language summary, in the error color
 *   (text only — no colored fill, the v0.2.12 native rule);
 * - body: the complete technical details (return code, ffmpeg
 *   log tail, file + target), monospace, selectable, scrollable,
 *   never truncated;
 * - "Copy error" — the whole detail text onto the clipboard;
 * - "Try again" — re-queues the file, when the host passes it;
 * - "Dismiss" — closes without acting.
 *
 * The dialog itself carries the `${prefix}_card` testTag so the
 * tag the card used to own keeps resolving to the error surface.
 */
@Composable
fun ErrorDetailsDialog(
    summary: String,
    details: String,
    onRetry: (() -> Unit)?,
    onDismiss: () -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier.testTag("${testTagPrefix}_card"),
        title = {
            Text(
                text = summary,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("${testTagPrefix}_summary")
            )
        },
        text = {
            SelectionContainer {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag("${testTagPrefix}_details_text")
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(
                            Context.CLIPBOARD_SERVICE
                        ) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("ReVid error", details)
                        )
                        copied = true
                        Toast.makeText(
                            context,
                            "Error details copied",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.testTag("${testTagPrefix}_copy_button")
                ) {
                    Text(if (copied) "Copied" else "Copy error")
                }
                if (onRetry != null) {
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("${testTagPrefix}_retry_button")
                    ) {
                        Text("Try again")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("${testTagPrefix}_dismiss_button")
            ) {
                Text("Dismiss")
            }
        }
    )
}
