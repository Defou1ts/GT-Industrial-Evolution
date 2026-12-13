# Codex handoff — 2026-12-13

This is a dated baseline, not a live status. Read AGENTS.md, GDD-1.0.md and development-roadmap-1.0.md before changing code. The approved GDD captures rounds 1–14; do not reconstruct it from obsolete brainstorming. Draft PR #11 is the existing integration branch. No playable release yet.

## Verified baseline
Source checkpoint 9d10821fde29e2613e793de6fca1518eeb8d01b8. GtieMod.java registers three prototype items and passive cable, not an MTE. CHANGELOG records domain-only EU debit and power transitions; real GT energy adapter and persistent buffer pending. 62 EN/RU/DE quest drafts and offline generator exist, not runtime BQ. README and forge-integration.md describe current prototype.
At checkpoint, Actions reported success for Domain push 49041765796 / PR 49041769353, Questbook push 49041765823 / PR 49041769331, Forge push 49041765804 / PR 49041769329. Strict clean-source Spotless and in-game verification remain unproven; inspect workflow steps and current logs. Do not transfer green status to later commits automatically.

## First Codex task: DEV-001b
1. Inspect current checkout, actual workflow files, Gradle Kotlin DSL, dependency pins and available JDK. Reproduce Forge build using JDK 25 and Gradle 9.3.1; resolve exact failures rather than guessing.
2. Apply actual Spotless formatting to source, persist diff; verify strict check without pre-formatting in CI, preserve all gates. Run domain tests and Forge build. If environment lacks network/dependencies, record exact command/error and safely pursue independent tests or API inspection.
3. Next NET-002a: inspect exact GT5-Unofficial 5.09.54.265 source and registration examples; implement minimal real MV MTE MK I with stable noncolliding ID, verify compilation and dedicated registration. NET-002b then integrates actual GT EU storage/debit with existing domain model, no phantom energy. Do not redo domain-only slice.
4. Continue roadmap immediate queue, not later milestones. Update this handoff with evidence and next smallest task. No merge to main or release.

## Environment
Use repository setup instructions and actual CI configuration as source of truth. Cloud environment may need dependency download access during setup; no credentials in files. Local game smoke environment not yet established. Do not claim it exists.
## Ownership
Only one writer per integration branch. Codex should work in its own task branch based on feature/prealpha-4 and propose changes back to that branch for review; avoid parallel edits. Existing scheduled developer must be paused or otherwise coordinated before Codex begins implementation. Tech lead and reporting remain read/review workflows, not parallel developers.
