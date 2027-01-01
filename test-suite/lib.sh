# Shared helpers for D85 test-suite runners.
# Mac runs in this checkout (never touches /Applications/).
# Windows (`ssh win-test`) runs in a detached clone of this exact commit under C:/ks-windows-test/dev.
set -euo pipefail
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"
SHA="$(git rev-parse HEAD)"
WIN_DIR="C:/ks-windows-test/dev/jaiplayer-round-${SHA:0:12}"

find_temurin_17() {
  local cand
  for cand in \
    "${KS_TEMURIN_17_HOME:-}" \
    "$HOME/ks-build-tools/temurin-17.jdk/Contents/Home" \
    "/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home" \
    "$HOME/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home"
  do
    if [ -n "$cand" ] && [ -x "$cand/bin/java" ]; then
      printf '%s\n' "$cand"
      return 0
    fi
  done
  return 1
}

resolve_android_home() {
  if [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME" ]; then
    export ANDROID_HOME
    export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
    return 0
  fi
  if [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -d "$ANDROID_SDK_ROOT" ]; then
    export ANDROID_HOME="$ANDROID_SDK_ROOT"
    export ANDROID_SDK_ROOT
    return 0
  fi
  if [ -f "$REPO_ROOT/local.properties" ]; then
    local prop_sdk
    prop_sdk="$(sed -n 's/^sdk\.dir=//p' "$REPO_ROOT/local.properties" | head -n 1)"
    if [ -n "$prop_sdk" ] && [ -d "$prop_sdk" ]; then
      export ANDROID_HOME="$prop_sdk"
      export ANDROID_SDK_ROOT="$prop_sdk"
      return 0
    fi
  fi
  local cand
  for cand in \
    "$HOME/Library/Android/sdk" \
    "/Users/Shared/Android/sdk" \
    "/opt/homebrew/share/android-commandlinetools"
  do
    if [ -d "$cand" ]; then
      export ANDROID_HOME="$cand"
      export ANDROID_SDK_ROOT="$cand"
      return 0
    fi
  done
  return 0
}

# Run a build command through KS-Suite's quiet-build lock when available and not already held.
run_build() {
  if [ "${KS_IN_BUILD_LOCK:-0}" != "1" ] && [ -x "$REPO_ROOT/../scripts/quiet-build.sh" ]; then
    "$REPO_ROOT/../scripts/quiet-build.sh" "$@"
  else
    "$@"
  fi
}

# $1: PowerShell snippet run in a clone of this exact commit on `ssh win-test`.
on_windows() {
  local url script
  url="$(git remote get-url origin)"
  script="\$ErrorActionPreference = 'Continue'; \$ProgressPreference = 'SilentlyContinue'
function Run { & \$args[0] @(\$args | Select-Object -Skip 1); if (\$LASTEXITCODE -ne 0) { Write-Output \"failed: \$args\"; exit 1 } }
\$env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME', 'Machine')
if (-not \$env:JAVA_HOME) { \$env:JAVA_HOME = (Get-ChildItem 'C:\\Program Files\\Eclipse Adoptium' -Filter 'jdk-17*' -ErrorAction SilentlyContinue | Select-Object -First 1).FullName }
if (-not \$env:ANDROID_HOME) { \$env:ANDROID_HOME = [Environment]::GetEnvironmentVariable('ANDROID_HOME', 'Machine') }
New-Item -ItemType Directory -Force 'C:/ks-windows-test/dev' | Out-Null
if (-not (Test-Path '$WIN_DIR/.ready')) {
  if (Test-Path '$WIN_DIR') { Remove-Item -Recurse -Force '$WIN_DIR' }
  Run git clone --quiet --no-checkout '$url' '$WIN_DIR'
  Run git -C '$WIN_DIR' -c advice.detachedHead=false checkout --quiet '$SHA'
  Run git -C '$WIN_DIR' submodule update --quiet --init ks-utility
  New-Item '$WIN_DIR/.ready' | Out-Null
}
if ((git -C '$WIN_DIR' rev-parse HEAD).Trim() -ne '$SHA') { Write-Output 'another commit'; exit 1 }
Set-Location '$WIN_DIR'
$1
exit 0"
  printf '%s\n' "$script" | iconv -f UTF-8 -t UTF-16LE | base64 | tr -d '\n' |
    ssh win-test 'powershell -NoProfile -NonInteractive -Command "$t=[Console]::In.ReadToEnd().Trim(); $s=[Text.Encoding]::Unicode.GetString([Convert]::FromBase64String($t)); & ([scriptblock]::Create($s))"'
}
