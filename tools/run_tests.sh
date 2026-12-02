#!/usr/bin/env bash
# Runs the IR code tests. Needs only a JDK (11 or newer); no Android SDK.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
W="$(mktemp -d)"
trap 'rm -rf "$W"' EXIT
javac -encoding UTF-8 --release 11 -d "$W" \
  "$ROOT/app/src/org/openirremote/Code.java" \
  "$ROOT/app/src/org/openirremote/FlipperFile.java" \
  "$ROOT/app/src/org/openirremote/PowerNames.java" \
  "$ROOT/tests/CodeTest.java"
java -cp "$W" CodeTest
