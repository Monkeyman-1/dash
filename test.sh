#!/bin/sh
# Runs every test, or only the ones named, such as: ./test.sh CoreTest
# Needs JDK 8 (openjdk-8-jdk-headless), maven, libandroid-23-java and ANDROID19 as in build.sh. Run build.sh once first.
set -e
cd "$(dirname "$0")"
: "${ANDROID19:?path to the android-all 4.4 jar}" "${JAVA8:=/usr/lib/jvm/java-8-openjdk-amd64/bin}"
T=build/test
rm -rf $T/classes && mkdir -p $T/classes $T/deps $T/extra
[ -s $T/cp.txt ] || mvn -q -f test/pom.xml dependency:build-classpath -Dmdep.outputFile="$PWD/$T/cp.txt"
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
ln -sf "$(realpath "$ANDROID19")" $T/deps/android-all-4.4_r1-robolectric-r2.jar
# The test library expects a few classes that Android 4.4 lacks. The real 4.4 ones come first where both exist.
[ -d $T/extra/android ] || python3 - "$ANDROID19" $T/extra <<'P'
import sys, zipfile
new = zipfile.ZipFile('/usr/share/java/com.android.android-23.jar')
old = set(zipfile.ZipFile(sys.argv[1]).namelist())
for n in new.namelist():
    if n.startswith(('android/net/', 'android/system/')) and n.endswith('.class') and n not in old: new.extract(n, sys.argv[2])
P
[ -d $T/link ] || mkdir -p $T/link
# The phone app is built with Android 6, and only the parts that also run on 4.4 are tested here.
"$JAVA8/javac" -encoding UTF-8 -nowarn -d $T/link -cp /usr/share/java/com.android.android-23.jar phone/src/uk/tinker/dashlink/*.java
CP="$T/classes:$T/link:$T/extra:libs/conscrypt-2.5.3.jar:$(cat $T/cp.txt):$ANDROID19"
"$JAVA8/javac" -encoding UTF-8 -nowarn -d $T/classes -cp "$CP" src/uk/tinker/dash/*.java \
    build/gen/uk/tinker/dash/R.java test/uk/tinker/dash/*.java test/uk/tinker/dashlink/*.java
[ $# -gt 0 ] || set -- CoreTest HealthTest DriveTest ShellTest AppTest UpdaterTest WifiTest RadioTest LinkTest ReaderTest
class() { case $1 in ReaderTest) echo uk.tinker.dashlink.$1;; *) echo uk.tinker.dash.$1;; esac; }
for t; do
    ( "$JAVA8/java" -Dfile.encoding=UTF-8 -Drobolectric.offline=true -Drobolectric.dependency.dir=$T/deps \
        -Droots=assets/roots.pem -Dfaults=assets/faults.txt -Dcount="$(grep -c BEGIN assets/roots.pem)" \
        -cp "$CP" org.junit.runner.JUnitCore "$(class $t)" > $T/$t.log 2>&1 || true ) &
done
wait
bad=0
for t; do
    echo "== $t"
    if grep '^OK (' $T/$t.log; then :; else grep -v '^$' $T/$t.log | head -40; bad=1; fi
done
exit $bad
