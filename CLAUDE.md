<!-- ks-suite:managed:start -->
<!-- Auto-synced from KS-Suite. Read ../AGENTS.md (suite root) for universal rules and .claude/targets.json (this repo) for the target workers of ks-jaiplayer. -->
<!-- Wrap builds with ../scripts/quiet-build.sh (16 GB RAM build lock) and keep tests XML/ARIA-first. -->
<!-- ks-suite:managed:end -->

@AGENTS.md

## graphify (Claude Code)

When `graphify-out/graph.json` exists, run `graphify query "<question>"` before broad searches/reads (and include this in subagent prompts exploring code). Read raw files only for located lines. Use `graphify path`, `graphify explain`, `graphify section` when helpful. After modifying code, run `graphify update .`. Never commit `graphify-out/`.
One-time setup (owner): `uv tool install graphifyy`, then `/graphify .` in Claude Code.
