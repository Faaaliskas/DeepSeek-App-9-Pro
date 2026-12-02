#!/usr/bin/env bash
set -euo pipefail

JAVA_BIN=/home/falisk/tools/jdk17/usr/lib/jvm/java-17-openjdk-amd64/bin
ANDROID_JAR=/home/falisk/tools/android.jar
XPOSED_JAR=/home/falisk/DeepSeek-mb9pro/companion/xposed-api-82.jar
R8_JAR=/home/falisk/tools/r8.jar
SIGNER_JAR=/home/falisk/uber-apk-signer.jar

rm -rf build && mkdir -p build/res build/gen build/classes build/dex build/out

aapt2 compile --dir app/src/main/res -o build/res/

aapt2 link -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --java build/gen -A app/src/main/assets \
  -o build/unaligned.apk build/res/*.flat

find app/src/main/java build/gen -name "*.java" > build/sources.txt
"$JAVA_BIN/javac" -source 8 -target 8 \
  -cp "$ANDROID_JAR:$XPOSED_JAR" \
  -d build/classes @build/sources.txt

"$JAVA_BIN/java" -cp "$R8_JAR" com.android.tools.r8.D8 \
  --min-api 30 --lib "$ANDROID_JAR" \
  --output build/dex $(find build/classes -name "*.class")

(cd build/dex && zip -q -u ../unaligned.apk classes*.dex)
mkdir -p build/jni/lib && cp -r app/src/main/jniLibs/* build/jni/lib/ && (cd build/jni && zip -q -u ../unaligned.apk lib/*/*.so)

"$JAVA_BIN/java" -jar "$SIGNER_JAR" \
  -a build/unaligned.apk -o build/out \
  --ks deepseek-release.jks --ksAlias deepseek \
  --ksPass deepseek2026 --ksKeyPass deepseek2026

cp build/out/unaligned-aligned-signed.apk ../DeepSeek-companion.apk
ls -lh ../DeepSeek-companion.apk
