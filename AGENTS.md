# GTIE — agent instructions

## Read first
- [Architect 9 × 9](docs/architect-9x9.md) controls task order from 27 December 2026. After critical regressions and data safety, deliver the earliest feasible AX player action. If blocked take another independent architecture action in the same run. Defer deeper AR-23 simulation until the planning loop is usable or requires it. Follow [D00](docs/development-roadmap-2.0.md) for reporting and other streams.
- [GDD 1.0](docs/GDD-1.0.md): approved product specification from design rounds 1–14; supersedes older brainstorming.
- [Development Roadmap 1.0](docs/development-roadmap-1.0.md): milestones, immediate work queue and acceptance.
- [Handoff](docs/HANDOFF.md): dated baseline and first task.
- [Forge integration](docs/forge-integration.md), [QA](docs/qa.md), CHANGELOG.md and current GitHub issues/PR. Older docs are historical where they conflict.

## Interface quality · 21 December 2026

**D00.UI owner choice: B · Industrial SCADA.** Follow the [UI Design System 1.0 and Stock Manager reference](docs/ui-design-system-1.0.md) in all new and changed screens. Use the existing three-target limit in UX-01.

Reference for stock screens when in scope: **UX-01 StockView**. Make source (local or ME), short items and the next valid action obvious at a glance. Show aligned item names/icons where accurate, held, incoming (ME only), target and shortage. Keep unknown distinct from zero. Give first-use instructions for an empty list. Separate editing from review and explicit order confirmation. Show ready versus blocked lines, explain disabled actions inline with a remedy (e.g. busy crafting CPUs), and acknowledge submission without implying delivery. Keep server validation and safeguards. Preserve S4 verification when available. Apply the same conventions to Architect and other screens as changed.

- Modern industrial SCADA within GregTech: calm dark panels, clear hierarchy, consistent spacing, readable contrast, one emphasized primary action per state. Reserve warning colors for problems. Pair colors with text or icons. Avoid unexplained codes, dense text walls, tiny hit areas and essential hover-only instructions.
- Fit actual Minecraft GUI scales. Use font metrics, readable numbers and units, paging or detail views for overflow. Keep full names accessible. Check long RU/DE/EN strings, large values, empty, busy, offline and error states. Preserve existing controls and inventory access. Share styling where useful without a framework rewrite.
- Verify the changed workflow in the client when available at compact and normal GUI sizes. Include a representative before/after capture in the report when possible, without private data. Otherwise give exact layout checks and mark visual verification pending. No owner testing. Count demonstrable interaction improvements once, never a repaint alone. Avoid standalone polish loops.

## Engineering contract
GTNH 2.9.0 / Minecraft 1.7.10 / modid gtie. Preserve original recipes, progression and endgame; GTIE is an independent expansion. AE2 is the sole interplanetary logistics system. Seven wonders and all later systems belong to approved later milestones, not the MV MVP. The three D00 early experiments are authorized separately from the MV release. Verify provisional numbers and APIs against pinned upstream sources. Use safe reversible technical defaults and document decisions.

Work from feature/prealpha-4 or its reviewed successor, never directly on main. Inspect current HEAD, CI and existing changes before editing. Deliver one or more complete player-facing tasks per iteration. Inspect the diff, commit and report evidence. Do not stop at tool discovery or planning. If blocked, record exact command/error and try a safe alternative. Do not duplicate an active CI job. Keep a short updated handoff with next task and test results; do not claim game-tested from compilation alone.

## Current priority · 17 December 2026

Target one owner on a dedicated GTNH 2.9.0 server with GTNL. Keep client and server startup, single-player login and reconnect, BQ sync, server-side authorization, resource conservation, current-world persistence and safe updates on isolated backups. Check affected migrations immediately if formats change. Defer dedicated work on multiple simultaneous users, team flows, third-party land claims and archived legacy GTIE worlds until public qualification or an earlier owner request. Keep existing automated checks. These deferred scenarios do not block ongoing feature development or assessment of this private use case. Preserve all public release gates.

## Delivery policy · 27 December 2026

The developer schedule is every 45 minutes. Keep one writer, resume from the last published SHA, do not overwrite in-flight work. The previous release freeze is over. Keep the known release candidate distinct from experimental development commits.

- Finish at least one substantive task delivering a new player capability each run. Pick an unmet milestone criterion, give it an ID and define observable acceptance before coding. Wire it into gameplay. Close the subtask only with implementation, focused verification and a published SHA. Keep broader issues open until all criteria pass. If time remains, complete another related task.
- Prioritize working gameplay over additional test infrastructure. Routine effort guide is 90% implementation, 7% targeted verification and 3% documentation. Use extra verification when risk demands it. Count each outcome once. Tests, documentation, internal refactors, cosmetic edits and isolated scripted interactions do not earn feature credit.
- Switch to an independent in-scope capability if blocked. Resolve critical regressions first. Track acceptance separately while delivering D00 experiments. Report zero and the exact cause for any missed minimum. Never inflate counts or weaken a gate.
- Compile and check the affected path each run. Reuse CI and group similar cases. Run critical persistence, migration, authorization, network and conservation checks immediately when affected. Batch expensive game testing at feature completion or within 24 hours of significant unverified changes. Record last coverage and outstanding checks in HANDOFF. Avoid repeating equivalent work on unchanged inputs. Keep full release gates.
- Lead each Russian report with Survival use, crafting and same-order manual actions before/after (or explicitly unmeasured), completed feature count, task IDs, player-visible effect, acceptance evidence and SHA. Distinguish implementation, build and actual game verification. Name the next capability.

## Build and QA
Inspect actual Gradle configuration (build.gradle.kts), dependency pins and workflows. GTNHGradle 2.0.20 / Gradle 9.3.1 / JDK 25 for Forge. README specifies gradle --no-daemon build; use repository wrapper if present and appropriate. Domain: bash test.sh (JDK 21); questbook: python3 tools/build_questbook.py. Run actual Spotless check on clean committed sources; persist formatting, remove temporary CI-only formatting workaround only after verification. Verify push and PR CI separately. Do not weaken checks. Test exact pinned API, client/dedicated startup, ownership, persistence, migration, multiplayer and GTNL coexistence before claiming playable. Keep tick work bounded, no forced chunks, no phantom resources, safe stop by default. EN/RU/DE, stable IDs and actual survival recipes. Never touch user game server, force push, bypass main protection, publish secrets/private links, close unfinished issues or release unverified artifacts.

## Historical checkpoint
21 Dec 2026 target: first playable MV network, not a promise or permission to skip gates. 13–14 build/MTE/real EU; 15–16 network/cover/ownership/persistence; 17–18 GUI/recipes/localization/BQ; 19–20 D00 implementation and targeted QA; 21 readiness assessment. Replan by evidence; report incomplete gates honestly.

## Reporting
Provide exact changed files, commit, tests and results, blockers and next task in Russian. Update CHANGELOG and handoff for material changes. Keep GDD immutable unless Product Owner explicitly approves changes.