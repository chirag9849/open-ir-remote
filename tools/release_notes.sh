#!/usr/bin/env bash
# Writes the notes for a GitHub release: the version's CHANGELOG section, then the APK's
# SHA-256 checksum and its signing certificate, so people can check the file they downloaded.
# Usage: bash tools/release_notes.sh v0.1.0 build-out/OpenIRRemote.apk > notes.md
# Needs ANDROID_HOME with build-tools;35.0.1 (for apksigner).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TAG="${1:?Give the tag, for example v0.1.0}"
APK="${2:?Give the APK path}"
[ -n "${ANDROID_HOME:-}" ] || { echo "Set ANDROID_HOME to your Android SDK folder first. See docs/BUILDING.md." >&2; exit 1; }
[ -f "$APK" ] || { echo "Cannot find $APK." >&2; exit 1; }
APKSIGNER="$ANDROID_HOME/build-tools/35.0.1/apksigner"

REPO_URL="https://github.com/${GITHUB_REPOSITORY:-chirag9849/open-ir-remote}"
echo "Download \`$(basename "$APK")\` below and open it on an Android 8 or newer phone that has an IR blaster."
echo "The [setup guide]($REPO_URL/blob/main/docs/SETUP.md) walks through adding your first device."
echo
echo "## What is new in $TAG"
echo

# The CHANGELOG section: from the "## <tag> - ..." heading up to the next "## " heading.
# Blank lines at the start and end of the section are dropped.
SECTION="$(awk -v tag="$TAG" '
  /^## / { if (on) exit; if (index($0, "## " tag " ") == 1 || $0 == "## " tag) { on = 1; next } }
  on { print }
' "$ROOT/CHANGELOG.md" | sed -e '/./,$!d')"
[ -n "$SECTION" ] || { echo "CHANGELOG.md has no '## $TAG' section with text in it." >&2; exit 1; }
printf '%s\n' "$SECTION"

if command -v sha256sum >/dev/null; then SUM="$(sha256sum "$APK" | cut -d' ' -f1)"; else SUM="$(shasum -a 256 "$APK" | cut -d' ' -f1)"; fi
CERT="$("$APKSIGNER" verify --print-certs "$APK" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p' | head -n 1)"
[ -n "$CERT" ] || { echo "apksigner did not print a certificate for $APK" >&2; exit 1; }

cat <<EOF

## Check your download

- File: \`$(basename "$APK")\`
- SHA-256 of the file: \`$SUM\`
- SHA-256 of the signing certificate: \`$CERT\`

Every release is signed with the same certificate. Android only installs an update over an
existing install when the certificates match.
EOF
