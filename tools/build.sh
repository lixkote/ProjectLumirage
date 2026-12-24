#!/usr/bin/env bash
# needs jdk 17+, aapt2, d8, zipalign, apksigner and the android-36 android.jar
# no LUMIRAGE_KEY = signed with a throwaway key
set -euo pipefail

VERSION_CODE=64
VERSION_NAME="1.0.2"

ROOT=$(cd "$(dirname "$0")/.." && pwd)
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}
BT=$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)
tool() { local v=$1 n=$2; if [ -n "${!v:-}" ]; then echo "${!v}"; elif [ -n "$BT" ] && [ -x "$BT/$n" ]; then echo "$BT/$n"; else echo "$n"; fi; }
AAPT2=$(tool AAPT2 aapt2)
D8=$(tool D8 d8)
ZIPALIGN=$(tool ZIPALIGN zipalign)
APKSIGNER=$(tool APKSIGNER apksigner)
ANDROID_JAR=${ANDROID_JAR:-$SDK/platforms/android-36/android.jar}
[ -f "$ANDROID_JAR" ] || { echo "android.jar not found, set ANDROID_JAR" >&2; exit 1; }

B=$ROOT/build
OUT=$ROOT/out
rm -rf "$B"; mkdir -p "$B"/{res,gen,boot,stubs,classes,dex} "$OUT"

# linked against a tiny fake framework, older aapt2 cant read the new android.jar
"$AAPT2" compile --dir "$ROOT/tools/fwres/res" -o "$B/fw.zip"
"$AAPT2" link -o "$B/fake-android.apk" --manifest "$ROOT/tools/fwres/AndroidManifest.xml" \
    --stable-ids "$ROOT/tools/stable.txt" "$B/fw.zip"
"$AAPT2" compile --dir "$ROOT/app/res" -o "$B/res/res.zip"
"$AAPT2" link -o "$B/base.apk" -I "$B/fake-android.apk" \
    --manifest "$ROOT/app/AndroidManifest.xml" -A "$ROOT/app/assets" \
    --java "$B/gen" --min-sdk-version 35 --target-sdk-version 36 \
    --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" --replace-version "$B/res/res.zip"

# android.jar has no LambdaMetafactory and javac wants it, so bootstubs
JFLAGS=(-nowarn -source 8 -target 8 -encoding UTF-8)
javac "${JFLAGS[@]}" -d "$B/boot" $(find "$ROOT/tools/bootstubs" -name '*.java')
javac "${JFLAGS[@]}" -bootclasspath "$B/boot:$ANDROID_JAR" -d "$B/stubs" $(find "$ROOT/stubs" -name '*.java')
javac "${JFLAGS[@]}" -bootclasspath "$B/boot:$ANDROID_JAR" -cp "$B/stubs" \
    -d "$B/classes" $(find "$ROOT/app/src" "$B/gen" -name '*.java')
test -f "$B/classes/org/lumirage/hook/Entry.class"

(cd "$B/classes" && jar cf "$B/classes.jar" .)
(cd "$B/stubs" && jar cf "$B/stubs.jar" .)
"$D8" --release --min-api 31 --lib "$ANDROID_JAR" --classpath "$B/stubs.jar" \
    --output "$B/dex" "$B/classes.jar"
test -f "$B/dex/classes.dex"

cp "$B/base.apk" "$B/unsigned.apk"
(cd "$B/dex" && zip -q -X "$B/unsigned.apk" classes.dex)
"$ZIPALIGN" -f -p 4 "$B/unsigned.apk" "$B/aligned.apk"

KEY=${LUMIRAGE_KEY:-$ROOT/tools/lumirage-release.pem}
if [ -f "$KEY" ]; then
    openssl pkcs8 -topk8 -nocrypt -in "$KEY" -outform DER -out "$B/key.pk8"
    openssl x509 -in "$KEY" -outform DER -out "$B/cert.der"
else
    echo "warning: $KEY not found, signing with a throwaway key" >&2
    openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -subj "/CN=Lumirage debug" \
        -keyout "$B/key.pem" -out "$B/cert.pem" 2>/dev/null
    openssl pkcs8 -topk8 -nocrypt -in "$B/key.pem" -outform DER -out "$B/key.pk8"
    openssl x509 -in "$B/cert.pem" -outform DER -out "$B/cert.der"
fi
"$APKSIGNER" sign --key "$B/key.pk8" --cert "$B/cert.der" \
    --v1-signing-enabled false --v2-signing-enabled true \
    --out "$OUT/ProjectLumirage-$VERSION_NAME.apk" "$B/aligned.apk"
rm -f "$B/key.pk8" "$B/key.pem"
echo "built $OUT/ProjectLumirage-$VERSION_NAME.apk"
