#!/usr/bin/env bash
set -euo pipefail
umask 077
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
lib=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/com.android.tools.build/apksig/8.2.2" -name apksig-8.2.2.jar -print -quit)
test -f "$lib"
javac -cp "$lib" -d "$work" app/src/main/java/com/droiddeck/launcher/update/DeviceApk.java tools/offline-ai/DeviceApkSmoke.java
keytool -genkeypair -alias droiddeck-ai -dname "CN=Disposable fixture" -keyalg RSA -keysize 2048 -validity 1 \
    -storetype PKCS12 -keystore "$work/test.p12" -storepass fixture-only
java -cp "$lib:$work" com.droiddeck.launcher.update.DeviceApkSmoke "$1" "$work/resigned.apk" "$work/test.p12"
"$2" verify --min-sdk-version 26 --verbose "$work/resigned.apk"
printf '\0' | dd of="$work/resigned.apk" bs=1 seek=0 conv=notrunc status=none
if "$2" verify --min-sdk-version 26 "$work/resigned.apk" 2>/dev/null; then exit 1; fi
echo DEVICE_APK_TAMPER_REJECTED
