#!/usr/bin/env bash
# 不依赖 Gradle / Android Studio 的最小构建脚本：
#   aapt2 编译资源 -> javac 编译 -> d8 转 dex -> zipalign -> apksigner 签名
set -euo pipefail

ART="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK:-$ART/sdk}"
BT="$SDK/build-tools/34.0.0"
PLAT="$SDK/platforms/android-33/android.jar"
# 兼容两种目录结构：build.sh 与源码同级（源码包解压后），或源码在 ./MideaRemote 子目录（开发时）
if [ -f "$ART/AndroidManifest.xml" ]; then
  P="$ART"
else
  P="$ART/MideaRemote"
fi
OUT="$ART/build"
APK_OUT="${1:-$ART/out/美的空调遥控器.apk}"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/out"

echo "[1/6] aapt2 compile"
"$BT/aapt2" compile --dir "$P/res" -o "$OUT/res.zip"

echo "[2/6] aapt2 link"
"$BT/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$PLAT" \
  --manifest "$P/AndroidManifest.xml" \
  -R "$OUT/res.zip" \
  --java "$OUT/gen" \
  --min-sdk-version 21 \
  --target-sdk-version 33 \
  --version-code 2 \
  --version-name 1.1 \
  --auto-add-overlay

echo "[3/6] javac"
find "$P/src" "$OUT/gen" -name "*.java" > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
  -bootclasspath "$PLAT" -classpath "$PLAT" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "[4/6] d8"
find "$OUT/classes" -name "*.class" > "$OUT/classes.txt"
"$BT/d8" --lib "$PLAT" --min-api 21 --release --output "$OUT/dex" @"$OUT/classes.txt"

echo "[5/6] package + zipalign"
cp "$OUT/base.apk" "$OUT/unaligned.apk"
(cd "$OUT/dex" && zip -q -j "$OUT/unaligned.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

echo "[6/6] sign"
KS="$ART/release.jks"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias midea -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass midea2024 -keypass midea2024 \
    -dname "CN=MideaRemote, O=Family, C=CN" >/dev/null 2>&1
fi
mkdir -p "$(dirname "$APK_OUT")"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:midea2024 --key-pass pass:midea2024 \
  --min-sdk-version 21 --out "$APK_OUT" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$APK_OUT" | head -6
echo "OK -> $APK_OUT"
