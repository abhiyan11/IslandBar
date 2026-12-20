#!/usr/bin/env bash
# Builds IslandBar.apk without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
set -euo pipefail
cd "$(dirname "$0")"
# Override with ANDROID_HOME / JAVA_HOME; defaults are the local toolchain folder.
T=${ISLANDBAR_TOOLS:-~/android-build-tools}
SDK=${ANDROID_HOME:-$T/sdk}; BT=$SDK/build-tools/35.0.0; JAR=$SDK/platforms/android-35/android.jar
export JAVA_HOME=${JAVA_HOME:-$T/jdk}; export PATH=$JAVA_HOME/bin:$PATH
mkdir -p "$T"
rm -rf build && mkdir -p build/gen build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -I $JAR --manifest AndroidManifest.xml --java build/gen -o build/unsigned.apk build/res.zip \
  --min-sdk-version 28 --target-sdk-version 35 --version-code 7 --version-name 6.0.1
javac --release 11 -Xlint:-options -nowarn -encoding UTF-8 -cp $JAR -d build/classes $(find src build/gen -name '*.java')
$BT/d8 --release --min-api 28 --lib $JAR --output build/dex $(find build/classes -name '*.class')
cp build/unsigned.apk build/with-dex.apk
(cd build/dex && $JAVA_HOME/bin/jar uf ../with-dex.apk classes.dex)
$BT/zipalign -f -p 4 build/with-dex.apk build/aligned.apk
KS=${ISLANDBAR_KEYSTORE:-$T/islandbar.jks}
[ -f $KS ] || keytool -genkeypair -keystore $KS -alias islandbar -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass islandbar -keypass islandbar -dname "CN=IslandBar" >/dev/null 2>&1
$BT/apksigner sign --ks $KS --ks-pass pass:islandbar --key-pass pass:islandbar --out IslandBar.apk build/aligned.apk
$BT/apksigner verify IslandBar.apk && ls -la IslandBar.apk
