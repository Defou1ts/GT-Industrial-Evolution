# D10 · Industrial Genetics | Design 1.0

[GDD](../GDD-1.0.md) · [Facility and content catalog](D10-catalog.md) · [Engineering queue](D10-backlog.md)

Future milestone for GTNH 2.9.0. Preserve the MV network handoff. This specification covers fictional game mechanics only. Player decisions below are fixed for this draft. Numeric tuning, IDs, unlock evidence, dimensions, species and API bindings are proposals pending pack tests. Never modify native Forestry machines or their probabilities.

## Ten decisions

| # | Player choice | Acceptance |
|---|---|---|
| 1 | MV hive service first, pair selection later | Service can run without access to the pair planner |
| 2 | Two goal modes with tradeoffs | Compare an explicit species and trait target with a comb throughput target |
| 3 | Log a discovery immediately, require confirmation for editing | A single observed trait appears in the archive with editing locked |
| 4 | Complete collection card | Render the six views below even when a source is unavailable |
| 5 | Protect the last princess by default | Concurrent automation respects a configurable higher floor |
| 6 | More physical sections and paid density upgrades | Each section enforces a hard capacity even with unlimited power |
| 7 | Separate climate buildings or costlier isolated sections | Both layouts support the same valid conditions and report costs |
| 8 | New GTIE species supplies special combs | A processed comb supplies the first D09 living component independently |
| 9 | Rare outputs require prior material access, reagents and processing | No raw comb can unlock or directly yield a gated rare material |
| 10 | Five priority systems | Station, archive/editor, apiary, orchard/crops and new species routes ship as testable slices |

## First play session

1. Link a permitted loaded hive and a bounded local output chest to an MV station. Show species, occupancy, free output space, protected stock and the next permitted action. No ME, IPU rack or remote archive required.
2. Collect only completed native products. Sort actual offspring by immutable item data. Auto-return eligible stock to the same approved line only under the reserve rule. No cross-pairing in service mode.
3. If only one princess remains, show “1 held / 1 protected / 0 available” and keep collecting safe products. Provide a locator and a manual management action. Never silently lower the reserve.
4. After a verified service cycle, unlock a guided pair preview at the appropriate progression gate. Show candidate items, unresolved conditions and expected outcomes before any cost. Initially require player approval. Later allow bounded replay under D04.
5. Keep native outcome authority. With missing adapter support show observations only. Do not consume inputs, fabricate ancestry, claim guaranteed outcomes or register impossible quests.

## Custody and multiplayer

Default reserve per team and species is one accessible princess in protected physical storage. The player may raise it or pin specific specimens. Queens, drones, predicted offspring, active jobs, unloaded inventories and remote snapshots cannot satisfy it. Unknown species stay protected. Track an actual slot plus inventory incarnation and revision. A movement changes custody, never species count. Distinguish identical item copies without adding arbitrary NBT to native stock.

Available = max(0, verified eligible count − unique outstanding debits − max(configured reserve, pinned count)). Pins must be eligible, unclaimed members of the counted set. Disallow pinning a claimed item. Choose protected slots first and never lease them. If the floor exceeds stock, block new use and warn. Count only storage for which the adapter can enforce exclusion across all automation paths. Keep protected stock outside exposed ME export slots. External unmanaged hives cannot be promised protection.

Use one server ledger for local, district, AE2 and grouped work. Lock by team, species and stable slot order, recheck permissions, count and revisions at commit. A claim becoming an actual withdrawal removes that claim and that item from the eligible pool together. Reconcile interrupted moves using durable operation IDs and physical receipts. Unknown custody blocks reuse. Manual withdrawal by the authorized owner is explicit and audited. Do not synthesize replacements. On membership change or lost inventory invalidate stale plans.

Test three princesses and floor two. Two simultaneous requests each seek one. Exactly one succeeds. With one held and floor one, any number of automated requests succeeds zero times. Raising a floor cancels unstarted claims that would violate it. Never reverse a paid native operation.

## Archive and Genome Studio

Authoritative native analysis emits a discovery keyed by game registry ID, trait and variant. Preserve unknown or removed variants as read-only records. Proposed confirmation requires two different verified game specimen observations with distinct native event IDs and stable custody evidence. Re-scanning, moving an item or importing a blueprint cannot qualify. If identity cannot be proven, require an explicit supported in-game confirmation task. Confirmation unlocks eligibility. Editing also requires the editor tier, compatible native combinations, original permissions, real inputs and any required GTIE study. Only server receipts can unlock progress. A record alone never creates a specimen.

| Collection view | Display and action |
|---|---|
| Lineage | Known parent links, attempts, outcome and provenance. Unknown edges stay blank |
| Traits | Discovered, confirmed, missing and eligible states with exact lock reason |
| Carriers | Accessible matching items ranked by target coverage. Locate stock and show pins or outstanding claims |
| Habitat | Host-reported game climate and flower requirements versus actual room. Link to D06 preview |
| Output | Real products credited once per completed cycle. Show units per loaded game hour, observed window and idle share |
| Progression | Related recipes, real quest events, research prerequisites and next available task |

Rate = 72000 × credited product count / elapsed loaded game ticks over the selected window. Include idle time. Empty windows show unknown. Mark short samples and exclude transfers, return trips and forecast output. Group rates use one common elapsed window. Display wall-clock performance separately if available.

**Goal A.** Select species, required and preferred game traits. Reject incompatible requirements explicitly. Rank legal alternatives by preferred coverage, additional costs and retained reserve.

**Goal B.** Select comb, required units per game hour and allowed buildings. Estimate viable options using comparable observed rates and actual capacity. Mark unknown data. Show the nearest feasible shortfall when no plan fits.

Both modes present at least two non-dominated options when available. Example with synthetic rates: 12 colonies × 10 combs/h at 8 EU/t each or 8 × 15 at 16 EU/t each. Both yield 120/h before downstream limits. The latter saves four slots at 32 EU/t extra. Keep protected stock, gate, climate and reagent constraints hard. Never execute from preview. Revalidate before dispatch. Authorize D04 trial, time, EU, IPU and stock caps separately.

## Scaling contract

The physical controller owns section capacity and game clocks. Native mode leaves the host solely responsible for outcomes. Grouped mode accepts only qualified GTIE sections whose simulated semantics have passed parity tests. Unsupported native effects stay physical. No global acceleration of Forestry.

Group only equivalent species, game traits, lifecycle state, local conditions, modifiers, output policy and owner. Preserve individual identity references, lineage and deterministic event streams. Snapshot and freeze at a paid cycle boundary before a mode change. Persist a single owner token and resume from its committed generation. A rollback never leaves two producers. No per-colony TileEntity or world tick. Work is bounded by configured per-tick section and event budgets, with a fair cursor. Defer excess work without free production.

Require structure, real inputs, energy, compute, habitat and output room before starting a paid cycle. If full, keep earned goods in bounded custody and stop new work. Suspend on unload without catch-up for this milestone. A lost density module blocks new starts above capacity. Preserve existing stock, allow safe evacuation and show exact overflow. No rerolls after restart. In server tests compare physical and grouped outcomes, costs, remaining state and lineage from the same fixture. Profile 32, 320 and 3200 slots, recording tick costs, memory and queue delay before selecting server defaults.
