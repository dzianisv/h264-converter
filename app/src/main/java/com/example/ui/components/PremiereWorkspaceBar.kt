package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PremiereColors

/** The three Premiere workspaces the app is organized into. */
enum class Workspace { Queue, Edit, Export }

/**
 * Premiere application chrome (v0.4.0, owner-approved v2
 * wireframes): a slim header bar — "ReVid" wordmark, the current
 * project/file name centered and muted, an optional trailing
 * action (the queue's overflow menu, a screen's back button
 * lives in [leading]) — over a stock M3 TabRow styled as
 * Premiere's workspace strip: Queue / Edit / Export, the active
 * workspace underlined in Adobe blue.
 *
 * Stock Material 3 only (app-builder §7): TabRow + Text + Row.
 */
@Composable
fun PremiereWorkspaceBar(
    centerTitle: String,
    active: Workspace,
    onWorkspace: (Workspace) -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) leading()
            Text(
                text = "ReVid",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            )
            if (trailing != null) trailing() else Box(Modifier)
        }
        TabRow(
            selectedTabIndex = active.ordinal,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = PremiereColors.Blue,
            indicator = { tabPositions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[active.ordinal]),
                    color = PremiereColors.Blue
                )
            },
            divider = {}
        ) {
            Workspace.entries.forEach { workspace ->
                val selected = workspace == active
                Tab(
                    selected = selected,
                    onClick = { onWorkspace(workspace) },
                    modifier = Modifier.testTag("workspace_tab_${workspace.name.lowercase()}")
                ) {
                    Text(
                        text = workspace.name,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }
    }
}
