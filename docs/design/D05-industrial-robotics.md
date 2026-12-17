# D05 · Industrial Robotics · Design 1.0

14 December 2026 · GTNH 2.9.0 · Planned 0.5 robotics workstream
[Hardware](D05-hardware.md) · [Tasks](D05-backlog.md) · [GDD §10](../GDD-1.0.md)

This is a design handoff. Keep the active MV queue and read current HANDOFF before engineering. D05 advances the first mobile service job to IV from the provisional LuV maintenance tier in §10. Advanced diagnostics, reconstruction, wireless power and autonomous fleet production remain later milestones. The EV stationary service depot remains useful. All values, recipes, protocols and unlock details below the decision table are working proposals to verify in the pack.

## 1. Approved choices

| Vote | Player-facing behavior |
|---|---|
| 1 | The first IV robot replaces worn assemblies on a service-center ticket. |
| 2 | Choose wheeled or flying chassis with different cost and payload. |
| 3 | Replan around an obstruction, then return to base on failure. |
| 4 | Cargo gripper, sealed-container carrier, service head, construction head and diagnostic/blueprint scanner. |
| 5 | Return to a charging station with energy reserved for the journey. |
| 6 | Later, request missing parts under D04 budgets and collect the delivered order. |
| 7 | Reserve a share of the fleet for urgent jobs and lend it while idle. |
| 8 | Start from editable visual scenarios. |
| 9 | Player selects the district simulation mode within server limits. |
| 10 | Show routes and traffic, individual equipment condition, jobs and deadlines, cargo ownership, district EU/IPU and expansion advice. |

## 2. First playable loop

A player builds one IV robot and a powered dock beside a stocked EV TH06 depot. The player marks the district, registers the dock, fits the service head and chooses the supplied service scenario. A D02 section has a drive due for service. The depot shows a destination, compatible part, returned-part slot, route, energy quote and impact on production. In the first slice the owner approves dispatch. Later a bounded policy can approve routine tickets.

The robot collects one verified replacement, follows an actual service aisle or air corridor, exchanges the part through the existing D03 service command, takes the worn part back, deposits it and recharges. SCADA links the ticket to the actual module, its prior and new wear, the used part, the return receipt and paid energy. The factory operator can diagnose a blocked job directly from that record.

Stationary service handles equipment inside its verified reach. The robot services authorized remote ports in the same district beyond that reach. Do not reduce TH06's existing capabilities. Direct depot, player and robot actions contend for the same service reservation.

### Dependencies

- [D01](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/13) provides endpoint identity, roles, claims, authorized observations and alarms.
- [D02](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/16) provides physical modules, stable identities, reservations, operation snapshots and sectional isolation.
- [D03](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/18) TE-15 supplies the depot. TE-22 and RB-14 share one robot service adapter and one race fixture. Neither waits for the other to close. TE-23 is downstream.
- [D04](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/20) supplies measured compute, bounded procurement and receipts. A stocked first mission has no need to order through AE2.
- D06 will define construction and scan payloads. Service, charging and fleet dispatch are independent of D06.

## 3. Contract for one mission

Persistent keys include robot UUID, owner, district, chassis and installed part identities, battery EU, tool wear, home dock, position, execution mode and epoch. A ticket records ticket ID, parent incident, service target UUID and expected revision, required equivalent part, maintenance lease, destination and return reservations, priority, deadline in loaded ticks, authorization scope, assigned robot, graph version, cargo lots, energy debits, route revision, execution epoch and last acknowledged effect. A replacement at identical coordinates is a new target.

Use one authoritative server ledger. Rendered entities and dock screens are views. Never store a second transferable cargo copy in an entity, dropped robot or client. On unload persist last committed position and suspend work. On restart invalidate transient reachability, claims, paths and charge assumptions, then reconcile before admission. Reject duplicates, future schemas, invalid amounts and oversized data without overwriting original records.

| Stage | Transition and evidence | Failed check |
|---|---|---|
| Requested | Deduplicate by incident and target part generation. Show severity and stock. | Keep one ticket. |
| Waiting for parts | Use compatible physical stock or one authorized D04 request. | No dispatch on an estimate. |
| Reserved | Check roles, target, route both ways, battery, return space, tool and part. Lease one worker and one lot. | Release only proven untouched holds. |
| Outbound | Debit the part from depot into robot custody once, then pay movement. | Reroute or return with the lot. |
| At target | Recheck server rights, physical service face, revision and fault. Request drain only now. | Reject a changed target. Do not fit another part. |
| Isolated | D02 stops new admissions and confirms safe state. Recheck remaining charge and service lock. | Abort before exchange if safe to do so. Preserve independent stops. |
| Exchanged | Commit one equivalent replacement with one worn return and a durable receipt. | Ambiguous receipt freezes further exchange attempts. |
| Returning | Carry the worn part, or unused replacement if aborted, to the reserved return port. | Keep custody if dock is unavailable. |
| Settled | Return credited once, holds released, service result visible. Robot charges before next eligible mission. | Reconcile uncertain transfers without replay. |

The maintenance lease prevents competing exchanges without stopping normal work during travel. Recheck service eligibility on arrival. A module already serviced elsewhere invalidates the operation. The exchange key includes ticket, old part identity and generation. Repeated delivery of the command returns its original receipt. If two services race, exactly one consumes the new part and the other returns its unused lot.

At end-of-life mid-operation use the D03 equivalent-only service exception. Preserve recipe fingerprint, committed outcomes, progress, paid EU, heat, other wear and reservations. A service robot cannot upgrade hardware during the swap. Resume only under the existing D02/D03 authorization and acknowledgement policy. A successful repair cannot clear an independent thermal trip or player stop.

Distinguish service completed from return pending. Cancellation before pickup releases untouched stock. After pickup return the same lot. During commit wait for the receipt. After commit finish the return. A timeout cannot issue another replacement. Quarantine ambiguous external inventory changes with source and destination evidence. Escalate orphaned cargo to owner recovery with proven invalidation of the previous executor. No automatic resource refund on destruction.

## 4. Movement and energy

Operate in one authorized district and dimension. Search only loaded, permitted collision space. Wheels need support, turning clearance and legal ramps. Flyers need a continuous clear air volume including takeoff, landing and access to the service face. Neither passes through walls or opens protected doors. Validate the next edge again immediately before traversal. A path is not permission to edit blocks.

Use bounded incremental route searches. Initial defaults are 64 node expansions per robot per tick and 1,024 globally, 2,048 visited nodes per attempt, fair round-robin, two attempts after a blocked edge. Budget exhaustion during a step means pending. At search cap report search limit separately from proven no path. Reserve short transit edges to avoid head-on conflicts. A yielding robot waits at a legal free cell. Break repeated contention by age and stable ID. No teleport or world-wide scan.

If outbound travel fails, replan to the same target. On failure take the best validated return route to home or a previously authorized fallback station. If every return path is blocked, enter Stranded and show the last reachable position, exact cargo and obstruction. A flyer needs a reserved landing option before dispatch. Emergency grounded hold has no work or free travel. If landing also becomes impossible, suspend as a recoverable immobilized unit at its last position. Never drop cargo to create space.

Admission requires stored EU ≥ outbound estimate + paid action + loaded return estimate + reserve. Reserve = max(10% battery capacity, 25% estimated return EU), rounded up. Recheck before any paid step, service, reroute and wait. Use a conservative return payload covering both unused and worn parts. Decline an outbound step that would violate the return threshold. On return the reserve is available for real detours. Unreachable or unknown routes have no finite quote.

Synthetic fixture for a 100,000 EU test battery: 12,000 outbound, 8,000 service, 14,000 return and 10,000 reserve require 44,000 EU. Exactly 44,000 passes. 43,999 fails before pickup. If pre-service charge is 32,000 and a detour raises return to 19,000, the new requirement is 37,000. Abort and bring the replacement home. Model charging as actual accepted GT input less losses and capacity limit. Never charge while unloaded. Report traction, tools, waits and dock input separately. IPU does not pay EU.

## 5. Logistics, lending and programming

Use the depot's compatible inventory first. A shortage creates at most one D04 intent per unmet incident and part key. Require an explicit policy, active ME authorization, free budget and delivery destination. Bind the original D04 receipt to the held lot. A promised craft or unrelated stock change grants no pickup. Unknown submission leaves the ticket waiting for reconciliation. If cancelled after ordering, accept any late receipt into the authorized depot exactly once. Robots never read or write arbitrary ME storage directly.

Player reserves a count or percentage by district and capability group. Round percentage up, clamp to eligible fleet and show actual coverage. An idle reserve may accept one bounded ordinary mission at a time. Reclaim at a safe handoff or return, never discard cargo or interrupt the exchange. Show earliest possible urgent start. Example 8 eligible robots, 25% reserve gives 2 reserved and up to 8 productive in quiet periods. If both lent units carry cargo, queue the urgent request and display the delay. Do not advertise immediate availability. Use priority, then age and stable ticket ID. Deadline misses raise one alert, no bypass of claims or energy limits.

Provide editable graph templates for service, item delivery, sealed-container delivery, survey and approved placement. Nodes include ticket event, capability test, stock hold, D04 request, route, travel, scan, service, place, return, charge, wait and failure branch. A graph references authorized IDs and typed values only. Server compiles drafts, rejects unbounded cycles, inaccessible actions and invalid types. Initial limits 32 nodes, 64 edges, 4 node transitions per robot per tick, 3 bounded retries per action. Wait for durable acknowledgement before advancing. Pin the graph revision for live work. Safety, cargo custody and budget checks remain mandatory even if a player removes a visual condition. Provide a dry run with no world effects or charges.

## 6. District modes and dashboard

IV starts with individual physical actors. After the district fleet capability unlocks, player may select individual or grouped operation within configurable server limits. Show requested mode, effective mode, limit and reason. Default proposal 16 active physical actors per district and 64 globally. Excess early actors remain queued at dock. Once aggregation is available offer a capped physical subset plus grouped remainder with player consent. No implicit loss of units or jobs when the server cap drops.

Group simulation batches scheduling and visual updates while retaining each robot's identity, charge, tool, wear, transit time, path occupancy, lot and receipts. Start with mode changes at empty, idle docks only. Drain live missions in the old mode. Commit a new epoch and invalidate old actor leases before activating the replacement executor. A restart during migration must restore at most one executor. Grouped movement still checks loaded paths, capacity, time and EU. Physical and grouped traces must conserve equal resources on identical deterministic routes. No offline or cross-dimensional delivery. A district without planning IPU queues new work but safety and pre-authorized return handling remain available.

| Panel | What a player can diagnose |
|---|---|
| Paths and traffic | Occupancy, repeated waits, closed passages, last verified route |
| Robot inspector | Charge, return threshold, installed tool, wear, mode and location |
| Dispatch | Queue age, deadline, blocker, urgent coverage and next safe availability |
| Cargo | Lot, quantity, ticket, owner, intended recipient and pending receipt |
| District resources | Actual EU draw and IPU allocation, unmet demand and observation coverage |
| Expansion advice | Compare charging waits, path contention, unavailable tools and fleet saturation before suggesting a purchase |

Recommend a dock when charging queues persist while routes remain clear. Recommend a path redesign when waits cluster on one crossing. Suppress recommendations on stale data. Do not automatically build or order extra robots in this milestone. Reuse D01 access control, paging, incident deduplication and EN/RU/DE. Use server-side snapshots with bounded packet size and no private cargo leakage.

## 7. Release scope

D05-A ends at RB-14 with a real stocked repair round trip and restart. D05-B adds both chassis, tools, OS automation, scenarios and urgent dispatch. D05-C adds fleet modes and full acceptance. The D06 build adapter is a separate cross-milestone task. Prior GDD long-term goals of 20–40 robotics multiblocks, reconstruction and capped fleet expansion remain open. The starter inventory does not claim to finish them.
