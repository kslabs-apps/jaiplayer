#!/bin/sh
# Builds JaiPlayer on macOS using Temurin 17 only (never Homebrew OpenJDK).
# Removes stale Compose runtime images before invoking Gradle.
#
#   scripts/mac/build-app.sh <gradle-task> <version> <variant>
set -eu
TASK=${1:?gradle task (e.g. :desktop:mac:appCdsRelease)}
VERSION=${2:?version}
VARIANT=${3:?variant (prod or dev)}

find_temurin() {
  for cand in \
    "${KS_TEMURIN_17_HOME:-}" \
    "$HOME/ks-build-tools/temurin-17.jdk/Contents/Home" \
    "/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home" \
    "$HOME/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home"
  do
    [ -n "$cand" ] && [ -x "$cand/bin/java" ] && { printf '%s\n' "$cand"; return 0; }
  done
  return 1
}

TEMURIN_HOME="$(find_temurin)" || {
  echo "ERROR: Temurin 17 JDK not found. Set KS_TEMURIN_17_HOME or install temurin-17.jdk." >&2
  exit 1
}

JAVA_VER="$("$TEMURIN_HOME/bin/java" -version 2>&1)"
printf '%s\n' "$JAVA_VER" | grep -q '17\.' || {
  echo "ERROR: expected Java 17 at $TEMURIN_HOME, got: $JAVA_VER" >&2
  exit 1
}
printf '%s\n' "$JAVA_VER" | grep -qiE 'Temurin|Eclipse Adoptium' || {
  echo "ERROR: refusing non-Temurin JDK at $TEMURIN_HOME: $JAVA_VER" >&2
  exit 1
}

# Refuse any JDK whose dylibs link against Homebrew or /usr/local.
if [ -d "$TEMURIN_HOME/lib" ]; then
  BAD_DYLIBS=$(find "$TEMURIN_HOME/lib" -type f -name '*.dylib' | sort | while IFS= read -r lib; do
    otool -L "$lib" 2>/dev/null | tail -n +2 | grep -E '/opt/homebrew/|/usr/local/' | while IFS= read -r ref; do
      echo "$lib -> $ref"
    done
  done)
  if [ -n "$BAD_DYLIBS" ]; then
    echo "ERROR: refusing JDK with non-system dylib links:" >&2
    echo "$BAD_DYLIBS" >&2
    exit 1
  fi
fi

# Delete stale Compose jlink runtime folders before packaging.
rm -rf desktop/mac/build/compose/tmp/main/runtime desktop/mac/build/compose/tmp/main-release/runtime

JAVA_HOME="$TEMURIN_HOME" KS_BUILD_JAVA_HOME="$TEMURIN_HOME" \
  ./gradlew --no-daemon "$TASK" \
    -PversionName="$VERSION" \
    -PksVariant="$VARIANT" \
    -Porg.gradle.java.installations.auto-detect=false \
    -Porg.gradle.java.installations.fromEnv=KS_BUILD_JAVA_HOME \
    -Porg.gradle.java.installations.paths="$TEMURIN_HOME"
