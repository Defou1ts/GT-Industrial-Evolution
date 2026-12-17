# D06 · Industrial Architect · Design 1.0

14 December 2026 · GTNH 2.9.0 · Planned construction workstream 0.6
[Blueprint and acceptance fixtures](D06-blueprints.md) · [Engineering backlog](D06-backlog.md) · [GDD §9](../GDD-1.0.md)

The product choices below refine GDD §9. All dimensions, UI defaults, budgets, algorithms and fixture values are proposals. No implementation or external AI access is claimed. Preserve current MV HANDOFF. The final product exposes planning and simulation from the start of a new world. Later equipment gates execution and automation. Milestone sequence and player unlock tiers are distinct.

## Product decisions

| Vote | Player-visible outcome |
|---|---|
| 1 | Start a project by surveying the existing base and expanding around operating lines. |
| 2 | Compare achievable current production with a future layout and its missing technology. |
| 3 | Level the proposed footprint and quantify excavation and fill. |
| 4 | Generate coherent exteriors, interiors and lighting, walkways, underground service spaces, landscaped streets and working control rooms. |
| 5 | Set a future output target and get a phased build plan. |
| 6 | Compare multiple infrastructure routes by material cost, service access and redundancy. |
| 7 | Provide a summary, step playback and failure scenarios including pump loss. |
| 8 | For a visual improvement request propose different layouts while preserving required production. |
| 9 | Compare retrofit cost and downtime under an explicit production floor. |
| 10 | Share geometry, palettes, materials, stages, utilities, disabled production rules, robot infrastructure, scenarios and expected metrics. |

## 1. First session in the in-game 3D editor

Select Survey existing base, one dimension and two corners. Show the proposed volume, permissions and known coverage. The server reads only loaded authorized cells in bounded pages. Mark unknown, protected, changed and unsupported cells distinctly. Never replace missing data with air. For unauthorized cells reveal no block or inventory details. No force-loading, automatic claims or world edits. An empty authorized plot remains a valid starting point.

Create an immutable baseline and a separate draft. Preserve active machinery, required casings, ports, power, ME links, fluid paths, access routes and user pins by default. A lock includes position, orientation and required clearances. Unknown dependencies block automatic demolition. Moving a protected working line requires a scoped reconstruction proposal. Aesthetic changes never remove a pin implicitly.

Use orbit, pan, zoom, level cuts, layer toggles, snap, rotate, measure, undo/redo and named revisions. Layers include terrain, architecture, process, ME, EU, fluids, heat, traffic, safety clearances, construction phase and simulation. Clicking an error selects its affected block and lists a repair. Master plan aggregates districts with lazy detail. A colony has a separate plan. AI and a live ME network are optional for editing.

First useful slice: scan a running workshop, pin one line, draw an adjacent platform, compare two elevations, preview cut/fill, save, reopen and overlay a manual hologram. A changed block invalidates the affected quote. The original workshop must keep processing throughout. No world writes by the planner.

## 2. Output target and stage planning

The player selects concrete product, permitted recipe alternatives, current target, future target, minimum output during reconstruction, measurement window and optional material or footprint limits. Item and fluid units remain separate. Use 1,200 loaded simulation ticks per nominal minute. Show measured wall-clock rates separately when available.

Compare Current baseline, Buildable now and Future. For every missing technology list the exact unavailable gate and affected stage, such as unverified host profile, machine tier, cleanroom, coolant, ME capability, research or missing component. Distinguish unlocks from stock shortages. Where no verified path exists, show maximum demonstrated capacity, bottleneck and gap. Never label speculative capacity buildable. Future geometry can reserve space without bypassing progression.

For one deterministic operation, theoretical units/min = 1200 × output count / supported duration ticks. Round required physical lanes up. Simulate the full chain with finite buffers and shared constraints. Preserve the D02 one-lane rule, all original requirements, tools, side outputs and exact costs. For chance processes give a seeded distribution and confidence, not a guaranteed lower bound. Do not count transfers, borrowed stock or the same output twice.

Plan backward from the future footprint. Reserve section ends, port faces, utility trunks, access, robot turning and landing areas. Each phase declares prerequisites, demolition, temporary utilities, ordered placement, new peak demand, material holds, verification, fallback and unlocks. Charge only for actually built items. Render future-only space as a separate overlay. Revalidate phase N before N+1.

## 3. Terrain and architecture

A platform has a footprint mask, foundation depth and elevation. Offer editable level candidates with explicit cut, fill and retaining/support costs. Count solid cells above the finished surface inside the clearance volume as cut. Count missing foundation cells through the chosen depth as fill. Count replacement of unsuitable material as removal and new placement. Separate water, lava, protected structures, unsupported soil, cavities below foundation and unsurveyed areas as blockers or engineering tasks. No implicit fluid deletion or unsupported floating foundations. Reuse excavated material only after compatible recovered drops have been measured. Estimate separately gross materials, recoverable forecast, confirmed usable stock and shortfall.

Clean sci-fi is the default style. Supply coherent palette roles and user presets for other GDD styles. A district style controls repeated bays, materials, accent colors and signs while permitting local overrides. All six packages participate in generation:

| Layer | Required checks |
|---|---|
| Facades, glazing, roofs | Match bay rhythm, preserve service faces, roof extensions and machine clearances |
| Workshop interiors | Walkable aisles, lighting coverage estimate, consistent color plus text labels |
| Bridges and viewing galleries | Continuous walkable paths, headroom, safe edges and sightlines |
| Technical floors and shafts | Separate utility paths, future conduit space and accessible service panels |
| Roads, courtyards and greenery | Respect robot crossings, building entrances, growth envelopes and expansion reservations |
| Control rooms | Real D01/D04 display endpoints where unlocked, authorized telemetry and view toward the shop floor |

A decorative block must never silently substitute for a required functional one. A future screen is a labeled placeholder in the draft only. Validate doors and emergency access with the actual movement profile. Unsupported collision shapes or lighting results reduce confidence and identify affected cells.

## 4. Engineering alternatives

Generate cost-first, service-first and resilient candidates where feasible. Return distinct feasible layouts only. If the constraints allow just one, explain why. Evaluate actual ports and facing, available space, power ratings and losses where supported, ME topology and channels, pipe throughput, heat rejection, independent access and D05 routes. Never create a new electrical simulation that replaces GT. A line on the diagram is a proposal until a compatible adapter validates it.

Show BOM by material, excavation, cable and pipe lengths, inaccessible service faces, shared failure points, expected production, peak EU, cooling margin and remaining corridor capacity. User weights may rank feasible alternatives. No universal currency or hidden weighting. Two cables through a shared vulnerable shaft or two branches using one pump do not provide independence for failure of that shaft or pump. Compute cut sets for declared failures. Verify switchover equipment, capacity and delay before calling a backup usable.

## 5. Digital twin

Simulation runs against the same immutable design revision and a recorded ruleset. Compare baseline and alternatives with equal inputs, starting buffers, horizon and random seed. Never tick actual machines or mutate world inventories. Full planning is available early. Mark every driver as measured, derived, estimated or unknown with source and coverage. An unknown safety-critical input blocks automated execution of that phase. No invented zero readings.

Summary shows delivered versus newly produced units, bottleneck, output floor, stock drift, peak power and heat, service access, recovery time and uncertainty. Playback supports pause, step, scrub from checkpoints and inspect a causal chain from a failed pump through reduced cooling, a thermal trip and lost output. Derive summary and timeline from the same event trace. Use the approved D03 model when supported. Ship scenarios for pump loss, power interruption, depleted input, blocked output and blocked robot corridor. Player edits event start, duration and affected component.

Keep shared resource accounting across districts. Include D04 holds, expected receipts and D05 route occupancy. No projected delivery counts as observed. Enforce deterministic bounded work with visible partial status. Candidate budgets: 256 survey cells per project per tick, 2,048 globally, 16 KiB per response, 120 chart points per page. Use fair queues, revision invalidation, cancellable simulations and off-thread processing of immutable data only. Measure performance before increasing limits.

## 6. Architect assistant

Input example: make this workshop brighter, preserve 1,000 plates/min, keep the operating machines pinned. Produce multiple structurally different drafts when feasible (e.g. perimeter gallery, central glazed spine, elevated control room with side service floor). Each draft includes changed geometry, displaced utilities, cost delta and identical production validation. Palette-only changes do not count as different layouts. If no variant passes, explain the limiting pin and suggest a scoped relaxation. Never lower the target automatically.

Local deterministic generation works without a model. Optional external or local agents receive only explicitly scoped, redacted snapshots. Accept a structured patch against a base revision and validate via the same engine as manual edits. No server commands, file access, invented blocks, live credentials or arbitrary code. Redact revoked scopes, log decisions, cancel pending operations on revocation and prevent stale apply. Draft generation grants no construction authority. Later delegated execution requires an explicit area, cost ceiling, permitted actions and revocable policy.

## 7. Live reconstruction

Offer parallel temporary production, rolling section replacement and a hybrid. Each plan shows peak up-front materials, reusable equipment, temporary infrastructure, elapsed time, affected-section downtime, plant downtime and lost production relative to baseline. Filter by the player's minimum output first, then compare cost and time. A cheaper infeasible plan stays visible with its first failing window and the exact deficit.

Default floor is actual newly completed final product in every rolling 1,200 loaded ticks across phase boundaries, evaluated per protected product. Track the lowest supported rate and longest zero-output gap separately. For uninterrupted operation add a player-defined maximum gap. An inventory delivery guarantee is a separate optional measure. Require representative prehistory before starting a protected cutover. Compare under normal operation and separately selected mandatory fault scenarios. Unselected stress tests give warnings. Simulation estimates are conditional, never an unconditional uptime promise.

Before a cutover verify current measured production, claims, route continuity, temporary capacity, footprint revision, spare materials and rollback feasibility. Build and validate replacement capacity first. Stop new admissions only to affected equipment, drain D02 work, migrate D04 pattern custody and preserve D03 thermal state. Switch routes and verify real output before releasing old equipment. If measured margin disappears, suspend later destructive work and use the last verified fallback when safe. Do not promise reversal of irreversible world edits. Explicitly identify points of no return. Unknown drops or tile state require manual resolution for that block.

## 8. Building and D05 handoff

Execution stages are manual hologram, authorized paid decorative placement, then IV+ approved robot work. Holograms supply steps and mismatch highlights only. Every mutation checks current identity, reach, permissions, claim, orientation, materials, supported placement handler and active phase. An order cannot place any unearned technology.

D06 owns the versioned manifest, placement intent, expected precondition and postcondition. D05 RB-33 owns the scanner/installation tool bridge. Share one fixture, without waiting for RB-33 to finish before defining the API. One task ID, one executor lease, one debit and one verified result. Conflicting blocks halt the step. Ambiguous writes enter recovery without repeat debit, free refund or duplicated block. See companion contract for transfer and recovery cases.

References: [D01 #13](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/13), [D02 #16](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/16), [D03 #18](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/18), [D04 #20](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/20), [D05 #22](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/22).
