#!/bin/sh
# Builds link.apk, the app for the driver's own phone. Needs the same tools and key settings as ../build.sh.
set -e
export KEYPASS
cd "$(dirname "$0")"
: "${KEYSTORE:?path to the signing key, which is kept out of this repository}" "${KEYPASS:?its password}"
RES=/usr/share/java/com.android.android-23.jar
rm -rf build && mkdir -p build/gen build/classes
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I $RES -F build/raw.apk
javac -encoding UTF-8 -nowarn -source 8 -target 8 -g:source,lines -bootclasspath $RES -d build/classes src/uk/tinker/dashlink/*.java
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/classes
(cd build && aapt add raw.apk classes.dex >/dev/null)
zipalign -f 4 build/raw.apk build/aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYPASS --min-sdk-version 26 --out ../link.apk build/aligned.apk
apksigner verify --min-sdk-version 26 -v ../link.apk | head -4
ls -l ../link.apk
