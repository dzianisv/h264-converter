package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Container
import com.example.model.ConversionSettings
import com.example.model.QualityPreset
import com.example.model.Stabilization
import com.example.model.VideoCodec
import com.example.model.audioCodecsFor
import com.example.model.encoderPresetOptions
import com.example.model.videoCodecsFor
import com.example.ui.components.PremiereWorkspaceBar
import com.example.ui.components.Workspace
import com.example.ui.theme.PremiereColors
import com.example.ui.theme.PremiereSquare
import kotlin.math.roundToInt

/**
 * The conversion settings as their own screen (v0.3.0, the
 * v0.3/v0.4 design): Home's five-dropdown card is replaced by a
 * one-row summary + "Change", and the choices live here, in
 * Premiere "Export settings" panel language:
 *
 * - "Format" — a DROPDOWN (owner: a dropdown makes more sense
 *   for the container than segmented buttons);
 * - "Quality" — a continuous SLIDER over the video bitrate
 *   (1–20 Mbps, no steps) with a monospace readout (owner,
 *   Dec 24: quality as a slider; Dec 30: "granular, not
 *   jumps" — dragging sets a CUSTOM bitrate);
 * - "Advanced" — a collapsed section with the video codec,
 *   audio codec, encoder preset and stabilization dropdowns,
 *   plus the custom bitrate row opening the existing bitrate
 *   dialog. (Stabilization added v0.4.9, owner request.)
 *
 * Used for the global settings (from Home) and per-file (from
 * Detail) — same screen, different state flow, like the old
 * settings card. The dropdowns still filter each other:
 * codec options come from the chosen container, so an impossible
 * combination can never be selected.
 *
 * Stock Material 3 only: ExposedDropdownMenuBox with a
 * compact bordered anchor (v0.4.5: the tall OutlinedTextField
 * anchor read as a form, not Premiere), Slider with slim
 * custom track/thumb slots, AlertDialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: ConversionSettings,
    onSettingsChange: (ConversionSettings) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showBitrateDialog by remember { mutableStateOf(false) }
    var advancedOpen by remember { mutableStateOf(false) }

    if (showBitrateDialog) {
        CustomBitrateDialog(
            currentKbps = settings.customVideoBitrateKbps,
            onDismiss = { showBitrateDialog = false },
            onConfirm = { kbps ->
                onSettingsChange(
                    settings.copy(
                        quality = QualityPreset.CUSTOM,
                        customVideoBitrateKbps = kbps,
                    ),
                )
                showBitrateDialog = false
            },
        )
    }

    val videoCodecOptions = videoCodecsFor(settings.container)
    val audioCodecOptions = audioCodecsFor(settings.container)
    val presetOptions = encoderPresetOptions(settings.videoCodec)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            PremiereWorkspaceBar(
                centerTitle = "Export",
                active = Workspace.Export,
                onWorkspace = { workspace ->
                    if (workspace != Workspace.Export) onDone()
                },
                leading = {
                    IconButton(
                        onClick = onDone,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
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
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Panel header (v0.4.0 Premiere chrome).
            Text(
                text = "EXPORT SETTINGS",
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("settings_panel_header")
            )
            SettingsSectionLabel("Format")
            SettingsDropdown(
                label = "Format",
                options = Container.entries,
                selected = settings.container,
                optionLabel = { it.label },
                onSelect = { onSettingsChange(settings.copy(container = it)) },
                testTag = "dropdown_container",
                modifier = Modifier.fillMaxWidth()
            )

            SettingsSectionLabel("Quality")
            QualitySlider(
                settings = settings,
                onSettingsChange = onSettingsChange
            )

            // Advanced: the expert fields, collapsed by default.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { advancedOpen = !advancedOpen }
                    .padding(vertical = 8.dp)
                    .testTag("settings_advanced_header"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Advanced",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Video codec · Audio codec · Encoder preset · Stabilization · Custom bitrate",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (advancedOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (advancedOpen) "Collapse advanced" else "Expand advanced"
                )
            }
            if (advancedOpen) {
                SettingsDropdown(
                    label = "Video codec",
                    options = videoCodecOptions,
                    selected = settings.videoCodec,
                    optionLabel = { it.label },
                    onSelect = { onSettingsChange(settings.copy(videoCodec = it)) },
                    testTag = "dropdown_video_codec",
                    modifier = Modifier.fillMaxWidth()
                )
                SettingsDropdown(
                    label = "Audio codec",
                    options = audioCodecOptions,
                    selected = settings.audioCodec,
                    optionLabel = { it.label },
                    onSelect = { onSettingsChange(settings.copy(audioCodec = it)) },
                    testTag = "dropdown_audio_codec",
                    modifier = Modifier.fillMaxWidth()
                )
                if (presetOptions.isNotEmpty()) {
                    SettingsDropdown(
                        label = "Encoder preset",
                        options = presetOptions,
                        selected = presetOptions.firstOrNull { it.value == settings.encoderPreset }
                            ?: presetOptions.first(),
                        optionLabel = { it.label },
                        onSelect = { onSettingsChange(settings.copy(encoderPreset = it.value)) },
                        testTag = "dropdown_preset",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                // Stabilization (v0.4.9): Off by default; the two
                // algorithms are the ones verified in the shipped
                // ffmpeg build (deshake, libvidstab two-pass).
                SettingsDropdown(
                    label = "Stabilization",
                    options = Stabilization.entries,
                    selected = settings.stabilization,
                    optionLabel = { it.label },
                    onSelect = { onSettingsChange(settings.copy(stabilization = it)) },
                    testTag = "dropdown_stabilization",
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showBitrateDialog = true }
                        .padding(vertical = 8.dp)
                        .testTag("custom_bitrate_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Custom bitrate…",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Currently ${settings.customVideoBitrateKbps} kbps",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text(
                text = buildString {
                    append("Output: ${settings.targetSummary}")
                    append(" · ${settings.videoBitrateKbps} kbps")
                    if (settings.videoCodec != VideoCodec.COPY && presetOptions.isNotEmpty()) {
                        append(" · preset ${settings.encoderPreset}")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("settings_summary_text")
            )

            Button(
                onClick = onDone,
                shape = PremiereSquare,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PremiereColors.ButtonFace,
                    contentColor = PremiereColors.ButtonFaceText
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier
                    .height(40.dp)
                    .fillMaxWidth()
                    .testTag("settings_done_button")
            ) {
                Text("Done")
            }
        }
    }
}

/** "MP4 · H.264 · Medium · 5 Mbps" — container · codec · quality. */
fun settingsSummaryText(settings: ConversionSettings): String {
    val qualityText = if (settings.quality == QualityPreset.CUSTOM) {
        "Custom · ${settings.videoBitrateKbps} kbps"
    } else {
        settings.quality.label
    }
    return "${settings.container.name} · ${settings.videoCodec.label} · $qualityText"
}

/** Small-caps section label (the design's labelLarge token). */
@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * Quality as a CONTINUOUS slider over the video bitrate
 * (owner, 2026-12-30: "granular, not jumps" — the old
 * three-step Low/Medium/High slider is gone). The slider spans
 * 1–20 Mbps with no steps; dragging commits a CUSTOM quality
 * at the dragged bitrate (rounded to 50 kbps) and the mono
 * readout names it live. The slim track and bar thumb are the
 * same Premiere form as the trim slider in Detail — the stock
 * M3 slider's fat pill track is not Adobe style.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QualitySlider(
    settings: ConversionSettings,
    onSettingsChange: (ConversionSettings) -> Unit
) {
    var sliderValue by remember(settings.quality, settings.customVideoBitrateKbps) {
        mutableFloatStateOf(settings.videoBitrateKbps.toFloat())
    }
    Slider(
        value = sliderValue,
        onValueChange = { newValue ->
            sliderValue = newValue
            val kbps = (newValue / 50f).roundToInt() * 50
            if (settings.quality != QualityPreset.CUSTOM || settings.customVideoBitrateKbps != kbps) {
                onSettingsChange(
                    settings.copy(
                        quality = QualityPreset.CUSTOM,
                        customVideoBitrateKbps = kbps
                    )
                )
            }
        },
        valueRange = 1000f..20000f,
        steps = 0,
        thumb = { SlimSliderThumb() },
        track = { state ->
            val fraction = (state.value - 1000f) / 19000f
            SlimSliderTrack(fraction = fraction.coerceIn(0f, 1f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quality_slider")
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "1 Mbps",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "%.1f Mbps".format(sliderValue / 1000f),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.testTag("quality_readout_text")
        )
        Text(
            text = "20 Mbps",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Slim slider track: a 4dp rule, gray with a blue active segment — Premiere's slider form. */
@Composable
private fun SlimSliderTrack(fraction: Float) {
    val inactive = MaterialTheme.colorScheme.outline
    val active = PremiereColors.Blue
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(inactive)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(4.dp)
                .background(active)
        )
    }
}

/** Slim slider thumb: a 5dp x 26dp blue bar, same as the trim slider's handles. */
@Composable
private fun SlimSliderThumb() {
    Box(
        modifier = Modifier
            .width(5.dp)
            .height(26.dp)
            .background(PremiereColors.Blue)
    )
}

/**
 * Anchor contract: ExposedDropdownMenuBox toggles `expanded` via
 * `onExpandedChange` when the anchor is tapped — the anchor carries
 * NO own clickable. Adding one double-toggles (open then instantly
 * close) and the menu never appears: v0.4.5 shipped that way and its
 * smoke went 12/13 on the container dropdown (issue #112). All four
 * settings dropdowns share this one function.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SettingsDropdown(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .height(38.dp)
                .border(1.dp, MaterialTheme.colorScheme.outline, PremiereSquare)
                .padding(horizontal = 10.dp)
                .testTag(testTag),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = optionLabel(selected),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null
                )
            }
        }
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("${testTag}_option_${optionLabel(option)}")
                )
            }
        }
    }
}

@Composable
private fun CustomBitrateDialog(
    currentKbps: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var text by remember { mutableStateOf(currentKbps.toString()) }
    val parsed = text.toIntOrNull()
    val valid = parsed != null && parsed in 100..100_000
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom video bitrate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text("Bitrate (kbps)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_bitrate_input")
                )
                Text(
                    text = "100 – 100,000 kbps. Higher means bigger files, better quality.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { if (valid) onConfirm(parsed!!) },
                modifier = Modifier.testTag("custom_bitrate_confirm")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        modifier = Modifier.testTag("custom_bitrate_dialog")
    )
}
