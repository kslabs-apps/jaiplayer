#!/usr/bin/env bash
# One command reruns JaiPlayer's device checks on the Android devices (owner rule 2026-12-06: no hand tests; every check is code).
#   scripts/device-checks.sh [apk-folder]      installs the DEV apk from the folder first, when given
# Needs adb, the device-screen-crawl skill (../ks-suite-private, ~/.gemini/config, or ~/.claude) and the DEV build. Each check prints PASS or FAIL;
# the exit code is 1 when any failed. Devices come from the environment: TV_SERIAL and PHONE_SERIAL, or TV_MODEL and
# PHONE_MODEL (a part of the line `adb devices -l` prints); one that is not set is skipped. Test files go to aiDevTest only.
# The Windows laptop runs scripts/windows/jp-checks.ps1; the Mac runs scripts/mac-checks.sh.
set -u
root="$(cd "$(dirname "$0")/.." && pwd)"
find_crawl_lib() {
  local p
  for p in \
    "$root/../ks-suite-private/skills/device-screen-crawl/scripts/crawl-lib.sh" \
    "$HOME/.gemini/config/skills/device-screen-crawl/scripts/crawl-lib.sh" \
    "$HOME/.claude/skills/device-screen-crawl/scripts/crawl-lib.sh"; do
    if [ -f "$p" ]; then printf '%s\n' "$p"; return 0; fi
  done
  echo "crawl-lib.sh not found in ../ks-suite-private, ~/.gemini/config, or ~/.claude" >&2
  return 1
}
CRAWL_LIB="$(find_crawl_lib)" || exit 1
export CRAWL_LIB
export ANDROID_HOME="${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' "$root/local.properties" 2>/dev/null)}"
export PATH="$PATH:${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}/platform-tools"
stamp="$(date +%Y%m%d-%H%M%S)"; out_root="${OUT_ROOT:-$root/build/device-checks/$stamp}"
fails=0
check() { # check NAME command…
  local name="$1"; shift
  if "$@" >"$out_root/$name.log" 2>&1; then echo "PASS  $name"; else echo "FAIL  $name  (see $out_root/$name.log)"; fails=$((fails + 1)); fi
}
mkdir -p "$out_root"
serial_of() { [ -n "$1" ] || return 0; adb devices -l | awk -v m="$1" 'NR > 1 && index($0, m) {print $1; exit}'; }
TV="${TV_SERIAL:-$(serial_of "${TV_MODEL:-}")}"; PHONE="${PHONE_SERIAL:-$(serial_of "${PHONE_MODEL:-}")}"
# "skip" leaves that device out (one device at a time, freed as soon as it is done).
[ "$TV" = skip ] && TV=""; [ "$PHONE" = skip ] && PHONE=""

if [ -n "${1:-}" ]; then
  for apk in "$1"/*android*.apk; do [ -n "$PHONE" ] && check "install-phone" adb -s "$PHONE" install -r "$apk"; done
  for apk in "$1"/*google-tv*.apk; do [ -n "$TV" ] && check "install-tv" adb -s "$TV" install -r "$apk"; done
fi

# A fresh DEV install has not been given the media permissions, and the app asks for them only when a file is opened:
# the crawl would stop on the system's question (2026-12-14, "LEFT_THE_APP" on open-file). Grant them to the DEV app only.
for dev in "$TV" "$PHONE"; do
  [ -n "$dev" ] || continue
  for perm in READ_MEDIA_AUDIO READ_MEDIA_VIDEO; do adb -s "$dev" shell pm grant com.ks.jaiplayer.dev "android.permission.$perm" 2>/dev/null || true; done
done

# A 1-minute colour-bar clip with sound, made here; it goes to aiDevTest only.
clip="$out_root/jp-test-clip.mp4"
ffmpeg -loglevel error -y -f lavfi -i testsrc=duration=60:size=640x360:rate=24 -f lavfi -i sine=frequency=440:duration=60 -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest "$clip" || exit 1

# Sets w and focus of the guard that calls it. While an app starts no window has the focus ("null", seen on the real TV
# after a cold start, 2026-12-19): wait up to 10 s for one. Nothing is sent meanwhile.
read_focus() {
  local n
  for n in $(seq 1 20); do
    w="$(A shell dumpsys window)"; focus="$(grep -m1 mCurrentFocus <<<"$w")"
    case "$focus" in *"=null"*|"") sleep 0.5;; *) return 0;; esac
  done
}

if [ -n "$TV" ]; then
  check "tv-plays" env ADB_SERIAL="$TV" OUT="$out_root/tv-plays-shots" "$root/scripts/plays.sh" "$clip"   # also puts the clip where the crawl opens it
  tv_pass() { # tv_pass LANG OUTDIR: one D-pad crawl pass (Home, Settings, Check for updates twice, Open file with the clip, the player)
    ( export ADB_SERIAL="$TV" LANG_CODE="$1" OUT="$out_root/tv-$1"; source "$root/scripts/jaiplayer-tv-crawl.sh"; crawl_start; crawl_pass; crawl_end )
  }
  tv_language() { # tv_language hindi|system: Settings, then the Language drop-down (JP-031) by D-pad: OK opens it on the
    # chosen value (list: system, English, Hindi), Up and Down move, OK picks and closes it, Back closes Settings.
    ( export ADB_SERIAL="$TV" LANG_CODE=en OUT="$out_root/tv-lang"; source "$root/scripts/jaiplayer-tv-crawl.sh"; mkdir -p "$OUT"; FAILS=0
      # The drop-down's list is the app's own pop-up window: allowed only while the focused app is the DEV app.
      guard_focus() {
        local w focus; read_focus
        case "$focus" in *"$PKG"*) return 0;; esac
        case "$focus" in *"Pop-Up Window"*) grep -m1 mFocusedApp <<<"$w" | grep -q "$PKG/" && return 0;; esac
        echo "STOP: the window in front is not $PKG or its pop-up, so nothing is tapped: $focus" >&2; exit 3
      }
      A shell am force-stop "$PKG"; A shell am start -n "$ACTIVITY" >/dev/null; sleep 3
      k UP UP UP UP UP CENTER; sleep 1   # Settings, focus on the Language drop-down
      k CENTER; sleep 1                  # the list opens on the chosen value
      case "$1" in hindi) k DOWN DOWN;; system) k UP UP;; esac
      k CENTER; sleep 1; shot "language-$1"; k BACK )
  }
  check "tv-english-crawl" tv_pass en
  check "tv-language-hindi" tv_language hindi; check "tv-hindi-crawl" tv_pass hi
  check "tv-language-system" tv_language system   # leave the device on its own language
else
  echo "SKIP  tv (no Google TV: set TV_SERIAL or TV_MODEL)"
fi

if [ -n "$PHONE" ]; then
  phone_pass() { ( export ADB_SERIAL="$PHONE" LANG_CODE="$1" OUT="$out_root/phone-$1"; "$root/scripts/jaiplayer-crawl.sh" ); }
  phone_language() { # phone_language hindi|system: Settings, then the language row by its label, then Close (touch taps, guarded)
    ( export ADB_SERIAL="$PHONE" LANG_CODE=en OUT="$out_root/phone-lang" PKG=com.ks.jaiplayer.dev ACTIVITY=com.ks.jaiplayer.dev/com.ks.jaiplayer.android.MainActivity ALLOW="JaiPlayer,DEV"
      source "$CRAWL_LIB"; crawl_start
      # The Language drop-down's list is the app's own pop-up window over its activity: allowed only while the focused
      # app is the DEV app; anything else stops the run as before.
      guard_focus() {
        local w focus; read_focus
        case "$focus" in *"$PKG"*) return 0;; esac
        case "$focus" in *"Pop-Up Window"*) grep -m1 mFocusedApp <<<"$w" | grep -q "$PKG/" && return 0;; esac
        echo "STOP: the window in front is not $PKG or its pop-up, so nothing is tapped: $focus" >&2
        printf 'LEFT_THE_APP\t%s\t-\t-\n' "tap-guard" >> "$OUT/findings.tsv"; exit 3
      }
      A shell am force-stop "$PKG"; A shell am start -n "$ACTIVITY" >/dev/null; sleep 2
      tap "Settings" || tap "सेटिंग"
      # Language is a drop-down showing its value (JP-031): open it by that value, then pick.
      if [ "$1" = hindi ]; then tap "System language" && tap "हिंदी"; else tap "हिंदी" && tap "सिस्टम की भाषा"; fi
      local picked=$?
      tap "Close" || tap "बंद करें"
      return $picked )
  }
  check "phone-plays" env ADB_SERIAL="$PHONE" OUT="$out_root/phone-plays-shots" "$root/scripts/plays.sh" "$clip"
  check "phone-english-crawl" phone_pass en
  check "phone-language-hindi" phone_language hindi; check "phone-hindi-crawl" phone_pass hi
  check "phone-language-system" phone_language system
else
  echo "SKIP  phone (no phone: set PHONE_SERIAL or PHONE_MODEL)"
fi
echo "device checks: $fails failed. Logs and screenshots: $out_root"
[ "$fails" -eq 0 ]
