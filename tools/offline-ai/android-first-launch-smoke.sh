#!/usr/bin/env bash
# Real first-launch smoke for a fresh, disposable emulator only.
set -euo pipefail
apk=${1:?Pass the verified DroidDeck AI APK}
serial=${2:?Pass the emulator serial}
pkg=com.droiddeck.launcher.ai
[[ "$serial" =~ ^emulator-[0-9]+$ && -s "$apk" ]] || { echo "Expected a disposable emulator and nonempty APK" >&2; exit 2; }
a() { timeout 45 adb -s "$serial" "$@"; }
prop() { a shell getprop "$1" | tr -d '\r'; }
[[ "$(prop ro.kernel.qemu)" == 1 && "$(prop sys.boot_completed)" == 1 ]] ||
  { echo "Device is not a booted Android emulator" >&2; exit 2; }
abi="$(prop ro.product.cpu.abilist)"
printf 'Android API %s; advertised ABIs %s\n' "$(prop ro.build.version.sdk)" "$abi"
case ",$abi," in
  *,arm64-v8a,*) ;;
  *) echo "Emulator does not advertise ARM64 support; APK was not installed" >&2; exit 3 ;;
esac
if a shell pm list packages "$pkg" | tr -d '\r' | grep -Fx "package:$pkg" >/dev/null; then
  echo "APK already present; use a fresh emulator rather than replacing an installation" >&2
  exit 2
fi
# Establish that the same ADB shell and guest process enumeration work
# before this APK runs. A failure here belongs to the test environment.
echo "Stage: baseline guest process snapshot before APK installation"
baseline="$(timeout 12 adb -s "$serial" shell ps -A -o PID,NAME)" || {
  echo "ADB shell process snapshot failed before installation; no APK was installed" >&2
  exit 1
}
awk '$1 ~ /^[0-9]+$/ && $2 == "system_server" { found = 1 }
  END { if (!found) exit 1 }' <<<"$baseline" || {
  echo "Android system_server was not observable before installation" >&2
  exit 1
}
a install "$apk" | tr -d '\r' | grep -Fx Success
component="$(a shell cmd package resolve-activity --brief -a android.intent.action.MAIN \
  -c android.intent.category.LAUNCHER "$pkg" | tr -d '\r' | grep -E "^$pkg/" | tail -1)"
[[ "$component" == "$pkg/"* ]]
echo "Stage: confirm guest before launch"
timeout 12 adb -s "$serial" shell pidof system_server
evidence="$(mktemp -d)"
checkpoint=launch
finish() {
  local status=$?
  if (( status )); then
    echo "First-launch check stopped at stage: $checkpoint" >&2
    timeout 8 adb devices -l >&2 || true
    # The guest may still be alive after a single ADB shell transport failure.
    timeout 10 adb -s "$serial" logcat -d -b crash -t 80 >&2 || true
  fi
  rm -f "$evidence/screen.png" "$evidence/processes" "$evidence/ps-error"
  rmdir "$evidence"
}
trap finish EXIT
a shell input keyevent 82
launch="$(a shell am start -W -n "$component" | tr -d '\r')"
printf '%s\n' "$launch"
grep -Fxq "Status: ok" <<<"$launch"
checkpoint=resume
echo "Stage: wait for resumed app"
deadline=$((SECONDS + 120))
while true; do
  current="$(timeout 12 adb -s "$serial" shell dumpsys -t 5 activity activities)"
  focus="$(grep -E 'mResumedActivity|topResumedActivity' <<<"$current" || true)"
  if [[ "$focus" == *"$pkg/"* ]]; then break; fi
  if (( SECONDS >= deadline )); then echo "DroidDeck never became the resumed app" >&2; exit 1; fi
  sleep 3
done
checkpoint=process
echo "Stage: verify process survives initial render"
sleep 8
# Distinguish absence from an ADB timeout or remote transport failure.
# Require an exact process name and a numeric PID, not a substring match.
if ! timeout 12 adb -s "$serial" shell ps -A -o PID,NAME > "$evidence/processes" 2> "$evidence/ps-error"; then
  test "$(timeout 8 adb -s "$serial" get-state)" = device || {
    echo "ADB lost the emulator before the process check" >&2; exit 1;
  }
  cat "$evidence/ps-error" >&2
  echo "ADB is connected; retrying the failed process snapshot once" >&2
  timeout 12 adb -s "$serial" shell ps -A -o PID,NAME > "$evidence/processes"
fi
awk -v expected="$pkg" '$1 ~ /^[0-9]+$/ && $2 == expected { print "DroidDeck PID: " $1; found = 1 }
  END { if (!found) { print "DroidDeck main process not present" > "/dev/stderr"; exit 1 } }' "$evidence/processes"
focus="$(a shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity')"
[[ "$focus" == *"$pkg/"* ]] || { echo "The app left the foreground after launch" >&2; exit 1; }
echo "Activity still resumed and process present"
window="$(a shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true)"
[[ "$window" == *"$pkg/"* ]] || { echo "The DroidDeck window is not focused" >&2; exit 1; }
layers="$(a shell dumpsys SurfaceFlinger --list)"
[[ "$layers" == *"$pkg/"* ]] || { echo "No rendered DroidDeck surface found" >&2; exit 1; }
checkpoint=screenshot
screen="$evidence/screen.png"
a exec-out screencap -p > "$screen"
python3 - "$screen" <<'PY'
from pathlib import Path
import struct
import sys

path = Path(sys.argv[1])
with path.open("rb") as file:
    header = file.read(29)
assert header.startswith(b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR")
width, height = struct.unpack(">II", header[16:24])
assert width >= 200 and height >= 300 and path.stat().st_size >= 1024
print(f"Rendered capture: {width}x{height} PNG")
PY
echo DROIDDECK_FIRST_LAUNCH_SMOKE_PASSED
# Accessibility is independently observable; never treat a missing UI tree as a pass.
if timeout 25 adb -s "$serial" shell uiautomator dump --compressed /sdcard/dd-window.xml &&
   a shell cat /sdcard/dd-window.xml | grep -F "package=\"$pkg\"" >/dev/null; then
  echo DROIDDECK_ACCESSIBILITY_SNAPSHOT_PASSED
else
  echo DROIDDECK_ACCESSIBILITY_SNAPSHOT_UNVERIFIED
fi
