# D09 · Arcane Industry | Design 1.0

[Facilities and processes](D09-facilities.md) · [Implementation queue](D09-backlog.md) · [GDD](../GDD-1.0.md) · [D04](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/20) · [D08](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/28)

Future scope. Keep the current MV handoff intact. The decisions below define player behavior. Geometry, tiers, ownership defaults, identifiers, examples, costs and algorithms are implementation proposals pending pack verification.

## Ten decisions and their acceptance conditions

| # | Decision | Observable behavior |
|---|---|---|
| 1 | Guided pedestal layout → local placement with manual start → aspect and stability preparation | Each step can be used before autonomous dispatch. The guide can teach a first manual run without moving items |
| 2 | Original research plus one successful manual craft of this exact recipe | Another recipe with the same output remains locked |
| 3 | Wait for a complete kit | If one aspect is missing, every ME item stays in the network and all native supplies stay at source |
| 4 | Six preflight views | Display all six even if data is unavailable, with reasons below |
| 5 | Player chooses supply topology | Compare local, central and mixed layouts by cost and achievable throughput |
| 6 | Shared queue or dedicated stabilization zones | Contending chambers cannot reuse the same stabilizer simultaneously |
| 7 | First magical D08 experiment measures concurrent bottlenecks | Compare single and paired chambers with real evidence and an independent confirmation |
| 8 | Sequential hybrid work | Transfer a real intermediate between two separately paid native processes |
| 9 | Free initial ichor specialization | All three routes remain available later without a permanent lock |
| 10 | Four primary structures | Matrix, diagnostics, materials lab and derivative line have separate physical contracts |

## Progression and authority

Early manual native play → HV candidate guide and local staging → EV candidate assisted preparation and D04 preview → IV candidate physical parallel chambers and authorized automation → later integrated supply, science and derivatives. Every step also requires real native progression and infrastructure. First stage enhances a native matrix, second adds independent chambers, third integrates stabilization and supply. First three assistance actions remain usable individually.

Proposed mastery key = world + player UUID + native mod + recipe ID + canonical recipe fingerprint. Bind inputs, output variant, aspect costs and research requirement. Observe an authorized real manual start and correlate its successful result on the server. Guided highlighting counts. Machine placement, simulated outcomes, inventory possession and copied blueprints cannot establish mastery. Repeated success is idempotent. A changed recipe requires revalidation. Existing players without reliable history can repeat one manual craft. Show why.

An automated work order names a responsible player. Recheck that player's research, mastery, district permissions, native execution rights and budget at admission and immediately before start. Team access alone never lends personal research. When online presence is required or authority is unknown, pause. Never impersonate a player to bypass progression. Verify hooks against pinned builds before enabling any recipe. Without reliable success correlation, leave the guide usable and automation locked.

## Order lifecycle

Each requested craft has a unique child ID under the D04 order. Check one complete craft at a time. A batch of 64 may run 3 if only 3 full kits exist.

1. **Preview.** Resolve the real native recipe, target pedestal map, exact item variants, typed aspect amounts, destination capacity, chamber, permissions, EU and D04 quota. Missing information fails closed.
2. **Wait.** Advertise demand without extracting items, requesting an AE2 push, locking a chamber or reserving partial aspects. Stock remains available to others. Wake by stock changes with bounded retry. If the AE2 adapter cannot defer delivery, keep the request in the OS planner until admission. Disable unsupported direct patterns.
3. **Admit.** Re-read the full kit and obtain short-lived exclusive claims in stable resource order. Include chamber, output slot, transport, source quantities, stabilizers and budget. Recheck versions before transfer. Release all claims on conflict. Only allow adapters with a proven recovery path.
4. **Stage.** Journal physical transfers by order, source and destination. Use isolated bounded buffers. On partial transfer failure return only proven unconsumed stock. If return is blocked retain it in a labeled recovery buffer. Uncertain custody stops the order for reconciliation.
5. **Run.** Persist start intent. The native host owns consumption, duration, consequences and actual result. Reconcile against the host before retrying an ambiguous start. Never synthesize success, stop a running ritual by deleting its state or refund consumed resources. On unstable conditions suspend other admissions and show the real host state.
6. **Deliver.** Record actual output once. Transport only remaining measured quantities to AE2. On network failure hold output locally, avoid repeated crafting and resume delivery after reconnection. Complete the parent from confirmed child deliveries only.

Cancellation before admission removes demand. After staging recover proven stock. After native start suppress future children and reconcile the current one. Persist versioned state across unload and restart. Do not expire a running chamber's claim until its host is reconciled. No forced chunks.

## Preflight console

| Panel | Required details and action |
|---|---|
| Pedestals | Top view, expected and actual contents, missing, extra or inaccessible positions. Highlight in world |
| Supply | Per-aspect required, accessible, committed, missing and estimated arrival based on measured flow. Unknown if disconnected |
| Stability | Native risk, measured margin, competing sources and zone occupancy. Explain any blocked start |
| Access | Separate original research, manual mastery, owner and district rights |
| Cost | Physical inputs, native costs, EU, IPU, D04 budget and output buffer occupancy per craft and batch |
| Room | D06 preview of alternatives, affected blocks, estimated cost and predicted effect. Recheck actual room after a build |

Label estimates separately from measurements. Unsupported information remains unknown. Show accessible text and symbols alongside color, EN/RU/DE keys and a single actionable blocker per waiting order. Cap server sampling and client updates. Digital twins cannot mint mastery or output.

## Commissioning fixture for automated tests

Two mastered orders A and B each require one catalyst, four units of aspect X and one shared stabilizer. ME has two catalysts, source has three X. Both wait with no withdrawal. At eight X, A wins the shared slot and stages one catalyst and four X. B remains entirely at source until A releases. With two verified disjoint zones and sufficient delivery bandwidth both may start. With a single source of four X, no topology may start both. Test reversed request order, blocked ME return, revoked authority, ambiguous host start, unload and restart at every transition. Quantities are synthetic test data.
