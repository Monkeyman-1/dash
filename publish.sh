#!/bin/sh
# Builds the version named in AndroidManifest.xml and puts it on the "updates" branch, where the phone looks for it.
# Raise versionCode and versionName first. Needs the same settings as build.sh.
set -e
cd "$(dirname "$0")"
code=$(sed -n 's/.*versionCode="\([0-9]*\)".*/\1/p' AndroidManifest.xml)
name=$(sed -n 's/.*versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
./build.sh
./phone/build.sh
got=$(apksigner verify --print-certs dash.apk 2>/dev/null | sed -n 's/.*SHA-256 digest: //p' | head -1)
[ "$got" = 07a3a9330119bb1b608610b2ab5d4f19de13195ace94ad40cae94048870867b0 ] || { echo "Wrong signing key"; exit 1; }
rm -rf build/updates
git worktree prune
if git fetch -q origin +refs/heads/updates:refs/remotes/origin/updates; then git worktree add -q -B updates build/updates origin/updates
else git worktree add -q --orphan -b updates build/updates; fi
cd build/updates
if [ -f version.json ]; then
    old=$(sed -n 's/.*"code": *\([0-9]*\).*/\1/p' version.json)
    [ "$code" -gt "$old" ] || { echo "Version $code is not newer than $old"; exit 1; }
fi
rm -f dash-*.apk
cp ../../dash.apk "dash-$name.apk"
cp ../../link.apk link.apk  # the driver's own phone
cp ../../dash.apk dash.apk  # always the newest, for installing by hand
shell=$(sed -n 's/.* VERSION = \([0-9]*\);.*/\1/p' ../../src/uk/tinker/dash/Shell.java)
sum=$(sha256sum "dash-$name.apk" | cut -d' ' -f1)
# Signed with the app's own key, so the phone can tell that this file is genuine. The key only passes through a pipe.
printf '%s\n%s\ndash-%s.apk\n%s\n%s\n' "$code" "$name" "$name" "$sum" "$shell" > ../signed.txt
sig=$(openssl pkcs12 -in "$KEYSTORE" -passin env:KEYPASS -nodes -nocerts 2>/dev/null \
    | openssl dgst -sha256 -sign /dev/stdin ../signed.txt | base64 | tr -d '\n')
[ ${#sig} -gt 300 ] || { echo "Signing failed"; exit 1; }
printf '{"code": %s, "name": "%s", "file": "dash-%s.apk", "sha256": "%s", "shell": %s, "sig": "%s"}\n' \
    "$code" "$name" "$name" "$sum" "$shell" "$sig" > version.json
git add -Af
git commit -qm "Dash $name" ${TRAILER:+-m "$TRAILER"}
git push -q origin updates
echo "Published $name"
