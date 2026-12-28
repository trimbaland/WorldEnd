#!/usr/bin/env bash
# Builds WorldEnd.apk with nothing but a JDK and the Android command line tools. No Gradle, no downloads.
#
#   KEYSTORE=/path/worldend.keystore KEYSTORE_PASS=... ./build.sh     a version you can install over the last one
#   ./build.sh                                                        a test version, signed with a throwaway key
#
# On Debian or Ubuntu: apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 openjdk-21-jdk-headless
set -euo pipefail
cd "$(dirname "$0")"
VERSION_NAME=$(cat VERSION)
IFS=. read -r a b c <<< "$VERSION_NAME"
VERSION_CODE=$((a * 10000 + b * 100 + c))

SDK=${ANDROID_HOME:-/usr/lib/android-sdk}
TOOLS=$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1 || true)
[ -n "$TOOLS" ] && PATH="$TOOLS:$PATH"
JAR=${ANDROID_JAR:-$(ls "$SDK"/platforms/android-[0-9]*/android.jar | sort -V | tail -1)}
echo "World End $VERSION_NAME ($VERSION_CODE), using $JAR"

OUT=build; rm -rf "$OUT"; mkdir -p "$OUT/test" "$OUT/classes" "$OUT/dex"

javac -nowarn -encoding UTF-8 -d "$OUT/test" app/src/org/worldend/app/{Calc,Guides,MapData,Tools}.java app/test/Tests.java
java -cp "$OUT/test" org.worldend.app.Tests app/assets

javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -bootclasspath "$JAR" -d "$OUT/classes" app/src/org/worldend/app/*.java

aapt package -f -0 bin -M app/AndroidManifest.xml -S app/res -A app/assets -I "$JAR" -F "$OUT/raw.apk" \
  --min-sdk-version 23 --target-sdk-version 35 --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"

if command -v d8 >/dev/null; then
  d8 --release --min-api 23 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
else
  dalvik-exchange --dex --min-sdk-version=23 --output="$OUT/dex/classes.dex" "$OUT/classes"
fi
(cd "$OUT/dex" && aapt add ../raw.apk classes.dex >/dev/null)
zipalign -f 4 "$OUT/raw.apk" "$OUT/aligned.apk"

if [ -z "${KEYSTORE:-}" ]; then
  KEYSTORE=$OUT/throwaway.keystore; KEYSTORE_PASS=throwaway
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KEYSTORE_PASS" -alias worldend -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=World End test" 2>/dev/null
  echo "Signed with a throwaway key: this one cannot update an installed copy."
fi
export KEYSTORE_PASS
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASS --ks-key-alias worldend --min-sdk-version 23 --out "$OUT/WorldEnd.apk" "$OUT/aligned.apk"
apksigner verify --min-sdk-version 23 "$OUT/WorldEnd.apk"

# The promise this app makes: it cannot go online.
if aapt dump permissions "$OUT/WorldEnd.apk" | grep -q 'INTERNET\|NETWORK'; then echo "A network permission got in. Refusing to build."; exit 1; fi
echo "Built $OUT/WorldEnd.apk, $(du -k "$OUT/WorldEnd.apk" | cut -f1) KB"
