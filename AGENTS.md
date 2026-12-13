# GTIE — agent instructions

## Read first
- [GDD 1.0](docs/GDD-1.0.md): approved product specification from design rounds 1–14; supersedes older brainstorming.
- [Development Roadmap 1.0](docs/development-roadmap-1.0.md): milestones, immediate work queue and acceptance.
- [Handoff](docs/HANDOFF.md): dated baseline and first task.
- [Forge integration](docs/forge-integration.md), [QA](docs/qa.md), CHANGELOG.md and current GitHub issues/PR. Older docs are historical where they conflict.

## Engineering contract
GTNH 2.9.0 / Minecraft 1.7.10 / modid gtie. Preserve original recipes, progression and endgame; GTIE is an independent expansion. AE2 is the sole interplanetary logistics system. Seven wonders and all later systems belong to approved later milestones, not the MV MVP. No new design rounds or scope expansion. Verify provisional numbers and APIs against pinned upstream sources. Use safe reversible technical defaults and document decisions.

Work from feature/prealpha-4 or its reviewed successor, never directly on main. Inspect current HEAD, CI and existing changes before editing. One bounded vertical slice at a time; implement, test, inspect diff, commit, report evidence. Do not stop at tool discovery or planning. If blocked, record exact command/error and try a safe alternative. Do not duplicate an active CI job. Keep a short updated handoff with next task and test results; do not claim game-tested from compilation alone.

## Build and QA
Inspect actual Gradle configuration (build.gradle.kts), dependency pins and workflows. GTNHGradle 2.0.20 / Gradle 9.3.1 / JDK 25 for Forge. README specifies gradle --no-daemon build; use repository wrapper if present and appropriate. Domain: bash test.sh (JDK 21); questbook: python3 tools/build_questbook.py. Run actual Spotless check on clean committed sources; persist formatting, remove temporary CI-only formatting workaround only after verification. Verify push and PR CI separately. Do not weaken checks. Test exact pinned API, client/dedicated startup, ownership, persistence, migration, multiplayer and GTNL coexistence before claiming playable. Keep tick work bounded, no forced chunks, no phantom resources, safe stop by default. EN/RU/DE, stable IDs and actual survival recipes. Never touch user game server, force push, bypass main protection, publish secrets/private links, close unfinished issues or release unverified artifacts.

## Deadline
21 Dec 2026 target: first playable MV network, not a promise or permission to skip gates. 13–14 build/MTE/real EU; 15–16 network/cover/ownership/persistence; 17–18 GUI/recipes/localization/BQ; 19–20 game QA/fixes; 21 readiness assessment. Replan by evidence; report incomplete gates honestly.

## Reporting
Provide exact changed files, commit, tests and results, blockers and next task in Russian. Update CHANGELOG and handoff for material changes. Keep GDD immutable unless Product Owner explicitly approves changes.