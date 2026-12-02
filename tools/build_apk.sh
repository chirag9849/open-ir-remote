#!/usr/bin/env bash
# Builds and signs OpenIRRemote.apk without Gradle or Android Studio.
# Needs: ANDROID_HOME with platforms;android-35 and build-tools;35.0.1, and a JDK 17 or newer on PATH.
# Signing: set KS_PATH, KS_PASS and KS_ALIAS to use your own keystore. If they are not set, the
# script makes a throwaway key, which is fine for trying the app but cannot update a release install.
# Output: $OUT (default build-out). The version comes from app/AndroidManifest.xml.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${OUT:-$ROOT/build-out}"
if [ -z "${ANDROID_HOME:-}" ]; then
  echo "Set ANDROID_HOME to your Android SDK folder first. See docs/BUILDING.md." >&2
  exit 1
fi
BT="$ANDROID_HOME/build-tools/35.0.1"
AJ="$ANDROID_HOME/platforms/android-35/android.jar"
for f in "$AJ" "$BT/lib/d8.jar" "$BT/aapt2" "$BT/zipalign" "$BT/apksigner"; do
  if [ ! -e "$f" ]; then
    echo "Cannot find $f." >&2
    echo "Install platforms;android-35 and build-tools;35.0.1 into ANDROID_HOME. See docs/BUILDING.md." >&2
    exit 1
  fi
done
for t in javac jar java keytool; do
  command -v "$t" >/dev/null || { echo "Cannot find $t. Install a JDK 17 or newer and put its bin folder on PATH." >&2; exit 1; }
done
mkdir -p "$OUT"
W="$(mktemp -d)"
trap 'rm -rf "$W"' EXIT

if [ -z "${KS_PATH:-}" ]; then
  echo "No KS_PATH set: signing with a throwaway test key."
  KS_PATH="$W/test.jks"; KS_PASS="test-only-$RANDOM$RANDOM"; KS_ALIAS="test"
  keytool -genkeypair -keystore "$KS_PATH" -storepass "$KS_PASS" -keypass "$KS_PASS" -alias "$KS_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 365 -dname "CN=Open IR Remote test build" >/dev/null 2>&1
fi
: "${KS_PASS:?}" "${KS_ALIAS:?}"
export KS_PASS

mkdir -p "$W/obj" "$W/dex"
# An array, not a javac @file, so a checkout path with spaces in it still works.
SRC=()
while IFS= read -r -d '' f; do SRC+=("$f"); done < <(find "$ROOT/app/src" -name '*.java' -print0)
javac -encoding UTF-8 --release 11 -classpath "$AJ" -d "$W/obj" "${SRC[@]}"
(cd "$W/obj" && jar cf "$W/classes.jar" .)
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$AJ" --output "$W/dex" "$W/classes.jar"
"$BT/aapt2" compile --dir "$ROOT/app/res" -o "$W/res.zip"
"$BT/aapt2" link --manifest "$ROOT/app/AndroidManifest.xml" -I "$AJ" --min-sdk-version 26 --target-sdk-version 34 -o "$W/base.apk" "$W/res.zip"
cp "$W/dex/classes.dex" "$W/classes.dex"
(cd "$W" && jar uf base.apk classes.dex)
"$BT/zipalign" -f 4 "$W/base.apk" "$W/aligned.apk"
"$BT/apksigner" sign --ks "$KS_PATH" --ks-pass env:KS_PASS --ks-key-alias "$KS_ALIAS" --out "$OUT/OpenIRRemote.apk" "$W/aligned.apk"
"$BT/apksigner" verify "$OUT/OpenIRRemote.apk"
rm -f "$OUT"/*.idsig
ls -l "$OUT"
