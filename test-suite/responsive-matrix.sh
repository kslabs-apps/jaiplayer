#!/usr/bin/env bash
# Permanent responsive UI matrix runner for JaiPlayer on canonical AVD ks-phone-36.
# Always resets wm size, wm density, font_scale, and rotation on exit.
#
# Usage: test-suite/responsive-matrix.sh [serial]
# Never touches real devices or the living-room TV (192.168.1.7).
set -euo pipefail

script_dir="$(cd "$(dirname "$0")" && pwd)"
serial="${1:-emulator-5554}"
pkg="com.ks.jaiplayer.dev"
activity="com.ks.jaiplayer.android.MainActivity"
out_dir="${JAI_MATRIX_OUT:-$HOME/aiDevTest/jai-matrix}"
mkdir -p -- "$out_dir"

if [[ "$serial" != emulator-* ]]; then
  echo "Refusing non-emulator serial: $serial" >&2
  exit 1
fi

adb_s() { adb -s "$serial" "$@"; }

cleanup() {
  local rc=$?
  adb_s shell cmd locale set-app-locales "$pkg" --locales "" >/dev/null 2>&1 || true
  adb_s shell wm user-rotation free >/dev/null 2>&1 || true
  adb_s shell wm size reset >/dev/null 2>&1 || true
  adb_s shell wm density reset >/dev/null 2>&1 || true
  adb_s shell settings put system font_scale 1.0 >/dev/null 2>&1 || true
  adb_s shell settings put system accelerometer_rotation 1 >/dev/null 2>&1 || true
  adb_s shell settings put system user_rotation 0 >/dev/null 2>&1 || true
  exit "$rc"
}
trap cleanup EXIT

# Profiles: name|width_px|height_px|density_dpi
profiles=(
  "360x640dp|720|1280|320"
  "360x800dp|720|1600|320"
  "393x852dp|1179|2556|480"
  "412x915dp|1080|2400|420"
  "pixel11|1080|2424|420"
  "idea-tab-pro|1840|2944|340"
)

fails=0
checks=0

capture_and_check() {
  local tag="$1" sw="$2" sh="$3" dpi="$4" expect_landscape="${5:-0}"
  local xml="$out_dir/${tag}.xml"
  adb_s shell uiautomator dump /sdcard/jai-dump.xml >/dev/null 2>&1
  adb_s pull /sdcard/jai-dump.xml "$xml" >/dev/null 2>&1
  adb_s shell rm -f /sdcard/jai-dump.xml >/dev/null 2>&1
  adb_s exec-out screencap -p > "$out_dir/${tag}.png"

  # Read the actual captured screenshot pixel dimensions (handles portrait-locked screens and dialog windows).
  local actual_dims
  actual_dims="$(python3 - "$out_dir/${tag}.png" "$sw" "$sh" <<'PY'
import struct, sys
try:
    with open(sys.argv[1], "rb") as f:
        sig = f.read(24)
    w, h = struct.unpack(">II", sig[16:24])
    print(w, h)
except Exception:
    print(sys.argv[2], sys.argv[3])
PY
)"
  read -r aw ah <<< "$actual_dims"

  local extra=()
  if [[ "$expect_landscape" == "1" ]]; then
    extra+=(--expect-landscape)
  fi

  checks=$((checks + 1))
  if python3 "$script_dir/check-dump.py" ${extra[@]+"${extra[@]}"} "$xml" "$aw" "$ah" "$dpi"; then
    echo "PASS  $tag (${aw}x${ah})"
  else
    echo "FAIL  $tag (${aw}x${ah})"
    fails=$((fails + 1))
  fi
}

open_settings_if_present() {
  local xml="$1"
  python3 - "$xml" <<'PY' 2>/dev/null || return 1
import re, sys, xml.etree.ElementTree as ET
tree = ET.parse(sys.argv[1])
for node in tree.iter("node"):
    cd = (node.attrib.get("content-desc") or "").strip().lower()
    if cd in ("settings", "सेटिंग्स"):
        m = re.fullmatch(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", node.attrib.get("bounds", ""))
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit(0)
sys.exit(1)
PY
}

run_profile() {
  local name="$1" w="$2" h="$3" dpi="$4" font_scale="$5" rot="$6" lang="$7"
  local sw="$w" sh="$h"
  local expect_landscape=0
  if [[ "$rot" == "1" ]]; then
    sw="$h"
    sh="$w"
    expect_landscape=1
    adb_s shell wm size "${w}x${h}"
    adb_s shell wm density "$dpi"
    adb_s shell settings put system accelerometer_rotation 0
    adb_s shell settings put system user_rotation 1
    adb_s shell wm user-rotation lock 1 >/dev/null 2>&1 || true
  else
    adb_s shell wm size "${w}x${h}"
    adb_s shell wm density "$dpi"
    adb_s shell settings put system accelerometer_rotation 0
    adb_s shell settings put system user_rotation 0
    adb_s shell wm user-rotation lock 0 >/dev/null 2>&1 || true
  fi
  adb_s shell settings put system font_scale "$font_scale"
  adb_s shell cmd locale set-app-locales "$pkg" --locales "$lang" >/dev/null 2>&1 || true
  adb_s shell am force-stop "$pkg" >/dev/null 2>&1 || true
  adb_s shell am start -W -n "$pkg/$activity" >/dev/null 2>&1
  sleep 2

  local tag="${name}-${lang}-fs${font_scale}-r${rot}-home"
  capture_and_check "$tag" "$sw" "$sh" "$dpi" "$expect_landscape"

  local coords
  if coords="$(open_settings_if_present "$out_dir/${tag}.xml")"; then
    read -r sx sy <<< "$coords"
    adb_s shell input tap "$sx" "$sy"
    sleep 1
    capture_and_check "${name}-${lang}-fs${font_scale}-r${rot}-settings" "$sw" "$sh" "$dpi" "$expect_landscape"
    adb_s shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
  fi
}

expected_checks=$(( ${#profiles[@]} * 5 * 2 ))

for p in "${profiles[@]}"; do
  IFS='|' read -r name w h dpi <<< "$p"
  for lang in en hi; do
    for fs in 1.0 1.3; do
      run_profile "$name" "$w" "$h" "$dpi" "$fs" 0 "$lang"
    done
  done
  # Landscape pass at 1.0 in EN
  run_profile "$name" "$w" "$h" "$dpi" 1.0 1 en
done

if (( checks < expected_checks )); then
  echo "FAIL  executed $checks checks, expected at least $expected_checks" >&2
  exit 1
fi

echo "responsive-matrix: $checks checks, $fails failed (shots in $out_dir)"
exit $((fails > 0 ? 1 : 0))
