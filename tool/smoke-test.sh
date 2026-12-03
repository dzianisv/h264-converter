#!/usr/bin/env bash
# ReVid emulator smoke test (run inside android-emulator-runner).
# Runs the in-process Compose instrumented tests
# (app/src/androidTest/.../ReVidSmokeTest.kt +
#  ShareIntentSmokeTest.kt + FfmpegSpikeTest.kt) via
# connectedPlayDebugAndroidTest — no uiautomator dumps, no adb UI
# driving, which proved unreliable on the slow GitHub Actions
# emulator (System UI ANRs, empty dumps for minutes at a time).
#
# Evidence: everything lands in tool/smoke-screenshots/<run-id>/
# (run-id is unique per run, so nothing is ever overwritten):
#   - in-test screenshots (launch / queue / settings / detail /
#     converting / done / share-intent) pulled from the device MediaStore Pictures dir
#   - screen-recorded video chunks of the whole run (best effort)
#   - every output file (_vp9.mkv in v0.2.0), ffprobed
#   - smoke.log + the SMOKE lines from the JUnit XML
# Afterwards the workflow uploads tool/smoke-screenshots/ as an
# artifact (retention 30 days).
set -u

# adb: use the SAME binary the runner uses, with the explicit serial.
# Bare `adb` from PATH can be a different binary (its server kills and
# restarts the runner's server on version mismatch) and with no -s it
# fails outright when more than one device is visible. Run 46518500349
# proved the gap: the emulator booted in 432s and the runner's
# `adb -s emulator-5554` worked, while the script's bare adb returned
# empty for 3 min — and every diagnostic query discarded stderr
# (2>/dev/null), so the failure mode was unrecorded. ANDROID_SERIAL
# overrides the serial (the workflow sets emulator-port 5554).
ADB_BIN=""
for _cand in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}"; do
  if [ -n "$_cand" ] && [ -x "$_cand/platform-tools/adb" ]; then ADB_BIN="$_cand/platform-tools/adb"; break; fi
done
ADB_BIN="${ADB_BIN:-adb}"
ANDROID_SERIAL="${ANDROID_SERIAL:-emulator-5554}"
adb() { "$ADB_BIN" -s "$ANDROID_SERIAL" "$@"; }

# run_timeout SECS CMD... — portable timeout(1). macOS ships NO `timeout`
# binary: run 46523573641 failed all 36 API-level queries with
# "timeout: command not found" while the device was fine (adb devices
# showed emulator-5554, boot completed in 315s). GNU timeout exists on
# Linux, so the loop worked there and the gap only showed on macOS.
# Runs CMD in background, kills it after SECS, exit 124 on timeout.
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

RUN_ID="${GITHUB_RUN_ID:-local}-$(date +%Y%m%d-%H%M%S)"
OUT="tool/smoke-screenshots/$RUN_ID"
mkdir -p "$OUT"
LOG="$OUT/smoke.log"
: > "$LOG"

say() { echo "[smoke] $*" | tee -a "$LOG"; }
say "run id: $RUN_ID"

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
  # Never discard adb stderr again (run 46518500349: 36 empty queries,
  # cause unrecorded). Log it, and the device list on the first miss.
  if [ -s "$OUT/adb-err.txt" ]; then
    { echo "[smoke] getprop stderr (attempt $i):"; cat "$OUT/adb-err.txt"; } | tee -a "$LOG"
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
# fails with "cmd: Can't find service: package" (killed the
# v0.2.0 spike run 42884094684 — the build had succeeded and 0
# tests ran). Do not start Gradle until both services answer.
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
    { echo "[smoke] service-check stderr (attempt $i):"; cat "$OUT/adb-err.txt"; } | tee -a "$LOG"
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
# chunks for the whole (long) test. Killed when the test finishes.
RECORD_PID=""
if adb shell ls /system/bin/screenrecord >/dev/null 2>&1; then
  (
    n=1
    while true; do
      # Log failures instead of discarding them: on some emulator
      # images screenrecord exits immediately (no encoder), and the
      # loop then breaks with no video and no explanation.
      adb shell screenrecord --time-limit 170 "/data/local/tmp/smoke-video-$n.mp4" >> "$OUT/screenrecord.log" 2>&1 || break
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
    # A chunk may still be recording; give it a moment, then stop it.
    sleep 3
    adb shell pkill screenrecord 2>/dev/null || true
    sleep 2
  fi
}

say "running instrumented smoke tests"
# WL-51: exclude the @DemoOnly foreground-service demo test — it
# forces Pro on via a persisted pro_unlocked pref and backgrounds
# the app, so running it here would leak Pro into ProUpsellTest
# (which expects a free user). The demo runs only via
# tool/fg-demo-test.sh / the fg-service-demo workflow.
gradle connectedPlayDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.notAnnotation=com.example.DemoOnly --no-daemon 2>&1 | tee -a "$LOG"
RC=${PIPESTATUS[0]}
say "connectedPlayDebugAndroidTest exit code: $RC"

# Infra flake: the emulator sometimes goes unresponsive during
# the (multi-minute) build, and Gradle then fails at install time
# with "Skipping device 'emulator-5554': Unknown API Level" /
# "No compatible devices connected" / "Cannot install split APKs
# with API level < 21" (ddmlib loses the device's API level when
# it cannot query it) — 0 tests ran, nothing about the app was
# exercised (killed runs 42920684814 and 42923401415). Retry once
# after the device answers again instead of failing the run on
# it. The tests are idempotent (outputs never overwrite), so a
# retry is safe.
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
      { echo "[smoke] getprop stderr on retry (attempt $i):"; cat "$OUT/adb-err.txt"; } | tee -a "$LOG"
    fi
    sleep 5
  done
  if [ "$API" = "35" ]; then
    # WL-51: same @DemoOnly exclusion as the initial run above.
    gradle connectedPlayDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.notAnnotation=com.example.DemoOnly --no-daemon 2>&1 | tee -a "$LOG"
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
adb shell ls /data/local/tmp/smoke-video-*.mp4 2>/dev/null | tr -d '\r' | while read -r f; do
  adb pull "$f" "$OUT/" 2>&1 | tee -a "$LOG" || true
done
ls -l "$OUT"/smoke-video-*.mp4 2>/dev/null | tee -a "$LOG" || say "no video chunks pulled"

# --- Pull in-test screenshots (public Pictures dir — see ScreenshotHelper.kt) ---
adb pull /sdcard/Pictures/ReVid-shots "$OUT/screenshots" 2>&1 | tee -a "$LOG" || say "no in-test screenshots pulled"
find "$OUT/screenshots" -name "*.png" 2>/dev/null | tee -a "$LOG" || true

# --- Output-file verification (the real outcome, not just the UI) ---
say "=== output file checks ==="
adb shell ls -l /sdcard/Movies/ReVid/ 2>&1 | tee -a "$LOG"
for OUT_FILE in $(adb shell ls /sdcard/Movies/ReVid/ 2>/dev/null | tr -d '\r' | grep -E '\.(mp4|mkv|mov|webm)$'); do
  say "output file: $OUT_FILE"
  OUT_SIZE=$(adb shell stat -c %s "/sdcard/Movies/ReVid/$OUT_FILE" 2>/dev/null | tr -d '\r')
  say "output size bytes: $OUT_SIZE"
  SAFE_NAME=$(echo "$OUT_FILE" | tr ' ' '_')
  adb pull "/sdcard/Movies/ReVid/$OUT_FILE" "$OUT/$SAFE_NAME" 2>&1 | tee -a "$LOG"
  if command -v ffprobe >/dev/null 2>&1; then
    ffprobe -v error -show_entries format=duration,size -show_entries stream=codec_name,width,height -of default=noprint_wrappers=1 "$OUT/$SAFE_NAME" 2>&1 | tee -a "$LOG"
    OUT_DUR=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$OUT/$SAFE_NAME" 2>/dev/null)
    say "output duration (ffprobe): ${OUT_DUR}s — expected ~5s (sample trimmed to 5s in the smoke test)"
  fi
done

# SMOKE lines the tests printed. println() output lands in the
# JUnit XML system-out on some runs and only in logcat on others —
# grep both so the diagnostics never go missing again.
find app/build/outputs/androidTest-results -name "*.xml" 2>/dev/null | while read -r f; do
  echo "=== $f ===" | tee -a "$LOG"
  grep -o "SMOKE[^<]*" "$f" 2>/dev/null | tee -a "$LOG" || true
done
find app/build/outputs/androidTest-results -name "logcat-*.txt" 2>/dev/null | while read -r f; do
  echo "=== $f (SMOKE lines) ===" | tee -a "$LOG"
  grep -h "SMOKE" "$f" 2>/dev/null | sed 's/^.*SMOKE/SMOKE/' | tee -a "$LOG" || true
done

# Keep a stable pointer to the latest run for humans.
ln -sfn "$RUN_ID" tool/smoke-screenshots/latest

exit $RC
