#!/usr/bin/env bash
# Runs the plain-Java tests: the IR codes (tests/CodeTest.java) and the voice link's WebSocket frames
# and signature check (tests/org/openirremote/LinkTest.java). Needs only a JDK (11 or newer); no
# Android SDK. tests/stubs holds a stand-in for the one Android class those files use.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
W="$(mktemp -d)"
trap 'rm -rf "$W"' EXIT
S="$ROOT/app/src/org/openirremote"
javac -encoding UTF-8 --release 11 -d "$W" \
  "$S/Code.java" "$S/FlipperFile.java" "$S/PowerNames.java" "$S/WsClient.java" "$S/Signature.java" \
  "$ROOT/tests/stubs/android/util/Base64.java" \
  "$ROOT/tests/CodeTest.java" "$ROOT/tests/org/openirremote/LinkTest.java"
java -cp "$W" CodeTest
java -cp "$W" org.openirremote.LinkTest
