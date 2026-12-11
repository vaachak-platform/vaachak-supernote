#!/usr/bin/env bash
# Build, verify and package a signed release of Vaachak for Supernote (same usage as tenseven-cosgrove).
#
#   bash tools/build-release.sh KEYSTORE ALIAS VERSION [VERSION_CODE]
#   bash tools/build-release.sh VERSION [VERSION_CODE]        (key from keystore.properties or VAACHAK_* variables)
#
# VERSION is MAJOR.MINOR.PATCH, for example 1.0.0. VERSION_CODE defaults to MAJOR*10000 + MINOR*100 + PATCH
# (1.0.0 -> 10000); it must be higher than any code already installed or published. The passwords come from
# VAACHAK_KEYSTORE_PASSWORD and VAACHAK_KEY_PASSWORD, or are asked for. The key password defaults to the
# keystore password. Nothing is written to the repository.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

usage() {
  sed -n '4,5p' "$0" | sed 's/^# *//' >&2
  exit 2
}

# Drop spaces pasted around an argument and expand a leading ~ (path names with inner spaces are kept).
clean_path() {
  local v="$1"
  v="${v#"${v%%[![:space:]]*}"}"; v="${v%"${v##*[![:space:]]}"}"
  case "$v" in '~') v="$HOME" ;; '~/'*) v="$HOME/${v#\~/}" ;; esac
  printf '%s' "$v"
}

if [[ $# -ge 3 ]]; then
  export VAACHAK_KEYSTORE="$(clean_path "$1")" VAACHAK_KEY_ALIAS="$(clean_path "$2")"
  shift 2
fi
[[ $# -ge 1 && $# -le 2 ]] || usage
version="${1#v}"
[[ "$version" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]] || { echo "ERROR: VERSION must look like 1.0.0, not '$version'." >&2; exit 2; }
code="${2:-$((BASH_REMATCH[1] * 10000 + BASH_REMATCH[2] * 100 + BASH_REMATCH[3]))}"
[[ "$code" =~ ^[0-9]+$ && "$code" -gt 1 ]] || { echo "ERROR: VERSION_CODE must be a number above 1." >&2; exit 2; }

if [[ -f keystore.properties ]]; then
  echo "Signing with: keystore.properties"
else
  [[ -n "${VAACHAK_KEYSTORE:-}" && -n "${VAACHAK_KEY_ALIAS:-}" ]] || usage
  [[ -f "$VAACHAK_KEYSTORE" ]] || { echo "ERROR: keystore not found: '$VAACHAK_KEYSTORE'" >&2; exit 2; }
  printf 'Signing with:\n  Keystore: %s\n  Alias:    %s\n  Version:  %s (code %s)\n' \
    "$VAACHAK_KEYSTORE" "$VAACHAK_KEY_ALIAS" "$version" "$code"
  if [[ -z "${VAACHAK_KEYSTORE_PASSWORD:-}" ]]; then
    read -r -s -p "Keystore password: " VAACHAK_KEYSTORE_PASSWORD
    echo
  fi
  export VAACHAK_KEYSTORE_PASSWORD
  export VAACHAK_KEY_PASSWORD="${VAACHAK_KEY_PASSWORD:-$VAACHAK_KEYSTORE_PASSWORD}"
fi

if ! git diff --quiet || ! git diff --cached --quiet; then
  echo "ERROR: Commit tracked source changes before packaging a release." >&2
  exit 2
fi

tasks=(:leisure:verifyRegisteredReleaseKey :leisure:testDebugUnitTest :leisure:assembleRelease :leisure:lintRelease)
./gradlew --no-daemon -Pvaachak.versionName="$version" -Pvaachak.versionCode="$code" "${tasks[@]}"

apk="$(find leisure/build/outputs/apk/release -maxdepth 1 -name "*-v$version-release.apk" -print -quit 2>/dev/null || true)"
[[ -n "$apk" ]] || { echo "ERROR: no signed release APK was produced; the key was not picked up." >&2; exit 1; }

# Verify before packaging: signature against the registered certificate, package, version, minSdk, not debuggable.
EXPECTED_VERSION_NAME="$version" EXPECTED_VERSION_CODE="$code" bash tools/verify-release-apks.sh "$apk"

name="VaachakSupernote-$version.apk"
out="${VAACHAK_RELEASE_DIR:-$HOME/Downloads/vaachak-supernote-release/$version}"
mkdir -p "$out"
cp "$apk" "$out/$name"
if [[ -f "docs/release/RELEASE_NOTES_$version.md" ]]; then
  cp "docs/release/RELEASE_NOTES_$version.md" "$out/RELEASE_NOTES.md"
else
  echo "NOTE: docs/release/RELEASE_NOTES_$version.md does not exist; no release notes copied."
fi
git rev-parse HEAD > "$out/SOURCE_COMMIT.txt"
if command -v shasum >/dev/null 2>&1; then sum=(shasum -a 256); else sum=(sha256sum); fi
(cd "$out" && "${sum[@]}" "$name" > SHA256SUMS)
printf 'Signed APK (version %s, code %s): %s\nSource commit: %s\n' "$version" "$code" "$out" "$(git rev-parse HEAD)"
echo "Install: adb install -r --no-streaming \"$out/$name\""
echo "Publish: gh release create v$version \"$out/$name\" \"$out/SHA256SUMS\" --target \"$(git rev-parse HEAD)\" --draft --title \"Vaachak for Supernote $version\" --notes-file \"$out/RELEASE_NOTES.md\""
