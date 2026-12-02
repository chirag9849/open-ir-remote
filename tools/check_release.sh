#!/usr/bin/env bash
# Checks that a release tag matches the app and the changelog, before a release is built.
# Usage: bash tools/check_release.sh v0.1.0
# It fails when the tag is not "v" + versionName from app/AndroidManifest.xml, or when
# CHANGELOG.md has no "## v<version> - <date>" heading for that version, or when versionCode is not
# higher than in the previous v* tag (Android only installs an update with a higher versionCode).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TAG="${1:?Give the tag, for example v0.1.0}"
MANIFEST="$ROOT/app/AndroidManifest.xml"

NAME="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$MANIFEST" | head -n 1)"
CODE="$(sed -n 's/.*android:versionCode="\([^"]*\)".*/\1/p' "$MANIFEST" | head -n 1)"
fail() { echo "Release check failed: $*" >&2; exit 1; }

[ -n "$NAME" ] || fail "no android:versionName in $MANIFEST"
[[ "$CODE" =~ ^[1-9][0-9]*$ ]] || fail "android:versionCode must be a whole number above 0, not '$CODE'"
[ "$TAG" = "v$NAME" ] || fail "the tag is $TAG but the app says versionName $NAME. Change one so they match."

HEADING="$(grep -E "^## v${NAME//./\\.}( |$)" "$ROOT/CHANGELOG.md" | head -n 1 || true)"
[ -n "$HEADING" ] || fail "CHANGELOG.md has no '## v$NAME' heading."
[[ "$HEADING" =~ ^"## v$NAME - "[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] \
  || fail "the CHANGELOG.md heading is '$HEADING'. Write it as '## v$NAME - YYYY-MM-DD'."

# The newest earlier v* tag in this commit's history, other than the tag being checked.
PREV="$(git -C "$ROOT" describe --tags --abbrev=0 --match 'v*' --exclude "$TAG" HEAD 2>/dev/null || true)"
if [ -n "$PREV" ]; then
  PREV_CODE="$(git -C "$ROOT" show "$PREV:app/AndroidManifest.xml" | sed -n 's/.*android:versionCode="\([^"]*\)".*/\1/p' | head -n 1)"
  [[ "$PREV_CODE" =~ ^[0-9]+$ ]] || fail "cannot read versionCode from $PREV"
  [ "$CODE" -gt "$PREV_CODE" ] \
    || fail "versionCode is $CODE, the same as or lower than $PREV ($PREV_CODE). Raise android:versionCode."
  PREV_NOTE=", above $PREV ($PREV_CODE)"
else
  PREV_NOTE=" (no earlier v* tag found to compare with)"
fi

echo "Release check passed: $TAG, versionCode $CODE$PREV_NOTE, '$HEADING'."
