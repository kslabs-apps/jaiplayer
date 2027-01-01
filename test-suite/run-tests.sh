#!/usr/bin/env bash
# Core automated checks for JaiPlayer desktop (mac & windows).
. "$(dirname "$0")/lib.sh"

case "${KS_TEST_DEVICE:-mac}" in
  mac)
    resolve_android_home
    python3 -m unittest discover -s test-suite -p "test_*.py" -v
    gradle_args=(--no-daemon :shared:desktopTest :shared:check :desktop:mac:compileKotlin)
    if temurin_home="$(find_temurin_17)"; then
      export JAVA_HOME="$temurin_home"
      export KS_BUILD_JAVA_HOME="$temurin_home"
      gradle_args+=(
        -Porg.gradle.java.installations.auto-detect=false
        -Porg.gradle.java.installations.fromEnv=KS_BUILD_JAVA_HOME
        -Porg.gradle.java.installations.paths="$temurin_home"
      )
    fi
    run_build ./gradlew "${gradle_args[@]}"
    ;;
  windows)
    on_windows "Run ./gradlew.bat --no-daemon :shared:desktopTest :desktop:windows:compileKotlin"
    ;;
  *)
    echo "no such device here: ${KS_TEST_DEVICE}" >&2
    exit 2
    ;;
esac
