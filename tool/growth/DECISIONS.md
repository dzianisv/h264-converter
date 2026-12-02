# ReVid — Decision Log

Every closed decision: decision, date, decider, reason in one line. A
decision in this log is closed — a new session does not re-open it without
new evidence.

- 2026-11-08 — Build Convert264 (Kotlin + Jetpack Compose) instead of using
  an ad-filled converter. Decider: owner. Reason: the Play Store app he
  tried was full of ads with awful UI.
- 2026-11-10 — Standard Material 3 components only; real screenshots only,
  never mockups. Decider: owner. Reason: the first UI was AI-generated
  slop with no design system.
- 2026-11-10 — Share-intent fix: no blanket `*/*` filter. Decider: Muse.
  Reason: a null-type sender still cannot see the app, accepted as a
  platform limitation.
- 2026-11-11 — Engine is FFmpeg (ffmpeg-kit-maintained 8.1.7, full GPL);
  AV1 left out. Decider: owner (direction) / Muse. Reason: AV1 took over
  150s for a 3s clip in testing.
- 2026-11-11 — "USB-OTG ready" claim removed from the UI. Decider: Muse.
  Reason: never tested with a real drive; no unproven claims in the UI.
- 2026-11-12 — Play Store goal; free, no ads, no account; store title
  "Convert264 – Video Converter"; brand mark stays (film strip to convert
  arrow, cyan to purple on navy). Decider: owner. Reason: the edge over
  the top converters is on-device, no upload, no watermark.
- 2026-11-12 — Analytics = Android Vitals + in-app review + rate link;
  Firebase deferred until his Firebase project. Decider: Muse. Reason:
  no Firebase project exists; Vitals covers crashes, review covers
  feedback.
- 2026-11-12 — Release workflow builds the AAB alongside the APK; the CI
  AAB is a build artifact, not the Play upload. Decider: Muse. Reason:
  CI signs with a throwaway keystore that changes every run.
- 2026-11-13 — Goal raised 100K → 1M downloads. Decider: owner.
- 2026-11-13 — app-product-owner adopted; daily sweep + weekly reflection
  created; hourly supervisor deferred until Stage 1. Decider: owner
  (directed the daily run) + Muse (recorded reason: pre-launch, no live
  users, hourly checks would be noise).

- 2026-11-14 — Name "Convert264" REOPENED for rethink. Decider: owner.
  Reason: "264" means nothing to a normal person; it reads like a
  version number. The Nov 12 naming decision is open again pending his
  pick. Checked: VidConvert and VidConverter already on Play;
  VidSwitch and ReVid clear; all four .com domains registered.
- 2026-11-14 — product-framework adopted as the operating framework
  (dispatcher + 12 lanes from dzianisv/product-framework; product file
  products/convert264.md; 4-role job set complete). Decider: owner
  (directed the install) + Muse. Reason: the framework is now the
  single home; the Nov 13 hourly-supervisor deferral is superseded
  by the new framework.
- 2026-11-14 — Payment model marked UNDECIDED in the product file
  (framework: MVP with payment first; app edge: free/no ads/no
  account). Decider: owner (pending). Reason: a real fork — scale
  waits for the first paying customer per the framework, but the
  launch edge is free. Never invent a price or a tier.
- 2026-11-17 — Payment: free core + one-time Pro $9.99 (batch
  conversion + background conversion). Decider: product lead (Den
  delegated the payment decision Nov 17). Reason: free core keeps
  the edge — competitors paywall basic conversion and get 1-star
  complaints for it; $9.99 is the category's advertised lifetime
  price and matches SnapDisk's Pro; one-time, no subscription.
- 2026-12-02 — App name DECIDED: ReVid. Decider: owner (picked Dec 2
  over VidSwitch and keeping Convert264). Reason: '264' means nothing
  to a normal person; ReVid is short and clear on Play. Rename =
  display name + store title + repo/landing copy only; applicationId
  dev.dzianisv.convert264 and Pro product ID convert264_pro unchanged;
  outputs move Movies/Convert264 → Movies/ReVid. Rename in PR
  rename/revid-wl13; shipped in v0.2.9 — live on the internal track
  Dec 2 2:50 PM (versionCode 20, Available to internal testers, Not
  reviewed); listing title 'ReVid – Video Converter' + Pro 'ReVid Pro'
  renamed in Console; 5 screenshots + feature graphic replaced;
  opt-in link unchanged.
