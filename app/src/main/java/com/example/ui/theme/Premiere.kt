package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Adobe Premiere Pro design tokens for the v0.4.0 UI (owner
 * approved the v2 wireframes 2026-12-29: dark charcoal panels +
 * the Adobe blue accent — this supersedes the Dec 24
 * grayscale-only rule for this app).
 *
 * The blue is an ACCENT only: selection, focus, the playhead,
 * progress, links and the primary action. Surfaces stay
 * Premiere charcoal. Timeline clip colors are Premiere's:
 * iris-blue video clips, green audio clips.
 */
object PremiereColors {
    /** Adobe UI blue: primary actions, selection, focus ring. */
    val Blue = Color(0xFF2680EB)

    /** Blue on charcoal for text accents (timecode, Done). */
    val BlueText = Color(0xFF7FB2F0)

    /** Timeline video clip fill / border (Premiere iris). */
    val ClipIris = Color(0xFF4B4B96)
    val ClipIrisBorder = Color(0xFF7A7AC8)

    /** Timeline audio clip fill / border (Premiere green). */
    val ClipAudio = Color(0xFF2E5D3A)
    val ClipAudioBorder = Color(0xFF4E8A5E)

    /** Panel header strip (tab bar) above a panel's body. */
    val PanelHeader = Color(0xFF2D2D2D)

    /**
     * Button face: charcoal with light text — Premiere's own buttons
     * are dark; the blue is an accent (selection, playhead, active
     * range, values), never a fill.
     */
    val ButtonFace = Color(0xFF2D2D2D)
    val ButtonFaceText = Color(0xFFF2F2F2)

    /** The monitor's black well. */
    val MonitorBlack = Color(0xFF101010)
}

/**
 * Premiere's flat 2dp corner, passed explicitly to the stock
 * components whose M3-1.3 defaults are fully rounded (Button,
 * FAB) — v0.4.1 form pass: square is the Adobe form language.
 */
val PremiereSquare = RoundedCornerShape(2.dp)
