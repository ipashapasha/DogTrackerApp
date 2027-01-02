#!/usr/bin/env bash
# Runs the instrumented tests (app/src/androidTest) on a device or emulator, gentler on memory
# than `./gradlew connectedDebugAndroidTest`:
#   - the Gradle daemon is stopped before the tests start, so the emulator has the Mac's memory;
#   - the APKs are compiled ahead (dexopt), so the app doesn't verify its code while starting;
#   - the tests run in shards, each in a fresh app process, and a shard whose process dies
#     is run once more;
#   - the app isn't uninstalled afterwards, so its data survives.
#
# Usage: scripts/device-tests.sh [-s SERIAL] [-n SHARDS] [-c CLASS[,CLASS…]] [--no-build]
#   -s  device serial (default: $ANDROID_SERIAL, or the only device connected)
#   -n  number of shards (default 4)
#   -c  only these test classes or methods, e.g. com.example.dogtracker.data.db.MigrationTest
#   --no-build  reuse the APKs already built
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
ADB="$SDK/platform-tools/adb"
APP_ID="com.example.dogtracker"
RUNNER="$APP_ID.test/androidx.test.runner.AndroidJUnitRunner"
APP_APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
TEST_APK="$ROOT/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
OUT="$ROOT/app/build/device-tests"

serial="${ANDROID_SERIAL:-}"
shards=4
classes=""
build=1
while [[ $# -gt 0 ]]; do
  case "$1" in
    -s) serial="$2"; shift 2 ;;
    -n) shards="$2"; shift 2 ;;
    -c) classes="$2"; shift 2 ;;
    --no-build) build=0; shift ;;
    -h|--help) sed -n '2,15p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1" >&2; exit 2 ;;
  esac
done

if [[ -z "$serial" ]]; then
  devices=$("$ADB" devices | awk 'NR > 1 && $2 == "device" { print $1 }')
  if [[ $(echo "$devices" | grep -c .) -ne 1 ]]; then
    echo "Pick a device with -s or ANDROID_SERIAL; connected:" >&2
    echo "$devices" >&2
    exit 2
  fi
  serial="$devices"
fi
adb() { "$ADB" -s "$serial" "$@"; }

echo "Device: $serial"
# A device that just booted (or whose system restarted) may not take installs yet.
for _ in $(seq 1 60); do
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]] &&
     adb shell service check package 2>/dev/null | grep -q ": found"; then
    break
  fi
  sleep 5
done

if [[ $build -eq 1 ]]; then
  echo "Building the APKs…"
  (cd "$ROOT" && ./gradlew assembleDebug assembleDebugAndroidTest -q)
fi
# The daemon holds gigabytes the emulator needs more while the tests run; the next build starts a new one.
(cd "$ROOT" && ./gradlew --stop -q) || true

echo "Installing…"
adb install -r -t "$APP_APK" >/dev/null
adb install -r -t "$TEST_APK" >/dev/null
adb shell cmd package compile -m verify -f "$APP_ID" >/dev/null
adb shell cmd package compile -m verify -f "$APP_ID.test" >/dev/null

mkdir -p "$OUT"
rm -f "$OUT"/shard-*.txt
class_args=()
[[ -n "$classes" ]] && class_args=(-e class "$classes")

passed=0
failed=0
broken_shards=()
for ((i = 0; i < shards; i++)); do
  log="$OUT/shard-$i.txt"
  for attempt in 1 2; do
    echo "Shard $((i + 1))/$shards$([[ $attempt -gt 1 ]] && echo ", again")…"
    adb shell am instrument -w -e numShards "$shards" -e shardIndex "$i" ${class_args[@]+"${class_args[@]}"} "$RUNNER" >"$log" 2>&1 || true
    # A process that dies (out of memory, ANR while starting) leaves no JUnit summary: run it again.
    if grep -qE "^OK \(|^Tests run:" "$log"; then break; fi
  done
  if ok=$(grep -oE "^OK \([0-9]+ tests?\)" "$log"); then
    passed=$((passed + $(echo "$ok" | grep -oE "[0-9]+")))
  elif summary=$(grep -E "^Tests run:" "$log"); then
    run=$(echo "$summary" | sed -E 's/Tests run: ([0-9]+).*/\1/')
    fails=$(echo "$summary" | sed -E 's/.*Failures: ([0-9]+).*/\1/')
    passed=$((passed + run - fails))
    failed=$((failed + fails))
    grep -E "^[0-9]+\) " "$log" | sed 's/^/  FAILED /'
  else
    broken_shards+=("$i")
    echo "  Shard $i didn't finish:" "$(grep -m1 "shortMsg" "$log" || tail -1 "$log")"
  fi
done

echo
echo "Passed: $passed, failed: $failed, unfinished shards: ${#broken_shards[@]}. Logs: $OUT"
[[ $failed -eq 0 && ${#broken_shards[@]} -eq 0 ]]
