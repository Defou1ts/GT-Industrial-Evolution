# GTIE · Product Vision and Development Roadmap 2.0

D00 · 20 December 2026 · owner decisions, implementation queue and acceptance. Supersedes the order of work in [1.0](development-roadmap-1.0.md). Preserve its release checks, GDD 1.0, original GTNH recipes, progression, tier requirements and D01–D15 design intent. No feature below is a release claim. IDs and delivery splits are engineering choices.

## Player outcome

Spend less time repeating a solved job. At MV, one craftable instrument should solve a local problem. Shared automation may require an industrial network. Use AE2 where already unlocked, including early access in an existing pack. Never grant AE2 or skip original gates. First recurring benefit: one review for all missing plates, wire and circuits. Unattended orders come later under D04 permissions and budgets.

## Audit at e729e814eadda14b8a7c2c5609575cf3bc312f90

| Evidence | Practical decision |
| --- | --- |
| ConfigurationTool, MonitoringCover, GtTelemetryAdapter, TerminalView | Keep machine state, location, energy buffer and startup diagnosis. A machine waiting for charge is actionable. Buffer samples cannot establish grid generation or consumption. |
| MTEIndustrialController, NetworkRegistry, NetworkSavedData, TerminalSession | Reuse powered infrastructure, owner checks, freshness and restart handling for shared control. Local checks should work without an entire district. |
| NetworkRecipes and NetworkQuestTask, staged kit and BQ tests in HANDOFF | Keep the seven assembler recipes and twelve staged tasks. No proof of a complete owner playthrough. No forced quest replacement. |
| Recent sensor-link recovery and scripted inventory variations | Retain working safeguards. Park additional combinations, sorting and filters until a reproduced blocker or a D00 dependency. No deletion justified by this audit. |
| Production sources at baseline | No connected replenishment, hive servicing or editable 3D expansion workflow identified. Measure usefulness by finishing these loops. |

## Execution order

**27 December 2026 · [Industrial Architect 9 × 9](architect-9x9.md) comes first.** After critical fixes, deliver AX-01 through AX-10 as playable steps. Preserve release gates. The original S/B/A ordering below is the fallback after available Architect work.

Critical regressions, loss, duplication and unauthorized writes take precedence. Keep QA-001b as a separate foundation acceptance track. Assess MV readiness on 21 Dec. Retry blocked login only on changed prerequisites. Keep the 0.1 release gate. D00 authorizes early experimental slices before acceptance, separate from 0.1 release content. Keep work in reviewable commits on the active development branch, isolate optional integrations and keep foundation independently buildable. No automatic release or merge.

Outside the Architect priority, take the first unmet feasible S task. On a concrete dependency blocker, record evidence, retry condition and remaining step, then switch within the same run to B, then A. Recheck conditions each run and resume the highest unblocked priority. A large task alone is not a blocker. If all three are blocked, work on a feasible downstream player outcome or report the exact impediment. Avoid repeated tool setup and cosmetic fallback work.

## 1 · Stock Manager · D04

- **S1 Local shortage list.** From a Survival-obtainable instrument (prefer the existing Configuration Tool), select an accessible loaded inventory. Record exact sample identities including metadata and NBT without consuming samples. Set independent targets for plates, wire and circuits. One view shows held, target, shortage and scope. Refresh after a stack changes. Permission denied, disconnected or stale means unknown, never empty. No item movement. First useful subtask S1a: set a target for one sample, read the live count and display the deficit. S1b: persist several targets per owner and show one combined list after reopening.
- **S2 ME planning.** Bind the shared view to one authorized ME storage domain using pinned AE2 APIs. Read stock once per domain, account for outstanding deliveries exactly once. Do not sum a local mirror and ME. Show missing patterns, blocked CPU, unavailable quantities and batch rounding separately. Preserve local use without AE2. Check permissions and powered state server-side.
- **S3 Confirm all.** One explicit confirmation submits eligible lines as ordinary AE2 crafting jobs. Preview blocked lines separately. Revalidate snapshot, rights and outstanding work on submission. Changed plan requires review. Track accepted IDs, handle partial rejection, double click, reconnect and restart without duplicate requests. Freeze ambiguous submissions until reconciled. Show delivered versus pending, refresh after delivery. No silent retries, free inputs or ongoing auto-submit.
- **S4 Prove the loop.** In an isolated authorized session use legal recipes, materials, power and real outputs. Record actual craft path, accepted jobs, inventory difference and manual actions. Repeat after withdrawing stock. Count only delivered items as held.

Fixture for S1–S4, not measured play data: targets 128/64/16, held 80/24/12, inbound 16/0/0. Plan 32 plates, 40 wire and 4 circuits before batch rounding. Local mode without inbound information shows physical gaps 48/40/4 and labels its scope. With all jobs accepted a second review must request zero additional units assuming unchanged stock and no rounding surplus consumed.

## 2 · Forestry service · D10

- **B1** Craft and attach a local MV service device to a supported Forestry housing. Verify the pinned housing API. Collect products into an adjacent permitted buffer. Full output pauses without losing products or moving breeders.
- **B2** Restart an eligible cycle from a designated pair under existing housing rules. Protect the last valuable princess by default and respect configurable reserves. No substitute pair without policy. Show why a cycle stopped. Verify two cycles and interrupted transfer with conserved inventories. Pair optimization comes later.

## 3 · Industrial Architect · D06

- **A1** Select two corners with a local tool. Scan a bounded permitted region of the existing base. Render a rotatable in-game 3D view with operating equipment marked. Mark unloaded space unknown. No forced loads or world edits.
- **A2** Place a ghost extension, show collisions, clearance and material delta, save and reopen the proposal. Verify the original line keeps running unchanged. Defer construction, AI and full simulation.

## Next outcomes in proposed delivery order

| ID | Minimum useful release |
| --- | --- |
| E1 · D03 | Measure generation and consumption across a defined connected boundary over the same ticks. Show deficit, storage contribution and unknown coverage. Validate with bender and wiremill. Never infer total flow from charge alone. |
| P1 · D04 | Preview compatible bending recipes, costs, conflicts and selected destinations. Consume real blank patterns and place ordinary encoded patterns in chosen interfaces after confirmation. No overwrite or loss on interruption. |
| F1 · D04 | Per-recipe fluid policy. Default reserve a complete batch in physical tanks before dispatch. With 10 of 16 operations supplied, wait without pulling items. Partial execution requires an explicit rule. |
| M1 · D02 | Compact real modules with internal buffers and fewer external pipes and interfaces. Compare equal recipes and output against standalone GT. Preserve costs, physical parallelism and byproducts. |

## Long-range dependencies

D01 districts and D03 measurement support D02 factories. D07 materials and D08 research unlock optimizations alongside D04 budgets. D05 robotics executes D06 plans. D09 arcane and D10 biological production feed D11 colonies. D12 autonomy precedes D13 wonders and D14 final testing after original endgame. Apply D15 epoch checks and caps throughout. These are dependency groups, not a requirement to finish whole branches before useful early slices. Retain the 1.0 roadmap for full milestone scope. Revisit downstream ordering after the first three outcomes.

## Evidence per iteration

Report in Russian what the player can do in Survival, actual item names, crafting machine, ingredients, unlocks and shortest use path. Compare the same repeat order from the same starting screen, stock, patterns and authorized materials to the same accepted-job state. Count each deliberate click, key command or field submission once. Separate one-time setup, repeated work, confirmations and machine wait. Record baseline and new counts with evidence, or mark unmeasured and explain. One confirmation does not mean one total action. For unrelated features use their own comparable scenario. Keep code, build, isolated test and full-pack play evidence separate. No manual QA from the owner.
