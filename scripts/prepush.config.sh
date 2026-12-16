# This app's settings for scripts/prepush.sh (the template is ks-utility's scripts/prepush.sh):
# what the release workflow's checks run, for what a round touches. Commands run from the repository root.
# The first command is ks-suite-check (issue ledger and markers, suite rules), so a broken specs/issues.md row
# fails here, not in CI; --rehearsal accepts the workflow calls of a temporary pilot branch.
KOTLIN_PATHS='(\.kts?$|^gradle/|^(shared|mobile|desktop|tv)/|^specs/|^scripts/|(^|/)(en|hi)\.json$|^ks-utility$)'
KOTLIN_CMDS=(
  "node ks-utility/typescript/tools/suite-check.mjs . --rehearsal"
  "node ks-utility/typescript/tools/lang.mjs check"
  "if [ -z \"\${ANDROID_HOME:-}\" ] && [ -f local.properties ]; then export ANDROID_HOME=\"\$(sed -n 's/^sdk.dir=//p' local.properties)\"; fi; ./gradlew --console=plain :shared:desktopTest"
)
TAURI_PATHS='^$'
TAURI_CMDS=()
TS_PATHS='^$'
TS_CMDS=()
