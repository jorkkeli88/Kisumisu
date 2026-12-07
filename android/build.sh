#!/usr/bin/env bash
# Rakentaa liekki.apk:n ilman Gradlea.
# Vaatii: openjdk-17-jdk-headless aapt apksigner zipalign dalvik-exchange android-sdk-platform-23
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/classes"

javac --release 8 -cp "$ANDROID_JAR" -d "$OUT/classes" src/fi/liekki/*.java
dalvik-exchange --dex --output="$OUT/classes.dex" "$OUT/classes"

aapt package -f -M AndroidManifest.xml -I "$ANDROID_JAR" -F "$OUT/unsigned.apk"
(cd "$OUT" && aapt add unsigned.apk classes.dex >/dev/null)
zipalign -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# Allekirjoitus uudella debug-avaimella (päivitys vanhan päälle vaatii saman avaimen)
KS="$OUT/debug.keystore"
keytool -genkeypair -keystore "$KS" -storepass liekki123 -keypass liekki123 \
  -alias liekki -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Liekki" >/dev/null 2>&1
apksigner sign --ks "$KS" --ks-pass pass:liekki123 --key-pass pass:liekki123 \
  --out "$OUT/liekki.apk" "$OUT/aligned.apk"
apksigner verify "$OUT/liekki.apk"
echo "Valmis: android/$OUT/liekki.apk"
