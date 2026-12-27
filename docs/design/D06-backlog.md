# D06 · Industrial Architect backlog

[Specification](D06-industrial-architect.md) · [Blueprint and fixtures](D06-blueprints.md)

42 planned tasks. Bare numbers identify AR rows. The first useful result is AR-10, independent of the later robot and AI adapters. Keep active MV HANDOFF. Work from current source, one bounded slice per implementation iteration. Split complex integration rows into smaller commits as needed. Each row needs committed behavior, a reproducible automated probe or test, and a report of exact limitations. Never require PO testing.

External prerequisites are feature-specific. D01 rights on all remote reads and writes, D02 verified host profiles at AR-11, D03 thermal model at AR-24, D04 receipts at AR-23 and D05 movement at AR-20. AR-34 supplies the placement contract to D05. AR-36 and RB-33 share one integration test, neither requires prior closure of the other. Optional external AI transport remains separately scoped. AR-30 verifies the bridge boundary without requiring external credentials.

| ID | After | Deliverable and proof |
|---|---|---|
| AR-01 | - | Audit pinned render, world, claim and placement APIs. Record supported and blocked adapters with source and runtime probes. |
| AR-02 | 01 | Define local coordinates, draft revisions, locks and immutable snapshot. Test rotation round trip and stale edits. |
| AR-03 | 02 | Select authorized survey volume. Reject out-of-scope dimensions and foreign metadata. |
| AR-04 | 03 | Page loaded cells under budget. Demonstrate no forced chunks, placeholders and revision invalidation. |
| AR-05 | 04 | Render in-game 3D baseline with orbit, floor cut and selection. Capture client evidence in a live workshop. |
| AR-06 | 05 | Add draft overlays, pinning, undo and named save/reopen. Confirm no live block mutations. |
| AR-07 | 06 | Place flat footprint and compare elevations. Reproduce fixture A including blocked and unknown cells. |
| AR-08 | 07 | Generate gross cut/fill BOM, uncertain drops and support conflicts. Verify no phantom recovery credit. |
| AR-09 | 08 | Overlay manual hologram and compare authorized differences in world. Prove the original line continues running. |
| AR-10 | 09 | First workshop acceptance on client and dedicated server. Verify scan, draft, grade, save, reopen and overlay with no writes. |
| AR-11 | 06 | Implement qualified D02 process profiles and per-product throughput bounds. Reproduce fixture B. |
| AR-12 | 11 | Separate baseline, feasible now and future. Show missing original gates and unsupported metadata before commitment. |
| AR-13 | 12 | Generate staged expansion DAG, reserved clearances and incremental BOM. Reject cyclic construction. |
| AR-14 | 06 | Add style roles, palette validation and dimensioned parameter templates. Block functional casing substitutions. |
| AR-15 | 14 | Generate facade, windows, roof and lit workshop with labels. Verify ports and expansion ends. |
| AR-16 | 15 | Add bridges, observation decks and service floors with shafts. Test stairs, headroom and access. |
| AR-17 | 16 | Add roads, landscaping and authorized control rooms. Verify display permissions and incomplete future equipment. |
| AR-18 | 13,16 | Route rated power and ME with real faces and known constraints. Explain unknown channels and unverified connections. |
| AR-19 | 18 | Route fluids, heat and physical item paths. Reject disconnected or overloaded shared trunks. |
| AR-20 | 19 | Check D05 wheel, flight, return and service clearances. Demonstrate a blocked gallery in fixture D. |
| AR-21 | 20 | Compare cost, access and independent redundancy. Detect shared pump and shaft failure domains. |
| AR-22 | 11 | Build deterministic isolated simulation runner with fixed tick horizon and bounded checkpoints. Verify no real state changes. |
| AR-23 | 22 | Model finite D02 buffers, reservations and D04 arrivals. Distinguish production, stock drift and deliveries. |
| AR-24 | 23,19 | Integrate D03 heat, pump and power loss, depleted input and blocked output. Verify time to actual trip. |
| AR-25 | 24,20 | Simulate robot corridor failure. Validate resource and occupancy accounting. |
| AR-26 | 25 | Render summary, pause, step and seek from common trace. Reproduce identical metrics after rewind. |
| AR-27 | 13,26 | Implement rolling floor and maximum interruption. Reproduce fixture C including crossing two minute boundaries. |
| AR-28 | 21,27 | Compare parallel, rolling and hybrid retrofit. Reject infeasible cheap plans before ranking. |
| AR-29 | 17,28 | Generate distinct constrained aesthetic alternatives locally. Show diffs, pin violations and infeasibility. |
| AR-30 | 29 | Validate optional agent patches against revision, scopes and revocation. Prove full local use without a model. |
| AR-31 | 13,14 | Serialize v1 portable blueprint and bounded pages. Check all six content groups and forbidden data. |
| AR-32 | 31 | Import into detached preview. Test size caps, malformed references, missing mods, rotations and disabled rules. |
| AR-33 | 32,21,26 | Re-evaluate local BOM, routes and scenarios after palette substitution. Test two-player transfer without leaked identities. |
| AR-34 | 33,09 | Implement placement intents, cost reservations and journal. Inject failure before debit and after world write. |
| AR-35 | 34 | Place paid decorative blocks with permissions. Reject edits to locked terrain, inventories and unsupported tiles. |
| AR-36 | 35,20 | Share RB-33 fixture. Verify RT05 diff and one RT04 paid placement with restart and denied claims. |
| AR-37 | 28,34 | Build preflight and phase checkpoints for live cutover. Reject degraded coverage and stale margins. |
| AR-38 | 37,36 | Execute supported section drain, switch and measured output verification. Conserve D02 lots, D03 heat and D04 patterns. |
| AR-39 | 38 | Test interruption, old-line recovery and irreversible boundary. No rollback claim on ambiguous external writes. |
| AR-40 | 29,33 | Implement paged district master plan and separate colony references. Test cross-district ACL and unloaded cells. |
| AR-41 | 30,39,40 | Verify localized workflows, progression, claims, multiplayer and server/client profiling at city scale. |
| AR-42 | 41 | Run accumulated GTNH and GTNL checks with survival sourcing, old saves and release evidence. List limitations per adapter. |
