#!/usr/bin/env bash
# JaiPlayer DEV screen crawl on an Android phone or TV (device-screen-crawl skill). Usage: ADB_SERIAL=… OUT=… LANG_CODE=en|hi scripts/jaiplayer-crawl.sh
set -u
export PKG=com.ks.jaiplayer.dev ACTIVITY=com.ks.jaiplayer.dev/com.ks.jaiplayer.android.MainActivity
export LANG_EN=$(cd "$(dirname "$0")/.." && pwd)/shared/src/commonMain/lang/en.json LANG_HI=$(cd "$(dirname "$0")/.." && pwd)/shared/src/commonMain/lang/hi.json
export ALLOW="JaiPlayer,DEV,KS"
if [ -z "${CRAWL_LIB:-}" ]; then
  for p in "$(cd "$(dirname "$0")/../.." && pwd)/ks-suite-private/skills/device-screen-crawl/scripts/crawl-lib.sh" "$HOME/.gemini/config/skills/device-screen-crawl/scripts/crawl-lib.sh" "$HOME/.claude/skills/device-screen-crawl/scripts/crawl-lib.sh"; do
    if [ -f "$p" ]; then CRAWL_LIB="$p"; break; fi
  done
fi
source "${CRAWL_LIB:?crawl-lib.sh not found}"
t() { tap "$1" || tap "$2"; }
# "Open file" and "Open series" open Android's own picker: that is the expected result, not leaving the app.
shot_picker() { local n="$1"; sleep 1.2; A exec-out screencap -p > "$OUT/$n.png"; A shell uiautomator dump /sdcard/crawl.xml >/dev/null 2>&1; A pull -q /sdcard/crawl.xml "$OUT/$n.xml"
  if grep -Eq 'package="(com.google.android.documentsui|com.android.documentsui)"' "$OUT/$n.xml"; then return 0; fi
  printf 'NO_PICKER\t%s\t-\t-\n' "$n" >> "$OUT/findings.tsv"; FAILS=$((FAILS+1)); }
crawl_start; A shell am force-stop $PKG; A shell am start -n "$ACTIVITY" >/dev/null; sleep 2
shot home
t "Settings" "सेटिंग"; shot settings; A shell input swipe 540 1700 540 600 300; shot settings-scrolled
t "Close" "बंद करें"; sleep 1; shot home-after
t "Open file" "फ़ाइल खोलें"; sleep 1; shot_picker open-file; A shell input keyevent KEYCODE_BACK; sleep 1; A shell am start -n "$ACTIVITY" >/dev/null
t "Open series" "सीरीज़"; sleep 1; shot_picker open-series; A shell input keyevent KEYCODE_BACK; sleep 1
A shell rm -f /sdcard/crawl.xml; crawl_end
