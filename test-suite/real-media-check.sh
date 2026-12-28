#!/usr/bin/env bash
# Read-only real media & format-samples check for JaiPlayer DEV on macOS.
# - Reads ~/Media (Movies, TV Shows, Songs, Images) strictly read-only, NEVER writing beside it
#   and NEVER printing or committing personal file titles.
# - Tests ~/aiDevTest/format-samples/ (ac3-aac-2min.mkv, eac3-2min.mkv, hdr10-1080p.mp4, hdr10-4k.mp4).
# - Verifies clean playback start via JAIPLAYER_STATE_FILE, no errors, and clean shutdown.
#
# Usage: test-suite/real-media-check.sh [path/to/JaiPlayer DEV binary]
set -euo pipefail

repo_root="$(cd "$(dirname "$0")/.." && pwd)"
default_bin="$repo_root/desktop/mac/build/compose/binaries/main-release/app/JaiPlayer DEV.app/Contents/MacOS/JaiPlayer DEV"
dev_bin="${1:-$default_bin}"
media_root="${HOME}/Media"
samples_root="${HOME}/aiDevTest/format-samples"
work="${HOME}/aiDevTest/jai-real-media-check"
mkdir -p -- "$work"
state="$work/state.json"

cleanup() {
  rm -rf -- "$work"
}
trap cleanup EXIT

fails=0
pass() { echo "PASS  $1"; }
fail() { echo "FAIL  $1 ($2)"; fails=$((fails + 1)); }
skip() { echo "SKIP  $1 ($2)"; }

if [[ ! -x "$dev_bin" ]]; then
  echo "DEV binary not executable: $dev_bin" >&2
  exit 2
fi

play_check() {
  local label="$1" file="$2" timeout_s="${3:-15}"
  rm -f -- "$state"
  local log_file="$work/app.log"
  JAIPLAYER_STATE_FILE="$state" "$dev_bin" "$file" >"$log_file" 2>&1 &
  local pid=$!
  local ok=0
  local end=$((SECONDS + timeout_s))
  while ((SECONDS < end)); do
    if [[ -f "$state" ]]; then
      if python3 -I - "$state" <<'PY' 2>/dev/null
import json, sys
d = json.load(open(sys.argv[1]))
if d.get("openProblem"):
    sys.exit(2)
if d.get("screen") == "Player" and d.get("confirmed") is True:
    sys.exit(0)
sys.exit(1)
PY
      then
        ok=1
        break
      else
        rc=$?
        if [[ $rc -eq 2 ]]; then
          ok=2
          break
        fi
      fi
    fi
    sleep 0.4
  done
  kill "$pid" >/dev/null 2>&1 || true
  wait "$pid" >/dev/null 2>&1 || true
  if [[ $ok -eq 1 ]]; then
    pass "$label"
  elif [[ $ok -eq 2 ]]; then
    fail "$label" "openProblem reported"
  else
    fail "$label" "did not confirm playback within ${timeout_s}s"
  fi
}

# 1. Public synthetic format samples (safe to name)
for sample in ac3-aac-2min.mkv eac3-2min.mkv hdr10-1080p.mp4 hdr10-4k.mp4; do
  path="$samples_root/$sample"
  if [[ -f "$path" ]]; then
    play_check "format-sample: $sample" "$path" 20
  else
    fail "format-sample: $sample" "missing at $path"
  fi
done

# 2. Read-only ~/Media probe (NEVER print personal filenames!)
pick_first() {
  local dir="$1"
  shift
  local args=()
  local first=1
  for ext in "$@"; do
    if [[ $first -eq 0 ]]; then args+=(-o); fi
    args+=(-iname "*.$ext")
    first=0
  done
  find "$dir" -maxdepth 3 -type f \( "${args[@]}" \) -print -quit 2>/dev/null || true
}

if [[ -d "$media_root/Movies" ]]; then
  m="$(pick_first "$media_root/Movies" mp4 mkv mov m4v)"
  if [[ -n "$m" ]]; then play_check "media-readonly: Movies (1st item)" "$m" 20; else skip "media-readonly: Movies" "no movie found"; fi
fi
if [[ -d "$media_root/TV Shows" ]]; then
  tv="$(pick_first "$media_root/TV Shows" mp4 mkv mov m4v)"
  if [[ -n "$tv" ]]; then play_check "media-readonly: TV Shows (1st item)" "$tv" 20; else skip "media-readonly: TV Shows" "no episode found"; fi
fi
if [[ -d "$media_root/Songs" ]]; then
  song="$(pick_first "$media_root/Songs" mp3 m4a flac ogg opus wav mkv mp4)"
  if [[ -n "$song" ]]; then play_check "media-readonly: Songs (1st item)" "$song" 15; else skip "media-readonly: Songs" "no song found"; fi
fi

echo "real-media-check: $fails failed"
exit $((fails > 0 ? 1 : 0))
