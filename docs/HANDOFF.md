# Codex handoff — 2026-12-13

Work in `codex/gtie-mv` from `feature/prealpha-4` (c638e96, draft PR #11). Read AGENTS.md, GDD 1.0 and Development Roadmap 1.0 first. Keep one writer on the task branch. The prior scheduled developer was paused. Continue here until reviewed, never push to main. No playable release.

## DEV-001b
- Baseline Forge [push](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49104052420) and [PR](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49104056205) passed after CI rewrote the sources. Do not apply this status to later commits.
- Applied upstream Spotless to six Java files. Standalone `gradle --no-daemon spotlessCheck` passed. JDK 21 `bash test.sh` passed 35 network and 13 ledger assertions. Quest generator passed 62 drafts in EN/RU/DE. BQ runtime is pending.
- JDK 25, Gradle 9.3.1, GTNHGradle 2.0.20. A read-only home caused `:spotlessJava` to report a null initializer. The Eclipse formatter needs writable Maven storage. See docs/qa.md and docs/forge-integration.md.
- Next verify the committed build, drop the CI formatting workaround, then NET-002a registration and NET-002b actual GT EU debit. Reuse the existing domain model. Check push and PR separately.
