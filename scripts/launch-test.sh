#!/usr/bin/env bash
# Launch-crash diagnostics test for Kuroha debug builds.
# Usage: bash scripts/launch-test.sh <apk> [seconds, default 30]
#
# Installs the APK, launches via monkey, monitors for crashes/ANRs for the
# given duration, then collects logs and artifacts into out/.
set -euo pipefail

APK="${1:?usage: bash scripts/launch-test.sh <apk> [seconds]}"
SECONDS_LIMIT="${2:-30}"
OUT_DIR="out"

mkdir -p "$OUT_DIR"

echo "==> Package: $APK"
echo "==> Monitoring for ${SECONDS_LIMIT}s"

# Get the application ID from the APK manifest.
PKG=$(apkanalyzer manifest application-id "$APK" | tail -n 1 | tr -d '\r')
echo "==> Package ID: $PKG"

# Part 3: print manifest application class and verify Hilt dex package.
echo "==> Part 3: manifest application class and Hilt dex check"
APP_CLASS=$(apkanalyzer manifest print "$APK" 2>/dev/null | grep -oP '(?<=<application[^>]*android:name=")[^"]*"' | head -n 1 | tr -d '\r' || true)
echo "==> Manifest application class: ${APP_CLASS:-<not found>}"

HILT_CLASS="Hilt_$(basename "$APP_CLASS")"
HILT_PRESENT=""
if [[ -n "$APP_CLASS" ]]; then
    HILT_PRESENT=$(apkanalyzer dex packages "$APK" 2>/dev/null | grep -i "$HILT_CLASS" || true)
fi
echo "==> Expected Hilt dex package: ${HILT_CLASS:-<unknown>}"
echo "==> Hilt dex packages found: ${HILT_PRESENT:-<none>}"

if [[ -z "$HILT_PRESENT" ]]; then
    echo "==> FAIL: Hilt_<ApplicationClass> ($HILT_CLASS) not found in dex packages"
    exit 1
fi


# Install the APK.
adb install -r "$APK"

# Clear logcat and start a full logcat capture in the background.
adb logcat -c
adb logcat -b all -v threadtime > "$OUT_DIR/logcat-all.txt" &
LOGCAT_PID=$!

# Launch the app via monkey (LAUNCHER category, single event).
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true

# Take a screenshot at 5s.
sleep 5
adb exec-out screencap -p > "$OUT_DIR/screen-5s.png" 2>/dev/null || true

FAIL_REASON=""
FAIL_TIME=""

# Monitor each second: app must stay alive, no ANR / "has stopped" / "keeps stopping".
for ((i = 1; i <= SECONDS_LIMIT; i++)); do
    sleep 1

    PID=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' || true)
    if [[ -z "$PID" ]]; then
        FAIL_REASON="process not running (pidof empty)"
        FAIL_TIME="$i"
        break
    fi

    FOCUS=$(adb shell dumpsys window mCurrentFocus 2>/dev/null | tr -d '\r' || true)
    if echo "$FOCUS" | grep -qiE "ANR|has stopped|keeps stopping|AppNotResponding"; then
        FAIL_REASON="ANR or crash dialog in mCurrentFocus"
        FAIL_TIME="$i"
        break
    fi
done

# Stop background logcat.
kill "$LOGCAT_PID" 2>/dev/null || true

# Collect post-mortem artifacts.
adb shell dumpsys activity top > "$OUT_DIR/screen-top.txt" 2>/dev/null || true
adb logcat -b crash -d > "$OUT_DIR/logcat-crash.txt" 2>/dev/null || true
adb logcat -b events -d | grep -E "am_crash|am_anr|am_proc_died" > "$OUT_DIR/events.txt" 2>/dev/null || true
adb logcat -d | grep -iE "AndroidRuntime|FATAL|ANR|Hilt|Caused by" > "$OUT_DIR/errors.txt" 2>/dev/null || true

# Try to pull any crash files the debug logger may have written.
adb pull /sdcard/Download/Kuroha "$OUT_DIR/app-crash" 2>/dev/null || true

# Write summary.
{
    echo "package=$PKG"
    echo "app_class=${APP_CLASS:-<not found>}"
    echo "hilt_class=$HILT_CLASS"
    echo "duration_limit=${SECONDS_LIMIT}s"
    if [[ -n "$FAIL_REASON" ]]; then
        echo "result=FAIL"
        echo "fail_time=${FAIL_TIME}s"
        echo "fail_reason=$FAIL_REASON"
    else
        echo "result=PASS"
        echo "fail_time="
        echo "fail_reason="
    fi
} > "$OUT_DIR/summary.txt"

if [[ -n "$FAIL_REASON" ]]; then
    echo "==> FAIL at ${FAIL_TIME}s: $FAIL_REASON"
    echo "==> logcat-crash.txt:"
    cat "$OUT_DIR/logcat-crash.txt" 2>/dev/null || true
    echo "==> Top 120 lines of errors.txt:"
    head -n 120 "$OUT_DIR/errors.txt" 2>/dev/null || true
    exit 1
else
    echo "==> PASS: app stayed alive for ${SECONDS_LIMIT}s"
    exit 0
fi
