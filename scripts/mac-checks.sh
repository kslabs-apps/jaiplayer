#!/usr/bin/env bash
# JaiPlayer DEV build checks on the Mac, run as-is (owner rule 2026-12-06: no hand tests). Prints PASS, FAIL or SKIP per check; exits 1 when any failed.
#   scripts/mac-checks.sh <the DEV .dmg>
# Installs the DEV app into ~/Applications/aiDevTest and nowhere else (the guards of ks-streamflix's install-mac-dev.sh: the only removal is the exact
# app folder there; nothing in /Applications). Test files live in ~/aiDevTest/jp-mac-checks. The app is started through its binary with
# JAIPLAYER_STATE_FILE set, a DEV-only hook (StateReport.kt) that writes what is on screen to that file.
set -euo pipefail
dmg="${1:?usage: mac-checks.sh <dmg>}"
[[ -f "$dmg" ]] || { echo "not a file: $dmg" >&2; exit 1; }
app_name="KS JaiPlayer DEV.app"; bundle_id="com.ks.jaiplayer.dev"
home="${HOME:?HOME is not set}"
[[ "$home" == /Users/* && "$home" != *".."* ]] || { echo "unexpected HOME: $home" >&2; exit 1; }
dest="$home/Applications/aiDevTest"; target="$dest/$app_name"
work="$home/aiDevTest/jp-mac-checks"
[[ "$dest" != "/Applications"* && "$target" == "$dest/$app_name" && "$app_name" == *.app && "$app_name" != */* ]] || { echo "bad destination" >&2; exit 1; }
[[ "$work" == "$home/aiDevTest/jp-mac-checks" ]] || { echo "bad work folder" >&2; exit 1; }
mkdir -p -- "$dest" "$work"
state="$work/state.json"
fails=0
pass() { echo "PASS  $1"; }
fail() { echo "FAIL  $1  ($2)"; fails=$((fails + 1)); }
skip() { echo "SKIP  $1  ($2)"; }

# --- install (mount read-only, check the bundle id, replace only the exact app folder) ---
plist="$(mktemp -t ksmount)"; mount_point=""
cleanup() {
    stop_app
    if [[ -n "$mount_point" && -d "$mount_point" ]]; then hdiutil detach "$mount_point" -quiet || hdiutil detach -force "$mount_point" -quiet || true; fi
    rm -f -- "${plist:?}"
}
stop_app() { pkill -f "$target/Contents/MacOS" 2>/dev/null || true; sleep 1; }
trap cleanup EXIT
stop_app
hdiutil attach -plist -nobrowse -readonly -noverify "$dmg" > "$plist"
mount_point="$(python3 -I - "$plist" <<'PY'
import plistlib, sys
with open(sys.argv[1], 'rb') as f:
    points = [e["mount-point"] for e in plistlib.load(f)["system-entities"] if "mount-point" in e]
if len(points) != 1: sys.exit("expected exactly one mount point, got %r" % points)
print(points[0])
PY
)"
[[ -n "$mount_point" && -d "$mount_point" && "$mount_point" == /Volumes/* ]] || { echo "unexpected mount point" >&2; exit 1; }
source_app="$mount_point/$app_name"
[[ -d "$source_app" ]] || { echo "the disk image has no '$app_name'" >&2; exit 1; }
found_id="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$source_app/Contents/Info.plist")"
[[ "$found_id" == "$bundle_id" ]] || { echo "bundle id is '$found_id', expected '$bundle_id'" >&2; exit 1; }
if [[ -e "$target" || -L "$target" ]]; then
    [[ -d "$target" && ! -L "$target" && "$(dirname -- "$target")" == "$dest" && "$(basename -- "$target")" == "$app_name" ]] || { echo "refusing to remove $target" >&2; exit 1; }
    rm -rf -- "${target:?}"
fi
ditto "$source_app" "$target"
xattr -dr com.apple.quarantine "$target" 2>/dev/null || true
[[ "$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$target/Contents/Info.plist")" == "$bundle_id" ]] && pass "install: $app_name ($bundle_id) in ~/Applications/aiDevTest" || fail "install" "bundle id"

bin="$(ls "$target/Contents/MacOS" | head -1)"
[[ -n "$bin" ]] || { echo "no binary in $target/Contents/MacOS" >&2; exit 1; }
launch() { rm -f -- "${state:?}"; JAIPLAYER_STATE_FILE="$state" "$target/Contents/MacOS/$bin" "$@" >"$work/app.log" 2>&1 & }
field() { python3 -I -c 'import json,sys; d=json.load(open(sys.argv[1])); v=d.get(sys.argv[2]); print("" if v is None else v)' "$state" "$1" 2>/dev/null || true; }
# until SECONDS field value: waits for state[field] == value
until_is() { local end=$((SECONDS + $1)); while ((SECONDS < end)); do [[ -f "$state" && "$(field "$2")" == "$3" ]] && return 0; sleep 0.3; done; return 1; }

# --- test files (aiDevTest only) ---
echo "abc  file" > "$work/SHA256SUMS"
clip="$work/clip.mp4"
if [[ ! -f "$clip" ]]; then
    ffmpeg -loglevel error -y -f lavfi -i testsrc=duration=20:size=320x180:rate=24 -f lavfi -i sine=frequency=440:duration=20 -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest "$clip" 2>/dev/null || clip=""
fi

# --- checks ---
launch
if until_is 30 screen Home; then pass "launch: the app starts and reports Home"; else fail "launch" "no Home state in 30 s; see $work/app.log"; fi
stop_app

launch "$work/no-such-file.mkv"
if until_is 30 openProblem NotFound && [[ "$(field screen)" == "Home" && "$(field openProblemName)" == *no-such-file* ]]; then pass "JP-026 a missing command-line path says it can't be found and the app stays on Home"; else fail "JP-026" "state: $(cat "$state" 2>/dev/null)"; fi
stop_app

launch "$work/SHA256SUMS"
t0=$SECONDS
if until_is 12 openProblem CannotPlay && [[ "$(field screen)" == "Home" ]]; then pass "JP-025 a non-media file gives Can't play (in $((SECONDS - t0)) s) and the screen stays Home"; else fail "JP-025" "state: $(cat "$state" 2>/dev/null)"; fi
if [[ -n "$clip" ]]; then
    # the dialog is up: the file goes to the running app the way Finder's Open With does it (macOS sends an open-file event, not arguments)
    open -a "$target" "$clip"
    if until_is 25 screen Player && [[ -z "$(field openProblem)" ]]; then pass "JP-027 a valid file opened through Open With closes the Can't play message and plays"; else fail "JP-027" "state: $(cat "$state" 2>/dev/null)"; fi
else skip "JP-027 second launch with a valid file" "ffmpeg could not make a test clip"; fi
stop_app

skip "JP-028 only a file that played goes to Recent files" "the state file does not report Recent files; unit-tested in OpenProblemTest"
skip "JP-024 Check for updates answer visible at 600x450; window minimum at every scale" "needs a screen; unit-tested in CheckForUpdatesTest and FullScreenMemoryTest"
echo "mac-checks: $fails failed"
exit $((fails > 0 ? 1 : 0))
