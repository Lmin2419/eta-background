#!/bin/sh
# Compile engine/src and shared/src into classes.dex, independently of Gradle.
#
#   ANDROID_JAR=/opt/android/platforms/android-37.0/android.jar \
#   R8_JAR=/opt/buildtools/r8.jar \
#   OUT=$PWD/out \
#   sh build_engine.sh
#
# Output: $OUT/classes.dex   (the file that becomes /data/local/tmp/eta/vdrive.dex
#                             and assets/vdrive.dex inside the APK)
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
SRC=${SRC:-$HERE/src}
SHARED=${SHARED:-$HERE/../shared/src}
OUT=${OUT:-$HERE/build/dex}
WORK=${WORK:-$HERE/build/work}
ANDROID_JAR=${ANDROID_JAR:?set ANDROID_JAR to platforms/android-XX/android.jar}
R8_JAR=${R8_JAR:?set R8_JAR to r8.jar (contains com.android.tools.r8.D8)}
MIN_API=${MIN_API:-29}
JAVAC=${JAVAC:-javac}
JAVA=${JAVA:-java}

[ -f "$ANDROID_JAR" ] || { echo "missing android.jar: $ANDROID_JAR"; exit 1; }
[ -f "$R8_JAR" ]       || { echo "missing r8.jar: $R8_JAR"; exit 1; }
ls "$SRC"/*.java >/dev/null 2>&1 || { echo "no sources in $SRC"; exit 1; }

rm -rf "$WORK"
mkdir -p "$WORK/classes" "$OUT"
rm -f "$OUT/classes.dex"

# 隐藏 API 的编译桩（stubs/）：单独编译、只放进 classpath，不打进 dex；运行时用系统里的真实类。
STUBS=${STUBS:-$HERE/stubs}
CP="$ANDROID_JAR"
mkdir -p "$WORK/stubs"
if [ -d "$STUBS" ] && [ -n "$(find "$STUBS" -name '*.java' | head -1)" ]; then
  echo "== javac stubs =="
  "$JAVAC" -nowarn -source 8 -target 8 -cp "$ANDROID_JAR" -d "$WORK/stubs" $(find "$STUBS" -name '*.java')
  CP="$ANDROID_JAR:$WORK/stubs"
fi

echo "== javac =="
"$JAVAC" -nowarn -source 8 -target 8 -cp "$CP" -d "$WORK/classes" "$SRC"/*.java "$SHARED"/com/eta/shadow/*.java

echo "== d8 =="
"$JAVA" -cp "$R8_JAR" com.android.tools.r8.D8 --min-api "$MIN_API" --lib "$ANDROID_JAR" --classpath "$WORK/stubs" \
  --output "$OUT" $(find "$WORK/classes" -name '*.class' | sort)

echo "== result =="
ls -l "$OUT/classes.dex"
sha256sum "$OUT/classes.dex"
