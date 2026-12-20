# GTIE — Development Roadmap 1.0

> [D00 Roadmap 2.0](development-roadmap-2.0.md) supersedes task order and permits separate early experiments. Keep the release gates below.
12 December 2026. Companion to [GDD 1.0](GDD-1.0.md). This is a dependency-based implementation plan, not a calendar or a statement of completion. Preserve 0.1–1.0 milestones from the initial roadmap; detailed science/magic/genetics expansions enter as cross-cutting thematic work only when prerequisites are ready. Use small experimental builds, stable themed releases. No expanding 0.1 MVP.

## Current checkpoint
Draft PR #11, feature/prealpha-4, observed head 3c7b3d6446479b81364e1d83c4c0ad66ddbd8de7 before this documentation change. Main not merged; previous README labels v0.1.0-prealpha.4 experimental and not playable. Initial pure-Java network and milestone ledger, prototype Forge diagnostic, 62 quest drafts EN/RU/DE. Current build/test outcomes must be checked from actual Actions before claiming success. Issues #1–10 remain the source for MVP engineering. No claim that JAR is playable or that later systems are implemented.

## Phase gates and milestones
| Release | Theme | Dependencies / playable acceptance |
|---|---|---|
| 0.1 | Industrial Foundation | Real powered MV network, telemetry, terminal, persistence, recipes, localization, BQ MVP, client/dedicated tests |
| 0.2 | District Engineering | 0.1; districts, ACL, quotas, alerts, monitoring UI, early Architect read-only planning, early research prerequisites |
| 0.3 | Modular Manufacturing | 0.2; actual StructureLib modules, recipe execution and conservation, GTIE thermal prototype, materials, alternative layouts |
| 0.4 | Digital Industry | 0.3; AE2 Gateway, real stock/batch orders, IPU, OS apps, escrow, research data and validated experimental programs |
| 0.5 | Robotics | 0.4; task scheduler, battery/tool/CPU modules, local delivery, swarm simulation, permissions, limited biological/magic integration adapters |
| 0.6 | Construction | 0.5; versioned blueprint formats, in-game 3D editor, digital twin, holograms, real resource construction, phased reconstruction; optional external agent bridge after security gates |
| 0.7 | Industrial Reliability | 0.6; thermal industry, heat recovery, wear/diagnostics, automated repair/upgrade, scalable bio/genetics and magic hybrid production foundations |
| 0.8 | Planetary Industry | 0.7; existing GTNH worlds, AE2 orchestration, authorized colony deployment, physical orbital modules, artificial environments, own-machine bounded virtual simulation |
| 0.9 | Industrial Autonomy | 0.8; L4 goals/budgets and fleet expansion, mature science, bio and arcane chains, first functional wonders, integrated late tier progression |
| 1.0 | Industrial Singularity | 0.9 and complete required thematic content; all seven wonders, original endgame gate, final experiment/statistics, optional postgame, complete localized questbook and integrated QA |

Cross-cutting workstreams are not promised complete at the first listed release. Start early schema/content planning but implement playable vertical slices when dependency gates pass. 1.0 scope is the full required approved progression, not merely a working controller. If scope changes, document and version the decision explicitly.

## Immediate work queue (group related steps into complete player-facing tasks per AGENTS.md)
- DEV-001a: inspect PR head, workflow logs, actual dependency resolution; fix first reproducible build error, retain formatting/test gates. Acceptance: build reaches compile or green; report exact run link and blocker.
- DEV-001b: apply and commit real Spotless formatting, compile pinned API; remove temporary CI-only workaround after source conforms. Acceptance: clean format check and core tests.
- NET-002a: minimal real MTE controller registration, stable ID, valid GT tier. Unit/API compile + dedicated registration check.
- NET-002b: real EU input/buffer/consumption; test no-power transition and no phantom energy.
- NET-003a: Data Cable tile and topology, reciprocal adjacent faces, node UUID; test disconnected, duplicate, owner/dimension rejection.
- NET-003b: bind/unbind tool server authorization, dirty graph traversal budget and unload behavior.
- NET-004a: actual monitoring cover registration, face uniqueness, owner-scoped telemetry adapter.
- NET-004b: bounded sampling, stale/exception states, global fairness; test unload and invalid tiles.
- DATA-001a: registry and versioned NBT/WorldSavedData; test save/load, corruption, duplicate identifiers.
- DATA-001b: restart/rejoin migration and controller removal; no stale live state.
- GUI-001a: authenticated terminal container, pagination, read-only view, permission/distance/payload checks.
- GUI-001b: localized statuses and diagnostics, rate limiting, client-only separation.
- CONTENT-001a: resolve actual GT ingredient names and stable registry IDs; implement 7 MVP survival recipes; verify NEI and EU/t.
- CONTENT-001b: original textures/icons with explicit asset provenance; three languages and missing key checks.
- QUEST-001a: preserve 62 stable quest IDs and use validated generator; import only supported retrieval fragments and real milestones.
- QUEST-001b: test BetterQuesting runtime in new/existing world; verify rewards once and team ownership.
- QA-001a: reproducible minimal client/dedicated boot, survival tests and unload/restart; document automation capabilities.
- QA-001b (private target, 17 December 2026) — one owner on dedicated GTNH with GTNL, reconnect, owner checks, TPS, resource conservation, backup and current save upgrades. Report pass/fail/unrun.
- QA-001b (deferred public qualification) — multiple users and team permissions, third-party claims and archived historical GTIE worlds. Keep these open outside the private target. Revisit before public release or on owner request.
- REL-001: publish first installable alpha only after gates. Do not close issues on drafts or compile alone.

## Thematic epic map
- CORE: topology, registry, network power, UI and data. Owns identity and telemetry.
- DISTRICTS: ACL, quotas, buffers, priorities, diagnostics. Requires CORE.
- MANUFACTURE: recipe engine, StructureLib, modular slots, materials and thermal interfaces. Requires CORE/DISTRICTS.
- DIGITAL: AE2 integration, escrow, IPU, OS rules, contract state. Requires CORE/MANUFACTURE.
- SCIENCE: DAG, experiment programs, provenance, data catalog; early labs first, then advanced equipment; requires tier prerequisites, digital automation when available.
- ARCANE: manifest/API audit → actual research gate → original infusion adapter → modular chambers → ichor/hybrid chains → Nexus. Requires SCIENCE/DIGITAL/MANUFACTURE at appropriate tiers.
- GENETICS: audit Forestry → breeding/analysis → controlled mutation → genome catalog/editor → artificial ecosystems → biosynthesis/Genesis. Requires SCIENCE/DIGITAL, mature thermal/arcane later.
- ARCHITECT: schema/validator → ghost preview → 3D editor → routing/twin → reconstruction → optional external bridge and online library; no AI dependency for core. Requires CORE catalog; physical construction requires ROBOTICS.
- ROBOTICS: task scheduler → actual energy and tools → construction/delivery → maintenance → aggregate fleets and visual programming. Requires DIGITAL and MANUFACTURE.
- RELIABILITY: heat accounting → wear → repairs → heat reuse/cryogenic networks → hybrid machines. Own GTIE only, safe stop default.
- PLANETARY: dimension access audit, authorized deployment, ME orchestration, actual orbital structures, bounded virtual simulation. Requires ROBOTICS/ARCHITECT/DIGITAL.
- WONDERS: individual functional structures + uniqueness/commissioning + persistent unlocked effects + bounded active operation. Depends on completed relevant thematic vertical slices.
- AUTONOMY: deterministic planning, scoped goals, budgets/reserves, proposal then authorized execution, fleet reproduction limits; requires all relevant interfaces.
- ENDGAME: original final achievement detection, all seven wonder states, integrated experiment, actual statistics, personal postgame challenges and specialty technologies.
- QUEST/UX/QA: continuous across all milestones; no quest claiming unimplemented mechanics are functional.

## Quality contract
Per slice: design ID and acceptance criteria; API source evidence for exact pack version; unit/integration tests; game verification when feasible; three language keys; migration/safety checks for persistent state; release notes with limitations; CI URL/commit; performance measurements, not estimates. 
Stability: no forced chunks, bounded work/tick, conservation checks, escrow/journal, restart tests, invalid input rejection and protected areas. External agent uses least privilege; online blueprint input data only. Never publish credentials or private workspace links in public repo. 
Release channels: prealpha source/CI experiments labelled non-playable; alpha installable slice with verified gates; beta integrated feature set and migration checks; stable themed release only after test matrix; no automatic merge of unverified branches. Existing world install always with backup and documented migration. License choice required before public distribution of third-party assets.

## Autonomous iteration protocol
Existing engineering schedule every 3h (not continuous work between runs). Read current repo head and latest CI, inspect open issues/PR, select smallest next testable task, implement actual code, test and commit to feature branch, verify checks, update issue/PR/CHANGELOG and Confluence for material progress. Avoid duplicate CI jobs, no force push, no weakening tests, no touching user game server. Use GDD 1.0 instead of earlier brainstorming defaults where conflicts exist. Never claim written code = compiled = game-tested. Keep daily report separate. Do not initiate new design rounds unless requested. Document open technical decisions with safe reversible defaults. 
