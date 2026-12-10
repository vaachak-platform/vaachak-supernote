#!/usr/bin/env bash
# Screenshots for release notes, README and the GitHub release page. Modelled on Vaachak OS's
# tools/x4_screenshot.py and docs/screens.txt.
#
#   tools/supernote_screenshots.sh render [OUT]   Draw every screen in docs/screens.txt at A5X size
#                                                 (1404 x 1872) with sample public-domain books, using
#                                                 Robolectric. No device needed. Default OUT: screenshots/release
#   tools/supernote_screenshots.sh device [OUT]   Walk the same list on a Supernote over USB: open each
#                                                 screen, press Enter, and the screen is pulled with
#                                                 `adb exec-out screencap`. Type s to skip a screen.
#   tools/supernote_screenshots.sh shot NAME [OUT]  One screenshot of whatever is on the device now.
#
# Device mode needs adb and a Supernote with USB debugging (sideloading) on. Some Supernote
# firmware refuses adb shell commands, screencap included; then use render mode, or the
# Supernote's own screenshot and copy the files from the device's Screenshot folder.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
tour="$repo_root/docs/screens.txt"
mode="${1:-render}"

screens() { grep -v '^\s*#' "$tour" | grep -v '^\s*$'; }

capture() { # NAME OUT
  local file="$2/$1.png"
  if ! adb exec-out screencap -p > "$file.part" || [[ ! -s "$file.part" ]]; then
    rm -f "$file.part"
    echo "ERROR: the device refused screencap. Use render mode or the Supernote's own screenshot." >&2
    return 1
  fi
  mv "$file.part" "$file"
  echo "saved $file"
}

case "$mode" in
  render)
    out="$(mkdir -p "${2:-$repo_root/screenshots/release}" && cd "${2:-$repo_root/screenshots/release}" && pwd -P)"
    (cd "$repo_root" && ./gradlew :leisure:testDebugUnitTest --tests '*ReleaseScreenshots*' \
      -Pvaachak.screenshots="$out" --rerun -q)
    ls -1 "$out"/*.png
    missing=0
    while IFS='|' read -r name _; do
      name="$(echo "$name" | xargs)"
      [[ "$name" == 10-book-reader ]] && continue
      [[ -f "$out/$name.png" ]] || { echo "missing: $name" >&2; missing=1; }
    done < <(screens)
    exit "$missing"
    ;;
  device)
    command -v adb >/dev/null || { echo "ERROR: adb not found" >&2; exit 1; }
    out="${2:-$repo_root/screenshots/release}"
    mkdir -p "$out"
    adb get-state >/dev/null || { echo "ERROR: no device. Plug in the Supernote and allow USB debugging." >&2; exit 1; }
    while IFS='|' read -r name what; do
      name="$(echo "$name" | xargs)"; what="$(echo "$what" | xargs)"
      printf '%s: open "%s", then press Enter (s to skip) ' "$name" "$what"
      read -r answer < /dev/tty
      [[ "$answer" == s ]] && continue
      sleep 1 # let the e-ink refresh finish
      capture "$name" "$out"
    done < <(screens)
    ;;
  shot)
    [[ $# -ge 2 ]] || { echo "usage: $0 shot NAME [OUT]" >&2; exit 2; }
    out="${3:-.}"; mkdir -p "$out"
    capture "$2" "$out"
    ;;
  *)
    sed -n '2,17p' "$0" | sed 's/^# \{0,1\}//'
    exit 2
    ;;
esac
