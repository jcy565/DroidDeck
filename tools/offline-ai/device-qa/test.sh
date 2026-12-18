#!/bin/bash
set -euo pipefail
cd "$RUNNER_TEMP/deviceqa"
pkg=dev.droiddeck.signqa
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
adb shell input keyevent 82
adb shell locksettings set-pin 847216
adb shell input keyevent 223
sleep 2
adb shell input keyevent 224
sleep 2
adb shell input swipe 500 1400 500 300 450
sleep 2
adb shell input text 847216
adb shell input keyevent 66
sleep 2
adb install first.apk
adb shell run-as "$pkg" mkdir -p files
adb push test.p12 /data/local/tmp/test.p12
adb push second.apk /data/local/tmp/second.apk
adb shell "cat /data/local/tmp/test.p12 | run-as $pkg sh -c 'cat >files/test.p12'"
adb shell "cat /data/local/tmp/second.apk | run-as $pkg sh -c 'cat >files/input.apk'"
probe() {
  adb logcat -c
  adb shell am start -W -n "$pkg/com.droiddeck.launcher.update.Probe"
  for i in {1..25}; do
    sleep 1
    out=$(adb logcat -d -s DeviceQA AndroidRuntime)
    if grep -q "$1" <<<"$out"; then echo "$out"; return; fi
    if grep -qE 'QA_FAILURE|FATAL EXCEPTION' <<<"$out"; then break; fi
  done
  echo "$out"
  exit 1
}
probe SIGNED_OK
adb exec-out run-as "$pkg" cat files/output.apk >signed.apk
"$ANDROID_HOME/build-tools/34.0.0/apksigner" verify --min-sdk-version 26 --verbose signed.apk
adb install -r signed.apk
probe UPGRADE_OK
adb shell am force-stop "$pkg"
adb push real.apk /data/local/tmp/real.apk
adb shell "cat /data/local/tmp/real.apk | run-as $pkg sh -c 'cat >files/real.apk'"
probe REAL_APK_OK
adb exec-out run-as "$pkg" cat files/real-signed.apk > verified.apk
"$ANDROID_HOME/build-tools/34.0.0/apksigner" verify --min-sdk-version 26 --verbose verified.apk
