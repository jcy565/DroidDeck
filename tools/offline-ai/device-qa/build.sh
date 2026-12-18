#!/bin/bash
set -euo pipefail
src="$PWD/tools/offline-ai/device-qa"
engine="$PWD/app/src/main/java/com/droiddeck/launcher/update/DeviceApk.java"
key="$PWD/keystore/testkey.p12"
sdk="$ANDROID_HOME/platforms/android-34/android.jar"
export PATH="$ANDROID_HOME/build-tools/34.0.0:$PATH"
mkdir -p "$RUNNER_TEMP/deviceqa/classes"
cd "$RUNNER_TEMP/deviceqa"
curl -fsSL --retry 2 https://dl.google.com/dl/android/maven2/com/android/tools/build/apksig/8.2.2/apksig-8.2.2.jar -o lib.jar
javac --release 11 -cp "$sdk:lib.jar" -d classes "$engine" "$src/Probe.java"
jar cf probe.jar -C classes .
d8 --lib "$sdk" --min-api 30 --output . probe.jar lib.jar
keytool -genkeypair -storetype PKCS12 -keystore test.p12 -keyalg RSA -keysize 2048 -alias droiddeck-ai \
    -validity 1 -storepass only-fixture -dname "CN=Emulator fixture"
for n in 1 2; do
    cat > AndroidManifest.xml <<EOF
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="dev.droiddeck.signqa" android:versionCode="$n">
<uses-sdk android:minSdkVersion="30" android:targetSdkVersion="34"/>
<uses-permission android:name="android.permission.USE_BIOMETRIC"/>
<application android:debuggable="true" android:allowBackup="false">
<activity android:name="com.droiddeck.launcher.update.Probe" android:exported="true"/>
</application>
</manifest>
EOF
    aapt2 link -I "$sdk" --manifest AndroidManifest.xml -o "unsigned$n.apk"
    zip -q "unsigned$n.apk" classes.dex
    zipalign -f 4 "unsigned$n.apk" "aligned$n.apk"
done
apksigner sign --ks test.p12 --ks-pass pass:only-fixture --out first.apk aligned1.apk
apksigner sign --ks "$key" --ks-pass pass:android --min-sdk-version 26 --v2-signing-enabled true --v3-signing-enabled true --out second.apk aligned2.apk
