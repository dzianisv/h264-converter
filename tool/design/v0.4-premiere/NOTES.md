# ReVid v0.4 — Premiere-style notes
What changed vs v0.3: skin only. Same frames (a–f) + Detail concept (g), same simplified structure, same features — no screen gains or loses anything.
How it's built: stock Material 3 dark colorScheme + small shape tokens + a monospace number style. Components unchanged (TopAppBar, ListItem, LinearProgressIndicator, Button, SegmentedButton, Slider, RangeSlider, ExposedDropdownMenuBox, FAB). No custom-drawn widgets (app-builder §7).
Tokens — surfaces: background #1A1A1A, panel/surface #232323, header #2A2A2A, panel border #3A3A3A (Premiere charcoal).
Tokens — accent: GRAYSCALE ONLY (owner, Dec 24: no blue) — near-white #F2F2F2 = M3 primary (primary button + FAB filled white with black text, selection, segmented-on, progress fill); accent text/icons #EBEBEB on dark; progress track #3D3D3D.
Tokens — type: text #D6D6D6, secondary #9A9A9A; section labels small-caps, letter-spaced, #8A8A8A (labelLarge token).
Tokens — numbers: monospace (FontFamily.Monospace) for timecode, durations, %, kbps; Premiere timecode HH:MM:SS:FF in white on the program monitor.
Tokens — error: M3 dark error text #FFB4AB on the default surface only, NO errorContainer fill — the v0.3 native rule, unchanged.
Error presentation (rev 3, owner Dec 24): the error is a stock M3 AlertDialog — "Show details" on the failed queue row and on Detail opens it; title = summary (error color), body = full monospace log (selectable, scrollable), buttons Copy error / Try again / Dismiss. No inline expanding card.
Home = Media Encoder queue: dense rows — thumbnail + filename + mono source line + source → output line + small-caps STATUS column (READY / ENCODING / QUEUED / DONE / FAILED).
Home structure kept: ONE summary row ("MP4 · H.264 · Medium · 5 Mbps" + Change), one primary Convert button, FAB "+", Recent section, top bar = title + ⋮ only (Pause/Stop/Clear in overflow).
Progress still lives ONLY on the converting queue row (thin white bar, mono %, elapsed, Cancel) + the notification bar in (f); no status card, file never shown twice.
Settings (d) = "Export settings" panel (rev 3, owner Dec 24): Format = DROPDOWN (MP4/MKV/MOV/WebM); Quality = stock Slider, 3 discrete steps Low/Medium/High, mono readout "Medium · 5 Mbps" (precise bitrate entry stays the 100–100,000 kbps dialog under Advanced → Custom bitrate…).
Advanced stays collapsed: Video codec · Audio codec · Encoder preset · Custom bitrate; codec options still filter by container; preset default stays veryfast (ultrafast remains a selectable preset, as the owner used it).
Detail (g) concept: program monitor (real preview frame, play/pause, white timecode overlay), transport Mark In / Mark Out, timeline ruler with in/out handles over the stock RangeSlider; frame re-extracts as handles move; exact-time dialog unchanged.
Notification (f): system shade styling; the determinate/indeterminate progress bar (shipped v0.2.12) is white on charcoal.
Feature map vs v0.3 NOTES — all present, none dropped, none added: container (MP4/MKV/MOV/WebM), video codec, audio codec, quality, encoder preset, custom bitrate, trim (preview/RangeSlider/exact-time), queue add/remove/start-all, per-file convert, History/Recent + clear-all, Pro folder batch + Get Pro + upsell dialog, sample clip, Done Open/Share, failed details/Copy/Retry, background conversion notification with progress.
