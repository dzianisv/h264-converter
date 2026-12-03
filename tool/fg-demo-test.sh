#!/usr/bin/env bash
# ReVid foreground-service demo video (WL-52, Play Console
# declaration: FOREGROUND_SERVICE_DATA_SYNC, "Media transcoding").
# Re-shoots the WL-51 clip via the Files-app share flow (founder
# request Dec 3, 2026): Files (dark theme) -> long-press the sample
# clip -> Share -> "Convert to H.264" -> Play -> background the app
# -> conversion continues with the foreground-service notification
# in the shade. Runs ONLY ForegroundServiceShareDemoTest
# (app/src/androidTest/.../ForegroundServiceShareDemoTest.kt) on the
# emulator, screen-records the whole run, then trims the recording
# to the FGDEMO window the test prints (window_start_ms /
# window_end_ms, ~2s padding each side).
#
# Evidence lands in tool/fg-demo/:
#   - fg-service-demo.mp4 — the trimmed demo clip (the artifact)
#   - fg-demo.log — this script's log
#   - the JUnit XML for the demo class + the FGDEMO lines from it
#   - fg-demo-concat.mp4 — the full untrimmed recording
#   - in-test screenshots (best effort) under screenshots/
# Afterwards the workflow uploads tool/fg-demo/ as an artifact
# (retention 30 days). The clip is NOT published anywhere.
#
# Run ONLY via the fg-service-demo workflow (workflow_dispatch) —
# never inside the full smoke: the demo test forces Pro on via a
# persisted pro_unlocked pref, which would leak into ProUpsellTest.
set -u

# adb: use the SAME binary the runner uses, with the explicit serial.
# (Same pattern as tool/smoke-test.sh — bare `adb` from PATH can be
# a different binary and fails when more than one device is visible.)
ADB_BIN=""
for _cand in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}"; do
  if [ -n "$_cand" ] && [ -x "$_cand/platform-tools/adb" ]; then ADB_BIN="$_cand/platform-tools/adb"; break; fi
done
ADB_BIN="${ADB_BIN:-adb}"
ANDROID_SERIAL="${ANDROID_SERIAL:-emulator-5554}"
adb() { "$ADB_BIN" -s "$ANDROID_SERIAL" "$@"; }

# run_timeout SECS CMD... — portable timeout(1). macOS ships NO
# `timeout` binary (see tool/smoke-test.sh). Runs CMD in
# background, kills it after SECS, exit 124 on timeout.
run_timeout() {
  local secs="$1"; shift
  "$@" &
  local pid=$!
  local i
  for i in $(seq 1 $((secs * 2))); do
    if ! kill -0 "$pid" 2>/dev/null; then wait "$pid"; return $?; fi
    sleep 0.5
  done
  kill "$pid" 2>/dev/null
  wait "$pid" 2>/dev/null
  return 124
}

OUT="tool/fg-demo"
mkdir -p "$OUT"
LOG="$OUT/fg-demo.log"
: > "$LOG"

say() { echo "[fg-demo] $*" | tee -a "$LOG"; }
say "run id: ${GITHUB_RUN_ID:-local}-$(date +%Y%m%d-%H%M%S)"

adb wait-for-device
say "adb binary: $ADB_BIN (serial $ANDROID_SERIAL)"
say "adb devices:"
adb devices 2>&1 | tee -a "$LOG"
say "device ready: $(adb shell getprop ro.build.model | tr -d '\r') / $(adb shell getprop ro.build.version.release | tr -d '\r')"
say "waiting for boot_completed"
adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'
# The runner reports boot completed while the device is still
# unresponsive often enough that Gradle then fails with
# "Skipping device 'emulator-5554': Unknown API Level" — do not
# start the build until the API level is actually queryable.
say "waiting for device properties to become queryable (API level)"
API=""
for i in $(seq 1 36); do
  API=$(run_timeout 20 "$ADB_BIN" -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk 2>"$OUT/adb-err.txt" | tr -d '\r')
  if [ "$API" = "35" ]; then
    say "device API level: $API"
    break
  fi
  if [ -s "$OUT/adb-err.txt" ]; then
    { echo "[fg-demo] getprop stderr (attempt $i):"; cat "$OUT/adb-err.txt"; } | tee -a "$LOG"
  fi
  if [ "$i" = "1" ]; then
    say "adb devices on first empty query:"
    adb devices 2>&1 | tee -a "$LOG"
  fi
  sleep 5
done
if [ "$API" != "35" ]; then
  say "device never became queryable (last API level='$API') — emulator infra failure, retry the run"
  exit 2
fi
# boot_completed + a queryable API level is NOT enough: on some
# runs the system server is still coming up and the package/activity
# services are not registered yet, so the test APK install then
# fails with "cmd: Can't find service: package". Do not start
# Gradle until both services answer (same pattern as smoke-test.sh).
say "waiting for package + activity services to be registered"
SERVICES_OK=""
for i in $(seq 1 36); do
  PKG=$(adb shell service check package 2>"$OUT/adb-err.txt" | tr -d '\r')
  ACT=$(adb shell service check activity 2>>"$OUT/adb-err.txt" | tr -d '\r')
  if echo "$PKG" | grep -q "found" && echo "$ACT" | grep -q "found"; then
    SERVICES_OK=1
    say "package + activity services ready ($PKG / $ACT)"
    break
  fi
  if [ -s "$OUT/adb-err.txt" ]; then
    { echo "[fg-demo] service-check stderr (attempt $i):"; cat "$OUT/adb-err.txt"; } | tee -a "$LOG"
  fi
  sleep 5
done
if [ -z "$SERVICES_OK" ]; then
  say "package/activity services never became available — emulator infra failure, retry the run"
  exit 2
fi
say "boot completed; letting the system settle (first-boot dexopt, ANRs)"
sleep 90
# Digital Wellbeing ANRs on first boot; absent on AOSP images —
# the error below is harmless there.
adb shell pm disable-user --user 0 com.google.android.apps.wellbeing 2>&1 | tee -a "$LOG" || true
# The Settings app ANRs on slow first boots; force-stop it so no
# dialog blocks the app from drawing.
adb shell am force-stop com.android.settings 2>&1 | tee -a "$LOG" || true

# --- Screen recording (best effort; never fails the run) ---
# screenrecord caps a single recording at 180s, so restart it in
# 170s chunks for the whole (long) test. Killed when the test
# finishes. RECORD_START_EPOCH is the wall-clock anchor the FGDEMO
# window markers (epoch millis) are measured against.
RECORD_START_EPOCH=$(date +%s)
say "recording start epoch: $RECORD_START_EPOCH"
RECORD_PID=""
if adb shell ls /system/bin/screenrecord >/dev/null 2>&1; then
  (
    n=1
    while true; do
      echo "[fg-demo] screenrecord chunk $n starting (720x1280)" >> "$OUT/screenrecord.log"
      # Fixed 720x1280 on every chunk: the default 1080x2400 encoder
      # failed to configure (run 47031339231 chunk 1: err=-38) and its
      # internal 720x1280 retry produced the only usable chunk, while
      # chunk 2 recorded at 1080x2400 — a mixed-resolution concat.
      adb shell screenrecord --size 720x1280 --time-limit 170 "/data/local/tmp/fg-demo-video-$n.mp4" >> "$OUT/screenrecord.log" 2>&1
      rc=$?
      echo "[fg-demo] screenrecord chunk $n exited rc=$rc" >> "$OUT/screenrecord.log"
      if [ "$rc" != "0" ]; then
        # A chunk that exits at once (codec configure failure —
        # run 47027060536: AVC configure err=-38 at 1080x2400 and
        # at the 720x1280 retry) must NOT end the recording: the old
        # `|| break` left exactly one 0-byte file and no further
        # chunks. One retry at 640x360, then move on to the next
        # chunk number so a broken encoder cannot stall the loop.
        sleep 5
        echo "[fg-demo] screenrecord chunk $n retry at 640x360" >> "$OUT/screenrecord.log"
        adb shell screenrecord --size 640x360 --time-limit 170 "/data/local/tmp/fg-demo-video-$n.mp4" >> "$OUT/screenrecord.log" 2>&1
        echo "[fg-demo] screenrecord chunk $n retry exited rc=$?" >> "$OUT/screenrecord.log"
        sleep 5
      fi
      n=$((n + 1))
    done
  ) &
  RECORD_PID=$!
  say "screen recording started (background pid $RECORD_PID)"
else
  say "screenrecord not available on this emulator — video evidence skipped"
fi
stop_recording() {
  if [ -n "$RECORD_PID" ]; then
    kill "$RECORD_PID" 2>/dev/null || true
    # SIGINT, not SIGTERM: screenrecord finalizes the mp4 on SIGINT
    # and writes the moov atom — a SIGTERM kill leaves a moov-less
    # file (runs 47024211065: 42KB, 47027060536: 0 bytes — both
    # "moov atom not found" under ffprobe).
    sleep 3
    adb shell pkill -INT screenrecord 2>/dev/null || true
    sleep 2
  fi
}

say "running foreground-service demo test only"
gradle connectedPlayDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.ForegroundServiceShareDemoTest --no-daemon 2>&1 | tee -a "$LOG"
RC=${PIPESTATUS[0]}
say "connectedPlayDebugAndroidTest exit code: $RC"

# Infra flake: the emulator sometimes goes unresponsive during
# the (multi-minute) build, and Gradle then fails at install time
# with "Skipping device 'emulator-5554': Unknown API Level" /
# "No compatible devices connected" / "Cannot install split APKs
# with API level < 21" — 0 tests ran, nothing about the app was
# exercised. Retry once after the device answers again instead of
# failing the run on it. The recording loop keeps running across
# the retry, so the clip still covers the whole run.
if [ "$RC" != "0" ] && grep -q -E "Unknown API Level|No compatible devices|Cannot install split APKs|Failed to install split APK" "$LOG"; then
  say "infra flake detected (device unresponsive at install time) — retrying once"
  API=""
  for i in $(seq 1 36); do
    API=$(run_timeout 20 "$ADB_BIN" -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk 2>"$OUT/adb-err.txt" | tr -d '\r')
    if [ "$API" = "35" ]; then
      say "device API level queryable again: $API"
      break
    fi
    if [ -s "$OUT/adb-err.txt" ]; then
      { echo "[fg-demo] getprop stderr on retry (attempt $i):"; cat "$OUT/adb-err.txt"; } | tee -a "$LOG"
    fi
    sleep 5
  done
  if [ "$API" = "35" ]; then
    gradle connectedPlayDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.ForegroundServiceShareDemoTest --no-daemon 2>&1 | tee -a "$LOG"
    RC=${PIPESTATUS[0]}
    say "retry connectedPlayDebugAndroidTest exit code: $RC"
  else
    say "device never became queryable again — emulator infra failure, retry the run"
  fi
fi

stop_recording

# --- Pull screen-recorded video chunks (written to /data/local/tmp:
# screenrecord cannot open files under /sdcard on API 35 —
# "Permission denied" — but /data/local/tmp is shell-writable) ---
adb shell ls /data/local/tmp/fg-demo-video-*.mp4 2>/dev/null | tr -d '\r' | while read -r f; do
  adb pull "$f" "$OUT/" 2>&1 | tee -a "$LOG" || true
done
ls -l "$OUT"/fg-demo-video-*.mp4 2>/dev/null | tee -a "$LOG" || say "no video chunks pulled"

# --- Pull in-test screenshots (public Pictures dir — see ScreenshotHelper.kt) ---
adb pull /sdcard/Pictures/ReVid-shots "$OUT/screenshots" 2>&1 | tee -a "$LOG" || say "no in-test screenshots pulled"

# --- Pull the JUnit XML for the demo class (the FGDEMO markers live in its system-out) ---
# Find by CONTENT, not by filename: AGP names connected-test XML
# files by device ("TEST-test(AVD)-15-...xml"), never by test class,
# so the old `*ForegroundServiceDemoTest*.xml` pattern matched
# nothing (run 47031339231: FGDEMO markers lost, 364s untrimmed
# fallback clip). Copy every *.xml under app/build that mentions
# FGDEMO; fall back to all XML under the androidTest-results dirs.
mkdir -p "$OUT/test-results"
FOUND_XML=""
# Null-delimited: AGP device dirs contain spaces ("test(AVD) - 15").
find app/build -name "*.xml" \( -path "*androidTest*" -o -path "*test-results*" \) -print0 2>/dev/null | while IFS= read -r -d '' xml; do
  if grep -q "FGDEMO" "$xml" 2>/dev/null; then
    cp "$xml" "$OUT/test-results/" 2>&1 | tee -a "$LOG" || true
    echo 1 >> "$OUT/.found-xml"
  fi
done
[ -f "$OUT/.found-xml" ] && FOUND_XML=1
rm -f "$OUT/.found-xml"
if [ -z "$FOUND_XML" ]; then
  say "no XML mentioning FGDEMO under app/build — copying all androidTest-results XML as fallback"
  find app/build -name "*.xml" -path "*androidTest*" -print0 2>/dev/null | while IFS= read -r -d '' f; do
    cp "$f" "$OUT/test-results/" 2>&1 | tee -a "$LOG" || true
  done
fi
ls -l "$OUT/test-results/" 2>/dev/null | tee -a "$LOG" || say "no JUnit XML found for the demo class"
if ls "$OUT/test-results/"*.xml >/dev/null 2>&1; then
  grep -h -o "FGDEMO[^<]*" "$OUT/test-results/"*.xml 2>/dev/null | tee -a "$LOG" || say "no FGDEMO lines in the JUnit XML"
else
  say "no JUnit XML found for the demo class under app/build — FGDEMO markers lost"
fi

# --- Second evidence channel: logcat (the FGDEMO println lines land
# here too, so a future AGP path change cannot lose them again) ---
adb logcat -d > "$OUT/logcat.txt" 2>>"$LOG" || say "logcat dump failed"
grep -a "FGDEMO\|ConversionService\|Foreground service" "$OUT/logcat.txt" 2>/dev/null | tee -a "$LOG" | head -100 || say "no FGDEMO lines in logcat"

# --- Merged-manifest check: does the built APK actually carry
# foregroundServiceType on ConversionService? (Run 47038118116
# logged "Foreground service start ... does not have any types"
# although the source manifest declares dataSync and the shipped
# v0.2.9 APK's manifest carries 0x00000001 — this proves it for
# the exact debug build the test just ran, from the build's own
# merged manifest, instead of trusting the source file.) ---
say "merged manifest foregroundServiceType on ConversionService:"
MANIFEST_FGSTYPE=$(find app/build/intermediates -name "AndroidManifest.xml" -path "*merged_manifests*" -exec grep -a -h -o 'foregroundServiceType="[^"]*"' {} + 2>/dev/null | sort -u)
if [ -n "$MANIFEST_FGSTYPE" ]; then
  say "merged manifest foregroundServiceType: $MANIFEST_FGSTYPE"
else
  say "no foregroundServiceType in any merged manifest under app/build/intermediates/merged_manifests/ — check the build"
fi

# --- Build the final clip: concat chunks, trim to the FGDEMO window ---
FINAL="$OUT/fg-service-demo.mp4"
CONCAT="$OUT/fg-demo-concat.mp4"
CLIP_OK=""
if ! command -v ffmpeg >/dev/null 2>&1; then
  say "ffmpeg not found — cannot concat/trim the recording; failing loudly (the workflow installs ffmpeg)"
  exit 3
fi
if ! ls "$OUT"/fg-demo-video-*.mp4 >/dev/null 2>&1; then
  say "no video chunks to concat — the demo clip is missing; failing loudly"
  exit 3
fi
: > "$OUT/concat-list.txt"
for chunk in "$OUT"/fg-demo-video-*.mp4; do
  # Bare filenames: ffmpeg resolves concat-list entries relative to
  # the list file's own directory ($OUT), so a $OUT-prefixed path
  # would double to $OUT/$OUT/... and fail to open (run 47024211065).
  # Skip 0-byte chunks: a chunk whose screenrecord never started
  # (codec configure failure) or was killed before finalizing
  # carries no moov atom and makes the whole concat fail.
  if [ ! -s "$chunk" ]; then
    say "skipping empty chunk: $chunk"
    continue
  fi
  echo "file '$(basename "$chunk")'" >> "$OUT/concat-list.txt"
done
if [ ! -s "$OUT/concat-list.txt" ]; then
  say "no non-empty video chunks to concat — the demo clip is missing; failing loudly"
  exit 3
fi
ffmpeg -y -v error -f concat -safe 0 -i "$OUT/concat-list.txt" -c copy "$CONCAT" 2>&1 | tee -a "$LOG"
if [ ! -s "$CONCAT" ]; then
  say "concat failed — no full recording; failing loudly"
  exit 3
fi
say "full recording: $CONCAT"

# Parse the FGDEMO window from logcat FIRST: the test prints the
# markers with println, which lands in logcat — the JUnit XML has
# no system-out at all (run 47038118116: 0 system-out elements, so
# the XML-only parse left every clip the 504s untrimmed fallback
# even though logcat held window_start_ms). XML is the fallback.
WIN_START_MS=$(grep -a -h -o "FGDEMO window_start_ms=[0-9]*" "$OUT/logcat.txt" 2>/dev/null | head -1 | cut -d= -f2)
[ -z "$WIN_START_MS" ] && WIN_START_MS=$(grep -h -o "FGDEMO window_start_ms=[0-9]*" "$OUT/test-results/"*.xml 2>/dev/null | head -1 | cut -d= -f2)
WIN_END_MS=$(grep -a -h -o "FGDEMO window_end_ms=[0-9]*" "$OUT/logcat.txt" 2>/dev/null | head -1 | cut -d= -f2)
[ -z "$WIN_END_MS" ] && WIN_END_MS=$(grep -h -o "FGDEMO window_end_ms=[0-9]*" "$OUT/test-results/"*.xml 2>/dev/null | head -1 | cut -d= -f2)
if [ -n "$WIN_START_MS" ] && [ -n "$WIN_END_MS" ] && [ "$WIN_END_MS" -gt "$WIN_START_MS" ]; then
  # Offsets from the recording start, ~2s padding each side.
  START_OFF=$(( WIN_START_MS / 1000 - RECORD_START_EPOCH - 2 ))
  [ "$START_OFF" -lt 0 ] && START_OFF=0
  DUR=$(( (WIN_END_MS - WIN_START_MS) / 1000 + 4 ))
  say "FGDEMO window: start_ms=$WIN_START_MS end_ms=$WIN_END_MS -> trim -ss $START_OFF -t $DUR"
  ffmpeg -y -v error -ss "$START_OFF" -i "$CONCAT" -t "$DUR" -c copy "$FINAL" 2>&1 | tee -a "$LOG"
else
  say "FGDEMO window markers missing from logcat and the JUnit XML (start='$WIN_START_MS' end='$WIN_END_MS') — falling back to the full concatenated clip"
  cp "$CONCAT" "$FINAL"
fi

if [ ! -s "$FINAL" ]; then
  say "final clip missing ($FINAL) — failing loudly"
  exit 3
fi
CLIP_DUR=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$FINAL" 2>/dev/null || echo "")
say "final clip: $FINAL duration=${CLIP_DUR}s"
if [ -z "$CLIP_DUR" ]; then
  say "ffprobe could not read the final clip — failing loudly"
  exit 3
fi
# Duration <10s means the window trim caught almost nothing (or
# the recording is a stub) — not a usable demo clip.
CLIP_OK=$(awk -v d="$CLIP_DUR" 'BEGIN { print (d >= 10) ? 1 : 0 }')
if [ "$CLIP_OK" != "1" ]; then
  say "final clip too short (${CLIP_DUR}s < 10s) — failing loudly"
  exit 3
fi
say "demo clip ready: $FINAL (${CLIP_DUR}s)"

exit $RC
