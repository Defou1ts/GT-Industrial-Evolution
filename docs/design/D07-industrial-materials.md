# D07 · Industrial Materials · Design 1.0

14 December 2026 · GTNH 2.9.0 · Cross-milestone content
[Process catalog](D07-processes.md) · [Codex backlog](D07-backlog.md) · [GDD](../GDD-1.0.md)

Status: planned design. Preserve the active MV queue, original recipes, stable IDs, existing saves and original progression. D07 spans multiple releases. Do not make the first MV parts wait for AE2, IV robots or late science. The votes are binding. All names, scores, costs, fixture values and thresholds are candidate defaults for playtesting.

## 1. Decision register

| Vote | Player contract |
|---|---|
| 1 | One MV blank feeds structural supports and service/drive parts through different operations. |
| 2 | Use an existing GregTech analog when properties and tier match. |
| 3 | Keep automated early products useful both as low-cost final parts and higher-grade feedstock. |
| 4 | First meaningful comparisons are robot mass and motion EU, repair cost and returned materials. |
| 5 | A full processing route determines the grade. Include casting, quench and finish for the metallic example. |
| 6 | Measure each batch, sort into finite warehouse categories and retain a report. |
| 7 | At the required tier, build the line and complete the first batch. No additional GTIE research gate to start series production. |
| 8 | Dismantle spent parts into base feedstock with losses. No remanufacturing of functional items. |
| 9 | Player-ordered automatic substitutes with mandatory minimum-property checks. |
| 10 | Cover MV structures, HV drive composites, EV electrical ceramics, IV lightweight parts, thermal materials and late ichor/biocomponent hybrids. |

## 2. The first production loop

From an existing MV workshop open the part comparison, select a compatible base material, cast one common blank family and split a batch between support and drive routes. Inspect the measured grade and the warehouse count. Manufacture a support and a service sleeve, then verify another batch starts without a research check. Later a worn sleeve returned by the depot can be dismantled. Add the service-center demo only after its real service command exists.

The first accepted batch writes an idempotent mastery event keyed by team and route. Verify actual server-side completion, positive paid inputs, all gates and a deposited conforming output. A transfer, imported stack, rejected batch or quest Detect grants no credit. The event is evidence for tutorials and later science. Losing it must not stop an otherwise valid production line. D08 can improve inspection, planning or optional GTIE processes. Keep all actual host, material, magic, genetic and original research prerequisites.

## 3. Material resolution

Resolve per functional role and form. Record the pack pin, source registry identity, required form and quantity, obtainable tier and stations, evidence for relevant property bands, processing compatibility, recovery vector and actual survival path. A similar name, texture or ore tag alone is insufficient. Where multiple proven equivalents exist, select a stable pack default and show the comparison. Missing evidence stays unresolved until reviewed.

Use matching GT feedstock directly. A GTIE finished part may still carry a distinct function or standardized grade. Add a new raw material only for a documented missing role and approved bootstrap path. Do not patch the original analog, broaden global ore dictionary matches or register mirrored cheap recipes. Add no world generation. Recheck material mappings on pack changes and preserve published items and keys. For D01, resolve the analog before committing its provisional nickel-steel formula. If already published, keep the old path readable and usable and avoid duplicate registrations. Do not silently change the bill of an existing original machine.

## 4. Separate route grade from batch quality

Route grade identifies what the part is designed to do. Quality category describes conformance to that route. A precision support cannot act as an electrical insulator merely by scoring highly. Each accepted category has a conservative, fixed property profile. Identical stored parts must always have identical game behavior.

Proposed batch flow: planned → inputs held → in process → inspection pending → measured → sorted → deposited. Each committed batch has one route revision, homogeneous feed lots, a fixed quantity and recorded measured stage results. Split at feed or settings changes. An interrupted stage retains its input custody and paid progress. Do not grant a fresh result after a restart, reinspection or buffer change.

Candidate deterministic inspection uses three normalized deviations from the selected recipe window: forming, treatment and finishing. For advanced profiles each adapter maps actual observed stage conditions to a declared integer penalty. For early MV, station configuration, executed treatment route and paid finishing pass supply the three readings. A valid simple route must achieve Standard without precision equipment. Missing readings block certification. Do not award unmeasured perfection. Recipe prerequisites are hard gates independent of score.

Prototype score Q = max(0, 100 − formingPenalty − treatmentPenalty − finishPenalty). Show all three penalties and the stage to improve. No random grade rolls. The process catalog supplies the discrete MV test profile. Numeric windows are game balance, not real material specifications.

| Score | Warehouse key | Allowed destination |
|---|---|---|
| 0–59 | reject | Segregated feed for dismantling only |
| 60–79 | utility | Compatible noncritical roles |
| 80–94 | standard | Qualified normal service |
| 95–100 | precision | Qualified precision uses or explicitly permitted substitutes |

A higher score inside one band never changes mass, repair cost or recovery. For 89 and 92 from the same route and material profile both stacks have the same identity. At 95 the category changes. A change of material with a different certified mass or recovery vector requires its own finite profile. Do not conceal different physical behaviors behind one item key.

Batch record: lot ID, recipe version, concrete feed vector, equipment and operation refs, three readings, score, category, count, actor/team, game tick, reserved output and settlement state. Store this in the server production journal. Keep 256 recent settled reports per line as a provisional bound and compact older results into counters. Never discard unresolved custody evidence. Once interchangeable stacks merge, the UI can show producing batches and quantities, but cannot identify which individual item came from which lot.

## 5. AE2 and automation

Serialize only finite material profile, part/form, route grade and category as stable registry variants. No score, UUID, timestamp or production history on a stack. Worn parts are segregated spent variants with fixed recovery profiles. A partially worn functional assembly retains actual wear under D03 in protected service custody. Do not merge it with new certified stock or clear its state via ME. Retire it into spent form only by an authorized irreversible transition.

Reserve worst-case capacity for each possible result or one protected holding buffer that can hold the entire unsorted lot. When blocked, retain the measured result, stop new work at capacity and report the obstructed destination. No automatic downgrade, void or reroll. Count accepted final production once. Sorting and transfers are separate flow metrics.

Pattern Studio can promise a concrete output only where the actual qualified operating envelope guarantees that category and amount. For variable outcomes, use a bounded D04 production policy feeding audited stock. Supply exact ME requests only from physically existing stock or a verified deterministic recipe. Do not represent expected precision yield as guaranteed. Count held/inbound lots once and keep hard reservations separate from soft quotas.

## 6. Part choice, energy and service

Compare compatible parts side by side with certified mass, robot journey EU, spare BOM and processing EU, recovered quantities and unrecoverable losses. Display missing price information as unknown. No universal cost score. Repair cost means the actual replacement parts, paid service work and logistics. Never subtract forecast scrap from the required up-front stock. Honor D03 lifetimes, D02 host limits and original energy rules. No global GT equipment changes or hidden speed/parallel multiplier.

Initial D05 integration changes only the structural share of motion cost. Let r be the mass of qualified replaceable structure divided by its reference mass, with a positive verified denominator. Candidate model per step = ceil(base × (0.6 + 0.4 × r) + original occupied-slot surcharge). Restrict the initial table to r = 1.00, 0.75 or 0.50. Use fixed-point checked integers. This replaces the corresponding part of the base calculation once. No extra charge for the same mass. Existing payload limits, hover, service energy, IPU, battery capacity and reserve policy stay intact. Requote both directions before departure or after an authorized dock refit.

Fixture for a wheeled robot carrying one occupied slot, using D05 defaults: reference 1,100 EU/block, r=0.75 costs 1,000, r=0.50 costs 900. Across 40 loaded steps the middle option saves 4,000 EU. For a hypothetical 120,000 EU extra manufacturing cost it takes 30 such trips to break even on EU alone. Show material differences separately. A 100% reference profile must reproduce pre-D07 movement debit exactly. Do not change chassis mass in flight or reset charge during a swap.

## 7. Dismantling and custody

D03 or D05 returns the spent part once. Accept only known empty eligible spent profiles. No live module, charged item, leased component, open inventory or active operation. A dedicated teardown consumes that part and returns a strict subset of its certified recoverable base vector. No output of working motors, functional cores, magic unlocks or living organisms. Protect original machine and tool behavior.

Use integer material subunits. Each output vector must be bounded component by component by the minimum proven input vector for all histories sharing a key. If this cannot be established, split profiles or block recycling. Reject positive loops across alternate recipes, conversion, reject processing and common aliases. All lossy paths must destroy some nonzero material value. Round down once per defined batch, never up. Register any unrepresentable residue as explicit process loss in the report. A blocked return cannot destroy the part. Reserve all outputs before consumption. Test normal restart and interrupted debit/credit, preserving ambiguous states for recovery.

## 8. Automatic substitution

Default exact request. Player creates an ordered allowlist per district and part role, with bounds on quality, mass, service compatibility, tier, permitted cost, minimum safety properties and protected stock. Editor offers automatic use only for authorized GTIE work. A player policy can tighten mandatory machine constraints but cannot relax them. Higher grade is never implicit authorization.

At admission try exact eligible free stock first, then allowed alternatives in the specified order. Verify role, form, mounting interface, original recipe acceptance, certified minima, maximum mass, current thermal/electrical requirements, D03 equivalence, D04 budgets and D05 return range. Unknown critical properties disqualify a candidate. Recheck authorization, availability, policy revision, quotes and destination at atomic reservation. On a race re-evaluate the remaining candidates within a bounded attempt count. No eligible item means visible shortage with per-candidate reasons. No silent craft of an unapproved variant.

Lock the selected concrete profile into the operation. In-flight equivalent service preserves progress and only accepts certified equivalents under D03. A different mass or rating that changes an active operation requires drain and a fresh quote. Never substitute inside a committed ME pattern, a concrete external delivery promise, an original GT recipe or an active robot mission. D06 imports local preferences disabled. Recompute BOM, routes and estimated costs before approval.

## 9. Evidence and interfaces

Use D01 district ACL and measured event history, D02 reservation and recipe semantics, D03 equivalent service, D04 attributable stock, D05 custody and D06 revision validation. Keep server authority, bounded pages, no forced chunks, EN/RU/DE and optional integrations isolated. Acceptance needs survival sourcing in the actual pack with GTNL, real NEI and ME checks, negative cases, migration, multiplayer races and fault recovery. All fixtures use disposable environments. Report blocked capabilities and never ask the PO to test.

Design dependencies: [D01 #13](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/13), [D02 #16](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/16), [D03 #18](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/18), [D04 #20](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/20), [D05 #22](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/22), [D06 #24](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/24).
