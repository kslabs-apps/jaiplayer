#!/usr/bin/env bash
# The fast fix loop (specs/dev-loop.md): tests what changed, then builds the DEV build here and
# installs it on this Mac and on the phone and Google TV connected over adb. Nothing is pushed.
#
#   scripts/dev-loop.sh [mac] [android] [tv]   those targets; none named: the ones the changes touch
#                                              (phone is the same as android)
#   --all-tests   every test, not only the affected ones
#   --plan        only say what would be tested and installed
#   --ci [<run>]  nothing built here: wait for the CI DEV build of this commit (or the run given),
#                 check its files against SHA256SUMS, install them and open each once
#
# Changes are counted from origin/main (KS_BASE picks another commit), committed or not.
# Installs run side by side. Local Android builds need the DEV signing key: KS_DEV_SIGNING, a
# properties file outside the repository (default ~/.ks/jaiplayer-dev-signing.properties, else
# ~/.ks/dev-signing.properties). Its values are never printed. CI builds are already signed.
set -euo pipefail
cd "$(dirname "$0")/.."

plan_only= all_tests= asked="" ci= ci_run=
for arg in "$@"; do
    case "$arg" in
        mac | phone | tv) asked="$asked $arg" ;;
        android) asked="$asked phone" ;;
        --all-tests) all_tests=1 ;;
        --plan) plan_only=1 ;;
        --ci) ci=1 ;;
        [0-9]*) [[ -n "$ci" ]] || { sed -n '2,19p' "$0" >&2; exit 2; }; ci_run=$arg ;;
        *) sed -n '2,19p' "$0" >&2; exit 2 ;;
    esac
done

# ---- What changed -------------------------------------------------------------------------------
base="${KS_BASE:-origin/main}"
changed="$( { git diff --name-only "$base" --; git ls-files --others --exclude-standard; } | sort -u)"

shared_tests= mac= phone= tv= windows=
everything() { shared_tests=1 mac=1 phone=1 tv=1; }
while IFS= read -r file; do
    case "$file" in
        "" | *.md | specs/* | .github/* | .claude/* | scripts/*) ;;
        shared/src/*Test/*) shared_tests=1 ;;
        shared/src/desktopMain/*) shared_tests=1 mac=1 ;;
        shared/src/androidMain/* | shared/android*) shared_tests=1 phone=1 tv=1 ;;
        shared/src/*) shared_tests=1 mac=1 phone=1 tv=1 ;;
        mobile/android/*) phone=1 ;;
        tv/google-tv/*) tv=1 ;;
        desktop/mac/*) mac=1 ;;
        desktop/windows/*) windows=1 ;;
        *) everything ;; # Gradle files, the version catalog, ks-utility, anything unknown.
    esac
done <<< "$changed"
if [[ -n "$all_tests" ]]; then shared_tests=1; fi
if [[ -n "$ci" ]]; then shared_tests= windows= mac=1 phone=1 tv=1; fi
if [[ -n "$asked" ]]; then
    mac= phone= tv=
    for target in $asked; do printf -v "$target" 1; done
fi

tests=()
[[ -z "$shared_tests" ]] || tests+=(":shared:desktopTest" ":shared:check")

# ---- Where to install ---------------------------------------------------------------------------
# The included ks-utility builds find the Android SDK only through ANDROID_HOME.
if [[ -z "${ANDROID_HOME:-}" && -f local.properties ]]; then
    sdk="$(sed -n 's/^sdk.dir=//p' local.properties)"
    [[ -z "$sdk" ]] || export ANDROID_HOME="$sdk"
fi
ADB="$(command -v adb || echo "${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb")"
phone_serial= tv_serial=
if [[ -n "$phone$tv" && -x "$ADB" ]]; then
    # Real devices before emulators.
    for serial in $("$ADB" devices | awk 'NR > 1 && $2 == "device" { print $1 }' | awk '/^emulator-/ { e = e $0 "\n"; next } { print } END { printf "%s", e }'); do
        # KS_SKIP_DEVICES: serials never to touch (a TV someone is watching).
        [[ " ${KS_SKIP_DEVICES:-} " != *" $serial "* ]] || continue
        if "$ADB" -s "$serial" shell pm list features < /dev/null | grep -q 'android.software.leanback'; then
            tv_serial="${tv_serial:-$serial}"
        else
            phone_serial="${phone_serial:-$serial}"
        fi
    done
fi
skipped=()
if [[ -n "$phone" && -z "$phone_serial" ]]; then phone=; skipped+=("phone: none connected"); fi
if [[ -n "$tv" && -z "$tv_serial" ]]; then tv=; skipped+=("Google TV: none connected"); fi

signing="${KS_DEV_SIGNING:-$HOME/.ks/jaiplayer-dev-signing.properties}"
[[ -n "${KS_DEV_SIGNING:-}" || -f "$signing" ]] || signing="$HOME/.ks/dev-signing.properties"
if [[ -z "$ci" && -n "$phone$tv" && ! -f "$signing" ]]; then
    phone= tv=
    skipped+=("Android: no DEV signing file in ~/.ks/ (specs/dev-loop.md)")
fi
[[ -z "$windows" ]] || skipped+=("Windows: built and checked only by CI")

echo "Tests:   ${tests[*]:-none affected}"
echo "Install: $([[ -z "$mac" ]] || printf 'mac ')$([[ -z "$phone" ]] || printf 'phone(%s) ' "$phone_serial")$([[ -z "$tv" ]] || printf 'tv(%s)' "$tv_serial")"
for reason in ${skipped[@]+"${skipped[@]}"}; do echo "Skipped: $reason"; done
[[ -z "$plan_only" ]] || exit 0

# ---- Installing ---------------------------------------------------------------------------------
install_apk() { # <serial> <apk> <launcher category, to open it once; empty: do not open>
    # -r keeps the app's data. A signature mismatch fails here; nothing is ever uninstalled.
    "$ADB" -s "$1" install -r "$2" < /dev/null
    [[ -z "$3" ]] || "$ADB" -s "$1" shell monkey -p com.ks.jaiplayer.dev -c "$3" 1 < /dev/null > /dev/null
}

forget_app() { # <a .app of ours that is no longer needed>
    [[ -d "$1" ]] || return 0
    /System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister \
        -u "$PWD/$1" 2> /dev/null || true
    rm -rf "$1"
}

install_mac() { # <the .app> <open it once: 1 or empty>
    local app_name="JaiPlayer DEV.app"
    local home="${HOME:?HOME is not set}"
    [[ "$home" == /Users/* && "$home" != *".."* ]] || { echo "unexpected HOME: $home" >&2; return 1; }
    local dest="$home/Applications/aiDevTest"
    local installed="$dest/$app_name" previous="build/dev-loop/previous"
    [[ "$dest" == "$home/Applications/aiDevTest" && "$dest" != "/Applications"* && "$dest" != *".."* ]] || { echo "bad destination: $dest" >&2; return 1; }
    [[ "$installed" == "$dest/$app_name" ]] || { echo "bad target: $installed" >&2; return 1; }
    mkdir -p -- "$dest"
    local running="$installed/Contents/MacOS/"
    [[ "$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$1/Contents/Info.plist")" == com.ks.jaiplayer.dev ]] ||
        { echo "Not the DEV app: $1" >&2; return 1; }
    if pgrep -f "$running" > /dev/null; then
        osascript -e 'tell application id "com.ks.jaiplayer.dev" to quit' || true
        for _ in 1 2 3 4 5 6 7 8 9 10; do pgrep -f "$running" > /dev/null || break; sleep 0.5; done
        ! pgrep -f "$running" > /dev/null || { echo "JaiPlayer DEV is still running: quit it and run again." >&2; return 1; }
    fi
    # The app replaced is kept aside only until the new one is in place, and comes back if the copy
    # fails. Checked by hand: a caller may test this function, which turns "stop on error" off in it.
    rm -rf "$previous"
    mkdir -p "$previous"
    if [[ -e "$installed" || -L "$installed" ]]; then
        [[ -d "$installed" && ! -L "$installed" && "$(dirname -- "$installed")" == "$dest" && "$(basename -- "$installed")" == "$app_name" ]] ||
            { echo "refusing to remove $installed" >&2; return 1; }
        mv "$installed" "$previous/" || return 1
    fi
    if ! ditto "$1" "$installed"; then
        rm -rf "$installed"
        [[ ! -d "$previous/$app_name" ]] || mv "$previous/$app_name" "$installed"
        return 1
    fi
    xattr -dr com.apple.quarantine "$installed" 2>/dev/null || true
    forget_app "$previous/$app_name"
    # A copy built here goes too, so Spotlight and Launchpad show only the installed apps. The next
    # build makes it again.
    [[ "$1" != desktop/mac/build/* ]] || forget_app "$1"
    [[ -z "$2" ]] || open "$installed"
}

# Each install runs by itself; their output is shown together at the end, with one line each.
pids=() names=()
logs="build/dev-loop/logs"
in_parallel() { # <name> <command...>
    mkdir -p "$logs"
    local name="$1"
    shift
    # A fresh shell with -e, so a failed step fails the install even though the wait below tests it.
    (set -e; "$@") > "$logs/$name.log" 2>&1 &
    pids+=($!)
    names+=("$name")
}
wait_for_installs() {
    local i failed=0
    for i in "${!pids[@]}"; do
        if wait "${pids[$i]}"; then
            echo "Installed: ${names[$i]}"
        else
            echo "FAILED:    ${names[$i]}"
            tail -n 5 "$logs/${names[$i]}.log" >&2
            failed=1
        fi
    done
    return $failed
}

start=$SECONDS
phase() { echo "== $1 ($((SECONDS - start))s so far)"; }

# ---- A CI DEV build -----------------------------------------------------------------------------
if [[ -n "$ci" ]]; then
    if [[ -z "$ci_run" ]]; then
        ci_run="$(gh run list --workflow release.yml --branch "$(git branch --show-current)" --event workflow_dispatch \
            --commit "$(git rev-parse HEAD)" --limit 1 --json databaseId --jq '.[0].databaseId // empty')"
        [[ -n "$ci_run" ]] || { echo "No CI DEV build of this commit." >&2; exit 1; }
    fi
    phase "Waiting for CI DEV build $ci_run"
    gh run watch "$ci_run" --exit-status > /dev/null
    dir="build/dev-loop/ci/$ci_run"
    if [[ ! -d "$dir" ]]; then
        phase "Download"
        rm -rf "$dir.part"
        gh run download "$ci_run" --name dev-release-files --dir "$dir.part"
        mv "$dir.part" "$dir"
    fi
    phase "Checksums"
    # Every file that is installed must be listed and match.
    (cd "$dir/files" && shasum -a 256 -c ../meta/SHA256SUMS > /dev/null)
    apk_of() { # <platform>
        local file
        file="$(find "$dir/files" -name "ks-jaiplayer-dev-*-$1.apk" | head -n 1)"
        [[ -n "$file" ]] && grep -qF "$(basename "$file")" "$dir/meta/SHA256SUMS" && echo "$file"
    }
    phase "Install"
    if [[ -n "$phone" ]]; then
        apk="$(apk_of android)" || { echo "No checked android APK in the CI files." >&2; exit 1; }
        in_parallel phone install_apk "$phone_serial" "$apk" android.intent.category.LAUNCHER
    fi
    if [[ -n "$tv" ]]; then
        apk="$(apk_of google-tv)" || { echo "No checked google-tv APK in the CI files." >&2; exit 1; }
        in_parallel tv install_apk "$tv_serial" "$apk" android.intent.category.LEANBACK_LAUNCHER
    fi
    if [[ -n "$mac" ]]; then
        dmg="$(find "$dir/files" -name 'ks-jaiplayer-dev-*-macos-arm64.dmg' | head -n 1)"
        grep -qF "$(basename "$dmg")" "$dir/meta/SHA256SUMS"
        install_dmg() {
            local mount="$dir/mount" failed=0
            mkdir -p "$mount"
            hdiutil attach -nobrowse -readonly -mountpoint "$mount" "$dmg" > /dev/null
            install_mac "$mount/JaiPlayer DEV.app" 1 || failed=1
            hdiutil detach "$mount" > /dev/null
            return $failed
        }
        in_parallel mac install_dmg
    fi
    wait_for_installs || exit 1
    phase "Done"
    exit 0
fi

# ---- Test, build, install -----------------------------------------------------------------------
# A failed test stops here: nothing is built or installed.
if ((${#tests[@]})); then
    phase "Tests"
    ./gradlew -q "${tests[@]}"
fi

tag="$(git describe --tags --abbrev=0 --match 'v[0-9]*')"
version="${tag#v}"
IFS=. read -r major minor patch <<< "$version"
# The release workflow's version code (major, minor, patch), raised to what a device already has:
# a CI DEV build of a later version must not make this one a downgrade, which Android refuses.
code=$((major * 10000 + minor * 100 + patch))
for serial in ${phone:+"$phone_serial"} ${tv:+"$tv_serial"}; do
    installed_code="$("$ADB" -s "$serial" shell dumpsys package com.ks.jaiplayer.dev < /dev/null |
        sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1)"
    installed_code=$((${installed_code:-0} % 1000000000)) # the TV app's code is offset by this
    ((installed_code <= code)) || code=$installed_code
done
version="$((code / 10000)).$((code / 100 % 100)).$((code % 100))"
dev_version="$version-dev+$(git rev-parse --short=7 HEAD)"
[[ -z "$(git status --porcelain)" ]] || dev_version="${dev_version}local"
props=("-PksVariant=dev" "-PksDevVersion=$dev_version" "-PversionName=$version" "-PversionCode=$code")

builds=()
[[ -z "$mac" ]] || builds+=(":desktop:mac:vlcPluginCache") # the app image, without ProGuard or a dmg
[[ -z "$phone" ]] || builds+=(":mobile:android:assembleRelease")
[[ -z "$tv" ]] || builds+=(":tv:google-tv:assembleRelease")
if ((${#builds[@]} == 0)); then phase "Nothing to install"; exit 0; fi

if [[ -n "$phone$tv" ]]; then
    value() { sed -n "s/^$1=//p" "$signing" | head -n 1; }
    SIGNING_STORE_FILE="$(value storeFile)"
    SIGNING_STORE_PASSWORD="$(value storePassword)"
    SIGNING_KEY_ALIAS="$(value keyAlias)"
    SIGNING_KEY_PASSWORD="$(value keyPassword)"
    # All four, or Gradle would take a missing one from keystore.properties: the production key.
    for name in SIGNING_STORE_FILE SIGNING_STORE_PASSWORD SIGNING_KEY_ALIAS SIGNING_KEY_PASSWORD; do
        [[ -n "${!name}" ]] || { echo "The DEV signing file is missing a value for $name." >&2; exit 1; }
        export "${name?}"
    done
    [[ -f "$SIGNING_STORE_FILE" ]] || { echo "The DEV signing file names a keystore that does not exist." >&2; exit 1; }
fi

phase "Build $dev_version"
./gradlew -q "${builds[@]}" "${props[@]}"

apk_in() { find "$1/build/outputs/apk/release" -name '*.apk' | head -n 1; }
phase "Install"
if [[ -n "$phone" ]]; then apk="$(apk_in mobile/android)"; in_parallel phone install_apk "$phone_serial" "$apk" ""; fi
if [[ -n "$tv" ]]; then apk="$(apk_in tv/google-tv)"; in_parallel tv install_apk "$tv_serial" "$apk" ""; fi
if [[ -n "$mac" ]]; then in_parallel mac install_mac "desktop/mac/build/compose/binaries/main/app/JaiPlayer DEV.app" ""; fi
wait_for_installs || exit 1
phase "Done"
