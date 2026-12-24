# ReVid v0.3 — simplification notes
Removed/merged: 5-dropdown "Conversion settings" card on Home → one summary row ("MP4 · H.264 · Medium · 5 Mbps" + Change); settings move to their own screen.
Removed: separate ConversionStatusBar progress card — the converting file appeared twice; progress (bar, %, elapsed, Cancel) now lives only on its queue row.
Removed: Play/Pause/Stop/Clear top-bar icons → top bar is title + overflow (⋮) only; Pause/Stop/Clear queue live in overflow, shown only when relevant.
Why: Home's job is pick → convert; expert choices are rare, progress duplication and unexplained icons were the clutter the owner flagged.

Feature checklist — where each current feature lives now:
- Container (MP4/MKV/MOV/WebM) → Settings screen, "Format" SegmentedButton row.
- Video codec → Settings → Advanced (collapsed) → Video codec dropdown; options still filter by container.
- Audio codec → Settings → Advanced → Audio codec dropdown (same container filtering).
- Quality (Low/Medium/High) → Settings, "Quality" SegmentedButton row.
- Encoder preset → Settings → Advanced → Encoder preset dropdown (only when the codec has presets).
- Custom bitrate → Settings → Advanced → "Custom…" opens the existing bitrate dialog (100–100,000 kbps).
- Trim (preview, RangeSlider, exact-time dialog) → Detail screen, unchanged; reached by tapping a queue row. Per-file settings reuse the Settings screen from Detail.
- Queue (add FAB, remove row, start all) → Home: FAB "+", row delete icon, one primary "Convert" button; per-file convert stays on Detail.
- History (open/share/delete/clear) → Home "Recent" section under the queue; clear-all in overflow.
- Pro folder batch + Get Pro + upsell dialog → overflow menu ("Add a whole folder (Pro)", "Get ReVid Pro"); dialog unchanged.
- Sample clip → empty state, "Try sample clip" TextButton under the picker (unchanged).
- Done row Open/Share, failed row details/Copy/Retry → unchanged, on the queue row / Detail screen.
No feature dropped; two components deleted as separate UI (settings card, status card) with their content relocated as above.
Rev 2 (owner, Dec 23): error is native — default surface Card, error carried by icon + error-colored text only; the errorContainer pink fill is removed in the app too (v0.2.12).
Rev 2: frame (f) added — foreground-service notification WITH progress bar (determinate setProgress on % change, indeterminate until reported); it was text-only, fixed in the app in v0.2.12.
