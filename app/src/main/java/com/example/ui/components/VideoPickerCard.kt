package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Empty queue state: a headline and the sample-clip link —
 * nothing else. The pick action lives on the square + FAB
 * (owner, 2026-12-30: the big round + button duplicated the
 * FAB and read as a consumer app, not Premiere; removed
 * entirely). No chips, no badges, no format list, no claims
 * about the device. A plain centered column — no card, no
 * border. Stock Material 3 only.
 */
@Composable
fun VideoPickerCard(
    onTrySampleClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pick_video_card")
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Select Video to Convert",
            style = MaterialTheme.typography.headlineSmall
        )

        onTrySampleClick?.let { onSample ->
            TextButton(
                onClick = onSample,
                modifier = Modifier.testTag("try_sample_clip_button")
            ) {
                Text("Try sample clip")
            }
        }
    }
}
