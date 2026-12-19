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
a install "$apk" | tr -d '\r' | grep -Fx Success
component="$(a shell cmd package resolve-activity --brief -a android.intent.action.MAIN \
  -c android.intent.category.LAUNCHER "$pkg" | tr -d '\r' | grep -E "^$pkg/" | tail -1)"
[[ "$component" == "$pkg/"* ]]
a shell input keyevent 82
launch="$(a shell am start -W -n "$component" | tr -d '\r')"
printf '%s\n' "$launch"
grep -Fxq "Status: ok" <<<"$launch"
deadline=$((SECONDS + 120))
while true; do
  focus="$(a shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' || true)"
  if [[ "$focus" == *"$pkg/"* ]]; then break; fi
  if (( SECONDS >= deadline )); then echo "DroidDeck never became the resumed app" >&2; exit 1; fi
  sleep 3
done
sleep 8
a shell pidof "$pkg" | grep -Eq '[0-9]+'
focus="$(a shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity')"
[[ "$focus" == *"$pkg/"* ]] || { echo "The app left the foreground after launch" >&2; exit 1; }
a shell uiautomator dump /data/local/tmp/droiddeck-smoke.xml
a shell cat /data/local/tmp/droiddeck-smoke.xml | grep -F "package=\"$pkg\"" >/dev/null
echo DROIDDECK_FIRST_LAUNCH_SMOKE_PASSED
