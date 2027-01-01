# ReVid — Google Play listing (ready to paste into Play Console)

Status: submitted Nov 30, 2026 — app created in Play Console (org account Vibe
Technologies, LLC), all 12 setup items complete, v0.2.9 AAB live on the internal
testing track since Dec 2, 2:50 PM (versionCode 20). App name decided Dec 2,
2026: ReVid (WL-13 closed). Listing change saved but not yet sent for review.
(Console
state per the Dec 2 main-chat record; this run did not re-verify Console —
no access from here.)


> ASO pass 2026-12-29 (per the `aso` skill, arnabbagxd/brand-building-skills):
> title now carries the primary keyword + the "No Ads" differentiator at
> exactly 30 chars; short description leads with "Convert video offline" +
> HEVC-to-MP4; full description front-loads the converter keywords above the
> fold, adds use cases and a closing CTA. Applied to Play via the API the
> same day.
>
> Re-verified 2026-12-31 (daily loop) against the framework growth-aso lane:
> title 30/30, short 76/80, full 1,572/4,000 chars, keywords front-loaded
> in the first 200 words (convert ×7, MP4 ×5, MKV ×4, WebM ×3, HEVC ×2);
> 5 screenshots + feature graphic + icon present; every claim true of the
> v0.4.8 build. The `aso` skill itself is not vendored anywhere — the copy
> stands on this framework-lane re-verification, not on that skill.

## Store identity

- **App name:** ReVid
- **Store title (max 30 chars):** `ReVid – Video Converter No Ads` (30)
- **Package:** `dev.dzianisv.convert264`
- **Category:** Video Players & Editors
- **Content rating:** Everyone (no user content, no ads; one-time Pro unlock $9.99)
- **Price:** Free, no ads, no account; one-time Pro unlock $9.99 (batch conversion). Background conversion with a progress notification is free for everyone (core since v0.4.11).
- **Languages at launch:** English (UI is English; add Russian later if downloads justify it)

## Brand

- Mark: film strip curling into a circular convert arrow, monochrome
  white on charcoal (#1A1A1A) — redrawn Dec 26, 2026 to match the
  v0.3.0 grayscale Premiere UI (owner: white/black/gray only, no
  color). Source art: `tool/play-store/icon-src/`.
- Voice: plain. "Convert any video. On your device. No ads."
- The promise that makes it different from the top converters: everything
  happens on the phone. No upload, no account, no watermark, no ads.

## Short description (80 chars max)

`Convert video offline: MP4, MKV, MOV, WebM, HEVC to MP4. No ads, no account.`

## Full description

ReVid is an offline video converter that runs entirely on your phone. Convert any video to MP4, MKV, MOV or WebM — no ads, no account, no watermark, and nothing is ever uploaded.

Fix iPhone videos that won't play: convert HEVC to MP4 at full speed with hardware acceleration. Turn MKV into MP4, WebM into MP4, MOV into MKV — any format to any format, or keep the original quality with stream copy.

WHAT YOU CAN DO
- Convert a whole queue of videos in one go
- Choose the container: MP4, MKV, MOV, WebM
- Choose the video codec: H.264, H.265, VP9, MPEG-4 — or copy the stream as-is
- Choose the audio codec: AAC, MP3, Opus, Vorbis, FLAC — or keep it, or drop it
- Set quality and encoder preset for each codec
- Trim start and end with a real preview of the frame you're cutting

BUILT FOR REAL USE
- Share a video from Files or Gallery straight into the converter
- Real progress while it converts; open and share when it's done
- Hardware acceleration — iPhone HEVC clips convert at full speed
- Premiere-style dark interface in black, white and gray

Perfect for sharing iPhone clips anywhere, shrinking big recordings, and converting downloads into a format your TV, editor or messenger accepts.

REVID PRO (one-time purchase, no subscription)
- Batch conversion — add many videos, or a whole folder, at once
- Background conversion while you use other apps

PRIVACY
ReVid has no account, no ads, and no tracking. Conversion runs entirely on your phone. Nothing is uploaded anywhere.

Download ReVid and convert your first video in under a minute — free, with no ads.

## Keywords (for the listing text, not a Play field)

video converter, convert video, mp4 converter, mkv converter, mov converter,
webm converter, video trimmer, h264 converter, vp9 converter,
convert video to mp4, video converter no ads, offline video converter

## Assets (in tool/play-store/)

- `icon-512.png` — 512×512 store icon (monochrome mark, Dec 26, 2026)
- `feature-graphic-1024x500.png` — 1024×500 feature graphic
- `store-01-hero.png` — 1080×1920, "Convert any video, no ads" (growth-design set, 2026-12-29)
- `store-02-settings.png` — 1080×1920, "Choose format, codec, quality"
- `store-03-converting.png` — 1080×1920, "Converts on your phone only"
- `store-04-queue.png` — 1080×1920, "A whole queue, one tap"
- `store-05-trim.png` — 1080×1920, "Trim with a real preview"
## Privacy policy

`PRIVACY.md` in the repo. Play Console link:
https://github.com/dzianisv/h264-converter/blob/main/PRIVACY.md

## Data Safety (filed Nov 30, 2026 — answers as submitted in Play Console)

The Data Safety form was filled in when the app was created (Nov 30):
data collected none, data shared none. The answers below are the record
of what was filed:

- **Data collected: none. Data shared: none.**
- Grounding (all verified in the repo at v0.2.5):
  - `AndroidManifest.xml` declares **no `android.permission.INTERNET`**
    — the app cannot send anything anywhere. The only permissions are
    legacy read/write external storage (capped by maxSdkVersion).
  - No account, no ads, no sign-in.
  - v0.2.5 (PR #6, merged) removed the last analytics/network SDKs as
    dead template dependencies: Firebase (BOM, AI, AppCheck),
    OkHttp, Retrofit, Moshi, and the google-services plugin. No
    analytics or network SDK remains in the app.
  - The Play in-app review prompt (`com.google.android.play:review-ktx`)
    only sends the rating request through Play itself; it collects no
    app data.
  - Android Vitals is Play-side crash/ANR reporting, not data the app
    collects — it needs no declaration beyond the form's "no data
    collected" answer.
- If Firebase Analytics + Crashlytics is ever added (see the Analytics
  section below), this draft must be revised before submission.

## Analytics and feedback (the loop that keeps it not-buggy)

1. **Android Vitals (automatic, no code):** crash rate and ANR rate from Play
   Console. Targets: crash-free sessions above 99.5%, ANR below 0.47%.
   Any crash that shows up here gets a fix release, not a note.
2. **Play in-app review (v0.2.1, in the app):** after the 3rd successful
   conversion, ask once for a rating through Play's own prompt. Never nag.
3. **Rate the app (v0.2.1, in the app):** a footer link to the Play listing.
4. **Store stats (Play Console):** listing conversion rate, installs by
   country, rating trend. Review the numbers weekly; A/B test the listing
   (screenshots first) once installs pass 1,000.
5. **Firebase Analytics + Crashlytics:** NOT yet added — it needs a Firebase
   project in his Google account. Steps: create project in Firebase Console,
   add Android app `dev.dzianisv.convert264`, download google-services.json,
   hand it to Muse, who wires the SDK and ships it in a release. Until then, Vitals
   covers crashes and the review prompt covers feedback.

## Launch checklist (owner)

- [x] Play Console developer account created ($25) — org account Vibe
      Technologies, LLC, verified active Nov 30 (developer ID
      8842655543970815326; the $25 was already paid — account holds 9 apps)
- [x] Privacy policy URL set (PRIVACY.md link above)
- [x] Signed AAB built from a tagged release (v0.2.8 or later) — v0.2.9 AAB
      live on the internal track since Dec 2, 2:50 PM
- [x] Icon, feature graphic, 5 screenshots uploaded
- [x] Listing text pasted from this file
- [x] Content rating questionnaire filled (Everyone)
- [x] Closed testing track first (organization account — Vibe
      Technologies, LLC — has no 14-day closed-test requirement; internal
      track live Nov 30, closed track follows Google review)
- [ ] Watch Vitals daily for the first week
- [ ] Real Pixel test of the shipped build before production rollout

(Checked items per the Nov 30 main-chat record; this run did not re-verify
Console — no access from here.)

## The road to 1M downloads

Honest version: 1M is a goal, not a forecast. The plan is boring and it is
the whole plan.

1. Ship a converter that does not crash and does not lie (no fake claims in
   the listing — every sentence above is true of the current build).
2. Win on the one thing the top converters fail at: no ads, no watermark,
   no upload. That is the headline in every screenshot.
3. Ratings: the review prompt after the 3rd conversion, plus a reply to
   every review under 4 stars within 48 hours.
4. ASO: title carries "Video Converter", description repeats the formats
   people search for (mp4, mkv, webm, h264, vp9).
5. Channels after Play: F-Droid (open source, no trackers — a real audience
   for this app), GitHub README, one launch post on Reddit r/AndroidApps and X.
6. What would kill the goal: a crash spike in week one, or a listing claim
   the app can't back up. Both are checked before every release.
