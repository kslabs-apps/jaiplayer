#!/usr/bin/env bash
# Builds the DEV desktop app without touching installed production apps and runs
# its built-in KS_SELFTEST=1 suite in an isolated sandbox.
. "$(dirname "$0")/lib.sh"

case "${KS_TEST_DEVICE:-mac}" in
  mac)
    resolve_android_home
    run_build sh scripts/mac/build-app.sh :desktop:mac:createDistributable 0.0.0 dev
    app_bin="$REPO_ROOT/desktop/mac/build/compose/binaries/main/app/JaiPlayer DEV.app/Contents/MacOS/JaiPlayer DEV"
    if [ ! -x "$app_bin" ]; then
      echo "DEV app binary missing: $app_bin" >&2
      exit 1
    fi
    out="$(mktemp -d "${TMPDIR:-/tmp}/jai-selftest.XXXXXX")"
    trap 'rm -rf "$out"' EXIT
    result_file="$out/result.txt"
    log_file="$out/selftest.log"
    shots_dir="$out/shots"
    mkdir -p "$shots_dir"

    KS_SELFTEST=1 \
    KS_SELFTEST_OUT="$result_file" \
    KS_SELFTEST_TIMEOUT=240 \
    KS_SELFTEST_SHOTS="$shots_dir" \
      "$app_bin" >"$log_file" 2>&1 &
    app_pid=$!

    timed_out=0
    for _ in $(seq 1 255); do
      if ! kill -0 "$app_pid" 2>/dev/null; then
        break
      fi
      sleep 1
    done
    if kill -0 "$app_pid" 2>/dev/null; then
      timed_out=1
      kill "$app_pid" 2>/dev/null || true
      sleep 2
      kill -9 "$app_pid" 2>/dev/null || true
    fi
    rc=0
    wait "$app_pid" || rc=$?

    if [ "$timed_out" -eq 1 ]; then
      echo "FAIL: JaiPlayer DEV self-test timed out after 255s" >&2
      tail -n 30 "$log_file" >&2 || true
      exit 1
    fi
    if [ -s "$result_file" ]; then
      cat "$result_file"
    fi
    if [ "$rc" -ne 0 ] || ! grep -q '^KS_SELFTEST ks-jaiplayer PASS ' "$result_file" 2>/dev/null; then
      echo "FAIL: JaiPlayer DEV self-test exited $rc" >&2
      tail -n 30 "$log_file" >&2 || true
      exit 1
    fi
    ;;
  windows)
    on_windows "Run ./gradlew.bat --no-daemon :desktop:windows:createDistributable '-PversionName=0.0.0' '-PksVariant=dev'
\$exe = Get-ChildItem -Recurse desktop/windows/build/compose/binaries/main/app -Filter 'JaiPlayer DEV.exe' | Select-Object -First 1
if (-not \$exe) { Write-Output 'the DEV app was not built'; exit 1 }
\$outDir = Join-Path \$env:TEMP ('jai-selftest-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force \$outDir | Out-Null
try {
  \$resultFile = Join-Path \$outDir 'result.txt'
  \$shotsDir = Join-Path \$outDir 'shots'
  New-Item -ItemType Directory -Force \$shotsDir | Out-Null
  \$env:KS_SELFTEST = '1'
  \$env:KS_SELFTEST_OUT = \$resultFile
  \$env:KS_SELFTEST_TIMEOUT = '240'
  \$env:KS_SELFTEST_SHOTS = \$shotsDir
  \$app = Start-Process \$exe.FullName -PassThru
  if (-not \$app.WaitForExit(255000)) {
    Stop-Process -Id \$app.Id -Force -ErrorAction SilentlyContinue
    Write-Output 'FAIL: JaiPlayer DEV self-test timed out after 255s'
    exit 1
  }
  \$app.WaitForExit()
  \$line = if (Test-Path \$resultFile) { (Get-Content \$resultFile -Raw).Trim() } else { '' }
  if (\$line) { Write-Output \$line }
  if (\$app.ExitCode -ne 0 -or \$line -notmatch '^KS_SELFTEST ks-jaiplayer PASS ') {
    Write-Output \"FAIL: JaiPlayer DEV self-test exited \$(\$app.ExitCode)\"
    exit 1
  }
} finally {
  Remove-Item -Recurse -Force \$outDir -ErrorAction SilentlyContinue
}"
    ;;
  *)
    echo "no such device here: ${KS_TEST_DEVICE}" >&2
    exit 2
    ;;
esac
