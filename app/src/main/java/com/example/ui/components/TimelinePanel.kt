package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PremiereColors
import com.example.util.FormatUtils

/**
 * The Premiere Timeline panel (v0.4.0, owner-approved v2
 * wireframes): a panel header strip, a time ruler, and two
 * tracks — V1 with the iris-blue clip block spanning the trim
 * range (white edge handles, blue playhead at the trim start)
 * and A1 with the green audio clip and a waveform strip.
 *
 * It is a VISUALIZATION of the trim range: the actual editing
 * control stays the stock RangeSlider under it (app-builder §7 —
 * layout primitives only, no custom-drawn controls). The bars of
 * the waveform are a fixed deterministic pattern, not audio
 * data — the panel never claims otherwise; it mirrors
 * Premiere's look, where the A1 clip carries a waveform.
 */
@Composable
fun TimelinePanel(
    fileName: String,
    durationMs: Long,
    startMs: Long,
    endMs: Long,
    modifier: Modifier = Modifier
) {
    val safeDuration = if (durationMs > 0) durationMs else 1L
    val startFrac = (startMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    val endFrac = (endMs.toFloat() / safeDuration).coerceIn(startFrac, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .testTag("detail_timeline_panel")
    ) {
        // Panel header strip, Premiere tab style.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PremiereColors.PanelHeader)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TIMELINE: ",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = fileName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }

        // Ruler: 0 / midpoint / duration timecodes.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 34.dp, end = 6.dp, top = 2.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
        ) {
            RulerText(FormatUtils.formatTimecode(0))
            RulerText(FormatUtils.formatTimecode(safeDuration / 2))
            RulerText(FormatUtils.formatTimecode(safeDuration))
        }

        TimelineTrack(
            label = "V1",
            startFrac = startFrac,
            endFrac = endFrac,
            clipColor = PremiereColors.ClipIris,
            clipBorder = PremiereColors.ClipIrisBorder,
            clipLabel = fileName,
            playheadFrac = startFrac
        )
        TimelineTrack(
            label = "A1",
            startFrac = startFrac,
            endFrac = endFrac,
            clipColor = PremiereColors.ClipAudio,
            clipBorder = PremiereColors.ClipAudioBorder,
            clipLabel = "audio",
            playheadFrac = startFrac,
            showWaveform = true
        )
    }
}

@Composable
private fun RulerText(text: String) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontSize = 8.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun TimelineTrack(
    label: String,
    startFrac: Float,
    endFrac: Float,
    clipColor: Color,
    clipBorder: Color,
    clipLabel: String,
    playheadFrac: Float,
    showWaveform: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
    ) {
        Box(
            modifier = Modifier
                .width(28.dp)
                .fillMaxHeight()
                .background(PremiereColors.PanelHeader),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Color(0xFF1A1A1A))
        ) {
            val laneWidth = maxWidth
            val clipStart = laneWidth * startFrac
            val clipWidth = (laneWidth * (endFrac - startFrac)).coerceAtLeast(6.dp)
            // The clip block.
            Box(
                modifier = Modifier
                    .offset(x = clipStart)
                    .width(clipWidth)
                    .fillMaxHeight()
                    .padding(vertical = 3.dp)
                    .background(clipColor)
                    .border(1.dp, clipBorder)
            ) {
                Text(
                    text = clipLabel,
                    fontSize = 8.sp,
                    color = Color(0xFFEDEDF7),
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                if (showWaveform) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(8.dp)
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        // Deterministic bar pattern (fixed seed by
                        // label hash) — decoration in Premiere's
                        // style, not measured audio data.
                        val bars = 48
                        for (i in 0 until bars) {
                            val h = 2 + ((i * 7919 + clipLabel.length * 104729) % 5)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(h.dp)
                                    .padding(horizontal = 0.5.dp)
                                    .background(Color(0xFFBFE3C8).copy(alpha = 0.55f))
                            )
                        }
                    }
                }
                // White trim handles on both clip edges.
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(Color(0xFFF2F2F2))
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(Color(0xFFF2F2F2))
                )
            }
            // Blue playhead at the trim start (the preview's
            // parked position).
            Box(
                modifier = Modifier
                    .offset(x = laneWidth * playheadFrac)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(PremiereColors.Blue)
            )
        }
    }
}
