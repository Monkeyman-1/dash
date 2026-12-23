#!/bin/sh
# Builds dash.apk without Gradle or the Android SDK download.
# Needs: apt install openjdk-21-jdk-headless aapt apksigner zipalign dalvik-exchange libandroid-23-java
# ANDROID19 is the Android 4.4 framework from Maven Central:
#   org/robolectric/android-all/4.4_r1-robolectric-r2
set -e
export KEYPASS
cd "$(dirname "$0")"
: "${ANDROID19:?path to the android-all 4.4 jar}" "${KEYSTORE:?path to the signing key, which is kept out of this repository}" "${KEYPASS:?its password}"
# The 4.4 jar has no java.* classes, so those come from the Android 6 one behind it.
RES=/usr/share/java/com.android.android-23.jar
rm -rf build && mkdir -p build/gen build/classes
aapt package -f -m -A assets -J build/gen -M AndroidManifest.xml -S res -I $RES -F build/raw.apk
javac -encoding UTF-8 -nowarn -source 8 -target 8 -g:source,lines -bootclasspath "$ANDROID19:$RES" -cp libs/conscrypt-2.5.3.jar -d build/classes \
    src/uk/tinker/dash/*.java build/gen/uk/tinker/dash/R.java
dalvik-exchange --dex --output=build/classes.dex build/classes libs/conscrypt-2.5.3.jar
(cd build && aapt add raw.apk classes.dex >/dev/null)
aapt add build/raw.apk lib/armeabi-v7a/libconscrypt_jni.so >/dev/null
zipalign -f 4 build/raw.apk build/aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYPASS --min-sdk-version 19 --v3-signing-enabled false \
    --out dash.apk build/aligned.apk
apksigner verify --min-sdk-version 19 -v dash.apk | head -4
ls -l dash.apk
