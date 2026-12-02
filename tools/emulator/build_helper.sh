#!/usr/bin/env bash
# Builds the test-only helper app (tools/emulator/helper) used by tools/emulator_test.sh.
# It sets the clipboard and adds an "EmuTest files" folder to the system file picker.
# Signed with a throwaway key; it is never released. Needs the same SDK parts as tools/build_apk.sh.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="${OUT:-$ROOT/build-out}"
: "${ANDROID_HOME:?Set ANDROID_HOME first}"
BT="$ANDROID_HOME/build-tools/35.0.1"
AJ="$ANDROID_HOME/platforms/android-35/android.jar"
H="$ROOT/tools/emulator/helper"
W="$(mktemp -d)"
trap 'rm -rf "$W"' EXIT
mkdir -p "$OUT" "$W/obj" "$W/dex"
SRC=()
while IFS= read -r -d '' f; do SRC+=("$f"); done < <(find "$H/src" -name '*.java' -print0)
javac -encoding UTF-8 --release 11 -classpath "$AJ" -d "$W/obj" "${SRC[@]}"
(cd "$W/obj" && jar cf "$W/classes.jar" .)
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$AJ" --output "$W/dex" "$W/classes.jar"
"$BT/aapt2" link --manifest "$H/AndroidManifest.xml" -I "$AJ" --min-sdk-version 26 --target-sdk-version 34 --debug-mode -o "$W/base.apk"
cp "$W/dex/classes.dex" "$W/classes.dex"
(cd "$W" && jar uf base.apk classes.dex)
"$BT/zipalign" -f 4 "$W/base.apk" "$W/aligned.apk"
keytool -genkeypair -keystore "$W/k.jks" -storepass helper-only -keypass helper-only -alias h \
  -keyalg RSA -keysize 2048 -validity 30 -dname "CN=Emulator test helper" >/dev/null 2>&1
"$BT/apksigner" sign --ks "$W/k.jks" --ks-pass pass:helper-only --ks-key-alias h --out "$OUT/EmuTestHelper.apk" "$W/aligned.apk"
rm -f "$OUT"/*.idsig
ls -l "$OUT/EmuTestHelper.apk"
