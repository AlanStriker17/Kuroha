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

# Get the application ID from the APK manifest.
PKG=$(apkanalyzer manifest application-id "$APK" | tail -n 1 | tr -d '\r')

echo "==> Package: $PKG"
echo "==> APK: $APK"
echo "==> Monitoring for ${SECONDS_LIMIT}s"

# Part 3: print manifest application class and verify Hilt dex package.
echo "==> Part 3: manifest application class and Hilt dex check"
APP_CLASS=$(python3 - "$APK" <<'PY' || true
import subprocess
import sys
import xml.etree.ElementTree as ET

try:
    manifest = subprocess.run(
        ["apkanalyzer", "manifest", "print", sys.argv[1]],
        check=True,
        capture_output=True,
        text=True,
    ).stdout
    root = ET.fromstring(manifest)
    android = "{http://schemas.android.com/apk/res/android}"
    package = root.get("package", "")
    application = root.find("application")
    name = application.get(f"{android}name", "") if application is not None else ""
    if not name:
        print("")
    elif name.startswith("."):
        print(package + name)
    else:
        print(name)
except Exception as exc:
    print(f"manifest parse error: {exc}", file=sys.stderr)
    print("")
PY
)
APP_CLASS=$(printf '%s' "$APP_CLASS" | tr -d '\r')
echo "==> Manifest application class: ${APP_CLASS:-<not found>}"

HILT_CLASS=""
HILT_FQN=""
HILT_MATCH=""
if [[ -n "$APP_CLASS" ]]; then
    APP_PACKAGE="${APP_CLASS%.*}"
    SIMPLE_CLASS="${APP_CLASS##*.}"
    HILT_CLASS="Hilt_${SIMPLE_CLASS}"
    HILT_FQN="${APP_PACKAGE}.${HILT_CLASS}"
fi

DEX_PACKAGES=$(apkanalyzer dex packages --defined-only "$APK" 2>/dev/null | tr -d '\r' || true)
if [[ -n "$HILT_FQN" ]]; then
    HILT_MATCH=$(printf '%s\n' "$DEX_PACKAGES" | awk -v expected="$HILT_FQN" '$1 == "C" && $NF == expected { print; exit }')
fi
if [[ -n "$HILT_MATCH" ]]; then
    HILT_RESULT="PASS"
else
    HILT_RESULT="WARN"
fi

echo "==> Expected Hilt dex class: ${HILT_FQN:-<unknown>}"
echo "==> Hilt dex class: ${HILT_MATCH:-<none>}"
echo "==> Hilt check: $HILT_RESULT"
if [[ "$HILT_RESULT" != "PASS" ]]; then
    echo "==> WARNING: Hilt check failed ($HILT_FQN not found in dex); continuing (informational only)"
fi

# Force-stop and uninstall, then install fresh.
adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
adb uninstall "$PKG" >/dev/null 2>&1 || true
if ! adb install -g -t "$APK" >/dev/null 2>&1; then
    adb install -g "$APK"
fi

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
PERM_CONTROLLER=0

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
    if echo "$FOCUS" | grep -qi "com.google.android.permissioncontroller"; then
        PERM_CONTROLLER=1
    elif echo "$FOCUS" | grep -qi "$PKG"; then
        PERM_CONTROLLER=0
    else
        FAIL_REASON="target package not in focused window"
        FAIL_TIME="$i"
        break
    fi
done

if [[ "$PERM_CONTROLLER" == "1" ]] && [[ -z "$FAIL_REASON" ]]; then
    FAIL_REASON="stuck on permission controller"
fi

# Stop background logcat.
kill "$LOGCAT_PID" 2>/dev/null || true

# Collect post-mortem artifacts.
adb shell dumpsys activity top > "$OUT_DIR/screen-top.txt" 2>/dev/null || true
adb logcat -b crash -d > "$OUT_DIR/logcat-crash.txt" 2>/dev/null || true
adb logcat -b events -d | grep -E "am_crash|am_anr|am_proc_died" > "$OUT_DIR/events.txt" 2>/dev/null || true
adb logcat -d | grep -iE "AndroidRuntime|FATAL|ANR|Hilt|Caused by" > "$OUT_DIR/errors.txt" 2>/dev/null || true

# Fail if logcat or events contain FATAL EXCEPTION, am_crash, or am_proc_died.
if [[ -z "$FAIL_REASON" ]]; then
    if grep "$OUT_DIR/events.txt" -e "$PKG" 2>/dev/null | grep -qE "am_crash|am_proc_died"; then
        FAIL_REASON="am_crash / am_proc_died detected for $PKG"
    fi
    if grep -q "FATAL EXCEPTION" "$OUT_DIR/logcat-all.txt" 2>/dev/null; then
        if awk '/FATAL EXCEPTION/{f=1} f&&/Process: '"$PKG"'/{print; exit}' "$OUT_DIR/logcat-all.txt" | grep -q .; then
            FAIL_REASON="FATAL EXCEPTION detected for $PKG"
        fi
    fi
fi
# Try to pull any crash files the debug logger may have written.
adb pull /sdcard/Download/Kuroha "$OUT_DIR/app-crash" 2>/dev/null || true

# Write summary.
{
    echo "package=$PKG"
    echo "app_class=${APP_CLASS:-<not found>}"
    echo "hilt_class=${HILT_CLASS:-<not found>}"
    echo "hilt_fqn=${HILT_FQN:-<unknown>}"
    echo "hilt_dex=${HILT_MATCH:-<none>}"
    echo "hilt_result=$HILT_RESULT"
    echo "duration_limit=${SECONDS_LIMIT}s"
    if [[ -n "$FAIL_REASON" ]]; then
        echo "result=FAIL"
        if [[ -n "${FAIL_TIME:-}" ]]; then
            echo "fail_time=${FAIL_TIME}s"
        else
            echo "fail_time="
        fi
        echo "fail_reason=$FAIL_REASON"
    else
        echo "result=PASS"
        echo "fail_time="
        echo "fail_reason="
    fi
} > "$OUT_DIR/summary.txt"

echo "==> Summary:"
cat "$OUT_DIR/summary.txt"

if [[ -n "$FAIL_REASON" ]]; then
    echo "==> FAIL at ${FAIL_TIME}s: $FAIL_REASON"
    CRASH_FILE="$OUT_DIR/logcat-crash.txt"
    if [[ ! -s "$CRASH_FILE" ]]; then
        CRASH_FILE="$OUT_DIR/errors.txt"
    fi
    if [[ -s "$CRASH_FILE" ]]; then
        FIRST_EXCEPTION=$(grep -m1 -E 'FATAL EXCEPTION|Exception' "$CRASH_FILE" || true)
        CAUSED_BY=$(grep -E 'Caused by:' "$CRASH_FILE" || true)
        echo "==> First exception: ${FIRST_EXCEPTION:-<not found>}"
        if [[ -n "$CAUSED_BY" ]]; then
            echo "==> Caused by lines:"
            printf '%s\n' "$CAUSED_BY"
        else
            echo "==> Caused by lines: <none>"
        fi
    fi
    echo "==> logcat-crash.txt:"
    cat "$OUT_DIR/logcat-crash.txt" 2>/dev/null || true
    echo "==> Top 120 lines of errors.txt:"
    head -n 120 "$OUT_DIR/errors.txt" 2>/dev/null || true
    exit 1
else
    echo "==> PASS: app stayed alive for ${SECONDS_LIMIT}s"
    exit 0
fi
