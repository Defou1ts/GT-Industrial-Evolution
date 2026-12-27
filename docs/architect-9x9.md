# Industrial Architect · 9 × 9 chunks

Owner priority · 27 December 2026 · [D06 #23](https://github.com/Defou1ts/GT-Industrial-Evolution/issues/23) · [SCADA B](ui-design-system-1.0.md)

**Target, not release status.** A solo player opens a plan around an existing MV line, generates a detailed multi-level industrial complex, explores it at campus, room and block scales, edits a wing, reviews materials and follows a 1:1 staged guide. The local editor works without a model provider, robots or an ME network. All placements are proposals for manual construction. Preserve progression, materials and existing equipment.

![Example floor and service levels](architect-9x9.svg)

## First useful build

From an existing SurveyView, enter the master plan and return to the same scan, view and draft. A1–I9 run west to east and north to south. E5 contains the original anchor (the first survey click when available, otherwise display and explicitly pin the chosen origin). Keep the anchor fixed when the player walks or changes local scans. Compute chunk indices using floor division. Each cell has a 16 × 16 inclusive footprint. Display world, dimension, selected sector bounds, player marker if inside and actual coverage. A selected unsurveyed sector is a design location, never a claim of free terrain. Never require the two far corners to fit one Survey.

Example for an anchor at X=-1, Z=16: E5 spans X=-16…-1 and Z=16…31. A1 starts at (-80,-48), I9 ends at (63,95). Validate bounds and dimension. A 144 × 144 plan covers 20,736 columns per level. One 16 × 16 × 16 survey page contains 4,096 cells, below the existing 8,192-cell maximum. A full base must never require one huge Survey, one giant packet, or a full rescan on every edit.

## Delivery queue

Use AX as implementation slices of D06. Keep AR acceptance and release gates intact. Ship the first unmet playable action. Split large rows into smaller connected actions with evidence, reuse working code and do not claim a whole row for one partial step.

| ID | Player action and observable acceptance |
| --- | --- |
| AX-01 | Open the 81-sector plan from the real survey UI, inspect A1, E5 and I9, see selected world bounds and partial coverage, return without losing local edits. No neighbor chunk reads. |
| AX-02 | Attach two adjacent authorized scans, rescan their seam and restore the same named plan after restart. Identify overlapping, stale, private and unseen cells. Discard superseded results. Old single-page saves still open. |
| AX-03 | Add, rename, isolate and stack levels with editable elevations and heights. Pan, zoom, cut and rotate the overall 3D view. Select one room to inspect local geometry. Show cross-floor clashes and preserve voids. |
| AX-04 | Generate an immediately useful first layout with atrium, connected wings, utility levels, primary paths and labeled small rooms. Preview as a whole before surveying distant chunks. Regenerate one wing without disturbing locked work or changing the seed elsewhere. |
| AX-05 | Move, mirror, rotate, duplicate and undo rooms across boundaries. Lock the working line, faces, walkways and spare expansion bays. Edit a single room across D4/E4, undo, save, reopen and check unchanged neighbors. |
| AX-06 | Generate coherent exterior and interior detail with independent palettes. Preview at least two distinct rooms, the entrance and a long facade together. Avoid blank walls and identical tile repetition. Count eligible real blocks. |
| AX-07 | Walk a connected path in preview from entry to each work area and service hatch. Fit stairs, landings, balustrades, bridges and alternate exits. Flag broken paths, headroom and inaccessible machine faces across sectors and floors. |
| AX-08 | Route utility trunks through service levels and vertical shafts to actual ports. First EU and ME, then item and fluid branches. Preview rated segments, direction, reroute around a blocked bay, keep spare lanes and show the difference in cost. Detect shared failure points. |
| AX-09 | Generate non-overlapping material lists by room, storey and phase with installed blocks credited once. Show only the nearby projection with gaps, blockers, unknowns and next connection across the boundary. Refresh from real changes and resume after restart. |
| AX-10 | Compare atrium, boulevard and terraced layouts from the same brief, fixed line and palette. Highlight differences in walking distances, wiring, materials, useful area and conflicts. Apply one to a reversible draft. Then continue D06 aesthetic alternatives and optional permission-scoped AI suggestions with preview, validation and undo. |

## Owner choice D + F · style generation

Product direction for AX-04, AX-06 and AX-10. This is a design reference, not a feature claim. Keep AX-01 and AX-02 first. The owner selects D for the personal 9 × 9 plan and F as the ability to generate all styles and combine them. F is the picker, not another layout.

| Preset | Spatial rule | First-person landmarks |
| --- | --- | --- |
| A · Central Atrium | Four glazed arms meet a stepped central skylight. Keep the entrance axis open. | White structural ribs, cyan trim, glass galleries overlooking the ME hall. |
| B · Industrial Boulevard | A continuous avenue with workshops on both sides, crossing gantries and service lanes. | Brick and dark steel, amber workshop lighting, marked catwalks and accessible pipe racks. |
| C · Vertical Terraces | Staggered volumes, planted roofs, walking loops between elevations and lookout decks. | Greenhouse, stairs, glazed bridges, recessed pools and contained cascades. |
| D · Owner hybrid | Use A for orientation, C for stepped massing and planting, B for working details. Link all three by continuous galleries. | Follow the reference walk below. |
| Orbital complex | Enclosed central biodome, four covered links, modular hull, docking bays and observation gallery. | White and graphite pressure doors, orange markings, solar arrays, indoor garden and panoramic control deck. |

**D reference walk.** Approach from the south between twin reflecting pools. Look right to the three planted terraces, cascading water and greenhouse. Look left to the foundry framed by a yellow gantry and ordered copper service racks. Enter the cyan-lit quartz arch into a tall ME hall with glass roof, planted balconies, twin stairs and reachable terminal positions. Continue along the upper observation walk into the foundry. Preserve the sightline back to the atrium and access to machines below. Hide trunk lines on the utility floors, expose deliberately organized branches in industrial rooms. Keep liquids contained in preview and flag construction hazards. The visual core is a landmark, not an assumption of a valid AE2 controller shape.

**F acceptance.** Generate each preset from the same boundary, anchor and locks. Compare any three side by side. Persist base layout, palette, district overrides and seed with the project. Changing one wing's detailing must leave the rest unchanged. Offer reversible previews for layout changes. Show a player-height view at the entrance, central room and a working area as well as an overview. Geometry, circulation and interiors must differ between templates. A recolor alone fails. Respect actual block availability and ports. Never generate free machines or place blocks.

**Orbital acceptance.** Keep gardens and water inside the glazed envelope, connect the dock to the biodome through the control gallery and show the exterior through windows. Aesthetic planning is available locally. D11 separately governs real orbital environments, pressure simulation, power and docking. Never claim these from decorative geometry.

## Reference project · configurable defaults

This is a test brief and starter preset, not a mandatory layout. Each of the nine districts below is 3 × 3 chunks or 48 × 48 blocks. An individual room can straddle sector boundaries. Preserve the current wiring and solve the free space around it. Reserve future uses as empty volumes where equipment is locked by progression.

| North to south | A–C | D–F | G–I |
| --- | --- | --- | --- |
| 1–3 | Ore receiving, crushers, sorting, wash bay | Turbine hall, transformers, battery room | Chemistry, tanks, pumps, water treatment |
| 4–6 | Foundry, bending, wire drawing, tool room | Central glazed atrium, ME hall, stock desk, north stair | Assembly, circuits, calibration, small clean rooms |
| 7–9 | Greenhouse, apiary, seed archive | Entrance, gardens, dispatch and logistics | Research, samples, instrument rooms, expansion |

Suggested level bands relative to the existing main floor. Validate actual build height before approval. Split or merge bands freely.

| Band | Purpose |
| --- | --- |
| -16…-9 | Wet plant, separated pipes, drain galleries, tanks and pump access |
| -8…-1 | Dry service level, EU and ME trunks, item paths, branch labels and access hatches |
| 0…+11 | High bays, working production, plaza, open atrium and color-coded routes |
| +12…+19 | Glazed walkways, overlooking control room, labs, workshops and meeting niches |
| +20…+27 | Stepped roof, skylights, maintenance deck, planted terraces and expansion pads |

Design the entrance as a viewing axis into the atrium and keep the skyline varied. Use tall industrial bays, recessed glass, columns and lit roof edges. Inside use a repeated trim material, district color, door numbers, light strips, benches, planters and observation windows. Include a cheaper brick/steel and an optional quartz/cyan palette. Let players replace blocks by role. Preserve sightlines, headroom and unobstructed ports when applying decor. Fit larger multiblocks by removing intermediate floors locally.

Start with a five-block-wide pedestrian cross and a three-block secondary loop. Plan four paired vertical cores at D4, F4, D6, F6 with distinct pedestrian and service spaces. Keep paths, access doors and serviceable shaft walls clear. Provide a spare conduit in each core. Place main lines in separate lanes underneath the halls, branch upward via labeled service bays. Check actual compatible GT faces, insulation, direction, voltage/drop, throughput and AE2 connectivity only with verified data. Label unverified routes as geometry only. Existing copper, glass, water and item checks cover specific cases. Do not promise universal routing or functional lifts based on geometry.

## Runtime and evidence

- Use compact district/room references, vertical bands and sparse verified pages. Preserve the limits in Survey.java. Bound work per tick and outstanding bytes. Render aggregate shapes when distant. Cache by revision, invalidate changed sectors and adjoining seams. Cancel stale work on world/session changes. No forced loads, unauthorized snapshots, raw inventories or world edits.
- Separate project intent from surveyed reality. Server validates ownership, dimension, coordinates, revisions, reservations and visibility before reads, counts and projections. Never infer air or a clear route from absent data. Show estimates and verified counts separately.
- Test one seam across zero, a vertical connection, old current saves, two adjacent edits, an unavailable sector and an unchanged powered line. Track observed frame/tick cost and payload sizes when available. Run affected checks promptly, reuse valid evidence and batch broad checks. Keep owner login and full release qualification separate.
- Per run show an actual player action, its visible result, evidence, remaining limitation and next action. Track coverage separately for plan, real surveys, geometry and 1:1 projection. No feature credit for increasing a constant, an empty grid, documentation or tests alone. If a dependency blocks progress, take an independent AX slice now. Resume deeper AR-23 simulation after the planning loop or if materially required by it.
